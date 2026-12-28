package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.genichimaruo.singulo.item.GravityGauntletItem;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ItemInHandRenderer.class)
abstract class GauntletSlotMixin {
    @Unique private int singulo$lastSlot = -1;

    // Fabric suppresses re-equipping on component updates, including a new stack of the same
    // gauntlet in a different slot. In that case NeoForge still lowers the main hand for one tick.
    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;getAttackStrengthScale(F)F"))
    private float singulo$slotChanged(float handTarget, @Local LocalPlayer player) {
        int slot = player.getInventory().selected;
        boolean changed = singulo$lastSlot >= 0 && singulo$lastSlot != slot;
        singulo$lastSlot = slot;
        return changed && player.getMainHandItem().getItem() instanceof GravityGauntletItem ? 0.0F : handTarget;
    }
}
