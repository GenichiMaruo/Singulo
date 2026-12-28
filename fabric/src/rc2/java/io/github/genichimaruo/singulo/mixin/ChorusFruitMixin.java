package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import io.github.genichimaruo.singulo.ruin.ArenaShield;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ChorusFruitItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChorusFruitItem.class)
abstract class ChorusFruitMixin {
    // RC2 cancels the fruit's entire search on a forbidden destination. A false
    // randomTeleport result alone would reroll the target and apply a cooldown.
    @Inject(method = "finishUsingItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;randomTeleport(DDDZ)Z"), cancellable = true)
    private void singulo$checkArena(ItemStack original, Level level, LivingEntity user,
                                    CallbackInfoReturnable<ItemStack> cir, @Local(ordinal = 1) ItemStack remaining,
                                    @Local(ordinal = 0) double x, @Local(ordinal = 1) double y, @Local(ordinal = 2) double z) {
        if (ArenaShield.denyTeleport(user, new Vec3(x, y, z))) cir.setReturnValue(remaining);
    }
}
