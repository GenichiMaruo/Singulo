package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.framegraph.FramePass;
import io.github.genichimaruo.singulo.client.JetCloudOrdering;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class JetCloudOrderingMixin implements JetCloudOrdering {
    @Shadow @Final private LevelTargetBundle targets;
    @Shadow @Final private LevelRenderState levelRenderState;
    @Shadow private ClientLevel level;
    @Unique private Runnable singulo$earlyCloudDraw;

    @Inject(method = "renderLevel", at = @At("HEAD"), require = 0)
    private void singulo$beginCloudFrame(CallbackInfo ci) {
        singulo$earlyCloudDraw = null;
        JetCloudOrdering.beginCloudFrame();
    }

    @Inject(method = "renderLevel", at = @At("RETURN"), require = 0)
    private void singulo$clearCloudDraw(CallbackInfo ci) {
        singulo$earlyCloudDraw = null;
    }

    @WrapOperation(method = "addCloudsPass(Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;Lnet/minecraft/client/CloudStatus;Lnet/minecraft/world/phys/Vec3;JFIFILorg/joml/Matrix4fc;)V",
            at = @At(value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/framegraph/FramePass;executes(Ljava/lang/Runnable;)V"), require = 0)
    private void singulo$queueEarlyCloudDraw(FramePass pass, Runnable draw, Operation<Void> original) {
        if (level == null || levelRenderState.customCloudsRenderer != null) {
            original.call(pass, draw);
            return;
        }
        // Setup precedes graph execution. Keep the normal graph dependency on the main target
        // and execute this same callback exactly once, either in main or at its usual cloud pass.
        var cloudDraw = new JetCloudOrdering.DrawOnce(() -> {
            var target = targets.clouds == null ? net.minecraft.client.Minecraft.getInstance().getMainRenderTarget() : targets.clouds.get();
            JetCloudOrdering.drawCloudPass(target, draw);
        });
        if (level.dimension() == Level.OVERWORLD) singulo$earlyCloudDraw = cloudDraw;
        original.call(pass, cloudDraw);
    }

    @Override
    public void singulo$drawCloudsBeforeJet() {
        var draw = singulo$earlyCloudDraw;
        singulo$earlyCloudDraw = null;
        if (draw == null) return;
        // Fabulous sends clouds to their own target, which is composited over glow that left no depth. Draw into main instead:
        // without a cloud target vanilla falls back to main, and the unused cloud target stays empty this frame.
        var separate = targets.clouds;
        targets.clouds = null;
        try {
            draw.run();
        } finally {
            targets.clouds = separate;
        }
    }
}
