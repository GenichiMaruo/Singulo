package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.energy.EnergyText;
import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.monitor.FactoryMonitor;
import io.github.genichimaruo.singulo.monitor.FactoryMonitorBlockEntity;
import io.github.genichimaruo.singulo.network.MonitorRequestPayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * 工場モニターの画面（0.21.0。机のモニターを使うと開く）。上に電力（発電・消費・蓄電）、中ほどに止まっている装置の一覧
 * （近い順。名前・理由・方角と距離。ホイールで送る）、下にドローンのまとめ。開いている間、毎秒サーバーに新しいまとめを頼む。
 * 0.26.0 から、中ほどを「記録」に切り替えると、モニターが5秒ごとに残した電力と困りごとのグラフが出る。
 */
public final class FactoryMonitorScreen extends Screen {
    private static final int W = 248, H = 200, ROW = 18, ROWS = 6;
    private static final int LIST_Y = 62, DRONE_Y = LIST_Y + ROWS * ROW + 6, DRONE_H = 16;
    private final GuiSkin skin = GuiSkin.STANDARD;
    private FactoryMonitor.Snapshot snapshot;
    private int scroll;
    private int ticks;
    /** 中ほどに記録のグラフを出すか（画面を開き直すと一覧に戻る）。 */
    private boolean graph;

    private FactoryMonitorScreen(FactoryMonitor.Snapshot snapshot) {
        super(Component.translatable("gui.singulo.monitor.title"));
        this.snapshot = snapshot;
    }

    /** サーバーからまとめが届いた: open なら開き、そうでなければ同じモニターの画面を開いているときだけ新しくする。 */
    public static void receive(FactoryMonitor.Snapshot snapshot, boolean open) {
        Minecraft mc = Minecraft.getInstance();
        if (open) {
            mc.setScreen(new FactoryMonitorScreen(snapshot));
        } else if (mc.screen instanceof FactoryMonitorScreen screen && screen.snapshot.monitor().equals(snapshot.monitor())) {
            screen.snapshot = snapshot;
            screen.scroll = Math.min(screen.scroll, screen.maxScroll());
        }
    }

    private int left() {
        return (width - W) / 2;
    }

    private int top() {
        return (height - H) / 2;
    }

    private int maxScroll() {
        return Math.max(0, snapshot.stalled().size() - ROWS);
    }

