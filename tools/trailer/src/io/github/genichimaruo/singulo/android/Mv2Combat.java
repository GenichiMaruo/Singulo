package io.github.genichimaruo.singulo.android;

import net.minecraft.server.level.ServerLevel;

/** 撮影用。技の選択と休む時刻だけ指定し、引力・一閃・武器の出し入れには本編の処理を使う。 */
public final class Mv2Combat {
    private Mv2Combat() { }

    public static void nap(ScytheAndroid actor, boolean asleep) {
        actor.setNapping(asleep);
    }

    public static void totality(ServerLevel level, ScytheAndroid actor, int tick) {
        int cut = tick - actor.totalityTicks();
        if (tick == 0) {
            actor.openCore();
            actor.setState(ScytheAndroid.STATE_TOTALITY);
        } else if (cut == 0) {
            actor.setState(ScytheAndroid.STATE_TOTALITY_CUT);
        } else if (cut == ScytheAndroid.CUT_HIT) {
            actor.totalityCut(level);
        } else if (cut == ScytheAndroid.CUT) {
            actor.setState(RuinAndroid.STATE_IDLE);
        } else if (tick >= ScytheAndroid.TOTALITY_OPEN && cut < 0) {
            actor.gather(level, tick);
        }
    }
}
