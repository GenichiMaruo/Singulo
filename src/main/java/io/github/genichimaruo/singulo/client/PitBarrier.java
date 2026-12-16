package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.construction.OpenPitPlan.Area;
import java.util.List;
import org.jspecify.annotations.Nullable;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 採掘範囲を囲う光の壁。琥珀の幕に黄黒の帯が流れ、光の筋が外周を走り、走査線が下から昇る。近づくと六角の格子が浮かぶ。
 * <p>
 * 半透明の部品は同じ面で突き合わせ、重ねない。重ねると、視点によって前後が入れ替わってちらつく。動く光は足し合わせで描くので、
 * 幕の上に重ねても順番によらない。
 */
final class PitBarrier {
    private static final int AMBER = 0xFFB84A, HOT = 0xFFE3A6, PULSE = 0x7FEFFF, BENCH = 0x5FE3F0;
    /** 足場の手すりと同じ金具と帯の色。 */
    private static final int STEEL = 0x233148, YELLOW = 0xFFCC38, BLACK = 0x111827;
    /** 壁を範囲の外へ離す幅と、角の柱のために空ける幅。範囲いっぱいの岩の側面と重ねない。 */
    private static final float WALL = 0.06F, POST = 0.08F, HEIGHT = 2;
    /** 帯の高さ（下端と上端）と、縞の幅・傾き。 */
    private static final float TAPE = 1, TAPE_TOP = 1.3F, STRIPE = 0.5F, SLANT = 0.3F;
    private static final int PANEL = 4;
    /** 角の発光機の、光の柱の下端と上端。 */
    private static final float FOOT = 0.17F, HEAD = 2.2F;
    /** 外周を走る光の間隔と長さ。 */
    private static final float PULSE_GAP = 14, PULSE_TAIL = 5, PULSE_NOSE = 0.5F;
    /** 六角格子の大きさと、見え始める距離。3段で帯の下にちょうど収まる。 */
    private static final float CELL = 0.2F, CELL_WIDTH = CELL * Mth.sqrt(3), REACH = 9;

    private final PoseStack pose;
    private final double time;
    private final boolean running;

    @FunctionalInterface
    private interface Ink {
        void at(float x, float y, float z, int rgb, int alpha);
    }

    private PitBarrier(PoseStack pose, double time, boolean running) {
        this.pose = pose;
        this.time = time;
        this.running = running;
    }

    /**
     * rim は範囲、ground は壁の足元、camera は描く原点からのカメラの位置。bench は作業中の段（なければ null）。
     * 種類の違う入れ物を行き来すると、シェーダーパックの使用時は前の入れ物が閉じる。固体・半透明・足し合わせの順に1回ずつ使う。
     */
    static void draw(PoseStack pose, MultiBufferSource buffers, double time, boolean running, Area rim, float ground, Vec3 camera,
                     @Nullable Area bench, float benchY) {
        var barrier = new PitBarrier(pose, time, running);
        var edges = Edge.around(rim);
        var last = pose.last();

        var solid = buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityCutout(FxDraw.WHITE));
        for (var edge : edges) barrier.pylon(edge, ground, () -> barrier.hardware(solid));

        var soft = FxDraw.lateGlow(buffers);
        // 向きで明るさが変わらないよう、法線はすべて上に向ける。
        Ink late = (x, y, z, rgb, alpha) -> FxDraw.vertex(soft, last, x, y, z, rgb, alpha, FxDraw.FULL_BRIGHT, 0, 1, 0);
        for (var edge : edges) {
            film(late, edge, ground);
            barrier.tape(late, edge, ground);
            barrier.pylon(edge, ground, () -> barrier.beam(soft));
        }
        if (bench != null) for (var edge : Edge.around(bench)) {
            edge.ledge(late, -0.05F, -0.25F, benchY, BENCH, 190);
            edge.panel(late, -0.05F, 0.05F, edge.length - 0.05F, benchY, benchY + 0.22F, BENCH, 200, 0);
        }

