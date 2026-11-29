package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.ruin.NineTails;
import io.github.genichimaruo.singulo.ruin.NineTails.Move;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/** Body language, including the counter-motion of sleeves, ears and the loose bell weights. */
final class NineTailsRig {
    private final ModelPart hips, torso, head, upperL, upperR, elbowL, elbowR, thighL, thighR, shinL, shinR;
    private final ModelPart bellL, bellR, weightL, weightR, braidL, braidR, earL, earR, hair, ponytail, bowL, bowR;
    final ModelPart[] joints;

    NineTailsRig(ModelPart body, ModelPart parts) {
        hips = body.getChild("hips");
        torso = hips.getChild("torso");
        head = torso.getChild("head");
        upperL = torso.getChild("arm_l");
        upperR = torso.getChild("arm_r");
        elbowL = upperL.getChild("forearm_l");
        elbowR = upperR.getChild("forearm_r");
        thighL = body.getChild("leg_l");
        thighR = body.getChild("leg_r");
        shinL = thighL.getChild("shin_l");
        shinR = thighR.getChild("shin_r");
        elbowR.getChild("blade").visible = false;
        for (String name : new String[]{"armor_chest", "backpack", "strap_l", "strap_r"}) torso.getChild(name).visible = false;
        upperL.getChild("armor_pad").visible = false;
        hips.getChild("skirt_back").getChild("battery_l").visible = false;
        hips.getChild("skirt_back").getChild("battery_r").visible = false;

        bellL = parts.getChild("bell_l");
        bellR = parts.getChild("bell_r");
        weightL = bellL.getChild("clapper");
        weightR = bellR.getChild("clapper");
        braidL = bellL.getChild("cord");
        braidR = bellR.getChild("cord");
        earL = parts.getChild("ears").getChild("ear_l");
        earR = parts.getChild("ears").getChild("ear_r");
        hair = parts.getChild("hair");
        ponytail = head.getChild("ponytail");
        bowL = parts.getChild("outfit").getChild("bow_l");
        bowR = parts.getChild("outfit").getChild("bow_r");
        joints = new ModelPart[]{hips, torso, head, upperL, upperR, elbowL, elbowR, thighL, thighR, shinL, shinR,
                bellL, bellR, weightL, weightR, braidL, braidR, earL, earR, hair, ponytail, bowL, bowR};
    }

    static float ramp(float t, float a, float b) {
        float f = Mth.clamp((t - a) / (b - a), 0, 1);
        return f * f * (3 - 2 * f);
    }

    static float phrase(float t, float start, float ready, float release, float rest) {
        return ramp(t, start, ready) * (1 - ramp(t, release, rest));
    }

    static float purge(NineTails e, float pt) {
        return e.phase() < 3 ? 0 : Mth.clamp(1 - (e.unmaskTicks() - pt) / NineTails.UNMASK_TICKS, 0, 1);
    }

    void pose(NineTails e, float pt, float age, float purge) {
        float stride = Mth.cos(e.walkAnimation.position(pt) * 0.66F) * Math.min(1, e.walkAnimation.speed(pt));
        float look = Mth.wrapDegrees(Mth.rotLerp(pt, e.yHeadRotO, e.yHeadRot) - Mth.rotLerp(pt, e.yBodyRotO, e.yBodyRot));
        pose(e.move(), e.moveTicks() + pt, age, purge, stride, look, e.getViewXRot(pt));
    }

