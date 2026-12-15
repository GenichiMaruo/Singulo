package io.github.genichimaruo.singulo.fabric;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.Nullable;

/** Reserve one whole vanilla source without allowing a simulated transfer to touch world blocks. */
final class PumpSourceBlock {
    private static final Map<ServerLevel, Map<BlockPos, BlockState>> RESERVED = new IdentityHashMap<>();

    private PumpSourceBlock() {}

    static @Nullable FluidVariant variant(ServerLevel level, BlockPos pos, BlockState state) {
        if (!state.getFluidState().isSource()) return null;
        if (state.is(Blocks.WATER)) return FluidVariant.of(Fluids.WATER);
        if (state.is(Blocks.LAVA)) return FluidVariant.of(Fluids.LAVA);
        var dry = dryWaterloggedState(state);
        return dry != null && dry.canSurvive(level, pos) ? FluidVariant.of(Fluids.WATER) : null;
    }

    private static @Nullable BlockState dryWaterloggedState(BlockState state) {
        // Do not invoke a foreign BucketPickup at transaction close. Some implementations
        // remove the block or return an item instead of clearing a plain waterlogged state.
        var fluid = state.getFluidState();
        if (fluid.getType() != Fluids.WATER || !fluid.isSource()
                || !(state.getBlock() instanceof SimpleWaterloggedBlock)
                || !BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("minecraft")
                || !state.hasProperty(BlockStateProperties.WATERLOGGED)
                || !state.getValue(BlockStateProperties.WATERLOGGED)) return null;
        var dry = state.setValue(BlockStateProperties.WATERLOGGED, false);
        return dry.getFluidState().isEmpty() ? dry : null;
    }

    static boolean reserve(ServerLevel level, BlockPos pos, BlockState state, TransactionContext tx) {
        if (!level.isLoaded(pos) || level.getBlockState(pos) != state || variant(level, pos, state) == null) return false;
        var positions = RESERVED.computeIfAbsent(level, ignored -> new HashMap<>());
        if (positions.putIfAbsent(pos.immutable(), state) != null) return false;
        settle(level, pos.immutable(), state, tx);
        return true;
    }

    private static void settle(ServerLevel level, BlockPos pos, BlockState state, TransactionContext tx) {
        tx.addCloseCallback((closed, result) -> {
            if (result.wasAborted()) {
                release(level, pos);
            } else if (closed.nestingDepth() > 0) {
                settle(level, pos, state, closed.getOpenTransaction(closed.nestingDepth() - 1));
            } else {
                closed.addOuterCloseCallback(outcome -> {
                    try {
                        if (outcome.wasCommitted() && level.isLoaded(pos) && level.getBlockState(pos) == state) {
                            if (state.getBlock() instanceof LiquidBlock liquid) {
                                liquid.pickupBlock(null, level, pos, state);
                            } else {
                                level.setBlockAndUpdate(pos, state.setValue(BlockStateProperties.WATERLOGGED, false));
                            }
                        }
                    } finally {
                        release(level, pos);
                    }
                });
            }
        });
    }

    private static void release(ServerLevel level, BlockPos pos) {
        var positions = RESERVED.get(level);
        if (positions == null) return;
        positions.remove(pos);
        if (positions.isEmpty()) RESERVED.remove(level);
    }
}
