package io.github.genichimaruo.singulo.android;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.client.AndroidModel;
import io.github.genichimaruo.singulo.client.AndroidRenderer;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;

/** Sample actual registered androids and baked joints on both sides of the cuts inside their attacks. */
public final class AndroidAnimationReview {
    public static void verify(Minecraft mc) {
        io.github.genichimaruo.singulo.client.AndroidFrameReview.verify(mc);
        measure(mc, AndroidRenderer.Variant.BLADE, SinguloEntities.BLADE_ANDROID.get(), BladeAndroid.STATE_CAST, 18);
        measure(mc, AndroidRenderer.Variant.WHIP, SinguloEntities.WHIP_ANDROID.get(), WhipAndroid.STATE_BIND, WhipAndroid.BIND);
        measure(mc, AndroidRenderer.Variant.SABER, SinguloEntities.SABER_ANDROID.get(), SaberAndroid.STATE_WAVE, SaberAndroid.WAVE);
        measure(mc, AndroidRenderer.Variant.AXE, SinguloEntities.AXE_ANDROID.get(), AxeAndroid.STATE_CLEAVE, 9);
        measure(mc, AndroidRenderer.Variant.BIT, SinguloEntities.BIT_ANDROID.get(), BitAndroid.STATE_STAB, BitAndroid.STAB);
        measure(mc, AndroidRenderer.Variant.GUNNER, SinguloEntities.GUNNER_ANDROID.get(), GunnerAndroid.STATE_HOP, 10);
        measure(mc, AndroidRenderer.Variant.KATANA, SinguloEntities.KATANA_ANDROID.get(), KatanaAndroid.STATE_STEP, KatanaAndroid.STEP);
        measure(mc, AndroidRenderer.Variant.SPARK, SinguloEntities.SPARK_ANDROID.get(), SparkAndroid.STATE_PALM, SparkAndroid.PALM);
        // The two handoffs inside Three Forms do not change the entity's state.
        measure(mc, AndroidRenderer.Variant.SHIFT, SinguloEntities.SHIFT_ANDROID.get(), ShiftAndroid.STATE_SANPEN, ShiftAndroid.SANPEN);
        measure(mc, AndroidRenderer.Variant.SHIFT, SinguloEntities.SHIFT_ANDROID.get(), ShiftAndroid.STATE_PLAY, ShiftAndroid.PLAY);
        measure(mc, AndroidRenderer.Variant.SCYTHE, SinguloEntities.SCYTHE_ANDROID.get(), ScytheAndroid.STATE_HOOK, ScytheAndroid.HOOK);
        measure(mc, AndroidRenderer.Variant.SCYTHE, SinguloEntities.SCYTHE_ANDROID.get(), ScytheAndroid.STATE_TOTALITY, ScytheAndroid.TOTALITY);
        measure(mc, AndroidRenderer.Variant.SCYTHE, SinguloEntities.SCYTHE_ANDROID.get(), ScytheAndroid.STATE_TOTALITY_CUT, ScytheAndroid.CUT);
        measure(mc, AndroidRenderer.Variant.SCYTHE, SinguloEntities.SCYTHE_ANDROID.get(), ScytheAndroid.STATE_RISE, ScytheAndroid.RISE);
        measure(mc, AndroidRenderer.Variant.SCYTHE, SinguloEntities.SCYTHE_ANDROID.get(), ScytheAndroid.STATE_RINGS, ScytheAndroid.RINGS);
        measure(mc, AndroidRenderer.Variant.SCYTHE, SinguloEntities.SCYTHE_ANDROID.get(), ScytheAndroid.STATE_GRAND, ScytheAndroid.GRAND);
        verifyScytheStow(mc);
        checkLidsAndFlight(mc);
        renderShiftWithOneBuffer(mc);
        var gunner = SinguloEntities.GUNNER_ANDROID.get().create(mc.level);
        gunner.setState(GunnerAndroid.STATE_SHOT);
        Vec3 a = new Vec3(3, 180, 4), b = a.add(.8, .2, -.5);
        gunner.aimAt(a);
        gunner.tick();
        gunner.aimAt(b);
        gunner.tick();
        if (gunner.aim(.5F).distanceTo(a.lerp(b, .5)) > .0001 || gunner.aim(1).distanceTo(b) > .0001)
            throw new AssertionError("Pistol aim did not interpolate to its new world-space target");
        verifyRailTracking(mc);
        verifyBitTurning(mc);
        gunner.setState(RuinAndroid.STATE_FLOAT_REST);
        for (int tick = 0; tick < 15; tick++) {
            gunner.tickCount++;
            gunner.tick();
        }
        float reclined = gunner.bodyPitch(1);
        gunner.setState(RuinAndroid.STATE_IDLE);
        for (int tick = 0; tick < 11; tick++) {
            gunner.tickCount++;
            gunner.tick();
            if (tick == 0 && (reclined < 80 || Math.abs(gunner.bodyPitch(0) - reclined) > .001F || gunner.bodyPitch(1) < 78))
                throw new AssertionError("Android snapped upright after floating rest");
        }
        if (Math.abs(gunner.bodyPitch(1)) > .001F) throw new AssertionError("Android did not finish standing up");
    }

