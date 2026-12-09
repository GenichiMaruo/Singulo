package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import io.github.genichimaruo.singulo.client.RayleighLighting;
import net.minecraft.client.renderer.LightTexture;
import net.minecraftforge.client.model.lighting.SmoothQuadLighter;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;

/** NeoForge's alternative smooth lighter normalizes sky values to [0,1]; tag only its final result. */
@Mixin(value = SmoothQuadLighter.class, remap = false)
public abstract class RayleighSmoothLightMixin {
    @Redirect(method = "computeLightingAt", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LightTexture;sky(I)I", remap = true))
    private int singulo$unpack(int packed) { return LightTexture.sky(packed & ~RayleighLighting.NOON); }
}