    @Override
    public void tick() {
        if (++ticks % 20 == 0) {
            ClientPacketDistributor.sendToServer(new MonitorRequestPayload(snapshot.monitor()));
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
        scroll = Mth.clamp(scroll - (int) Math.signum(dy), 0, maxScroll());
        return true;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        Panel.frame(g, skin, x, y, W, H);
        Panel.header(g, skin, x, y, W);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        FactoryMonitor.Snapshot s = snapshot;
        g.text(font, title, x + 8, y + 6, skin.text(), false);
        Component range = Component.translatable("gui.singulo.monitor.range", s.range());
        int rangeX = x + W - 8 - font.width(range);
        g.text(font, range, rangeX, y + 6, skin.dim(), false);
        List<Component> tip = null;
        if (Panel.inside(mouseX, mouseY, rangeX, y + 4, font.width(range), 10)) {
            tip = List.of(Component.translatable("gui.singulo.monitor.range.tip", s.racks(), FactoryMonitor.MAX_RACKS, FactoryMonitor.RACK_RANGE,
                    FactoryMonitor.RACK_REACH));
        }

        // 電力: 発電・消費・蓄電
        int bw = (W - 14 - 8) / 3;
        int by = y + 22;
        String[] heads = {"produce", "consume", "stored"};
        for (int i = 0; i < 3; i++) {
            int bx = x + 7 + i * (bw + 4);
            Panel.inset(g, skin, bx, by, bw, 30, skin.fill());
            g.text(font, Component.translatable("gui.singulo.monitor." + heads[i]), bx + 4, by + 4, 0xFFC8D0D8, false);
            String value = switch (i) {
                case 0 -> "+" + EnergyText.of(s.produce()) + " FE/t";
                case 1 -> "-" + EnergyText.of(s.consume()) + " FE/t";
                default -> EnergyText.of(s.stored()) + " FE";
            };
            int color = i == 0 ? GuiSkin.OK : i == 1 ? (s.consume() > s.produce() ? GuiSkin.WARN : 0xFFFFFFFF) : 0xFFFFFFFF;
            fitted(g, value, bx + 4, by + 16, bw - 8, color);
            if (i == 2 && s.capacity() > 0) {
                Panel.gauge(g, skin, bx + 3, by + 26, bw - 6, 2, (double) s.stored() / s.capacity(), GuiSkin.OK);
                if (Panel.inside(mouseX, mouseY, bx, by, bw, 30)) {
                    tip = Panel.energyLines(s.stored(), s.capacity());
                }
            }
        }

        // 止まっている装置（または記録のグラフ）
        int ly = y + LIST_Y;
        Component stalledLabel = Component.translatable("gui.singulo.monitor.stalled", s.stalled().size());
        g.text(font, stalledLabel, x + 8, ly - 10, graph ? skin.dim() : skin.text(), false);
        Component tab = Component.translatable(graph ? "gui.singulo.monitor.tab.list" : "gui.singulo.monitor.tab.graph");
        int tabX = x + 8 + font.width(stalledLabel) + 8, tabW = font.width(tab) + 8;
        boolean overTab = Panel.inside(mouseX, mouseY, tabX, ly - 12, tabW, 11);
        g.fill(tabX, ly - 12, tabX + tabW, ly - 1, overTab ? 0x40FFFFFF : 0x20FFFFFF);
        g.text(font, tab, tabX + 4, ly - 10, overTab ? 0xFFFFFFFF : skin.glow(), false);
        if (overTab) {
            tip = List.of(tab, Component.translatable("gui.singulo.monitor.tab.tip", FactoryMonitorBlockEntity.SAMPLE_TICKS / 20,
                    FactoryMonitorBlockEntity.HISTORY * FactoryMonitorBlockEntity.SAMPLE_TICKS / 20 / 60).withStyle(st -> st.withColor(0xFF8A949E)));
        }
        Component count = Component.translatable("gui.singulo.monitor.machines", s.machines(), s.running());
        g.text(font, count, x + W - 8 - font.width(count), ly - 10, skin.dim(), false);
        Panel.inset(g, skin, x + 7, ly, W - 14, ROWS * ROW + 2, skin.fill());
        if (graph) {
            List<Component> graphTip = drawHistory(g, s.history(), x + 8, ly + 1, W - 16, ROWS * ROW, mouseX, mouseY);
            if (graphTip != null) tip = graphTip;
        } else if (s.stalled().isEmpty()) {
            Component none = Component.translatable("gui.singulo.monitor.none");
            g.text(font, none, x + W / 2 - font.width(none) / 2, ly + ROWS * ROW / 2 - 4, GuiSkin.OK, false);
        }
        for (int row = 0; !graph && row < ROWS && scroll + row < s.stalled().size(); row++) {
            FactoryMonitor.Stalled e = s.stalled().get(scroll + row);
            int ry = ly + 1 + row * ROW;
            if (row % 2 == 1) {
                g.fill(x + 8, ry, x + W - 8, ry + ROW, 0x18FFFFFF);
            }
            g.item(e.icon(), x + 9, ry + 1);
            Component where = where(s.monitor(), e.pos());
            int whereX = x + W - 10 - font.width(where);
            g.text(font, where, whereX, ry + 5, 0xFFA8B4C0, false);
            int textX = x + 28;
            int nameW = 78;
            String name = clip(e.icon().getHoverName().getString(), nameW);
            g.text(font, name, textX, ry + 5, 0xFFFFFFFF, false);
            int reasonX = textX + nameW + 4;
            String reason = clip(e.reason().getString(), whereX - 4 - reasonX);
            g.text(font, reason, reasonX, ry + 5, color(e.state()), false);
            if (Panel.inside(mouseX, mouseY, x + 8, ry, W - 16, ROW)) {
                tip = List.of(e.icon().getHoverName(), e.reason().copy().withStyle(st -> st.withColor(color(e.state()))),
                        Component.translatable("gui.singulo.monitor.at", e.pos().getX(), e.pos().getY(), e.pos().getZ())
                                .withStyle(st -> st.withColor(0xFF8A949E)));
            }
        }
        if (!graph && maxScroll() > 0) {
            int track = ROWS * ROW;
            int knob = Math.max(8, track * ROWS / s.stalled().size());
            int ky = ly + 1 + (track - knob) * scroll / maxScroll();
            g.fill(x + W - 9, ky, x + W - 8, ky + knob, 0xFF9DA8B2);
        }

        // ドローン
        int dy = y + DRONE_Y;
        var totals = s.droneTotals();
        // 1行の記号: ステーションの絵のあとに ⌂ステーション → 運搬 ○ 待機 ⚠ 困っている（説明はツールチップ）
        Panel.inset(g, skin, x + 7, dy, W - 14, DRONE_H, skin.fill());
        g.pose().pushMatrix();
        g.pose().translate(x + 10, dy + 2);
        g.pose().scale(0.75F, 0.75F);
        g.item(new net.minecraft.world.item.ItemStack(io.github.genichimaruo.singulo.registry.SinguloBlocks.DRONE_STATION.get()), 0, 0);
        g.pose().popMatrix();
        int tx = x + 26, ty = dy + (DRONE_H - 8) / 2;
        if (totals.stations() == 0) {
            g.text(font, Component.translatable("gui.singulo.monitor.no_drones"), tx, ty, skin.dim(), false);
        } else {
            String[] marks = {"⌂ " + totals.stations(), "→ " + totals.flying(), "○ " + totals.idle(), "⚠ " + totals.trouble()};
            int[] colors = {skin.text(), totals.flying() > 0 ? GuiSkin.OK : skin.dim(), skin.dim(), totals.trouble() > 0 ? GuiSkin.WARN : skin.dim()};
            for (int i = 0; i < marks.length; i++) {
                g.text(font, marks[i], tx, ty, colors[i], false);
                tx += font.width(marks[i]) + 14;
            }
        }
        if (!s.drones().isEmpty() && Panel.inside(mouseX, mouseY, x + 7, dy, W - 14, DRONE_H)) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable("gui.singulo.monitor.drones", totals.stations(), totals.flying(), totals.idle(), totals.trouble()));
            for (FactoryMonitor.Drones d : s.drones()) {
                Component line = Component.translatable("gui.singulo.monitor.station", where(s.monitor(), d.pos()), d.flying(), d.idle());
                lines.add(d.problem().getString().isEmpty() ? line
                        : line.copy().append(" ").append(d.problem().copy().withStyle(st -> st.withColor(GuiSkin.WARN))));
            }
            tip = lines;
        }
        if (tip != null) {
            Panel.tooltip(g, font, tip, 220, mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (button == 0) {
            int x = left(), ly = top() + LIST_Y;
            Component stalledLabel = Component.translatable("gui.singulo.monitor.stalled", snapshot.stalled().size());
            Component tab = Component.translatable(graph ? "gui.singulo.monitor.tab.list" : "gui.singulo.monitor.tab.graph");
            int tabX = x + 8 + font.width(stalledLabel) + 8;
            if (Panel.inside(mouseX, mouseY, tabX, ly - 12, font.width(tab) + 8, 11)) {
                graph = !graph;
                minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                        net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    /**
     * 記録のグラフ: 上の大きい欄に発電（緑）・消費（琥珀）の線と蓄電の割合（青の面）、下の細い欄に困りごとの数（赤の棒。電力不足は印）。
     * 右端が今、左へ古くなる。重ねると、その回の値。返すのはツールチップ（なければ null）。
     */
    private List<Component> drawHistory(GuiGraphicsExtractor g, List<FactoryMonitorBlockEntity.Sample> history, int x, int y, int w, int h,
                                        int mouseX, int mouseY) {
        if (history.isEmpty()) {
            Component none = Component.translatable("gui.singulo.monitor.history.empty");
            g.text(font, none, x + w / 2 - font.width(none) / 2, y + h / 2 - 4, skin.dim(), false);
            return null;
        }
        int pad = 3;
        int gx = x + pad, gw = w - pad * 2;
        int powerH = h * 2 / 3 - 8, barsY = y + powerH + 12, barsH = h - powerH - 16;
        int n = FactoryMonitorBlockEntity.HISTORY;
        long top = 1;
        int worst = 1;
        for (var s : history) {
            top = Math.max(top, Math.max(s.produce(), s.consume()));
            worst = Math.max(worst, s.problems());
        }
        // 目盛り: 上端の値と中ほどの線
        g.fill(gx, y + 2 + powerH / 2, gx + gw, y + 3 + powerH / 2, 0x14FFFFFF);
        g.text(font, EnergyText.of(top) + " FE/t", gx + 1, y + 1, 0xFF6E7884, false);
        int first = n - history.size();
        int hovered = -1;
        for (int i = 0; i < history.size(); i++) {
            var s = history.get(i);
            int cx = gx + (first + i) * gw / n, nx = gx + (first + i + 1) * gw / n;
            if (s.capacity() > 0) {
                int fill = (int) Math.round((powerH - 2) * Math.min(1.0, (double) s.stored() / s.capacity()));
                g.fill(cx, y + 1 + powerH - fill, nx, y + 1 + powerH, 0x305A9CFF);
            }
            if (i > 0) {
                var p = history.get(i - 1);
                int px = gx + (first + i - 1) * gw / n + (nx - cx) / 2;
                line(g, px, level(p.produce(), top, y, powerH), cx + (nx - cx) / 2, level(s.produce(), top, y, powerH), GuiSkin.OK);
                line(g, px, level(p.consume(), top, y, powerH), cx + (nx - cx) / 2, level(s.consume(), top, y, powerH), GuiSkin.WARN);
            }
            int problems = s.problems();
            if (problems > 0) {
                int bar = Math.max(1, barsH * problems / worst);
                g.fill(cx, barsY + barsH - bar, Math.max(cx + 1, nx - 1), barsY + barsH, s.shortage() ? 0xFFFF7A5A : GuiSkin.BAD);
            }
            if (Panel.inside(mouseX, mouseY, cx, y, Math.max(1, nx - cx), h)) {
                hovered = i;
                g.fill(cx, y, Math.max(cx + 1, nx), y + h, 0x18FFFFFF);
            }
        }
        g.fill(gx, barsY + barsH, gx + gw, barsY + barsH + 1, 0x30FFFFFF);
        g.text(font, Component.translatable("gui.singulo.monitor.history.problems.label"), gx + 1, barsY - 9, 0xFF6E7884, false);
        if (hovered < 0) return null;
        var s = history.get(hovered);
        int ago = (history.size() - 1 - hovered) * FactoryMonitorBlockEntity.SAMPLE_TICKS / 20;
        List<Component> tip = new ArrayList<>();
        tip.add(ago == 0 ? Component.translatable("gui.singulo.monitor.history.now") : Component.translatable("gui.singulo.monitor.history.ago", ago));
        tip.add(Component.literal("+" + EnergyText.of(s.produce()) + " FE/t").withStyle(st -> st.withColor(GuiSkin.OK)));
        tip.add(Component.literal("-" + EnergyText.of(s.consume()) + " FE/t").withStyle(st -> st.withColor(GuiSkin.WARN)));
        tip.add(Component.literal(EnergyText.of(s.stored()) + " / " + EnergyText.of(s.capacity()) + " FE").withStyle(st -> st.withColor(0xFF8FB8FF)));
        tip.add(Component.translatable("gui.singulo.monitor.history.problems", s.stalled(), s.trouble())
                .withStyle(st -> st.withColor(s.problems() > 0 ? GuiSkin.BAD : 0xFF8A949E)));
        if (s.shortage()) tip.add(Component.translatable("gui.singulo.monitor.history.shortage").withStyle(st -> st.withColor(0xFFFF7A5A)));
        return tip;
    }

    private static int level(long value, long top, int y, int h) {
        return y + 1 + h - 1 - (int) Math.round((h - 3) * Math.min(1.0, (double) value / top));
    }

    /** 2点を結ぶ線（縦の短い帯をつなげる）。 */
    private static void line(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int color) {
        int steps = Math.max(1, x1 - x0);
        for (int i = 0; i < steps; i++) {
            int ya = y0 + (y1 - y0) * i / steps, yb = y0 + (y1 - y0) * (i + 1) / steps;
            g.fill(x0 + i, Math.min(ya, yb), x0 + i + 1, Math.max(ya, yb) + 1, color);
        }
    }

    /** 幅に収まらない文字（Shift で出す桁の多い正確な値）は、縮めて収める。縮めた分だけ下にずらし、行の下端をそろえる。 */
    private void fitted(GuiGraphicsExtractor g, String text, int x, int y, int width, int color) {
        int w = font.width(text);
        if (w <= width) {
            g.text(font, text, x, y, color, false);
            return;
        }
        float k = width / (float) w;
        g.pose().pushMatrix();
        g.pose().translate(x, y + font.lineHeight * (1 - k));
        g.pose().scale(k, k);
        g.text(font, text, 0, 0, color, false);
        g.pose().popMatrix();
    }

    /** 文字が幅に収まらなければ「…」で切る（全文はツールチップ）。 */
    private String clip(String text, int width) {
        if (width <= 0) {
            return "";
        }
        if (font.width(text) <= width) {
            return text;
        }
        return font.plainSubstrByWidth(text, width - font.width("…")) + "…";
    }

    private static int color(MachineReport.State state) {
        return switch (state) {
            case BROKEN -> GuiSkin.BAD;
            case RUN -> GuiSkin.OK;
            case IDLE, OFF -> GuiSkin.IDLE;
            default -> GuiSkin.WARN;
        };
    }

    /** モニターから見た場所（距離と8方位、高さの差）。 */
    static Component where(BlockPos from, BlockPos to) {
        int dx = to.getX() - from.getX(), dy = to.getY() - from.getY(), dz = to.getZ() - from.getZ();
        int dist = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
        Component dir;
        if (dist == 0) {
            dir = Component.translatable("gui.singulo.monitor.dir.here");
        } else {
            // 北は -z、東は +x。8方位に丸める
            double angle = Math.toDegrees(Math.atan2(dx, -dz));
            int octant = Math.floorMod((int) Math.round(angle / 45), 8);
            dir = Component.translatable("gui.singulo.monitor.dir." + new String[] {"n", "ne", "e", "se", "s", "sw", "w", "nw"}[octant]);
        }
        Component out = Component.translatable("gui.singulo.monitor.where", dist, dir);
        if (Math.abs(dy) >= 2) {
            out = out.copy().append(Component.translatable(dy > 0 ? "gui.singulo.monitor.up" : "gui.singulo.monitor.down", Math.abs(dy)));
        }
        return out;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
