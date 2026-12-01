package io.github.genichimaruo.singulo.ruin;

import net.minecraft.world.phys.Vec3;

/** Replays duplicate, skipped and late cast packets along a single continuous render timeline. */
public final class NineTailsClockReview {
    public static void verify() {
        int[] packets = {12, 13, 13, 15, 16, 17, 17, 17, 20, 21, 22, 23, 24};
        for (int fps : new int[]{15, 30, 60, 144}) {
            var motion = new NineTailsMotion();
            float previous = 0;
            for (int tick = 0; tick < packets.length; tick++) {
                int packet = packets[tick];
                Vec3 target = new Vec3(packet * .2, 180, 4);
                motion.advance(NineTails.Move.THRUST, packet, target, target);
                if (tick == 2 && motion.time(1) <= motion.time(0)) throw new AssertionError("single late packet froze the attack");
                for (int frame = (int) Math.ceil(tick * fps / 20.0); frame * 20.0 / fps < tick + 1; frame++) {
                    float pt = frame * 20F / fps - tick;
                    float t = motion.time(pt);
                    if (t < previous || t > packet + 2.001F || t != motion.time(pt))
                        throw new AssertionError("replayed pose clock at " + packet + ": " + t + " after " + previous);
                    previous = t;
                }
                if (tick > 0) {
                    double middle = .1 * (packet + packets[tick - 1]);
                    if (Math.abs(motion.aim(.5F).x - middle) > 1.e-6 || Math.abs(motion.origin(.5F).x - middle) > 1.e-6)
                        throw new AssertionError("tracked tool did not interpolate linearly");
                }
            }
            if (motion.time(1) != 25) throw new AssertionError("clock failed to catch up");
            motion.advance(NineTails.Move.RAYS, 80, Vec3.ZERO, Vec3.ZERO);
            if (motion.time(.5F) != 80.5F || !motion.aim(0).equals(Vec3.ZERO)) throw new AssertionError("late cast tracking");
        }
    }
}
