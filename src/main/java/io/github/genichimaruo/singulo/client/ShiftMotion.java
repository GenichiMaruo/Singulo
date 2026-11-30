package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.android.ShiftAndroid;
import net.minecraft.util.Mth;

/** Shared contact and release timings for Renard's arms, hips and articulated tail. Times are in ticks. */
final class ShiftMotion {
    private ShiftMotion() {}

    static float changeTime(ShiftAndroid android, float tick) {
        return tick * ShiftAndroid.SHIFT / android.shiftTicks();
    }

    static float rise(float t, float from, float to) {
        float k = Mth.clamp((t - from) / (to - from), 0, 1);
        return k * k * (3 - 2 * k);
    }

    static float hold(float t, float from, float ready, float release, float end) {
        return rise(t, from, ready) * (1 - rise(t, release, end));
    }

    static float recoil(float t, float fire) {
        return hold(t, fire, fire + 1.6F, fire + 1.6F, fire + 5.5F);
    }

    static float volleyRecoil(float t, int lastFire) {
        float kick = 0;
        for (int fire = ShiftAndroid.SHOT_FIRE; fire <= lastFire; fire += ShiftAndroid.SHOT_GAP) {
            kick = Math.max(kick, recoil(t, fire));
        }
        return kick;
    }

    static float cradle(float t) {
        return hold(t, 2, 17, ShiftAndroid.PLAY - 13, ShiftAndroid.PLAY);
    }

    static float brush(float t) {
        // Two deliberate passes, with a shorter finishing stroke and time to inspect the tuft.
        return hold(t, 21, 31, 33, 39) + .82F * hold(t, 42, 53, 54, 61);
    }
}
