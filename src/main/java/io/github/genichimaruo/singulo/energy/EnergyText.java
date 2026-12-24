package io.github.genichimaruo.singulo.energy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/**
 * 電力（FE・FE/t）の数を文字にする。ふだんは K・M・G・T を付けて3桁に縮め、
 * 詳しく見たいとき（クライアントで Shift を押している間）は桁区切りの正確な値にする。
 */
public final class EnergyText {
    /** 正確な値を出すか。クライアントの起動時に「Shift を押しているか」を入れる。サーバーでは常に縮める。 */
    public static BooleanSupplier detail = () -> false;
    private static final String[] UNITS = {"K", "M", "G", "T", "P", "E"};

    private EnergyText() {}

    public static String of(long fe) {
        return detail.getAsBoolean() ? grouped(fe) : shortForm(fe);
    }

    private static String grouped(long value) {
        String digits = Long.toString(value);
        if (value > -1000 && value < 1000) return digits;
        var text = new StringBuilder(digits.length() + 6).append(digits);
        int start = value < 0 ? 1 : 0;
        for (int i = digits.length() - 3; i > start; i -= 3) text.insert(i, ',');
        return text.toString();
    }

    public static String of(double fe) {
        if (!detail.getAsBoolean()) {
            return shortForm(fe);
        }
        if (!Double.isFinite(fe) || Math.abs(fe) >= 1e21) return shortForm(fe);
        if (fe == Math.rint(fe)) {
            // 負のゼロと、十進表示の末尾が long への変換で変わり得る値は浮動小数点のまま書く。
            if (fe != 0 && Math.abs(fe) < 0x1p53) return grouped((long) fe);
            return String.format(Locale.ROOT, "%,.0f", fe);
        }
        return BigDecimal.valueOf(fe).stripTrailingZeros().toPlainString();
    }

    /** ツールチップに添える「Shift: 正確な値」（暗い文字）。 */
    public static net.minecraft.network.chat.Component hint() {
        return net.minecraft.network.chat.Component.translatable("gui.singulo.shift_detail").withStyle(net.minecraft.ChatFormatting.DARK_GRAY);
    }

    /** 縮めて見せているか（ツールチップに「Shift: 正確な値」を添えるかどうか）。 */
    public static boolean abbreviated(double fe) {
        return Math.abs(fe) >= 1000 && !detail.getAsBoolean();
    }

    /** 3桁に縮める（999 → 999、12345 → 12.3K、4500000 → 4.5M）。 */
    public static String shortForm(double fe) {
        double a = Math.abs(fe);
        if (!Double.isFinite(fe)) return "—";
        if (a >= 999.5e18 || a > 0 && a < 0.05) return String.format(Locale.ROOT, "%.2e", fe);
        if (a < 1000) {
            return fe == Math.rint(fe) ? String.valueOf((long) fe) : BigDecimal.valueOf(fe).setScale(1, RoundingMode.HALF_UP).toPlainString();
        }
        int unit = -1;
        while (a >= 999.5 && unit < UNITS.length - 1) {
            a /= 1000;
            unit++;
        }
        int places = a < 9.995 ? 2 : a < 99.95 ? 1 : 0;
        String number = BigDecimal.valueOf(a).setScale(places, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        return (fe < 0 ? "-" : "") + number + UNITS[unit];
    }
}
