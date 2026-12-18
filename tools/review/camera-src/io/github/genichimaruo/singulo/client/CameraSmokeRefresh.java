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

/** Reproduce synchronized feeds and a connected display larger than 4096 tiles. */
final class CameraSmokeRefresh {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    static void check(ClientLevel level, BlockPos camera) {
        var monitor = SinguloBlocks.CAMERA_MONITOR.get().defaultBlockState()
                .setValue(DirectionalBlock.FACING, Direction.SOUTH);
        var origin = camera.above(48);
        var marker = origin.north(3);
        var views = new CameraTerrain[9];
        for (int i = 0; i < views.length; i++) views[i] = new CameraTerrain();
        try (var state = new WeaponTransparency.LensLayerState(3)) {
            // At 100 FPS a 125 ms interval lands on every 13th frame. One feed runs per frame.
            for (int round = 0; round < 24; round++) {
                if (round == 8) level.setBlock(marker, monitor, FLAGS);
                for (int i = 0; i < views.length; i++) {
                    views[i].update(level, origin.offset(i - 4, 0, 0), 1 + 130L * round + 10L * i);
                }
            }
            var tile = level.getBlockEntity(marker);
            for (int i = 0; i < views.length; i++) {
                if (tile == null || !views[i].objects().contains(tile)) throw new AssertionError("stale terrain " + i);
            }
        } finally {
            for (var view : views) view.close();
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
        Singulo.LOGGER.info("CAMERA_SMOKE all nine terrain buffers refreshed, 4100 tiles share one controller");
    }
}
