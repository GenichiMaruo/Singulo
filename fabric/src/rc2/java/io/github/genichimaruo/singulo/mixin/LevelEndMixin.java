package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.genichimaruo.singulo.client.SinguloClient;
import io.github.genichimaruo.singulo.platform.client.event.RenderLevelStageEvent;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Iris composites a shader pack at the end of LevelRenderer.renderLevel. WorldRenderEvents.END runs inside that
 * method, possibly before the composite, so the lens would be painted over. Like NeoForge, wait for it to return.
 */
@Mixin(GameRenderer.class)
abstract class LevelEndMixin {
    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V"))
    private void singulo$afterLevel(LevelRenderer renderer, DeltaTracker ticks, boolean outline, Camera camera,
                                    GameRenderer game, LightTexture light, Matrix4f view, Matrix4f projection,
                                    Operation<Void> original) {
        original.call(renderer, ticks, outline, camera, game, light, view, projection);
        SinguloClient.renderStage(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_LEVEL, new PoseStack(),
                view, projection, camera, renderer.capturedFrustum == null ? renderer.cullingFrustum : renderer.capturedFrustum, ticks));
    }
}
