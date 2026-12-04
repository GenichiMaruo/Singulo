package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.genichimaruo.singulo.client.NaturalLightmap;
import io.github.genichimaruo.singulo.client.SodiumLightmapShader;
import me.jellysquid.mods.sodium.client.gl.shader.GlProgram;
import org.lwjgl.opengl.GL20C;
import me.jellysquid.mods.sodium.client.render.chunk.shader.ChunkShaderOptions;
import me.jellysquid.mods.sodium.client.render.chunk.shader.ShaderBindingContext;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.shader.ChunkShaderInterface", remap = false)
public abstract class SodiumLightTextureMixin {
    @Unique private boolean singulo$usesExpandedLightmap;

    @Inject(method = "<init>(Lme/jellysquid/mods/sodium/client/render/chunk/shader/ShaderBindingContext;Lme/jellysquid/mods/sodium/client/render/chunk/shader/ChunkShaderOptions;)V",
            at = @At("RETURN"), require = 0)
    private void singulo$checkLightSampler(ShaderBindingContext context, ChunkShaderOptions options, CallbackInfo ci) {
        // Query the linked program once. Resource reloads and distinct terrain programs can select different layouts.
        singulo$usesExpandedLightmap = context instanceof GlProgram<?> program
                && GL20C.glGetUniformLocation(program.handle(), SodiumLightmapShader.HEIGHT_UNIFORM) >= 0;
    }

    @ModifyExpressionValue(method = "setupState", at = @At(value = "INVOKE",
            target = "Lme/jellysquid/mods/sodium/client/util/TextureUtil;getLightTextureId()I"), require = 0)
    private int singulo$selectLightmap(int texture) {
        if (singulo$usesExpandedLightmap) return texture;
        Object lightmap = Minecraft.getInstance().gameRenderer.lightTexture();
        return lightmap instanceof NaturalLightmap natural ? natural.singulo$naturalTexture(texture) : texture;
    }
}
