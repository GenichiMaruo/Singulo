package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity;
import io.github.genichimaruo.singulo.energy.EnergyText;
import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.raid.LureBeaconMenu;
import io.github.genichimaruo.singulo.raid.RaidLog;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * 誘引ビーコンの画面（0.25.0）。左に誘引触媒の枠（下に段階）、まんなかに防衛戦のようすをアイコンと短い値で（波・ビーコンの耐久・
 * 次の波の数・次の波まで）、右にボタン（止まっているときは起動、防衛戦の間は撤収。撤収は2回押して決める）。
 * その下に報酬の枠（2段）。波を守り切るたびに報酬が入り、取り出すだけ。入りきらない数はツールチップに出す。
 * <p>右のレールの「記録」（0.26.0）で防衛記録の窓を開く: 最高到達波、方角ごとの突破・到達、波ごとの電力の最大、撃破数、直近の防衛戦。
 */
public class LureBeaconScreen extends FramedScreen<LureBeaconMenu> {
    /** ビーコンの灯の色（画面の差し色）。 */
    static final int AMBER = 0xFFFF9A50;
    private static final int RETREAT_CONFIRM_TICKS = 60;
    /** 撤収の確かめの残り（tick。0 なら確かめていない）。 */
    private int retreatArmed;
    private static final int LOG_ROW = GuiFrame.RAIL_HELP;
    private static final int LOG_W = 184, LOG_KILLERS = 4;
    private final Popup logPopup = new Popup("lure_beacon.log");

    /** サーバーから届いた防衛記録（いちばん新しい1つ。ワールドを出ると消す）。 */
    @Nullable
    private static BlockPos logPos;
    @Nullable
    private static RaidLog logView;

