package io.github.genichimaruo.singulo.fabric.mixin;

import io.github.genichimaruo.singulo.sky.ArtificialSkyBlocks;
import io.github.genichimaruo.singulo.sky.RayleighSky;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
public abstract class RayleighChunkMixin {
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void singulo$invalidateArtificialSky(BlockPos pos, BlockState state, boolean moved,
                                                CallbackInfoReturnable<BlockState> ci) {
        // Server light-engine checks may be deferred to its worker. Invalidate after the
        // actual chunk mutation so same-tick queries cannot read the old projection.
        if (ArtificialSkyBlocks.hasIsolatedSkyPanels() && ci.getReturnValue() != null) {
            RayleighSky.changed(((LevelChunk) (Object) this).getLevel(), pos);
        }
    }
}
