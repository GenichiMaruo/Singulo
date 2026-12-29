package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import io.github.genichimaruo.singulo.client.GravitationalLensing;
import io.github.genichimaruo.singulo.client.StaffTipTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class StaffHandProjectionMixin {
    @Shadow @Final private Projection hudProjection;
    /** 揺れを掛け終えた投影行列を、GPU へ送る所で覚える（カメラの状態には揺れが残らない）。 */
    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;"))
    private GpuBufferSlice singulo$levelProjection(ProjectionMatrixBuffer buffer, Matrix4f projection, Operation<GpuBufferSlice> original) {
        GravitationalLensing.beginLevel(projection);
        return original.call(buffer, projection);
    }

    @Inject(method="renderItemInHand",at=@At("HEAD"))
    private void singulo$beginHands(CameraRenderState camera, float tick, Matrix4fc view, CallbackInfo ci) {
        StaffTipTracker.beginHands(hudProjection.getMatrix(new Matrix4f()));
    }
    @Inject(method="renderItemInHand",at=@At("RETURN"))
    private void singulo$endHands(CameraRenderState camera, float tick, Matrix4fc view, CallbackInfo ci) {
        StaffTipTracker.endHands();
    }
}
