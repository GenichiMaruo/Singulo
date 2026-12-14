package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

/** Update topology when a chunk boundary changes without an ordinary neighbor notification. */
final class ConduitChunkLifecycle {
    private ConduitChunkLifecycle() {}

    static void register() {
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk) -> changed(level,chunk,true));
        ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> changed(level,chunk,false));
    }

    private static void changed(ServerLevel level, LevelChunk chunk, boolean loaded) {
        for (var be : chunk.getBlockEntities().values()) {
            if (be instanceof CableBlockEntity cable) {
                if (loaded) cable.loadedInServerChunk();
                else cable.invalidateNetwork();
            } else if (be instanceof FluidPipe pipe) {
                pipe.invalidateNetwork();
            }
        }
        ChunkPos center = chunk.getPos();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var neighbor = level.getChunkSource().getChunkNow(center.x + side.getStepX(), center.z + side.getStepZ());
            if (neighbor == null) continue;
            for (var be : neighbor.getBlockEntities().values()) {
                if (ChunkPos.asLong(be.getBlockPos().relative(side.getOpposite())) != center.toLong()) continue;
                if (be instanceof CableBlockEntity cable) cable.invalidateNetwork();
                else if (be instanceof FluidPipe pipe) pipe.invalidateNetwork();
            }
        }
    }
}
