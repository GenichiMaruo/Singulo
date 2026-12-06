package io.github.genichimaruo.singulo.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.genichimaruo.singulo.client.JetCloudOrdering;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class JetCloudOrderingMixin {
    @Shadow private PostChain transparencyChain;
    @Unique private boolean singulo$preparedJetClouds;
    @Unique private boolean singulo$normalCloudHookSeen;

    @Inject(method = "renderLevel", require = 0, at = @At("HEAD"))
    private void singulo$resetJetClouds(PoseStack pose, float partialTick, long finishTime, boolean renderOutline,
                                      Camera camera, GameRenderer gameRenderer, LightTexture light, Matrix4f projection, CallbackInfo ci) {
        singulo$preparedJetClouds = false;
    }

    @WrapOperation(method = "renderLevel", require = 0, at = @At(value = "INVOKE", target =
            "Lnet/minecraftforge/client/ForgeHooksClient;dispatchRenderStage(Lnet/minecraftforge/client/event/RenderLevelStageEvent$Stage;Lnet/minecraft/client/renderer/LevelRenderer;Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;ILnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/culling/Frustum;)V", remap = false))
    private void singulo$cloudsBeforeJet(RenderLevelStageEvent.Stage stage, LevelRenderer renderer, PoseStack pose,
                                        Matrix4f projection, int ticks, Camera camera, Frustum frustum, Operation<Void> original,
                                        @Local(argsOnly = true) float partialTick) {
        if (stage == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES && transparencyChain == null && singulo$normalCloudHookSeen) {
            singulo$preparedJetClouds = JetCloudOrdering.prepare(renderer, pose, projection, camera, partialTick);
        }
        original.call(stage, renderer, pose, projection, ticks, camera, frustum);
    }

    @WrapOperation(method = "renderLevel", require = 0, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/LevelRenderer;renderClouds(Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;FDDD)V"))
    private void singulo$skipPreparedClouds(LevelRenderer renderer, PoseStack pose, Matrix4f projection, float partialTick,
                                            double x, double y, double z, Operation<Void> original) {
        // Establish that we actually own the late call before ever moving its draw.
        // If a renderer replacement removes that hook, leave clouds entirely to it.
        if (transparencyChain == null) singulo$normalCloudHookSeen = true;
        if (!singulo$preparedJetClouds) original.call(renderer, pose, projection, partialTick, x, y, z);
    }
}
