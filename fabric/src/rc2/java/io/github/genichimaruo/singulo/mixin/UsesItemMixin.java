package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.genichimaruo.singulo.item.UsesItem;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ItemStack.class)
abstract class UsesItemMixin {
    @ModifyReturnValue(method = "getMaxStackSize", at = @At("RETURN"))
    private int singulo$singleUsedCatalyst(int original) {
        var stack = (ItemStack) (Object) this;
        return stack.getItem() instanceof UsesItem uses ? uses.maxStackSize(stack, original) : original;
    }
}
