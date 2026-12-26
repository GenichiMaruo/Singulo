package io.github.genichimaruo.singulo.client;

/** 経過時間や周期を求めるまでワールド時刻を丸めない。長期稼働時も1 tick未満の動きを保つ。 */
final class AnimationTime {
    private AnimationTime() {}

    static double at(long tick, float partialTick) {
        return tick + (double) partialTick;
    }

    static float degrees(double angle) {
        return (float) (angle % 360);
    }

    static float radians(double angle) {
        return (float) (angle % (2 * Math.PI));
    }

    // Mth.sin のテーブル添字は大きい角度で int の上限に達し、点滅が止まる。
    static float sin(double angle) {
        return (float) Math.sin(angle);
    }
}
