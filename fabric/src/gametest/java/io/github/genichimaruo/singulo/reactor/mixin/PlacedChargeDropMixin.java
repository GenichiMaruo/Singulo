package io.github.genichimaruo.singulo.reactor.mixin;

import io.github.genichimaruo.singulo.reactor.PlacedChargeTerrain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerLevel.class)
abstract class PlacedChargeDropMixin {
    @Inject(method = "addFreshEntity", at = @At("HEAD"), cancellable = true)
    private void singulo$suppressPlacedChargeDrop(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (PlacedChargeTerrain.suppressDrop((ServerLevel)(Object)this, entity)) cir.setReturnValue(false);
    }
}
