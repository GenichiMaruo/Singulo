package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.android.OwnedAndroidStation;
import io.github.genichimaruo.singulo.android.OwnedAndroidStationMenu;
import io.github.genichimaruo.singulo.android.OwnedAndroidStationMenus;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.android.StationRecallRoute;
import io.github.genichimaruo.singulo.client.OwnedAndroidStationScreen;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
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
import team.reborn.energy.api.EnergyStorage;

/** Test-only normal-profile Android Station placement, screen binding, and owner button packets. */
public final class ClientAndroidStationProbe {
    private static final Logger LOG = LoggerFactory.getLogger(ClientAndroidStationProbe.class);
    private static final String WORLD = "singulo-android-station-probe";
    private static final String IMAGE = "singulo-android-station-controls.png";
    private static final BlockPos STATION = new BlockPos(0, 80, 0);
    private static final BlockPos SUPPORT = STATION.below();
    private static final int ENERGY = 4_000;

    private enum Stage { TITLE, JOIN, READY_TO_PLACE, PLACED, READY_TO_OPEN, GUARD, WANDER,
        RETREAT, FOLLOW, UNESCORT, ESCORT, FINISH, FOLD, SOLAR_RETURN, JAMMED, JAM_ACK, EMPTY, RETURN,
        CHARGING, CHARGE_ACK, VERIFIED, LEAVING }
    private final StationRecallRoute route = new StationRecallRoute(STATION);
    private Stage stage = Stage.TITLE;
    private int age;
    private boolean captured;
    private int renderedStatus = -1;
    private CompletableFuture<Void> serverTask = CompletableFuture.completedFuture(null);
    private CompletableFuture<Boolean> placement;

