package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.client.AndroidModel;
import io.github.genichimaruo.singulo.client.AndroidRenderer;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;

/** Sample actual registered androids and baked joints on both sides of the cuts inside their attacks. */
public final class AndroidAnimationReview {
    public static void verify(Minecraft mc) {
        measure(mc, AndroidRenderer.Variant.BLADE, SinguloEntities.BLADE_ANDROID.get(), BladeAndroid.STATE_CAST, 18);
        measure(mc, AndroidRenderer.Variant.WHIP, SinguloEntities.WHIP_ANDROID.get(), WhipAndroid.STATE_BIND, WhipAndroid.BIND);
        measure(mc, AndroidRenderer.Variant.SABER, SinguloEntities.SABER_ANDROID.get(), SaberAndroid.STATE_WAVE, SaberAndroid.WAVE);
        measure(mc, AndroidRenderer.Variant.AXE, SinguloEntities.AXE_ANDROID.get(), AxeAndroid.STATE_CLEAVE, 9);
        measure(mc, AndroidRenderer.Variant.BIT, SinguloEntities.BIT_ANDROID.get(), BitAndroid.STATE_STAB, BitAndroid.STAB);
        measure(mc, AndroidRenderer.Variant.GUNNER, SinguloEntities.GUNNER_ANDROID.get(), GunnerAndroid.STATE_HOP, 10);
        measure(mc, AndroidRenderer.Variant.KATANA, SinguloEntities.KATANA_ANDROID.get(), KatanaAndroid.STATE_STEP, KatanaAndroid.STEP);
        measure(mc, AndroidRenderer.Variant.SPARK, SinguloEntities.SPARK_ANDROID.get(), SparkAndroid.STATE_PALM, SparkAndroid.PALM);
        var gunner = SinguloEntities.GUNNER_ANDROID.get().create(mc.level);
        gunner.setState(GunnerAndroid.STATE_SHOT);
        Vec3 a = new Vec3(3, 180, 4), b = a.add(.8, .2, -.5);
        gunner.aimAt(a);
        gunner.tick();
        gunner.aimAt(b);
        gunner.tick();
        if (gunner.aim(.5F).distanceTo(a.lerp(b, .5)) > .0001 || gunner.aim(1).distanceTo(b) > .0001)
            throw new AssertionError("Pistol aim did not interpolate to its new world-space target");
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

    private static void measure(Minecraft mc, AndroidRenderer.Variant variant, EntityType<? extends RuinAndroid> type, int state, int length) {
        var subject = type.create(mc.level);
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
