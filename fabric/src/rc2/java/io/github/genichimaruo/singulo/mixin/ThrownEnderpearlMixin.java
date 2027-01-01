package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.genichimaruo.singulo.ruin.ArenaShield;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ThrownEnderpearl.class)
abstract class ThrownEnderpearlMixin {
    @ModifyExpressionValue(method = "onHit", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/projectile/ThrownEnderpearl;isAllowedToTeleportOwner(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/level/Level;)Z"))
    private boolean singulo$checkArena(boolean allowed) {
        var pearl = (ThrownEnderpearl) (Object) this;
        return allowed && !ArenaShield.denyTeleport(pearl.getOwner(), pearl.position());
    }
}
