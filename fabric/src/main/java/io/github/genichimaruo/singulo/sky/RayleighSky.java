package io.github.genichimaruo.singulo.sky;

import com.google.common.collect.MapMaker;
import it.unimi.dsi.fastutil.longs.*;
import java.util.EnumMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LightEngine;
import net.minecraft.world.phys.shapes.Shapes;

/** Local clear-sky lighting. Values never retain their Level and never load chunks. */
public final class RayleighSky {
    // Weak identity keys retain the world lifecycle without one shared monitor on light queries.
    private static final Map<Level, Field> FIELDS = new MapMaker().weakKeys().makeMap();
    private static final int MAX_DIFFUSION_STEPS = 15;
    private static final Direction[] DIRECTIONS = Direction.values();
    private RayleighSky() {}

    /** Published immutable field for renderer workers. Does not access chunks or a light engine. */
    public static LightSnapshot snapshot(Level level) {
        Field field = FIELDS.get(level);
        return field == null ? LightSnapshot.EMPTY : field.snapshot;
    }

    public static final class LightSnapshot {
        private static final LightSnapshot EMPTY = new LightSnapshot(new Long2ObjectOpenHashMap<>(), LongSets.EMPTY_SET);
        private final Long2ObjectOpenHashMap<PanelDaylight> light;
        private final LongSet seeds;
        private final LongSet nearbySections = new LongOpenHashSet();

        private LightSnapshot(Long2ObjectOpenHashMap<PanelDaylight> light, LongSet seeds) {
            this.light = light;
            this.seeds = seeds;
            light.defaultReturnValue(PanelDaylight.NONE);
            LongSet sections = new LongOpenHashSet();
            for (long pos : light.keySet()) sections.add(SectionPos.blockToSection(pos));
            for (long section : sections) {
                for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
                    nearbySections.add(SectionPos.asLong(SectionPos.x(section) + x, SectionPos.y(section) + y, SectionPos.z(section) + z));
                }
            }
        }

        public int light(int x, int y, int z) { return light.get(BlockPos.asLong(x, y, z)).brightness(); }
        public boolean near(BlockPos pos) { return nearbySections.contains(SectionPos.asLong(pos)); }

