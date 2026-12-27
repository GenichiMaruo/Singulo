package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.client.SinguloKeys;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
abstract class ClientInputMixin {
    // Cancel at the interaction itself, after vanilla has handled delays and released a previous target.
    @Inject(method = "startAttack", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/phys/HitResult;getType()Lnet/minecraft/world/phys/HitResult$Type;"), cancellable = true)
    private void singulo$startAttack(CallbackInfoReturnable<Boolean> cir) {
        if (SinguloKeys.manipulating(true)) cir.setReturnValue(false);
    }

    @Inject(method = "continueAttack", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/phys/BlockHitResult;getDirection()Lnet/minecraft/core/Direction;"), cancellable = true)
    private void singulo$continueAttack(boolean attacking, CallbackInfo ci) {
        if (attacking && SinguloKeys.manipulating(true)) ci.cancel();
    }

    @Inject(method = "startUseItem", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/InteractionHand;values()[Lnet/minecraft/world/InteractionHand;"), cancellable = true)
    private void singulo$startUse(CallbackInfo ci) {
        if (SinguloKeys.manipulating(false)) ci.cancel();
    }
}
