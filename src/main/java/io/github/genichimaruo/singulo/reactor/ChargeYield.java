package io.github.genichimaruo.singulo.reactor;

/**
 * 設置型ブラックホール爆弾の威力。入れた質量ペレットの数（0〜{@link #MAX_PELLETS}）だけで決まる。半径はブロック。
 * 空でも投げる爆弾より少し強く、満杯では飲み込む半径が8倍、爆発で崩れる半径が9倍あまりになる。
 * ブラックホールそのものの大きさ（{@link #lookScale}・{@link #horizon}）は、範囲ほどは変わらない。
 */
public final class ChargeYield {
    public static final int MAX_PELLETS = 64;

    private ChargeYield() {}

    private static double fill(int pellets) {
        return io.github.genichimaruo.singulo.compat.Legacy.clamp(pellets, 0, MAX_PELLETS) / (double) MAX_PELLETS;
    }

    /** ブラックホールが地形を飲み込む半径。 */
    public static double swallowRadius(int pellets) {
        return 4 + 28 * fill(pellets);
    }

    /** 引き寄せて、閉じるときまでに必ず消す範囲の半径。地形を飲み込む範囲より必ず広い。 */
    public static double eraseRadius(int pellets) {
        return 10 + 30 * fill(pellets);
    }

    /** 閉じたあとの爆発で地形が崩れる半径。 */
    public static double blastRadius(int pellets) {
        return 6 + 50 * fill(pellets);
    }

    /** 閉じたあとの爆発でダメージを受ける半径。ほかのどの範囲より広い。 */
    public static double harmRadius(int pellets) {
        return 16 + 64 * fill(pellets);
    }

    /** 爆発の強さ。バニラの爆発は、強さの2倍の距離までダメージが届く。 */
    static float blastPower(int pellets) {
        return (float) (harmRadius(pellets) / 2);
    }

    /** 爆発に強いブロック（黒曜石など）まで崩せる半径。ペレットを入れるほど、飲み込んだ穴の外へ届く。 */
    static double toughRadius(int pellets) {
        return swallowRadius(pellets) + (blastRadius(pellets) - swallowRadius(pellets)) * 0.7 * fill(pellets);
    }

    /** 地形を飲み込みきるまでの長さ（tick）。範囲が広いほど短いので、吸い込みは一気に激しくなる。 */
    static int swallowTicks(int pellets) {
        return (int) (88 - 44 * fill(pellets));
    }

    /** 爆発が地形を崩しきるまでの長さ（tick）。 */
    static int blastTicks(int pellets) {
        return (int) (20 + 40 * fill(pellets));
    }

    /** 引き寄せる強さ。空を1とする。 */
    static float pull(int pellets) {
        return 1 + 2 * (float) fill(pellets);
    }

    /** ブラックホールの演出の大きさ。投げる爆弾を1とする。 */
    static float lookScale(int pellets) {
        return (float) (4 + 8 * fill(pellets)) / 3;
    }

    /** 地平線の半径。 */
    static float horizon(int pellets) {
        return 0.7F + 2.1F * (float) fill(pellets);
    }
}
