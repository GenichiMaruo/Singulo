package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.client.FoodPrinterScreen;
import io.github.genichimaruo.singulo.food.FoodItems;
import io.github.genichimaruo.singulo.food.FoodPaste;
import io.github.genichimaruo.singulo.food.FoodPrinterBlockEntity;
import io.github.genichimaruo.singulo.food.FoodPrinterMenu;
import io.github.genichimaruo.singulo.food.PrintedFood;
import io.github.genichimaruo.singulo.machine.GuiFrame;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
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

/** Opens the real printer screen and completes a paid job after vanilla Save and Quit / reopen. */
public final class ClientFoodPrinterProbe {
    private static final Logger LOG = LoggerFactory.getLogger(ClientFoodPrinterProbe.class);
    private static final String WORLD = "singulo-food-printer-probe";
    private static final String LIVE = "singulo-food-printer-live.png";
    private static final String REOPENED = "singulo-food-printer-reopened.png";
    private static final BlockPos PRINTER = new BlockPos(0, 80, 0);
    private static final PrintedFood FOOD = PrintedFood.NUTRIENT_BAR;
    private static final int PAID_FE = 200;
    private static final int PAID_TICKS = PAID_FE / PrintedFood.ENERGY_PER_TICK;

    private enum Stage { TITLE, JOIN, PLACING, LIVE_MENU, TURN_OFF, PRE_SAVE, LEAVING,
        REJOIN, REOPEN_MENU, TURN_ON, FINISH }
    private Stage stage = Stage.TITLE;
    private int age;
    private boolean liveCapture;
    private boolean reopenedCapture;
    private CompletableFuture<Void> serverTask = CompletableFuture.completedFuture(null);

