package io.github.genichimaruo.singulo.sky;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The server-side artificial-sky branch of the original receiver graph. */
final class ArtificialSkyPower {
    static final long FE_PER_PANEL = 20;
    static final int MAX_NODES = 1 << 20;

    enum Kind { RECEIVER, PANEL, ZERO, CABLE, NONE }

    interface Area {
        /** Null means unavailable; never load or force a chunk during discovery. */
        BlockState loaded(BlockPos pos);
        Kind kind(BlockState state);
        void powered(BlockPos pos, boolean powered);
    }

    record Discovery(List<BlockPos> panels, boolean complete) {}

    private record Entry(BlockPos pos, BlockState state, Kind kind) {}

    static Discovery discover(Area area, BlockPos receiver) {
        return discover(area, receiver, MAX_NODES);
    }

    static Discovery discover(Area area, BlockPos receiver, int maxNodes) {
        var queue = new ArrayDeque<Entry>();
        var visited = new HashSet<BlockPos>();
        var panels = new ArrayList<BlockPos>();
        var state = area.loaded(receiver);
        if (state == null || area.kind(state) != Kind.RECEIVER) return new Discovery(List.of(), true);
        queue.add(new Entry(receiver.immutable(), state, Kind.RECEIVER));
        visited.add(receiver.immutable());
        while (!queue.isEmpty()) {
            var from = queue.remove();
            if (from.kind() == Kind.PANEL || from.kind() == Kind.ZERO) panels.add(from.pos());
            for (var side : Direction.values()) {
                var next = from.pos().relative(side);
                if (!add(area, queue, visited, next, false, side, maxNodes)) return new Discovery(List.of(), false);
                if (from.kind() != Kind.PANEL) continue;
                var face = from.state().getValue(BlockStateProperties.FACING);
                if (side.getAxis() != face.getAxis()
                        && !add(area, queue, visited, from.pos().relative(face).relative(side), true, side, maxNodes))
                    return new Discovery(List.of(), false);
            }
        }
        return new Discovery(List.copyOf(panels), true);
    }

    private static boolean add(Area area, ArrayDeque<Entry> queue, Set<BlockPos> visited,
                               BlockPos pos, boolean corner, Direction side, int maxNodes) {
        if (visited.contains(pos)) return true;
        BlockState state = area.loaded(pos);
        if (state == null) return true;
        Kind kind = area.kind(state);
        // This slice cannot safely arbitrate more than one receiver.
        if (!corner && kind == Kind.RECEIVER) return false;
        if (kind != Kind.PANEL && kind != Kind.ZERO && kind != Kind.CABLE) return true;
        if (corner && (kind != Kind.PANEL || state.getValue(BlockStateProperties.FACING) != side.getOpposite())) return true;
        if (visited.size() >= maxNodes) return false;
        visited.add(pos);
        queue.add(new Entry(pos, state, kind));
        return true;
    }

    static long cost(Area area, BlockPos pos) {
        BlockState state = area.loaded(pos);
        if (state == null) return Long.MAX_VALUE;
        return switch (area.kind(state)) {
            case PANEL -> FE_PER_PANEL;
            case ZERO -> io.github.genichimaruo.singulo.gravity.ZeroGravity.BASE_COST;
            default -> Long.MAX_VALUE;
        };
    }

    /** Pay only whole panels. A detached panel may not spend the retained ingress. */
    static long tick(Area area, Discovery now, List<BlockPos> previous, long available) {
        var paid = new HashSet<BlockPos>();
        long spent = 0;
        if (now.complete()) {
            for (BlockPos pos : now.panels()) {
                long price = cost(area, pos);
                if (price <= available - spent) {
                    spent += price;
                    paid.add(pos);
                }
            }
        }
        for (BlockPos pos : previous) if (!paid.contains(pos)) area.powered(pos, false);
        for (BlockPos pos : now.panels()) if (paid.contains(pos)) area.powered(pos, true);
        return spent;
    }
}
