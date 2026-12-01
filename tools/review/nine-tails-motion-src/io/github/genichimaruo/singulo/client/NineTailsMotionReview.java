package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.ruin.NineTails;
import io.github.genichimaruo.singulo.ruin.NineTails.Move;
import net.minecraft.client.model.geom.ModelPart;
import io.github.genichimaruo.singulo.ruin.NineTailsClockReview;
import org.joml.Vector3f;

/** Samples the same baked rig and per-entity pose history used by the renderer, without launching a client. */
public final class NineTailsMotionReview {
    private final ModelPart decorated = NineTailsRenderer.createLayer().bakeRoot();
    private final NineTailsRig rig = new NineTailsRig(AndroidModel.createLayer(AndroidRenderer.Variant.BLADE).bakeRoot(),
            decorated);

    public static void main(String[] args) {
        var review = new NineTailsMotionReview();
        review.checkMoveTimelines();
        review.checkInterruptions();
        review.checkSalvoHandoff();
        NineTailsClockReview.verify();
        System.out.println("Nine Tails move timelines, chimes, interruptions, and independent tracking passed.");
    }

    private void checkMoveTimelines() {
        for (Move move : Move.values()) {
            float purge = move.minPhase == 3 ? 1 : 0;
            rig.pose(move, move.length, 110, purge, 0, 0, 0);
            float[] end = rotations();
            rig.pose(null, 0, 110, purge, 0, 0, 0);
            compare(end, rotations(), 0.001F, move + " recovery");
            for (int tick = 1; tick < move.length; tick++) {
                rig.pose(move, tick - 0.001F, 65 + tick - 0.001F, purge, 0, 0, 0);
                float[] before = rotations();
                rig.pose(move, tick + 0.001F, 65 + tick + 0.001F, purge, 0, 0, 0);
                compare(before, rotations(), 0.006F, move + " at tick " + tick);
            }
        }
        checkToll(Move.BELL_GATE, NineTails.GATE_FIRST, false);
        checkToll(Move.BELL_GATE, NineTails.GATE_SECOND, false);
        checkToll(Move.BELL_PEAL, NineTails.PEAL_FIRST, false);
        checkToll(Move.BELL_PEAL, NineTails.PEAL_SECOND, true);
        checkToll(Move.BELL_SUSPEND, NineTails.SUSPEND_HIT, true);
        checkToll(Move.BELL_CASCADE, NineTails.CASCADE_FIRST, false);
        checkToll(Move.BELL_CASCADE, NineTails.CASCADE_FIRST + NineTails.CASCADE_GAP, true);
        for (boolean left : new boolean[]{false, true}) {
            checkToll(Move.BELL_CASCADE, NineTails.CASCADE_FIRST + 2 * NineTails.CASCADE_GAP, left);
            checkToll(Move.BELL_BREAKER, NineTails.BREAKER_HIT, left);
        }
    }

    private void checkToll(Move move, int hit, boolean left) {
        rig.pose(move, hit, 80 + hit, 1, 0, 0, 0);
        float tilt = decorated.getChild(left ? "bell_l" : "bell_r").getChild("clapper").zRot;
        if (!(Math.abs(tilt) >= 0.29F)) throw new AssertionError(move + " failed to toll at tick " + hit);
    }

