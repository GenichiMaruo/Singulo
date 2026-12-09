package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.AndroidStationBlockEntity;
import io.github.genichimaruo.singulo.android.program.ProgramCardItem;
import io.github.genichimaruo.singulo.control.FactoryControllerBlockEntity;
import io.github.genichimaruo.singulo.control.FactoryControllerMenu;
import io.github.genichimaruo.singulo.monitor.FactoryMonitor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * 制御ターミナルの画面（0.26.0）。ヘッダーの電源で動かす・止める。左にプログラムカードと「編集」「もう一度」、その下に場所の
 * 作業位置カード8枚。右に様子（行・最後の言葉か誤り）、範囲とサーバーラック、電力、下の段の面ごとの信号の強さ（上の面は画面に覆われて出さない）。
 */
public class FactoryControllerScreen extends FramedScreen<FactoryControllerMenu> {
    private static final int EDIT_X = 32, EDIT_Y = 23, EDIT_W = 44, BTN_H = 18, RESTART_X = 78, RESTART_W = 18;
    private static final int INFO_X = 102, INFO_Y = 24, INFO_W = 84;
    private static final int FACE_Y = 72, FACE_W = 13, FACE_H = 12;
    private static final Direction[] FACES = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.DOWN};

    public FactoryControllerScreen(FactoryControllerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, FactoryControllerMenu.WIDTH, FactoryControllerMenu.HEIGHT);
    }

    private int value(int i) {
        return menu.value(i);
    }

    private void send(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    private boolean hasCard() {
        return ProgramCardItem.isCard(menu.getSlot(FactoryControllerBlockEntity.SLOT_PROGRAM).getItem());
    }

    // ------------------------------------------------------------------ ヘッダー

    @Override
    protected Boolean powered() {
        return value(FactoryControllerBlockEntity.D_ENABLED) != 0;
    }

    @Override
    protected void togglePower() {
        send(FactoryControllerBlockEntity.BUTTON_TOGGLE);
    }

    @Override
    protected Panel.Status status() {
        return switch (value(FactoryControllerBlockEntity.D_STATUS)) {
            case FactoryControllerBlockEntity.S_RUNNING, FactoryControllerBlockEntity.S_WAITING -> Panel.Status.RUN;
            case FactoryControllerBlockEntity.S_ERROR -> Panel.Status.WARN;
            case FactoryControllerBlockEntity.S_OFF -> Panel.Status.OFF;
            case FactoryControllerBlockEntity.S_NO_POWER -> Panel.Status.WARN;
            default -> Panel.Status.IDLE;
        };
    }

    @Override
    protected Component statusText() {
        return Component.translatable("gui.singulo.factory_controller.status." + value(FactoryControllerBlockEntity.D_STATUS),
                value(FactoryControllerBlockEntity.D_LINE));
    }

    @Override
    protected int statusColor() {
        return switch (value(FactoryControllerBlockEntity.D_STATUS)) {
            case FactoryControllerBlockEntity.S_RUNNING, FactoryControllerBlockEntity.S_WAITING -> GuiSkin.OK;
            case FactoryControllerBlockEntity.S_ERROR -> GuiSkin.BAD;
            case FactoryControllerBlockEntity.S_NO_POWER -> GuiSkin.WARN;
            default -> GuiSkin.IDLE;
        };
    }

    @Override
    protected List<Component> statusTooltip() {
        var w = ProgramWatch.controller(menu.containerId);
        if (value(FactoryControllerBlockEntity.D_STATUS) == FactoryControllerBlockEntity.S_ERROR && w != null) {
            return List.of(AndroidStationBlockEntity.describeProgramMessage(w.message()));
        }
        return List.of();
    }

    // ------------------------------------------------------------------ 描画

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        extractTooltip(g, mouseX, mouseY);
        if (!(hoveredSlot != null && hoveredSlot.hasItem()) && !renderFrameTooltips(g, mouseX, mouseY)) {
            renderStatTooltips(g, mouseX, mouseY);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        clearStats();
        drawFrame(g, mouseX, mouseY);
        int x = leftPos, y = topPos;
        // プログラムカードと場所のカード（空なら見本）
        Slot card = menu.getSlot(FactoryControllerBlockEntity.SLOT_PROGRAM);
        ghostSlot(g, x + card.x, y + card.y, card, new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id("program_card"))));
        if (!card.hasItem()) {
            area(card.x, card.y, 16, 16, List.of(Component.translatable("gui.singulo.factory_controller.card")));
        }
        ItemStack location = new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id("work_location_card")));
        for (int i = 0; i < FactoryControllerBlockEntity.POINTS; i++) {
            Slot s = menu.getSlot(1 + i);
            ghostSlot(g, x + s.x, y + s.y, s, location);
            if (!s.hasItem()) {
                area(s.x, s.y, 16, 16, List.of(Component.translatable("gui.singulo.android_station.program.points.hint", i + 1)));
            }
        }
        // 編集・もう一度
        boolean card1 = hasCard();
        boolean overEdit = card1 && Panel.inside(mouseX, mouseY, x + EDIT_X, y + EDIT_Y, EDIT_W, BTN_H);
        int d = Panel.button(g, skin, x + EDIT_X, y + EDIT_Y, EDIT_W, BTN_H, !card1 ? Panel.Press.DISABLED : overEdit ? Panel.Press.HOVER : Panel.Press.NORMAL);
        Component edit = Component.translatable("gui.singulo.android_station.program.edit");
        g.text(font, edit, x + EDIT_X + (EDIT_W - font.width(edit)) / 2, y + EDIT_Y + 5 + d, card1 ? 0xFFFFFFFF : GuiSkin.IDLE, false);
        area(EDIT_X, EDIT_Y, EDIT_W, BTN_H, List.of(Component.translatable("gui.singulo.factory_controller.edit.hint")));
        boolean overRestart = card1 && Panel.inside(mouseX, mouseY, x + RESTART_X, y + EDIT_Y, RESTART_W, BTN_H);
        d = Panel.button(g, skin, x + RESTART_X, y + EDIT_Y, RESTART_W, BTN_H, !card1 ? Panel.Press.DISABLED : overRestart ? Panel.Press.HOVER : Panel.Press.NORMAL);
        g.text(font, "↻", x + RESTART_X + 6, y + EDIT_Y + 5 + d, card1 ? 0xFFFFFFFF : GuiSkin.IDLE, false);
        area(RESTART_X, EDIT_Y, RESTART_W, BTN_H, List.of(Component.translatable("gui.singulo.android_station.program.restart"),
                Component.translatable("gui.singulo.factory_controller.restart.hint")));
        drawInfo(g);
    }

    /** 右の様子: 行と一言、範囲、面ごとの信号。 */
    private void drawInfo(GuiGraphicsExtractor g) {
        int x = leftPos + INFO_X, y = topPos + INFO_Y;
        var w = ProgramWatch.controller(menu.containerId);
        int status = value(FactoryControllerBlockEntity.D_STATUS);
        Component state = statusText();
        // 白い地に直接書くので、状態の色は沈めた色（skin.ink）、一言と数は地の文字の色にする
        drawFit(g, state, x, y, INFO_W, statusColor() == GuiSkin.IDLE ? skin.dim() : skin.ink(statusColor()));
        Component said = w == null || w.message().isEmpty() ? Component.empty() : AndroidStationBlockEntity.describeProgramMessage(w.message());
        if (!said.getString().isEmpty()) {
            drawFit(g, Component.literal(status == FactoryControllerBlockEntity.S_ERROR ? "✖ " : "▸ ").append(said), x, y + 11, INFO_W,
                    status == FactoryControllerBlockEntity.S_ERROR ? skin.ink(GuiSkin.BAD) : skin.text());
            List<Component> tip = new ArrayList<>();
            tip.add(said);
            if (w != null) for (String l : w.log()) tip.add(Component.literal("▸ " + l).withStyle(s -> s.withColor(GuiSkin.IDLE)));
            area(INFO_X, INFO_Y + 10, INFO_W, 10, tip);
        }
        // 範囲（サーバーラックで広がる）
        int range = value(FactoryControllerBlockEntity.D_RANGE), racks = value(FactoryControllerBlockEntity.D_RACKS);
        stat(g, INFO_X, INFO_Y + 26, Panel.Icon.RANGE, skin.dim(), range + " (" + racks + "/" + FactoryMonitor.MAX_RACKS + ")", skin.text(),
                List.of(Component.translatable("gui.singulo.factory_controller.range", range),
                        Component.translatable("gui.singulo.monitor.range.tip", racks, FactoryMonitor.MAX_RACKS, FactoryMonitor.RACK_RANGE,
                                FactoryMonitor.RACK_REACH)));
        // 電力（下の段のどの面からでも入る）
        int stored = value(FactoryControllerBlockEntity.D_ENERGY);
        statBar(g, INFO_X, INFO_Y + 37, Panel.Icon.BOLT, Panel.GLOW, INFO_W - 12, stored / (double) FactoryControllerBlockEntity.CAPACITY,
                Panel.GLOW, Panel.energyLines(stored, FactoryControllerBlockEntity.CAPACITY));
        // 面ごとの信号（emit で決めた強さ）
        int lo = value(FactoryControllerBlockEntity.D_OUT_LO), hi = value(FactoryControllerBlockEntity.D_OUT_HI);
        for (int i = 0; i < FACES.length; i++) {
            Direction f = FACES[i];
            int idx = f.get3DDataValue();
            int power = (idx < 3 ? lo >> (idx * 4) : hi >> ((idx - 3) * 4)) & 15;
            int fx = x + (i % 3) * (FACE_W + 2), fy = topPos + FACE_Y + (i / 3) * (FACE_H + 2);
            int glow = power == 0 ? 0xFF2A2F38 : 0xFF000000 | (Math.min(255, 90 + power * 11) << 16) | (power * 3 << 8) | (power * 2);
            g.fill(fx, fy, fx + FACE_W, fy + FACE_H, 0xFF14181E);
            g.fill(fx + 1, fy + 1, fx + FACE_W - 1, fy + FACE_H - 1, glow);
            String letter = f.getName().substring(0, 1).toUpperCase(java.util.Locale.ROOT);
            g.text(font, letter, fx + (FACE_W - font.width(letter)) / 2, fy + 2, power > 0 ? 0xFFFFFFFF : 0xFF8A94A0, false);
            area(fx - leftPos, fy - topPos, FACE_W, FACE_H, List.of(Component.translatable("gui.singulo.factory_controller.output",
                    Component.translatable("gui.singulo.factory_controller.face." + f.getName()), power)));
        }
    }

    private void drawFit(GuiGraphicsExtractor g, Component text, int x, int y, int max, int color) {
        if (font.width(text) <= max) {
            g.text(font, text, x, y, color, false);
            return;
        }
        int dots = font.width("…");
        g.text(font, net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(text, max - dots)), x, y, color, false);
        g.text(font, "…", x + max - dots, y, color, false);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (button == 0 && hasCard()) {
            if (Panel.inside(mouseX, mouseY, leftPos + EDIT_X, topPos + EDIT_Y, EDIT_W, BTN_H)) {
                ProgramEditorScreen.openForController(this, menu);
                return true;
            }
            if (Panel.inside(mouseX, mouseY, leftPos + RESTART_X, topPos + EDIT_Y, RESTART_W, BTN_H)) {
                send(FactoryControllerBlockEntity.BUTTON_RESTART);
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }
}
