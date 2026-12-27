package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.platform.ContainerItems;
import net.minecraft.core.Direction;
import net.minecraft.world.inventory.ShulkerBoxSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

final class ContainerItemMixins {
    @Mixin(ShulkerBoxSlot.class)
    static abstract class Slot {
        @Inject(method = "mayPlace", at = @At("HEAD"), cancellable = true)
        private void singulo$checkStack(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
            if (ContainerItems.packed(stack)) cir.setReturnValue(false);
        }
    }

    @Mixin(ShulkerBoxBlockEntity.class)
    static abstract class Hopper {
        @Inject(method = "canPlaceItemThroughFace", at = @At("HEAD"), cancellable = true)
        private void singulo$checkStack(int slot, ItemStack stack, Direction face, CallbackInfoReturnable<Boolean> cir) {
            if (ContainerItems.packed(stack)) cir.setReturnValue(false);
        }
    }

    @Mixin(BundleContents.Mutable.class)
    static abstract class Bundle {
        @Inject(method = "tryInsert", at = @At("HEAD"), cancellable = true)
        private void singulo$checkStack(ItemStack stack, CallbackInfoReturnable<Integer> cir) {
            if (ContainerItems.packed(stack)) cir.setReturnValue(0);
        }
    }
}
