package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.client.GravitationalLensing;
import net.minecraft.client.renderer.ShaderInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ShaderInstance.class)
abstract class LegacyTerrainShaderAlphaMixin {
    // Vanilla resets the separate alpha factors when binding the terrain shader.
    // Restore them only during the Singulo capture; do not inject into the
    // chunk renderer that Embeddium replaces.
    @Inject(method = "apply", at = @At("RETURN"), require = 0)
    private void singulo$preserveTerrainAlpha(CallbackInfo ci) {
        GravitationalLensing.preserveCapturedTerrainAlpha();
    }
}