    public ClientFoodPrinterProbe() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof FoodPrinterScreen printer)) return;
            ScreenEvents.afterRender(screen).register((s, graphics, x, y, tickDelta) -> {
                if (stage == Stage.LIVE_MENU && !liveCapture && paidMenu(printer, true)) {
                    graphics.flush();
                    capture(client, LIVE);
                    liveCapture = true;
                }
                if (stage == Stage.REOPEN_MENU && !reopenedCapture && paidMenu(printer, false)) {
                    graphics.flush();
                    capture(client, REOPENED);
                    reopenedCapture = true;
                }
            });
        });
    }

    public void tick(Minecraft client) {
        if (stage != Stage.LEAVING && ++age > 1200)
            throw new IllegalStateException("Food printer probe timed out at " + stage);
        var screen = client.screen instanceof FoodPrinterScreen printer ? printer : null;
        switch (stage) {
            case TITLE -> {
                if (!(client.screen instanceof TitleScreen title) || client.getOverlay() != null || age < 60) return;
                require(!client.getLevelSource().levelExists(WORLD), "Probe requires a fresh isolated run directory");
                for (String name : new String[]{LIVE, REOPENED}) {
                    try {
                        java.nio.file.Files.deleteIfExists(image(client, name));
                    } catch (IOException e) {
                        throw new IllegalStateException("Could not clear old printer screenshot", e);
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
                onServer(client, ClientFoodPrinterProbe::placeAndFeed);
                advance(Stage.PLACING);
            }
            case PLACING -> {
                if (done() && readyToUse(client)) open(client, Stage.LIVE_MENU);
            }
            case LIVE_MENU -> {
                if (!paidMenu(screen, true) || !liveCapture || !readable(client, LIVE)) return;
                togglePower(screen);
                advance(Stage.TURN_OFF);
            }
            case TURN_OFF -> {
                if (!paidMenu(screen, false)) return;
                onServer(client, world -> checkPaidJob(world, false));
                advance(Stage.PRE_SAVE);
            }
            case PRE_SAVE -> {
                if (!done()) return;
                leave(client);
                advance(Stage.REJOIN);
            }
            case LEAVING -> { /* Vanilla shutdown can render more frames. */ }
            case REJOIN -> {
                if (client.level == null) {
                    if (age == 20) client.createWorldOpenFlows().openWorld(WORLD,
                            () -> { throw new IllegalStateException("Could not reopen printer probe world"); });
                    return;
                }
                if (!readyToUse(client)) return;
                onServer(client, world -> checkPaidJob(world, false));
                open(client, Stage.REOPEN_MENU);
            }
            case REOPEN_MENU -> {
                if (!done() || !paidMenu(screen, false) || !reopenedCapture || !readable(client, REOPENED)) return;
                togglePower(screen);
                advance(Stage.TURN_ON);
            }
            case TURN_ON -> {
                if (!paidMenu(screen, true)) return;
                onServer(client, world -> {
                    checkPaidJob(world, true);
                    // Per transaction cap matches production. Supply exactly enough for this job.
                    var printer = printer(world);
                    for (int remaining = FOOD.energy() - PAID_FE; remaining > 0; ) {
                        int grant = Math.min(remaining, FoodPrinterBlockEntity.MAX_RECEIVE);
                        givePower(printer, grant);
                        remaining -= grant;
                    }
                });
                advance(Stage.FINISH);
            }
            case FINISH -> {
                if (!done() || screen == null) return;
                var menu = screen.getMenu();
                var result = menu.getSlot(FoodPrinterBlockEntity.OUTPUT).getItem();
                if (!result.is(FOOD.item()) || menu.value(FoodPrinterBlockEntity.D_PRINTING) != -1
                        || menu.value(FoodPrinterBlockEntity.D_ENERGY) != 0) return;
                require(result.getCount() == 1 && FoodPaste.amount(menu.cartridge(FoodPaste.PROTEIN)) == 0
                                && FoodPaste.amount(menu.cartridge(FoodPaste.CARB)) == 0,
                        "Restored job duplicated output or did not retain paid paste");
                leave(client);
                LOG.info("SINGULO_FABRIC_CLIENT_FOOD_PRINTER_OK screen rendered, power clicks, 10 paid ticks restored, exactly one output");
                client.stop();
            }
        }
    }

    private static void placeAndFeed(ServerLevel world) {
        world.setBlockAndUpdate(PRINTER.south().below(), Blocks.STONE.defaultBlockState());
        require(world.setBlockAndUpdate(PRINTER, SinguloFabric.FOOD_PRINTER.defaultBlockState()), "Could not place printer");
        world.players().getFirst().teleportTo(0.5, 80, 1.5);
        var storage = ItemStorage.SIDED.find(world, PRINTER, Direction.UP);
        require(storage != null, "Production printer item port is unavailable");
        try (var tx = Transaction.openOuter()) {
            for (int kind : new int[]{FoodPaste.PROTEIN, FoodPaste.CARB}) {
                var cartridge = new ItemStack(FoodItems.CARTRIDGE);
                FoodPaste.set(cartridge, kind, FOOD.cost(kind));
                require(storage.insert(ItemVariant.of(cartridge), 1, tx) == 1, "Printer rejected typed cartridge");
            }
            tx.commit();
        }
        givePower(printer(world), PAID_FE);
    }

    private static FoodPrinterBlockEntity printer(ServerLevel world) {
        if (world.getBlockEntity(PRINTER) instanceof FoodPrinterBlockEntity printer) return printer;
        throw new IllegalStateException("Production printer block entity is missing");
    }

    private static void checkPaidJob(ServerLevel world, boolean enabled) {
        var printer = printer(world);
        require(printer.enabled() == enabled && printer.printing() == FOOD.ordinal() && printer.progress() == PAID_TICKS
                        && printer.energy().getAmount() == 0 && printer.items().getItem(FoodPrinterBlockEntity.OUTPUT).isEmpty()
                        && printer.paste(FoodPaste.PROTEIN) == 0 && printer.paste(FoodPaste.CARB) == 0,
                "Server did not retain the original paid job, inventory, progress and power state");
    }

    private static boolean paidMenu(FoodPrinterScreen screen, boolean enabled) {
        if (screen == null) return false;
        var menu = screen.getMenu();
        return menu.pos().equals(PRINTER) && menu.value(FoodPrinterBlockEntity.D_PRINTING) == FOOD.ordinal()
                && menu.value(FoodPrinterBlockEntity.D_PROGRESS) == PAID_TICKS
                && menu.value(FoodPrinterBlockEntity.D_ENERGY) == 0
                && menu.value(FoodPrinterBlockEntity.D_ENABLED) == (enabled ? 1 : 0)
                && menu.value(FoodPrinterBlockEntity.D_STATE) == (enabled ? FoodPrinterBlockEntity.S_NO_POWER : FoodPrinterBlockEntity.S_OFF);
    }

    private static void givePower(FoodPrinterBlockEntity printer, int amount) {
        try (var tx = Transaction.openOuter()) {
            require(printer.energy().insert(amount, tx) == amount, "Production printer rejected scheduled energy");
            tx.commit();
        }
    }

    private static void togglePower(FoodPrinterScreen screen) {
        int x = (screen.width - FoodPrinterMenu.WIDTH) / 2 + GuiFrame.powerX(FoodPrinterMenu.WIDTH) + GuiFrame.POWER_SIZE / 2;
        int y = (screen.height - FoodPrinterMenu.HEIGHT) / 2 + GuiFrame.POWER_Y + GuiFrame.POWER_SIZE / 2;
        require(screen.mouseClicked(x, y, 0), "Rendered printer power control did not accept click");
        screen.mouseReleased(x, y, 0);
    }

    private void open(Minecraft client, Stage next) {
        advance(next);
        client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(PRINTER).add(0, 0, 0.49), Direction.SOUTH, PRINTER, false));
    }

    private void leave(Minecraft client) {
        advance(Stage.LEAVING);
        client.player.closeContainer();
        client.level.disconnect();
        client.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")));
        client.setScreen(new TitleScreen());
    }

    private boolean done() {
        if (!serverTask.isDone()) return false;
        serverTask.join();
        return true;
    }

    private void onServer(Minecraft client, Consumer<ServerLevel> task) {
        var server = client.getSingleplayerServer();
        serverTask = server.submit(() -> task.accept(server.overworld()));
    }

    private void advance(Stage next) {
        LOG.info("Food printer probe: {}", next);
        stage = next;
        age = 0;
    }

    private static boolean inWorld(Minecraft c) {
        return c.level != null && c.player != null && c.gameMode != null && c.getSingleplayerServer() != null
                && c.screen == null && c.getOverlay() == null;
    }

    private static boolean readyToUse(Minecraft c) {
        return inWorld(c) && c.level.getBlockState(PRINTER).is(SinguloFabric.FOOD_PRINTER)
                && c.player.distanceToSqr(Vec3.atCenterOf(PRINTER)) < 9;
    }

    private static java.nio.file.Path image(Minecraft client, String name) {
        return client.gameDirectory.toPath().resolve("screenshots").resolve(name);
    }

    private static void capture(Minecraft client, String name) {
        Screenshot.grab(client.gameDirectory, name, client.getMainRenderTarget(),
                status -> LOG.info("Screenshot: {}", status.getString()));
    }

    private static boolean readable(Minecraft client, String name) {
        try {
            var file = image(client, name).toFile();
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
