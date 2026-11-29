package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.ruin.NineTails.Move;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Stores one entity's last visible pose. An interrupted move can itself interrupt a blend. */
final class NineTailsHandoff {
    private static final int TAIL_CHANNELS = 17; // Four cubic points, four tool extensions, one shed fraction.
    private final float[] displayed, released;
    private final int bodyChannels;
    private float lastAge = Float.NEGATIVE_INFINITY, since, duration, mix = 1;
    private int lastTick, lastPhase, lastCount;
    private Move lastMove;
    private final TrackedPoint aim = new TrackedPoint(), origin = new TrackedPoint();
    private boolean resetTarget;

    NineTailsHandoff(int jointCount) {
        bodyChannels = jointCount * 3;
        displayed = new float[bodyChannels + 9 * TAIL_CHANNELS];
        released = new float[displayed.length];
    }

    void begin(float age, Move move, int tick, int phase, int count) {
        boolean outsideHistory = age < lastAge || age - lastAge > 3;
        resetTarget = outsideHistory || move != lastMove || tick < lastTick;
        if (outsideHistory) {
            // The boss left view, time rewound, or tracking began. Sample the authoritative pose directly.
            duration = 0;
        } else if (move != lastMove || tick < lastTick || phase != lastPhase || count != lastCount) {
            System.arraycopy(displayed, 0, released, 0, displayed.length);
            since = age;
            duration = phase != lastPhase || count != lastCount ? 6 : 4;
        }
        mix = duration == 0 ? 1 : NineTailsRig.ramp(age, since, since + duration);
        lastAge = age;
        lastMove = move;
        lastTick = tick;
        lastPhase = phase;
        lastCount = count;
    }

    Vec3 aim(Vec3 synced) {
        return aim.sample(synced, lastAge, resetTarget);
    }

    Vec3 origin(Vec3 synced) {
        return origin.sample(synced, lastAge, resetTarget);
    }

    /** Moving aim is synchronized once per server tick. Reach the locked target one tick after the last update. */
    private static final class TrackedPoint {
        private Vec3 source, target, visible;
        private float since;

        Vec3 sample(Vec3 synced, float age, boolean reset) {
            if (reset || target == null) {
                source = target = visible = synced;
                since = age;
            } else if (!synced.equals(target)) {
                source = visible;
                target = synced;
                since = age;
            }
            visible = source.lerp(target, NineTailsRig.ramp(age, since, since + 1));
            return visible;
        }
    }

    void pose(ModelPart[] joints) {
        int channel = 0;
        for (ModelPart joint : joints) {
            joint.xRot = sample(channel++, joint.xRot);
            joint.yRot = sample(channel++, joint.yRot);
            joint.zRot = sample(channel++, joint.zRot);
        }
    }

    private int tailBase(int i) {
        return bodyChannels + i * TAIL_CHANNELS;
    }

    void tail(int i, Vector3f[] points) {
        int next = tailBase(i);
        for (Vector3f p : points) p.set(sample(next++, p.x), sample(next++, p.y), sample(next++, p.z));
    }

    float tool(int i, int tool, float open) {
        return sample(tailBase(i) + 12 + tool, open);
    }

    float presence(int i, float amount) {
        return sample(tailBase(i) + 16, amount);
    }

    float sample(int channel, float target) {
        return displayed[channel] = mix >= 1 ? target : Mth.lerp(mix, released[channel], target);
    }
}
