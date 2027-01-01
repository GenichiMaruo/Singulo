package io.github.genichimaruo.singulo.platform.common.util;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** A temporary, server-thread snapshot for paired construction and waterlogging. */
public record BlockSnapshot(ServerLevel level, BlockPos pos, BlockState state, @Nullable BlockEntity entity) {
    private static final ThreadLocal<Rollback> ROLLBACK = new ThreadLocal<>();

    /** A rollback can run block callbacks. Never let a nested job harvest or replace the
     * partially restored structure. Keep scopes per thread and per level. */
    public static final class Rollback implements AutoCloseable {
        private final ServerLevel level;
        private final Rollback previous;

        private Rollback(ServerLevel level) {
            this.level = level;
            this.previous = ROLLBACK.get();
            ROLLBACK.set(this);
        }

        @Override public void close() {
            if (ROLLBACK.get() != this) throw new IllegalStateException("Unbalanced placement rollback");
            if (previous == null) ROLLBACK.remove();
            else ROLLBACK.set(previous);
        }
    }

    public static Rollback beginRollback(ServerLevel level) {
        return new Rollback(level);
    }

    public static boolean restoring(ServerLevel level) {
        for (var scope = ROLLBACK.get(); scope != null; scope = scope.previous) {
            if (scope.level == level) return true;
        }
        return false;
    }

    public static BlockSnapshot capture(ServerLevel level, BlockPos pos) {
        return new BlockSnapshot(level, pos.immutable(), level.getBlockState(pos), level.getBlockEntity(pos));
    }

    public boolean unchanged() {
        return LoadedChunks.state(level, pos) == state && level.getBlockEntity(pos) == entity;
    }

    public void restore(int flags) {
        // Callers only replace empty cells or change the waterlogged state in place.
        try (var scope = beginRollback(level)) {
            level.setBlock(pos, state, flags | Block.UPDATE_SUPPRESS_DROPS);
        }
    }

    public void notifyNeighbors() {
        BlockState placed = level.getBlockState(pos);
        level.sendBlockUpdated(pos, state, placed, Block.UPDATE_ALL);
        level.blockUpdated(pos, state.getBlock());
        if (placed.hasAnalogOutputSignal()) level.updateNeighbourForOutputSignal(pos, placed.getBlock());
        state.updateIndirectNeighbourShapes(level, pos, Block.UPDATE_CLIENTS);
        placed.updateNeighbourShapes(level, pos, Block.UPDATE_CLIENTS);
        placed.updateIndirectNeighbourShapes(level, pos, Block.UPDATE_CLIENTS);
    }
}