    private void checkInterruptions() {
        var caster = new NineTailsHandoff(rig.joints.length);
        var other = new NineTailsHandoff(rig.joints.length);
        float[] thrust = sample(caster, Move.THRUST, NineTails.THRUST_WINDUP, 100, 1, 0);
        float[] peal = sample(other, Move.BELL_PEAL, NineTails.PEAL_FIRST, 100, 3, 1);
        compare(thrust, sample(caster, Move.STAGGER, 0, 100.02F, 2, 0), 0, "thrust interrupted");
        compare(peal, sample(other, Move.BELL_PEAL, NineTails.PEAL_FIRST, 100, 3, 1), 0, "interleaved paused boss");
        float[] stagger = sample(caster, Move.STAGGER, 2, 102.02F, 2, 0);
        compare(stagger, sample(caster, null, 0, 102.04F, 3, 0), 0, "purge during interrupted stagger");
        for (int tick = 0; tick < NineTails.UNMASK_TICKS; tick++) {
            float age = 115 + tick;
            float purge = tick / (float) NineTails.UNMASK_TICKS;
            float[] before = sample(caster, null, 0, age, 3, purge);
            compare(before, sample(caster, null, 0, age + 0.001F, 3, purge + 0.001F / NineTails.UNMASK_TICKS),
                    0.001F, "purge partial tick " + tick);
        }
        float[] ground = sample(caster, null, 0, 155, 3, 1);
        compare(ground, sample(caster, Move.BELL_GATE, 0, 155.001F, 3, 1), 0, "purge to bell");
        float[] tracking = sample(caster, Move.BELL_SUSPEND, 28, 225, 3, 1);
        rig.pose(Move.BELL_SUSPEND, 28, 225, 1, 0, 0, 0);
        compare(tracking, rotations(), 0, "late tracking");

        Vector3f[] points = {new Vector3f(), new Vector3f(3, 2, 1), new Vector3f(12, 5, 2), new Vector3f(91, 25, -130)};
        caster.tail(4, points);
        caster.begin(225.02F, Move.THRUST, 0, 1, 9, 0);
        points[3].set(7);
        caster.tail(4, points);
        if (points[3].z != -130) throw new AssertionError("tail snapped on interruption");
        caster.begin(232, Move.THRUST, 7, 1, 9, 0);
        points[3].set(7);
        caster.tail(4, points);
        if (points[3].z != 7) throw new AssertionError("tail did not recover");
    }

    private float[] sample(NineTailsHandoff flow, Move move, int tick, float age, int phase, float purge) {
        flow.begin(age, move, tick, phase, phase == 3 ? 0 : phase == 2 ? 8 : 9, 0);
        rig.pose(move, tick, age, purge, 0, 0, 0);
        flow.pose(rig.joints);
        return rotations();
    }

    private void checkSalvoHandoff() {
        var flow = new NineTailsHandoff(rig.joints.length);
        int nine = (1 << 9) - 1, seven = nine & ~(1 << 3) & ~(1 << 5);
        flow.begin(300, Move.RAYS, 54, 1, 9, nine);
        flow.tool(3, NineTails.TOOL_CANNON, 1);
        flow.tool(4, NineTails.TOOL_CANNON, 1);
        flow.begin(300.25F, Move.RAYS, 54, 1, 9, seven);
        if (flow.tool(3, NineTails.TOOL_CANNON, 0) != 1) throw new AssertionError("retiring barrel snapped closed");
        if (flow.tool(4, NineTails.TOOL_CANNON, .9F) != .9F) throw new AssertionError("active barrel lagged behind its shaft");
        flow.begin(302, Move.RAYS, 56, 1, 9, seven);
        float middle = flow.tool(3, NineTails.TOOL_CANNON, 0);
        if (middle <= 0 || middle >= 1) throw new AssertionError("retiring barrel did not retract continuously");
        flow.begin(304.5F, Move.RAYS, 58, 1, 9, seven);
        if (flow.tool(3, NineTails.TOOL_CANNON, 0) != 0) throw new AssertionError("retired barrel still deployed");
        flow.presence(1, 1);
        flow.begin(305, Move.RAYS, 59, 1, 5, seven & ~(1 << 1) & ~(1 << 7));
        if (flow.presence(1, 0) != 0) throw new AssertionError("destroyed tail remained visible");
    }

    private float[] rotations() {
        float[] values = new float[rig.joints.length * 3];
        int i = 0;
        for (ModelPart joint : rig.joints) {
            values[i++] = joint.xRot;
            values[i++] = joint.yRot;
            values[i++] = joint.zRot;
        }
        return values;
    }

    private static void compare(float[] a, float[] b, float tolerance, String sample) {
        for (int i = 0; i < a.length; i++) {
            if (!(Math.abs(a[i] - b[i]) <= tolerance)) throw new AssertionError(sample + ", channel " + i);
        }
    }
}
