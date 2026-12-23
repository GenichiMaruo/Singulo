package io.github.genichimaruo.singulo.energy;

import java.util.Locale;

/** 定格1 tick分の実消費から、その間に進める仕事量を求める。表示の丸めは計算に戻さない。 */
public final class PowerCurve {
    private PowerCurve() {}

    public static double speed(double ratio, double exponent) {
        if (ratio <= 0) return 0;
        if (ratio >= 1) return 1;
        if (exponent == 1) return ratio;
        return Math.pow(ratio, exponent);
    }

    /** 満額でない最後の1 tickは実際に必要な時間分だけ課金。端数FEの切り捨てによる無料加工を防ぐ。 */
    public static int finalCost(int available, double fraction) {
        return (int) finalCost((long) available, fraction);
    }

    public static long finalCost(long available, double fraction) {
        if (available <= 0) return 0;
        if (fraction >= 1) return available;
        return io.github.genichimaruo.singulo.compat.Legacy.clamp((long) Math.ceil(available * fraction - 1.0e-7), 1L, available);
    }

    /** 定格に対する供給率。加速や一括処理で1 tick に何回分も払っても、足りている（1）より上にはしない。 */
    public static double supply(int paid, int rated) {
        return rated <= 0 ? 1 : Math.max(0, Math.min(1, (double) paid / rated));
    }

    public static String percent(double fraction) {
        if (fraction <= 0) return "0%";
        if (fraction < 0.001) return "<0.1%";
        if (fraction < 1 && fraction > 0.999) return ">99.9%";
        if (fraction == 1) return "100%";
        return String.format(Locale.ROOT, "%.1f%%", fraction * 100);
    }
}
