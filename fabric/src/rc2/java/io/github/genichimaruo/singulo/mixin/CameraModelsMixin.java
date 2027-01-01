package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.client.CameraFeeds;
import net.minecraft.client.resources.model.ModelManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelManager.class)
abstract class CameraModelsMixin {
    @Inject(method = "apply", at = @At("RETURN"))
    private void singulo$reload(CallbackInfo ci) {
        CameraFeeds.modelsChanged();
    }
}
