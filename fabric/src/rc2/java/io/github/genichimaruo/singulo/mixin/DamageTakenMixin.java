package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.android.AndroidWeaponModules;
import io.github.genichimaruo.singulo.raid.RaidEvents;
import io.github.genichimaruo.singulo.ruin.BossCombatLog;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Player has its own actuallyHurt implementation. Both store damage after absorption in
 * the original argument slot and return early for a fully absorbed or shielded hit. */
@Mixin({LivingEntity.class, Player.class})
abstract class DamageTakenMixin {
    @Inject(method = "actuallyHurt", at = @At("TAIL"))
    private void singulo$afterDamage(DamageSource source, float damage, CallbackInfo ci) {
        AndroidWeaponModules.onDamaged((LivingEntity) (Object) this, source, damage);
        RaidEvents.onDamaged(source, damage);
        ((BossCombatLog.DamageSample) this).singulo$recordDealtDamage(damage);
    }
}
