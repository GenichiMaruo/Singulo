package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraControllerBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraSmokeLink;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Exercise the actual GUI and transport, keeping the mouse down until the server and display agree. */
final class CameraSmokeSteering {
    private record Rig(BlockPos controller, BlockPos camera, BlockPos display, boolean sky) {
        void install(ServerLevel level) {
            level.setBlockAndUpdate(camera.north(2), Blocks.RED_CONCRETE.defaultBlockState());
            if (!sky) {
                level.setBlockAndUpdate(camera.east(), Blocks.LIME_CONCRETE.defaultBlockState());
                level.setBlockAndUpdate(camera.west(), Blocks.LIME_CONCRETE.defaultBlockState());
            }
            level.setBlockAndUpdate(camera.south(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(camera, (sky ? SinguloBlocks.PANORAMIC_CAMERA : SinguloBlocks.SECURITY_CAMERA)
                    .get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.NORTH));
            level.setBlockAndUpdate(display, (sky ? SinguloBlocks.ARTIFICIAL_SKY_PANEL : SinguloBlocks.CAMERA_MONITOR)
                    .get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.NORTH));
            level.setBlockAndUpdate(controller, (sky ? SinguloBlocks.SKY_PANEL_CONTROLLER : SinguloBlocks.CAMERA_CONTROLLER)
                    .get().defaultBlockState());
            CameraSmokeLink.set((CameraControllerBlockEntity) level.getBlockEntity(controller), camera, 0);
        }

        Integer yaw(Level level) {
            if (!(level.getBlockEntity(controller) instanceof CameraControllerBlockEntity control)
                    || !camera.equals(control.cameraPos()) || !(level.getBlockEntity(camera) instanceof CameraBlockEntity source)
                    || !level.getBlockState(display).is(sky ? SinguloBlocks.ARTIFICIAL_SKY_PANEL.get() : SinguloBlocks.CAMERA_MONITOR.get())) {
                return null;
            }
            if (sky && source.yaw() != 0) throw new AssertionError("projection moved the panoramic camera");
            return sky ? control.yaw() : source.yaw();
        }

        int savedYaw(ServerLevel level) {
            var owner = level.getBlockEntity(sky ? controller : camera);
            return owner.saveWithoutMetadata(level.registryAccess()).getInt("Yaw");
        }

        boolean displaysAngle(Minecraft mc, int expectedYaw) {
            var group = CameraDisplays.find(mc.level.getBlockEntity(display));
            if (group == null) return false;
            var control = group.controller(mc.level);
            if (control == null || !controller.equals(control.getBlockPos()) || !camera.equals(control.cameraPos())) return false;
            var pixels = CameraSmoke.image(mc, control);
            if (pixels == null) return false;
            if (sky) {
                int front = CameraSmoke.rgb(pixels, pixels.getWidth() / 4, 2);
                int rear = CameraSmoke.rgb(pixels, pixels.getWidth() / 4, pixels.getHeight() - 3);
                return expectedYaw == 0 ? CameraSmoke.red(front) && rear == 0 : front == 0 && CameraSmoke.red(rear);
            }
            int center = CameraSmoke.rgb(pixels, pixels.getWidth() / 2, pixels.getHeight() / 2);
            return expectedYaw == 0 ? CameraSmoke.red(center) : CameraSmoke.green(center);
        }
    }

    private record Angles(Integer camera, Integer projection) {}
    private record Snapshot(long tick, Angles angles, Angles saved) {}
    private enum Stage { READY, DRAGGING, CLOSED }

    private final Rig security, sky;
    private CompletableFuture<Snapshot> pending;
    private Stage stage = Stage.READY;
    private int trial;
    private long closedAt, deadline;
    private int endX, endY;

    CameraSmokeSteering(Minecraft mc) {
        // The first phases use client-only blocks north of the player. These two rigs are server-owned.
        var base = mc.player.blockPosition();
        security = new Rig(base.offset(-1, 1, 2), base.offset(-1, 3, 5), base.offset(-2, 1, 2), false);
        sky = new Rig(base.offset(1, 1, 2), base.offset(1, 3, 5), base.offset(2, 1, 2), true);
        deadline = Util.getMillis() + 5000;
        poll(mc, true);
    }

    private Angles read(Level level) {
        return new Angles(security.yaw(level), sky.yaw(level));
    }

    private void poll(Minecraft mc, boolean install) {
        var server = mc.getSingleplayerServer();
        var result = new CompletableFuture<Snapshot>();
        pending = result;
        server.execute(() -> {
            try {
                var level = server.overworld();
                if (install) {
                    security.install(level);
                    sky.install(level);
                }
                result.complete(new Snapshot(level.getGameTime(), read(level),
                        new Angles(security.savedYaw(level), sky.savedYaw(level))));
            } catch (Throwable error) {
                result.completeExceptionally(error);
            }
        });
    }

