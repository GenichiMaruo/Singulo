package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.android.OwnedAndroidStation;
import io.github.genichimaruo.singulo.android.OwnedAndroidStationMenu;
import io.github.genichimaruo.singulo.energy.EnergyText;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import java.util.List;

/** Framed original station layout for the implemented inputs and progress. Never registered on its own. */
public final class OwnedAndroidStationScreen extends FramedScreen<OwnedAndroidStationMenu> {
    public OwnedAndroidStationScreen(OwnedAndroidStationMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, OwnedAndroidStationMenu.WIDTH, OwnedAndroidStationMenu.HEIGHT);
    }

    @Override protected List<int[]> outsideAreas() {
        // The permit is menu slot 2 (station inventory slot 4), drawn beyond the frame.
        var permit = menu.getSlot(2);
        return List.of(new int[]{leftPos + permit.x - 1, topPos + permit.y - 1, 18, 18});
    }

    @Override protected void init() {
        super.init();
        for (int mode = 0; mode <= 2; mode++) addModeButton(mode, 54 + mode * 58, 84, 55,
                Component.translatable("gui.singulo.android_station.mode." + mode));
        addModeButton(7, 54, 106, 84, Component.translatable("gui.singulo.android_station.follow_only"));
        addModeButton(8, 142, 106, 84, Component.translatable("gui.singulo.android_station.escort"));
        addModeButton(3, 54, 128, 18, Component.literal("−"));
        addModeButton(4, 76, 128, 18, Component.literal("+"));
        addModeButton(5, 142, 128, 84, Component.translatable("gui.singulo.android_station.recall"));
    }

    private void addModeButton(int id, int x, int y, int width, Component label) {
        addRenderableWidget(net.minecraft.client.gui.components.Button.builder(label, pressed -> {
            if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }).bounds(leftPos + x, topPos + y, width, 18).build());
    }

    @Override protected void renderBg(GuiGraphics graphics, float partial, int mouseX, int mouseY) {
        clearStats();
        drawFrame(graphics, mouseX, mouseY);
        int x = leftPos + 54, y = topPos + 24, width = 172;
        Panel.well(graphics, skin, x, y, width, 14);
        int fill = (int) Math.round(width * Math.clamp((double) menu.energy() / OwnedAndroidStation.CAPACITY, 0, 1));
        if (fill > 0) graphics.fill(x + 1, y + 1, x + fill, y + 13, Panel.GLOW);
        graphics.drawString(font, EnergyText.of(menu.energy()) + " / " + EnergyText.of(OwnedAndroidStation.CAPACITY) + " FE",
                x, y + 18, skin.text(), false);
        for (int i = 0; i < OwnedAndroidStationMenu.INPUTS; i++) {
            var slot = menu.getSlot(i);
            Panel.slot(graphics, skin, leftPos + slot.x, topPos + slot.y);
        }
        Component status = switch (menu.status()) {
            case 2 -> Component.translatable("gui.singulo.android_station.status.2", EnergyText.of(OwnedAndroidStation.PRINT_FE));
            case 7 -> Component.translatable("gui.singulo.android_station.status.waiting", (menu.delay() + 19) / 20);
            case 13 -> Component.translatable("gui.singulo.android_station.status.13",
                    Component.translatable("item.singulo." + io.github.genichimaruo.singulo.android.AndroidUpgrades
                            .kitFor(io.github.genichimaruo.singulo.android.AndroidUpgrades.of(menu.getSlot(0).getItem()).tier())));
            default -> Component.translatable("gui.singulo.android_station.status." + menu.status());
        };
        graphics.drawWordWrap(font, status, x, y + 34, width, skin.text());
        Component mode = Component.translatable("gui.singulo.android_station.mode." + menu.mode());
        graphics.drawString(font, mode, leftPos + 54, topPos + 73, skin.text(), false);
        graphics.drawString(font, menu.retreat() + "%", leftPos + 99, topPos + 133, skin.text(), false);
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }
}
