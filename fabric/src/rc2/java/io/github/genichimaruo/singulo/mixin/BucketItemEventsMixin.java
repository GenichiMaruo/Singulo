package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.genichimaruo.singulo.machine.ShieldPermits;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BucketItem.class)
abstract class BucketItemEventsMixin {
    @WrapOperation(method = "use", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;mayInteract(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;)Z"))
    private boolean singulo$permitPickup(Level level, Player actor, BlockPos pos, Operation<Boolean> mayInteract) {
        return mayInteract.call(level, actor, pos) && !ShieldPermits.deny(level, pos, actor);
    }

    @Inject(method = "emptyContents", at = @At("HEAD"), cancellable = true)
    private void singulo$permitEmpty(Player actor, Level level, BlockPos pos, BlockHitResult hit,
                                     CallbackInfoReturnable<Boolean> cir) {
        if (actor != null && ShieldPermits.deny(level, pos, actor)) cir.setReturnValue(false);
    }
}
