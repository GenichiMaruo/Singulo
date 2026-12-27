package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.platform.SinguloBlockEntity;
import io.github.genichimaruo.singulo.platform.capabilities.Capabilities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class BlockEntityUnloadMixin {
    // Fabric's general unload event also fires on block destruction. An anchor must only
    // preserve its tickets on a real chunk unload, before vanilla calls setRemoved().
    @Inject(method = "clearAllBlockEntities", at = @At("HEAD"))
    private void singulo$beforeChunkUnload(CallbackInfo ci) {
        for (var block : ((LevelChunk) (Object) this).getBlockEntities().values()) {
            if (block instanceof SinguloBlockEntity entity) entity.onChunkUnloaded();
        }
    }

    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void singulo$invalidatePorts(BlockPos pos, BlockState next, boolean moving, CallbackInfoReturnable<BlockState> cir) {
        if (cir.getReturnValue() != null && cir.getReturnValue() != next) {
            Capabilities.invalidate(((LevelChunk) (Object) this).getLevel(), pos);
        }
    }
}
