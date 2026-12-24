package io.github.genichimaruo.singulo.ruin.mixin;

import io.github.genichimaruo.singulo.ruin.RuinBoss;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Named GameTest runtime only. Delegate the three disabled hooks to the ordinary boss implementation. */
@Mixin(targets = "io.github.genichimaruo.singulo.ruin.ErgosphereLeviathan", remap = false)
abstract class LeviathanRewardsMixin extends RuinBoss {
    protected LeviathanRewardsMixin(EntityType<? extends RuinBoss> type, Level level) {
        super(type, level, BossEvent.BossBarColor.PURPLE);
    }

    @Shadow abstract boolean defeatedInFinalForm();

    @Unique
    private boolean singulo$ordinaryDefeat() {
        // Only true during the accepted final hit, before the core handles the independent vault.
        return defeatedInFinalForm() && !intruderGuard() && !isMinion();
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void singulo$baseExperience(CallbackInfo ci) {
        xpReward = 2000;
    }

    @Inject(method = "shouldDropLoot", at = @At("HEAD"), cancellable = true)
    private void singulo$enableOrdinaryLoot(CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(singulo$ordinaryDefeat() && super.shouldDropLoot());
    }

    @Inject(method = "dropFromLootTable", at = @At("HEAD"), cancellable = true)
    private void singulo$rollLoot(DamageSource source, boolean recentlyHit, CallbackInfo ci) {
        if (singulo$ordinaryDefeat()) super.dropFromLootTable(source, recentlyHit);
        ci.cancel();
    }

    @Inject(method = "dropExperience", at = @At("HEAD"), cancellable = true)
    private void singulo$shareExperience(Entity killer, CallbackInfo ci) {
        if (singulo$ordinaryDefeat()) super.dropExperience(killer);
        ci.cancel();
    }
}
