package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraControllerBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraSmokeLink;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;

/** Check the split terrain build and a connected display larger than 4096 tiles. */
final class CameraSmokeRefresh {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    static void check(ClientLevel level, BlockPos camera) {
        CameraSmokeBuffers.check();
        var monitor = SinguloBlocks.CAMERA_MONITOR.get().defaultBlockState()
                .setValue(DirectionalBlock.FACING, Direction.SOUTH);
        var origin = camera.above(48);
        var marker = origin.north(3);
        // One row per call: a build is spread over frames, but every section must still finish and pick up changes.
        try (var state = new WeaponTransparency.LensLayerState(3); var view = new CameraTerrain(level, origin)) {
            int steps = 0;
            while (!view.ready()) {
                view.update(1, 0);
                if (++steps > 4000) throw new AssertionError("terrain never finished");
            }
            if (steps < 100) throw new AssertionError("terrain build was not split: " + steps);
            if (view.pending(2)) throw new AssertionError("unchanged terrain is rebuilt");
            level.setBlock(marker, monitor, FLAGS);
            view.invalidate(marker.getX() >> 4, marker.getY() >> 4, marker.getZ() >> 4);
            if (view.pending(2)) throw new AssertionError("section rebuilt without a pause");
            var tile = level.getBlockEntity(marker);
            long later = 1 + CameraTerrain.REFRESH_MS;
            for (int i = 0; view.pending(later); i++) {
                view.update(later, 0);
                if (i > 16) throw new AssertionError("one change rebuilt more than one section");
            }
            if (tile == null || !view.objects().contains(tile)) throw new AssertionError("stale terrain");
            level.setBlock(marker, Blocks.AIR.defaultBlockState(), FLAGS);
            view.invalidateColumn(marker.getX() >> 4, marker.getZ() >> 4);
            view.update(later + CameraTerrain.REFRESH_MS, Long.MAX_VALUE);
            if (!view.objects().isEmpty() || !view.ready()) throw new AssertionError("removed monitor is still captured");
        } finally {
            level.setBlock(marker, Blocks.AIR.defaultBlockState(), FLAGS);
        }

        // Keep all 4100 tiles in the already loaded columns, above the rest of the test scene.
        var start = new BlockPos(camera.getX() - 8, level.getMaxBuildHeight() - 205, camera.getZ());
        var end = start.offset(19, 204, 0);
        var control = start.west();
        try {
            for (var pos : BlockPos.betweenClosed(start, end)) level.setBlock(pos, monitor, FLAGS);
            level.setBlock(control, SinguloBlocks.CAMERA_CONTROLLER.get().defaultBlockState(), FLAGS);
            var controller = (CameraControllerBlockEntity) level.getBlockEntity(control);
            CameraSmokeLink.set(controller, camera, 0);
            for (var first : new BlockPos[]{start, end}) {
                CameraDisplays.clear();
                var group = CameraDisplays.find(level.getBlockEntity(first));
                if (group == null || group.controller(level) != controller || group.maxX - group.minX != 19
                        || group.maxY - group.minY != 204 || CameraDisplays.find(level.getBlockEntity(start)) != group
                        || CameraDisplays.find(level.getBlockEntity(end)) != group) {
                    throw new AssertionError("split monitor wall from " + first);
                }
            }
        } finally {
            for (var pos : BlockPos.betweenClosed(start, end)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
            level.setBlock(control, Blocks.AIR.defaultBlockState(), FLAGS);
            CameraDisplays.clear();
        }
        Singulo.LOGGER.info("CAMERA_SMOKE terrain is built row by row and only changed sections are rebuilt, 4100 tiles share one controller");
    }
}
