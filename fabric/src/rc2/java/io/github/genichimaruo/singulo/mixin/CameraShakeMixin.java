package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.genichimaruo.singulo.client.SinguloClient;
import io.github.genichimaruo.singulo.platform.client.CameraAngles;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class CameraShakeMixin {
    @Unique private float singulo$roll;

    /** Set the angles before vanilla positions a detached camera or applies the sleeping pose. */
    @WrapOperation(method = "setup", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Camera;setRotation(FF)V", ordinal = 0))
    private void singulo$shake(Camera camera, float yaw, float pitch, Operation<Void> original,
                                @Local(argsOnly = true) float partial) {
        var angles = new CameraAngles(partial, yaw, pitch);
        SinguloClient.shake(angles);
        original.call(camera, angles.getYaw(), angles.getPitch());
        singulo$roll = angles.getRoll();
        singulo$applyRoll(camera, singulo$roll);
    }

    @Inject(method = "setup", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/Camera;setRotation(FF)V", ordinal = 1))
    private void singulo$reverseView(CallbackInfo ci) {
        singulo$applyRoll((Camera) (Object) this, -singulo$roll);
    }

    @Unique
    private static void singulo$applyRoll(Camera camera, float degrees) {
        if (degrees == 0) return;
        var rotation = camera.rotation().rotateZ((float) Math.toRadians(-degrees));
        // Camera's near plane and positional sound use its cached basis vectors.
        camera.getUpVector().set(0, 1, 0).rotate(rotation);
        camera.getLeftVector().set(-1, 0, 0).rotate(rotation);
    }
}
