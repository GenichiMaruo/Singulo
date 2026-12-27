package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.client.SinguloClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class ClientDisconnectMixin {
    // Fabric's network disconnect can fire on Netty just before Minecraft drops queued tasks.
    // Clear the old session directly on the render thread, including GL resources and JEI state.
    @Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;resetData()V",
                    shift = At.Shift.AFTER))
    private void singulo$disconnect(CallbackInfo ci) {
        SinguloClient.disconnect();
    }
}
