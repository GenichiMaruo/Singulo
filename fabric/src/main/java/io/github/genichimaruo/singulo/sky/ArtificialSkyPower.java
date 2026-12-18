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

    enum Kind { RECEIVER, PANEL, CABLE, NONE }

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
            if (from.kind() == Kind.PANEL) panels.add(from.pos());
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
        if (kind != Kind.PANEL && kind != Kind.CABLE) return true;
        if (corner && (kind != Kind.PANEL || state.getValue(BlockStateProperties.FACING) != side.getOpposite())) return true;
        if (visited.size() >= maxNodes) return false;
        visited.add(pos);
        queue.add(new Entry(pos, state, kind));
        return true;
    }

    /** Apply one receiver tick with a fixed FE receipt. No carried energy or freely restored lit state. */
    static long tick(Area area, Discovery now, List<BlockPos> previous, long available) {
        int affordable = now.complete() ? (int) Math.min(now.panels().size(), Math.max(0, available) / FE_PER_PANEL) : 0;
        var paid = new HashSet<BlockPos>(now.panels().subList(0, affordable));
        for (BlockPos pos : previous) if (!paid.contains(pos)) area.powered(pos, false);
        for (BlockPos pos : now.panels()) area.powered(pos, paid.contains(pos));
        return FE_PER_PANEL * affordable;
    }
}
