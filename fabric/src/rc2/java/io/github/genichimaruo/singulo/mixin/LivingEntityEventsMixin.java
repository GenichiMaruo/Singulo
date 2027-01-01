package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.genichimaruo.singulo.gravity.ZeroGravity;
import io.github.genichimaruo.singulo.item.AfterglowWingsItem;
import io.github.genichimaruo.singulo.item.GravityBootsItem;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.ruin.ArenaShield;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class LivingEntityEventsMixin {
    @ModifyExpressionValue(method = "createWitherRose", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/GameRules;getBoolean(Lnet/minecraft/world/level/GameRules$Key;)Z"))
    private boolean singulo$permitWitherRose(boolean vanilla, LivingEntity killer) {
        return vanilla && (killer == null || !ShieldTowerBlockEntity.denyGriefing(killer));
    }

    @Inject(method = "causeFallDamage", at = @At("HEAD"), cancellable = true)
    private void singulo$noFallDamage(float distance, float multiplier, DamageSource source,
                                      CallbackInfoReturnable<Boolean> cir) {
        var living = (LivingEntity) (Object) this;
        if (GravityBootsItem.wearing(living) || AfterglowWingsItem.wearing(living) || ZeroGravity.onFall(living)) {
            living.resetFallDistance();
            cir.setReturnValue(false);
        }
    }

    // Check the actual ground-adjusted destination of chorus fruit, before moving the player.
    @Inject(method = "randomTeleport", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/entity/LivingEntity;teleportTo(DDD)V"), cancellable = true)
    private void singulo$chorusFruit(double x, double y, double z, boolean particles,
                                     CallbackInfoReturnable<Boolean> cir, @Local(ordinal = 6) double landingY) {
        if (ArenaShield.denyTeleport((LivingEntity) (Object) this, new Vec3(x, landingY, z))) cir.setReturnValue(false);
    }
}
