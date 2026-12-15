package io.github.genichimaruo.singulo.client;

/** 秒読みの7セグメント表示。文字は高さ7・幅4の単位で組み、点灯していない線も渡す（薄く描くと表示器らしく見える）。 */
final class SevenSegment {
    static final float HEIGHT = 7;
    private static final float PITCH = 5, MARK = 2;
    /** 上・左上・右上・中・左下・右下・下。 */
    private static final float[][] BARS = {{0.5F, 0, 3.5F, 1}, {0, 0.5F, 1, 3.5F}, {3, 0.5F, 4, 3.5F}, {0.5F, 3, 3.5F, 4},
            {0, 3.5F, 1, 6.5F}, {3, 3.5F, 4, 6.5F}, {0.5F, 6, 3.5F, 7}};
    private static final int[] LIT = {0b1110111, 0b0100100, 0b1011101, 0b1101101, 0b0101110, 0b1101011, 0b1111011, 0b0100101, 0b1111111, 0b1101111};

    interface Bar {
        void draw(float x0, float y0, float x1, float y1, boolean on);
    }

    private SevenSegment() {}

    /** 起爆までの残り。1分を切ったら 0.1 秒まで出す。 */
    static String clock(int ticks, boolean counting) {
        int seconds = ticks / 20;
        return counting && seconds < 60 ? String.format(java.util.Locale.ROOT, "%02d.%d", seconds, ticks % 20 / 2)
                : seconds / 60 + String.format(java.util.Locale.ROOT, ":%02d", seconds % 60);
    }

    static float width(String text) {
        float width = -1;
        for (char c : text.toCharArray()) width += Character.isDigit(c) ? PITCH : MARK;
        return width;
    }

    static void draw(String text, Bar bar) {
        float x = 0;
        for (char c : text.toCharArray()) {
            if (Character.isDigit(c)) {
                for (int i = 0; i < BARS.length; i++) {
                    float[] b = BARS[i];
                    bar.draw(x + b[0], b[1], x + b[2], b[3], (LIT[c - '0'] >> i & 1) != 0);
                }
                x += PITCH;
            } else {
                if (c == ':') bar.draw(x, 1.5F, x + 1, 2.5F, true);
                bar.draw(x, c == ':' ? 4.5F : 6, x + 1, c == ':' ? 5.5F : 7, true);
                x += MARK;
            }
        }
    }
}