        var bright = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
        Ink glow = (x, y, z, rgb, alpha) -> FxVolume.v(bright, last, x, y, z, rgb, alpha);
        float round = 0, before = 0;
        for (var edge : edges) round += edge.to() - edge.from();
        for (var edge : edges) {
            barrier.scan(glow, edge, ground);
            barrier.pulses(glow, edge, ground, before, round);
            barrier.cells(glow, edge, ground, camera);
            barrier.pylon(edge, ground, () -> barrier.aura(bright));
            before += edge.to() - edge.from();
        }
        if (bench != null) barrier.survey(glow, bench, benchY);
    }

    /** 上から見て時計回りに並ぶ1辺。u は辺に沿った距離、out は範囲の外へ離れる距離。 */
    private record Edge(float x, float z, int dx, int dz, float length) {
        static List<Edge> around(Area a) {
            float x0 = a.x0(), z0 = a.z0(), x1 = a.x1() + 1, z1 = a.z1() + 1;
            return List.of(new Edge(x0, z0, 1, 0, x1 - x0), new Edge(x1, z0, 0, 1, z1 - z0),
                    new Edge(x1, z1, -1, 0, x1 - x0), new Edge(x0, z1, 0, -1, z1 - z0));
        }

        void at(Ink ink, float u, float out, float y, int rgb, int alpha) {
            ink.at(x + dx * u + dz * out, y, z + dz * u - dx * out, rgb, alpha);
        }

        /** 縦の面。low は下の辺、high は上の辺の濃さ。 */
        void panel(Ink ink, float out, float from, float to, float y0, float y1, int rgb, int low, int high) {
            at(ink, from, out, y0, rgb, low);
            at(ink, to, out, y0, rgb, low);
            at(ink, to, out, y1, rgb, high);
            at(ink, from, out, y1, rgb, high);
        }

        /** 辺に沿った水平な光。near から far へ消え、角は45度で突き合わせる。 */
        void ledge(Ink ink, float near, float far, float y, int rgb, int alpha) {
            at(ink, -near, near, y, rgb, alpha);
            at(ink, length + near, near, y, rgb, alpha);
            at(ink, length + far, far, y, rgb, 0);
            at(ink, -far, far, y, rgb, 0);
        }

        float from() { return POST - WALL; }
        float to() { return length + WALL - POST; }
    }

    private static void film(Ink late, Edge e, float ground) {
        // 柱と柱の間は、壁の足元まで地面の光をつなぐ。
        e.at(late, e.from(), WALL, ground, AMBER, 130);
        e.at(late, e.to(), WALL, ground, AMBER, 130);
        e.at(late, e.to(), WALL + POST, ground, AMBER, 130);
        e.at(late, e.from(), WALL + POST, ground, AMBER, 130);
        e.ledge(late, WALL + POST, WALL + POST + 0.3F, ground, AMBER, 130);
        // 長い幕を1枚で張ると、奥の壁との前後が中心どうしの距離で決まって入れ替わる。短く区切る。
        for (float from = e.from(); from < e.to(); ) {
            float to = Mth.floor(from + PANEL);
            if (e.to() - to < 1) to = e.to();
            e.panel(late, WALL, from, to, ground, ground + 0.16F, AMBER, 215, 78);
            e.panel(late, WALL, from, to, ground + 0.16F, ground + TAPE, AMBER, 78, 46);
            e.panel(late, WALL, from, to, ground + TAPE_TOP, ground + HEIGHT, AMBER, 72, 0);
            from = to;
        }
    }

    /** 斜めの縞。1マスに黄と黒を1本ずつ置き、外周を時計回りに流す。両端は柱の位置で切る。 */
    private void tape(Ink late, Edge e, float ground) {
        float flow = (float) (time * (running ? 0.04 : 0.015) % 1), first = Mth.floor(e.from()) - 2 + flow;
        for (int i = 0; first + i * STRIPE < e.to(); i++) {
            float x = first + i * STRIPE;
            float a = Mth.clamp(x, e.from(), e.to()), b = Mth.clamp(x + STRIPE, e.from(), e.to());
            float c = Mth.clamp(x + SLANT, e.from(), e.to()), d = Mth.clamp(x + STRIPE + SLANT, e.from(), e.to());
            if (d <= c && b <= a) continue;
            int rgb = i % 2 == 0 ? YELLOW : BLACK;
            e.at(late, a, WALL, ground + TAPE, rgb, 235);
            e.at(late, b, WALL, ground + TAPE, rgb, 235);
            e.at(late, d, WALL, ground + TAPE_TOP, rgb, 235);
            e.at(late, c, WALL, ground + TAPE_TOP, rgb, 235);
        }
    }

    /** 下から昇る走査線と、その尾。昇りきったら少し休む。 */
    private void scan(Ink glow, Edge e, float ground) {
        double period = running ? 60 : 110;
        float y = (float) (time % period / period) * HEIGHT * 1.6F, tail = 0.6F;
        float low = Math.max(0, y - tail), high = Math.min(HEIGHT, y);
        float fade = 1 - Mth.clamp((y - HEIGHT + 0.6F) / 0.6F, 0, 1);
        if (low < high) e.panel(glow, WALL, e.from(), e.to(), ground + low, ground + high, AMBER,
                (int) (85 * fade * (low - y + tail) / tail), (int) (85 * fade * (high - y + tail) / tail));
        if (fade > 0) e.panel(glow, WALL, e.from(), e.to(), ground + y, ground + y + 0.03F, HOT, (int) (190 * fade), (int) (190 * fade));
    }

    /** 帯の両縁と足元を、外周に沿って走る光。 */
    private void pulses(Ink glow, Edge e, float ground, float before, float round) {
        int count = Math.max(1, Math.round(round / PULSE_GAP));
        double ahead = time * (running ? 0.45 : 0.2);
        for (int i = 0; i < count; i++) {
            float head = (float) ((ahead + (double) round * i / count) % round);
            pulse(glow, e, ground, head - before);
            // 1周の継ぎ目をまたぐ尾と先頭。
            if (head < PULSE_TAIL) pulse(glow, e, ground, head + round - before);
            if (head + PULSE_NOSE > round) pulse(glow, e, ground, head - round - before);
        }
    }

    private static void pulse(Ink glow, Edge e, float ground, float head) {
        // 角の向こうの辺へ続く分は、辺の端で切る。
        head += e.from();
        for (int i = 0; i < 5; i++) {
            // 尾は4つに分けてなめらかに消し、先頭は短くぼかす。
            float a = Math.max(e.from(), head - PULSE_TAIL * (4 - i) / 4), b = Math.min(e.to(), i == 4 ? head + PULSE_NOSE : head - PULSE_TAIL * (3 - i) / 4);
            if (a >= b) continue;
            int low = strength(a, head), high = strength(b, head);
            streak(glow, e, a, b, ground + TAPE - 0.035F, ground + TAPE, low, low, high, high);
            streak(glow, e, a, b, ground + TAPE_TOP, ground + TAPE_TOP + 0.035F, low, low, high, high);
            streak(glow, e, a, b, ground, ground + 0.05F, low, low, high, high);
            streak(glow, e, a, b, ground + TAPE - 0.3F, ground + TAPE, 0, low / 3, 0, high / 3);
            streak(glow, e, a, b, ground + TAPE, ground + TAPE_TOP, low / 4, low / 4, high / 4, high / 4);
            streak(glow, e, a, b, ground + TAPE_TOP, ground + TAPE_TOP + 0.3F, low / 3, 0, high / 3, 0);
        }
    }

    private static int strength(float u, float head) {
        float t = Mth.clamp(u > head ? 1 - (u - head) / PULSE_NOSE : 1 - (head - u) / PULSE_TAIL, 0, 1);
        return (int) (240 * t * t);
    }

    private static void streak(Ink glow, Edge e, float a, float b, float y0, float y1, int aLow, int aHigh, int bLow, int bHigh) {
        e.at(glow, a, WALL, y0, PULSE, aLow);
        e.at(glow, b, WALL, y0, PULSE, bLow);
        e.at(glow, b, WALL, y1, PULSE, bHigh);
        e.at(glow, a, WALL, y1, PULSE, aHigh);
    }

    /** カメラのまわりだけに浮かぶ六角の格子。波が通り、ときどき1つずつ灯る。 */
    private void cells(Ink glow, Edge e, float ground, Vec3 camera) {
        float x = (float) camera.x - e.x, z = (float) camera.z - e.z;
        float u = x * e.dx + z * e.dz, out = x * e.dz - z * e.dx - WALL, y = (float) camera.y - ground;
        if (Math.abs(out) >= REACH) return;
        float half = Mth.sqrt(REACH * REACH - out * out);
        int first = Math.max(0, Mth.floor((u - half) / CELL_WIDTH)), last = Mth.ceil(Math.min(e.length, u + half) / CELL_WIDTH);
        float wave = (float) (time * 0.11 % Mth.TWO_PI), blink = (float) (time * 0.04 % Mth.TWO_PI);
        for (int row = 0; row < 3; row++) for (int column = first; column <= last; column++) {
            float cu = (column + (row == 1 ? 1 : 0.5F)) * CELL_WIDTH, cy = CELL + row * CELL * 1.5F;
            if (cu - CELL_WIDTH / 2 < e.from() || cu + CELL_WIDTH / 2 > e.to()) continue;
            float far = Mth.sqrt(Mth.square(cu - u) + out * out + Mth.square(cy - y)) / REACH;
            if (far >= 1) continue;
            float near = Math.min(1, (1 - far) * 1.6F);
            int alpha = (int) (near * (62 + 48 * Mth.sin(cu * 1.3F + row * 0.9F - wave)));
            int seed = Mth.murmurHash3Mixer(column * 31 + row * 7 + e.dx * 1013 + e.dz * 2027 + 1);
            float lit = Math.max(0, Mth.sin(blink + (seed & 1023) / 1023F * Mth.TWO_PI));
            lit *= lit;
            lit *= lit * lit;
            hexagon(glow, e, cu, ground + cy, alpha, (int) (near * 70 * lit * lit));
        }
    }

    private static void hexagon(Ink glow, Edge e, float u, float y, int line, int fill) {
        for (int i = 0; i < 6; i++) {
            float a = Mth.HALF_PI + i * Mth.PI / 3, b = a + Mth.PI / 3;
            float ax = Mth.cos(a) * CELL, ay = Mth.sin(a) * CELL, bx = Mth.cos(b) * CELL, by = Mth.sin(b) * CELL;
            e.at(glow, u + ax * 0.96F, WALL, y + ay * 0.96F, HOT, line);
            e.at(glow, u + bx * 0.96F, WALL, y + by * 0.96F, HOT, line);
            e.at(glow, u + bx * 0.87F, WALL, y + by * 0.87F, HOT, line);
            e.at(glow, u + ax * 0.87F, WALL, y + ay * 0.87F, HOT, line);
        }
        if (fill < 4) return;
        float w = CELL_WIDTH / 2 * 0.87F, h = CELL * 0.87F;
        for (int n = -1; n <= 1; n += 2) {
            e.at(glow, u - n * w, WALL, y + n * h / 2, AMBER, fill);
            e.at(glow, u, WALL, y + n * h, AMBER, fill);
            e.at(glow, u + n * w, WALL, y + n * h / 2, AMBER, fill);
            e.at(glow, u + n * w, WALL, y - n * h / 2, AMBER, fill);
        }
    }

    /** 辺の始まりの角に立つ発光機の位置で描く。 */
    private void pylon(Edge e, float ground, Runnable part) {
        pose.pushPose();
        pose.translate(e.x - (e.dx - e.dz) * WALL, ground, e.z - (e.dz + e.dx) * WALL);
        part.run();
        pose.popPose();
    }

    /** 台座と頭。間を光の柱がつなぐ。 */
    private void hardware(VertexConsumer vc) {
        post(vc, 0.11F, -0.03F, 0.12F, STEEL);
        post(vc, 0.075F, 0.12F, FOOT, YELLOW);
        post(vc, 0.075F, HEAD, 2.34F, STEEL);
        post(vc, 0.05F, 2.34F, 2.38F, YELLOW);
    }

    private void beam(VertexConsumer vc) {
        FxDraw.box(pose, vc, -0.03F, FOOT, -0.03F, 0.03F, HEAD, 0.03F, FxDraw.FULL_BRIGHT, HOT, 235);
        crystal(1);
        FxDraw.octahedron(pose.last(), vc, 0.1F, 0.17F, AMBER, 235);
    }

    /** 柱の光彩と、柱を昇る光の輪、結晶のまわりを逆に回る殻。 */
    private void aura(VertexConsumer vc) {
        tube(vc, 0.07F, FOOT, HEAD, 45);
        for (int i = 0; i < 2; i++) {
            float y = FOOT + (float) ((time * (running ? 0.04 : 0.02) + i) % 2);
            tube(vc, 0.085F, y, Math.min(HEAD, y + 0.05F), (int) (220 * Mth.clamp(Math.min(y - FOOT, HEAD - y) * 4, 0, 1)));
        }
        crystal(-1);
        FxDraw.octahedron(pose.last(), vc, 0.16F, 0.25F, AMBER, 60);
    }

    /** 頭の上で、ゆっくり上下しながら回る。 */
    private void crystal(int way) {
        pose.translate(0, 2.68F + 0.04F * Mth.sin((float) (time * 0.06 % Mth.TWO_PI)), 0);
        pose.mulPose(Axis.YP.rotationDegrees(way * (float) (time * 3 % 360)));
    }

    private void post(VertexConsumer vc, float w, float y0, float y1, int rgb) {
        FxDraw.box(pose, vc, -w, y0, -w, w, y1, w, FxDraw.FULL_BRIGHT, rgb);
    }

    private void tube(VertexConsumer vc, float w, float y0, float y1, int alpha) {
        var p = pose.last();
        for (int i = 0; i < 4; i++) {
            float ax = i == 0 || i == 3 ? -w : w, az = i < 2 ? -w : w, bx = i < 2 ? w : -w, bz = i == 0 || i == 3 ? -w : w;
            FxVolume.v(vc, p, ax, y0, az, AMBER, alpha);
            FxVolume.v(vc, p, bx, y0, bz, AMBER, alpha);
            FxVolume.v(vc, p, bx, y1, bz, AMBER, alpha);
            FxVolume.v(vc, p, ax, y1, az, AMBER, alpha);
        }
    }

    /** 作業中の段の上を、端から端へ往復する測量の光。 */
    private void survey(Ink glow, Area area, float y) {
        float x0 = area.x0() + 0.06F, x1 = area.x1() + 0.94F, z0 = area.z0() + 0.06F, z1 = area.z1() + 0.94F;
        double period = Math.max(60, (z1 - z0) * 8);
        float phase = (float) (time % period / period) * 2;
        boolean back = phase > 1;
        float z = Mth.lerp(back ? 2 - phase : phase, z0, z1), tail = Mth.clamp(back ? z + 1.6F : z - 1.6F, z0, z1);
        glow.at(x0, y, z, BENCH, 80);
        glow.at(x1, y, z, BENCH, 80);
        glow.at(x1, y, tail, BENCH, 0);
        glow.at(x0, y, tail, BENCH, 0);
        glow.at(x0, y, z, BENCH, 170);
        glow.at(x1, y, z, BENCH, 170);
        glow.at(x1, y + 0.3F, z, BENCH, 0);
        glow.at(x0, y + 0.3F, z, BENCH, 0);
    }
}
