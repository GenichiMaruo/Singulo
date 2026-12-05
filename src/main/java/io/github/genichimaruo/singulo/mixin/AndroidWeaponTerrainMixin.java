package io.github.genichimaruo.singulo.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.genichimaruo.singulo.client.AndroidWeaponLight;
import io.github.genichimaruo.singulo.client.GravitationalLensing;
import io.github.genichimaruo.singulo.client.WeaponTerrainHook;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelRenderer.class)
abstract class AndroidWeaponTerrainMixin {
    /**
     * Keep the normal terrain draw, including a replacement chunk renderer, inside the selected target.
     * Optional: if another mod changes renderLevel so this matches nothing, the game still starts;
     * WeaponTerrainHook never sees a wrapped draw, warns once and AndroidWeaponLight keeps vanilla buffers.
     */
    @WrapOperation(method = "renderLevel", require = 0, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/LevelRenderer;renderChunkLayer(Lnet/minecraft/client/renderer/RenderType;Lcom/mojang/blaze3d/vertex/PoseStack;DDDLorg/joml/Matrix4f;)V"))
    private void singulo$weaponTerrain(LevelRenderer renderer, RenderType type, PoseStack pose, double x, double y, double z,
                                       Matrix4f projection, Operation<Void> original) {
        WeaponTerrainHook.onTerrainDraw();
        boolean capturing = type == RenderType.translucent() && AndroidWeaponLight.beginTerrain();
        boolean jet = type == RenderType.translucent() && !capturing && GravitationalLensing.beginTranslucentTerrain();
        boolean rendered = false;
        try {
            original.call(renderer, type, pose, x, y, z, projection);
            rendered = true;
        } finally {
            // Normally already composited before AFTER_TRANSLUCENT_BLOCKS listeners run.
            if (capturing) AndroidWeaponLight.finishTerrain();
            if (jet) GravitationalLensing.finishTranslucentTerrain(rendered);
        }
    }

    @WrapOperation(method = "renderChunkLayer", require = 0, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/ShaderInstance;apply()V"))
    private void singulo$preserveTerrainAlpha(ShaderInstance shader, Operation<Void> original) {
        original.call(shader);
        GravitationalLensing.preserveCapturedTerrainAlpha();
    }
}
