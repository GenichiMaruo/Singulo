package io.github.genichimaruo.singulo.genesis;

import java.util.List;
import java.util.Random;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 夜空の銀河の並び（0.26.0）。星の球（バニラの太陽と月が回る球。月は -Y、真夜中に頭の上）の上に、決まった席を2重の輪に用意し、
 * 銀河を1つずつ席に座らせる。席どうし・月とのあいだは、いちばん大きな銀河（ネザースターの大型）どうしでも重ならないように離してある。
 * <ul>
 * <li>内の輪: 月から {@value #INNER_DEG} 度に {@value #INNER_SLOTS} 席。外の輪: {@value #OUTER_DEG} 度に {@value #OUTER_SLOTS} 席（半席ずらす）</li>
 * <li>席は種から選び、ふさがっていれば次の席へ（古い銀河から順に座るので、銀河が増えても先の銀河は動かない）。銀河は最大
 * {@link GenesisGalaxies#MAX} なので、席は必ず足りる</li>
 * <li>席の中で種ごとに少しだけずらし（{@value #JITTER} ラジアンまで）、きれいに並びすぎないようにする</li>
 * </ul>
 * 大きさは距離に対する半径の割合で、{@link #size} が {@value #MIN_SIZE}〜{@value #MAX_SIZE}、大型は {@value #GRAND_SCALE} 倍。
 */
public final class GalaxySkyLayout {
    public static final double INNER_DEG = 40, OUTER_DEG = 72;
    public static final int INNER_SLOTS = 4, OUTER_SLOTS = 4, SLOTS = INNER_SLOTS + OUTER_SLOTS;
    public static final double MIN_SIZE = 0.195, MAX_SIZE = 0.24, GRAND_SCALE = 1.5, JITTER = 0.03;
    /** バニラの月（距離 100 に、半分の大きさ 20 の四角）の中心から角までの角度（度）。 */
    public static final double MOON_CORNER_DEG = Math.toDegrees(Math.atan(20 * Math.sqrt(2) / 100));

    /** 夜空の銀河の中の星は、銀河がこの大きさ（距離に対する半径）を超えても大きくしない（粒が四角く目立つため）。 */
    public static final float STAR_GRAIN = 0.16F;
    /** バニラが月と星を描く距離。 */
    public static final float STAR_DISTANCE = 100;

    private GalaxySkyLayout() {}

    /**
     * 距離 dist に縮めて描く銀河を、星や月と同じように揺らすための、位置のずらし（カメラからの、ワールドの向き）。
     * 歩行の揺れは視点を少し平行移動するので、近くに描いた物ほど大きくずれて見える。揺れた後の視点 e から見て
     * 距離 {@link #STAR_DISTANCE} の点と同じ向きになるよう、e の (1 - dist / STAR_DISTANCE) 倍だけ動かす。
     * 視点は投影×視点変換の行列から求めるので、揺れがどちらの行列に入っていてもよい（シェーダーパックでは視点変換に入る）。
     */
    public static Vector3f followStars(Matrix4f projection, Matrix4f modelView, float dist) {
        Matrix4f m = new Matrix4f(projection).mul(modelView);
        // 視点は、画面の x・y・w がどれも 0 になる点
        Matrix3f axes = new Matrix3f(m.m00(), m.m01(), m.m03(), m.m10(), m.m11(), m.m13(), m.m20(), m.m21(), m.m23());
        Vector3f eye = axes.invert().transform(new Vector3f(-m.m30(), -m.m31(), -m.m33()));
        return eye.isFinite() ? eye.mul(1 - dist / STAR_DISTANCE) : eye.zero();   // 平行投影には視点がない
    }

    /**
     * 銀河の正面（画面の右 right・上 up）を、カメラの軸から「銀河の中心から目へ向かう向き」に直す。pose は中心を原点とする描画の行列で、
     * eye は、その変換後の座標での目の位置（ブロックの描画は、カメラではなくブロックの角を原点に記録する）。カメラの軸のままだと、中心から手前へ浮かせて描くブラックホールが、画面の端へ寄るほど円盤の中心から外れる。
     *
     * @return 中心から目までの距離
     */
    public static float faceEye(Matrix4f pose, Vector3f eye, Vector3f right, Vector3f up) {
        Vector3f toward = pose.invert(new Matrix4f()).transformPosition(eye, new Vector3f());
        float distance = toward.length();
        if (!toward.isFinite() || distance < 1e-4F) return 0;
        toward.div(distance);
        Vector3f across = up.cross(toward, new Vector3f());
        if (across.lengthSquared() < 1e-4F) return distance;   // 真上・真下から見るときは、どの向きでも正面
        right.set(across.normalize());
        toward.cross(right, up);
        return distance;
    }

    /** 銀河ごとの席（seeds の順。古い順）。 */
    public static int[] slots(List<Long> seeds) {
        boolean[] used = new boolean[SLOTS];
        int[] out = new int[seeds.size()];
        for (int i = 0; i < seeds.size(); i++) {
            int s = Math.floorMod(mix(seeds.get(i)), SLOTS);
            int tries = 0;
            while (used[s] && tries++ < SLOTS) s = (s + 1) % SLOTS;
            used[s] = true;
            out[i] = s;
        }
        return out;
    }

    /** 席 slot の、星の球の上の向き（単位ベクトル）。種ごとに少しずらす。 */
    public static Vec3 direction(long seed, int slot) {
        boolean inner = slot < INNER_SLOTS;
        int k = inner ? slot : slot - INNER_SLOTS, n = inner ? INNER_SLOTS : OUTER_SLOTS;
        double theta = Math.toRadians(inner ? INNER_DEG : OUTER_DEG);
        double phi = (k + (inner ? 0 : 0.5)) * 2 * Math.PI / n;
        Vec3 base = new Vec3(Math.sin(theta) * Math.cos(phi), -Math.cos(theta), Math.sin(theta) * Math.sin(phi));
        // 席のまわりの面の2つの向きへ、少しだけ
        Vec3 east = new Vec3(-Math.sin(phi), 0, Math.cos(phi));
        Vec3 south = base.cross(east).normalize();
        Random rnd = new Random(seed ^ 0x6A11A57L);
        double a = rnd.nextDouble() * 2 * Math.PI, d = rnd.nextDouble() * JITTER;
        return base.add(east.scale(Math.cos(a) * d)).add(south.scale(Math.sin(a) * d)).normalize();
    }

    /** 半径の割合（距離に対して。大型は {@link #GRAND_SCALE} 倍にする前の値）。 */
    public static double size(long seed) {
        return MIN_SIZE + new Random(seed ^ 0x5123E7L).nextDouble() * (MAX_SIZE - MIN_SIZE);
    }

    /** 光の縁まで含めた見かけの半径（度）。 */
    public static double angularRadius(long seed, int traits) {
        return Math.toDegrees(Math.atan(size(seed) * (GalaxyTraits.grand(traits) ? GRAND_SCALE : 1) * 1.1));
    }

    private static int mix(long x) {
        x ^= x >>> 33;
        x *= 0xFF51AFD7ED558CCDL;
        x ^= x >>> 33;
        return (int) (x ^ (x >>> 29));
    }
}
