package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.lookup.v1.block.BlockApiLookup;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

/** Direct machine links only. Conduits own their path, rate, loss and invalidation rules. */
final class MachineTransfer {
    private static final Direction[] FACES = Direction.values();

    private MachineTransfer() {}

    // RC2 LoadedChunks.target: don't force a load or retain a destination after it is replaced.
    static <A> A neighbor(BlockApiLookup<A, Direction> lookup, Level level, BlockPos source, Direction face) {
        var at = source.relative(face);
        if (level.isOutsideBuildHeight(at)) return null;
        var chunks = level.getChunkSource();
        int x = at.getX() >> 4, z = at.getZ() >> 4;
        if (!chunks.hasChunk(x, z)) return null;
        var chunk = chunks.getChunkNow(x, z);
        if (chunk == null) return null;
        var state = chunk.getBlockState(at);
        var entity = state.hasBlockEntity() ? chunk.getBlockEntity(at, LevelChunk.EntityCreationType.IMMEDIATE) : null;
        var result = lookup.find(level, at, state, entity, face.getOpposite());
        if (result == null || !chunks.hasChunk(x, z) || chunks.getChunkNow(x, z) != chunk) return null;
        if (entity == null) return chunk.getBlockState(at) == state ? result : null;
        return !entity.isRemoved() && chunk.getBlockEntity(at, LevelChunk.EntityCreationType.CHECK) == entity ? result : null;
    }

    /** Each transfer commits its own debit and credit. A full receiver leaves the balance at the source. */
    static <T extends BlockEntity & MachinePorts> void pushFluids(T owner) {
        var level = owner.getLevel();
        if (level == null || owner.isRemoved()) return;
        for (var face : FACES) {
            var outputs = owner.autoOutputs(face);
            for (int i = 0; i < outputs.size(); i++) {
                var tank = outputs.get(i);
                long amount = tank.getAmount();
                if (amount <= 0 || !tank.supportsExtraction()) continue;
                var sink = neighbor(FluidStorage.SIDED, level, owner.getBlockPos(), face);
                if (owner.isRemoved()) return;
                if (sink == null || !sink.supportsInsertion()) break;
                if (sink != tank)
                    StorageUtil.move(tank, sink, fluid -> true, amount, null);
            }
        }
    }
}
