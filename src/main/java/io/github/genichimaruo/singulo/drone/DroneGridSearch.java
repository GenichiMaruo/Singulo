package io.github.genichimaruo.singulo.drone;

import io.github.genichimaruo.singulo.world.LoadedChunks;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * One synchronous A* search for {@link DroneRoute#search}, without boxing or per-cell objects.
 * <ul>
 *   <li>Collision is read once per world-aligned 4x4x4 tile into a {@code long} bitmask (bit {@code y*16 + z*4 + x}).
 *       An all-air section answers without reading block states.</li>
 *   <li>Costs and the step that reached each cell live in per-tile arrays, allocated only for tiles the search writes.</li>
 *   <li>The open list is a binary heap over primitive arrays. Its sift rules copy {@link java.util.PriorityQueue}, so equal
 *       priorities pop in the same order and the smoothed flight path stays exactly the same.</li>
 *   <li>Sky heights for the to-sky search are cached per column.</li>
 *   <li>The tables are kept per thread and reused by the next search: a generation number marks which entries belong to
 *       the current search, so nothing is cleared or reallocated. A search allocates only the returned path.</li>
 * </ul>
 * Radius, node limit, floor gap, floor cost and the reconstructed path match the reference search kept in the GameTests.
 */
final class DroneGridSearch {
    private static final int[] DX = {1, -1, 0, 0, 0, 0, 1, 1, -1, -1};
    private static final int[] DY = {0, 0, 0, 0, 1, -1, 0, 0, 0, 0};
    private static final int[] DZ = {0, 0, 1, -1, 0, 0, 1, -1, 1, -1};
    private static final double DIAGONAL = 1.4142;
    /** A packed open-list position keeps each axis in 8 bits around the start. */
    private static final int MAX_RADIUS = 127;

    private final ServerLevel level;
    private final int sx, sy, sz, radius, nodeLimit, floorGap;
    private final double floorCost;
    @Nullable
    private final BlockPos target;
    private final int tx, ty, tz;
    private final int minBuild, top;
    private final int tileMinX, tileMinY, tileMinZ, tilesX, tilesZ;
    private final Scratch scratch;
    private final int generation;
    private final long[] tileFree;
    private final int[] tileRead, costStamp, heights, heightStamp;
    private final double[][] cost;
    private final byte[][] parent;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private long lastChunk = Long.MIN_VALUE;
    @Nullable
    private LevelChunk chunk;
    private double[] heapF, heapG;
    private int[] heapCell;
    private int heapSize;

    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    /** Tables reused by the searches of one thread. Entries count only when their stamp equals the search generation. */
    private static final class Scratch {
        boolean busy;
        int generation, tiles = -1, columns = -1;
        long[] tileFree;
        int[] tileRead, costStamp, heights, heightStamp;
        double[][] cost;
        byte[][] parent;
        double[] heapF = new double[256], heapG = new double[256];
        int[] heapCell = new int[256];

        int begin(int tiles, int columns) {
            if (tiles != this.tiles) {
                this.tiles = tiles;
                tileFree = new long[tiles];
                tileRead = new int[tiles];
                costStamp = new int[tiles];
                cost = new double[tiles][];
                parent = new byte[tiles][];
            }
            if (columns != this.columns) {
                this.columns = columns;
                heights = new int[columns];
                heightStamp = new int[columns];
            }
            // Never restart the count when one table is replaced: the others still hold stamps up to this generation.
            // New tables start at 0, which no search uses.
            if (++generation <= 0) {
                // After 2^31 searches the stamps wrap: forget them all once.
                Arrays.fill(tileRead, 0);
                Arrays.fill(costStamp, 0);
                Arrays.fill(heightStamp, 0);
                generation = 1;
            }
            return generation;
        }
    }

    DroneGridSearch(ServerLevel level, BlockPos start, @Nullable BlockPos target, int radius, int nodeLimit,
                    int floorGap, double floorCost) {
        if (radius < 1 || radius > MAX_RADIUS || floorGap < 0 || nodeLimit <= 0) {
            throw new IllegalArgumentException("Unsupported drone search bounds");
        }
        this.level = level;
        this.sx = start.getX();
        this.sy = start.getY();
        this.sz = start.getZ();
        this.radius = radius;
        this.nodeLimit = nodeLimit;
        this.floorGap = floorGap;
        this.floorCost = floorCost;
        this.target = target;
        this.tx = target == null ? 0 : target.getX();
        this.ty = target == null ? 0 : target.getY();
        this.tz = target == null ? 0 : target.getZ();
        this.minBuild = level.getMinBuildHeight();
        this.top = level.getMaxBuildHeight() - 1;
        // Floor samples reach floorGap cells below the lowest searched cell.
        tileMinX = (sx - radius) >> 2;
        tileMinY = (sy - radius - floorGap) >> 2;
        tileMinZ = (sz - radius) >> 2;
        // The widest span for any alignment of the start, so every search of this radius shares one table size.
        tilesX = tilesZ = ((2 * radius + 3) >> 2) + 1;
        int tilesY = ((2 * radius + floorGap + 3) >> 2) + 1;
        int width = radius * 2 + 1;
        Scratch shared = SCRATCH.get();
        // A search started while another runs on this thread (never expected) gets its own tables.
        scratch = shared.busy ? new Scratch() : shared;
        generation = scratch.begin(tilesX * tilesY * tilesZ, width * width);
        tileFree = scratch.tileFree;
        tileRead = scratch.tileRead;
        costStamp = scratch.costStamp;
        cost = scratch.cost;
        parent = scratch.parent;
        heights = scratch.heights;
        heightStamp = scratch.heightStamp;
        heapF = scratch.heapF;
        heapG = scratch.heapG;
        heapCell = scratch.heapCell;
    }

    /** The cells from start to target (or to open sky when target is null), both included, or null. */
    @Nullable
    List<BlockPos> find() {
        scratch.busy = true;
        try {
            return search();
        } finally {
            // Keep grown heaps for the next search on this thread.
            scratch.heapF = heapF;
            scratch.heapG = heapG;
            scratch.heapCell = heapCell;
            scratch.busy = false;
        }
    }

    @Nullable
    private List<BlockPos> search() {
        setCost(sx, sy, sz, 0, (byte) 0);
        push(cell(sx, sy, sz), heuristic(sx, sy, sz), 0);
        int visited = 0;
        while (heapSize > 0 && visited < nodeLimit) {
            int packed = heapCell[0];
            double g = heapG[0];
            pop();
            int x = sx - radius + (packed & 0xFF);
            int y = sy - radius + (packed >>> 8 & 0xFF);
            int z = sz - radius + (packed >>> 16 & 0xFF);
            if (g > costAt(x, y, z)) {
                continue;
            }
            visited++;
            if (target != null ? x == tx && y == ty && z == tz : y >= height(x, z)) {
                return path(x, y, z);
            }
            for (int step = 0; step < DX.length; step++) {
                int dx = DX[step], dz = DZ[step];
                int nx = x + dx, ny = y + DY[step], nz = z + dz;
                if (!inside(nx, ny, nz) || !free(nx, ny, nz)) {
                    continue;
                }
                boolean diagonal = dx != 0 && dz != 0;
                if (diagonal && (!free(nx, y, z) || !free(x, y, nz))) {
                    continue;
                }
                double ng = g + (diagonal ? DIAGONAL : 1.0) + floorPenalty(nx, ny, nz);
                if (ng < costAt(nx, ny, nz)) {
                    setCost(nx, ny, nz, ng, (byte) step);
                    push(cell(nx, ny, nz), ng + heuristic(nx, ny, nz), ng);
                }
            }
        }
        return null;
    }

    private List<BlockPos> path(int x, int y, int z) {
        List<BlockPos> path = new ArrayList<>();
        while (true) {
            path.add(new BlockPos(x, y, z));
            if (x == sx && y == sy && z == sz) {
                break;
            }
            int step = parent[slot(x, y, z)][index(x, y, z)];
            x -= DX[step];
            y -= DY[step];
            z -= DZ[step];
        }
        java.util.Collections.reverse(path);
        return path;
    }

    // ------------------------------------------------------------------ grid

    private boolean inside(int x, int y, int z) {
        return Math.abs(x - sx) <= radius && Math.abs(y - sy) <= radius && Math.abs(z - sz) <= radius;
    }

    private int cell(int x, int y, int z) {
        return (x - sx + radius) | (y - sy + radius) << 8 | (z - sz + radius) << 16;
    }

    private int slot(int x, int y, int z) {
        return (((y >> 2) - tileMinY) * tilesZ + (z >> 2) - tileMinZ) * tilesX + (x >> 2) - tileMinX;
    }

    private static int index(int x, int y, int z) {
        return (y & 3) << 4 | (z & 3) << 2 | (x & 3);
    }

    private double costAt(int x, int y, int z) {
        int slot = slot(x, y, z);
        return costStamp[slot] != generation ? Double.POSITIVE_INFINITY : cost[slot][index(x, y, z)];
    }

    private void setCost(int x, int y, int z, double value, byte step) {
        int slot = slot(x, y, z);
        double[] tile = cost[slot];
        if (costStamp[slot] != generation) {
            // First write to this tile in this search: reuse the arrays of an earlier search.
            if (tile == null) {
                tile = cost[slot] = new double[64];
                parent[slot] = new byte[64];
            }
            Arrays.fill(tile, Double.POSITIVE_INFINITY);
            costStamp[slot] = generation;
        }
        int index = index(x, y, z);
        tile[index] = value;
        parent[slot][index] = step;
    }

    private boolean free(int x, int y, int z) {
        int slot = slot(x, y, z);
        if (tileRead[slot] != generation) {
            tileFree[slot] = passableTile(x & ~3, y & ~3, z & ~3);
            tileRead[slot] = generation;
        }
        return (tileFree[slot] >>> index(x, y, z) & 1L) != 0;
    }

    /** Where the drone may be, matching {@link DroneRoute#free}: loaded, inside the build limits, no collision, no lava. */
    private long passableTile(int x, int y, int z) {
        if (y >= top || y + 3 < minBuild) return 0;
        LevelChunk loaded = loadedChunk(x, z);
        if (loaded == null) return 0;
        // Tile and section boundaries are both world aligned, and the build limits are section aligned.
        LevelChunkSection section = loaded.getSection(loaded.getSectionIndex(y));
        boolean air = section.hasOnlyAir();
        if (air && y >= minBuild && y + 3 < top) return -1L;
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

    @Nullable
    private LevelChunk loadedChunk(int x, int z) {
        int cx = x >> 4, cz = z >> 4;
        long key = ChunkPos.asLong(cx, cz);
        if (key != lastChunk) {
            chunk = LoadedChunks.get(level, cx, cz);
            lastChunk = key;
        }
        return chunk;
    }

    /** The column's MOTION_BLOCKING height, or MAX_VALUE where the chunk is not loaded. Only the to-sky search asks. */
    private int height(int x, int z) {
        int column = (z - sz + radius) * (radius * 2 + 1) + (x - sx + radius);
        if (heightStamp[column] != generation) {
            heights[column] = loadedChunk(x, z) == null ? Integer.MAX_VALUE
                    : level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            heightStamp[column] = generation;
        }
        return heights[column];
    }

    private double heuristic(int x, int y, int z) {
        if (target != null) {
            double dx = x - tx, dy = y - ty, dz = z - tz;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
        int h = height(x, z);
        return h == Integer.MAX_VALUE ? 0 : Math.max(0, h - y) * 0.5;
    }

    /** Extra cost for a step into a cell with less than floorGap free cells below it (never for the target itself). */
    private double floorPenalty(int x, int y, int z) {
        if (target != null && x == tx && y == ty && z == tz) {
            return 0;
        }
        int gap = 0;
        while (gap < floorGap && free(x, y - gap - 1, z)) {
            gap++;
        }
        return (floorGap - gap) * floorCost;
    }

    // ------------------------------------------------------------------ open list (java.util.PriorityQueue order)

    private void push(int packed, double f, double g) {
        if (heapSize == heapF.length) {
            int capacity = heapSize * 2;
            heapF = Arrays.copyOf(heapF, capacity);
            heapG = Arrays.copyOf(heapG, capacity);
            heapCell = Arrays.copyOf(heapCell, capacity);
        }
        int k = heapSize++;
        while (k > 0) {
            int up = (k - 1) >>> 1;
            if (Double.compare(f, heapF[up]) >= 0) break;
            heapF[k] = heapF[up];
            heapG[k] = heapG[up];
            heapCell[k] = heapCell[up];
            k = up;
        }
        heapF[k] = f;
        heapG[k] = g;
        heapCell[k] = packed;
    }

    private void pop() {
        int n = --heapSize;
        if (n == 0) return;
        double f = heapF[n], g = heapG[n];
        int packed = heapCell[n];
        int k = 0, half = n >>> 1;
        while (k < half) {
            int child = 2 * k + 1, right = child + 1;
            if (right < n && Double.compare(heapF[child], heapF[right]) > 0) child = right;
            if (Double.compare(f, heapF[child]) <= 0) break;
            heapF[k] = heapF[child];
            heapG[k] = heapG[child];
            heapCell[k] = heapCell[child];
            k = child;
        }
        heapF[k] = f;
        heapG[k] = g;
        heapCell[k] = packed;
    }
}