    void pose(Move move, float t, float age, float purge, float stride, float looking, float pitch) {
        for (ModelPart joint : joints) joint.resetPose();
        float landed = ramp(purge, 0.08F, 0.78F);
        float breath = Mth.sin(age * 0.09F);
        float sway = Mth.sin(age * 0.065F);
        float gait = stride * landed;
        head.yRot = Mth.clamp(looking * Mth.DEG_TO_RAD, -0.52F, 0.52F);
        head.xRot = Mth.clamp(pitch * Mth.DEG_TO_RAD, -0.42F, 0.42F) + 0.03F * breath;
        hips.yRot = 0.035F * sway + 0.09F * gait;
        torso.yRot = -hips.yRot * 0.55F;
        torso.xRot = 0.035F + 0.028F * breath;
        thighL.xRot = Mth.lerp(landed, 0.24F + 0.09F * sway, -0.16F) + 0.82F * gait;
        thighR.xRot = Mth.lerp(landed, -0.09F - 0.05F * sway, 0.07F) - 0.82F * gait;
        shinL.xRot = Mth.lerp(landed, 0.42F + 0.05F * sway, 0.16F) + 0.32F * Math.max(0, -gait);
        shinR.xRot = Mth.lerp(landed, 0.22F - 0.035F * sway, 0.12F) + 0.32F * Math.max(0, gait);
        thighL.zRot = -0.045F - 0.055F * landed;
        thighR.zRot = -thighL.zRot;
        upperL.zRot = -0.41F - 0.035F * sway - 0.12F * landed;
        upperR.zRot = -upperL.zRot + 0.04F;
        upperL.xRot = -0.17F - 0.24F * gait;
        upperR.xRot = -0.24F + 0.24F * gait;
        elbowL.xRot = -0.24F - 0.19F * landed - 0.045F * breath;
        elbowR.xRot = -0.20F - 0.29F * landed + 0.045F * breath;
        bellL.xRot = 0.18F + 0.09F * gait;
        bellR.xRot = 0.14F - 0.09F * gait;

        if (move != null) {
            switch (move) {
                case SWEEP_HIGH, SWEEP_LOW -> {
                    int hit = NineTails.SWEEP_HIT;
                    float load = phrase(t, 0, hit - 5, hit - 4, hit + 1);
                    float cut = phrase(t, hit - 4, hit + 1, hit + 3, hit + 11);
                    twist(0.52F * load - 0.72F * cut);
                    upperR.zRot += 0.65F * load + 0.30F * cut;
                    elbowR.xRot -= 0.64F * load;
                    upperL.xRot -= 0.47F * cut;
                    torso.zRot += (move == Move.SWEEP_LOW ? 0.23F : -0.10F) * cut;
                }
                case TAIL_SLAM, TAIL_DASH, THRUST, TRIPLE_THRUST -> {
                    float contact = switch (move) {
                        case TAIL_SLAM -> NineTails.SLAM_HIT;
                        case TAIL_DASH -> NineTails.DASH_WINDUP + 1;
                        case TRIPLE_THRUST -> NineTails.TRIPLE_WINDUP;
                        default -> NineTails.THRUST_WINDUP + 2;
                    };
                    if (move == Move.TRIPLE_THRUST) t = t < 3 * NineTails.TRIPLE_CYCLE ? t % NineTails.TRIPLE_CYCLE : 100;
                    float load = phrase(t, 0, contact - 4, contact - 3, contact);
                    float hit = phrase(t, contact - 3, contact + 1, contact + 2,
                            move == Move.TRIPLE_THRUST ? NineTails.TRIPLE_CYCLE : contact + 10);
                    torso.xRot += 0.37F * hit - 0.21F * load;
                    upperL.xRot += 0.49F * hit - 0.56F * load;
                    upperR.xRot += 0.54F * hit - 0.69F * load;
                    elbowR.xRot -= 0.48F * load;
                    twist(0.18F * (load - hit));
                }
                case TRIPLE_SHOT, MORTAR, BEAM, FOXFIRE, GRAVITY_WELL -> {
                    boolean well = move == Move.GRAVITY_WELL;
                    float hold = phrase(t, 0, move == Move.FOXFIRE ? NineTails.FOXFIRE_LIGHT : 6, move.length - 14, move.length - 2);
                    float recoil = switch (move) {
                        case TRIPLE_SHOT -> kick(t, NineTails.SHOT_FIRST) + kick(t, NineTails.SHOT_FIRST + NineTails.SHOT_GAP)
                                + kick(t, NineTails.SHOT_FIRST + 2 * NineTails.SHOT_GAP);
                        case MORTAR -> kick(t, NineTails.MORTAR_LAUNCH);
                        case BEAM -> kick(t, NineTails.BEAM_WINDUP);
                        case GRAVITY_WELL -> kick(t, NineTails.WELL_HIT);
                        default -> kick(t, NineTails.FOXFIRE_LIGHT);
                    };
                    boolean both = move == Move.FOXFIRE || well || move == Move.MORTAR;
                    upperR.xRot -= (well ? 1.04F : both ? 1.6F : 1.13F) * hold - 0.28F * recoil;
                    upperL.xRot -= (well ? 1.10F : both ? 1.65F : 0.27F) * hold - 0.22F * recoil;
                    float gather = well ? phrase(t, NineTails.GRAVITY_PULL_START - 1, NineTails.WELL_HIT - 2, NineTails.WELL_HIT,
                            NineTails.WELL_HIT + 12) : 0;
                    upperL.zRot += 0.24F * gather;
                    upperR.zRot -= 0.24F * gather;
                    elbowR.xRot -= 0.42F * gather + 0.38F * recoil;
                    elbowL.xRot -= 0.50F * gather + 0.28F * recoil;
                    torso.xRot -= 0.16F * hold + 0.15F * recoil;
                }
                case STAGGER -> {
                    float shock = kick(t, 2) + 0.7F * kick(t, 14);
                    float hunch = phrase(t, 0, 4, 18, 35);
                    torso.xRot += 0.49F * hunch - 0.24F * shock;
                    head.zRot += 0.21F * shock;
                    upperL.zRot -= 0.62F * shock;
                    upperR.xRot -= 0.7F * hunch;
                    thighL.xRot += 0.48F * shock;
                }
                case BELL_GATE -> {
                    // A single right-hand toll traces the middle rail; both bells open the outer rails.
                    reach(t, NineTails.GATE_FIRST, false);
                    float open = phrase(t, NineTails.GATE_FIRST + 4, NineTails.GATE_SECOND - 4, NineTails.GATE_SECOND + 1,
                            NineTails.GATE_SECOND + 12);
                    upperL.zRot -= 0.86F * open;
                    upperR.zRot += 0.86F * open;
                    reach(t, NineTails.GATE_SECOND, true);
                }
                case BELL_PEAL -> {
                    float spread = phrase(t, 1, NineTails.PEAL_FIRST - 3, NineTails.PEAL_FIRST + 3, NineTails.PEAL_SECOND - 3);
                    float close = phrase(t, NineTails.PEAL_FIRST + 6, NineTails.PEAL_SECOND - 3, NineTails.PEAL_SECOND + 2,
                            NineTails.PEAL_SECOND + 12);
                    upperL.zRot += -1.04F * spread + 0.65F * close;
                    upperR.zRot -= -1.04F * spread + 0.65F * close;
                    reach(t, NineTails.PEAL_FIRST, true);
                    reach(t, NineTails.PEAL_SECOND, true);
                }
                case BELL_SUSPEND -> {
                    float lift = phrase(t, 2, NineTails.SUSPEND_HIT - 4, NineTails.SUSPEND_HIT + 4, NineTails.SUSPEND_HIT + 16);
                    upperL.zRot -= 0.66F * lift;
                    upperL.xRot -= 2.14F * lift;
                    elbowL.xRot -= 0.30F * lift;
                    bellL.xRot -= 0.68F * lift;
                    upperR.xRot -= 0.45F * lift;
                    twist(-0.28F * lift);
                    toll(t, NineTails.SUSPEND_HIT, true, false);
                }
                default -> { }
            }
        }
        // The landing compresses the knees first. The chest and ears recover a beat later.
        float land = phrase(purge, 0.10F, 0.32F, 0.39F, 0.78F);
        thighL.xRot -= 0.42F * land;
        thighR.xRot -= 0.37F * land;
        shinL.xRot += 0.68F * land;
        shinR.xRot += 0.59F * land;
        torso.xRot += 0.33F * land;
        head.xRot -= 0.36F * torso.xRot;
        earL.zRot += 0.07F * Mth.sin(age * 0.12F + 0.8F) + 0.29F * land;
        earR.zRot -= 0.05F * Mth.sin(age * 0.12F - 1) + 0.31F * land;
        hair.xRot += 0.042F * Mth.sin(age * 0.095F - 0.65F) - 0.40F * torso.xRot;
        hair.zRot -= 0.52F * torso.zRot + 0.09F * hips.yRot;
        ponytail.zRot += 0.07F * sway - 0.25F * torso.yRot;
        bowL.xRot += 0.09F * breath - 0.26F * torso.xRot;
        bowR.xRot += 0.09F * sway - 0.26F * torso.xRot;
        braidL.xRot += 0.12F * breath - 0.28F * bellL.xRot;
        braidR.xRot -= 0.10F * sway + 0.28F * bellR.xRot;
        weightL.zRot += 0.055F * sway - 0.10F * gait;
        weightR.zRot -= 0.045F * breath - 0.10F * gait;
    }

