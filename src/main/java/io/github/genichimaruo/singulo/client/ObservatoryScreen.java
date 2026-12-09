package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.astro.ObservatoryBlockEntity;
import io.github.genichimaruo.singulo.astro.ObservatoryMenu;
import io.github.genichimaruo.singulo.astro.SpaceRecords;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;

/**
 * 天文観測所の画面（0.26.0）。上の段に銀河の形・大きな銀河・重力波の記録、次の段に月の満ち欠けの記録（集めたものは明るい）。
 * その下に今の観測と進み具合、いちばん下に合わせる形のボタン（記録した形だけ押せる）。数と説明は重ねると出る。
 */
public class ObservatoryScreen extends FramedScreen<ObservatoryMenu> {
    private static final int X0 = 12, ROW1 = 24, CELL = 20, GAP = 22, ROW2 = 48, MOON = 16, MOON_GAP = 20;
    private static final int TARGET_Y = 70, BAR_Y = 81, BAR_W = 152, TUNE_Y = 92, TUNE_W = 20, TUNE_H = 18;
    private static final int LIT = 0xFF9FE8FF, MOON_LIT = 0xFFF2EBC8, DIM = 0xFF3A434F, GOLD = 0xFFFFD27A;
    /** 上の段に並べる記録（5つの形・大きな銀河・重力波）。 */
    private static final int[] TOP = {0, 1, 2, 3, 4, SpaceRecords.GRAND, SpaceRecords.GRAVITY_WAVE};

    private static final String[][] GLYPHS = {
            {"..xxxx.", ".x....x", "x..xx.x", "x.x..x.", "x.x....", ".x..x..", "..xx..."},   // 渦巻
            {"xx.....", "..x....", "..xxx..", "...x...", "..xxx..", "....x..", ".....xx"},   // 棒渦巻
            {"..xxx..", ".xxxxx.", "xxxxxxx", "xxxxxxx", "xxxxxxx", ".xxxxx.", "..xxx.."},   // 楕円
            {"..xxx..", ".x...x.", "x.....x", "x..x..x", "x.....x", ".x...x.", "..xxx.."},   // 環
            {"x...xx.", ".x..xx.", "...x...", "xx....x", "xx.x...", "....xx.", ".x..xx."},   // 不規則
            {"...x...", "...x...", ".xxxxx.", "xxxxxxx", ".xxxxx.", "..x.x..", ".x...x."},   // 大きな銀河
            {".......", "..x....", ".x.x...", "x...x.x", ".....x.", ".......", "......."},   // 重力波
    };

