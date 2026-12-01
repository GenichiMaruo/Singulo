package io.github.genichimaruo.singulo.drone;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

/** One synchronous A* search. Rust requests loaded collision data in world-aligned 4x4x4 tiles. */
final class NativeDroneSearch {
    private final ServerLevel level;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private long lastChunk = Long.MIN_VALUE;
    private LevelChunk chunk;

    NativeDroneSearch(ServerLevel level) {
        this.level = level;
    }

    @Nullable
    List<BlockPos> search(BlockPos start, @Nullable BlockPos target) {
        BlockPos end = target == null ? start : target;
        long[] path = find(start.getX(), start.getY(), start.getZ(), end.getX(), end.getY(), end.getZ(),
                target == null, DroneRoute.SEARCH_RADIUS, DroneRoute.MAX_NODES, DroneRoute.FLOOR_GAP, DroneRoute.FLOOR_COST);
        if (path == null) return null;
        List<BlockPos> result = new ArrayList<>(path.length);
        for (long packed : path) result.add(BlockPos.of(packed));
        return result;
    }

    private native long[] find(int sx, int sy, int sz, int tx, int ty, int tz, boolean toSky,
                               int radius, int nodeLimit, int floorGap, double floorCost);

    @Nullable
    private LevelChunk loadedChunk(int x, int z) {
        int cx = x >> 4, cz = z >> 4;
        long key = ChunkPos.asLong(cx, cz);
        if (key != lastChunk) {
            chunk = level.getChunkSource().getChunkNow(cx, cz);
            lastChunk = key;
        }
        return chunk;
    }

    /** JNI callback. Bit index is (y * 16 + z * 4 + x) within the tile. */
    private long passableTile(int x, int y, int z) {
        int min = level.getMinBuildHeight(), top = level.getMaxBuildHeight() - 1;
        if (y >= top || y + 3 < min) return 0;
        LevelChunk loaded = loadedChunk(x, z);
        if (loaded == null) return 0;
        // Both tile and section boundaries are world aligned. Build-height limits are section aligned.
        LevelChunkSection section = loaded.getSection(loaded.getSectionIndex(y));
        boolean air = section.hasOnlyAir();
        if (air && y >= min && y + 3 < top) return -1L;
        long bits = 0;
        for (int dy = 0; dy < 4 && y + dy < top; dy++) {
            for (int dz = 0; dz < 4; dz++) {
                for (int dx = 0; dx < 4; dx++) {
                    if (!air) {
                        var state = section.getBlockState((x + dx) & 15, (y + dy) & 15, (z + dz) & 15);
                        cursor.set(x + dx, y + dy, z + dz);
                        if (!state.getCollisionShape(level, cursor).isEmpty() || state.getFluidState().is(FluidTags.LAVA)) continue;
                    }
                    bits |= 1L << (dy * 16 + dz * 4 + dx);
                }
            }
        }
        return bits;
    }

    /** JNI callback. MAX_VALUE denotes an unloaded column. */
    private int skyHeight(int x, int z) {
        return loadedChunk(x, z) == null ? Integer.MAX_VALUE : level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
    }
}
