package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.MeshData;
import io.github.genichimaruo.singulo.client.AndroidWeaponLight;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ParticleEngine.class)
abstract class JetParticleMixin {
    @WrapOperation(method = "render(Lnet/minecraft/client/renderer/LightCoordsUtil;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;Ljava/util/function/Predicate;)V",
            require = 0, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/BufferUploader;drawWithShader(Lcom/mojang/blaze3d/vertex/MeshData;)V"))
    private void singulo$sortParticlesAgainstJets(MeshData mesh, Operation<Void> original, @Local ParticleRenderType type) {
        AndroidWeaponLight.drawParticleBatch(type, () -> original.call(mesh));
    }
}
