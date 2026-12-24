package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.genesis.GalaxyTraits;
import net.minecraft.util.Mth;

/**
 * 星の並びと同じ種・腕・巻き角でガスと塵の分布を一度だけ計算する。
 * 画像や専用シェーダーに依存せず、空・ワールド・画面で同じ頂点色を使う。
 */
final class GalaxyCloud {
    static final int CELLS = 64;
    private static final int SIDE = CELLS + 1;
    private final int[] argb = new int[SIDE * SIDE];

    GalaxyCloud(long seed, int traits, int arms, float twist, float base, float[][] clumps, float[][] bridges,
                int armRgb, int coreRgb, boolean mosaic, float saturation) {
        int form = GalaxyTraits.form(traits);
        boolean special = GalaxyTraits.singularity(traits);
        int phase = (int) (seed ^ seed >>> 32);
        for (int j = 0; j < SIDE; j++) {
            double z = coordinate(j);
            for (int i = 0; i < SIDE; i++) {
                double x = coordinate(i);
                double r = Math.sqrt(x * x + z * z);
                if (r >= 1.045) continue;
                double n = noise(phase, x * 9, z * 9) * 0.58 + noise(phase, x * 19, z * 19) * 0.28
                        + noise(phase, x * 35, z * 35) * 0.14;
                double brightness;
                int hue = armRgb;
                switch (form) {
                    case GalaxyTraits.ELLIPTICAL -> {
                        brightness = 0.88 * bell(r / 0.58) + 0.26 * bell(r / 0.2);
                        hue = FxDraw.lerpRgb(coreRgb, armRgb, (float) Math.min(1, r * 1.4));
                    }
                    case GalaxyTraits.RING -> {
                        double d = (r - 0.72 + 0.06 * (n - 0.5));
                        brightness = 0.62 * bell(d / 0.085) + 0.31 * bell(d / 0.18);
                    }
                    case GalaxyTraits.IRREGULAR -> {
                        // 塊の輪郭と流れは、濃淡に合わせてゆがめる（丸い点の並びに見せない）
                        double warp = (n - 0.5) * 0.22;
                        double stream = 0;
                        for (float[] bridge : bridges) stream = Math.max(stream, blob(bridge, x + warp, z - warp));
                        brightness = 0.34 * bell(r / 0.72) + 0.46 * stream;
                        for (float[] clump : clumps) brightness += 0.62 * blob(clump, x + warp, z - warp);
                        hue = FxDraw.lerpRgb(coreRgb, armRgb, (float) Mth.clamp((r - 0.07) * 2.6, 0, 1));
                    }
                    default -> {
                        boolean barred = form == GalaxyTraits.BARRED;
                        double angle = Math.atan2(z, x) - base;
                        double wave = (barred ? 2 : arms) * (angle - (r - (barred ? 0.32 : 0)) * twist)
                                + (n - 0.5) * (mosaic ? 1.2 : 2.9);
                        double cross = Math.sin(wave * 0.5);
                        // 腕に沿う細い暗黒帯は、背景を黒く塗らずにガスの光を弱める。
                        double lane = bell(Math.sin((wave - 1.05) * 0.5) / 0.19);
                        brightness = (0.08 + 0.36 * bell(cross / 0.75) + 0.55 * bell(cross / 0.36)) * (1 - 0.85 * lane);
                        if (barred) {
                            double bar = bell(r * Math.sin(angle) / 0.075) * Math.min(1, (0.39 - r) * 14);
                            brightness = Math.max(brightness * Mth.clamp((r - 0.23) * 10, 0, 1), bar);
                        }
                        hue = FxDraw.lerpRgb(coreRgb, armRgb, (float) Mth.clamp((r - 0.07) * 3.7, 0, 1));
                    }
                }
                if (special) brightness *= Mth.clamp((r - 0.20) * 6, 0, 1);
                double fade = Math.min(1, (1.045 - r) * 3.4);
                double emission = brightness * fade * (0.45 + 1.65 * n * n);
                if (form != GalaxyTraits.ELLIPTICAL && r > 0.21) {
                    hue = FxDraw.lerpRgb(hue, 0xFF65A2, (float) Mth.clamp((n - 0.59) * 3, 0, 0.87));
                }
                if (mosaic) emission = Math.round(emission * 5) * 0.2;
                int alpha = Mth.clamp((int) (255 * emission), 0, 255);
                int color = FxDraw.lerpRgb(hue, 0xFAFBFF, (float) Mth.clamp((emission - 0.58) * 0.91, 0, 0.84));
                argb[j * SIDE + i] = alpha << 24 | saturate(color, saturation);
            }
        }
    }

    static float coordinate(int i) {
        return (i * (2F / CELLS) - 1F) * 1.05F;
    }

    int at(int i, int j) {
        return argb[j * SIDE + i];
    }

    /** 中心と広がりを持つ、丸い光の濃さ。 */
    private static double blob(float[] at, double x, double z) {
        double dx = x - at[0], dz = z - at[1];
        return Math.exp(-(dx * dx + dz * dz) / (2 * at[2] * at[2]));
    }

    private static double bell(double x) {
        return Math.exp(-x * x);
    }

    static int saturate(int rgb, float factor) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        float gray = r * 0.213F + g * 0.715F + b * 0.072F;
        return channel(gray, r, factor) << 16 | channel(gray, g, factor) << 8 | channel(gray, b, factor);
    }

    private static int channel(float gray, int c, float factor) {
        return Mth.clamp(Math.round(gray + (c - gray) * factor), 0, 255);
    }

    private static double noise(int seed, double x, double z) {
        int i = Mth.floor(x), j = Mth.floor(z);
        return Mth.lerp2(x - i, z - j, sample(seed, i, j), sample(seed, i + 1, j),
                sample(seed, i, j + 1), sample(seed, i + 1, j + 1));
    }

    private static double sample(int seed, int i, int j) {
        return (Mth.murmurHash3Mixer(seed ^ i * 751 ^ j * 65537) & 0xFFFF) / 65535.0;
    }
}
