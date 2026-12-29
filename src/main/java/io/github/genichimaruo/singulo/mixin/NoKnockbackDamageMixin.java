package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import io.github.genichimaruo.singulo.registry.SinguloDamageTypes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 1.20.1 には「押さないダメージ」のタグがないので、同じ名前のタグをここで効かせる。 */
@Mixin(LivingEntity.class)
abstract class NoKnockbackDamageMixin {
    @WrapWithCondition(method = "hurt", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;knockback(DDD)V"))
    private boolean singulo$holdFooting(LivingEntity target, double strength, double x, double z, DamageSource source, float amount) {
        return !source.is(SinguloDamageTypes.NO_KNOCKBACK);
    }
}
