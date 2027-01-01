package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import io.github.genichimaruo.singulo.cable.ConduitCover;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(TerrainParticle.class)
abstract class CoverParticlesMixin {
    @ModifyArg(method = "<init>(Lnet/minecraft/client/multiplayer/ClientLevel;DDDDDDLnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/block/BlockModelShaper;getParticleIcon(Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;"),
            index = 0)
    private BlockState singulo$inlay(BlockState state, @Local(argsOnly = true) ClientLevel level,
                                      @Local(argsOnly = true) BlockPos pos) {
        var cover = ConduitCover.materialAt(state, level, pos);
        return cover == null ? state : cover;
    }
}
