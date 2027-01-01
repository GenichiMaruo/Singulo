package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.energy.EnergyText;
import io.github.genichimaruo.singulo.fabric.JetForge;
import io.github.genichimaruo.singulo.fabric.JetForgeMenu;
import java.util.Locale;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;

/** RC1 DeviceScreen forge panel. The rail and batch indicator use the live controller. */
public final class JetForgeScreen extends FramedScreen<JetForgeMenu> {
    private static final int CYAN = 0xFF64DCFF;
    private static final int MAGENTA = 0xFFE070FF;
    private static final int OX = JetForgeMenu.CONTENT_X;

    public JetForgeScreen(JetForgeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, JetForgeMenu.WIDTH, JetForgeMenu.HEIGHT);
        skin = GuiSkin.COSMIC;
    }

    @Override protected boolean railUsed(int row) {
        return row == io.github.genichimaruo.singulo.machine.GuiFrame.RAIL_UPGRADE;
    }

    @Override protected boolean railConnected(int row) { return railUsed(row); }

    private int v(int i) {
        return menu.value(i);
    }

    private float time(float partialTick) {
        return (minecraft != null && minecraft.level != null ? minecraft.level.getGameTime() : 0) + partialTick;
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("gui.singulo.device." + key, args);
    }
    private int cx(int x) {
        return leftPos + OX + x;
    }

    private int cy(int y) {
        return topPos + y;
    }
    private record State(Panel.Status icon, int color, Component text, List<Component> more) {}
    @Override
    protected Panel.Status status() {
        return forgeState().icon();
    }

    @Override
    protected int statusColor() {
        return forgeState().color();
    }

    @Override
    protected Component statusText() {
        return forgeState().text();
    }

    @Override
    protected List<Component> statusTooltip() {
        return forgeState().more();
    }
    private static final int BAR_X = 182, BAR_Y = 20, BAR_W = 6, BAR_H = 84;
    /** 中身の座標の範囲に重ねたときの説明。 */
    private void hint(int x, int y, int w, int h, Component... lines) {
        area(OX + x, y, w, h, List.of(lines));
    }

    /** アイコンと値（中身の座標）。 */
    private void value(GuiGraphics g, int x, int y, Panel.Icon icon, int iconColor, String text, int color, Component... tooltip) {
        stat(g, OX + x, y, icon, iconColor, text, color, List.of(tooltip));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        if (renderFrameTooltips(g, mouseX, mouseY) || renderStatTooltips(g, mouseX, mouseY)) {
            return;
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        clearStats();
        drawFrame(g, mouseX, mouseY);
        float t = time(partialTick);
        drawForge(g, t, mouseX, mouseY);
    }

    private static String percent(double fraction) {
        if (fraction <= 0) return "0%";
        if (fraction < 0.001) return "<0.1%";
        if (fraction < 1 && fraction > 0.999) return ">99.9%";
        if (fraction == 1) return "100%";
        return String.format(Locale.ROOT, "%.1f%%", fraction * 100);
    }

    private static int lerp(int a, int b, float k) {
        return GuiSkin.mix(a, b, Mth.clamp(k, 0, 1));
    }

    /** 横のゲージ（左から fraction だけ満ちる。色は from から to へ）。 */
    private void bar(GuiGraphics g, int x, int y, int w, int h, float fraction, int from, int to) {
        Panel.well(g, skin, x, y, w, h);
        int f = Math.round(w * Mth.clamp(fraction, 0, 1));
        for (int i = 0; i < f; i++) {
            g.fill(x + i, y, x + i + 1, y + h, lerp(from, to, (float) i / Math.max(1, w - 1)));
        }
        Panel.glass(g, x, y, f, h);
    }

    // ------------------------------------------------------------------ 降着ジェット鍛造炉

    private static final int F_OK = JetForge.OK;
    private static final int F_NO_POWER = JetForge.NO_POWER;
    private static final int F_UNLOADED = JetForge.UNLOADED;
    private static final int F_HELD = JetForge.HELD;

    private State forgeState() {
        int phase = v(JetForgeMenu.Forge.PHASE);
        int hold = v(JetForgeMenu.Forge.HOLD);
        if (v(JetForgeMenu.Forge.FORMED) == 0 && hold != F_UNLOADED) {
            return new State(Panel.Status.BROKEN, GuiSkin.BAD, tr("not_formed"), List.of());
        }
        Component reason = switch (hold) {
            case JetForge.NO_POWER -> tr("forge.no_power");
            case JetForge.OUTPUT_FULL -> tr("forge.output_full");
            case JetForge.NO_CORE -> tr("forge.no_core");
            case JetForge.UNLOADED -> tr("forge.unloaded");
            case JetForge.HELD -> tr("forge.held");
            default -> null;
        };
        int bh = v(JetForgeMenu.Forge.BH);
        if (bh == JetForge.IGNITING) {
            return new State(Panel.Status.RUN, GuiSkin.WARN, tr("forge.igniting", v(JetForgeMenu.Forge.IGNITION_PCT), v(JetForgeMenu.Forge.IGNITION_SECS)),
                    List.of(tr("forge.ignite", v(JetForgeMenu.Forge.IGNITION_GFE))));
        }
        if (phase == 0) {
            if (reason != null) {
                return new State(hold == F_HELD ? Panel.Status.OFF : Panel.Status.WARN, GuiSkin.WARN, reason, List.of());
            }
            return new State(Panel.Status.IDLE, GuiSkin.IDLE, tr("forge.idle"), List.of());
        }
        Component running = tr("forge.running", tr("forge.phase." + phase), forgeElapsed(phase) / 20, forgeStart(7) / 20);
        if (reason != null) return new State(Panel.Status.WARN, GuiSkin.WARN, reason, List.of(running));
        int paid = v(JetForgeMenu.Forge.PAYMENT_FE);
        long need = JetForge.phaseDemand(phase, v(JetForgeMenu.Forge.IRRADIATE_FE));
        if (paid > 0 && paid < need) {
            double speed = Math.pow((double) paid / need, JetForge.POWER_EXPONENT);
            return new State(Panel.Status.WARN, GuiSkin.WARN, Component.translatable("gui.singulo.curve.speed",
                    percent(speed)), List.of(running));
        }
        return new State(Panel.Status.RUN, GuiSkin.OK, running, List.of());
    }

    /** 点火のボタン（コアの右）。 */
    private static final int IGNITE_X = 76, IGNITE_Y = 84, IGNITE_W = 18, IGNITE_H = 16;

    private boolean canIgnite() {
        return v(JetForgeMenu.Forge.BH) == JetForge.NONE && v(JetForgeMenu.Forge.SEED) != 0
                && v(JetForgeMenu.Forge.FORMED) != 0;
    }

    private long forgeStart(int phase) {
        long ticks = 0;
        for (int p = 1; p < phase; p++) ticks += v(JetForgeMenu.Forge.FIRST_DURATION + p - 1);
        return ticks;
    }

    private long forgeElapsed(int phase) {
        return phase == 0 ? 0 : forgeStart(phase) + v(JetForgeMenu.Forge.PHASE_TICK);
    }

    private void drawForge(GuiGraphics g, float t, int mouseX, int mouseY) {
        int phase = v(JetForgeMenu.Forge.PHASE);
        int hold = v(JetForgeMenu.Forge.HOLD);
        boolean stalled = hold != F_OK;
        long total = Math.max(1, forgeStart(7));
        float k = forgeElapsed(phase) / (float) total;
        boolean core = v(JetForgeMenu.Forge.CORE) != 0;
        boolean igniting = v(JetForgeMenu.Forge.BH) == JetForge.IGNITING;
        int ay = 46;
        int bh = 54;
        int sink = 36;
        int cage0 = 128;
        int cage1 = 148;
        int mat = 138;
        int[] rings = {76, 94, 112};
        int[] ringH = {12, 9, 6};
        Panel.well(g, skin, cx(32), cy(22), 122, 48);
        g.fill(cx(32), cy(22), cx(154), cy(70), 0xFF080A12);
        int batch = Math.max(1, v(JetForgeMenu.Forge.BATCH));
        // 並列カセットが効いているときだけ、照射室の上に受け口の数を灯す
        if (batch > 1) {
            if (batch > 4) {
                String quantity = "×" + io.github.genichimaruo.singulo.energy.EnergyText.shortForm(batch);
                g.drawString(font, quantity, cx(152) - font.width(quantity), cy(23), 0xFFBFE6FF, false);
            } else {
                for (int i = 0; i < 4; i++) {
                    g.fill(cx(131 + i * 5), cy(25), cx(134 + i * 5), cy(29), i < batch ? 0xFFBFE6FF : 0xFF2A3048);
                }
            }
            hint(129, 23, 24, 8, tr("forge.batch", batch));
        }
        // 排熱側の杯とビーム止め
        int heat = phase >= 2 && phase <= 5 ? 0xFFFF7A30 : 0xFF5A3420;
        g.fill(cx(sink), cy(ay - 9), cx(sink + 2), cy(ay + 10), heat);
        g.fill(cx(sink + 2), cy(ay - 9), cx(sink + 6), cy(ay - 8), heat);
        g.fill(cx(sink + 2), cy(ay + 9), cx(sink + 6), cy(ay + 10), heat);
        g.fill(cx(cage1 + 3), cy(ay - 3), cx(cage1 + 5), cy(ay + 4), 0xFF5A3420);
        // 拘束コイル
        float power = phase == 0 ? 0.15F : phase == 1 ? 0.3F : phase >= 6 ? 0.4F : 1;
        int coil = lerp(0xFF203040, CYAN, power);
        g.fill(cx(bh - 5), cy(ay - 14), cx(bh - 4), cy(ay + 15), coil);
        g.fill(cx(bh + 5), cy(ay - 14), cx(bh + 6), cy(ay + 15), coil);
        // 収束リング（入ったものは明るい）
        int focusDuration = Math.max(1, v(JetForgeMenu.Forge.FIRST_DURATION + 2));
        int lit = phase == 3 ? (int) Math.min(3, 1 + 3L * v(JetForgeMenu.Forge.PHASE_TICK) / focusDuration)
                : phase == 4 || phase == 5 ? 3 : 0;
        for (int i = 0; i < 3; i++) {
            int c = i < lit ? 0xFFA8E4FF : 0xFF2A3448;
            g.fill(cx(rings[i]), cy(ay - ringH[i]), cx(rings[i] + 2), cy(ay - 2), c);
            g.fill(cx(rings[i]), cy(ay + 3), cx(rings[i] + 2), cy(ay + ringH[i] + 1), c);
        }
        // 照射室の枠
        g.renderOutline(cx(cage0), cy(ay - 8), cage1 - cage0 + 1, 17, phase >= 1 && phase <= 5 ? 0xFF7FD0FF : 0xFF3A4660);
        // ジェットとビーム
        float flicker = stalled ? 0.4F + 0.3F * Mth.sin(t * 2.3F) : 1;
        if (phase >= 2 && phase <= 5) {
            int reach = phase == 2 ? bh + 22 : phase == 3 ? rings[Math.max(0, lit - 1)] + 14 : mat;
            int wide = phase == 2 ? 3 : phase == 3 ? 2 : 1;
            int col = phase >= 4 ? lerp(0xFFBFE6FF, 0xFFFFFFFF, 0.5F + 0.5F * Mth.sin(t * 0.6F)) : 0xFF7E90FF;
            g.fill(cx(bh + 2), cy(ay - wide), cx(Math.min(reach, mat)), cy(ay + wide + 1), (col & 0xFFFFFF) | ((int) (255 * flicker) << 24));
            g.fill(cx(sink + 2), cy(ay - 3), cx(bh - 2), cy(ay + 4), 0x7E70FF | ((int) (160 * flicker) << 24));
        }
        // 点火中: 種が光りながら膨らみ、満ちると一点へ崩れる
        if (igniting) {
            float pct = v(JetForgeMenu.Forge.IGNITION_PCT) / 100F;
            int r = 1 + Math.round(5 * pct * (0.85F + 0.15F * Mth.sin(t * 0.8F)));
            for (int dy = -r; dy <= r; dy++) {
                int half = (int) Math.round(Math.sqrt(Math.max(0, r * r - dy * dy)));
                g.fill(cx(bh) - half, cy(ay + dy), cx(bh) + half + 1, cy(ay + dy + 1), lerp(0xFFFF9040, 0xFFFFFFFF, pct));
            }
        }
        // ブラックホールと、横から見た縦向きの降着円盤
        if (core) {
            int disk = lerp(0xFF803020, 0xFFFFE0B0, power);
            g.fill(cx(bh), cy(ay - 9), cx(bh + 1), cy(ay + 10), disk);
            for (int dy = -3; dy <= 3; dy++) {
                int half = (int) Math.round(Math.sqrt(Math.max(0, 10 - dy * dy)));
                g.fill(cx(bh) - half + 1, cy(ay + dy), cx(bh) + half + 1, cy(ay + dy + 1), 0xFF000000);
            }
            g.renderOutline(cx(bh) - 3, cy(ay - 4), 8, 9, lerp(0xFF402010, 0xFFFFB070, power));
        }
        // 素材（熱を帯びる）
        if (phase != 0) {
            float h = phase == 4 ? Math.min(1, 0.2F + k * 1.4F) : phase == 5 ? 1 : phase == 6 ? 0.5F : 0.1F;
            g.fill(cx(mat - 3), cy(ay - 2), cx(mat + 3), cy(ay + 3), lerp(0xFF6A4A78, 0xFFFFF0D0, h));
        }
        // 進み具合（段階の区切りの目盛りつき）
        bar(g, cx(32), cy(74), 122, 4, k, 0xFF7E90FF, 0xFFFFFFFF);
        for (int p = 2; p <= 6; p++) {
            int x = 32 + Math.round(122F * forgeStart(p) / total);
            g.fill(cx(x), cy(73), cx(x + 1), cy(79), 0x80FFFFFF);
        }
        hint(31, 72, 124, 8, forgeState().text());
        // スロット: コア（炉心の下）・材料（左）・完成品（右）
        int[][] at = JetForgeMenu.slotPos();
        for (int[] a : at) {
            Panel.slot(g, skin, leftPos + a[0], topPos + a[1]);
        }
        g.renderOutline(leftPos + at[0][0] - 2, topPos + at[0][1] - 2, 20, 20, core ? 0xFFFFB070 : MAGENTA);
        g.renderOutline(leftPos + at[4][0] - 2, topPos + at[4][1] - 2, 20, 20, CYAN);
        // スロットの説明は空のときだけ（物が入っていれば、その物の説明と重ならないように出さない）
        Component[] slotHints = {tr("forge.core"), tr("forge.inputs"), tr("forge.inputs"), tr("forge.inputs"), tr("forge.output"),
                tr("forge.empties"), tr("forge.cassette")};
        if (menu.slots.get(JetForgeMenu.Forge.SLOT_CASSETTE).getItem().isEmpty()) {
            int[] c = at[JetForgeMenu.Forge.SLOT_CASSETTE];
            Panel.ghost(g, leftPos + c[0], topPos + c[1], "collapsar_parallel_cassette");
        }
        for (int i = 0; i < at.length; i++) {
            if (!menu.slots.get(i).hasItem() && menu.getCarried().isEmpty()) {
                hint(at[i][0] - OX, at[i][1], 16, 16, slotHints[i]);
            }
        }
        // 冷媒（完成品の下）と電力（右のゲージ）
        int coolant = v(JetForgeMenu.Forge.COOLANT);
        int tank = JetForge.TANK_MB;
        bar(g, cx(158), cy(58), 20, 4, coolant / (float) tank, 0xFF4A8CC8, 0xFFBFE6FF);
        hint(157, 56, 22, 8, tr("forge.coolant", coolant, tank));
        long buf = v(JetForgeMenu.Forge.BUFFER_MFE) * 1_000_000L;
        long cap = Math.max(1, v(JetForgeMenu.Forge.CAPACITY_MFE)) * 1_000_000L;
        long intake = v(JetForgeMenu.Forge.INTAKE_MFE) * 1_000_000L;
        long fullDemand = v(JetForgeMenu.Forge.IRRADIATE_FE);
        long demand = phase == 0 ? fullDemand : JetForge.phaseDemand(phase, fullDemand);
        int paid = v(JetForgeMenu.Forge.PAYMENT_FE);
        boolean reduced = paid > 0 && paid < demand;
        Component powerLine = tr("forge.power", EnergyText.of(buf), EnergyText.of(cap), EnergyText.of(intake));
        // 1回の加工の電力のめやす: 照射の電力 × (照射の tick + 点火と収束の分)
        long runEnergy = fullDemand / 4 * v(JetForgeMenu.Forge.FIRST_DURATION + 1)
                + fullDemand / 2 * focusDuration + fullDemand * v(JetForgeMenu.Forge.FIRST_DURATION + 3);
        Component demandLine = tr("forge.demand", String.format(java.util.Locale.ROOT, "%,d FE", demand), EnergyText.of(runEnergy) + " FE");
        Component[] powerTip = {powerLine, demandLine};
        double speed = 0;
        if (phase != 0 && demand > 0 && (paid > 0 || hold == F_NO_POWER)) {
            double supply = (double) paid / demand;
            speed = Math.pow(supply, JetForge.POWER_EXPONENT);
            powerTip = new Component[]{powerLine, demandLine,
                    Component.translatable("gui.singulo.curve.paid", String.format(java.util.Locale.ROOT, "%,d FE", paid)),
                    Component.translatable("gui.singulo.curve.supply", percent(supply)),
                    Component.translatable("gui.singulo.curve.speed", percent(speed)),
                    Component.translatable("gui.singulo.curve.efficiency", percent(supply > 0 ? speed / supply : 0))};
        }
        Panel.gauge(g, skin, cx(BAR_X), cy(BAR_Y), BAR_W, BAR_H, buf / (double) cap, Panel.GLOW);
        hint(BAR_X - 1, BAR_Y - 1, BAR_W + 2, BAR_H + 2, powerTip);
        if (reduced) {
            value(g, 104, 88, Panel.Icon.SPEED, GuiSkin.WARN, percent(speed), GuiSkin.WARN, powerTip);
        } else {
            value(g, 104, 88, Panel.Icon.BOLT, Panel.GLOW, EnergyText.of(intake) + "/t",
                    hold == F_NO_POWER ? GuiSkin.WARN : skin.text(), powerTip);
        }
        value(g, 104, 88 + STAT_PITCH, Panel.Icon.DROP, 0xFF7FB8E8, EnergyText.shortForm(coolant) + " mB", skin.text(), tr("forge.coolant", coolant, tank));
        // 点火のボタン（ブラックホールがなく、コアが入っているときだけ押せる）
        boolean can = canIgnite();
        boolean hover = can && Panel.inside(mouseX, mouseY, cx(IGNITE_X), cy(IGNITE_Y), IGNITE_W, IGNITE_H);
        int d = Panel.button(g, skin, cx(IGNITE_X), cy(IGNITE_Y), IGNITE_W, IGNITE_H,
                !can ? Panel.Press.DISABLED : hover ? Panel.Press.HOVER : Panel.Press.NORMAL);
        Panel.icon(g, cx(IGNITE_X + IGNITE_W / 2 - 3), cy(IGNITE_Y + 4) + d, Panel.Icon.STAR, can ? 0xFFFFB070 : skin.dim());
        hint(IGNITE_X, IGNITE_Y, IGNITE_W, IGNITE_H, core ? tr("forge.active") : tr("forge.ignite", v(JetForgeMenu.Forge.IGNITION_GFE)));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (clickFrame(mouseX, mouseY, button)) {
            return true;
        }
        if (minecraft != null && minecraft.gameMode != null && canIgnite()
                && Panel.inside(mouseX, mouseY, cx(IGNITE_X), cy(IGNITE_Y), IGNITE_W, IGNITE_H)) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, JetForgeMenu.Forge.BUTTON_IGNITE);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
