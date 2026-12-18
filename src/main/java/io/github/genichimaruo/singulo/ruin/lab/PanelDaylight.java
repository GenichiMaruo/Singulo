package io.github.genichimaruo.singulo.ruin.lab;

import net.minecraft.core.registries.Registries;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;

/** 天空光は夜も直射なら15。時刻による減光と、日照センサーに届く日差しを別に扱う。 */
public record PanelDaylight(int sky, int brightness, int signal, boolean day) {
    public static final PanelDaylight NONE = new PanelDaylight(0, 0, 0, false);

    /** 同じ天空光なら、先の時刻ほど明るく日照センサーの出力も高い順。 */
    public enum Time {
        NOON(6000), DAWN(0), SUNSET(12700), NIGHT(13500), SPACE(18000);

        private final int ticks;

        Time(int ticks) { this.ticks = ticks; }

        /** 現在の次元・天候にかかわらず、晴れたオーバーワールドのこの時刻を使う。 */
        PanelDaylight[] levels(Level level) {
            var overworld = level.registryAccess().registryOrThrow(Registries.DIMENSION_TYPE).getOrThrow(BuiltinDimensionTypes.OVERWORLD);
            float angle = overworld.timeOfDay(ticks) * Mth.TWO_PI;
            // Level.updateSkyBrightness と Level.isDay の晴天時の判定。
            int darken = (int) ((0.5 - 2 * Mth.clamp((double) Mth.cos(angle), -0.25, 0.25)) * 11);
            PanelDaylight[] levels = new PanelDaylight[16];
            levels[0] = NONE;
            for (int sky = 1; sky <= 15; sky++) {
                int brightness = Math.max(0, sky - darken);
                levels[sky] = new PanelDaylight(sky, brightness, detector(brightness, angle), darken < 4);
            }
            return levels;
        }
    }

    /** DaylightDetectorBlock.updateSignalStrength の通常モード。反転時は太陽の角度を使わない。 */
    public static int detector(int brightness, float angle) {
        angle += ((angle < Mth.PI ? 0 : Mth.TWO_PI) - angle) * 0.2F;
        return Mth.clamp(Math.round(Math.max(0, brightness) * Mth.cos(angle)), 0, 15);
    }

    /** 暗い空の直下でも、隣の明るい空から入る拡散光は残す。昼夜の判定は直上の空に従う。 */
    PanelDaylight withDiffuse(PanelDaylight other) {
        if (brightness >= other.brightness && signal >= other.signal) return this;
        return new PanelDaylight(sky, Math.max(brightness, other.brightness), Math.max(signal, other.signal), day);
    }
}
