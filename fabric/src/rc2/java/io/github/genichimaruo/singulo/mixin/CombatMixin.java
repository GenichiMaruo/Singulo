package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalFloatRef;
import io.github.genichimaruo.singulo.android.AndroidWeaponModules;
import io.github.genichimaruo.singulo.raid.RaidEvents;
import io.github.genichimaruo.singulo.ruin.BossCombatLog;
import io.github.genichimaruo.singulo.ruin.BossScaling;
import io.github.genichimaruo.singulo.ruin.HorizonWarden;
import io.github.genichimaruo.singulo.ruin.RuinBoss;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LivingEntity.class)
abstract class CombatMixin implements BossCombatLog.DamageSample {
    @Unique private float singulo$dealtDamage;

    @Override
    public void singulo$recordDealtDamage(float amount) {
        singulo$dealtDamage = amount;
    }

    // LivingIncomingDamageEvent runs after the invulnerability, client, death and fire checks.
    // Keep the unscaled amount for the log while vanilla's own locals use the scaled amount.
    @ModifyVariable(method = "hurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;isSleeping()Z"), argsOnly = true)
    private float singulo$incoming(float amount, DamageSource source, float original,
                                    @Share("raw") LocalFloatRef raw) {
        raw.set(amount);
        var victim = (LivingEntity) (Object) this;
        amount = HorizonWarden.onIncomingDamage(victim, source, amount);
        amount = RuinBoss.onIncomingDamage(victim, source, amount);
        amount = AndroidWeaponModules.onIncoming(victim, source, amount);
        return RaidEvents.onIncoming(source, amount);
    }

    @ModifyExpressionValue(method = "getDamageAfterArmorAbsorb", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/damagesource/CombatRules;getDamageAfterAbsorb(Lnet/minecraft/world/entity/LivingEntity;FLnet/minecraft/world/damagesource/DamageSource;FF)F"))
    private float singulo$pierceArmor(float reduced, DamageSource source, float incoming) {
        return AndroidWeaponModules.afterArmor(source, incoming, reduced);
    }

    @ModifyExpressionValue(method = "actuallyHurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;getDamageAfterMagicAbsorb(Lnet/minecraft/world/damagesource/DamageSource;F)F"))
    private float singulo$preserveFraction(float amount) {
        return BossScaling.onDamage((LivingEntity) (Object) this, amount);
    }

    // Both the first hit and the larger follow-up hit during the invulnerability window pass
    // here. Capture vanilla's raw and blocked amounts before knockback, death and totems.
    @WrapOperation(method = "hurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;actuallyHurt(Lnet/minecraft/world/damagesource/DamageSource;F)V"))
    private void singulo$combatLog(LivingEntity victim, DamageSource source, float amount, Operation<Void> hurt,
                                    @Share("raw") LocalFloatRef raw, @Local(ordinal = 2) float blocked) {
        // Fully absorbed hits return before DamageTakenMixin. Restore the outer value when
        // an enchantment or a retaliation recursively damages the same entity.
        float previous = singulo$dealtDamage;
        singulo$dealtDamage = 0;
        try {
            hurt.call(victim, source, amount);
            BossCombatLog.onDamage(victim, source, raw.get(), singulo$dealtDamage, blocked);
        } finally {
            singulo$dealtDamage = previous;
        }
    }
}
