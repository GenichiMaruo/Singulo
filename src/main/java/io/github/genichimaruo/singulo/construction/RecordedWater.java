package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

/** 同じ高さでつながる水源と含水建材。囲いを完成させてから、岸から注水する。 */
final class RecordedWater {
    private final Set<BlockPos> cells = new LinkedHashSet<>();
    private final Set<BlockPos> rim = new LinkedHashSet<>();
    private RecordedWater() {}

    Set<BlockPos> shore() { return java.util.Collections.unmodifiableSet(rim); }

    static boolean logged(BlockState state) {
        return state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)
                && state.getFluidState().is(Fluids.WATER);
    }

    static BlockState dry(BlockState state) {
        return state.setValue(BlockStateProperties.WATERLOGGED, false);
    }

    static boolean source(@Nullable BlockState state) {
        return state != null && (state.is(Blocks.WATER) && state.getFluidState().isSource() || logged(state));
    }

    /** 水を入れる前の正しい建材か、池の中で隣の水源から生じた流水だけを施工途中として扱う。 */
    static boolean partial(BlockState want, BlockState have) {
        if (want.is(Blocks.WATER)) return have.is(Blocks.WATER) && !have.getFluidState().isSource();
        return logged(want) && RecordedPlacement.matches(dry(want), have);
    }

    static boolean enclosed(BlockPos pos, int bottom, Function<BlockPos, BlockState> lookup,
                            Map<BlockPos, Boolean> cache) {
        return enclosed(pos, bottom, lookup, cache, null);
    }

    /** 横に連なる池を一度だけ走査する。下の池が開いている場合は上の池にも注水しない。 */
    static boolean enclosed(BlockPos pos, int bottom, Function<BlockPos, BlockState> lookup,
                            Map<BlockPos, Boolean> cache, @Nullable Map<BlockPos, RecordedWater> pools) {
        var known = cache.get(pos);
        if (known != null) return known;
        if (pos.getY() < bottom || (long) pos.getY() - bottom >= RecordedStructure.MAX_SIDE) return false;
        var pool = new RecordedWater();
        var queue = new ArrayDeque<BlockPos>();
        pool.cells.add(pos.immutable());
        queue.add(pos);
        boolean sealed = true;
        while (!queue.isEmpty()) {
            var cell = queue.removeFirst();
            var state = lookup.apply(cell);
            if (!source(state) || RecordedPlacement.manual(state)) sealed = false;
            for (var side : Direction.Plane.HORIZONTAL) {
                var next = cell.relative(side);
                var wall = lookup.apply(next);
                if (source(wall)) {
                    if (pool.cells.add(next)) queue.addLast(next);
                    if (pool.cells.size() > RecordedStructure.MAX_SIDE * RecordedStructure.MAX_SIDE) return false;
                } else {
                    pool.rim.add(next);
                    if (!RecordedPlacement.solid(next, wall, side.getOpposite())) sealed = false;
                }
            }
            if (cell.getY() == bottom) continue;
            var down = cell.below();
            var below = lookup.apply(down);
            if (source(below) ? !enclosed(down, bottom, lookup, cache, pools)
                    : !RecordedPlacement.solid(down, below, Direction.UP)) sealed = false;
        }
        for (var cell : pool.cells) {
            cache.put(cell, sealed);
            if (sealed && pools != null) pools.put(cell, pool);
        }
        return sealed;
    }

    /** 足場や一時的な障害物を壁・底にしない。ひとつでも欠けている間は全体を乾いたままにする。 */
    boolean ready(Level level, ConstructionPlan plan) {
        for (var p : cells) {
            if (!LoadedChunks.at(level, p) || level.environmentAttributes().getValue(
                    net.minecraft.world.attribute.EnvironmentAttributes.WATER_EVAPORATES, p)) return false;
            var want = plan.part(p);
            var have = level.getBlockState(p);
            if (want.is(Blocks.WATER)) {
                if (!have.isAir() && !have.is(Blocks.WATER)) return false;
            } else if (!partial(want, have) && !RecordedPlacement.matches(want, have)) return false;
            for (var side : Direction.Plane.HORIZONTAL) {
                var wall = p.relative(side);
                if (cells.contains(wall)) continue;
                if (!LoadedChunks.at(level, wall) || !plan.matches(level, wall)
                        || !solid(level, wall, side.getOpposite())) return false;
            }
            var down = p.below();
            if (!LoadedChunks.at(level, down)) return false;
            if (p.getY() > plan.low.getY() && !plan.matches(level, down)) return false;
            if (!solid(level, down, Direction.UP)
                    && !(source(plan.part(down)) && source(level.getBlockState(down)))) return false;
        }
        return true;
    }

    private static boolean solid(Level level, BlockPos p, Direction face) {
        var state = level.getBlockState(p);
        return !(state.getBlock() instanceof ConstructionScaffoldBlock) && state.getFluidState().isEmpty()
                && state.isFaceSturdy(level, p, face);
    }

    /** 流れ込む先も含めて保護を確認。承認前は隣を更新せず、拒否時は流水や元の乾いた建材に戻す。 */
    boolean fill(ServerLevel level, ConstructionPlan plan, BlockPos pos, Player actor) {
        if (!cells.contains(pos) || !ready(level, plan) || level.captureBlockSnapshots || level.restoringBlockSnapshots) return false;
        for (var cell : cells) {
            if (!level.isInWorldBounds(cell) || !level.getWorldBorder().isWithinBounds(cell)
                    || !level.mayInteract(actor, cell) || ShieldTowerBlockEntity.locked(level, cell, actor)) return false;
        }
        var want = plan.part(pos);
        var have = level.getBlockState(pos);
        if (!partial(want, have) && !(have.isAir() && want.is(Blocks.WATER))) return false;
        // 既設品は水没フラグだけを変更。再設置や内部データの初期化をしない。
        var wet = want.is(Blocks.WATER) ? want : have.setValue(BlockStateProperties.WATERLOGGED, true);
        var snapshot = BlockSnapshot.create(level.dimension(), level, pos);
        int flags = Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
        boolean approved = false;
        try {
            if (!level.setBlock(pos, wet, flags) || EventHooks.onBlockPlace(actor, snapshot, Direction.UP)
                    || level.getBlockState(pos) != wet || !ready(level, plan)) return false;
            approved = true;
        } finally {
            if (!approved && level.getBlockState(pos) == wet) {
                level.restoringBlockSnapshots = true;
                try {
                    snapshot.restore(flags | Block.UPDATE_CLIENTS);
                } finally {
                    level.restoringBlockSnapshots = false;
                }
            }
        }
        level.markAndNotifyBlock(pos, level.getChunkAt(pos), have, wet, Block.UPDATE_ALL, Block.UPDATE_LIMIT);
        level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return true;
    }
}
