package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.genichimaruo.singulo.wormhole.WormholeTransit;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Forge 47 has no cancellable general entity pre-tick event. */
@Mixin(ServerLevel.class)
public abstract class WormholeProjectileTickMixin {
    @WrapOperation(method = "tickNonPassenger", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;tick()V"))
    private void singulo$projectilePassage(Entity entity, Operation<Void> original) {
        // Preserve other mods' wrappers on ordinary ticks; leave the outer profiler balanced on transit.
        if (!WormholeTransit.onProjectileTick(entity)) original.call(entity);
    }
}
