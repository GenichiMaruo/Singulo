package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import io.github.genichimaruo.singulo.client.RayleighLighting;
import net.minecraft.client.renderer.LightTexture;
import net.neoforged.neoforge.client.model.lighting.SmoothQuadLighter;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;

/** NeoForge's alternative smooth lighter normalizes sky values to [0,1]; tag only its final result. */
@Mixin(SmoothQuadLighter.class)
public abstract class RayleighSmoothLightMixin {
    @WrapOperation(method = "computeLightingAt", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LightTexture;sky(I)I"))
    private int singulo$unpack(int packed, Operation<Integer> original) { return original.call(packed & ~RayleighLighting.NOON); }
}