    /** 眠る前に大鎌をしまい、腕を下ろしてから眠る。途中で起きても、出し入れのどの tick でも姿勢が飛ばない。 */
    public static void verifyScytheStow(Minecraft mc) {
        var scythe = SinguloEntities.SCYTHE_ANDROID.get().create(mc.level);
        scythe.setNoGravity(true);
        scythe.setSilent(true);
        var model = new AndroidModel(AndroidModel.createLayer(AndroidRenderer.Variant.SCYTHE).bakeRoot());
        ModelPart[] parts = model.root().getAllParts().toArray(ModelPart[]::new);
        float[] channels = new float[parts.length * 6];
        float worst = 0, held = 0;
        for (int tick = 1; tick <= 160; tick++) {
            if (tick == 20) scythe.setNapping(true);
            if (tick == 70) scythe.setNapping(false);
            if (tick == 110) scythe.setNapping(true);
            if (tick == 120) scythe.setNapping(false);          // しまう途中で起きる
            if (tick > 1) {
                model.setupAnim(scythe, 0, 0, scythe.tickCount + .999F, 7, -5);
                save(parts, channels);
            }
            scythe.tickCount++;
            scythe.tick();
            model.setupAnim(scythe, 0, 0, scythe.tickCount + .001F, 7, -5);
            if (tick > 1) worst = Math.max(worst, difference(parts, channels));
            float arm = raised(model);
            if (tick == 19) held = arm;
            if (tick == 69 && (scythe.scytheOut(1) != 0 || !scythe.dozing() || arm < held + .5F))
                throw new AssertionError("Scythe android fell asleep with its arm raised: " + held + " -> " + arm);
            if ((tick == 100 || tick == 160) && (scythe.scytheOut(1) != 1 || Math.abs(arm - held) > .1F))
                throw new AssertionError("Scythe android did not take its scythe back at tick " + tick + ": " + held + " -> " + arm);
        }
        if (worst > .05F) throw new AssertionError("Scythe android snaps while stowing its scythe: " + worst);
        Singulo.LOGGER.info("ANDROID_ANIMATION scythe stow: arm {} held, maximum joint change across a tick boundary = {}", held, worst);
    }

    /** 右腕のひじの曲がり（0 で伸ばして下ろし、負に大きいほど上げている）。 */
    private static float raised(AndroidModel model) {
        var arm = model.root().getChild("hips").getChild("torso").getChild("arm_r");
        return arm.xRot + arm.getChild("forearm_r").xRot;
    }

