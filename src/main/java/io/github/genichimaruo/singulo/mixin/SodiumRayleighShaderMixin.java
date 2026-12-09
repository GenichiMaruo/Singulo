package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.client.SodiumLightmapShader;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.gl.shader.ShaderLoader", remap = false)
public abstract class SodiumRayleighShaderMixin {
    @Unique private static boolean singulo$warnedAboutLightmap;

    @Inject(method = "getShaderSource", at = @At("RETURN"), cancellable = true, require = 0)
    private static void singulo$sampleNoon(ResourceLocation name, CallbackInfoReturnable<String> ci) {
        if (!name.getNamespace().equals("sodium") || !name.getPath().equals("blocks/block_layer_opaque.vsh")) return;
        String original = ci.getReturnValue();
        String patched = SodiumLightmapShader.patch(original);
        if (patched != original) {
            ci.setReturnValue(patched);
        } else if (!singulo$warnedAboutLightmap) {
            singulo$warnedAboutLightmap = true;
            Singulo.LOGGER.warn("Unrecognized Sodium terrain lightmap in {}. Keeping the supplied shader "
                    + "and using natural light for the default terrain renderer.", name);
        }
    }
}
