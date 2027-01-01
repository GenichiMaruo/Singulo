package io.github.genichimaruo.singulo.client;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * 重力レンズを正面に見る平面と、画面の UV との行き来。
 * <p>
 * 透視投影では、同じ大きさの球でも画面の端ほど外側へ伸びて写る。歪みを画面の上の円で計算すると、視野角が広いときや画面の端で、
 * 遠近どおりに写るブロックや降着円盤（光の経路から描く）と、影と歪みの位置がずれる。そこで、目からレンズの中心へ向かう方向に
 * 垂直な平面の上で歪みを計算し、画面の位置に直して使う。平面の長さの単位は画面の縦の UV で、レンズが画面の中央にあるときは画面と同じ。
 *
 * @param toLens   (u, v, 1) → (平面の x·z, 平面の y·z, z)。z は、その画素の奥行き1に対する、レンズへ向かう向きの距離（負なら目の後ろ側）
 * @param toScreen toLens の逆行列
 * @param distance 目からレンズの中心までの距離（ブロック）
 * @param focal    1 ラジアンずれた方向が、平面でどれだけ離れるか
 */
public record LensFrame(Matrix3f toLens, Matrix3f toScreen, float distance, float focal) {
    /** 平面の円を画面に写すときの、まわりを囲む多角形の角の数。 */
    private static final int CORNERS = 32;

    /** center は視点の座標でのレンズの中心、proj は景色を描いた投影行列（歩くときの画面の揺れを含んでいてもよい）。 */
    public static LensFrame of(Matrix4f proj, Vector3f center) {
        Matrix4f inverse = new Matrix4f(proj).invert();
        // 画面の全部の光が集まる点。揺れの分だけ視点の原点から動く
        Vector4f e = inverse.transform(new Vector4f(0, 0, 1, 0));
        Vector3f eye = new Vector3f(e.x / e.w, e.y / e.w, e.z / e.w);
        // 画面の (ndc x, ndc y, 1) → 奥行き1あたりの、目からの向き
        Vector3f x = direction(inverse, 0, eye), y = direction(inverse, 1, eye), middle = direction(inverse, 3, eye);
        Matrix3f ray = new Matrix3f(x.mul(2, new Vector3f()), y.mul(2, new Vector3f()), middle.sub(x).sub(y));
        Vector3f axis = new Vector3f(center).sub(eye);
        float distance = axis.length();
        axis.div(distance);
        Quaternionf turn = new Quaternionf().rotationTo(new Vector3f(0, 0, -1), axis);
        float focal = proj.m11() * 0.5F;
        Vector3f right = turn.transform(new Vector3f(focal, 0, 0)), up = turn.transform(new Vector3f(0, focal, 0));
        Matrix3f toLens = new Matrix3f(right.x, up.x, axis.x, right.y, up.y, axis.y, right.z, up.z, axis.z).mul(ray);
        return new LensFrame(toLens, new Matrix3f(toLens).invert(), distance, focal);
    }

    /** 画面の上の円のまま歪める平面（手に持った物。自分だけの視野角で描かれ、画面の端でも景色のようには伸びない）。 */
    public static LensFrame flat(Matrix4f proj, Vector3f center) {
        Vector4f at = proj.transform(new Vector4f(center, 1));
        float u = at.x / at.w * 0.5F + 0.5F, v = at.y / at.w * 0.5F + 0.5F, aspect = proj.m11() / proj.m00();
        Matrix3f toLens = new Matrix3f(aspect, 0, 0, 0, 1, 0, -u * aspect, -v, 1);
        return new LensFrame(toLens, new Matrix3f(toLens).invert(), at.w, proj.m11() * 0.5F);
    }

    private static Vector3f direction(Matrix4f inverse, int column, Vector3f eye) {
        Vector4f c = inverse.getColumn(column, new Vector4f());
        return new Vector3f(c.x - eye.x * c.w, c.y - eye.y * c.w, c.z - eye.z * c.w);
    }

    /** レンズの中心にある大きさ size（ブロック）の物が、平面でどれだけの長さに写るか。 */
    public float length(float size) {
        return focal * size / distance;
    }

    /** 平面の、中心から半径 reach の円が写る画面の範囲（UV の minX, minY, maxX, maxY）。目の後ろまで続くなら画面全体。 */
    public float[] bounds(float reach) {
        float[] rect = {1, 1, 0, 0};
        float corner = reach / (float) Math.cos(Math.PI / CORNERS);
        Vector3f at = new Vector3f();
        for (int i = 0; i < CORNERS; i++) {
            double angle = 2 * Math.PI * i / CORNERS;
            toScreen.transform(at.set(corner * (float) Math.cos(angle), corner * (float) Math.sin(angle), 1));
            if (at.z <= 1.0E-3F) return new float[]{0, 0, 1, 1};
            float u = at.x / at.z, v = at.y / at.z;
            rect[0] = i == 0 ? u : Math.min(rect[0], u);
            rect[1] = i == 0 ? v : Math.min(rect[1], v);
            rect[2] = i == 0 ? u : Math.max(rect[2], u);
            rect[3] = i == 0 ? v : Math.max(rect[3], v);
        }
        return rect;
    }
}
