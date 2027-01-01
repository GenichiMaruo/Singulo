package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.camera.CameraBlock;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraControllerRegistration;
import io.github.genichimaruo.singulo.client.CameraControlScreen;
import io.github.genichimaruo.singulo.client.AuthorizedMonitorPixelProbe;
import io.github.genichimaruo.singulo.client.ContinuousMonitorTrial;
import io.github.genichimaruo.singulo.client.MonitorSurfaceTrial;
import io.github.genichimaruo.singulo.fabric.client.CameraTransportClient;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Disposable integrated-client evidence for the stock control screen and real Fabric packet path. */
public final class ClientCameraControllerProbe {
    private static final Logger LOG = LoggerFactory.getLogger(ClientCameraControllerProbe.class);
    private static final int EDIT_TIMEOUT_TICKS = 100;
    private static final String WORLD = "singulo-camera-controller-probe";
    private static final String IMAGE = "singulo-camera-controller-controls.png";
    private static final BlockPos CONTROL = new BlockPos(0, 80, 0);
    private static final BlockPos MONITOR = CONTROL.east();
    private static final BlockPos SOURCE = CONTROL.east(4);

    private enum Stage { TITLE, JOIN, READY, SCREEN, AIMED, APPLIED, MONITOR, FRAME,
        SCENE, IDLE, RESUME, ROTATED, RESTORED, REVOKED, REVISIT, RECAPTURE, REOPEN, UNLINK, DONE, LEAVING }

    private Stage stage = Stage.TITLE;
    private int age;
    private final ContinuousMonitorTrial trial = Boolean.getBoolean("singulo.fabric.probeContinuousMonitor")
            ? new ContinuousMonitorTrial() : null;
    private final AuthorizedMonitorPixelProbe monitorPixels = Boolean.getBoolean("singulo.fabric.probeMonitorPixels")
            ? new AuthorizedMonitorPixelProbe(MONITOR, trial) : null;
    private final MonitorSurfaceTrial scene = Boolean.getBoolean("singulo.fabric.probeMonitorScene")
            ? new MonitorSurfaceTrial() : null;
    private boolean captured;
    private boolean monitorSceneChanged;
    private CompletableFuture<Void> serverTask = CompletableFuture.completedFuture(null);

