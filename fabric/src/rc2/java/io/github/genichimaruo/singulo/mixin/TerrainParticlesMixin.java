package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.client.SingleBlockTerrainParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleEngine.class)
abstract class TerrainParticlesMixin {
    @Inject(method = "destroy", at = @At("HEAD"), cancellable = true)
    private void singulo$destroy(BlockPos pos, BlockState state, CallbackInfo ci) {
        if (SingleBlockTerrainParticles.addDestroyEffects(state, Minecraft.getInstance().level, pos,
                (ParticleEngine) (Object) this)) ci.cancel();
    }
}
