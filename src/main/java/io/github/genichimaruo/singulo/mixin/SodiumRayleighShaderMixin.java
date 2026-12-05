package io.github.genichimaruo.singulo.mixin;

import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.gl.shader.ShaderLoader", remap = false)
public abstract class SodiumRayleighShaderMixin {
    @Unique private static boolean singulo$warnedAboutLightmap;

    @Inject(method = "getShaderSource", at = @At("RETURN"), cancellable = true)
    private static void singulo$sampleNoon(Identifier name, CallbackInfoReturnable<String> ci) {
        if (!name.getNamespace().equals("sodium") || !name.getPath().equals("blocks/block_layer_opaque.vsh")) return;
        String original = ci.getReturnValue();
        String patched = io.github.genichimaruo.singulo.client.SodiumLightmapShader.patch(original);
        if (!patched.equals(original)) {
            ci.setReturnValue(patched);
        } else if (!singulo$warnedAboutLightmap) {
            singulo$warnedAboutLightmap = true;
            io.github.genichimaruo.singulo.Singulo.LOGGER.warn("Unknown Sodium terrain shader layout; preserving the native lightmap");
        }
    }
}
