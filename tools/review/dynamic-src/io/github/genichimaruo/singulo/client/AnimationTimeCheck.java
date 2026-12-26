package io.github.genichimaruo.singulo.client;

/** 長時間ワールドでの描画時計と、Pリアクターが加速中の角度を短時間ワールドと照合する。 */
final class AnimationTimeCheck {
    public static void main(String[] args) {
        check();
    }

    static void check() {
        for (long tick : new long[]{24_000, 1_850_000, 24_000_000, 1_000_000_000}) {
            double start = AnimationTime.at(tick, 0.25F);
            double next = AnimationTime.at(tick, 0.375F);
            near(next - start, 0.125);
            near(AnimationTime.degrees(start * 4), (tick % 90) * 4 + 1);
            near(AnimationTime.radians(next * 0.12), next * 0.12 % Math.TAU);
            for (double rate : new double[]{0.12, 0.45, 2.3}) {
                near(AnimationTime.sin(start * rate), Math.sin(start * rate));
                near(AnimationTime.sin(next * rate), Math.sin(next * rate));
            }
            var motion = new PenroseMotion();
            motion.advance(start, true, false, 0);
            motion.ignite(0, 0, 0);
            motion.advance(next, true, false, 0);
            motion.ignite(1, 1, 1);
            near(motion.streaks, 121.5 / 8);
            near(motion.injection, 0.31 / 8);
            near(motion.pulse, 5.7 / 8);
            near(motion.rings, 5.0 / 8);
            if (!motion.advance(next, false, true, 0)) throw new AssertionError("炉心形成を検出できない");
            if (motion.advance(next + 0.125, false, true, 1)) throw new AssertionError("炉心形成の二重検出");
            near(motion.disk, 4.5 / 8);
            motion.advance(next - 1, false, true, 0);
            near(motion.disk, 4.5 / 8);
        }
    }

    private static void near(double actual, double expected) {
        if (!(Math.abs(actual - expected) < 1.0e-6)) throw new AssertionError(actual + " != " + expected);
    }
}
