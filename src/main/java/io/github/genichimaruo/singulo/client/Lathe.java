package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * 輪を縦に積んで、斜めの面でつないだ立体。帽子・玉・瓶などの丸みを、角を斜めに落とした箱（8面・少ない段）で見せるのに使う。
 *
 * <p>形は1度だけ作り（static final に置く）、描くときは頂点を書くだけ。座標はピクセル（1/16 ブロック）で、軸は y（下が +y）。
 * 面は1枚ずつ平らに陰を付けるので、角を落とした低ポリゴンの見た目になる。面を落とさない描き方（NoCull）で使う。
 */
final class Lathe {
    private static final float P = 1 / 16F;
    /** 面1枚の値: 4つの角（x・y・z・u・v）と、面の向き。 */
    private static final int STRIDE = 4 * 5 + 3;

    /** 面の色: segment は下から何段目の側面か（ふたは、下が -1、上が段の数）、side は前の真ん中から体の左へ数えた面。 */
    @FunctionalInterface
    interface Paint {
        int rgb(int segment, int side);
    }

    private final int sides, segments;
    /** 側面（段ごとに sides 枚）、続いて下のふた、上のふた。 */
    private final float[] quads;
    private final int capQuads;

    /**
     * 輪の列 rings は {y, x の半径, z の半径, 四角さ, x のずれ, z のずれ}（後ろの3つは省ける。四角さは 2 で円、大きいほど角の丸い四角）。
     * 半径は、前後左右を向いた面までの長さ。並べる順は、外側を下から上へ（つばの裏は中から外へ）: 進む向きの右手が表になる。
     * 初めと終わりの輪は、平らなふたで閉じる。sides は 4 の倍数。
     */
    Lathe(int sides, float[]... rings) {
        this.sides = sides;
        this.segments = rings.length - 1;
        this.capQuads = (sides - 2) / 2;
        this.quads = new float[(segments * sides + 2 * capQuads) * STRIDE];
        Vector3f[][] p = new Vector3f[rings.length][sides];
        for (int k = 0; k < rings.length; k++) {
            float[] r = rings[k];
            float square = r.length > 3 ? r[3] : 2, cx = r.length > 4 ? r[4] : 0, cz = r.length > 5 ? r[5] : 0;
            for (int i = 0; i < sides; i++) {
                float a = (i - 0.5F) * Mth.TWO_PI / sides;
                p[k][i] = new Vector3f(cx + r[1] * flat(Mth.sin(a), sides, square), r[0], cz - r[2] * flat(Mth.cos(a), sides, square));
            }
        }
        int at = 0;
        for (int k = 0; k < segments; k++) {
            for (int i = 0; i < sides; i++) {
                int j = (i + 1) % sides;
                Vector3f a = p[k][i], b = p[k][j], c = p[k + 1][j], d = p[k + 1][i];
                float wide = Math.max(a.distance(b), d.distance(c)), tall = (a.distance(d) + b.distance(c)) / 2;
                float u = offset(k * 7 + i * 3 + a.x, wide), v = offset(k * 5 + i + a.y, tall);
                float in0 = (wide - a.distance(b)) / 2, in1 = (wide - d.distance(c)) / 2;
                Vector3f n = new Vector3f(c).sub(a).cross(new Vector3f(d).sub(b));
                if (n.lengthSquared() > 1e-10F) n.normalize();
                else n.set(0, -1, 0);
                // 頂点の並びは、絵の下（v が大きい側）を下の輪にする
                at = corner(at, a, u + in0, v + tall);
                at = corner(at, b, u + wide - in0, v + tall);
                at = corner(at, c, u + wide - in1, v);
                at = corner(at, d, u + in1, v);
                at = normal(at, n);
            }
        }
        for (int cap = 0; cap < 2; cap++) {
            Vector3f[] r = p[cap == 0 ? 0 : segments];
            Vector3f n = new Vector3f(0, cap == 0 ? 1 : -1, 0);
            for (int q = 0; q < capQuads; q++) {
                for (int i : new int[]{0, 2 * q + 1, 2 * q + 2, 2 * q + 3}) {
                    at = corner(at, r[i], r[i].x + 16, r[i].z + 16);
                }
                at = normal(at, n);
            }
        }
    }

    /** 半径1の輪の角の座標。s は角の向きの sin か cos で、前後左右を向いた面までが 1 になる。 */
    static float flat(float s, int sides, float square) {
        return Math.signum(s) * (float) Math.pow(Math.abs(s) / Mth.cos(Mth.PI / sides), 2 / square);
    }

    /** 模様の切り出し位置（ドット。面ごとにずらして、同じ模様が並ばないようにする）。 */
    private static float offset(float seed, float span) {
        float f = seed * 12.9898F;
        f -= (float) Math.floor(f);
        return (float) Math.floor(f * Math.max(1, FxDraw.TEX_SIZE - span));
    }

    private int corner(int at, Vector3f p, float u, float v) {
        quads[at] = p.x * P;
        quads[at + 1] = p.y * P;
        quads[at + 2] = p.z * P;
        quads[at + 3] = Math.min(1, u / FxDraw.TEX_SIZE);
        quads[at + 4] = Math.min(1, v / FxDraw.TEX_SIZE);
        return at + 5;
    }

    private int normal(int at, Vector3f n) {
        quads[at] = n.x;
        quads[at + 1] = n.y;
        quads[at + 2] = n.z;
        return at + 3;
    }

    void draw(PoseStack pose, VertexConsumer vc, int light, int rgb) {
        draw(pose, vc, light, 255, (segment, side) -> rgb);
    }

    void draw(PoseStack pose, VertexConsumer vc, int light, int alpha, Paint paint) {
        PoseStack.Pose last = pose.last();
        int side = segments * sides, total = side + 2 * capQuads;
        for (int q = 0; q < total; q++) {
            int rgb = q < side ? paint.rgb(q / sides, q % sides) : paint.rgb(q < side + capQuads ? -1 : segments, 0);
            int n = q * STRIDE + 20;
            for (int at = q * STRIDE; at < n; at += 5) {
                FxDraw.uvVertex(vc, last, quads[at], quads[at + 1], quads[at + 2], quads[at + 3], quads[at + 4], light, rgb, alpha,
                        quads[n], quads[n + 1], quads[n + 2]);
            }
        }
    }

    /** 面1枚: 面の向き（形の中の向き）、面の真ん中（{@code last} を掛けた位置）、4つの角。呼び出しの間だけ使える。 */
    @FunctionalInterface
    interface Face {
        void accept(Vector3f normal, Vector3f center, Vector3f[] corners);
    }

    /** 面ごとに濃さを変えて描く物（ガラス）のために、下のふた以外の面を渡す。 */
    void faces(PoseStack.Pose last, Face face) {
        Vector3f[] p = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
        Vector3f n = new Vector3f(), center = new Vector3f();
        int side = segments * sides, total = side + 2 * capQuads;
        for (int q = 0; q < total; q++) {
            if (q >= side && q < side + capQuads) continue;
            center.zero();
            for (int k = 0; k < 4; k++) {
                int at = q * STRIDE + k * 5;
                center.add(p[k].set(quads[at], quads[at + 1], quads[at + 2]));
            }
            last.pose().transformPosition(center.mul(0.25F));
            int at = q * STRIDE + 20;
            face.accept(n.set(quads[at], quads[at + 1], quads[at + 2]), center, p);
        }
    }
}
