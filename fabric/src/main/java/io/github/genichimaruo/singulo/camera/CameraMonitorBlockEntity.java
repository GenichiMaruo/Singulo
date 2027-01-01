package io.github.genichimaruo.singulo.camera;

import java.util.ArrayDeque;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** The monitor resolves one adjacent controller from its loaded, coplanar monitor group. */
public final class CameraMonitorBlockEntity extends BlockEntity {
    private static final int MAX_TILES = 64;

    CameraMonitorBlockEntity(BlockEntityType<CameraMonitorBlockEntity> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    boolean usableBy(ServerPlayer viewer) {
        return viewer != null && viewer.isAlive() && !viewer.isRemoved() && !viewer.isSpectator()
                && level instanceof ServerLevel server && viewer.level() == server && !isRemoved()
                && viewer.canInteractWithBlock(worldPosition, 1.0)
                && server.isLoaded(worldPosition) && server.getBlockEntity(worldPosition) == this;
    }

    CameraControllerBlockEntity controller(ServerPlayer viewer) {
        if (!usableBy(viewer)) return null;
        var world = viewer.serverLevel();
        BlockState monitor = getBlockState();
        var axis = monitor.getValue(CameraMonitorBlock.FACING).getAxis();
        var seen = new HashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        seen.add(worldPosition);
        queue.add(worldPosition);
        CameraControllerBlockEntity chosen = null;
        while (!queue.isEmpty()) {
            var pos = queue.removeFirst();
            for (Direction side : Direction.values()) {
                var next = pos.relative(side);
                if (!world.isLoaded(next)) continue;
                BlockState neighbor = world.getBlockState(next);
                if (neighbor.getBlock() instanceof CameraControllerBlock
                        && world.getBlockEntity(next) instanceof CameraControllerBlockEntity controller
                        && controller.hasSelection() && !controller.isRemoved()
                        && (chosen == null || next.compareTo(chosen.getBlockPos()) < 0)) chosen = controller;
                else if (side.getAxis() != axis && monitor == neighbor && seen.add(next)) {
                    if (seen.size() > MAX_TILES) return null;
                    queue.addLast(next);
                }
            }
        }
        return chosen;
    }
}
