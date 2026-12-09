package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * 立体に見える光の形（0.26.0。重力リフト・待機ドック・支援型の技の光）。平らな輪や板の代わりに、殻・筒・ドーナツ・箱を加算の光
 * （{@link JetForgeRenderTypes#GLOW}。並べ替えも深度もいらないので、重なってもちらつかない）で描く。
 * <p>
 * 立体らしさは「縁ほど明るい」ことで出す（フレネル）: 頂点ごとに、面の向きとカメラへの向きの角度から明るさを決める。正面から
 * 見る所は淡く、輪郭に近い所ほど明るいので、殻は中身のある球に、筒は太さのある柱に見える。
 * カメラは PoseStack の原点の座標系で (0, 0, 0) にある（ワールドを描くときの PoseStack はカメラからの位置だけを持つ）。
 */
final class FxVolume {
    /** 描画のスレッドだけで使う作業用。 */
    private static final Vector3f WP = new Vector3f(), WN = new Vector3f();

    private FxVolume() {}

    /** 面を見る角度: 0 = 正面から、1 = 真横から（輪郭）。 */
    static float edge(PoseStack.Pose last, float x, float y, float z, float nx, float ny, float nz) {
        last.pose().transformPosition(x, y, z, WP);
        last.normal().transform(nx, ny, nz, WN);
        float pl = WP.length(), nl = WN.length();
        if (pl < 1e-4F || nl < 1e-6F) return 1;
        return 1 - Math.min(1, Math.abs(WP.dot(WN)) / (pl * nl));
    }

    /** 正面の濃さ face から、輪郭の濃さ rim へ（power が大きいほど輪郭に寄る）。 */
    static int fresnel(PoseStack.Pose last, float x, float y, float z, float nx, float ny, float nz, int face, int rim, float power) {
        float e = edge(last, x, y, z, nx, ny, nz);
        return (int) (face + (rim - face) * Math.pow(e, power));
    }

    static void v(VertexConsumer vc, PoseStack.Pose last, float x, float y, float z, int rgb, int alpha) {
        FxDraw.vertex(vc, last, x, y, z, rgb, Mth.clamp(alpha, 0, 255), FxDraw.FULL_BRIGHT, 0, 1, 0);
    }

    /** 頂点の濃さを場所で変える（0〜1 を掛ける）。 */
    interface Mask {
        float at(float a, float y);
    }

    /** 区画ごとの濃さ（i 段目・j 列目。0〜1 を掛ける）。 */
    interface Tile {
        float at(int i, int j, float theta, float phi);
    }

    // ------------------------------------------------------------------ 殻

    /** 中心が原点の殻（緯度 lat 段・経度 lon 列）。濃さは縁ほど濃い。mask(経度, 緯度 0〜1 = 上〜下) を掛ける。 */
    static void sphere(PoseStack.Pose last, VertexConsumer vc, float r, int lat, int lon, int rgb, int face, int rim, float power,
                       Mask mask) {
        for (int i = 0; i < lat; i++) {
            float t0 = Mth.PI * i / lat, t1 = Mth.PI * (i + 1) / lat;
            for (int j = 0; j < lon; j++) {
                float p0 = Mth.TWO_PI * j / lon, p1 = Mth.TWO_PI * (j + 1) / lon;
                spherePoint(vc, last, r, t0, p0, rgb, face, rim, power, mask);
                spherePoint(vc, last, r, t1, p0, rgb, face, rim, power, mask);
                spherePoint(vc, last, r, t1, p1, rgb, face, rim, power, mask);
                spherePoint(vc, last, r, t0, p1, rgb, face, rim, power, mask);
            }
        }
    }

    private static void spherePoint(VertexConsumer vc, PoseStack.Pose last, float r, float theta, float phi, int rgb, int face, int rim,
                                    float power, Mask mask) {
        float s = Mth.sin(theta);
        float nx = s * Mth.cos(phi), ny = Mth.cos(theta), nz = s * Mth.sin(phi);
        float m = mask == null ? 1 : mask.at(phi, theta / Mth.PI);
        v(vc, last, nx * r, ny * r, nz * r, rgb, (int) (fresnel(last, nx * r, ny * r, nz * r, nx, ny, nz, face, rim, power) * m));
    }

    /**
     * すき間のある板を貼り合わせた殻（障壁のパネル）。段ごとに列を半分ずらして、六角の網のように見せる。
     * 板の濃さは縁ほど濃く、tile(段, 列, 緯度, 経度) を掛ける。gap はすき間（角度の割合）。
     */
    static void tiledSphere(PoseStack.Pose last, VertexConsumer vc, float r, int lat, int lon, float gap, int rgb, int face, int rim,
                            float power, Tile tile) {
        for (int i = 1; i < lat - 1; i++) {
            float t0 = Mth.PI * (i + gap) / lat, t1 = Mth.PI * (i + 1 - gap) / lat;
            float shift = (i % 2) * 0.5F;
            int cols = Math.max(3, Math.round(lon * Mth.sin(Mth.PI * (i + 0.5F) / lat)));
            for (int j = 0; j < cols; j++) {
                float p0 = Mth.TWO_PI * (j + shift + gap) / cols, p1 = Mth.TWO_PI * (j + shift + 1 - gap) / cols;
                float m = tile.at(i, j, (t0 + t1) / 2, (p0 + p1) / 2);
                if (m <= 0.01F) continue;
                Mask k = (a, y) -> m;
                spherePoint(vc, last, r, t0, p0, rgb, face, rim, power, k);
                spherePoint(vc, last, r, t1, p0, rgb, face, rim, power, k);
                spherePoint(vc, last, r, t1, p1, rgb, face, rim, power, k);
                spherePoint(vc, last, r, t0, p1, rgb, face, rim, power, k);
            }
        }
    }

    // ------------------------------------------------------------------ 筒

    /** 縦の筒（y0〜y1。seg 列、rows 段）。濃さは縁ほど濃く、mask(角度, y) を掛ける。 */
    static void cylinder(PoseStack.Pose last, VertexConsumer vc, float r, float y0, float y1, int seg, int rows, int rgb, int face, int rim,
                         float power, Mask mask) {
        for (int i = 0; i < rows; i++) {
            float ya = y0 + (y1 - y0) * i / rows, yb = y0 + (y1 - y0) * (i + 1) / rows;
            for (int j = 0; j < seg; j++) {
                float a0 = Mth.TWO_PI * j / seg, a1 = Mth.TWO_PI * (j + 1) / seg;
                cylPoint(vc, last, r, a0, ya, rgb, face, rim, power, mask);
                cylPoint(vc, last, r, a0, yb, rgb, face, rim, power, mask);
                cylPoint(vc, last, r, a1, yb, rgb, face, rim, power, mask);
                cylPoint(vc, last, r, a1, ya, rgb, face, rim, power, mask);
            }
        }
    }

    private static void cylPoint(VertexConsumer vc, PoseStack.Pose last, float r, float a, float y, int rgb, int face, int rim, float power,
                                 Mask mask) {
        float c = Mth.cos(a), s = Mth.sin(a);
        float m = mask == null ? 1 : mask.at(a, y);
        if (m <= 0) {
            v(vc, last, c * r, y, s * r, rgb, 0);
            return;
        }
        v(vc, last, c * r, y, s * r, rgb, (int) (fresnel(last, c * r, y, s * r, c, 0, s, face, rim, power) * m));
    }

    /** from から to へ向いた細い筒（光の柱）。濃さは縁ほど濃く、mask(角度, 0〜1 = from〜to) を掛ける。 */
    static void tube(PoseStack pose, VertexConsumer vc, Vec3 from, Vec3 to, float r, int seg, int rows, int rgb, int face, int rim,
                     float power, Mask mask) {
        Vec3 d = to.subtract(from);
        double len = d.length();
        if (len < 1e-4) return;
        pose.pushPose();
        pose.translate(from.x, from.y, from.z);
        pose.mulPose(new org.joml.Quaternionf().rotationTo(0, 1, 0, (float) (d.x / len), (float) (d.y / len), (float) (d.z / len)));
        float l = (float) len;
        cylinder(pose.last(), vc, r, 0, l, seg, rows, rgb, face, rim, power, mask == null ? null : (a, y) -> mask.at(a, y / l));
        pose.popPose();
    }

    // ------------------------------------------------------------------ ドーナツ

    /** 水平のドーナツ（中心の半径 big、管の半径 small）。濃さは縁ほど濃く、mask(角度, 0) を掛ける。 */
    static void torus(PoseStack.Pose last, VertexConsumer vc, float big, float small, int seg, int sides, int rgb, int face, int rim,
                      float power, Mask mask) {
        for (int j = 0; j < seg; j++) {
            float a0 = Mth.TWO_PI * j / seg, a1 = Mth.TWO_PI * (j + 1) / seg;
            float m0 = mask == null ? 1 : mask.at(a0, 0), m1 = mask == null ? 1 : mask.at(a1, 0);
            if (m0 <= 0.01F && m1 <= 0.01F) continue;
            for (int k = 0; k < sides; k++) {
                float b0 = Mth.TWO_PI * k / sides, b1 = Mth.TWO_PI * (k + 1) / sides;
                torusPoint(vc, last, big, small, a0, b0, rgb, face, rim, power, m0);
                torusPoint(vc, last, big, small, a0, b1, rgb, face, rim, power, m0);
                torusPoint(vc, last, big, small, a1, b1, rgb, face, rim, power, m1);
                torusPoint(vc, last, big, small, a1, b0, rgb, face, rim, power, m1);
            }
        }
    }

    private static void torusPoint(VertexConsumer vc, PoseStack.Pose last, float big, float small, float a, float b, int rgb, int face, int rim,
                                   float power, float m) {
        float ca = Mth.cos(a), sa = Mth.sin(a), cb = Mth.cos(b), sb = Mth.sin(b);
        float nx = ca * cb, ny = sb, nz = sa * cb;
        float x = ca * (big + small * cb), y = small * sb, z = sa * (big + small * cb);
        v(vc, last, x, y, z, rgb, (int) (fresnel(last, x, y, z, nx, ny, nz, face, rim, power) * m));
    }

    // ------------------------------------------------------------------ 箱

    /** 光る箱（6面。濃さは縁ほど濃い）。 */
    static void box(PoseStack.Pose last, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int rgb, int face,
                    int rim) {
        float[][][] faces = {
                {{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}, {0, -1, 0}},
                {{x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}, {x0, y1, z0}, {0, 1, 0}},
                {{x0, y1, z0}, {x1, y1, z0}, {x1, y0, z0}, {x0, y0, z0}, {0, 0, -1}},
                {{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}, {0, 0, 1}},
                {{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}, {-1, 0, 0}},
                {{x1, y1, z0}, {x1, y1, z1}, {x1, y0, z1}, {x1, y0, z0}, {1, 0, 0}}};
        for (float[][] f : faces) {
            float[] n = f[4];
            for (int k = 0; k < 4; k++) {
                v(vc, last, f[k][0], f[k][1], f[k][2], rgb, fresnel(last, f[k][0], f[k][1], f[k][2], n[0], n[1], n[2], face, rim, 1.5F));
            }
        }
    }

    /** 立体の十字（救護の印）。中心が原点、腕の長さ arm、太さ w。腕は y と x、奥行きは z に w。 */
    static void cross(PoseStack.Pose last, VertexConsumer vc, float arm, float w, int rgb, int face, int rim) {
        float h = w / 2;
        box(last, vc, -h, -arm, -h, h, arm, h, rgb, face, rim);
        box(last, vc, -arm, -h, -h, -h, h, h, rgb, face, rim);
        box(last, vc, h, -h, -h, arm, h, h, rgb, face, rim);
    }

    // ------------------------------------------------------------------ そのほか

    /** 0〜1 の決まった乱数（同じ種なら同じ値）。 */
    static float hash(long seed) {
        seed ^= seed >>> 33;
        seed *= 0xFF51AFD7ED558CCDL;
        seed ^= seed >>> 33;
        seed *= 0xC4CEB9FE1A85EC53L;
        seed ^= seed >>> 33;
        return (seed & 0xFFFFFF) / (float) 0x1000000;
    }

    /** 0〜1 のなめらかな山（中心 c、幅 w）。 */
    static float bump(float x, float c, float w) {
        float d = (x - c) / w;
        return d * d >= 1 ? 0 : (1 - d * d) * (1 - d * d);
    }

    /** a から b への稲妻（ジグザグの光の線）。seed が同じあいだは同じ形。 */
    static void arc(PoseStack.Pose last, VertexConsumer vc, Vec3 a, Vec3 b, int steps, float jitter, long seed, float width, int rgb, int alpha) {
        Vec3 prev = a;
        Vec3 d = b.subtract(a);
        Vec3 side = d.cross(new Vec3(0, 1, 0));
        if (side.lengthSqr() < 1e-6) side = d.cross(new Vec3(1, 0, 0));
        side = side.normalize();
        Vec3 side2 = d.cross(side).normalize();
        for (int i = 1; i <= steps; i++) {
            float t = (float) i / steps;
            Vec3 p = a.add(d.scale(t));
            if (i < steps) {
                float j = jitter * Mth.sin(t * Mth.PI);
                p = p.add(side.scale((hash(seed * 31 + i) - 0.5F) * 2 * j)).add(side2.scale((hash(seed * 57 + i) - 0.5F) * 2 * j));
            }
            FxDraw.beam(last, vc, prev, p, width, rgb, alpha);
            prev = p;
        }
    }
}
