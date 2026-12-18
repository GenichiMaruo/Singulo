package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraControllerBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraSmokeLink;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Only the two observing cameras can see the front of this monitor. Never request its remote source here. */
final class CameraSmokeMonitors {
    private enum Stage { FIRST, SWAPPED, SELF, DRAIN, IDLE, WAKE, RECONNECTED, REMOVED }
    private record Strip(int left, int right, int marker) {
        boolean colors(boolean swapped) {
            int red = swapped ? right : left, blue = swapped ? left : right;
            return CameraSmoke.red(red) && (blue >>> 16) > (blue & 255) + 3;
        }

        boolean black() { return left == 0 && right == 0; }
    }

    private final ClientLevel level;
    private final BlockPos screen, source;
    private final CameraControllerBlockEntity nested, regular, dome;
    private Stage stage = Stage.FIRST;
    private long since = Util.getMillis();

    CameraSmokeMonitors(Minecraft mc) {
        level = mc.level;
        BlockPos base = mc.player.blockPosition();
        screen = base.offset(0, 7, 5);
        source = base.offset(10, 20, -9);
        camera(source, false);
        wall(false);
        for (int x = -2; x <= 2; x++) {
            for (int y = -1; y <= 1; y++) {
                level.setBlock(screen.offset(x, y, 0), SinguloBlocks.CAMERA_MONITOR.get().defaultBlockState()
                        .setValue(BlockStateProperties.FACING, Direction.SOUTH), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
        markers(Blocks.LIME_CONCRETE);
        nested = controller(screen.below(2), source, false);
        BlockPos a = screen.offset(-1, 0, 6), b = screen.offset(1, 0, 6);
        camera(a, false);
        camera(b, true);
        regular = controller(a.above(2), a, false);
        dome = controller(b.above(2), b, true);
        CameraDisplays.clear();
    }

    private void put(BlockPos pos, Block block) {
        level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private void camera(BlockPos pos, boolean sky) {
        put(pos.south(), Blocks.STONE);
        level.setBlock(pos, (sky ? SinguloBlocks.PANORAMIC_CAMERA : SinguloBlocks.SECURITY_CAMERA).get()
                .defaultBlockState().setValue(BlockStateProperties.FACING, Direction.NORTH),
                Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private CameraControllerBlockEntity controller(BlockPos pos, BlockPos camera, boolean sky) {
        put(pos, (sky ? SinguloBlocks.SKY_PANEL_CONTROLLER : SinguloBlocks.CAMERA_CONTROLLER).get());
        var control = (CameraControllerBlockEntity) level.getBlockEntity(pos);
        CameraSmokeLink.set(control, camera, 0);
        return control;
    }

    private void wall(boolean swapped) {
        for (int x = -2; x <= 2; x++) {
            for (int y = -1; y <= 1; y++) {
                put(source.offset(x, y, -3), (x < 0) != swapped ? Blocks.RED_CONCRETE : Blocks.LIGHT_BLUE_CONCRETE);
            }
        }
    }

    private void markers(Block block) {
        put(screen.west(3), block);
        put(screen.east(3), block);
    }

    private void advance(Stage next) {
        Singulo.LOGGER.info("CAMERA_SMOKE nested monitor passed {}", stage);
        stage = next;
        since = Util.getMillis();
    }

    boolean step(Minecraft mc) {
        if (mc.gameRenderer.getMainCamera().getPosition().z >= screen.getZ()) {
            throw new AssertionError("test monitor faces the player");
        }
        long elapsed = Util.getMillis() - since;
        if (stage == Stage.DRAIN) {
            // Let the last request drain before changing the scene. A self-reference cannot keep it alive.
            if (elapsed >= 400) {
                markers(Blocks.RED_CONCRETE);
                advance(Stage.IDLE);
            }
            return false;
        }
        if (stage == Stage.IDLE && elapsed < 1600) return false;
        var a = CameraSmoke.image(mc, regular);
        var b = CameraSmoke.image(mc, dome);
        if (a == null || b == null) {
            if (stage != Stage.FIRST || elapsed > 4000) throw new AssertionError("missing observer in " + stage);
            return false;
        }
        // x=-1 and +1 on the screen. The observers are six blocks south, one block either side of center.
        // The outer markers are x=-3 for the perspective view and +3 for the upper sky disk.
        var view = new Strip(CameraSmoke.rgb(a, 160, 90), CameraSmoke.rgb(a, 222, 90), CameraSmoke.rgb(a, 98, 90));
        var sky = new Strip(CameraSmoke.rgb(b, 84, 14), CameraSmoke.rgb(b, 128, 7), CameraSmoke.rgb(b, 172, 14));
        if (elapsed > 4500) throw new AssertionError("nested monitor " + stage + " " + view + " " + sky);
        boolean lime = CameraSmoke.green(view.marker) && CameraSmoke.green(sky.marker);
        boolean red = CameraSmoke.red(view.marker) && CameraSmoke.red(sky.marker);
        switch (stage) {
            case FIRST -> {
                if (lime && view.colors(false) && sky.colors(false)) {
                    wall(true);
                    advance(Stage.SWAPPED);
                }
            }
            case SWAPPED -> {
                if (lime && view.colors(true) && sky.colors(true)) {
                    CameraSmokeLink.set(nested, regular.cameraPos(), 0);
                    advance(Stage.SELF);
                }
            }
            case SELF -> {
                // The middle of this observer now sees its own previous left-hand lime marker on the monitor.
                if (lime && CameraSmoke.green(view.left)) advance(Stage.DRAIN);
            }
            case IDLE -> {
                if (!lime) throw new AssertionError("self-link kept capturing off screen " + view + " " + sky);
                advance(Stage.WAKE);
            }
            case WAKE -> {
                if (red) {
                    CameraSmokeLink.set(nested, source, 0);
                    advance(Stage.RECONNECTED);
                }
            }
            case RECONNECTED -> {
                if (red && view.colors(true) && sky.colors(true)) {
                    put(source, Blocks.AIR);
                    advance(Stage.REMOVED);
                }
            }
            case REMOVED -> {
                if (red && view.black() && sky.black()) {
                    Singulo.LOGGER.info("CAMERA_SMOKE nested monitor passed REMOVED on both cameras");
                    return true;
                }
            }
            default -> throw new AssertionError(stage);
        }
        return false;
    }
}
