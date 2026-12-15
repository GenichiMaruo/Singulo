package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.client.FluidPumpScreen;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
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
import org.slf4j.LoggerFactory;

/** Test-only integrated-world fixture. Real menu hitboxes, vanilla packets, and same-world reopening. */
public final class ClientPumpProbe {
    private static final String WORLD = "singulo-pump-probe";
    private static final String LIVE = "singulo-pump-live.png";
    private static final String REOPENED = "singulo-pump-reopened.png";
    private static final BlockPos PUMP = new BlockPos(0, 80, 0);
    private static final Direction EAST = Direction.EAST;
    private enum Stage {
        TITLE, JOIN, PLACING, MENU, CLOSED, BLOCKING, REENABLED, DELIVERY, CLOSE_AGAIN,
        PERSISTING, LEAVING, REJOIN, REOPEN_MENU, FINISH
    }
    private static final int DELIVERY_TICKS = 8;
    private CompletableFuture<Void> delivery;
    private int deliveries;
    private long lastFlow = -1, lastPower = -1;
    private Stage stage = Stage.TITLE;
    private CompletableFuture<Void> check;
    private int stageAge;
    private boolean liveImage;
    private boolean reopenedImage;

    public ClientPumpProbe() {
        ServerTickEvents.END_WORLD_TICK.register(world -> {
            if (world.dimension() != net.minecraft.world.level.Level.OVERWORLD
                    || delivery == null || delivery.isDone()) return;
            try {
                require(pump(world).open(EAST), "Server did not receive reopen");
                world.setBlockAndUpdate(PUMP.above(), Blocks.WATER.defaultBlockState());
                require(offer(pump(world)) == 105 && water(world) == (deliveries + 1) * FluidConstants.BUCKET,
                        "Open valve did not deliver exactly one bucket at 105 FE");
                ++deliveries;
                if (deliveries == DELIVERY_TICKS) delivery.complete(null);
            } catch (RuntimeException failure) {
                delivery.completeExceptionally(failure);
            }
        });
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof FluidPumpScreen pump) {
                ScreenEvents.afterRender(screen).register((s, graphics, x, y, tick) -> {
                    var menu = pump.getMenu();
                    if (stage == Stage.DELIVERY && !liveImage && menu.active()
                            && menu.flowMb() == 1000 && menu.powerFe() == 105) {
                        graphics.flush();
                        capture(client, LIVE);
                        liveImage = true;
                    }
                    if (stage == Stage.FINISH && !reopenedImage && !menu.open(EAST)) {
                        graphics.flush();
                        capture(client, REOPENED);
                        reopenedImage = true;
                    }
                });
            }
        });
    }

    public void tick(Minecraft client) {
        if (stage != Stage.LEAVING && ++stageAge > 1200) throw new IllegalStateException("Pump probe timed out at " + stage);
        FluidPumpScreen screen = client.screen instanceof FluidPumpScreen pump ? pump : null;
        switch (stage) {
            case TITLE -> {
                if (!(client.screen instanceof TitleScreen title) || client.getOverlay() != null || stageAge < 60) return;
                require(!client.getLevelSource().levelExists(WORLD), "Probe requires a fresh isolated run directory");
                for (String filename : new String[]{LIVE, REOPENED}) {
                    try {
                        Files.deleteIfExists(image(client, filename));
                    } catch (IOException e) {
                        throw new IllegalStateException("Could not clean old probe screenshot", e);
                    }
                }
                advance(Stage.JOIN);
                client.createWorldOpenFlows().createFreshLevel(WORLD,
                        new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL,
                                true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(123L, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), title);
            }
            case JOIN -> {
                if (!inWorld(client)) return;
                onServer(client, world -> {
                    world.setBlockAndUpdate(PUMP.south().below(), Blocks.STONE.defaultBlockState());
                    world.setBlockAndUpdate(PUMP, SinguloFabric.FLUID_PUMP.defaultBlockState()
                            .setValue(FluidPumpBlock.INTAKE, Direction.UP));
                    world.setBlockAndUpdate(PUMP.east(), SinguloFabric.PELTIER_COOLER.defaultBlockState());
                    world.players().getFirst().teleportTo(0.5, 80, 1.5);
                });
                advance(Stage.PLACING);
            }
            case PLACING -> {
                if (!done() || !readyToUse(client)) return;
                open(client, Stage.MENU);
            }
            case MENU -> {
                if (!synced(screen, true)) return;
                clickEast(screen, Stage.CLOSED);
            }
            case CLOSED -> {
                if (!synced(screen, false)) return;
                onServer(client, world -> {
                    require(!pump(world).open(EAST), "Server did not receive close");
                    world.setBlockAndUpdate(PUMP.above(), Blocks.WATER.defaultBlockState());
                    require(offer(pump(world)) == 0 && water(world) == 0, "Closed valve leaked");
                });
                advance(Stage.BLOCKING);
            }
            case BLOCKING -> {
                if (!done()) return;
                clickEast(screen, Stage.REENABLED);
            }
            case REENABLED -> {
                if (!synced(screen, true)) return;
                advance(Stage.DELIVERY);
                var result = new CompletableFuture<Void>();
                check = result;
                client.getSingleplayerServer().execute(() -> delivery = result);
            }
            case DELIVERY -> {
                if (screen != null) {
                    var menu = screen.getMenu();
                    if (menu.flowMb() != lastFlow || menu.powerFe() != lastPower) {
                        lastFlow = menu.flowMb();
                        lastPower = menu.powerFe();
                        LoggerFactory.getLogger(ClientPumpProbe.class).info(
                                "Pump client sample: {} mB/t and {} FE/t", lastFlow, lastPower);
                    }
                }
                if (!done() || !liveImage || !readable(client, LIVE)) return;
                clickEast(screen, Stage.CLOSE_AGAIN);
            }
            case CLOSE_AGAIN -> {
                if (!synced(screen, false)) return;
                onServer(client, ClientPumpProbe::checkSavedState);
                advance(Stage.PERSISTING);
            }
            case PERSISTING -> {
                if (!done()) return;
                leave(client);
                advance(Stage.REJOIN);
            }
            case LEAVING -> { /* Vanilla shutdown can render additional frames. */ }
            case REJOIN -> {
                if (client.level == null) {
                    if (stageAge == 20) client.createWorldOpenFlows().openWorld(WORLD,
                            () -> { throw new IllegalStateException("Could not reopen pump probe world"); });
                    return;
                }
                if (!readyToUse(client)) return;
                onServer(client, ClientPumpProbe::checkSavedState);
                open(client, Stage.REOPEN_MENU);
            }
            case REOPEN_MENU -> {
                if (!done() || !synced(screen, false)) return;
                advance(Stage.FINISH);
            }
            case FINISH -> {
                if (!readable(client, REOPENED)) return;
                LoggerFactory.getLogger(ClientPumpProbe.class).info(
                        "SINGULO_FABRIC_CLIENT_PUMP_OK mouse packet, 1000 mB/t, 105 FE/t, same-world reopen");
                leave(client);
                client.stop();
            }
        }
    }

    private void leave(Minecraft client) {
        advance(Stage.LEAVING);
        client.player.closeContainer();
        // Match the singleplayer Save and Quit path: request the connection to stop before waiting.
        client.level.disconnect();
        client.disconnect(new net.minecraft.client.gui.screens.GenericMessageScreen(
                net.minecraft.network.chat.Component.translatable("menu.savingLevel")));
        client.setScreen(new TitleScreen());
    }

    private static void checkSavedState(ServerLevel world) {
        require(!pump(world).open(EAST) && water(world) == DELIVERY_TICKS * FluidConstants.BUCKET,
                "Closed valve and delivered water were not retained");
    }

    private boolean done() {
        if (!check.isDone()) return false;
        check.join();
        return true;
    }

    private void onServer(Minecraft client, java.util.function.Consumer<ServerLevel> task) {
        var server = client.getSingleplayerServer();
        check = server.submit(() -> task.accept(server.overworld()));
    }

    private static boolean inWorld(Minecraft c) {
        return c.level != null && c.player != null && c.gameMode != null && c.getSingleplayerServer() != null
                && c.screen == null && c.getOverlay() == null;
    }

    private static boolean readyToUse(Minecraft c) {
        return inWorld(c) && c.level.getBlockState(PUMP).is(SinguloFabric.FLUID_PUMP)
                && c.player.distanceToSqr(Vec3.atCenterOf(PUMP)) < 9;
    }

    private void open(Minecraft c, Stage next) {
        advance(next);
        c.gameMode.useItemOn(c.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(PUMP).add(0, 0, 0.49), Direction.SOUTH, PUMP, false));
    }

    private static boolean synced(FluidPumpScreen screen, boolean open) {
        return screen != null && screen.getMenu().intake() == Direction.UP && screen.getMenu().open(EAST) == open;
    }

    private void clickEast(FluidPumpScreen screen, Stage next) {
        require(screen != null, "Pump menu closed unexpectedly");
        int x = (screen.width - FluidPumpMenu.WIDTH) / 2 + FluidPumpMenu.CONTENT_X + 7 + 2 * 57 + 27;
        int y = (screen.height - FluidPumpMenu.HEIGHT) / 2 + 22 + 29 + 13;
        require(screen.mouseClicked(x, y, 0), "East valve did not accept the rendered button coordinates");
        screen.mouseReleased(x, y, 0);
        advance(next);
    }

    private void advance(Stage next) {
        LoggerFactory.getLogger(ClientPumpProbe.class).info("Pump probe: {}", next);
        stage = next;
        stageAge = 0;
    }

    private static FluidPump pump(ServerLevel world) {
        return (FluidPump) world.getBlockEntity(PUMP);
    }

    private static long water(ServerLevel world) {
        return ((ProcessingMachine) world.getBlockEntity(PUMP.east())).waterInput().getAmount();
    }

    private static long offer(FluidPump pump) {
        try (var tx = Transaction.openOuter()) {
            long spent = pump.energy().insert(500, tx);
            tx.commit();
            return spent;
        }
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalStateException(message);
    }

    private static Path image(Minecraft c, String name) {
        return c.gameDirectory.toPath().resolve("screenshots").resolve(name);
    }

    private static void capture(Minecraft c, String name) {
        Screenshot.grab(c.gameDirectory, name, c.getMainRenderTarget(), status ->
                LoggerFactory.getLogger(ClientPumpProbe.class).info("Screenshot: {}", status.getString()));
    }

    private static boolean readable(Minecraft c, String name) {
        try {
            var file = image(c, name).toFile();
            var frame = file.isFile() ? ImageIO.read(file) : null;
            return frame != null && frame.getWidth() >= 640 && frame.getHeight() >= 360;
        } catch (IOException incomplete) {
            return false;
        }
    }
}
