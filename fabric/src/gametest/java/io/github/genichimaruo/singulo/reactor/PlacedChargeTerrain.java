package io.github.genichimaruo.singulo.reactor;

import io.github.genichimaruo.singulo.fabric.ShieldTower;
import io.github.genichimaruo.singulo.ruin.lab.PressureHullBlock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Loaded-only terrain backend for the placed charge, not thrown charges or Penrose. */
public final class PlacedChargeTerrain {
    private record Removal(ServerLevel level, BlockPos pos, boolean ejectsAbove) {}
    private static final ThreadLocal<Removal> REMOVING = new ThreadLocal<>();

    private PlacedChargeTerrain() {}

    enum Phase { SWALLOW, FINAL_WAVE }

    /** One bounded terrain phase. A denied cell counts against the budget, but is never edited. */
    static final class Wave {
        private final ServerLevel level;
        private final List<BlockPos> cells;
        private final int perTick;
        private int cursor;

        Wave(ServerLevel level, List<BlockPos> planned, int pellets, Phase phase) {
            this.level = level;
            cells = List.copyOf(planned);
            int duration = phase == Phase.SWALLOW ? ChargeYield.swallowTicks(pellets) : ChargeYield.blastTicks(pellets);
            perTick = Math.min(4096, Math.max(1, (cells.size() + duration - 1) / duration));
        }

        boolean advance(Predicate<BlockPos> allowed, long deadlineNanos) {
            int end = Math.min(cells.size(), cursor + perTick);
            while (cursor < end) {
                if (deadlineNanos != Long.MAX_VALUE && System.nanoTime() - deadlineNanos >= 0) break;
                erase(level, cells.get(cursor++), allowed);
            }
            return cursor == cells.size();
        }
    }

    static List<BlockPos> collect(ServerLevel level, Vec3 center, int pellets, Phase phase) {
        var scan = new TerrainScan(level, center, pellets, phase);
        scan.advance(Integer.MAX_VALUE, Long.MAX_VALUE);
        return scan.result();
    }

    /** Resumable, loaded-only scan. No chunk reference survives an advance call. */
    static final class TerrainScan {
        private final ServerLevel level;
        private final Vec3 center;
        private final double radius;
        private final Predicate<BlockPos> scanScope;
        private final BlockPos min;
        private final BlockPos max;
        private final List<List<BlockPos>> shells = new ArrayList<>();
        private int cx;
        private int cz;
        private Iterator<BlockPos> cells = Collections.emptyIterator();
        private boolean finished;
        private List<BlockPos> result;

        TerrainScan(ServerLevel level, Vec3 center, int pellets, Phase phase) {
            this(level, center, pellets, phase, pos -> true);
        }

        TerrainScan(ServerLevel level, Vec3 center, int pellets, Phase phase, Predicate<BlockPos> scanScope) {
            this.scanScope = scanScope;
            this.level = level;
            this.center = center;
            radius = phase == Phase.SWALLOW ? ChargeYield.swallowRadius(pellets) : ChargeYield.blastRadius(pellets);
            min = BlockPos.containing(center.add(-radius, -radius, -radius));
            max = BlockPos.containing(center.add(radius, radius, radius));
            cx = min.getX() >> 4;
            cz = min.getZ() >> 4;
            finished = min.getY() >= level.getMaxBuildHeight() || max.getY() < level.getMinBuildHeight();
            for (int i = 0; i <= radius / 0.25; i++) shells.add(new ArrayList<>());
        }

        /** Opening a chunk, skipping a missing chunk and inspecting a cell consume budget. */
        boolean advance(int budget, long deadlineNanos) {
            net.minecraft.world.level.chunk.LevelChunk chunk = null;
            while (!finished && budget > 0) {
                if (deadlineNanos != Long.MAX_VALUE && System.nanoTime() - deadlineNanos >= 0) break;
                if (chunk == null) {
                    chunk = level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null) {
                        budget--;
                        nextChunk();
                        continue;
                    }
                    if (!cells.hasNext()) {
                        budget--;
                        cells = BlockPos.betweenClosed(
                            Math.max(min.getX(), cx << 4), Math.max(min.getY(), level.getMinBuildHeight()),
                            Math.max(min.getZ(), cz << 4), Math.min(max.getX(), (cx << 4) + 15),
                            Math.min(max.getY(), level.getMaxBuildHeight() - 1), Math.min(max.getZ(), (cz << 4) + 15))
                            .iterator();
                        if (budget == 0) break;
                    }
                }
                BlockPos pos = cells.next();
                budget--;
                double distance = scanScope.test(pos) ? effectiveDistance(pos, center) : Double.POSITIVE_INFINITY;
                if (distance <= radius) {
                    var state = chunk.getBlockState(pos);
                    if (!state.isAir() && state.getDestroySpeed(level, pos) >= 0 && !PressureHullBlock.isSealed(state))
                        shells.get((int) (distance / 0.25)).add(pos.immutable());
                }
                if (!cells.hasNext()) {
                    nextChunk();
                    chunk = null;
                }
            }
            return finished;
        }

        private void nextChunk() {
            cells = Collections.emptyIterator();
            if (++cz > (max.getZ() >> 4)) {
                cz = min.getZ() >> 4;
                if (++cx > (max.getX() >> 4)) finished = true;
            }
        }

        List<BlockPos> result() {
            if (!finished) throw new IllegalStateException("Terrain scan is not finished");
            if (result == null) {
                List<BlockPos> found = new ArrayList<>();
                shells.forEach(found::addAll);
                result = List.copyOf(found);
                shells.clear();
            }
            return result;
        }
    }

    private static double effectiveDistance(BlockPos pos, Vec3 center) {
        return Math.sqrt(pos.distToCenterSqr(center)) * (1 + 0.12 * (Mth.murmurHash3Mixer(pos.hashCode()) & 0xFF) / 255.0);
    }

    /** Apply a previously planned cell after checking the current protection and state. */
    static boolean erase(ServerLevel level, BlockPos pos, Predicate<BlockPos> allowed) {
        if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)
                || !level.isLoaded(pos) || !allowed.test(pos) || ShieldTower.protectsTerrain(level, pos)) return false;
        var state = level.getBlockState(pos);
        if (state.isAir() || state.getDestroySpeed(level, pos) < 0 || PressureHullBlock.isSealed(state)) return false;
        // The full LostSupport cascade is not ported yet. Conservatively keep supports
        // next to fragile blocks instead of destroying an unclaimed attachment.
        for (Direction side : Direction.values()) {
            BlockPos neighbor = pos.relative(side);
            if (!level.isLoaded(neighbor)) return false;
            var adjacent = level.getBlockState(neighbor);
            if (!adjacent.isAir() && !adjacent.isCollisionShapeFullBlock(level, neighbor)
                    && !(adjacent.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock)) return false;
        }
        Removal outer = REMOVING.get();
        REMOVING.set(new Removal(level, pos, state.is(Blocks.LECTERN) || state.is(Blocks.JUKEBOX)));
        try {
            return level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        } finally {
            if (outer == null) REMOVING.remove();
            else REMOVING.set(outer);
        }
    }

    /** Only intercept fresh drops synchronously emitted by this removal. */
    public static boolean suppressDrop(ServerLevel level, Entity entity) {
        Removal current = REMOVING.get();
        if (current == null || current.level != level || !(entity instanceof ItemEntity || entity instanceof ExperienceOrb))
            return false;
        BlockPos at = entity.blockPosition();
        return at.equals(current.pos) || current.ejectsAbove && at.equals(current.pos.above());
    }
}
