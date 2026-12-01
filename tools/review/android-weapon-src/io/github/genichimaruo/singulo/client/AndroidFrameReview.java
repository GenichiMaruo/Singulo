package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.AndroidKind;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

/** Check the shared world/portrait contract on the renderer registered for every printable kind. */
@EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
public final class AndroidFrameReview {
    private static RuinAndroid subject;
    private static float expected;
    private static boolean rendered;

    public static void verify(Minecraft mc) {
        boolean oldGui = AndroidRenderer.inGui;
        try (var backing = new ByteBufferBuilder(32768)) {
            var buffers = MultiBufferSource.immediate(backing);
            for (var kind : AndroidKind.values()) {
                verifyLongLivedGesture(mc, kind);
                subject = kind.type().create(mc.level);
                subject.yBodyRot = 35;
                subject.yBodyRotO = -17;
                subject.setXRot(12);
                subject.xRotO = -9;
                // Vanilla supplies the frame fraction in-world and always supplies 1 from InventoryScreen.
                for (boolean portrait : new boolean[]{false, true, false}) {
                    AndroidRenderer.inGui = portrait;
                    expected = portrait ? mc.getTimer().getGameTimeDeltaPartialTick(!mc.level.tickRateManager().isEntityFrozen(subject)) : .375F;
                    rendered = false;
                    mc.getEntityRenderDispatcher().getRenderer(subject).render(subject, 0, portrait ? 1 : expected,
                            new PoseStack(), buffers, LightTexture.FULL_BRIGHT);
                    buffers.endBatch();
                    if (!rendered || subject.yBodyRotO != -17 || subject.xRotO != -9) {
                        throw new AssertionError(kind + " missing draw or leaked portrait orientation");
                    }
                }
            }
        } finally {
            subject = null;
            AndroidRenderer.inGui = oldGui;
        }
    }

    /** At this age both fractions round to the same float age passed into setupAnim. */
    private static void verifyLongLivedGesture(Minecraft mc, AndroidKind kind) {
        var young = kind.type().create(mc.level);
        var old = kind.type().create(mc.level);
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

    @SubscribeEvent
    public static void pose(RenderLivingEvent.Pre<?, ?> event) {
        if (subject == null || event.getEntity() != subject) return;
        rendered = true;
        if (Math.abs(event.getPartialTick() - expected) > .0001F
                || (AndroidRenderer.inGui && (subject.yBodyRotO != subject.yBodyRot || subject.xRotO != subject.getXRot()))) {
            throw new AssertionError(subject.kind() + " expected partial tick " + expected + ", got " + event.getPartialTick()
                    + " (portrait=" + AndroidRenderer.inGui + ")");
        }
    }
}