    public ClientAndroidStationProbe() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof OwnedAndroidStationScreen station) {
                ScreenEvents.afterRender(screen).register((s, graphics, x, y, tick) -> {
                    renderedStatus = station.getMenu().status();
                    if (stage == Stage.FINISH && !captured && matches(station, RuinAndroid.MODE_FOLLOW, 40, true)) {
                        graphics.flush();
                        Screenshot.grab(client.gameDirectory, IMAGE, client.getMainRenderTarget(),
                                result -> LOG.info("Screenshot: {}", result.getString()));
                        captured = true;
                    }
                });
            }
        });
    }

    public void tick(Minecraft client) {
        if (stage != Stage.LEAVING && ++age > 1200)
            throw new IllegalStateException("Android Station probe timed out at " + stage);
        var screen = client.screen instanceof OwnedAndroidStationScreen station ? station : null;
        switch (stage) {
            case TITLE -> {
                if (!(client.screen instanceof TitleScreen title) || client.getOverlay() != null || age < 60) return;
                require(!client.getLevelSource().levelExists(WORLD), "Probe requires a fresh isolated run directory");
                try {
                    Files.deleteIfExists(image(client));
                } catch (IOException e) {
                    throw new IllegalStateException("Could not remove old station screenshot", e);
                }
                advance(Stage.JOIN);
                client.createWorldOpenFlows().createFreshLevel(WORLD,
                        new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                                new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(123L, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), title);
            }
            case JOIN -> {
                if (!inWorld(client)) return;
                onServer(client, world -> {
                    world.setBlockAndUpdate(SUPPORT, Blocks.STONE.defaultBlockState());
                    world.setBlockAndUpdate(SUPPORT.south(), Blocks.STONE.defaultBlockState());
                    var player = world.players().getFirst();
                    player.teleportTo(0.5, 80, 1.5);
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(OwnedAndroidStationMenus.block()));
                });
                advance(Stage.READY_TO_PLACE);
            }
            case READY_TO_PLACE -> {
                if (!done() || !inWorld(client) || client.player.distanceToSqr(Vec3.atCenterOf(STATION)) >= 9
                        || !client.level.getBlockState(SUPPORT).is(Blocks.STONE)
                        || !client.player.getMainHandItem().is(OwnedAndroidStationMenus.block().asItem())) return;
                use(client, SUPPORT, Direction.UP);
                advance(Stage.PLACED);
            }
            case PLACED -> {
                // A client prediction alone does not count as placement. The server confirms
                // the real block entity and owner, then prepares power through the sided port.
                if (!inWorld(client) || !client.level.getBlockState(STATION).is(OwnedAndroidStationMenus.block())) return;
                if (placement == null) {
                    var server = client.getSingleplayerServer();
                    placement = server.submit(() -> checkPlacementAndPower(server.overworld()));
                } else if (placement.isDone()) {
                    if (placement.join()) advance(Stage.READY_TO_OPEN);
                    else placement = null;
                }
            }
            case READY_TO_OPEN -> {
                if (!done() || !inWorld(client) || !client.player.getMainHandItem().isEmpty()) return;
                use(client, STATION, Direction.SOUTH);
                advance(Stage.GUARD);
            }
            case GUARD -> {
                if (!matches(screen, RuinAndroid.MODE_GUARD, 30, true)) return;
                click(screen, 54 + 58 + 20, 84 + 9); // Wander
                advance(Stage.WANDER);
            }
            case WANDER -> {
                if (!matches(screen, RuinAndroid.MODE_WANDER, 30, true)) return;
                click(screen, 76 + 9, 128 + 9); // Retreat threshold +
                advance(Stage.RETREAT);
            }
            case RETREAT -> {
                if (!matches(screen, RuinAndroid.MODE_WANDER, 40, true)) return;
                click(screen, 54 + 2 * 58 + 20, 84 + 9); // Follow
                advance(Stage.FOLLOW);
            }
            case FOLLOW -> {
                if (!matches(screen, RuinAndroid.MODE_FOLLOW, 40, true)) return;
                click(screen, 54 + 30, 106 + 9); // Just Follow
                advance(Stage.UNESCORT);
            }
            case UNESCORT -> {
                if (!matches(screen, RuinAndroid.MODE_FOLLOW, 40, false)) return;
                click(screen, 142 + 30, 106 + 9); // Escort
                advance(Stage.ESCORT);
            }
            case ESCORT -> {
                if (matches(screen, RuinAndroid.MODE_FOLLOW, 40, true)) advance(Stage.FINISH);
            }
            case FINISH -> {
                if (!captured || !readable(client)) return;
                onServer(client, route::start);
                advance(Stage.FOLD);
            }
            case FOLD -> {
                if (!done() || route.state() != RuinAndroid.STATE_SOLAR_FOLD || !status(screen, 4, 40)) return;
                recall(screen);
                advance(Stage.SOLAR_RETURN);
            }
            case SOLAR_RETURN -> {
                if (route.arrivals() != 1 || route.state() != RuinAndroid.STATE_IDLE || !status(screen, 4, 40)) return;
                onServer(client, route::depleteAndJam);
                advance(Stage.JAMMED);
            }
            case JAMMED -> {
                if (!done() || !status(screen, 12, 40)) return;
                recall(screen);
                click(screen, 63, 137); // Ordered threshold echo fences the preceding recall packet.
                advance(Stage.JAM_ACK);
            }
            case JAM_ACK -> {
                if (!status(screen, 12, 30)) return;
                onServer(client, route::releaseJam);
                advance(Stage.EMPTY);
            }
            case EMPTY -> {
                if (!done() || !status(screen, 10, 30)) return;
                recall(screen);
                advance(Stage.RETURN);
            }
            case RETURN -> {
                if (route.state() != RuinAndroid.STATE_RETREAT || !status(screen, 4, 30)) return;
                advance(Stage.CHARGING);
            }
            case CHARGING -> {
                if (route.arrivals() != 2 || !status(screen, 6, 30)) return;
                recall(screen);
                click(screen, 85, 137);
                advance(Stage.CHARGE_ACK);
            }
            case CHARGE_ACK -> {
                if (!status(screen, 6, 40)) return;
                onServer(client, route::finish);
                advance(Stage.VERIFIED);
            }
            case VERIFIED -> {
                if (!done()) return;
                LOG.info("SINGULO_ANDROID_RECALL_OK solar and empty returns, jammed and charging guards, rendered status");
                advance(Stage.LEAVING);
                client.player.closeContainer();
                client.level.disconnect();
                client.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")));
                client.setScreen(new TitleScreen());
                LOG.info("SINGULO_FABRIC_CLIENT_ANDROID_STATION_OK owned placement, rendered menu, Wander/Follow/Escort and retreat 40%");
                client.stop();
            }
            case LEAVING -> { /* Closing may render additional frames. */ }
        }
    }

    private static boolean checkPlacementAndPower(ServerLevel world) {
        if (!(world.getBlockEntity(STATION) instanceof OwnedAndroidStation station)) return false;
        var player = world.players().getFirst();
        require(station.mayOperate(player), "Normal station placement did not claim the block for the player");
        var energy = EnergyStorage.SIDED.find(world, STATION, Direction.SOUTH);
        require(energy != null && !energy.supportsExtraction(), "Station is missing its production FE input");
        try (var tx = Transaction.openOuter()) {
            require(energy.insert(ENERGY, tx) == ENERGY, "Station did not accept the input FE");
            tx.commit();
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        return true;
    }

    private static boolean matches(OwnedAndroidStationScreen screen, int mode, int retreat, boolean escort) {
        if (screen == null) return false;
        var menu = screen.getMenu();
        return menu.energy() == ENERGY && menu.mayEditPermit()
                && menu.mode() == mode && menu.retreat() == retreat && menu.escort() == escort;
    }

    private boolean status(OwnedAndroidStationScreen screen, int expected, int retreat) {
        return screen != null && renderedStatus == expected && screen.getMenu().status() == expected && screen.getMenu().retreat() == retreat;
    }

    private static void recall(OwnedAndroidStationScreen screen) {
        var label = Component.translatable("gui.singulo.android_station.recall").getString();
        require(screen.children().stream().anyMatch(child -> child instanceof net.minecraft.client.gui.components.Button b
                && b.visible && b.active && b.getMessage().getString().equals(label)), "Recall button unavailable");
        click(screen, 184, 137);
    }

    private static void click(OwnedAndroidStationScreen screen, int x, int y) {
        var mouseX = (screen.width - OwnedAndroidStationMenu.WIDTH) / 2 + x;
        var mouseY = (screen.height - OwnedAndroidStationMenu.HEIGHT) / 2 + y;
        require(screen.mouseClicked(mouseX, mouseY, 0), "Station menu control did not accept the rendered coordinates");
        screen.mouseReleased(mouseX, mouseY, 0);
    }

    private static void use(Minecraft client, BlockPos pos, Direction face) {
        var location = Vec3.atCenterOf(pos).add(face.getStepX() * .49, face.getStepY() * .49, face.getStepZ() * .49);
        client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, new BlockHitResult(location, face, pos, false));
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
        LOG.info("Android Station probe: {}", next);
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
        } catch (IOException incomplete) {
            return false;
        }
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalStateException(message);
    }
}
