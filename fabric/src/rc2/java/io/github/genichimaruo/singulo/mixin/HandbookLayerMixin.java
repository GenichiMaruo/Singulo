package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.platform.client.HandbookLayers;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class HandbookLayerMixin {
    @Inject(method = {"setScreen", "stop"}, at = @At("HEAD"))
    private void singulo$clearHandbook(CallbackInfo ci) {
        HandbookLayers.clear((Minecraft) (Object) this);
    }

    @Inject(method = "resizeDisplay", at = @At("RETURN"))
    private void singulo$resizeBackground(CallbackInfo ci) {
        HandbookLayers.resize((Minecraft) (Object) this);
    }
}
