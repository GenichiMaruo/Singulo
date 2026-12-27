package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.wormhole.UnstableMouthItem;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntity.class)
abstract class UnstableMouthMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void singulo$expireMouth(CallbackInfo ci) {
        var drop = (ItemEntity) (Object) this;
        var stack = drop.getItem();
        if (stack.getItem() instanceof UnstableMouthItem mouth && mouth.onEntityItemUpdate(stack, drop)) ci.cancel();
    }
}
