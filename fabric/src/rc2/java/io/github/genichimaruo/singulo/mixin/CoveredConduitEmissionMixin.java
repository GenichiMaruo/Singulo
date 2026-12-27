package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.genichimaruo.singulo.cable.ConduitCover;
import io.github.genichimaruo.singulo.cable.CoveredConduitBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Match the light engine when gameplay code asks the level for a block's own emission. */
@Mixin(BlockGetter.class)
public interface CoveredConduitEmissionMixin {
    @WrapOperation(method = "getLightEmission", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getLightEmission()I"))
    private int singulo$coverLight(BlockState state, Operation<Integer> original, BlockPos pos) {
        if (state.getBlock() instanceof CoveredConduitBlock && ConduitCover.inlaid(state)) {
            return ConduitCover.lightEmission(state, (BlockGetter) this, pos);
        }
        return original.call(state);
    }
}
