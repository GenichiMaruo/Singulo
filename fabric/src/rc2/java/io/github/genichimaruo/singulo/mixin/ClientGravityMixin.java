package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.gravity.GravityEffects;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
abstract class ClientGravityMixin {
    // Apply gravity after the complete local player tick, at the same point as ServerLevel.
    @Inject(method = "tickNonPassenger", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;tick()V", shift = At.Shift.AFTER))
    private void singulo$gravity(Entity entity, CallbackInfo ci) {
        if (entity instanceof LivingEntity living) GravityEffects.onEntityTick(living);
    }
}