    public ObservatoryScreen(ObservatoryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, ObservatoryMenu.WIDTH, ObservatoryMenu.HEIGHT);
    }

    private int value(int i) {
        return menu.value(i);
    }

    private boolean has(int record) {
        return (value(ObservatoryBlockEntity.D_RECORDS) & (1 << record)) != 0;
    }

    private void send(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    // ------------------------------------------------------------------ ヘッダー

    @Override
    protected Boolean powered() {
        return value(ObservatoryBlockEntity.D_ENABLED) != 0;
    }

    @Override
    protected void togglePower() {
        send(ObservatoryBlockEntity.BUTTON_TOGGLE);
    }

    @Override
    protected Panel.Status status() {
        return switch (value(ObservatoryBlockEntity.D_STATUS)) {
            case ObservatoryBlockEntity.S_OBSERVING -> Panel.Status.RUN;
            case ObservatoryBlockEntity.S_UNFORMED, ObservatoryBlockEntity.S_NO_POWER -> Panel.Status.WARN;
            case ObservatoryBlockEntity.S_OFF -> Panel.Status.OFF;
            default -> value(ObservatoryBlockEntity.D_TUNED) != 0 ? Panel.Status.RUN : Panel.Status.IDLE;
        };
    }

    @Override
    protected Component statusText() {
        return Component.translatable("gui.singulo.observatory.status." + value(ObservatoryBlockEntity.D_STATUS),
                value(ObservatoryBlockEntity.D_PROGRESS) * 100 / ObservatoryBlockEntity.OBSERVE_TICKS);
    }

    @Override
    protected int statusColor() {
        return switch (value(ObservatoryBlockEntity.D_STATUS)) {
            case ObservatoryBlockEntity.S_OBSERVING, ObservatoryBlockEntity.S_DONE -> GuiSkin.OK;
            case ObservatoryBlockEntity.S_UNFORMED, ObservatoryBlockEntity.S_NO_POWER -> GuiSkin.WARN;
            default -> GuiSkin.IDLE;
        };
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
        // 形・大きな銀河・重力波
        for (int i = 0; i < TOP.length; i++) {
            int r = TOP[i];
            int cx = x + X0 + i * GAP, cy = y + ROW1;
            Panel.well(g, skin, cx, cy, CELL, CELL);
            glyph(g, cx + 3, cy + 3, GLYPHS[i], has(r) ? (r == SpaceRecords.GRAND ? GOLD : LIT) : DIM);
            area(X0 + i * GAP, ROW1, CELL, CELL, recordTip(r));
        }
        stat(g, X0 + TOP.length * GAP + 2, ROW1 + 6, Panel.Icon.STAR, GuiSkin.IDLE, String.valueOf(value(ObservatoryBlockEntity.D_CATALOG)),
                0xFFE6E8EE, List.of(Component.translatable("gui.singulo.observatory.catalog", value(ObservatoryBlockEntity.D_CATALOG),
                        SpaceRecords.CATALOG_MAX)));
        // 月の満ち欠け
        for (int phase = 0; phase < SpaceRecords.MOON_PHASES; phase++) {
            int r = SpaceRecords.MOON + phase;
            int cx = x + X0 + phase * MOON_GAP, cy = y + ROW2;
            Panel.well(g, skin, cx, cy, MOON, MOON);
            moon(g, cx + MOON / 2, cy + MOON / 2, phase, has(r));
            area(X0 + phase * MOON_GAP, ROW2, MOON, MOON, recordTip(r));
        }
        int count = Integer.bitCount(value(ObservatoryBlockEntity.D_RECORDS));
        stat(g, X0 + SpaceRecords.MOON_PHASES * MOON_GAP + 2, ROW2 + 4, Panel.Icon.INFO, GuiSkin.IDLE, count + "/" + SpaceRecords.COUNT,
                0xFFE6E8EE, List.of(Component.translatable("gui.singulo.observatory.records", count, SpaceRecords.COUNT)));
        drawObservation(g);
        drawTuning(g, mouseX, mouseY);
    }

    private List<Component> recordTip(int record) {
        List<Component> tip = new ArrayList<>();
        tip.add(SpaceRecords.name(record));
        tip.add(Component.translatable(has(record) ? "gui.singulo.observatory.recorded" : "gui.singulo.observatory.missing")
                .withStyle(s -> s.withColor(has(record) ? GuiSkin.OK : GuiSkin.IDLE)));
        if (record < SpaceRecords.FORMS) {
            tip.add(Component.translatable("gui.singulo.observatory.form.hint", effectName(record)).withStyle(s -> s.withColor(GuiSkin.IDLE)));
        } else {
            tip.add(Component.translatable("gui.singulo.observatory.record." + (record >= SpaceRecords.MOON && record < SpaceRecords.MOON
                    + SpaceRecords.MOON_PHASES ? "moon" : record) + ".hint").withStyle(s -> s.withColor(GuiSkin.IDLE)));
        }
        return tip;
    }

    private static Component effectName(int form) {
        return Component.translatable(ObservatoryBlockEntity.effect(form).value().getDescriptionId());
    }

    /** 今の観測と進み具合、蓄電。 */
    private void drawObservation(GuiGraphicsExtractor g) {
        int x = leftPos, y = topPos;
        int target = value(ObservatoryBlockEntity.D_TARGET);
        int status = value(ObservatoryBlockEntity.D_STATUS);
        Component what;
        if (target >= ObservatoryBlockEntity.TARGET_MOON) {
            what = Component.translatable("gui.singulo.observatory.target.moon",
                    Component.translatable("gui.singulo.observatory.moon." + (target - ObservatoryBlockEntity.TARGET_MOON)));
        } else if (target > 0) {
            what = Component.translatable("gui.singulo.observatory.target.galaxy",
                    Component.translatable("galaxy.singulo.form." + SpaceRecords.FORM_IDS[Mth.clamp(target - 1, 0, 4)]));
        } else {
            what = Component.translatable("gui.singulo.observatory.target.none");
        }
        g.text(font, what, x + X0, y + TARGET_Y, target > 0 && status == ObservatoryBlockEntity.S_OBSERVING ? 0xFFE6E8EE : GuiSkin.IDLE, false);
        Panel.well(g, skin, x + X0, y + BAR_Y, BAR_W, 5);
        int filled = value(ObservatoryBlockEntity.D_PROGRESS) * BAR_W / ObservatoryBlockEntity.OBSERVE_TICKS;
        if (filled > 0) {
            g.fill(x + X0, y + BAR_Y, x + X0 + filled, y + BAR_Y + 5, LIT);
            Panel.glass(g, x + X0, y + BAR_Y, filled, 5);
        }
        area(X0, TARGET_Y, BAR_W, 17, List.of(statusText(), Component.translatable("gui.singulo.observatory.observe.tip",
                ObservatoryBlockEntity.OBSERVE_TICKS / 20, String.format("%,d", ObservatoryBlockEntity.OBSERVE_FE))));
        int energy = value(ObservatoryBlockEntity.D_ENERGY);
        statBar(g, X0 + BAR_W + 4, BAR_Y - 2, Panel.Icon.BOLT, GuiSkin.IDLE, 24, energy * 1000.0 / ObservatoryBlockEntity.CAPACITY, GOLD,
                List.of(Component.translatable("gui.singulo.observatory.energy", String.format("%,d", energy * 1000L),
                        String.format("%,d", ObservatoryBlockEntity.CAPACITY))));
    }

    /** 合わせる形のボタン（外す・5つの形）と、効果の範囲。 */
    private void drawTuning(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        int tune = value(ObservatoryBlockEntity.D_TUNE);
        boolean tuned = value(ObservatoryBlockEntity.D_TUNED) != 0;
        for (int i = 0; i <= SpaceRecords.FORMS; i++) {
            int bx = x + X0 + i * GAP, by = y + TUNE_Y;
            boolean usable = i == 0 || has(i - 1);
            boolean over = usable && Panel.inside(mouseX, mouseY, bx, by, TUNE_W, TUNE_H);
            Panel.Press press = !usable ? Panel.Press.DISABLED : tune == i ? Panel.Press.ON : over ? Panel.Press.HOVER : Panel.Press.NORMAL;
            int d = Panel.button(g, skin, bx, by, TUNE_W, TUNE_H, press);
            if (i == 0) {
                g.text(font, "✕", bx + 7, by + 5 + d, usable ? 0xFFFFFFFF : GuiSkin.IDLE, false);
                area(X0 + i * GAP, TUNE_Y, TUNE_W, TUNE_H, List.of(Component.translatable("gui.singulo.observatory.tune.none")));
            } else {
                glyph(g, bx + 3, by + 2 + d, GLYPHS[i - 1], !usable ? DIM : tune == i && tuned ? LIT : 0xFFE6E8EE);
                List<Component> tip = new ArrayList<>();
                tip.add(Component.translatable("gui.singulo.observatory.tune", Component.translatable("galaxy.singulo.form." + SpaceRecords.FORM_IDS[i - 1])));
                tip.add(Component.translatable("gui.singulo.observatory.tune.tip", effectName(i - 1), range(),
                        String.format("%,d", ObservatoryBlockEntity.TUNE_FE)).withStyle(s -> s.withColor(GuiSkin.IDLE)));
                if (!usable) tip.add(Component.translatable("gui.singulo.observatory.tune.locked").withStyle(s -> s.withColor(GuiSkin.WARN)));
                area(X0 + i * GAP, TUNE_Y, TUNE_W, TUNE_H, tip);
            }
        }
        stat(g, X0 + (SpaceRecords.FORMS + 1) * GAP + 2, TUNE_Y + 5, Panel.Icon.RANGE, tuned ? GuiSkin.OK : GuiSkin.IDLE, String.valueOf(range()),
                0xFFE6E8EE, List.of(Component.translatable("gui.singulo.observatory.range", range(), ObservatoryBlockEntity.GRAND_RANGE)));
    }

    private int range() {
        return has(SpaceRecords.GRAND) ? ObservatoryBlockEntity.GRAND_RANGE : ObservatoryBlockEntity.RANGE;
    }

    /** 7×7 の点の絵を、2倍の大きさで描く。 */
    private static void glyph(GuiGraphicsExtractor g, int x, int y, String[] rows, int color) {
        for (int r = 0; r < rows.length; r++) {
            for (int c = 0; c < rows[r].length(); c++) {
                if (rows[r].charAt(c) == 'x') g.fill(x + c * 2, y + r * 2, x + c * 2 + 2, y + r * 2 + 2, color);
            }
        }
    }

    /** 月の満ち欠け（0 満月、4 新月。1〜3 は欠けていき左が明るく、5〜7 は満ちていき右が明るい）。 */
    private static void moon(GuiGraphicsExtractor g, int cx, int cy, int phase, boolean lit) {
        int r = 6;
        float k = Mth.cos(phase * Mth.PI / 4);
        boolean waning = phase >= 1 && phase <= 3;
        for (int dy = -r; dy < r; dy++) {
            for (int dx = -r; dx < r; dx++) {
                float px = dx + 0.5F, py = dy + 0.5F;
                if (px * px + py * py > r * r) continue;
                float w = Mth.sqrt(r * r - py * py);
                boolean bright = waning ? px <= w * k : px >= -w * k;
                int c = !lit ? (bright ? 0xFF4A5462 : 0xFF2A313A) : bright ? MOON_LIT : 0xFF39414C;
                g.fill(cx + dx, cy + dy, cx + dx + 1, cy + dy + 1, c);
            }
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (button == 0) {
            for (int i = 0; i <= SpaceRecords.FORMS; i++) {
                if ((i == 0 || has(i - 1)) && Panel.inside(mouseX, mouseY, leftPos + X0 + i * GAP, topPos + TUNE_Y, TUNE_W, TUNE_H)) {
                    send(ObservatoryBlockEntity.BUTTON_TUNE + i);
                    if (minecraft != null) minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }
}
