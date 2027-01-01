package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.client.SinguloClient;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
abstract class ClientHudMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void singulo$beforeHud(GuiGraphics graphics, DeltaTracker ticks, CallbackInfo ci) {
        SinguloClient.beforeHud(graphics);
    }
}