    private static void verifyBitTurning(Minecraft mc) {
        var bit = new BitAndroid(SinguloEntities.BIT_ANDROID.get(), mc.level) {
            int activeBit = -1;
            float attackTime;
            @Override public int slashBit() { return activeBit; }
            @Override public float slashTime(float partialTick) { return attackTime; }
            @Override public Vec3 slashAim() { return new Vec3(0, .4, 6); }
        };
        bit.setNoGravity(true);
        bit.tick();
        bit.setYRot(90);
        bit.setYBodyRot(90);
        bit.setYHeadRot(90);
        bit.tick();
        Vec3 start = bit.bitDirection(0, 0), mid = bit.bitDirection(0, .5F), end = bit.bitDirection(0, 1);
        if (start.distanceTo(end) < .03 || mid.distanceTo(start) < .01 || Math.abs(mid.dot(start) - mid.dot(end)) > .001)
            throw new AssertionError("The bit only rotated on a game tick");
        bit.activeBit = 0;
        Vec3 last = mid;
        for (int frame = 0; frame <= 8 * BitAndroid.SLASH_DURATION; frame++) {
            bit.attackTime = frame / 8F;
            Vec3 dir = bit.bitDirection(0, .5F);
            if (dir.distanceTo(last) > .30 || Math.abs(dir.lengthSqr() - 1) > .001)
                throw new AssertionError("Bit snapped when changing course at attack time " + bit.attackTime);
            last = dir;
        }
        if (last.distanceTo(mid) > .001) throw new AssertionError("The returning bit did not line up with its formation");
    }

    private static void verifyRailTracking(Minecraft mc) {
        var gunner = SinguloEntities.GUNNER_ANDROID.get().create(mc.level);
        var target = EntityType.ARMOR_STAND.create(mc.level);
        gunner.setNoGravity(true);
        gunner.setPos(.85, 240, 0);
        gunner.setState(GunnerAndroid.STATE_RAIL_CHARGE);
        target.setPos(2, 240, 10);
        gunner.aimRail(target);
        Vec3 oldMuzzle = gunner.railFrom(), oldEnd = gunner.railTo();
        gunner.tick();
        // Cross a block boundary as the target changes height: both samples must be in world coordinates.
        gunner.setPos(1.15, 240, 0);
        target.setPos(-2, 244, 10);
        gunner.aimRail(target);
        Vec3 newMuzzle = gunner.railFrom(), newEnd = gunner.railTo();
        gunner.tick();
        if (oldEnd.distanceTo(newEnd) < 1 || oldMuzzle.distanceTo(newMuzzle) < .1)
            throw new AssertionError("Rail tracking test did not move the muzzle and target");
        for (float time : new float[]{0, .25F, .75F, 1}) {
            if (gunner.railFrom(time).distanceTo(oldMuzzle.lerp(newMuzzle, time)) > .0001
                    || gunner.railTo(time).distanceTo(oldEnd.lerp(newEnd, time)) > .0001)
                throw new AssertionError("Rail tracking skipped its intermediate aim at " + time);
        }
        gunner.tickCount = gunner.railCharge() - GunnerAndroid.RAIL_LOCK;
        if (gunner.railTo(0).distanceTo(newEnd) > .0001 || gunner.railFrom(0).distanceTo(newMuzzle) > .0001)
            throw new AssertionError("Rail lock moved off the authoritative line");
        gunner.setState(GunnerAndroid.STATE_RAIL_FIRE);
        if (gunner.railTo(.25F).distanceTo(newEnd) > .0001)
            throw new AssertionError("The rail shot did not follow the locked line");
    }

    private static void checkLidsAndFlight(Minecraft mc) {
        var android = SinguloEntities.BLADE_ANDROID.get().create(mc.level);
        int id = android.getId(), period = 70 + Math.floorMod(id * 37, 50);
        android.tickCount = period + Math.floorMod(-id * 13, period);
        if (android.eyelidClosure(0) != 0 || android.eyelidClosure(1) != 1
                || android.eyelidClosure(.25F) >= android.eyelidClosure(.75F))
            throw new AssertionError("Blink did not close between frames");
        android.tickCount += 3;
        if (android.eyelidClosure(.25F) <= android.eyelidClosure(.75F) || android.eyelidClosure(1) != 0)
            throw new AssertionError("Blink did not open between frames");
        android.tickCount += 5;
        android.moveTo(0, 240, 0, 0, 0);
        android.setNoGravity(true);
        android.setNapping(true);
        android.tick();
        if (android.eyelidClosure(.25F) >= android.eyelidClosure(.75F))
            throw new AssertionError("Sleeping eyelids skipped the closing motion");
        Vec3 first = android.flightStep(1);
        android.setOldPosAndRot();
        android.setPos(android.position().add(.2, .04, -.1));
        android.tick();
        Vec3 second = android.flightStep(1);
        if (second.distanceTo(first) < .1 || android.flightStep(.5F).distanceTo(first.lerp(second, .5)) > .0001)
            throw new AssertionError("Exhaust skipped the change in flight speed");
    }

