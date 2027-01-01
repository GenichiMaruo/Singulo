package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.genichimaruo.singulo.android.AndroidGlassBlock;
import io.github.genichimaruo.singulo.android.AndroidGlassShape;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The shared path-type cache is for ordinary mobs. AndroidPathing replaces these results in
 * the worker's own pathfinding context. Treat a transparent wall as open before the wall tag
 * can force PathType.FENCE, without changing the state used for world or collision queries.
 */
@Mixin(WalkNodeEvaluator.class)
abstract class AndroidGlassPathMixin {
    @ModifyExpressionValue(method = "getPathTypeFromState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/BlockGetter;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private static BlockState singulo$ordinaryMobPath(BlockState state) {
        if (state.getBlock() instanceof AndroidGlassBlock glass && !glass.gate()
                || state.getBlock() instanceof AndroidGlassShape shape && !shape.gate()) return Blocks.AIR.defaultBlockState();
        return state;
    }
}
