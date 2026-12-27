package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.SmallFireball;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A shot can travel between shielded and unshielded areas (including through a wormhole).
 * The owner controls ignition and direct edits. The shot controls explosion damage.
 */
public final class ProjectileProtectionMixins {
    private ProjectileProtectionMixins() {}

    @Mixin(Projectile.class)
    static abstract class Edit {
        @ModifyReturnValue(method = "mayInteract", at = @At("RETURN"))
        private boolean singulo$permitEdit(boolean vanilla) {
            if (!vanilla) return false;
            var owner = ((Projectile) (Object) this).getOwner();
            return owner == null || owner instanceof Player || !ShieldTowerBlockEntity.denyGriefing(owner);
        }
    }

    @Mixin(SmallFireball.class)
    static abstract class Small {
        @ModifyExpressionValue(method = "onHitBlock", at = @At(value = "INVOKE",
                target = "Lnet/minecraft/world/level/GameRules;getBoolean(Lnet/minecraft/world/level/GameRules$Key;)Z"))
        private boolean singulo$permitIgnition(boolean vanilla) {
            var owner = ((SmallFireball) (Object) this).getOwner();
            return vanilla && (owner == null || !ShieldTowerBlockEntity.denyGriefing(owner));
        }
    }

    @Mixin(LargeFireball.class)
    static abstract class Large {
        @ModifyExpressionValue(method = "onHit", at = @At(value = "INVOKE",
                target = "Lnet/minecraft/world/level/GameRules;getBoolean(Lnet/minecraft/world/level/GameRules$Key;)Z"))
        private boolean singulo$permitIgnition(boolean vanilla) {
            var owner = ((LargeFireball) (Object) this).getOwner();
            return vanilla && (owner == null || !ShieldTowerBlockEntity.denyGriefing(owner));
        }
    }
}
