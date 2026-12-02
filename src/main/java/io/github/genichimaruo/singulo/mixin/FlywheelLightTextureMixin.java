package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.genichimaruo.singulo.client.FlywheelLighting;
import io.github.genichimaruo.singulo.client.NaturalLightmap;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "dev.engine_room.flywheel.backend.engine.TextureBinder", remap = false)
public abstract class FlywheelLightTextureMixin {
    @WrapOperation(method = "bindLightAndOverlay", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;getShaderTexture(I)I"), require = 0)
    private static int singulo$lightSampler(int unit, Operation<Integer> original) {
        int texture = original.call(unit);
        if (unit == 2 && !FlywheelLighting.usesExpandedLightmap()) {
            var light = (NaturalLightmap) Minecraft.getInstance().gameRenderer.lightTexture();
            return light.singulo$naturalTexture(texture);
        }
        return texture;
    }
}
