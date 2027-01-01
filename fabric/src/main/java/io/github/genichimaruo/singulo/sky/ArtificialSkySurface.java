package io.github.genichimaruo.singulo.sky;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import static io.github.genichimaruo.singulo.sky.ArtificialSkyBlocks.FACING;
import static io.github.genichimaruo.singulo.sky.ArtificialSkyBlocks.SKY;

/** Sky selection follows projection surfaces and dedicated cables, not the power graph. */
final class ArtificialSkySurface {
    private static final Direction[] SIDES = Direction.values();

    private ArtificialSkySurface() {}

    static boolean change(ServerLevel level, BlockPos start, Predicate<BlockPos> mayChange,
                          ArtificialSkyBlocks.Sky requested, int maxNodes) {
        var visited = new HashSet<BlockPos>();
        var pending = new ArrayDeque<BlockPos>();
        var panels = new ArrayList<BlockPos>();
        start = start.immutable();
        if (maxNodes < 1 || usable(level, start, mayChange) == null) return false;
        visited.add(start);
        pending.add(start);
        var selected = requested;
        while (!pending.isEmpty()) {
            var pos = pending.removeFirst();
            var state = level.getBlockState(pos);
            boolean panel = state.is(ArtificialSkyBlocks.panel);
            if (panel) {
                panels.add(pos);
                if (selected == null && !pos.equals(start)) selected = state.getValue(SKY);
            }
            for (var side : SIDES) {
                var adjacent = pos.relative(side);
                var target = usable(level, adjacent, mayChange);
                if (target != null && (target.is(ArtificialSkyBlocks.cable) || !panel
                        || (side.getAxis() != state.getValue(FACING).getAxis()
                            && target.getValue(FACING) == state.getValue(FACING)))) {
                    if (!enqueue(adjacent, visited, pending, maxNodes)) return false;
                }
                if (!panel || side.getAxis() == state.getValue(FACING).getAxis()) continue;
                var corner = pos.relative(state.getValue(FACING)).relative(side);
                var cornerState = usable(level, corner, mayChange);
                if (cornerState != null && cornerState.is(ArtificialSkyBlocks.panel)
                        && cornerState.getValue(FACING) == side.getOpposite()
                        && !enqueue(corner, visited, pending, maxNodes)) return false;
            }
        }
        if (selected == null) return false;
        for (var pos : panels) {
            var state = level.getBlockState(pos);
            if (state.is(ArtificialSkyBlocks.panel) && state.getValue(SKY) != selected) {
                level.setBlock(pos, state.setValue(SKY, selected), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
        return true;
    }

    private static BlockState usable(ServerLevel level, BlockPos pos, Predicate<BlockPos> mayChange) {
        if (level.isOutsideBuildHeight(pos) || !level.isLoaded(pos)) return null;
        var state = level.getBlockState(pos);
        return (state.is(ArtificialSkyBlocks.panel) || state.is(ArtificialSkyBlocks.cable)) && mayChange.test(pos)
                ? state : null;
    }

    private static boolean enqueue(BlockPos pos, HashSet<BlockPos> visited, ArrayDeque<BlockPos> pending, int maxNodes) {
        if (visited.contains(pos)) return true;
        if (visited.size() >= maxNodes) return false;
        visited.add(pos);
        pending.addLast(pos);
        return true;
    }
}
