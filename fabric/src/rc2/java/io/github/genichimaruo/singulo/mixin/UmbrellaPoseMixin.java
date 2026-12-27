package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.client.UmbrellaArmPose;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
abstract class UmbrellaPoseMixin {
    @Inject(method = "poseRightArm", at = @At("TAIL"))
    private void singulo$right(LivingEntity entity, CallbackInfo ci) {
        UmbrellaArmPose.apply((HumanoidModel<?>) (Object) this, entity, HumanoidArm.RIGHT);
    }

    @Inject(method = "poseLeftArm", at = @At("TAIL"))
    private void singulo$left(LivingEntity entity, CallbackInfo ci) {
        UmbrellaArmPose.apply((HumanoidModel<?>) (Object) this, entity, HumanoidArm.LEFT);
    }
}
