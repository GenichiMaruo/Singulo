package io.github.genichimaruo.singulo.fabric.mixin;

import io.github.genichimaruo.singulo.item.GravityBootsItem;
import io.github.genichimaruo.singulo.gravity.ZeroGravity;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Match the upstream fall event, not arbitrary damage with a fall-like damage type. */
@Mixin(LivingEntity.class)
public abstract class GravityBootsFallMixin {
    @Inject(method = "causeFallDamage(FFLnet/minecraft/world/damagesource/DamageSource;)Z", at = @At("HEAD"), cancellable = true)
    private void singulo$cancelGravityBootsFall(float distance, float multiplier, DamageSource source,
                                              CallbackInfoReturnable<Boolean> callback) {
        var living = (LivingEntity) (Object) this;
        if (!living.level().isClientSide
                && ZeroGravity.inZone(living.level(), living.getX(), living.getY(), living.getZ())) {
            living.resetFallDistance();
            callback.setReturnValue(false);
        } else if (GravityBootsItem.wearing(living)) callback.setReturnValue(false);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void singulo$updateZeroGravity(CallbackInfo callback) {
        ZeroGravity.update((LivingEntity) (Object) this);
    }
}
