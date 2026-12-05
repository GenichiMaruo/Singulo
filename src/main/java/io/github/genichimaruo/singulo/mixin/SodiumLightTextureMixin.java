package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.genichimaruo.singulo.client.NaturalLightmap;
import io.github.genichimaruo.singulo.client.SodiumLightmapShader;
import net.caffeinemc.mods.sodium.client.gl.shader.uniform.GlUniformInt;
import net.caffeinemc.mods.sodium.client.render.chunk.shader.ChunkShaderOptions;
import net.caffeinemc.mods.sodium.client.render.chunk.shader.ShaderBindingContext;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.shader.DefaultShaderInterface", remap = false)
public abstract class SodiumLightTextureMixin {
    @Unique private boolean singulo$usesExpandedLightmap;

    @Inject(method = "<init>(Lnet/caffeinemc/mods/sodium/client/render/chunk/shader/ShaderBindingContext;Lnet/caffeinemc/mods/sodium/client/render/chunk/shader/ChunkShaderOptions;)V",
            at = @At("RETURN"), require = 0)
    private void singulo$checkLightSampler(ShaderBindingContext context, ChunkShaderOptions options, CallbackInfo ci) {
        // Query the linked program once. Resource reloads and distinct terrain programs can select different layouts.
        singulo$usesExpandedLightmap = context.bindUniformOptional(SodiumLightmapShader.HEIGHT_UNIFORM, GlUniformInt::new) != null;
    }

    @ModifyExpressionValue(method = "setupState", at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/util/TextureUtil;getLightTextureId()I"), require = 0)
    private int singulo$selectLightmap(int texture) {
        if (singulo$usesExpandedLightmap) return texture;
        return ((NaturalLightmap) Minecraft.getInstance().gameRenderer.lightTexture()).singulo$naturalTexture(texture);
    }
}
