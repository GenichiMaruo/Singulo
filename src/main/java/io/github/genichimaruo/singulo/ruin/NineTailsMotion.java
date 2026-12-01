package io.github.genichimaruo.singulo.ruin;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Client tick samples shared by the rig, the tail tools and their light. Rendering never advances them. */
final class NineTailsMotion {
    private NineTails.Move move;
    private int lastTick = -1;
    private float from, to;
    private Vec3 oldAim = Vec3.ZERO, aim = Vec3.ZERO, oldOrigin = Vec3.ZERO, origin = Vec3.ZERO;

    void advance(NineTails.Move current, int tick, Vec3 newAim, Vec3 newOrigin) {
        boolean reset = !matches(current, tick) || tick - lastTick > 8;
        if (reset) {
            from = tick;
            to = tick + 1;
        } else {
            from = to;
            // Bridge a missing packet without rewinding on the next partial tick. Stop when the server stalls.
            float speed = Mth.clamp(tick + 1F - from, .5F, 1.5F);
            to = Math.min(from + speed, tick + 2F);
        }
        oldAim = reset ? newAim : aim;
        oldOrigin = reset ? newOrigin : origin;
        aim = newAim;
        origin = newOrigin;
        move = current;
        lastTick = tick;
    }

    boolean matches(NineTails.Move current, int tick) {
        return lastTick >= 0 && current == move && tick >= lastTick;
    }

    float time(float partialTick) {
        return Mth.lerp(partialTick, from, to);
    }

    Vec3 aim(float partialTick) {
        return oldAim.lerp(aim, partialTick);
    }

    Vec3 origin(float partialTick) {
        return oldOrigin.lerp(origin, partialTick);
    }
}
