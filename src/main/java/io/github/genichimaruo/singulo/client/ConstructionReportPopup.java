package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.construction.ConstructionMenu;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Mode;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** 工程と部材の確認窓。モード選択だけでは作業を開始しない。 */
final class ConstructionReportPopup {
    private static final int WIDTH = 222, HEIGHT = 192, ROW = 17;
    private static final String[] MODES = {"build", "repair", "salvage"};
    private static final String[] COLUMNS = {"required", "available", "shortage", "installed"};
    private static final int LIGHT = 0xFFDBF2F4, AMBER = 0xFFFFCC66;
    final Popup window = new Popup("construction_report");
    private final ConstructionMenu menu;

    ConstructionReportPopup(ConstructionMenu menu) { this.menu = menu; }

    private static Component text(String key, Object... args) {
        return Component.translatable("gui.singulo.construction." + key, args);
    }

    private void send(int action) {
        var gameMode = Minecraft.getInstance().gameMode;
        if (gameMode != null) gameMode.handleInventoryButtonClick(menu.containerId, action);
    }

    void render(GuiGraphics g, Font font, GuiSkin skin, int left, int top, int width, int height, int mx, int my) {
        if (!window.open) return;
        window.layout(left, top, WIDTH, HEIGHT, ConstructionMenu.WIDTH + 26, 24, width, height);
        int x = window.x, y = window.y;
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        window.draw(g, skin, mx, my);
        AndroidStationScreen.fit(g, font, text("report"), x + 6, y + 4, WIDTH - 27, skin.text());
        var data = menu.roster();
        int mode = menu.value(ConstructionMenu.MODE);
        boolean enabled = menu.value(7) == 0 && menu.getSlot(0).hasItem();
        Component tip = null;
        for (int i = 0; i < MODES.length; i++) {
            int px = x + 6 + i * 71;
            boolean hover = Panel.inside(mx, my, px, y + 17, 68, 16);
            var state = mode == i ? Panel.Press.ON : !enabled ? Panel.Press.DISABLED
                    : hover ? Panel.Press.HOVER : Panel.Press.NORMAL;
            Panel.labelButton(g, font, skin, px, y + 17, 68, 16, text(MODES[i]), state);
            if (hover) tip = text(MODES[i] + "_hint");
        }
        int done = menu.value(5), total = menu.value(6), seconds = menu.value(ConstructionMenu.ETA);
        int percent = total == 0 ? 0 : io.github.genichimaruo.singulo.compat.Legacy.clamp(100 * done / total, 0, 100);
        AndroidStationScreen.fit(g, font, Component.literal(percent + "%   " + done + " / " + total),
                x + 7, y + 37, 108, skin.text());
        String time = seconds <= 0 ? "—" : String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
        AndroidStationScreen.fitCentered(g, font, text("eta", time), x + 119, y + 37, 95, skin.text());
        Panel.well(g, skin, x + 7, y + 48, WIDTH - 14, 3);
        if (total > 0) g.fill(x + 7, y + 48, x + 7 + (WIDTH - 14) * Math.min(done, total) / total, y + 51, skin.accent());
        if (mode == Mode.SALVAGE.ordinal()) {
            Panel.well(g, skin, x + 7, y + 58, WIDTH - 14, 109);
            AndroidStationScreen.fitCentered(g, font, text("clear_count", menu.value(ConstructionMenu.TO_REMOVE),
                    menu.value(ConstructionMenu.EXCLUDED)), x + 12, y + 78, WIDTH - 24, AMBER);
            g.drawWordWrap(font, text("salvage_hint"), x + 15, y + 98, WIDTH - 30, LIGHT);
        } else {
            for (int i = 0; i < 4; i++) {
                int px = x + 27 + 47 * i;
                AndroidStationScreen.fitCentered(g, font, text(COLUMNS[i]), px, y + 56, 46, skin.text());
                if (Panel.inside(mx, my, px, y + 54, 47, 12)) tip = text(COLUMNS[i]);
            }
            Panel.well(g, skin, x + 7, y + 67, WIDTH - 14, ROW * 6);
            for (int i = 0; i < data.materials().size(); i++) {
                var row = data.materials().get(i);
                int py = y + 67 + ROW * i;
                boolean hover = Panel.inside(mx, my, x + 7, py, WIDTH - 14, ROW);
                if (hover || i % 2 != 0) g.fill(x + 7, py, x + WIDTH - 7, py + ROW, hover ? 0x5532D6DE : 0x12FFFFFF);
                var stack = new ItemStack(BuiltInRegistries.ITEM.byId(row.item()));
                g.renderItem(stack, x + 9, py);
                if (hover) tip = stack.getHoverName();
                int[] values = {row.required(), row.available(), row.missing(), row.installed()};
                for (int j = 0; j < values.length; j++) {
                    AndroidStationScreen.fitCentered(g, font, Component.literal(String.valueOf(values[j])),
                            x + 27 + j * 47, py + 5, 46, j == 2 && values[j] > 0 ? AMBER : LIGHT);
                }
            }
            AndroidStationScreen.fitCentered(g, font, Component.literal((data.page() + 1) + " / " + data.pages()),
                    x + 36, y + 176, WIDTH - 72, skin.text());
            for (int i = 0; i < 2; i++) {
                int px = x + (i == 0 ? 6 : WIDTH - 30);
                boolean can = i == 0 ? data.page() > 0 : data.page() + 1 < data.pages();
                Panel.labelButton(g, font, skin, px, y + 172, 24, 15, Component.literal(i == 0 ? "◀" : "▶"),
                        !can ? Panel.Press.DISABLED : Panel.inside(mx, my, px, y + 172, 24, 15) ? Panel.Press.HOVER : Panel.Press.NORMAL);
            }
        }
        g.pose().popPose();
        if (tip != null) {
            // 窓の中の部材アイコン（z 300 + 150）より手前に出す。WorkConsoleScreen と同じく窓の一段上で描く。
            g.pose().pushPose();
            g.pose().translate(0, 0, 600);
            Panel.tooltip(g, font, List.of(tip), 202, mx, my);
            g.pose().popPose();
        }
    }

    boolean click(double mx, double my, int button) {
        if (!window.contains(mx, my)) return false;
        if (button != 0 || window.clickChrome(mx, my)) return true;
        for (int i = 0; i < MODES.length; i++) {
            if (Panel.inside(mx, my, window.x + 6 + i * 71, window.y + 17, 68, 16)
                    && menu.getSlot(0).hasItem() && menu.value(7) == 0) send(ConstructionMenu.BUILD + i);
        }
        if (menu.value(ConstructionMenu.MODE) != Mode.SALVAGE.ordinal()) {
            if (Panel.inside(mx, my, window.x + 6, window.y + 172, 24, 15)) send(ConstructionMenu.PREV);
            if (Panel.inside(mx, my, window.x + WIDTH - 30, window.y + 172, 24, 15)) send(ConstructionMenu.NEXT);
        }
        return true;
    }

    boolean scroll(double mx, double my, double delta) {
        if (!window.contains(mx, my)) return false;
        // 整地モードでは部材表もページ送りもない。
        if (delta != 0 && menu.value(ConstructionMenu.MODE) != Mode.SALVAGE.ordinal() && menu.roster().pages() > 1) {
            send(delta > 0 ? ConstructionMenu.PREV : ConstructionMenu.NEXT);
        }
        return true;
    }
}
