package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.genichimaruo.singulo.client.PreviewLighting;
import java.util.Collection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.At;

/** Give GuideME's virtual block scenes a vanilla-sized lightmap through their buffer flushes. */
@Pseudo
@Mixin(targets = "guideme.scene.GuidebookLevelRenderer", remap = false)
public abstract class GuidebookLightingMixin {
    // The standalone scene can drain its remaining buffers after renderContent returns.
    @WrapMethod(
            method = "render(Lguideme/scene/level/GuidebookLevel;Lguideme/scene/CameraSettings;Ljava/util/Collection;Lguideme/color/LightDarkMode;)V",
            remap = false, require = 0)
    private void singulo$scenePreview(@Coerce Object level, @Coerce Object camera, Collection<?> annotations,
            @Coerce Object colorMode, Operation<Void> original) {
        PreviewLighting.render(() -> original.call(level, camera, annotations, colorMode));
    }

    // Other callers, including scene export, can invoke renderContent directly.
    @WrapOperation(method = "renderContent", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;runAsFancy(Ljava/lang/Runnable;)V"), require = 0)
    private void singulo$preview(Runnable draw, Operation<Void> original) {
        PreviewLighting.render(() -> original.call(draw));
    }
}