        /** The rebuild read only lit cells, the cells they spread into and each source's first cell. */
        private boolean reads(long pos) {
            if (light.containsKey(pos) || seeds.contains(pos)) return true;
            for (Direction direction : DIRECTIONS) {
                // A cell at 1 does not spread, so its neighbors were never read.
                if (light.get(BlockPos.offset(pos, direction)).sky() > 1) return true;
            }
            return false;
        }
    }

    private static PanelDaylight.Time source(BlockState state) {
        if (!(state.getBlock() instanceof ArtificialSkyBlocks.PanelBlock)
                || !state.getValue(ArtificialSkyBlocks.LIT)
                || state.getValue(ArtificialSkyBlocks.FACING) != Direction.DOWN) return null;
        return switch (state.getValue(ArtificialSkyBlocks.SKY)) {
            case DAWN -> PanelDaylight.Time.DAWN;
            case SUNSET -> PanelDaylight.Time.SUNSET;
            case NIGHT -> PanelDaylight.Time.NIGHT;
            case SPACE, BLACK_HOLE -> PanelDaylight.Time.SPACE;
        };
    }

    /** A sky or facing change may leave vanilla light emission unchanged. */
    public static void update(Level level, BlockPos pos, BlockState state) {
        if (source(state) == null) {
            unregister(level, pos);
            return;
        }
        Field field = FIELDS.computeIfAbsent(level, ignored -> new Field());
        synchronized (field) {
            if (level.isClientSide) field.ownerThread = Thread.currentThread();
            if (field.panels.add(pos.asLong())) {
                updateHeightIndex(field, pos.getY(), 1);
                index(field, pos, 1);
            }
            field.invalidations.incrementAndGet();
        }
    }
    public static void unregister(Level level, BlockPos pos) {
        Field field = FIELDS.get(level);
        if (field != null) synchronized (field) {
            if (field.panels.remove(pos.asLong())) {
                index(field, pos, -1);
                updateHeightIndex(field, pos.getY(), -1);
                field.invalidations.incrementAndGet();
            }
        }
    }
    public static void forgetLevel(Level level) { FIELDS.remove(level); }

    /** Called by the light engine, including opacity, shape and LIT changes. Batch edits share one rebuild. */
    public static void changed(Level level, BlockPos pos) {
        Field field = FIELDS.get(level);
        // The light worker must never wait for a rebuild which could depend on that worker.
        if (field != null && dependsOn(field, pos)) field.invalidations.incrementAndGet();
    }

    /** Whether a light-property change at pos can alter the current field. Never locks. */
    public static boolean dependsOn(Level level, BlockPos pos) {
        Field field = FIELDS.get(level);
        return field != null && dependsOn(field, pos);
    }

    private static boolean dependsOn(Field field, BlockPos pos) {
        // Full sunlight seeds downward only; any upward diffusion loses at least one per step.
        if (pos.getY() > field.highestAffectedY
                || !field.affectedChunks.containsKey(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4))) {
            return false;
        }
        // While rebuilding, the old snapshot cannot describe cells newly read by the rebuild.
        // Keep in-range notifications pending for a subsequent refresh.
        return field.building || field.snapshot.reads(pos.asLong());
    }

    // Updated only under the field lock; workers read the published ceiling, not the tree.
    private static void updateHeightIndex(Field field, int y, int delta) {
        int count = field.sourceHeights.getOrDefault(y, 0) + delta;
        if (count == 0) field.sourceHeights.remove(y); else field.sourceHeights.put(y, count);
        field.highestAffectedY = field.sourceHeights.isEmpty()
                ? Integer.MIN_VALUE : field.sourceHeights.lastKey() + MAX_DIFFUSION_STEPS;
    }

    private static void index(Field field, BlockPos panel, int delta) {
        for (int x = (panel.getX() - 15) >> 4; x <= (panel.getX() + 15) >> 4; x++)
            for (int z = (panel.getZ() - 15) >> 4; z <= (panel.getZ() + 15) >> 4; z++) {
                long key = ChunkPos.asLong(x, z);
                int count = field.affectedChunks.getOrDefault(key, 0) + delta;
                if (count == 0) field.affectedChunks.remove(key); else field.affectedChunks.put(key, count);
            }
    }

    /** Chunk borders can open/close diffusion paths even when the source chunk stays loaded. */
    public static void chunkChanged(Level level, ChunkPos pos) {
        Field field = FIELDS.get(level);
        if (field != null && field.affectedChunks.containsKey(pos.toLong())) field.invalidations.incrementAndGet();
    }

    public static PanelDaylight sample(Level level, BlockPos pos) {
        Field field = FIELDS.get(level);
        if (field == null) return PanelDaylight.NONE;
        long packed = pos.asLong();
        // Render/light workers only read a completed immutable snapshot. Never make a server
        // light worker wait for main-thread chunk access while holding the field lock.
        if (field.builtVersion != field.invalidations.get() && (level.isClientSide ? field.ownerThread == Thread.currentThread()
                : level.getServer() != null && level.getServer().isSameThread())) {
            // An unlit position outside all active sources' reach cannot change.
            // Preserve the refresh when an old value may have to be removed.
            long chunk = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
            if ((pos.getY() > field.highestAffectedY || !field.affectedChunks.containsKey(chunk))
                    && field.snapshot.light.get(packed) == PanelDaylight.NONE) {
                return PanelDaylight.NONE;
            }
            synchronized (field) { refresh(level, field); }
        }
        return field.snapshot.light.get(packed);
    }

    public static int light(Level level, BlockPos pos) { return sample(level, pos).brightness(); }

    public static boolean sunlit(Level level, BlockPos pos) { return sample(level, pos).sky() == 15; }

    public static boolean isDay(Level level, BlockPos pos, boolean natural) {
        PanelDaylight local = sample(level, pos);
        return local.sky() == 15 ? local.day() : natural;
    }

    /** Changed sections are consumed on the client thread; no client classes are referenced on the server. */
    public static LongSet takeChangedSections(Level level) {
        Field field = FIELDS.get(level);
        if (field == null) return LongSets.EMPTY_SET;
        synchronized (field) {
            refresh(level, field);
            LongSet changed = field.changedSections;
            field.changedSections = new LongOpenHashSet();
            return changed;
        }
    }

    private static void refresh(Level level, Field field) {
        long version = field.invalidations.get();
        if (field.builtVersion == version || field.building) return;
        field.building = true;
        try {
            Long2ObjectOpenHashMap<PanelDaylight> light = new Long2ObjectOpenHashMap<>();
            light.defaultReturnValue(PanelDaylight.NONE);
            var sources = new EnumMap<PanelDaylight.Time, LongArrayList>(PanelDaylight.Time.class);
            LongSet seeds = new LongOpenHashSet();
            Long2ObjectMap<LevelChunk> chunks = new Long2ObjectOpenHashMap<>();
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (long panel : field.panels) {
                pos.set(panel);
                LevelChunk chunk = loadedChunk(level, chunks, pos);
                if (chunk == null) continue;
                PanelDaylight.Time time = source(chunk.getBlockState(pos));
                if (time == null) continue;
                sources.computeIfAbsent(time, ignored -> new LongArrayList()).add(panel);
                // A blocked first cell is read but stays unlit; clearing it must still invalidate.
                seeds.add(BlockPos.offset(panel, Direction.DOWN));
            }
            // Brightest times first. A later wave can only improve a cell by reaching it with
            // more SKY light. Keep the brighter diffuse contribution when that happens.
            for (var entry : sources.entrySet()) {
                spread(level, chunks, light, entry.getKey().levels(level), entry.getValue());
            }
            if (level.isClientSide) {
                var previous = field.snapshot.light;
                for (var entry : previous.long2ObjectEntrySet()) {
                    if (!entry.getValue().equals(light.get(entry.getLongKey()))) field.changedSections.add(SectionPos.blockToSection(entry.getLongKey()));
                }
                for (var entry : light.long2ObjectEntrySet()) {
                    if (!entry.getValue().equals(previous.get(entry.getLongKey()))) field.changedSections.add(SectionPos.blockToSection(entry.getLongKey()));
                }
            }
            field.snapshot = new LightSnapshot(light, seeds);
            // Keep notifications arriving during this rebuild pending for the next rebuild.
            field.builtVersion = version;
        } finally { field.building = false; }
    }

    private static void spread(Level level, Long2ObjectMap<LevelChunk> chunks, Long2ObjectMap<PanelDaylight> light,
                               PanelDaylight[] levels, LongArrayList panels) {
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        // Vanilla skylight seeds every unobstructed cell in each source column at 15.
        // Only subsequent diffusion loses at least one level per step, including downward steps.
        for (long panel : panels) {
            pos.set(panel);
            LevelChunk chunk = loadedChunk(level, chunks, pos);
            BlockState previous = null;
            for (int y = pos.getY() - 1; y >= level.getMinBuildHeight(); y--) {
                pos.setY(y);
                BlockState state = chunk.getBlockState(pos);
                if (state.getLightBlock(level, pos) != 0 || occludes(level, pos.above(), previous, pos, state, Direction.DOWN)) break;
                long key = pos.asLong();
                PanelDaylight old = light.get(key);
                if (old.sky() < 15) {
                    light.put(key, levels[15].withDiffuse(old));
                    queue.enqueue(key);
                }
                previous = state;
            }
        }
        BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
        while (!queue.isEmpty()) {
            long packed = queue.dequeueLong();
            int strength = light.get(packed).sky();
            if (strength <= 1) continue;
            pos.set(packed);
            LevelChunk chunk = loadedChunk(level, chunks, pos);
            if (chunk == null) continue;
            BlockState state = chunk.getBlockState(pos);
            for (Direction direction : DIRECTIONS) {
                next.setWithOffset(pos, direction);
                if (level.isOutsideBuildHeight(next)) continue;
                long key = next.asLong();
                PanelDaylight old = light.get(key);
                if (old.sky() >= strength - 1) continue;
                LevelChunk neighborChunk = loadedChunk(level, chunks, next);
                if (neighborChunk == null) continue;
                BlockState neighbor = neighborChunk.getBlockState(next);
                int candidate = strength - Math.max(1, neighbor.getLightBlock(level, next));
                if (candidate > old.sky() && !occludes(level, pos, state, next, neighbor, direction)) {
                    light.put(key, levels[candidate].withDiffuse(old));
                    queue.enqueue(key);
                }
            }
        }
    }

    private static LevelChunk loadedChunk(Level level, Long2ObjectMap<LevelChunk> chunks, BlockPos pos) {
        long key = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
        if (!chunks.containsKey(key)) {
            // hasChunkAt only tests tickets on the server; getBlockState can still wait for FULL.
            // getChunkNow never waits for generation/light work, including during reconnect.
            chunks.put(key, level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4));
        }
        return chunks.get(key);
    }

    private static boolean occludes(Level level, BlockPos from, BlockState source, BlockPos to, BlockState target, Direction direction) {
        // The panel emits through its underside, regardless of its own solid model.
        return Shapes.faceShapeOccludes(source == null ? Shapes.empty() : LightEngine.getOcclusionShape(level, from, source, direction),
                LightEngine.getOcclusionShape(level, to, target, direction.getOpposite()));
    }

    private static final class Field {
        final LongSet panels = new LongOpenHashSet();
        final Map<Long, Integer> affectedChunks = new ConcurrentHashMap<>();
        final TreeMap<Integer, Integer> sourceHeights = new TreeMap<>();
        volatile int highestAffectedY = Integer.MIN_VALUE;
        Thread ownerThread;
        volatile LightSnapshot snapshot = LightSnapshot.EMPTY;
        LongSet changedSections = new LongOpenHashSet();
        final AtomicLong invalidations = new AtomicLong(1);
        volatile long builtVersion;
        volatile boolean building;
    }
}