    /** A shared builder is closed as soon as a new material starts. Drawing another tail plate with it used to crash. */
    private static void renderShiftWithOneBuffer(Minecraft mc) {
        var subject = SinguloEntities.SHIFT_ANDROID.get().create(mc.level);
        var renderer = mc.getEntityRenderDispatcher().getRenderer(subject);
        var backing = new BufferBuilder(32768);
        try {
            var buffers = MultiBufferSource.immediate(backing);
            renderer.render(subject, 0, .5F, new PoseStack(), buffers, LightTexture.FULL_BRIGHT);
            buffers.endBatch();
        } finally {
            backing.clear();
        }
    }

    private static void measure(Minecraft mc, AndroidRenderer.Variant variant, EntityType<? extends RuinAndroid> type, int state, int length) {
        var subject = type.create(mc.level);
        // The axe changes its idle grip on an entity-ID-dependent clock. Keep the sampled cleave in one grip.
        if (variant == AndroidRenderer.Variant.AXE) subject.setId(1);
        subject.setState(state);
        var model = new AndroidModel(AndroidModel.createLayer(variant).bakeRoot());
        ModelPart[] parts = model.root().getAllParts().toArray(ModelPart[]::new);
        float[] channels = new float[parts.length * 6];
        float worst = 0;
        for (int t = 1; t < length; t++) {
            pose(model, subject, t - .001F);
            save(parts, channels);
            pose(model, subject, t + .001F);
            worst = Math.max(worst, difference(parts, channels));
        }
        if (worst > .025F) throw new AssertionError(variant + " snaps across a tick in move " + state + ": " + worst);
        for (int fps : new int[]{15, 30, 60, 144}) {
            var replay = new AndroidModel(AndroidModel.createLayer(variant).bakeRoot());
            ModelPart[] comparison = replay.root().getAllParts().toArray(ModelPart[]::new);
            float sample = Math.min(5.625F, length - .375F);
            for (int frame = 0; frame * 20F / fps < sample; frame++) pose(replay, subject, frame * 20F / fps);
            pose(model, subject, sample);
            save(parts, channels);
            pose(replay, subject, sample);
            if (difference(comparison, channels) > .0001F) throw new AssertionError(variant + " depends on FPS=" + fps);
            pose(replay, subject, sample);
            if (difference(comparison, channels) > .0001F) throw new AssertionError(variant + " changes while paused");
        }
        Singulo.LOGGER.info("ANDROID_ANIMATION {} maximum joint change across a tick boundary = {}", variant, worst);
    }

    private static void pose(AndroidModel model, RuinAndroid subject, float t) {
        subject.tickCount = (int) t;
        model.setupAnim(subject, t * .75F, .2F, t, 7, -5);
    }

    private static void save(ModelPart[] parts, float[] out) {
        int i = 0;
        for (var p : parts) {
            out[i++] = p.x; out[i++] = p.y; out[i++] = p.z;
            out[i++] = p.xRot; out[i++] = p.yRot; out[i++] = p.zRot;
        }
    }

    private static float difference(ModelPart[] parts, float[] reference) {
        float worst = 0;
        int i = 0;
        for (var part : parts) {
            for (float p : new float[]{part.x, part.y, part.z}) worst = Math.max(worst, Math.abs(p - reference[i++]));
            for (float a : new float[]{part.xRot, part.yRot, part.zRot})
                worst = Math.max(worst, Math.abs(Mth.wrapDegrees((a - reference[i++]) * Mth.RAD_TO_DEG)) * Mth.DEG_TO_RAD);
        }
        return worst;
    }
}