    /** 防衛記録が届いた（画面を開く前にも届く）。 */
    public static void receiveLog(BlockPos pos, CompoundTag tag) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        RaidLog parsed = new RaidLog();
        parsed.load(tag, mc.level.registryAccess());
        logPos = pos.immutable();
        logView = parsed;
    }

    static void clearLog() {
        logPos = null;
        logView = null;
    }

    @Nullable
    private RaidLog log() {
        return logView != null && menu.pos().equals(logPos) ? logView : null;
    }

    public LureBeaconScreen(LureBeaconMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, LureBeaconMenu.WIDTH, LureBeaconMenu.HEIGHT);
        skin = GuiSkin.android(AMBER);
    }

    private int v(int index) {
        return menu.value(index);
    }

    private boolean active() {
        return v(LureBeaconBlockEntity.D_STATE) != LureBeaconBlockEntity.IDLE;
    }

    /** 起動できないわけ（起動できれば null）。無効の設定はサーバーが確かめる。 */
    @Nullable
    private String problem() {
        boolean peaceful = minecraft != null && minecraft.level != null && minecraft.level.getDifficulty() == Difficulty.PEACEFUL;
        boolean stellarLocked = LureBeaconBlockEntity.stellarOf(menu.catalyst()) && v(LureBeaconBlockEntity.D_STELLAR_READY) == 0;
        return LureBeaconBlockEntity.problem(v(LureBeaconBlockEntity.D_STATE), LureBeaconBlockEntity.stageOf(menu.catalyst()), true, peaceful,
                stellarLocked);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (retreatArmed > 0) {
            retreatArmed--;
        }
        if (!active()) {
            retreatArmed = 0;
        }
    }

    // ------------------------------------------------------------------ ヘッダー

    @Override
    protected Panel.Status status() {
        if (active()) {
            return Panel.Status.RUN;
        }
        return Panel.Status.IDLE;
    }

    @Override
    protected int statusColor() {
        if (active()) {
            return GuiSkin.BAD;
        }
        return GuiSkin.IDLE;
    }

    @Override
    protected Component statusText() {
        int wave = v(LureBeaconBlockEntity.D_WAVE);
        if (active()) {
            return wave == 0 ? Component.translatable("gui.singulo.lure_beacon.state.first", v(LureBeaconBlockEntity.D_TIME_LEFT))
                    : Component.translatable("gui.singulo.lure_beacon.state.wave", wave);
        }
        return Component.translatable("gui.singulo.lure_beacon.state.idle");
    }

    // ------------------------------------------------------------------ 記録（右のレール）

    @Override
    protected boolean railUsed(int row) {
        return row == LOG_ROW;
    }

    @Override
    protected boolean railConnected(int row) {
        return row == LOG_ROW && logPopup.open;
    }

    @Override
    protected void drawRail(GuiGraphicsExtractor g, int row, int x, int y, boolean hover) {
        if (row == LOG_ROW) Panel.icon(g, x + 4, y + 4, Panel.Icon.STAR, logPopup.open ? skin.accent() : skin.text());
    }

    @Override
    protected boolean clickRail(int row, int button) {
        if (row != LOG_ROW || button != 0) return false;
        logPopup.open = !logPopup.open;
        return true;
    }

    @Override
    @Nullable
    protected Component railTooltip(int row) {
        return row == LOG_ROW ? Component.translatable("gui.singulo.lure_beacon.log") : null;
    }

    @Override
    protected List<Popup> popups() {
        return List.of(logPopup);
    }

    private static final int LOG_HEAD = 12, LOG_CELL = 11, LOG_CHART_H = 3 * LOG_CELL, LOG_LINE = 10;

    private int logHeight() {
        return Popup.BAR + 1 + 4 + LOG_HEAD + LOG_CHART_H + 5 + LOG_KILLERS * LOG_LINE + 4 + 12 + 4;
    }

    private void layoutLog() {
        int h = logHeight();
        logPopup.layout(leftPos, topPos, LOG_W, h, imageWidth + GuiFrame.RAIL_WIDTH + 2, 0, width, height);
    }

    /** 方角の枠の並び（3×3 の、まんなかを除く8つ。0 = 北から時計回り）→ 列と行。 */
    private static final int[][] SECTOR_CELL = {{1, 0}, {2, 0}, {2, 1}, {2, 2}, {1, 2}, {0, 2}, {0, 1}, {0, 0}};
    private static final String[] SECTOR_KEY = {"n", "ne", "e", "se", "s", "sw", "w", "nw"};

    private int compassX() {
        return logPopup.x + 4;
    }

    private int bodyTop() {
        return logPopup.bodyY() + 4;
    }

    private int chartX() {
        return compassX() + 3 * LOG_CELL + 6;
    }

    private int chartW() {
        return logPopup.x + logPopup.w - 4 - chartX();
    }

    private int sectorAt(double mx, double my) {
        int top = bodyTop() + LOG_HEAD;
        for (int i = 0; i < RaidLog.SECTORS; i++) {
            if (Panel.inside(mx, my, compassX() + SECTOR_CELL[i][0] * LOG_CELL, top + SECTOR_CELL[i][1] * LOG_CELL, LOG_CELL, LOG_CELL)) return i;
        }
        return -1;
    }

    private int waveAt(RaidLog log, double mx, double my) {
        int n = log.waves.size();
        if (n == 0 || !Panel.inside(mx, my, chartX(), bodyTop() + LOG_HEAD, chartW(), LOG_CHART_H)) return -1;
        return Math.min(n - 1, (int) ((mx - chartX()) * n / chartW()));
    }

    private int runAt(RaidLog log, double mx, double my) {
        int y = bodyTop() + LOG_HEAD + LOG_CHART_H + 5 + LOG_KILLERS * LOG_LINE + 4;
        for (int i = 0; i < log.history.size(); i++) {
            if (Panel.inside(mx, my, logPopup.x + 4 + i * 22, y, 20, 12)) return i;
        }
        return -1;
    }

    private static int[] sectorTotals(RaidLog log) {
        int[] sum = new int[RaidLog.SECTORS * 2];
        for (RaidLog.Wave w : log.waves) for (int i = 0; i < RaidLog.SECTORS; i++) {
            sum[i] += w.breaches[i];
            sum[RaidLog.SECTORS + i] += w.reaches[i];
        }
        return sum;
    }

    private static int endColor(int end) {
        return end == RaidLog.END_RETREAT ? GuiSkin.OK : end == RaidLog.END_LOST ? GuiSkin.BAD : GuiSkin.IDLE;
    }

    private void renderLog(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        g.pose().pushMatrix();
        g.pose().translate(0, 0);
        logPopup.draw(g, skin, mouseX, mouseY);
        RaidLog log = log();
        int x = logPopup.x + 4, y = bodyTop();
        if (log == null || log.runs == 0) {
            g.text(font, Component.translatable("gui.singulo.lure_beacon.log.empty"), x, y + 2, skin.dim(), false);
            g.pose().popMatrix();
            return;
        }
        // 見出し: 最高到達波（段階）と、防衛戦の回数
        Panel.icon(g, x, y + 1, Panel.Icon.STAR, 0xFFFFD060);
        g.text(font, Component.translatable("gui.singulo.lure_beacon.log.best", log.bestWave, log.bestStage), x + 10, y + 1, skin.text(), false);
        String runs = Component.translatable("gui.singulo.lure_beacon.log.runs", log.runs).getString();
        g.text(font, runs, logPopup.x + logPopup.w - 4 - font.width(runs), y + 1, skin.dim(), false);
        int top = y + LOG_HEAD;

        // 方角（突破は琥珀、到達は赤。濃いほど多い）
        int[] sum = sectorTotals(log);
        int most = 1;
        for (int i = 0; i < RaidLog.SECTORS; i++) most = Math.max(most, sum[i] + sum[RaidLog.SECTORS + i]);
        int hover = sectorAt(mouseX, mouseY);
        for (int i = 0; i < RaidLog.SECTORS; i++) {
            int cx = x + SECTOR_CELL[i][0] * LOG_CELL, cy = top + SECTOR_CELL[i][1] * LOG_CELL;
            Panel.well(g, skin, cx, cy, LOG_CELL - 1, LOG_CELL - 1);
            int total = sum[i] + sum[RaidLog.SECTORS + i];
            if (total > 0) {
                int alpha = 0x50 + 0xAF * total / most;
                int rgb = sum[RaidLog.SECTORS + i] > 0 ? 0xFF5050 : AMBER & 0xFFFFFF;
                g.fill(cx + 1, cy + 1, cx + LOG_CELL - 2, cy + LOG_CELL - 2, alpha << 24 | rgb);
            }
            if (i == hover) g.outline(cx - 1, cy - 1, LOG_CELL + 1, LOG_CELL + 1, Panel.GLOW);
        }
        Panel.icon(g, x + LOG_CELL + 1, top + LOG_CELL + 1, Panel.Icon.ORB, AMBER);

        // 波ごとの電力の最大（棒）
        int chartX = chartX(), chartW = chartW();
        Panel.well(g, skin, chartX, top, chartW, LOG_CHART_H - 1);
        long peak = 1;
        for (RaidLog.Wave w : log.waves) peak = Math.max(peak, w.peakFe);
        int n = log.waves.size(), hoverWave = waveAt(log, mouseX, mouseY);
        for (int i = 0; i < n; i++) {
            int bx0 = chartX + 1 + i * (chartW - 2) / n, bx1 = chartX + 1 + (i + 1) * (chartW - 2) / n - (n < 20 ? 1 : 0);
            int bh = (int) Math.round((LOG_CHART_H - 3) * (double) log.waves.get(i).peakFe / peak);
            if (bh > 0) g.fill(bx0, top + LOG_CHART_H - 2 - bh, Math.max(bx0 + 1, bx1), top + LOG_CHART_H - 2,
                    i == hoverWave ? Panel.GLOW : skin.accent());
        }

        // 撃破数の多い順
        int ky = top + LOG_CHART_H + 5;
        List<RaidLog.Killer> killers = new ArrayList<>(log.killers);
        killers.sort((a, b) -> Integer.compare(b.kills, a.kills));
        if (killers.isEmpty()) {
            g.text(font, Component.translatable("gui.singulo.lure_beacon.log.no_kills"), x, ky, skin.dim(), false);
        }
        for (int i = 0; i < Math.min(LOG_KILLERS, killers.size()); i++) {
            RaidLog.Killer k = killers.get(i);
            int line = ky + i * LOG_LINE;
            Panel.icon(g, x, line, k.kind == RaidLog.K_DEVICE ? Panel.Icon.BOLT : Panel.Icon.PERSON,
                    k.kind == RaidLog.K_PLAYER ? 0xFF8FD0FF : k.kind == RaidLog.K_GUARD ? GuiSkin.OK : AMBER);
            String kills = "×" + k.kills;
            int kw = font.width(kills);
            g.text(font, font.plainSubstrByWidth(k.name.getString(), logPopup.w - 22 - kw), x + 10, line, skin.text(), false);
            g.text(font, kills, logPopup.x + logPopup.w - 4 - kw, line, skin.text(), false);
        }

        // 直近の防衛戦（終わり方の色、到達した波）
        int hy = ky + LOG_KILLERS * LOG_LINE + 4;
        int hoverRun = runAt(log, mouseX, mouseY);
        for (int i = 0; i < log.history.size(); i++) {
            RaidLog.Run r = log.history.get(i);
            int rx = x + i * 22;
            Panel.well(g, skin, rx, hy, 20, 11);
            g.fill(rx + 1, hy + 9, rx + 19, hy + 10, endColor(r.end()));
            g.centeredText(font, String.valueOf(r.wave()), rx + 10, hy + 1, i == hoverRun ? Panel.GLOW : skin.text());
        }

        // 説明
        List<Component> tip = null;
        if (hover >= 0) {
            tip = List.of(Component.translatable("gui.singulo.lure_beacon.log.dir." + SECTOR_KEY[hover]),
                    Component.translatable("gui.singulo.lure_beacon.log.breaches", sum[hover]).withStyle(st -> st.withColor(AMBER)),
                    Component.translatable("gui.singulo.lure_beacon.log.reaches", sum[RaidLog.SECTORS + hover]).withStyle(st -> st.withColor(0xFFFF6060)));
        } else if (hoverWave >= 0) {
            RaidLog.Wave w = log.waves.get(hoverWave);
            int breaches = 0, reaches = 0;
            for (int i = 0; i < RaidLog.SECTORS; i++) {
                breaches += w.breaches[i];
                reaches += w.reaches[i];
            }
            tip = List.of(Component.translatable("gui.singulo.lure_beacon.state.wave", w.wave),
                    Component.translatable("gui.singulo.lure_beacon.log.peak", EnergyText.of(w.peakFe)),
                    Component.translatable("gui.singulo.lure_beacon.log.breaches", breaches).withStyle(st -> st.withColor(AMBER)),
                    Component.translatable("gui.singulo.lure_beacon.log.reaches", reaches).withStyle(st -> st.withColor(0xFFFF6060)));
        } else if (hoverRun >= 0) {
            RaidLog.Run r = log.history.get(hoverRun);
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable("gui.singulo.lure_beacon.log.run", r.stage(), r.wave()));
            if (r.stellar()) {
                lines.add(Component.translatable("gui.singulo.lure_beacon.log.stellar").withStyle(st -> st.withColor(0xFFB8E0FF)));
            } else if (r.threat()) {
                lines.add(Component.translatable("gui.singulo.lure_beacon.log.threat").withStyle(st -> st.withColor(0xFFFF6060)));
            }
            lines.add(Component.translatable("gui.singulo.lure_beacon.log.end." + r.end()).withStyle(st -> st.withColor(endColor(r.end()))));
            lines.add(Component.translatable("gui.singulo.lure_beacon.log.peak", EnergyText.of(r.peakFe())));
            lines.add(Component.translatable("gui.singulo.lure_beacon.log.kills", r.kills()));
            tip = lines;
        } else if (Panel.inside(mouseX, mouseY, x, top, 3 * LOG_CELL, LOG_CHART_H)) {
            tip = List.of(Component.translatable("gui.singulo.lure_beacon.log.dir_tip"));
        } else if (Panel.inside(mouseX, mouseY, chartX, top, chartW, LOG_CHART_H)) {
            tip = List.of(Component.translatable("gui.singulo.lure_beacon.log.chart_tip"));
        }
        if (tip != null) Panel.tooltip(g, font, tip, 200, mouseX, mouseY);
        g.pose().popMatrix();
    }

    // ------------------------------------------------------------------ ボタン

    private boolean overButton(double mx, double my) {
        return Panel.inside(mx, my, leftPos + LureBeaconMenu.BUTTON_X, topPos + LureBeaconMenu.BUTTON_Y,
                LureBeaconMenu.BUTTON_W, LureBeaconMenu.BUTTON_H);
    }

    private boolean overPreview(double mx, double my) {
        return Panel.inside(mx, my, leftPos + LureBeaconMenu.BUTTON_X, topPos + LureBeaconMenu.PREVIEW_Y,
                LureBeaconMenu.BUTTON_W, LureBeaconMenu.BUTTON_H);
    }

    private boolean overAt(double mx, double my, int y) {
        return Panel.inside(mx, my, leftPos + LureBeaconMenu.BUTTON_X, topPos + y, LureBeaconMenu.BUTTON_W, LureBeaconMenu.BUTTON_H);
    }

    /** 指揮官の報酬の枠 i の上か（選べるときだけ）。 */
    private int overChoice(double mx, double my) {
        if (v(LureBeaconBlockEntity.D_CHOICES) <= 0) return -1;
        for (int i = 0; i < LureBeaconBlockEntity.CHOICE_ITEMS.length; i++) {
            if (Panel.inside(mx, my, leftPos + LureBeaconMenu.CHOICE_X + i * 18, topPos + LureBeaconMenu.CHOICE_Y, 18, 18)) return i;
        }
        return -1;
    }

    private static ItemStack choiceItem(int i) {
        return new ItemStack(BuiltInRegistries.ITEM.getValue(io.github.genichimaruo.singulo.Singulo.id(LureBeaconBlockEntity.CHOICE_ITEMS[i])));
    }

    private boolean previewOn() {
        return v(LureBeaconBlockEntity.D_PREVIEW) != 0;
    }

    private void press(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        int button = event.button();
        layoutLog();
        if (logPopup.open && (logPopup.clickChrome(mx, my) || logPopup.contains(mx, my))) {
            return true;                                  // 窓の中のクリックは下の画面に届かない
        }
        if (button == 0 && overButton(mx, my)) {
            if (active()) {
                if (retreatArmed > 0) {
                    retreatArmed = 0;
                    press(LureBeaconBlockEntity.BUTTON_RETREAT);
                } else {
                    retreatArmed = RETREAT_CONFIRM_TICKS;
                }
                return true;
            }
            if (problem() == null) {
                press(LureBeaconBlockEntity.BUTTON_START);
                return true;
            }
        }
        if (button == 0 && overPreview(mx, my)) {
            press(LureBeaconBlockEntity.BUTTON_PREVIEW);
            return true;
        }
        if ((button == 0 || button == 1) && overAt(mx, my, LureBeaconMenu.ZONE_Y) && !active()) {
            press(button == 0 ? LureBeaconBlockEntity.BUTTON_ZONE_UP : LureBeaconBlockEntity.BUTTON_ZONE_DOWN);
            return true;
        }
        if (button == 0 && overAt(mx, my, LureBeaconMenu.MARKS_Y) && v(LureBeaconBlockEntity.D_MARKS) > 0) {
            press(LureBeaconBlockEntity.BUTTON_CLEAR_MARKS);
            return true;
        }
        int choice = overChoice(mx, my);
        if (button == 0 && choice >= 0) {
            press(LureBeaconBlockEntity.BUTTON_CHOOSE + choice);
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    // ------------------------------------------------------------------ 描画

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        clearStats();
        drawFrame(g, mouseX, mouseY);
        int x = leftPos, y = topPos;
        // 触媒の枠と、その段階
        var slot = menu.getSlot(0);
        ghostSlot(g, x + slot.x, y + slot.y, slot, catalystItem(2));
        int shownStage = active() ? v(LureBeaconBlockEntity.D_STAGE) : LureBeaconBlockEntity.stageOf(menu.catalyst());
        if (shownStage > 0) {
            g.centeredText(font, Component.translatable("gui.singulo.lure_beacon.stage", shownStage), x + slot.x + 8, y + slot.y + 22, AMBER);
        }
        area(slot.x - 1, slot.y - 1, 18, 32, slot.hasItem() ? List.of() : List.of(
                Component.translatable("gui.singulo.lure_beacon.tip.catalyst"),
                Component.translatable("gui.singulo.lure_beacon.tip.catalyst_stage").withStyle(s -> s.withColor(0xFFC8C8C8))));

        // ようす
        int sx = LureBeaconMenu.STATS_X, sy = LureBeaconMenu.STATS_Y, pitch = STAT_PITCH + 2;
        int wave = v(LureBeaconBlockEntity.D_WAVE);
        String dash = "—";
        stat(g, sx, sy, Panel.Icon.RANGE, AMBER, active() && wave > 0 ? Component.translatable("gui.singulo.lure_beacon.state.wave", wave).getString() : dash,
                skin.text(), List.of(Component.translatable("gui.singulo.lure_beacon.tip.wave")));
        int integrity = active() ? v(LureBeaconBlockEntity.D_INTEGRITY) : LureBeaconBlockEntity.MAX_INTEGRITY;
        double frac = integrity / (double) LureBeaconBlockEntity.MAX_INTEGRITY;
        statBar(g, sx, sy + pitch, Panel.Icon.ORB, AMBER, 50, frac, frac > 0.5 ? GuiSkin.OK : frac > 0.25 ? GuiSkin.WARN : GuiSkin.BAD,
                List.of(Component.translatable("gui.singulo.lure_beacon.tip.integrity", integrity, LureBeaconBlockEntity.MAX_INTEGRITY)));
        int next = v(LureBeaconBlockEntity.D_NEXT_COUNT);
        stat(g, sx, sy + 2 * pitch, Panel.Icon.PERSON, skin.dim(), active() ? String.valueOf(next) : dash, skin.text(),
                List.of(Component.translatable("gui.singulo.lure_beacon.tip.next_count", next)));
        int time = active() ? v(LureBeaconBlockEntity.D_TIME_LEFT) : 0;
        stat(g, sx, sy + 3 * pitch, Panel.Icon.HOURGLASS, skin.dim(), time > 0 ? time + "s" : dash, skin.text(),
                List.of(Component.translatable("gui.singulo.lure_beacon.tip.time")));

        // ボタン（起動か撤収）
        int bx = x + LureBeaconMenu.BUTTON_X, by = y + LureBeaconMenu.BUTTON_Y;
        Component label;
        Panel.Press state;
        if (active()) {
            label = Component.translatable(retreatArmed > 0 ? "gui.singulo.lure_beacon.button.retreat_confirm" : "gui.singulo.lure_beacon.button.retreat");
            state = retreatArmed > 0 ? Panel.Press.ON : overButton(mouseX, mouseY) ? Panel.Press.HOVER : Panel.Press.NORMAL;
        } else {
            label = Component.translatable("gui.singulo.lure_beacon.button.start");
            state = problem() != null ? Panel.Press.DISABLED : overButton(mouseX, mouseY) ? Panel.Press.HOVER : Panel.Press.NORMAL;
        }
        Panel.labelButton(g, font, skin, bx, by, LureBeaconMenu.BUTTON_W, LureBeaconMenu.BUTTON_H, label, state);
        // 降下範囲のホログラム（点いている間は押されたまま）
        Panel.labelButton(g, font, skin, bx, y + LureBeaconMenu.PREVIEW_Y, LureBeaconMenu.BUTTON_W, LureBeaconMenu.BUTTON_H,
                Component.translatable("gui.singulo.lure_beacon.button.preview"),
                previewOn() ? Panel.Press.ON : overPreview(mouseX, mouseY) ? Panel.Press.HOVER : Panel.Press.NORMAL);
        // 壊せる区画の半径（防衛戦の間は変えられない）と、建て直しの印を消す
        Panel.labelButton(g, font, skin, bx, y + LureBeaconMenu.ZONE_Y, LureBeaconMenu.BUTTON_W, LureBeaconMenu.BUTTON_H,
                Component.translatable("gui.singulo.lure_beacon.button.zone", v(LureBeaconBlockEntity.D_ZONE)),
                active() ? Panel.Press.DISABLED : overAt(mouseX, mouseY, LureBeaconMenu.ZONE_Y) ? Panel.Press.HOVER : Panel.Press.NORMAL);
        int marks = v(LureBeaconBlockEntity.D_MARKS);
        Panel.labelButton(g, font, skin, bx, y + LureBeaconMenu.MARKS_Y, LureBeaconMenu.BUTTON_W, LureBeaconMenu.BUTTON_H,
                Component.translatable("gui.singulo.lure_beacon.button.clear_marks"),
                marks == 0 ? Panel.Press.DISABLED : overAt(mouseX, mouseY, LureBeaconMenu.MARKS_Y) ? Panel.Press.HOVER : Panel.Press.NORMAL);
        // 指揮官の報酬: 選べる防衛素材
        if (v(LureBeaconBlockEntity.D_CHOICES) > 0) {
            for (int i = 0; i < LureBeaconBlockEntity.CHOICE_ITEMS.length; i++) {
                int cx = x + LureBeaconMenu.CHOICE_X + i * 18, cy = y + LureBeaconMenu.CHOICE_Y;
                Panel.slot(g, skin, cx + 1, cy + 1);
                if (overChoice(mouseX, mouseY) == i) {
                    g.fill(cx + 1, cy + 1, cx + 17, cy + 17, 0x60FFD060);
                }
                g.item(choiceItem(i), cx + 1, cy + 1);
            }
        }

        // 報酬の枠と、入りきらずに待っている数
        for (int i = 0; i < LureBeaconBlockEntity.REWARD_SLOTS; i++) {
            var s = menu.getSlot(1 + i);
            Panel.slot(g, skin, x + s.x, y + s.y);
        }
        int waiting = v(LureBeaconBlockEntity.D_WAITING);
        int ry = LureBeaconMenu.REWARD_Y - 11;
        stat(g, LureBeaconMenu.REWARD_X, ry, Panel.Icon.STAR, 0xFFFFD060, waiting > 0 ? "+" + waiting : "",
                waiting > 0 ? GuiSkin.WARN : skin.text(), waiting > 0
                        ? List.of(Component.translatable("gui.singulo.lure_beacon.tip.rewards"),
                                Component.translatable("gui.singulo.lure_beacon.tip.waiting", waiting).withStyle(s -> s.withColor(0xFFFF9A50)))
                        : List.of(Component.translatable("gui.singulo.lure_beacon.tip.rewards")));
    }

    private static ItemStack catalystItem(int stage) {
        return new ItemStack(BuiltInRegistries.ITEM.getValue(io.github.genichimaruo.singulo.Singulo.id("lure_catalyst_" + stage)));
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        return logPopup.drag(leftPos, topPos, event.x(), event.y()) || super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        return logPopup.release() || super.mouseReleased(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        layoutLog();
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        if (logPopup.open) {
            renderLog(g, mouseX, mouseY);
        }
        if (overPopup(mouseX, mouseY)) {
            return;
        }
        extractTooltip(g, mouseX, mouseY);
        if (hoveredSlot != null && hoveredSlot.hasItem() || renderFrameTooltips(g, mouseX, mouseY) || renderStatTooltips(g, mouseX, mouseY)) {
            return;
        }
        if (overButton(mouseX, mouseY)) {
            List<Component> lines = new ArrayList<>();
            if (active()) {
                lines.add(Component.translatable("gui.singulo.lure_beacon.tip.retreat"));
            } else {
                lines.add(Component.translatable("gui.singulo.lure_beacon.tip.start"));
                String p = problem();
                if (p != null && !p.equals("active")) {
                    lines.add(Component.translatable("gui.singulo.lure_beacon.problem." + p)
                            .withStyle(s -> s.withColor(0xFFFF9A50)));
                }
            }
            Panel.tooltip(g, font, lines, 200, mouseX, mouseY);
        } else if (overAt(mouseX, mouseY, LureBeaconMenu.ZONE_Y)) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable("gui.singulo.lure_beacon.tip.zone", v(LureBeaconBlockEntity.D_ZONE)));
            if (active()) {
                lines.add(Component.translatable("gui.singulo.lure_beacon.tip.zone_locked").withStyle(s -> s.withColor(0xFFFF9A50)));
            }
            Panel.tooltip(g, font, lines, 200, mouseX, mouseY);
        } else if (overAt(mouseX, mouseY, LureBeaconMenu.MARKS_Y)) {
            Panel.tooltip(g, font, List.of(Component.translatable("gui.singulo.lure_beacon.tip.clear_marks", v(LureBeaconBlockEntity.D_MARKS))),
                    200, mouseX, mouseY);
        } else if (overChoice(mouseX, mouseY) >= 0) {
            ItemStack item = choiceItem(overChoice(mouseX, mouseY));
            Panel.tooltip(g, font, List.of(item.getHoverName(), Component.translatable("gui.singulo.lure_beacon.tip.choices",
                    v(LureBeaconBlockEntity.D_CHOICES), LureBeaconBlockEntity.CHOICE_COUNT).withStyle(s -> s.withColor(0xFFFFD060))),
                    200, mouseX, mouseY);
        } else if (overPreview(mouseX, mouseY)) {
            Panel.tooltip(g, font, List.of(Component.translatable("gui.singulo.lure_beacon.tip.preview",
                    (int) LureBeaconBlockEntity.DROP_MIN, (int) LureBeaconBlockEntity.DROP_MAX,
                    (int) io.github.genichimaruo.singulo.raid.RaidAssaultGoal.REACH)), 200, mouseX, mouseY);
        }
    }
}
