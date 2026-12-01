package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.genichimaruo.singulo.client.HologramRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Catch local predictions and server changes at the point where the chunk installs the state. */
@Mixin(LevelChunk.class)
abstract class HologramChunkMixin {
    @Shadow @Final private Level level;

    @ModifyExpressionValue(method = "setBlockState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState singulo$refreshProjectedCell(BlockState previous, BlockPos pos, BlockState state, boolean moving) {
        if (level.isClientSide() && previous != state) HologramRenderer.blockChanged(level, pos);
        return previous;
    }
}
