package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.energy.EnergyText;
import io.github.genichimaruo.singulo.energy.PowerCurve;
import io.github.genichimaruo.singulo.forge.JetForgeBlockEntity;
import io.github.genichimaruo.singulo.machine.DeviceMenu;
import io.github.genichimaruo.singulo.machine.DeviceMenu.Kind;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * スロットの少ない装置の画面（DeviceMenu）。ワームホール系は宇宙のスキン、ほかは標準のスキンで描く。
 * 状態はヘッダーの記号、数はアイコンと値で出し、説明の文は重ねると出す。
 * 中身は幅200で設計してあり、DeviceMenu.CONTENT_X だけ右へずらして枠の中央に置く。
 */
public class DeviceScreen extends FramedScreen<DeviceMenu> {
    private static final int CYAN = 0xFF64DCFF;
    private static final int MAGENTA = 0xFFE070FF;
    private static final int DARK_MATTER = 0xFF7A3CC8;
    private static final int OX = DeviceMenu.CONTENT_X;

    private final Kind kind;

    public DeviceScreen(DeviceMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, DeviceMenu.WIDTH, DeviceMenu.HEIGHT);
        this.kind = menu.kind();
        skin = kind.space ? GuiSkin.COSMIC : GuiSkin.STANDARD;
    }

    private int v(int i) {
        return menu.value(i);
    }

    private double time(float partialTick) {
        return (minecraft != null && minecraft.level != null ? minecraft.level.getGameTime() : 0) + (double) partialTick;
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("gui.singulo.device." + key, args);
    }

    /** 帯域の上限（上限なしは ∞）。 */
    private static String limit(long n) {
        return n == io.github.genichimaruo.singulo.wormhole.WormholeMouthBlockEntity.UNLIMITED ? "∞" : EnergyText.of(n);
    }

    /** 中身の座標（幅200の設計）から画面の座標へ。 */
    private int cx(int x) {
        return leftPos + OX + x;
    }

    private int cy(int y) {
        return topPos + y;
    }

    // ------------------------------------------------------------------ 状態（ヘッダーの記号）

    private record State(Panel.Status icon, int color, Component text, List<Component> more) {}

    private State state() {
        return switch (kind) {
            case WORMHOLE_GENERATOR -> {
                boolean formed = v(DeviceMenu.Gen.FORMED) != 0;
                int progress = v(DeviceMenu.Gen.PROGRESS);
                boolean hasOutput = menu.slots.get(0).hasItem() || menu.slots.get(1).hasItem();
                yield !formed ? new State(Panel.Status.BROKEN, GuiSkin.BAD, tr("not_formed"), List.of())
                        : hasOutput ? new State(Panel.Status.RUN, GuiSkin.OK, tr("generator.done"), List.of())
                        : progress > 0 ? new State(Panel.Status.RUN, GuiSkin.OK, tr("generator.working", progress / 20, 10), List.of())
                        : new State(Panel.Status.IDLE, GuiSkin.IDLE, tr("generator.idle"), List.of());
            }
            case WORMHOLE_MOUTH -> {
                int partner = v(DeviceMenu.Mouth.PARTNER);
                Object[] at = {v(DeviceMenu.Mouth.PX), v(DeviceMenu.Mouth.PY), v(DeviceMenu.Mouth.PZ)};
                if (v(DeviceMenu.Mouth.SIZE) <= 0) {
                    yield new State(Panel.Status.WARN, GuiSkin.WARN, tr("mouth.dormant"), List.of());
                }
                yield partner == 0 ? new State(Panel.Status.WARN, GuiSkin.WARN, tr("mouth.no_partner"), List.of())
                        : partner == 1 ? new State(Panel.Status.IDLE, GuiSkin.IDLE, tr("mouth.unloaded", at), List.of())
                        : new State(Panel.Status.RUN, GuiSkin.OK, tr("mouth.linked", at), List.of());
            }
            case WORMHOLE_PORT -> {
                int s = v(DeviceMenu.Port.STATE);
                yield switch (s) {
                    case DeviceMenu.Port.STATE_NO_MOUTH -> new State(Panel.Status.WARN, GuiSkin.WARN, tr("port.no_mouth"), List.of());
                    case DeviceMenu.Port.STATE_NO_PARTNER -> new State(Panel.Status.WARN, GuiSkin.WARN, tr("port.no_partner"), List.of());
                    case DeviceMenu.Port.STATE_OVER_LIMIT -> new State(Panel.Status.OFF, GuiSkin.WARN, tr("port.inactive"), List.of());
                    default -> new State(Panel.Status.RUN, GuiSkin.OK, tr("port.linked"), List.of());
                };
            }
            case CONTAINMENT_TANK -> v(DeviceMenu.Tank.CONTAINED) != 0
                    ? new State(Panel.Status.RUN, GuiSkin.OK, tr("tank.contained"), List.of())
                    : new State(Panel.Status.WARN, GuiSkin.WARN, tr("tank.leaking"), List.of());
            case HALO_COLLECTOR -> v(DeviceMenu.Halo.CORE) != 0
                    ? new State(Panel.Status.RUN, GuiSkin.OK, tr("halo.core", v(DeviceMenu.Halo.CORE_MASS)), List.of())
                    : new State(Panel.Status.WARN, GuiSkin.WARN,
                    tr("halo.no_core", io.github.genichimaruo.singulo.darkmatter.HaloCollectorBlockEntity.RANGE), List.of());
            case MUON_COLLECTOR -> v(DeviceMenu.Muon.SKY) != 0
                    ? new State(Panel.Status.RUN, GuiSkin.OK, tr("muon.rate", v(DeviceMenu.Muon.RATE)), List.of())
                    : new State(Panel.Status.WARN, GuiSkin.WARN, tr("muon.no_sky"), List.of());
            case STRANGE_MATTER_COLLECTOR -> {
                int side = v(DeviceMenu.Strange.SIZE);
                Component link = strangeLink(side);
                if (v(DeviceMenu.Strange.FULL) != 0) {
                    yield new State(Panel.Status.FULL, GuiSkin.WARN, Component.translatable("gui.singulo.status.output_full"), List.of(link));
                }
                yield side > 0 ? new State(Panel.Status.RUN, GuiSkin.OK, link, List.of(tr("strange.reserve")))
                        : new State(Panel.Status.WARN, GuiSkin.WARN, link, List.of());
            }
            case DETECTOR -> {
                if (v(DeviceMenu.Detector.OBSERVED) == 0) {
                    yield new State(Panel.Status.IDLE, GuiSkin.IDLE, tr("detector.not_yet"), List.of());
                }
                if (v(DeviceMenu.Detector.FOUND) == 0) {
                    yield new State(Panel.Status.WARN, GuiSkin.WARN, Component.translatable("gui.singulo.detector.none"), List.of());
                }
                yield new State(Panel.Status.RUN, GuiSkin.OK, direction(),
                        List.of(Component.translatable("gui.singulo.detector.band." + v(DeviceMenu.Detector.BAND))));
            }
            case JET_FORGE -> forgeState();
            case FLUID_PUMP -> {
                boolean active = v(DeviceMenu.Pump.ACTIVE) != 0;
                yield new State(active ? Panel.Status.RUN : Panel.Status.IDLE, active ? GuiSkin.OK : GuiSkin.IDLE,
                        Component.translatable("gui.singulo.status." + (active ? "running" : "idle")), List.of());
            }
        };
    }

    private Component direction() {
        String[] dirs = {"north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest"};
        return Component.translatable("direction.singulo." + dirs[v(DeviceMenu.Detector.DIRECTION) & 7]);
    }

    @Override
    protected boolean railUsed(int row) {
        return kind == Kind.JET_FORGE && row == io.github.genichimaruo.singulo.machine.GuiFrame.RAIL_UPGRADE;
    }

    @Override
    protected boolean railConnected(int row) {
        return railUsed(row);
    }

    @Override
    protected Panel.Status status() {
        return state().icon();
    }

    @Override
    protected int statusColor() {
        return state().color();
    }

    @Override
    protected Component statusText() {
        return state().text();
    }

    @Override
    protected List<Component> statusTooltip() {
        return state().more();
    }

    // ------------------------------------------------------------------ 共通

    /** 右の蓄電のゲージ（タンク・ハロー・検出器）。 */
    private static final int BAR_X = 182, BAR_Y = 20, BAR_W = 6, BAR_H = 84;

    private boolean hasEnergyBar() {
        return kind == Kind.CONTAINMENT_TANK || kind == Kind.HALO_COLLECTOR || kind == Kind.DETECTOR;
    }

    private int[] energy() {
        return switch (kind) {
            case CONTAINMENT_TANK -> new int[]{v(DeviceMenu.Tank.ENERGY), v(DeviceMenu.Tank.ENERGY_MAX)};
            case HALO_COLLECTOR -> new int[]{v(DeviceMenu.Halo.ENERGY), v(DeviceMenu.Halo.ENERGY_MAX)};
            default -> new int[]{v(DeviceMenu.Detector.ENERGY), v(DeviceMenu.Detector.ENERGY_MAX)};
        };
    }

    /** 中身の座標の範囲に重ねたときの説明。 */
    private void hint(int x, int y, int w, int h, Component... lines) {
        area(OX + x, y, w, h, List.of(lines));
    }

    /** アイコンと値（中身の座標）。 */
    private void value(GuiGraphicsExtractor g, int x, int y, Panel.Icon icon, int iconColor, String text, int color, Component... tooltip) {
        stat(g, OX + x, y, icon, iconColor, text, color, List.of(tooltip));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        extractTooltip(g, mouseX, mouseY);
        if (renderFrameTooltips(g, mouseX, mouseY) || renderStatTooltips(g, mouseX, mouseY)) {
            return;
        }
        if (hasEnergyBar() && Panel.inside(mouseX, mouseY, cx(BAR_X), cy(BAR_Y), BAR_W, BAR_H)) {
            int[] e = energy();
            g.setComponentTooltipForNextFrame(font, Panel.energyLines(e[0], e[1]), mouseX, mouseY);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        clearStats();
        drawFrame(g, mouseX, mouseY);
        double t = time(partialTick);
        switch (kind) {
            case WORMHOLE_GENERATOR -> drawGenerator(g, t);
            case WORMHOLE_MOUTH -> drawMouth(g, t, mouseX, mouseY);
            case WORMHOLE_PORT -> drawPort(g, t, mouseX, mouseY);
            case CONTAINMENT_TANK -> drawTank(g, t, mouseX, mouseY);
            case HALO_COLLECTOR -> drawHalo(g, t);
            case MUON_COLLECTOR -> drawMuon(g, t);
            case STRANGE_MATTER_COLLECTOR -> drawStrangeCollector(g);
            case DETECTOR -> drawDetector(g, t, mouseX, mouseY);
            case JET_FORGE -> drawForge(g, t, mouseX, mouseY);
            case FLUID_PUMP -> drawPump(g, mouseX, mouseY);
        }
        if (hasEnergyBar()) {
            int[] e = energy();
            Panel.gauge(g, skin, cx(BAR_X), cy(BAR_Y), BAR_W, BAR_H, e[0] / (double) Math.max(1, e[1]), Panel.GLOW);
        }
    }

    private static final Direction[] PUMP_FACES = {Direction.NORTH, Direction.UP, Direction.SOUTH,
            Direction.WEST, Direction.DOWN, Direction.EAST};
    private static int pumpX(int i) { return 7 + i % 3 * 57; }
    private static int pumpY(int i) { return 22 + i / 3 * 29; }

    private void drawPump(GuiGraphicsExtractor g, int mx, int my) {
        for (int i = 0; i < PUMP_FACES.length; i++) {
            var face = PUMP_FACES[i];
            int bit = face.get3DDataValue(), x = pumpX(i), y = pumpY(i);
            boolean intake = bit == v(DeviceMenu.Pump.INTAKE);
            boolean enabled = (v(DeviceMenu.Pump.CLOSED) & (1 << bit)) == 0;
            boolean hover = Panel.inside(mx, my, cx(x), cy(y), 54, 26);
            Component direction = switch (face) {
                case UP -> Component.translatable("gui.singulo.sides.face.top");
                case DOWN -> Component.translatable("gui.singulo.sides.face.bottom");
                default -> Component.translatable("direction.singulo." + face.getName());
            };
            Component role = Component.translatable("gui.singulo.sides.mode." + (intake ? 1 : enabled ? 2 : 0));
            Panel.button(g, skin, cx(x), cy(y), 54, 26, intake ? Panel.Press.DISABLED : hover ? Panel.Press.HOVER : Panel.Press.NORMAL);
            g.fill(cx(x + 2), cy(y + 3), cx(x + 4), cy(y + 23), intake ? 0xFFEA965E : enabled ? CYAN : skin.dim());
            AndroidStationScreen.fitCentered(g, font, direction, cx(x + 5), cy(y + 4), 46, skin.text());
            AndroidStationScreen.fitCentered(g, font, role, cx(x + 5), cy(y + 15), 46, intake || enabled ? skin.text() : skin.dim());
            hint(x, y, 54, 26, tr(intake ? "pump.intake" : "pump.toggle"));
        }
        drawPumpRate(g, 8, DeviceMenu.Pump.FLOW, Panel.Icon.DROP, CYAN, " mB/t");
        drawPumpRate(g, 102, DeviceMenu.Pump.POWER, Panel.Icon.BOLT, Panel.GLOW, " FE/t");
    }

    private void drawPumpRate(GuiGraphicsExtractor g, int x, int first, Panel.Icon icon, int color, String unit) {
        long rate = Integer.toUnsignedLong(v(first)) | ((long) v(first + 1) << 32);
        value(g, x, 89, icon, color, EnergyText.shortForm(rate) + unit, skin.text(),
                Component.literal(String.format(java.util.Locale.ROOT, "%,d", rate) + unit));
    }

    // ------------------------------------------------------------------ 絵の部品

    /** 渦（ワームホール）。r は大きさ、speed は回る速さ、bright は明るさ（0〜1）。 */
    private static void vortex(GuiGraphicsExtractor g, int cx, int cy, float r, double t, float speed, float bright) {
        int arms = 4;
        int steps = (int) (r * 1.8F);
        float rotation = (float) (t * speed % Math.TAU);
        for (int a = 0; a < arms; a++) {
            for (int k = 0; k < steps; k++) {
                float rr = 3 + k * (r - 3) / steps;
                float ang = a * Mth.TWO_PI / arms + k * (8F / steps) + rotation;
                int px = cx + Math.round(Mth.cos(ang) * rr);
                int py = cy + Math.round(Mth.sin(ang) * rr * 0.82F);
                float fade = 1 - (float) k / steps;
                int col = lerp(MAGENTA, CYAN, a % 2 == 0 ? fade : 1 - fade);
                int alpha = (int) (255 * bright * (0.25F + 0.75F * fade));
                g.fill(px, py, px + (k < steps / 4 ? 2 : 1), py + (k < steps / 4 ? 2 : 1), (alpha << 24) | (col & 0xFFFFFF));
            }
        }
        for (int dy = -3; dy <= 3; dy++) {
            int half = (int) Math.round(Math.sqrt(Math.max(0, 12 - dy * dy * 1.4)));
            g.fill(cx - half, cy + dy, cx + half, cy + dy + 1, 0xFF000000);
        }
    }

    /** 円い進み具合（点の輪）。 */
    private static void ring(GuiGraphicsExtractor g, int cx, int cy, int r, float fraction, int on, int off, int dots) {
        int lit = Math.round(fraction * dots);
        for (int i = 0; i < dots; i++) {
            float ang = -Mth.HALF_PI + i * Mth.TWO_PI / dots;
            int px = cx + Math.round(Mth.cos(ang) * r) - 1;
            int py = cy + Math.round(Mth.sin(ang) * r * 0.9F) - 1;
            g.fill(px, py, px + 2, py + 2, i < lit ? on : off);
        }
    }

    private static int lerp(int a, int b, float k) {
        return GuiSkin.mix(a, b, Mth.clamp(k, 0, 1));
    }

    /** 横のゲージ（左から fraction だけ満ちる。色は from から to へ）。 */
    private void bar(GuiGraphicsExtractor g, int x, int y, int w, int h, float fraction, int from, int to) {
        Panel.well(g, skin, x, y, w, h);
        int f = Math.round(w * Mth.clamp(fraction, 0, 1));
        for (int i = 0; i < f; i++) {
            g.fill(x + i, y, x + i + 1, y + h, lerp(from, to, (float) i / Math.max(1, w - 1)));
        }
        Panel.glass(g, x, y, f, h);
    }

    // ------------------------------------------------------------------ 降着ジェット鍛造炉

    private static final int F_OK = io.github.genichimaruo.singulo.forge.JetForgeBlockEntity.OK;
    private static final int F_NO_POWER = io.github.genichimaruo.singulo.forge.JetForgeBlockEntity.NO_POWER;
    private static final int F_UNLOADED = io.github.genichimaruo.singulo.forge.JetForgeBlockEntity.UNLOADED;
    private static final int F_HELD = io.github.genichimaruo.singulo.forge.JetForgeBlockEntity.HELD;

    private State forgeState() {
        int phase = v(DeviceMenu.Forge.PHASE);
        int hold = v(DeviceMenu.Forge.HOLD);
        if (v(DeviceMenu.Forge.FORMED) == 0 && hold != F_UNLOADED) {
            return new State(Panel.Status.BROKEN, GuiSkin.BAD, tr("not_formed"), List.of());
        }
        Component reason = switch (hold) {
            case io.github.genichimaruo.singulo.forge.JetForgeBlockEntity.NO_POWER -> tr("forge.no_power");
            case io.github.genichimaruo.singulo.forge.JetForgeBlockEntity.OUTPUT_FULL -> tr("forge.output_full");
            case io.github.genichimaruo.singulo.forge.JetForgeBlockEntity.NO_CORE -> tr("forge.no_core");
            case io.github.genichimaruo.singulo.forge.JetForgeBlockEntity.UNLOADED -> tr("forge.unloaded");
            case io.github.genichimaruo.singulo.forge.JetForgeBlockEntity.HELD -> tr("forge.held");
            default -> null;
        };
        int bh = v(DeviceMenu.Forge.BH);
        if (bh == io.github.genichimaruo.singulo.forge.JetForgeBlockEntity.BH_IGNITING) {
            return new State(Panel.Status.RUN, GuiSkin.WARN, tr("forge.igniting", v(DeviceMenu.Forge.IGNITION_PCT), v(DeviceMenu.Forge.IGNITION_SECS)),
                    List.of(tr("forge.ignite", v(DeviceMenu.Forge.IGNITION_GFE))));
        }
        if (phase == 0) {
            if (reason != null) {
                return new State(hold == F_HELD ? Panel.Status.OFF : Panel.Status.WARN, GuiSkin.WARN, reason, List.of());
            }
            return new State(Panel.Status.IDLE, GuiSkin.IDLE, tr("forge.idle"), List.of());
        }
        Component running = tr("forge.running", tr("forge.phase." + phase), forgeElapsed(phase) / 20, forgeStart(7) / 20);
        if (reason != null) return new State(Panel.Status.WARN, GuiSkin.WARN, reason, List.of(running));
        int paid = v(DeviceMenu.Forge.PAYMENT_FE);
        long need = JetForgeBlockEntity.phaseDemand(phase, v(DeviceMenu.Forge.IRRADIATE_FE));
        if (paid > 0 && paid < need) {
            double speed = PowerCurve.speed((double) paid / need, JetForgeBlockEntity.POWER_EXPONENT);
            return new State(Panel.Status.WARN, GuiSkin.WARN, Component.translatable("gui.singulo.curve.speed",
                    PowerCurve.percent(speed)), List.of(running));
        }
        return new State(Panel.Status.RUN, GuiSkin.OK, running, List.of());
    }

    /** 施設を横から見た図: 排熱側の杯・炉心・3つの収束リング・照射室。段階に合わせてジェットとビームが伸び、素材が熱を帯びる。 */
    /** 点火のボタン（コアの右）。 */
    private static final int IGNITE_X = 76, IGNITE_Y = 84, IGNITE_W = 18, IGNITE_H = 16;

    private boolean canIgnite() {
        return v(DeviceMenu.Forge.BH) == io.github.genichimaruo.singulo.forge.JetForgeBlockEntity.BH_NONE && v(DeviceMenu.Forge.SEED) != 0
                && v(DeviceMenu.Forge.FORMED) != 0;
    }

    private long forgeStart(int phase) {
        long ticks = 0;
        for (int p = 1; p < phase; p++) ticks += v(DeviceMenu.Forge.FIRST_DURATION + p - 1);
        return ticks;
    }

    private long forgeElapsed(int phase) {
        return phase == 0 ? 0 : forgeStart(phase) + v(DeviceMenu.Forge.PHASE_TICK);
    }

    private void drawForge(GuiGraphicsExtractor g, double t, int mouseX, int mouseY) {
        int phase = v(DeviceMenu.Forge.PHASE);
        int hold = v(DeviceMenu.Forge.HOLD);
        boolean stalled = hold != F_OK;
        long total = Math.max(1, forgeStart(7));
        float k = forgeElapsed(phase) / (float) total;
        boolean core = v(DeviceMenu.Forge.CORE) != 0;
        boolean igniting = v(DeviceMenu.Forge.BH) == io.github.genichimaruo.singulo.forge.JetForgeBlockEntity.BH_IGNITING;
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
        int batch = Math.max(1, v(DeviceMenu.Forge.BATCH));
        // 並列カセットが効いているときだけ、照射室の上に受け口の数を灯す
        if (batch > 1) {
            if (batch > 4) {
                String quantity = "×" + io.github.genichimaruo.singulo.energy.EnergyText.shortForm(batch);
                g.text(font, quantity, cx(152) - font.width(quantity), cy(23), 0xFFBFE6FF, false);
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
        int focusDuration = Math.max(1, v(DeviceMenu.Forge.FIRST_DURATION + 2));
        int lit = phase == 3 ? (int) Math.min(3, 1 + 3L * v(DeviceMenu.Forge.PHASE_TICK) / focusDuration)
                : phase == 4 || phase == 5 ? 3 : 0;
        for (int i = 0; i < 3; i++) {
            int c = i < lit ? 0xFFA8E4FF : 0xFF2A3448;
            g.fill(cx(rings[i]), cy(ay - ringH[i]), cx(rings[i] + 2), cy(ay - 2), c);
            g.fill(cx(rings[i]), cy(ay + 3), cx(rings[i] + 2), cy(ay + ringH[i] + 1), c);
        }
        // 照射室の枠
        g.outline(cx(cage0), cy(ay - 8), cage1 - cage0 + 1, 17, phase >= 1 && phase <= 5 ? 0xFF7FD0FF : 0xFF3A4660);
        // ジェットとビーム
        float flicker = stalled ? 0.4F + 0.3F * (float) Math.sin(t * 2.3) : 1;
        if (phase >= 2 && phase <= 5) {
            int reach = phase == 2 ? bh + 22 : phase == 3 ? rings[Math.max(0, lit - 1)] + 14 : mat;
            int wide = phase == 2 ? 3 : phase == 3 ? 2 : 1;
            int col = phase >= 4 ? lerp(0xFFBFE6FF, 0xFFFFFFFF, 0.5F + 0.5F * (float) Math.sin(t * 0.6)) : 0xFF7E90FF;
            g.fill(cx(bh + 2), cy(ay - wide), cx(Math.min(reach, mat)), cy(ay + wide + 1), (col & 0xFFFFFF) | ((int) (255 * flicker) << 24));
            g.fill(cx(sink + 2), cy(ay - 3), cx(bh - 2), cy(ay + 4), 0x7E70FF | ((int) (160 * flicker) << 24));
        }
        // 点火中: 種が光りながら膨らみ、満ちると一点へ崩れる
        if (igniting) {
            float pct = v(DeviceMenu.Forge.IGNITION_PCT) / 100F;
            int r = 1 + Math.round(5 * pct * (0.85F + 0.15F * (float) Math.sin(t * 0.8)));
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
            g.outline(cx(bh) - 3, cy(ay - 4), 8, 9, lerp(0xFF402010, 0xFFFFB070, power));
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
        int[][] at = DeviceMenu.slotPos(kind);
        for (int[] a : at) {
            Panel.slot(g, skin, leftPos + a[0], topPos + a[1]);
        }
        g.outline(leftPos + at[0][0] - 2, topPos + at[0][1] - 2, 20, 20, core ? 0xFFFFB070 : MAGENTA);
        g.outline(leftPos + at[4][0] - 2, topPos + at[4][1] - 2, 20, 20, CYAN);
        // スロットの説明は空のときだけ（物が入っていれば、その物の説明と重ならないように出さない）
        Component[] slotHints = {tr("forge.core"), tr("forge.inputs"), tr("forge.inputs"), tr("forge.inputs"), tr("forge.output"),
                tr("forge.empties"), tr("forge.cassette")};
        if (menu.slots.get(DeviceMenu.Forge.SLOT_CASSETTE).getItem().isEmpty()) {
            int[] c = at[DeviceMenu.Forge.SLOT_CASSETTE];
            Panel.ghost(g, leftPos + c[0], topPos + c[1], "collapsar_parallel_cassette");
        }
        for (int i = 0; i < at.length; i++) {
            if (!menu.slots.get(i).hasItem() && menu.getCarried().isEmpty()) {
                hint(at[i][0] - OX, at[i][1], 16, 16, slotHints[i]);
            }
        }
        // 冷媒（完成品の下）と電力（右のゲージ）
        int coolant = v(DeviceMenu.Forge.COOLANT);
        int tank = io.github.genichimaruo.singulo.data.PackBalance.dedicatedTank(io.github.genichimaruo.singulo.forge.JetForgeBlockEntity.TANK_CAPACITY);
        bar(g, cx(158), cy(58), 20, 4, coolant / (float) tank, 0xFF4A8CC8, 0xFFBFE6FF);
        hint(157, 56, 22, 8, tr("forge.coolant", coolant, tank));
        long buf = v(DeviceMenu.Forge.BUFFER_MFE) * 1_000_000L;
        long cap = Math.max(1, v(DeviceMenu.Forge.CAPACITY_MFE)) * 1_000_000L;
        long intake = v(DeviceMenu.Forge.INTAKE_MFE) * 1_000_000L;
        long fullDemand = v(DeviceMenu.Forge.IRRADIATE_FE);
        long demand = phase == 0 ? fullDemand : JetForgeBlockEntity.phaseDemand(phase, fullDemand);
        int paid = v(DeviceMenu.Forge.PAYMENT_FE);
        boolean reduced = paid > 0 && paid < demand;
        Component powerLine = tr("forge.power", EnergyText.of(buf), EnergyText.of(cap), EnergyText.of(intake));
        // 1回の加工の電力のめやす: 照射の電力 × (照射の tick + 点火と収束の分)
        long runEnergy = fullDemand / 4 * v(DeviceMenu.Forge.FIRST_DURATION + 1)
                + fullDemand / 2 * focusDuration + fullDemand * v(DeviceMenu.Forge.FIRST_DURATION + 3);
        Component demandLine = tr("forge.demand", String.format(java.util.Locale.ROOT, "%,d FE", demand), EnergyText.of(runEnergy) + " FE");
        Component[] powerTip = {powerLine, demandLine};
        double speed = 0;
        if (phase != 0 && demand > 0 && (paid > 0 || hold == F_NO_POWER)) {
            double supply = (double) paid / demand;
            speed = PowerCurve.speed(supply, JetForgeBlockEntity.POWER_EXPONENT);
            powerTip = new Component[]{powerLine, demandLine,
                    Component.translatable("gui.singulo.curve.paid", String.format(java.util.Locale.ROOT, "%,d FE", paid)),
                    Component.translatable("gui.singulo.curve.supply", PowerCurve.percent(supply)),
                    Component.translatable("gui.singulo.curve.speed", PowerCurve.percent(speed)),
                    Component.translatable("gui.singulo.curve.efficiency", PowerCurve.percent(supply > 0 ? speed / supply : 0))};
        }
        Panel.gauge(g, skin, cx(BAR_X), cy(BAR_Y), BAR_W, BAR_H, buf / (double) cap, Panel.GLOW);
        hint(BAR_X - 1, BAR_Y - 1, BAR_W + 2, BAR_H + 2, powerTip);
        if (reduced) {
            value(g, 104, 88, Panel.Icon.SPEED, GuiSkin.WARN, PowerCurve.percent(speed), GuiSkin.WARN, powerTip);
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
        hint(IGNITE_X, IGNITE_Y, IGNITE_W, IGNITE_H, core ? tr("forge.active") : tr("forge.ignite", v(DeviceMenu.Forge.IGNITION_GFE)));
    }

    // ------------------------------------------------------------------ ワームホール生成器

    private void drawGenerator(GuiGraphicsExtractor g, double t) {
        float p = v(DeviceMenu.Gen.PROGRESS) / (float) io.github.genichimaruo.singulo.wormhole.WormholeGeneratorBlockEntity.GENERATE_TICKS;
        boolean running = p > 0;
        vortex(g, cx(100), cy(46), 20, t, running ? 0.05F + 0.25F * p : 0.02F, running ? 0.5F + 0.5F * p : 0.3F);
        ring(g, cx(100), cy(46), 30, p, lerp(CYAN, 0xFFFFFFFF, p), 0xFF262C48, 40);
        // 受けている電力（必要な量に対して）
        float in = Math.min(1F, v(DeviceMenu.Gen.RECEIVED) / (float) Math.max(1, v(DeviceMenu.Gen.REQUIRED)));
        bar(g, cx(20), cy(76), 160, 4, in, MAGENTA, in >= 1 ? GuiSkin.OK : CYAN);
        hint(19, 74, 162, 8, tr("generator.input", EnergyText.of(v(DeviceMenu.Gen.RECEIVED)), EnergyText.of(v(DeviceMenu.Gen.REQUIRED))));
        int[][] at = DeviceMenu.slotPos(kind);
        for (int i = 0; i < 2; i++) {
            Slot s = menu.slots.get(i);
            Panel.slot(g, skin, leftPos + at[i][0], topPos + at[i][1]);
            g.outline(leftPos + at[i][0] - 2, topPos + at[i][1] - 2, 20, 20, i == 0 ? CYAN : MAGENTA);
            int remain = v(i == 0 ? DeviceMenu.Gen.REMAIN_0 : DeviceMenu.Gen.REMAIN_1);
            if (s.hasItem() && remain > 0) {
                stat(g, at[i][0] - 2, at[i][1] + 20, Panel.Icon.HOURGLASS, skin.dim(), remain / 20 + "s",
                        remain < 400 ? GuiSkin.WARN : skin.text(), List.of(tr("generator.expires", remain / 20)));
            }
        }
    }

    // ------------------------------------------------------------------ ワームホールの口

    private static final int MOUTH_BTN_Y = 22;
    private static final int MOUTH_MINUS_X = 132;
    private static final int MOUTH_PLUS_X = 174;
    private static final int BTN = 16;

    private void drawMouth(GuiGraphicsExtractor g, double t, int mouseX, int mouseY) {
        int passage=v(DeviceMenu.Mouth.PASSAGE);
        if (passage > 0) {
            // 縫合した口: 渦のまわりを、光る糸の縫い目が四隅から囲む
            int c = passage == 2 ? 0xFFFFEBC0 : GuiSkin.WARN;
            for (int i = 0; i < 6; i++) {
                int y = 24 + i * 11;
                g.fill(cx(20), cy(y), cx(25), cy(y + 1), c);
                g.fill(cx(87), cy(y), cx(92), cy(y + 1), c);
            }
        }
        hint(20, 20, 72, 64, tr("mouth.passage." + passage));
        int size = v(DeviceMenu.Mouth.SIZE);
        int target = v(DeviceMenu.Mouth.TARGET);
        // 喉の大きさを入れ子の輪で（今の大きさは明るく、目標は暗く）
        for (int s = 1; s <= 3; s++) {
            int r = 10 + s * 9;
            int col = s <= size ? lerp(CYAN, MAGENTA, s / 3F) : (s <= target ? 0xFF4A4F7A : 0xFF1C2038);
            ring(g, cx(56), cy(52), r, 1, col, col, 18 + s * 8);
        }
        vortex(g, cx(56), cy(52), 6 + size * 5, t, 0.04F + 0.03F * size, size > 0 ? 0.9F : 0.3F);
        iconButton(g, cx(MOUTH_MINUS_X), cy(MOUTH_BTN_Y), false, mouseX, mouseY, target > 1);
        iconButton(g, cx(MOUTH_PLUS_X), cy(MOUTH_BTN_Y), true, mouseX, mouseY, target < 3);
        int side = 2 * size + 1;
        int goal = 2 * target + 1;
        // 目標の大きさ（ボタンの間）
        String goalText = goal + "×" + goal;
        g.text(font, goalText, cx(MOUTH_MINUS_X + BTN + (MOUTH_PLUS_X - MOUTH_MINUS_X - BTN - font.width(goalText)) / 2),
                cy(MOUTH_BTN_Y + 4), skin.text(), false);
        hint(MOUTH_MINUS_X, MOUTH_BTN_Y, MOUTH_PLUS_X + BTN - MOUTH_MINUS_X, BTN, tr("mouth.size", side, side, goal, goal));
        int s = Math.max(0, Math.min(3, size));
        int ports = v(DeviceMenu.Mouth.PORTS);
        int portLimit = v(DeviceMenu.Mouth.PORT_LIMIT);
        int y = 48;
        value(g, 100, y, Panel.Icon.RANGE, CYAN, side + "×" + side, skin.text(), tr("mouth.size", side, side, goal, goal));
        value(g, 100, y + STAT_PITCH, Panel.Icon.BOLT, Panel.GLOW,
                limit(io.github.genichimaruo.singulo.wormhole.WormholeMouthBlockEntity.ENERGY_PER_TICK[s]) + " FE/t", skin.text(),
                tr("mouth.bandwidth", limit(io.github.genichimaruo.singulo.wormhole.WormholeMouthBlockEntity.ENERGY_PER_TICK[s]),
                        limit(io.github.genichimaruo.singulo.wormhole.WormholeMouthBlockEntity.ITEMS_PER_TICK[s]),
                        limit(io.github.genichimaruo.singulo.wormhole.WormholeMouthBlockEntity.FLUID_PER_TICK[s])));
        value(g, 100, y + STAT_PITCH * 2, Panel.Icon.INFO, ports > portLimit ? GuiSkin.WARN : skin.dim(),
                Math.min(ports, portLimit) + "/" + portLimit, ports > portLimit ? GuiSkin.WARN : skin.text(),
                tr("mouth.ports", Math.min(ports, portLimit), portLimit, ports));
        if (v(DeviceMenu.Mouth.CROSS) != 0) {
            value(g, 100, y + STAT_PITCH * 3, Panel.Icon.STAR, MAGENTA, "", skin.text(), tr("mouth.cross"));
        }
        // 燃料のスロットと、もつ時間（猶予・燃料切れ）
        int[] f = DeviceMenu.slotPos(kind)[0];
        Panel.slot(g, skin, leftPos + f[0], topPos + f[1]);
        g.outline(leftPos + f[0] - 2, topPos + f[1] - 2, 20, 20, MAGENTA);
        int tpm = v(DeviceMenu.Mouth.TICKS_PER_MATTER);
        stat(g, f[0] + 22, f[1] + 4, Panel.Icon.HOURGLASS, skin.dim(), tpm > 0 ? String.format("%.1fm", tpm / 1200.0) : "-", skin.text(),
                List.of(tpm > 0 ? tr("mouth.upkeep", String.format("%.1f", tpm / 1200.0)) : tr("mouth.upkeep_none")));
        int grace = v(DeviceMenu.Mouth.GRACE);
        if (grace > 0) {
            stat(g, f[0] + 22, f[1] + 4 + STAT_PITCH, Panel.Icon.STAR, GuiSkin.OK, grace / 20 + "s", GuiSkin.OK,
                    List.of(tr("mouth.grace", grace / 20)));
        } else if (v(DeviceMenu.Mouth.STARVE) > 0) {
            int left = (io.github.genichimaruo.singulo.wormhole.WormholeMouthBlockEntity.SHRINK_TICKS - v(DeviceMenu.Mouth.STARVE)) / 20;
            stat(g, f[0] + 22, f[1] + 4 + STAT_PITCH, Panel.Icon.HOURGLASS, GuiSkin.WARN, left + "s", GuiSkin.WARN,
                    List.of(tr("mouth.starving", left)));
        }
    }

    /** アイコンのボタン（16×16、−か＋）。 */
    private void iconButton(GuiGraphicsExtractor g, int bx, int by, boolean plus, int mouseX, int mouseY, boolean enabled) {
        boolean hover = enabled && Panel.inside(mouseX, mouseY, bx, by, BTN, BTN);
        int d = Panel.button(g, skin, bx, by, BTN, BTN, !enabled ? Panel.Press.DISABLED : hover ? Panel.Press.HOVER : Panel.Press.NORMAL);
        int c = enabled ? skin.text() : skin.dim();
        if (plus) {
            Panel.plusIcon(g, bx + 6, by + 6 + d, c);
        } else {
            Panel.minusIcon(g, bx + 6, by + 6 + d, c);
        }
    }

    // ------------------------------------------------------------------ ワームホール・ポート

    /** ポート番号の7つの丸（左が 64、右が 1。押すとオンオフが切り替わり、オンの丸の和が番号）。 */
    private static final int BIT_Y = 94;
    private static final int BIT_X = 10;
    private static final int BIT_SIZE = 12;
    private static final int BIT_GAP = 6;

    /** 丸 i（左から）の x。左の丸ほど上のビット。 */
    private static int bitX(int i) {
        return BIT_X + i * (BIT_SIZE + BIT_GAP);
    }

    private static int bitOf(int i) {
        return DeviceMenu.Port.BITS - 1 - i;
    }

    /** 丸いボタン（12×12）。オンなら光る。 */
    private void roundButton(GuiGraphicsExtractor g, int bx, int by, boolean on, boolean hover) {
        int edge = hover ? 0xFFFFFFFF : on ? CYAN : skin.hi();
        int fill = on ? CYAN : skin.button();
        int[] rows = {4, 2, 1, 1, 0, 0, 0, 0, 1, 1, 2, 4};
        for (int r = 0; r < BIT_SIZE; r++) {
            int a = rows[r];
            g.fill(bx + a, by + r, bx + BIT_SIZE - a, by + r + 1, edge);
            if (r > 0 && r < BIT_SIZE - 1) {
                int b = Math.max(a, 1) + (r == 1 || r == BIT_SIZE - 2 ? 1 : 0);
                g.fill(bx + b, by + r, bx + BIT_SIZE - b, by + r + 1, fill);
            }
        }
        if (on) {
            g.fill(bx + 4, by + 3, bx + 6, by + 5, 0xFFFFFFFF);
        }
    }

    private void drawPort(GuiGraphicsExtractor g, double t, int mouseX, int mouseY) {
        int state = v(DeviceMenu.Port.STATE);
        vortex(g, cx(40), cy(56), 18, t, state == 2 ? 0.06F : 0.015F, state == 2 ? 0.9F : 0.3F);
        if (state == DeviceMenu.Port.STATE_OVER_LIMIT) {
            // 止まっている印（渦に斜線）
            for (int k = -12; k <= 12; k++) {
                g.fill(cx(40 + k), cy(56 - k), cx(42 + k), cy(58 - k), GuiSkin.BAD);
            }
        }
        if (state == 2) {
            for (int px = 62; px < 180; px++) {
                double k = (cx(px) * 0.35 - t * 0.6) % 4;
                if ((k < 0 ? k + 4 : k) < 2) {
                    g.fill(cx(px), cy(76), cx(px) + 1, cy(77), CYAN);
                }
            }
        }
        if (state != DeviceMenu.Port.STATE_NO_MOUTH) {
            int side = 2 * v(DeviceMenu.Port.SIZE) + 1;
            int rank = v(DeviceMenu.Port.RANK);
            int lim = v(DeviceMenu.Port.LIMIT);
            value(g, 80, 30, Panel.Icon.RANGE, CYAN, side + "×" + side, skin.text(), tr("port.throat", side, side));
            value(g, 80, 30 + STAT_PITCH, Panel.Icon.INFO, rank > lim ? GuiSkin.WARN : skin.dim(), rank + "/" + lim,
                    rank > lim ? GuiSkin.WARN : skin.text(), tr("port.rank", rank, lim));
        }
        if (state == DeviceMenu.Port.STATE_LINKED) {
            Component targets = tr("port.targets", v(DeviceMenu.Port.ENERGY), v(DeviceMenu.Port.ITEMS), v(DeviceMenu.Port.FLUIDS));
            value(g, 130, 30, Panel.Icon.BOLT, Panel.GLOW, String.valueOf(v(DeviceMenu.Port.ENERGY)), skin.text(), targets);
            value(g, 130, 30 + STAT_PITCH, Panel.Icon.BOX, skin.dim(), String.valueOf(v(DeviceMenu.Port.ITEMS)), skin.text(), targets);
            value(g, 130, 30 + STAT_PITCH * 2, Panel.Icon.DROP, CYAN, String.valueOf(v(DeviceMenu.Port.FLUIDS)), skin.text(), targets);
        }
        // 番号の丸と、その右に今の番号
        int channel = v(DeviceMenu.Port.CHANNEL);
        for (int i = 0; i < DeviceMenu.Port.BITS; i++) {
            int bx = cx(bitX(i));
            boolean on = (channel >> bitOf(i) & 1) != 0;
            roundButton(g, bx, cy(BIT_Y), on, Panel.inside(mouseX, mouseY, bx, cy(BIT_Y), BIT_SIZE, BIT_SIZE));
        }
        String number = "#" + channel;
        g.text(font, number, cx(bitX(DeviceMenu.Port.BITS)), cy(BIT_Y + 2), skin.text(), false);
        hint(BIT_X, BIT_Y, bitX(DeviceMenu.Port.BITS) + font.width(number) - BIT_X, BIT_SIZE,
                tr("port.channel", channel), tr("port.channel_hint").copy().withStyle(st -> st.withColor(0xFF8A949E)));
    }

    // ------------------------------------------------------------------ 重力閉じ込めタンク

    private void drawTank(GuiGraphicsExtractor g, double time, int mouseX, int mouseY) {
        // 波と輪の角速度は 1/8、1/20、1/5 rad/tick。画素のループの前に共通の周期に収める。
        float t = (float) (time % (40 * Math.TAU));
        int amount = v(DeviceMenu.Tank.AMOUNT);
        int cap = Math.max(1, v(DeviceMenu.Tank.CAPACITY));
        // 大きな縦のタンク: ゆっくり渦を巻くダークマター
        int tx = cx(20);
        int ty = cy(20);
        int tw = 40;
        int th = 84;
        Panel.well(g, skin, tx, ty, tw, th);
        int filled = Math.round(th * Math.min(1F, amount / (float) cap));
        for (int yy = 0; yy < filled; yy++) {
            for (int xx = 0; xx < tw; xx += 2) {
                float n = Mth.sin(xx * 0.3F + (yy + t * 0.5F) * 0.25F) * Mth.cos(yy * 0.2F - t * 0.05F);
                int c = lerp(DARK_MATTER, 0xFF1A0838, 0.5F + 0.5F * n);
                g.fill(tx + xx, ty + th - 1 - yy, tx + xx + 2, ty + th - yy, c);
            }
        }
        Panel.glass(g, tx, ty + th - filled, tw, filled);
        boolean contained = v(DeviceMenu.Tank.CONTAINED) != 0;
        // 場の輪（閉じ込めている間は光る）
        for (int i = 0; i < 4; i++) {
            int ry = ty + 10 + i * 20;
            g.fill(tx - 4, ry, tx + tw + 4, ry + 1, contained ? lerp(Panel.GLOW, 0xFFFFFFFF, 0.5F + 0.5F * Mth.sin(t * 0.2F + i))
                    : 0xFF9A5050);
        }
        hint(18, 18, tw + 4, th + 4, tr("tank.label"), Component.literal(String.format("%,d / %,d mB", amount, cap)));
        int y = statsTop(3);
        value(g, 76, y, Panel.Icon.DROP, DARK_MATTER, EnergyText.shortForm(amount) + " / " + EnergyText.shortForm(cap) + " mB", skin.text(),
                tr("tank.label"), Component.literal(String.format("%,d / %,d mB", amount, cap)));
        value(g, 76, y + STAT_PITCH, Panel.Icon.BOLT, GuiSkin.WARN,
                EnergyText.of(io.github.genichimaruo.singulo.darkmatter.ContainmentTankBlockEntity.FE_PER_TICK) + " FE/t", skin.text(),
                tr("tank.upkeep", EnergyText.of(io.github.genichimaruo.singulo.darkmatter.ContainmentTankBlockEntity.FE_PER_TICK)));
        boolean enabled = v(DeviceMenu.Tank.EJECT) != 0;
        Component label = Component.translatable("gui.singulo.sides.master_" + (enabled ? "on" : "off"));
        int by = y + STAT_PITCH * 2;
        boolean hover = Panel.inside(mouseX, mouseY, cx(76), cy(by), 92, 16);
        Panel.button(g, skin, cx(76), cy(by), 92, 16, hover ? Panel.Press.HOVER : Panel.Press.NORMAL);
        AndroidStationScreen.fitCentered(g, font, label, cx(79), cy(by + 4), 86, enabled ? GuiSkin.OK : skin.text());
        hint(76, by, 92, 16, label, Component.translatable("gui.singulo.sides.face.front"));
    }

    // ------------------------------------------------------------------ ハロー捕集器

    private void drawHalo(GuiGraphicsExtractor g, double t) {
        boolean core = v(DeviceMenu.Halo.CORE) != 0;
        int x0 = cx(40);
        int y0 = cy(56);
        // 炉心へ流れ込む暗黒物質の粒
        for (int i = 0; i < 40; i++) {
            float ang = i * 2.4F;
            float r = 30 - (float) ((t * (core ? 0.6 : 0.1) + i * 3.7) % 26);
            int px = x0 + Math.round(Mth.cos(ang) * r);
            int py = y0 + Math.round(Mth.sin(ang) * r);
            g.fill(px, py, px + 1, py + 1, core ? DARK_MATTER : 0xFF8890A0);
        }
        for (int dy = -4; dy <= 4; dy++) {
            int half = (int) Math.round(Math.sqrt(Math.max(0, 20 - dy * dy)));
            g.fill(x0 - half, y0 + dy, x0 + half, y0 + dy + 1, core ? 0xFF000000 : 0xFF50565E);
        }
        int amount = v(DeviceMenu.Halo.AMOUNT);
        int buffer = Math.max(1, v(DeviceMenu.Halo.BUFFER));
        int y = statsTop(2);
        value(g, 80, y, Panel.Icon.SPEED, DARK_MATTER, v(DeviceMenu.Halo.RATE) + " mB/s", skin.text(), tr("halo.rate", v(DeviceMenu.Halo.RATE)));
        statBar(g, OX + 80, y + STAT_PITCH, Panel.Icon.DROP, DARK_MATTER, 80, amount / (double) buffer, DARK_MATTER,
                List.of(tr("halo.tank", String.format("%,d", amount), String.format("%,d", buffer)),
                        tr("halo.leak").copy().withStyle(st -> st.withColor(0xFF8A949E))));
    }

    // ------------------------------------------------------------------ 宇宙線ミュオン収集器

    private void drawMuon(GuiGraphicsExtractor g, double t) {
        // 高さの目盛り（Y=100 で0、Y=200 で最大）と、今の高さの印
        int bx = cx(24);
        int by = cy(20);
        int bh = 84;
        Panel.well(g, skin, bx, by, 8, bh);
        g.fillGradient(bx, by, bx + 8, by + bh, 0xFF78D2F0, skin.fill());
        int yy = v(DeviceMenu.Muon.Y);
        float k = Mth.clamp((yy - 100) / 100F, 0, 1);
        int my = by + bh - Math.round(bh * k);
        g.fill(bx - 4, my, bx + 12, my + 1, Panel.AMBER);
        hint(20, 18, 16, bh + 4, tr("muon.altitude", yy), tr("muon.hint").copy().withStyle(st -> st.withColor(0xFF8A949E)));
        // 降ってくる宇宙線
        boolean sky = v(DeviceMenu.Muon.SKY) != 0;
        if (sky) {
            for (int i = 0; i < 12; i++) {
                int px = cx(60 + (i * 37) % 50);
                int py = cy(18 + (int) ((t * (1.5F + i % 3) + i * 13) % 80));
                g.fill(px, py, px + 1, py + 3, 0x9978D2F0);
            }
        }
        int y = statsTop(sky ? 2 : 1);
        value(g, 44, y, Panel.Icon.OUT, Panel.AMBER, "Y" + yy, skin.text(), tr("muon.altitude", yy),
                tr("muon.hint").copy().withStyle(st -> st.withColor(0xFF8A949E)));
        if (sky) {
            value(g, 44, y + STAT_PITCH, Panel.Icon.SPEED, Panel.GLOW, String.valueOf(v(DeviceMenu.Muon.RATE)), skin.text(),
                    tr("muon.rate", v(DeviceMenu.Muon.RATE)));
        }
        Panel.arrow(g, skin, cx(120), cy(60), v(DeviceMenu.Muon.PROGRESS) / 100.0);
        int[] s = DeviceMenu.slotPos(kind)[0];
        Panel.slot(g, skin, leftPos + s[0], topPos + s[1]);
    }

    // ------------------------------------------------------------------ ストレンジ物質回収機

    private static Component strangeLink(int side) {
        return side > 0 ? tr("strange.linked", side) : tr("strange.unlinked");
    }

    private void drawStrangeCollector(GuiGraphicsExtractor g) {
        int side = v(DeviceMenu.Strange.SIZE);
        int progress = v(DeviceMenu.Strange.PROGRESS);
        int required = v(DeviceMenu.Strange.REQUIRED);
        Slot output = menu.slots.get(0);
        int y = output.y + 8;

        // 加速器の四角いリング。未接続のときは寸法の代わりに警告を出す。
        int x0 = cx(52);
        int y0 = cy(y);
        Panel.well(g, skin, x0 - 22, y0 - 22, 44, 44);
        g.outline(x0 - 20, y0 - 20, 40, 40, side > 0 ? GuiSkin.OK : skin.lo());
        if (side > 0) {
            String size = side + "×" + side;
            g.text(font, size, x0 - font.width(size) / 2, y0 - 4, skin.hi(), false);
        } else {
            Panel.statusGlyph(g, x0 - 3, y0 - 3, Panel.Status.WARN, GuiSkin.WARN);
        }
        hint(29, y - 23, 46, 46, strangeLink(side));

        // 接続が切れても数えた回数は表示する。初回同期までは分母が届いていない。
        if (required > 0) {
            Component count = tr("strange.progress", progress, required);
            Component reserve = tr("strange.reserve");
            value(g, 84, y - 4, Panel.Icon.ORB, DARK_MATTER, progress + "/" + required, skin.text(), count, reserve);
            Panel.arrow(g, skin, cx(120), cy(output.y), progress / (double) required);
            hint(120, output.y, 22, 16, count, reserve);
        }
        Panel.slot(g, skin, leftPos + output.x, cy(output.y));
        if (v(DeviceMenu.Strange.FULL) != 0) {
            g.outline(leftPos + output.x - 2, cy(output.y) - 2, 20, 20, GuiSkin.WARN);
        }
    }

    // ------------------------------------------------------------------ 重力波検出器

    private static final int OBSERVE_X = 120;
    private static final int OBSERVE_Y = 84;
    private static final int OBSERVE_W = 40;
    private static final int OBSERVE_H = 18;

    private void drawDetector(GuiGraphicsExtractor g, double t, int mouseX, int mouseY) {
        int x0 = cx(52);
        int y0 = cy(60);
        // 方位の盤（北が上）
        for (int r : new int[]{30, 20}) {
            ring(g, x0, y0, r, 1, skin.seam(), skin.seam(), 48);
        }
        for (int i = 0; i < 8; i++) {
            float ang = -Mth.HALF_PI + i * Mth.TWO_PI / 8;
            int px = x0 + Math.round(Mth.cos(ang) * 34);
            int py = y0 + Math.round(Mth.sin(ang) * 34 * 0.9F);
            g.fill(px - 1, py - 1, px + 1, py + 1, i == 0 ? Panel.RED : skin.lo());
        }
        boolean found = v(DeviceMenu.Detector.OBSERVED) != 0 && v(DeviceMenu.Detector.FOUND) != 0;
        // 観測した向きへの針（脈打つ）
        if (found) {
            float ang = -Mth.HALF_PI + v(DeviceMenu.Detector.DIRECTION) * Mth.TWO_PI / 8;
            float pulse = 0.7F + 0.3F * (float) Math.sin(t * 0.3);
            for (int s = 0; s < 28; s++) {
                int px = x0 + Math.round(Mth.cos(ang) * s);
                int py = y0 + Math.round(Mth.sin(ang) * s * 0.9F);
                g.fill(px - 1, py - 1, px + 1, py + 1, lerp(Panel.GLOW, 0xFFFFFFFF, pulse * s / 28F));
            }
            hint(16, 24, 72, 72, direction(), Component.translatable("gui.singulo.detector.band." + v(DeviceMenu.Detector.BAND)));
            value(g, 100, statsTop(1) - 16, Panel.Icon.INFO, Panel.GLOW, String.valueOf(v(DeviceMenu.Detector.BAND)), skin.text(),
                    Component.translatable("gui.singulo.detector.band." + v(DeviceMenu.Detector.BAND)));
        }
        g.fill(x0 - 2, y0 - 2, x0 + 2, y0 + 2, skin.fill());
        // 観測のボタン（電力が足りないと押せない）
        boolean can = v(DeviceMenu.Detector.ENERGY) >= v(DeviceMenu.Detector.COST);
        boolean hover = can && Panel.inside(mouseX, mouseY, cx(OBSERVE_X), cy(OBSERVE_Y), OBSERVE_W, OBSERVE_H);
        int d = Panel.button(g, skin, cx(OBSERVE_X), cy(OBSERVE_Y), OBSERVE_W, OBSERVE_H,
                !can ? Panel.Press.DISABLED : hover ? Panel.Press.HOVER : Panel.Press.NORMAL);
        Panel.icon(g, cx(OBSERVE_X + OBSERVE_W / 2 - 3), cy(OBSERVE_Y + 5) + d, Panel.Icon.RANGE, can ? skin.text() : skin.dim());
        hint(OBSERVE_X, OBSERVE_Y, OBSERVE_W, OBSERVE_H, tr("detector.observe"),
                tr("detector.cost", String.format("%,d", v(DeviceMenu.Detector.COST))).copy().withStyle(st -> st.withColor(0xFF8A949E)));
    }

    // ------------------------------------------------------------------ ボタン

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y(); int button = event.button();
        if (clickFrame(mouseX, mouseY, button)) {
            return true;
        }
        if (minecraft != null && minecraft.gameMode != null) {
            int id = -1;
            if (kind == Kind.CONTAINMENT_TANK && button == 0
                    && Panel.inside(mouseX, mouseY, cx(76), cy(statsTop(3) + STAT_PITCH * 2), 92, 16)) {
                id = DeviceMenu.Tank.BUTTON_EJECT;
            } else if (kind == Kind.FLUID_PUMP && button == 0) {
                for (int i = 0; i < PUMP_FACES.length; i++) {
                    int side = PUMP_FACES[i].get3DDataValue();
                    if (side != v(DeviceMenu.Pump.INTAKE) && Panel.inside(mouseX, mouseY, cx(pumpX(i)), cy(pumpY(i)), 54, 26)) id = side;
                }
            } else if (kind == Kind.WORMHOLE_MOUTH) {
                if (Panel.inside(mouseX, mouseY, cx(MOUTH_MINUS_X), cy(MOUTH_BTN_Y), BTN, BTN)) {
                    id = DeviceMenu.Mouth.BUTTON_SMALLER;
                } else if (Panel.inside(mouseX, mouseY, cx(MOUTH_PLUS_X), cy(MOUTH_BTN_Y), BTN, BTN)) {
                    id = DeviceMenu.Mouth.BUTTON_BIGGER;
                }
            } else if (kind == Kind.WORMHOLE_PORT) {
                for (int i = 0; i < DeviceMenu.Port.BITS; i++) {
                    if (Panel.inside(mouseX, mouseY, cx(bitX(i)), cy(BIT_Y), BIT_SIZE, BIT_SIZE)) {
                        id = DeviceMenu.Port.BUTTON_BIT + bitOf(i);
                    }
                }
            } else if (kind == Kind.DETECTOR
                    && Panel.inside(mouseX, mouseY, cx(OBSERVE_X), cy(OBSERVE_Y), OBSERVE_W, OBSERVE_H)) {
                id = DeviceMenu.Detector.BUTTON_OBSERVE;
            } else if (kind == Kind.JET_FORGE && canIgnite()
                    && Panel.inside(mouseX, mouseY, cx(IGNITE_X), cy(IGNITE_Y), IGNITE_W, IGNITE_H)) {
                id = DeviceMenu.Forge.BUTTON_IGNITE;
            }
            if (id >= 0) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }
}