    public ClientCameraControllerProbe() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof CameraControlScreen)) return;
            if (stage == Stage.SCREEN || stage == Stage.REOPEN) checkSnapshotClock(client);
            ScreenEvents.afterRender(screen).register((s, g, x, y, tick) -> {
                if (stage == Stage.AIMED && !captured) {
                    g.flush();
                    Screenshot.grab(client.gameDirectory, IMAGE, client.getMainRenderTarget(),
                            text -> LOG.info("Screenshot: {}", text.getString()));
                    captured = true;
                }
            });
        });
    }

    // OPEN initializes the real screen synchronously. Check the actual reply before
    // any client tick can mask a one-tick correction. Never change the server clock.
    private void checkSnapshotClock(Minecraft client) {
        var level = client.level;
        var opened = CameraTransportClient.controller();
        require(opened != null && opened.snapshot() != null, "Missing OPEN snapshot at screen init");
        long now = level.getGameTime();
        try {
            level.setGameTime(now - 1);
            require(level.getGameTime() == now - 1 && opened.equals(CameraTransportClient.controller()),
                    "A one-tick time correction hid the controller snapshot");
        } finally {
            level.setGameTime(now);
        }
        LOG.info("SINGULO_CONTROL_CLOCK_OK stage={} correction=-1 linked={}", stage, opened.snapshot().linked());
    }

    public void tick(Minecraft client) {
        if (stage != Stage.LEAVING && ++age > 1200) {
            String details = stage == Stage.FRAME && monitorPixels != null
                    ? " sceneChanged=" + monitorSceneChanged + " " + monitorPixels.diagnostics(client, SOURCE) : "";
            if (trial != null) details += " " + trial.summary();
            throw new IllegalStateException("Camera probe timed out at " + stage + details);
        }
        var screen = client.screen instanceof CameraControlScreen controls ? controls : null;
        var data = CameraTransportClient.controller();
        switch (stage) {
            case TITLE -> {
                if (!(client.screen instanceof TitleScreen title) || client.getOverlay() != null || age < 60) return;
                require(!client.getLevelSource().levelExists(WORLD), "Camera probe world must be fresh");
                try {
                    Files.deleteIfExists(image(client));
                } catch (IOException e) {
                    throw new IllegalStateException("Could not clean old camera probe screenshot", e);
                }
                advance(Stage.JOIN);
                client.createWorldOpenFlows().createFreshLevel(WORLD,
                        new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                                new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(123L, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), title);
            }
            case JOIN -> {
                if (!inWorld(client)) return;
                onServer(client, world -> {
                    world.setBlockAndUpdate(CONTROL.below(), Blocks.STONE.defaultBlockState());
                    world.setBlockAndUpdate(CONTROL.south().below(), Blocks.STONE.defaultBlockState());
                    world.setBlockAndUpdate(MONITOR.below(), Blocks.STONE.defaultBlockState());
                    world.setBlockAndUpdate(SOURCE.below(), Blocks.STONE.defaultBlockState());
                    world.setBlockAndUpdate(CONTROL, CameraControllerRegistration.CONTROLLER.defaultBlockState());
                    var monitor = CameraControllerRegistration.MONITOR.defaultBlockState();
                    if (monitorPixels != null) monitor = monitor.setValue(CameraBlock.FACING, Direction.SOUTH);
                    world.setBlockAndUpdate(MONITOR, monitor);
                    world.setBlockAndUpdate(SOURCE, SinguloFabric.SECURITY_CAMERA.defaultBlockState()
                            .setValue(CameraBlock.FACING, monitorPixels == null ? Direction.UP : Direction.NORTH));
                    if (monitorPixels != null) {
                        // A broad, distinct wall is visible east of north at the saved 45-degree pose.
                        for (int y = 75; y <= 85; y++)
                            for (int x = SOURCE.getX() + 1; x <= SOURCE.getX() + 15; x++)
                                world.setBlockAndUpdate(new BlockPos(x, y, -6), Blocks.LIME_CONCRETE.defaultBlockState());
                        // Prevent world geometry behind the monitor from satisfying the pixel assertion.
                        world.setBlockAndUpdate(MONITOR.north(), Blocks.BLACK_CONCRETE.defaultBlockState());
                        world.setBlockAndUpdate(MONITOR.south(2).below(), Blocks.STONE.defaultBlockState());
                        world.setDayTime(6000);
                    }
                    if (monitorPixels == null) world.players().getFirst().teleportTo(0.5, 80, 1.5);
                    else world.players().getFirst().teleportTo(1.5, 80, 2.5);
                });
                advance(Stage.READY);
            }
            case READY -> {
                if (!done() || !inWorld(client) || !client.level.getBlockState(CONTROL).is(CameraControllerRegistration.CONTROLLER)
                        || !client.level.getBlockState(MONITOR).is(CameraControllerRegistration.MONITOR)
                        || client.player.distanceToSqr(Vec3.atCenterOf(CONTROL)) >= 9) return;
                // Avoid opening the pixel session during initial world time and chunk synchronization.
                if (monitorPixels != null && client.player.tickCount < 60) return;
                // Wait for the real join grant and leave it in place. Both devices require an empty hand.
                var inventory = client.player.getInventory();
                var book = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(SinguloFabric.id("handbook"));
                require(book instanceof io.github.genichimaruo.singulo.item.HandbookItem, "Missing registered Handbook");
                if (inventory.countItem(book) == 0) return;
                require(inventory.countItem(book) == 1, "Duplicate first-join Handbook");
                if (client.player.getMainHandItem().is(book)) {
                    int empty = inventory.getFreeSlot();
                    require(net.minecraft.world.entity.player.Inventory.isHotbarSlot(empty), "Expected a free hotbar slot");
                    inventory.selected = empty;
                }
                use(client, CONTROL);
                advance(Stage.SCREEN);
            }
            case SCREEN -> {
                if (screen == null || data == null || data.snapshot() == null) return;
                require(!data.snapshot().linked() && data.position().equals(CONTROL) && data.snapshot().sources().size() == 1
                        && data.snapshot().sources().getFirst().position().equals(SOURCE), "Authorized screen did not see the real single camera");
                click(screen, 190, 49); // First stock camera row.
                click(screen, 162.5, 142); // Tracks 4px handle inset: 52 + 4 + (150 - 8) × 0.75.
                var angles = screen.children().stream().filter(AbstractSliderButton.class::isInstance)
                        .map(AbstractSliderButton.class::cast)
                        .map(slider -> slider.getMessage().getString()).toList();
                LOG.info("Camera controller probe selected source {} of one, slider labels {}", SOURCE, angles);
                require(angles.size() == 2 && angles.get(0).endsWith(" 45°") && angles.get(1).endsWith(" 0°"),
                        "Stock sliders did not select yaw 45°, pitch 0°: " + angles);
                advance(Stage.AIMED);
            }
            case AIMED -> {
                if (screen == null || !captured || !readable(client)) return;
                click(screen, 204, 188); // Apply.
                advance(Stage.APPLIED);
            }
            case APPLIED -> {
                awaitEdit(client, data, "Apply");
                if (!inWorld(client) || data != null) return;
                onServer(client, world -> {
                    var camera = (CameraBlockEntity) world.getBlockEntity(SOURCE);
                    boolean linked = sourceSaved(world);
                    String pose = camera == null ? "missing camera" : "yaw=" + camera.yaw() + ", pitch=" + camera.pitch();
                    LOG.info("Camera controller probe server source={} linked={} {}", SOURCE, linked, pose);
                    require(camera != null && camera.yaw() == 45 && camera.pitch() == 0 && linked,
                            "Apply closed the controller, but the server did not store the expected source and pose: "
                                    + pose + ", linked=" + linked);
                });
                advance(Stage.MONITOR);
            }
            case MONITOR -> {
                if (!done()) return;
                use(client, MONITOR);
                advance(Stage.FRAME);
            }
            case FRAME -> {
                var monitor = CameraTransportClient.monitor();
                if (monitorSceneChanged && !monitorPixels.hasOriginalProof()) {
                    throw new IllegalStateException("Lost original monitor proof after scene change: "
                            + monitorPixels.diagnostics(client, SOURCE));
                }
                if (monitor == null || age < 6) return;
                // Keep the same six-tick cadence for both scenes, within the ten-tick frame lifetime.
                if (trial == null && age % 6 == 0 && (monitor.liveMetadata() == null || monitorPixels != null)) {
                    CameraTransportClient.refreshMonitor();
                }
                if (monitor.liveMetadata() == null) return;
                require(monitor.position().equals(MONITOR) && monitor.liveMetadata().source().equals(SOURCE)
                        && monitor.liveMetadata().yaw() == 45,
                        "Authorized production monitor did not return real metadata from the saved source");
                if (monitorPixels != null) {
                    if (!monitorSceneChanged) {
                        if (!monitorPixels.prove(client, false)) return;
                        onServer(client, world -> {
                            // Change only the photographed scene; leave the monitor and route intact.
                            for (int y = 75; y <= 85; y++)
                                for (int x = SOURCE.getX() + 1; x <= SOURCE.getX() + 15; x++)
                                    require(world.setBlockAndUpdate(new BlockPos(x, y, -6),
                                            Blocks.RED_CONCRETE.defaultBlockState()), "Could not change fixture wall to red");
                        });
                        monitorSceneChanged = true;
                        return;
                    }
                    if (!done() || !monitorPixels.prove(client, true)) return;
                    LOG.info("Authorized monitor proofs complete: {}", monitorPixels.diagnostics(client, SOURCE));
                }
                if (scene != null) {
                    advance(Stage.SCENE);
                    return;
                }
                if (trial != null) {
                    trial.idle();
                    advance(Stage.IDLE);
                    return;
                }
                CameraTransportClient.closeMonitor();
                advance(Stage.REOPEN);
            }
            case SCENE -> {
                require(CameraTransportClient.monitor() != null, "Lost authorization during object trial");
                require(CameraTransportClient.pollCapture(MONITOR.east()) == null, "Wrong monitor consumed capture");
                if (!scene.tick(client, trial)) return;
                trial.idle();
                advance(Stage.IDLE);
            }
            case IDLE -> {
                // Automatic renewals stop after ten ticks, then the last frame ages out.
                if (age < 30) return;
                var monitor = CameraTransportClient.monitor();
                require(monitor != null && monitor.liveMetadata() == null, "Expected an open but idle subscription");
                trial.resume();
                advance(Stage.RESUME);
            }
            case RESUME -> {
                if (!trial.ready()) return;
                trial.remember();
                onServer(client, world -> require(world.setBlockAndUpdate(SOURCE,
                        world.getBlockState(SOURCE).setValue(CameraBlock.FACING, Direction.SOUTH)), "Mount unchanged"));
                advance(Stage.ROTATED);
            }
            case ROTATED -> {
                if (!done() || client.level.getBlockState(SOURCE).getValue(CameraBlock.FACING) != Direction.SOUTH) return;
                trial.rotated();
                if (age < 15) return;
                onServer(client, world -> require(world.setBlockAndUpdate(SOURCE,
                        world.getBlockState(SOURCE).setValue(CameraBlock.FACING, Direction.NORTH)), "Mount not restored"));
                advance(Stage.RESTORED);
            }
            case RESTORED -> {
                if (!done() || client.level.getBlockState(SOURCE).getValue(CameraBlock.FACING) != Direction.NORTH
                        || !trial.ready()) return;
                trial.remember();
                // Leave interaction range while the consumer still requests frames. The server closes the view.
                onServer(client, world -> {
                    world.setBlockAndUpdate(MONITOR.south(12).below(), Blocks.STONE.defaultBlockState());
                    world.players().getFirst().teleportTo(1.5, 80, 12.5);
                });
                advance(Stage.REVOKED);
            }
            case REVOKED -> {
                require(age < 60, "Server revocation not observed before idle timeout");
                if (!done() || CameraTransportClient.monitor() != null || !monitorPixels.released()) return;
                trial.revoked();
                if (scene != null) require(CameraTransportClient.pollCapture(MONITOR) == null
                        && !CameraTransportClient.refreshMonitor(), "Revoked monitor still accepted work");
                LOG.info("SINGULO_CONTINUOUS_MONITOR_OK idle, resumed, rotated, revoked, released {}", trial.summary());
                onServer(client, world -> world.players().getFirst().teleportTo(1.5, 80, 2.5));
                advance(scene == null ? Stage.REOPEN : Stage.REVISIT);
            }
            case REVISIT -> {
                if (!done() || age < 25 || client.player.distanceToSqr(Vec3.atCenterOf(MONITOR)) >= 9) return;
                require(monitorPixels.released() && CameraTransportClient.monitor() == null,
                        "Old session returned before opening the same tile");
                use(client, MONITOR);
                advance(Stage.RECAPTURE);
            }
            case RECAPTURE -> {
                if (!trial.ready()) return;
                trial.reopened();
                CameraTransportClient.closeMonitor();
                advance(Stage.REOPEN);
            }
            case REOPEN -> {
                if (age == 25) {
                    if (monitorPixels != null) require(monitorPixels.released(),
                            "Physical monitor texture persisted after authorized session closed");
                    if (scene != null) {
                        trial.closedAgain();
                        LOG.info("SINGULO_MONITOR_REOPEN_OK fresh uploads at same position, two GPU releases");
                    }
                    use(client, CONTROL);
                }
                if (screen == null || data == null || data.snapshot() == null) return;
                var reopened = data.snapshot().selection();
                require(reopened != null && reopened.source().equals(SOURCE) && reopened.yaw() == 45,
                        "Reopening original screen did not recover the server selection");
                click(screen, 44, 188); // Unlink.
                advance(Stage.UNLINK);
            }
            case UNLINK -> {
                awaitEdit(client, data, "Unlink");
                if (!inWorld(client) || data != null) return;
                onServer(client, world -> {
                    var controller = world.getBlockEntity(CONTROL);
                    require(controller != null && !controller.saveWithoutMetadata(world.registryAccess()).contains("Camera"),
                            "Unlink left a source on the server controller");
                });
                advance(Stage.DONE);
            }
            case DONE -> {
                if (!done()) return;
                advance(Stage.LEAVING);
                client.level.disconnect();
                client.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")));
                client.setScreen(new TitleScreen());
                if (scene != null) LOG.info("SINGULO_MONITOR_SCENE_OK surface, expiry, revocation, release and unlink");
                if (monitorPixels != null) LOG.info("SINGULO_FABRIC_AUTHORIZED_MONITOR_PIXELS_OK two scenes, same monitor, released texture");
                LOG.info("SINGULO_FABRIC_CLIENT_CAMERA_CONTROLLER_OK stock screen, authenticated 45° apply, monitor metadata and unlink");
                client.stop();
            }
            case LEAVING -> { /* Vanilla may render during shutdown. */ }
        }
    }

    private static boolean sourceSaved(ServerLevel world) {
        var controller = world.getBlockEntity(CONTROL);
        require(controller != null, "Production controller unexpectedly unloaded");
        var saved = controller.saveWithoutMetadata(world.registryAccess());
        return saved.contains("Camera") && saved.getLong("Camera") == SOURCE.asLong();
    }

    private void awaitEdit(Minecraft client, CameraTransportClient.Controller data, String action) {
        require(data == null || !data.rejected(), action + " was rejected");
        require(age <= EDIT_TIMEOUT_TICKS, action + " did not close the session: screen="
                + (client.screen == null ? "none" : client.screen.getClass().getSimpleName())
                + ", controller=" + (data == null ? "none" : data.position()));
    }

    private static void click(CameraControlScreen screen, double x, int y) {
        double mx = (screen.width - 248) / 2 + x;
        double my = (screen.height - 206) / 2 + y;
        require(screen.mouseClicked(mx, my, 0), "Stock controller rejected input at " + x + "," + y);
        screen.mouseReleased(mx, my, 0);
    }

    private static void use(Minecraft client, BlockPos device) {
        require(client.player.getMainHandItem().isEmpty(), "Use camera devices empty-handed");
        var position = Vec3.atCenterOf(device).add(0, 0, .49);
        client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(position, Direction.SOUTH, device, false));
    }

    private void onServer(Minecraft client, Consumer<ServerLevel> task) {
        var server = client.getSingleplayerServer();
        serverTask = server.submit(() -> task.accept(server.overworld()));
    }

    private boolean done() {
        if (!serverTask.isDone()) return false;
        serverTask.join();
        return true;
    }

    private void advance(Stage next) {
        LOG.info("Camera controller probe: {}", next);
        stage = next;
        age = 0;
    }

    private static boolean inWorld(Minecraft client) {
        return client.level != null && client.player != null && client.gameMode != null
                && client.getSingleplayerServer() != null && client.screen == null && client.getOverlay() == null;
    }

    private static Path image(Minecraft client) {
        return client.gameDirectory.toPath().resolve("screenshots").resolve(IMAGE);
    }

    private static boolean readable(Minecraft client) {
        try {
            var file = image(client).toFile();
            var frame = file.isFile() ? ImageIO.read(file) : null;
            return frame != null && frame.getWidth() >= 640 && frame.getHeight() >= 360;
        } catch (IOException e) {
            return false;
        }
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
