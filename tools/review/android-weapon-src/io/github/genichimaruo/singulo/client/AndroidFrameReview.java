package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.AndroidKind;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EntitySpawnReason;

/** Check the shared world/portrait contract on the renderer registered for every printable kind. */
public final class AndroidFrameReview {
    public static void verify(Minecraft mc) {
        boolean oldGui = AndroidRenderer.inGui;
        try {
            for (var kind : AndroidKind.values()) {
                verifyLongLivedGesture(mc, kind);
                var subject = kind.type().create(mc.level, EntitySpawnReason.COMMAND);
                subject.yBodyRot = 35;
                subject.yBodyRotO = -17;
                subject.setXRot(12);
                subject.xRotO = -9;
                var renderer = (AndroidRenderer) mc.getEntityRenderDispatcher().getRenderer(subject);
                var model = renderer.getModel();
                for (boolean portrait : new boolean[]{false, true, false}) {
                    AndroidRenderer.inGui = portrait;
                    float expected = portrait ? mc.getDeltaTracker().getGameTimeDeltaPartialTick(
                            !mc.level.tickRateManager().isEntityFrozen(subject)) : .375F;
                    var state = renderer.createRenderState();
                    renderer.extractRenderState(subject, state, portrait ? 1 : expected);
                    if (state.geometry.stream().allMatch(batch -> batch.vertices().isEmpty())
                            || subject.yBodyRotO != -17 || subject.xRotO != -9
                            || Math.abs(preparedFraction(model) - expected) > .0001F) {
                        throw new AssertionError(kind + " missing extracted draw, wrong fraction or leaked portrait orientation");
                    }
                }
            }
        } finally {
            AndroidRenderer.inGui = oldGui;
        }
    }

    public static void renderShiftWithOneBuffer(Minecraft mc, RuinAndroid subject) {
        var renderer = (AndroidRenderer) mc.getEntityRenderDispatcher().getRenderer(subject);
        try (var backing = new com.mojang.blaze3d.vertex.ByteBufferBuilder(32768)) {
            var buffers = net.minecraft.client.renderer.MultiBufferSource.immediate(backing);
            ModelSubmissions.capture(() -> renderer.render(subject, 0, .5F, new com.mojang.blaze3d.vertex.PoseStack(),
                    buffers, net.minecraft.util.LightCoordsUtil.FULL_BRIGHT));
            buffers.endBatch();
        }
    }

    private static float preparedFraction(AndroidModel model) {
        try {
            var field = AndroidModel.class.getDeclaredField("preparedPartialTick");
            field.setAccessible(true);
            return field.getFloat(model);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Unable to read the fraction used by model extraction", e);
        }
    }

    /** At this age both fractions round to the same float age passed into setupAnim. */
    private static void verifyLongLivedGesture(Minecraft mc, AndroidKind kind) {
        var young = kind.type().create(mc.level, EntitySpawnReason.COMMAND);
        var old = kind.type().create(mc.level, EntitySpawnReason.COMMAND);
        old.tickCount = 1 << 24;
        for (var android : new RuinAndroid[]{young, old}) {
            android.gesture(RuinAndroid.GESTURE_WAVE, null);
            android.tickCount += 8;
        }
        var model = ((AndroidRenderer) mc.getEntityRenderDispatcher().getRenderer(young)).getModel();
        float first = 0;
        for (float fraction : new float[]{.2F, .8F}) {
            float reference = wave(model, young, fraction);
            if (Math.abs(reference - wave(model, old, fraction)) > .0001F || fraction > .2F && Math.abs(first - reference) < .005F) {
                throw new AssertionError(kind + " lost the gesture fraction at age " + old.tickCount);
            }
            first = reference;
        }
    }

    private static float wave(AndroidModel model, RuinAndroid android, float fraction) {
        model.prepareMobModel(android, 0, 0, fraction);
        model.setupAnim(android, 0, 0, android.tickCount + fraction, 0, 0);
        return model.armL.zRot;
    }

}
