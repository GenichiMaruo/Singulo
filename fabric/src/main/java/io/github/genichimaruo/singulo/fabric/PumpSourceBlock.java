package io.github.genichimaruo.singulo.fabric;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.Nullable;

/** Reserve one whole vanilla source without allowing a simulated transfer to touch world blocks. */
final class PumpSourceBlock {
    private static final Map<ServerLevel, Map<BlockPos, BlockState>> RESERVED = new IdentityHashMap<>();

    private PumpSourceBlock() {}

    static @Nullable FluidVariant variant(BlockState state) {
        if (!state.getFluidState().isSource()) return null;
        if (state.is(Blocks.WATER)) return FluidVariant.of(Fluids.WATER);
        if (state.is(Blocks.LAVA)) return FluidVariant.of(Fluids.LAVA);
        return null;
    }

    static boolean reserve(ServerLevel level, BlockPos pos, BlockState state, TransactionContext tx) {
        if (!level.isLoaded(pos) || level.getBlockState(pos) != state || variant(state) == null) return false;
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
                            ((LiquidBlock) state.getBlock()).pickupBlock(null, level, pos, state);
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
