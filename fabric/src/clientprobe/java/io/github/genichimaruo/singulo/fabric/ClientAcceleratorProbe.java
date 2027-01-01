package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.client.AcceleratorScreen;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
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
import org.slf4j.LoggerFactory;

/** One fresh integrated world in the disposable launch profile, after its title proof. */
public final class ClientAcceleratorProbe {
    private static final String WORLD = "singulo-accelerator-probe";
    private static final BlockPos CONTROL = new BlockPos(0, 80, 0), PORT = CONTROL.east();
    private enum Stage { JOIN, PLACE, OPEN, EQUIPPED, REMOVED, RUNNING, PAUSED, VERIFY, RESUME, FINISH, COOLER, COMPACTOR, FORGE, LEAVING }
    private final ClientLaserCoolerProbe cooler = new ClientLaserCoolerProbe();
    private final ClientCompactorProbe compactor;
    private final ClientJetForgeProbe forge;
    private Stage stage = Stage.JOIN;
    private int age, held;
    private boolean runningFrame, pausedFrame;
    private CompletableFuture<Void> check;

    public ClientAcceleratorProbe() {
        Accelerator.register();
        compactor = new ClientCompactorProbe();
        forge = new ClientJetForgeProbe();
        MenuScreens.register(AcceleratorMenu.type, AcceleratorScreen::new);
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof AcceleratorScreen panel)) return;
            ScreenEvents.afterRender(screen).register((s, graphics, x, y, delta) -> {
                var m = panel.getMenu();
                if (stage == Stage.RUNNING && !runningFrame && m.value(5) == ProcessingMachine.RUNNING
                        && m.value(20) == 300 && m.value(0) >= 5 && (m.value(10) & 1) != 0) {
                    graphics.flush();
                    capture(client, "running");
                    runningFrame = true;
                }
                if (stage == Stage.PAUSED && !pausedFrame && m.value(5) == ProcessingMachine.OFF
                        && m.value(20) == 0 && (m.value(10) & 1) == 0) {
                    graphics.flush();
                    capture(client, "paused");
                    pausedFrame = true;
                }
            });
        });
    }

    public void begin(Minecraft client) {
        require(!client.getLevelSource().levelExists(WORLD), "Expected a disposable accelerator world");
        client.createWorldOpenFlows().createFreshLevel(WORLD,
                new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                        new GameRules(), WorldDataConfiguration.DEFAULT),
                new WorldOptions(123L, false, false),
                r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private static void place(ServerLevel world) {
        var corner = CONTROL.offset(-3, 0, 1);
        for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) {
            boolean edgeX = x == 0 || x == 7, edgeZ = z == 0 || z == 7;
            if (!edgeX && !edgeZ) continue;
            var block = edgeX && edgeZ || z == 0 && x <= 3 ? Accelerator.magnet : Accelerator.tube;
            world.setBlockAndUpdate(corner.offset(x, 0, z), block.defaultBlockState());
        }
        world.setBlockAndUpdate(CONTROL, Accelerator.controller.defaultBlockState());
        world.setBlockAndUpdate(PORT, AcceleratorPort.block.defaultBlockState());
        var machine = (Accelerator) world.getBlockEntity(CONTROL);
        machine.togglePower();
        machine.tick();
        var port = (AcceleratorPort) world.getBlockEntity(PORT);
        require(port.owner() == machine && machine.side() == 8, "Unformed accelerator");
        try (var tx = Transaction.openOuter()) {
            long gas = 4 * FluidConstants.BUCKET;
            require(machine.fluidPort().insert(FluidVariant.of(SinguloFabric.HYDROGEN), gas, tx) == gas
                    && machine.powerPort().insert(10_000, tx) == 10_000, "Failed to supply fixture");
            tx.commit();
        }
        world.setBlockAndUpdate(PORT.north(2).below(), Blocks.STONE.defaultBlockState());
        var bag = world.players().getFirst().getInventory();
        require(bag.getItem(9).isEmpty() && bag.getItem(10).isEmpty(), "Test inventory already occupied");
        bag.setItem(9, new ItemStack(Accelerator.upgrade));
        bag.setItem(10, new ItemStack(SinguloFabric.CAPACITY_UPGRADE_1));
        world.players().getFirst().teleportTo(1.5, 80, -1.5);
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalStateException(message);
    }

    static void click(AcceleratorScreen panel) {
        int x = (panel.width - 176) / 2 + 166, y = (panel.height - 184) / 2 + 9;
        require(panel.mouseClicked(x, y, 0), "Missed power hitbox");
        panel.mouseReleased(x, y, 0);
    }

    private void next(Stage next) {
        stage = next;
        age = 0;
    }

    private boolean done() {
        if (!check.isDone()) return false;
        check.join();
        return true;
    }

    public void tick(Minecraft client) {
        if (++age > 1200) throw new IllegalStateException("Accelerator screen timed out at " + stage);
        var server = client.getSingleplayerServer();
        if (server == null || client.level == null || client.player == null || client.gameMode == null
                || client.getOverlay() != null) return;
        var panel = client.screen instanceof AcceleratorScreen screen ? screen : null;
        AcceleratorMenu menu = panel == null ? null : panel.getMenu();
        switch (stage) {
            case JOIN -> {
                if (client.screen != null) return;
                check = server.submit(() -> place(server.overworld()));
                next(Stage.PLACE);
            }
            case PLACE -> {
                if (!done() || client.screen != null || !client.level.getBlockState(PORT).is(AcceleratorPort.block)
                        || client.player.distanceToSqr(Vec3.atCenterOf(PORT)) > 9) return;
                var inventory = client.player.getInventory();
                int free = inventory.getFreeSlot();
                require(free >= 0 && free < 9, "No empty hand in probe hotbar");
                inventory.selected = free;
                client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(PORT).add(0, 0, -.49), Direction.NORTH, PORT, false));
                next(Stage.OPEN);
            }
            case OPEN -> {
                if (menu == null || menu.value(5) != ProcessingMachine.OFF || menu.value(9) != 8) return;
                require(menu.value(2) == 10_000 && menu.value(3) == 100_000 && menu.value(17) == 4000
                        && menu.value(0) == 0 && (menu.value(10) & 1) == 0, "Initial accelerator data");
                if (!menu.getSlot(6).getItem().is(Accelerator.upgrade)
                        || !menu.getSlot(7).getItem().is(SinguloFabric.CAPACITY_UPGRADE_1)) return;
                for (int slot : new int[]{6, 7})
                    client.gameMode.handleInventoryMouseClick(menu.containerId, slot, 0, ClickType.QUICK_MOVE, client.player);
                next(Stage.EQUIPPED);
            }
            case EQUIPPED -> {
                if (menu == null || menu.value(3) != 1_000_000) return;
                require(menu.getSlot(4).getItem().is(Accelerator.upgrade)
                        && menu.getSlot(5).getItem().is(SinguloFabric.CAPACITY_UPGRADE_1), "Wrong rail assignment");
                for (int slot : new int[]{4, 5})
                    client.gameMode.handleInventoryMouseClick(menu.containerId, slot, 0, ClickType.QUICK_MOVE, client.player);
                next(Stage.REMOVED);
            }
            case REMOVED -> {
                if (menu == null || menu.value(3) != 100_000) return;
                require(!menu.getSlot(4).hasItem() && !menu.getSlot(5).hasItem() && menu.value(2) == 10_000
                        && client.player.getInventory().countItem(Accelerator.upgrade) == 1
                        && client.player.getInventory().countItem(SinguloFabric.CAPACITY_UPGRADE_1) == 1,
                        "Rail removal duplicated an upgrade or spent power");
                LoggerFactory.getLogger(ClientAcceleratorProbe.class).info(
                        "SINGULO_ACCELERATOR_RAIL_OK quick_moves=4 capacity=100000/1000000/100000");
                click(panel);
                next(Stage.RUNNING);
            }
            case RUNNING -> {
                if (!runningFrame) return;
                require(menu != null && menu.value(1) == 80 && menu.value(4) == 300
                        && menu.value(2) + 300 * menu.value(0) == 10_000, "Running payment mismatch");
                click(panel);
                next(Stage.PAUSED);
            }
            case PAUSED -> {
                if (!pausedFrame || menu == null) return;
                held = menu.value(0);
                require(held >= 5 && menu.value(2) + 300 * held == 10_000 && menu.value(17) == 4000,
                        "Pause lost work or hydrogen");
                next(Stage.VERIFY);
            }
            case VERIFY -> {
                if (age < 10) return;
                require(menu != null && menu.value(0) == held && menu.value(5) == ProcessingMachine.OFF,
                        "Progress moved while stopped");
                check = server.submit(() -> {
                    var world = server.overworld();
                    var machine = (Accelerator) world.getBlockEntity(CONTROL);
                    var tag = machine.saveWithoutMetadata(world.registryAccess());
                    require(!tag.getBoolean("enabled") && tag.getInt("paid_fe") == 300 * held
                            && tag.getInt("energy") == 10_000 - 300 * held && machine.menuValue(17) == 4000,
                            "Server did not retain paused payment");
                });
                next(Stage.RESUME);
            }
            case RESUME -> {
                if (!done() || !pixels(client, "running", 0x3DBE66, 0x5BD07E)
                        || !pixels(client, "paused", 0xD85050, 0xA3AEB8)) return;
                click(panel);
                next(Stage.FINISH);
            }
            case FINISH -> {
                if (menu == null || menu.value(0) <= held || menu.value(5) != ProcessingMachine.RUNNING) return;
                require(menu.value(2) + 300 * menu.value(0) == 10_000 && menu.value(17) == 4000
                        && menu.value(20) == 300 && (menu.value(10) & 1) != 0, "Resume payment mismatch");
                LoggerFactory.getLogger(ClientAcceleratorProbe.class).info(
                        "SINGULO_FABRIC_ACCELERATOR_SCREEN_OK port=1 side=8 clicks=3 held={} resumed={} FE={} gas=4000",
                        held, menu.value(0), menu.value(2));
                next(Stage.COOLER);
                client.player.closeContainer();
            }
            case COOLER -> {
                if (!cooler.tick(client)) return;
                next(Stage.COMPACTOR);
                client.player.closeContainer();
            }
            case COMPACTOR -> {
                if (!compactor.tick(client)) return;
                next(Stage.FORGE);
                client.player.closeContainer();
            }
            case FORGE -> {
                if (!forge.tick(client)) return;
                next(Stage.LEAVING);
                client.player.closeContainer();
                client.level.disconnect();
                client.disconnect(new net.minecraft.client.gui.screens.GenericMessageScreen(
                        net.minecraft.network.chat.Component.translatable("menu.savingLevel")));
                client.stop();
            }
        }
    }

    private static String file(String phase) { return "singulo-accelerator-" + phase + ".png"; }

    static void capture(Minecraft client, String phase) {
        var name = file(phase);
        require(!Files.exists(client.gameDirectory.toPath().resolve("screenshots").resolve(name)), "Old screen evidence");
        Screenshot.grab(client.gameDirectory, name, client.getMainRenderTarget(),
                status -> LoggerFactory.getLogger(ClientAcceleratorProbe.class).info("Screenshot: {}", status.getString()));
    }

    // Check the actual saved pixels at RC1's power and status rectangles, separately from menu data.
    static boolean pixels(Minecraft client, String phase, int power, int status) {
        var path = client.gameDirectory.toPath().resolve("screenshots").resolve(file(phase));
        if (!Files.isRegularFile(path)) return false;
        try {
            var image = ImageIO.read(path.toFile());
            if (image == null) return false;
            var window = client.getWindow();
            int scale = (int) window.getGuiScale();
            int left = (window.getGuiScaledWidth() - 176) / 2;
            int top = (window.getGuiScaledHeight() - 184) / 2;
            int button = 0, chip = 0;
            for (int y = 4; y < 15; y++) for (int x = 138; x < 172; x++) {
                int rgb = image.getRGB((left + x) * scale + scale / 2, (top + y) * scale + scale / 2) & 0xFFFFFF;
                if (x >= 161 && rgb == power) button++;
                if (x < 157 && rgb == status) chip++;
            }
            require(button >= 10 && chip >= 6, "Missing power glyph or status LED in " + phase);
            if (phase.startsWith("compactor-")) {
                int upper = 0, lower = 0;
                for (int y = 26; y < 78; y++) for (int x = 42; x < 50; x++) {
                    int rgb = image.getRGB((left + x) * scale + scale / 2, (top + y) * scale + scale / 2);
                    int r = rgb >> 16 & 255, green = rgb >> 8 & 255, blue = rgb & 255;
                    if (blue > 210 && green - r > 32 && blue > green) {
                        if (y < 52) upper++; else lower++;
                    }
                }
                require(upper < 16 && lower >= 170, "Missing half-full nitrogen gauge in " + phase);
                LoggerFactory.getLogger(ClientAcceleratorProbe.class).info(
                        "SINGULO_COMPACTOR_LN2_PIXELS_OK {} upper={} lower={}", phase, upper, lower);
            }
            if (phase.startsWith("cooler-")) {
                int blue = image.getRGB((left + 30) * scale + scale / 2, (top + 40) * scale + scale / 2);
                int orange = image.getRGB((left + 46) * scale + scale / 2, (top + 40) * scale + scale / 2);
                require((blue & 0xFFFFFF) == 0x3F8FE6 && (orange & 0xFFFFFF) == 0xE8962E, "Missing cooler tank outlines");
            }
            LoggerFactory.getLogger(ClientAcceleratorProbe.class).info(
                    "SINGULO_ACCELERATOR_PIXELS_OK {} {}x{} scale={} lang={} button={} chip={}", phase,
                    image.getWidth(), image.getHeight(), scale, phase.endsWith("-en_us")
                            ? "en_us" : client.getLanguageManager().getSelected(), button, chip);
            return true;
        } catch (IOException incomplete) {
            return false;
        }
    }
}
