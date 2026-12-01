package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.ruin.NineTails.Move;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** Stores one entity's last visible pose. An interrupted move can itself interrupt a blend. */
final class NineTailsHandoff {
    private static final int TAIL_CHANNELS = 17; // Four cubic points, four tool extensions, one shed fraction.
    private final float[] displayed, released;
    private final int bodyChannels;
    private float lastAge = Float.NEGATIVE_INFINITY, since, duration, mix = 1;
    private int lastTick, lastPhase, lastCount, lastCannonMask;
    private int blendingTails = -1; // All channels on a move change, selected tail channels on a party change.
    private Move lastMove;

    NineTailsHandoff(int jointCount) {
        bodyChannels = jointCount * 3;
        displayed = new float[bodyChannels + 9 * TAIL_CHANNELS];
        released = new float[displayed.length];
    }

    void begin(float age, Move move, int tick, int phase, int count, int cannonMask) {
        boolean outsideHistory = age < lastAge || age - lastAge > 3;
        if (outsideHistory) {
            // The boss left view, time rewound, or tracking began. Sample the authoritative pose directly.
            duration = 0;
        } else if (move != lastMove || tick < lastTick || phase != lastPhase || count != lastCount || cannonMask != lastCannonMask) {
            if (move == Move.RAYS && move == lastMove && tick >= lastTick && phase == lastPhase) {
                // A departing fighter releases intact barrels. Only those tails ease back; other
                // muzzles keep pointing exactly along their live shafts and broken tails disappear.
                blendingTails = mix < 1 && blendingTails != -1 ? blendingTails : 0;
                blendingTails |= lastCannonMask ^ cannonMask;
            } else {
                blendingTails = -1;
            }
            System.arraycopy(displayed, 0, released, 0, displayed.length);
            since = (int) lastAge == (int) age ? age : (int) age;
            duration = phase != lastPhase || count != lastCount ? 6 : 4;
        }
        mix = duration == 0 ? 1 : NineTailsRig.ramp(age, since, since + duration);
        lastAge = age;
        lastMove = move;
        lastTick = tick;
        lastPhase = phase;
        lastCount = count;
        lastCannonMask = cannonMask;
    }

    void pose(ModelPart[] joints) {
        int channel = 0;
        for (ModelPart joint : joints) {
            joint.xRot = angle(channel++, joint.xRot);
            joint.yRot = angle(channel++, joint.yRot);
            joint.zRot = angle(channel++, joint.zRot);
        }
    }

    private float angle(int channel, float target) {
        if (mix >= 1 || blendingTails != -1) return displayed[channel] = target;
        float start = released[channel];
        float delta = Mth.wrapDegrees((target - start) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
        return displayed[channel] = start + mix * delta;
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
        int channel = tailBase(i) + 16;
        if (lastMove == Move.RAYS && amount == 0) return displayed[channel] = 0;
        return sample(channel, amount);
    }

    float sample(int channel, float target) {
        int tail = (channel - bodyChannels) / TAIL_CHANNELS;
        return displayed[channel] = mix >= 1 || (blendingTails & (1 << tail)) == 0
                ? target : Mth.lerp(mix, released[channel], target);
    }
}
