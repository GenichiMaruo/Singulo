package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.genichimaruo.singulo.client.PreviewLighting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Give GuideME's virtual block scenes a vanilla-sized lightmap through their buffer flushes. */
@Pseudo
@Mixin(targets = "guideme.scene.GuidebookLevelRenderer", remap = false)
public abstract class GuidebookLightingMixin {
    @WrapOperation(method = "renderContent", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;runAsFancy(Ljava/lang/Runnable;)V"), require = 0)
    private void singulo$preview(Runnable draw, Operation<Void> original) {
        PreviewLighting.render(() -> original.call(draw));
    }
}
