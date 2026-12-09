package io.github.genichimaruo.singulo.cable;

import io.github.genichimaruo.singulo.pipe.FluidPipeBlockEntity;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.event.level.ChunkEvent;

/** Endpoints also appear when an adjacent chunk loads without a block update. */
public final class ConduitChunkBoundary {
    private ConduitChunkBoundary() {}

    public static void changed(ChunkEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        ChunkPos center = event.getChunk().getPos();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var chunk = level.getChunkSource().getChunkNow(center.x() + side.getStepX(), center.z() + side.getStepZ());
            if (chunk == null) continue;
            for (var be : chunk.getBlockEntities().values()) {
                if (!(be instanceof CableBlockEntity || be instanceof FluidPipeBlockEntity)) continue;
                if (ChunkPos.pack(be.getBlockPos().relative(side.getOpposite())) != center.pack()) continue;
                if (be instanceof CableBlockEntity cable) cable.invalidateNetwork();
                else ((FluidPipeBlockEntity) be).invalidateNetwork();
            }
        }
    }
}
