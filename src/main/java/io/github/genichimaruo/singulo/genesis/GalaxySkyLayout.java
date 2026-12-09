package io.github.genichimaruo.singulo.genesis;

import java.util.List;
import java.util.Random;
import net.minecraft.world.phys.Vec3;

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
    public static final double INNER_DEG = 34, OUTER_DEG = 70;
    public static final int INNER_SLOTS = 5, OUTER_SLOTS = 9, SLOTS = INNER_SLOTS + OUTER_SLOTS;
    public static final double MIN_SIZE = 0.13, MAX_SIZE = 0.16, GRAND_SCALE = 1.5, JITTER = 0.03;
    /** バニラの月（距離 100 に、半分の大きさ 20 の四角）の中心から角までの角度（度）。 */
    public static final double MOON_CORNER_DEG = Math.toDegrees(Math.atan(20 * Math.sqrt(2) / 100));

    private GalaxySkyLayout() {}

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