    private void twist(float amount) {
        hips.yRot += amount * 0.37F;
        torso.yRot += amount * 0.63F;
        head.yRot -= amount * 0.6F;
    }

    private static float kick(float t, float hit) {
        return phrase(t, hit - 2, hit, hit + 0.5F, hit + 5);
    }

    private void reach(float t, float hit, boolean both) {
        float gather = phrase(t, hit - 12, hit - 5, hit - 4, hit + 1);
        float strike = phrase(t, hit - 4, hit, hit + 2, hit + 11);
        upperR.xRot -= 0.60F * gather + 1.18F * strike;
        elbowR.xRot += -0.85F * gather + 0.29F * strike;
        if (both) {
            upperL.xRot -= 0.57F * gather + 1.13F * strike;
            elbowL.xRot += -0.83F * gather + 0.29F * strike;
        }
        twist((both ? 0.16F : 0.42F) * (strike - gather));
        torso.xRot += 0.18F * strike - 0.13F * gather;
        toll(t, hit, both, true);
    }

    private void toll(float t, float hit, boolean left, boolean right) {
        float sweep = phrase(t, hit - 4, hit, hit + 1, hit + 5) - 0.28F * kick(t, hit + 5);
        float clack = 0.36F * kick(t, hit) - 0.22F * kick(t, hit + 3.5F) + 0.09F * kick(t, hit + 7.5F);
        if (left) {
            bellL.zRot -= 0.52F * sweep;
            weightL.zRot += clack;
        }
        if (right) {
            bellR.zRot += 0.55F * sweep;
            weightR.zRot -= clack;
        }
    }
}