    boolean step(Minecraft mc) {
        if (Util.getMillis() > deadline) throw new AssertionError("steering trial " + trial + " " + stage
                + " server=" + pending.getNow(null) + " client=" + read(mc.level));
        if (!pending.isDone()) return false;
        Snapshot server = pending.join();
        Rig rig = trial < 2 ? security : sky;
        boolean apply = trial % 2 == 1;
        int angle = (rig.sky ? 180 : 90) * (apply ? -1 : 1);
        Angles baseline = new Angles(rig.sky ? -90 : 0, 0);
        Angles moved = rig.sky ? new Angles(-90, angle) : new Angles(angle, 0);
        Angles expected = stage == Stage.READY || stage == Stage.CLOSED && !apply ? baseline : moved;
        if (stage == Stage.DRAGGING && (!(mc.screen instanceof CameraControlScreen) || !mc.screen.isDragging())) {
            throw new AssertionError("drag ended before the live update");
        }
        // A lingering preview can report the applied yaw for up to 60 ticks. Check the saved value separately.
        Angles saved = stage == Stage.CLOSED && apply ? moved : baseline;
        if (expected.equals(server.angles) && saved.equals(server.saved)
                && expected.equals(read(mc.level)) && rig.displaysAngle(mc, rig.sky ? expected.projection : expected.camera)) {
            switch (stage) {
                case READY -> {
                    drag(mc, rig, angle);
                    stage = Stage.DRAGGING;
                }
                case DRAGGING -> {
                    Singulo.LOGGER.info("CAMERA_SMOKE held slider: server, client and display pixels agree {}", moved);
                    mc.screen.mouseReleased(endX, endY, 0);
                    click(mc, apply ? "gui.singulo.camera.apply" : "gui.cancel");
                    closedAt = server.tick;
                    stage = Stage.CLOSED;
                }
                case CLOSED -> {
                    if (mc.screen != null) throw new AssertionError("camera control screen still open");
                    // Let release, close and any rollback packets cross the connection before testing persistence.
                    if (server.tick >= closedAt + 6) {
                        Singulo.LOGGER.info("CAMERA_SMOKE {} persisted {}", apply ? "Apply" : "Cancel", expected);
                        if (++trial == 4) return true;
                        stage = Stage.READY;
                        deadline = Util.getMillis() + 5000;
                    }
                }
            }
        }
        poll(mc, false);
        return false;
    }

    private int accessStage;
    private CompletableFuture<Void> policy;

    /** The real server changes the roster while the same receiver and feed are still active. */
    boolean permissions(Minecraft mc) {
        var controller = (CameraControllerBlockEntity) mc.level.getBlockEntity(security.controller);
        var source = (CameraBlockEntity) mc.level.getBlockEntity(security.camera);
        if (policy != null) {
            if (!policy.isDone()) return false;
            policy.join();
            if (!source.displayName().equals("test")) return false;
            if (accessStage == 2) {
                if (source.memberCount() != 1 || !source.canView(mc.player)) return false;
                if (source.canOperate(mc.player)) throw new AssertionError("view permission also allowed control");
                var id = CameraFeeds.remote(security.controller, security.camera);
                if (id.equals(CameraFeeds.black()) || id.equals(CameraFeeds.locked())) return false;
                if (!id.equals(CameraFeeds.snapshot(controller))) throw new AssertionError("missing authorized monitor image");
            } else {
                if (source.memberCount() != 0) return false;
                var lock = CameraFeeds.locked();
                if (source.canView(mc.player) || !lock.equals(CameraFeeds.image(controller))
                        || !lock.equals(CameraFeeds.snapshot(controller))
                        || !lock.equals(CameraFeeds.remote(security.controller, security.camera))
                        || !lock.equals(CameraFeeds.remoteSnapshot(security.controller, security.camera))) {
                    throw new AssertionError("unauthorized camera frame was visible");
                }
                if (accessStage == 3) return true;
            }
        } else {
            CameraAccessScreen.open(source);
            if (mc.screen.children().stream().noneMatch(net.minecraft.client.gui.components.EditBox.class::isInstance))
                throw new AssertionError("camera access screen did not open");
            mc.screen.onClose();
        }
        var server = mc.getSingleplayerServer();
        var viewer = mc.player.getUUID();
        boolean allow = ++accessStage == 2;
        policy = CompletableFuture.runAsync(() -> CameraSmokeLink.roster(server.overworld(), security.camera, viewer, allow), server);
        return false;
    }

    private void drag(Minecraft mc, Rig rig, int angle) {
        CameraControlScreen.open(rig.controller);
        CameraSmokePermit.checkAccessButton(mc);
        var screen = mc.screen;
        var yaw = screen.children().stream().filter(AbstractSliderButton.class::isInstance)
                .map(AbstractSliderButton.class::cast).findFirst().orElseThrow();
        int start = yaw.getX() + yaw.getWidth() / 2;
        endX = yaw.getX() + (angle < 0 ? 1 : yaw.getWidth() - 1);
        endY = yaw.getY() + yaw.getHeight() / 2;
        if (!screen.mouseClicked(start, endY, 0) || !screen.mouseDragged(endX, endY, 0, endX - start, 0)
                || !yaw.getMessage().getString().endsWith(" " + angle + "°")) {
            throw new AssertionError("yaw drag failed: " + yaw.getMessage().getString());
        }
    }

    private static void click(Minecraft mc, String key) {
        String label = Component.translatable(key).getString();
        var button = mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.getMessage().getString().equals(label)).findFirst().orElseThrow();
        if (!mc.screen.mouseClicked(button.getX() + 4, button.getY() + 4, 0)) throw new AssertionError(key);
    }
}
