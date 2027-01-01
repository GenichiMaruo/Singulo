package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.client.JetForgeScreen;
import io.github.genichimaruo.singulo.item.SinguloItem;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.LoggerFactory;
import team.reborn.energy.api.EnergyStorage;

import static io.github.genichimaruo.singulo.fabric.JetForgeMenu.Forge.*;

/** One actual controller above the accelerator test world. The server suite separately manufactures the billet. */
final class ClientJetForgeProbe {
    private static final BlockPos POS = new BlockPos(0, 112, 0), PORT = POS.east(), COIL = POS.offset(-3, 15, -5);
    private static final int WARN = 0xF0B450, BAD = 0xF06A6A, OK = 0x5BD07E;
    private enum Step { PLACE, OPEN, INCOMPLETE, LINK, LOAD, READY, LIGHT, HOLD, RUN, STOP, BREAK, RESUME, CHECK }
    private Step step = Step.PLACE;
    private CompletableFuture<Void> check;
    private Language original;
    private String shot;
    private final Item billet;
    // Server thread only. Do not tick or edit the controller's fields from the client.
    private JetForge machine;
    private long supplied;

    ClientJetForgeProbe() {
        PenroseIgnition.PARTS.put(PenroseIgnition.Role.STABILIZER,
                Accelerator.registerBlock("reactor_stabilizer", new Block(Block.Properties.of().strength(5, 12))));
        PenroseIgnition.SEED = Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("singularity_seed"),
                new SinguloItem(new Item.Properties(), 5, false));
        PenroseIgnition.CORE = PortCatalystItem.registerIsolated("singularity_core", 5, 72_000);
        billet = Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("collapsar_billet"),
                new SinguloItem(new Item.Properties().rarity(Rarity.EPIC), 5, false));
        Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("collapsar_ingot"), new SinguloItem(new Item.Properties(), 5, false));
        Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("degenerate_matter_shell"),
                new SinguloItem(new Item.Properties().rarity(Rarity.RARE), 4, false));
        JetForge.register();
        MenuScreens.register(JetForgeMenu.type, JetForgeScreen::new);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (machine == null || machine.getLevel() != server.overworld()) return;
            long limit = machine.bh == JetForge.IGNITING ? JetForge.IGNITION
                    : machine.bh == JetForge.ACTIVE ? JetForge.IGNITION + 2_000_000_000L : 0;
            if (supplied < limit) {
                long amount = Math.min(JetForge.MAX_INPUT, limit - supplied);
                pay(server.overworld(), amount);
                supplied += amount;
            }
        });
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof JetForgeScreen panel)) return;
            ScreenEvents.afterRender(screen).register((s, graphics, x, y, delta) -> {
                if (shot != null) return;
                var m = panel.getMenu();
                boolean capture = switch (step) {
                    case INCOMPLETE -> m.value(HOLD) == JetForge.BROKEN && m.value(FORMED) == 0;
                    case READY -> m.value(BATCH) == 4 && m.value(FORMED) == 1 && m.value(SEED) == 1 && m.value(COOLANT) == 1000;
                    case LIGHT -> m.value(BH) == JetForge.IGNITING && m.value(IGNITION_PCT) == 100;
                    case HOLD -> m.value(HOLD) == JetForge.HELD && m.value(BUFFER_MFE) == 2000;
                    case RUN -> m.value(PHASE) == JetForge.IGNITE && m.value(PAYMENT_FE) == 62_500_000;
                    case STOP -> m.value(HOLD) == JetForge.NO_POWER && m.value(PHASE_TICK) == 32;
                    case BREAK -> m.value(HOLD) == JetForge.BROKEN && m.value(PHASE_TICK) == 32;
                    default -> false;
                };
                if (!capture) return;
                String title = step == Step.HOLD ? "Jet Forge Core" : "ジェット鍛造炉の制御核";
                require(panel.getTitle().getString().equals(title), "Unexpected title: " + panel.getTitle().getString());
                graphics.flush();
                shot = "forge-" + step.name().toLowerCase(java.util.Locale.ROOT) + (step == Step.HOLD ? "-en_us" : "-ja_jp");
                ClientAcceleratorProbe.capture(client, shot);
            });
        });
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalStateException("Forge: " + message);
    }

    private static void pay(ServerLevel level, long amount) {
        var input = EnergyStorage.SIDED.find(level, PORT, Direction.DOWN);
        try (var tx = Transaction.openOuter()) {
            require(input != null && input.insert(amount, tx) == amount, "Power delivery");
            tx.commit();
        }
    }

    private void place(ServerLevel world) {
        for (int y = 0; y < JetForgeLayout.H; y++) for (int x = 0; x < JetForgeLayout.W; x++)
            for (int z = 0; z < JetForgeLayout.D; z++) {
                var block = JetForgeLayout.slot(x, y, z).block();
                if (block == null || block == JetForge.controller) continue;
                var pos = POS.offset(x - JetForgeLayout.CX, y, JetForgeLayout.CZ - z);
                if (!pos.equals(COIL)) world.setBlockAndUpdate(pos, block.defaultBlockState());
            }
        require(world.getBlockState(PORT).is(JetForge.FOUNDATION), "Missing panel");
        world.setBlockAndUpdate(PORT, AcceleratorPort.block.defaultBlockState());
        world.setBlockAndUpdate(POS, JetForge.controller.defaultBlockState());
        world.setBlockAndUpdate(POS.south(2).below(), Blocks.STONE.defaultBlockState());
        var player = world.players().getFirst();
        var bag = player.getInventory();
        for (int i = 9; i <= 12; i++) require(bag.getItem(i).isEmpty(), "Test inventory not empty");
        bag.setItem(9, new ItemStack(PenroseIgnition.SEED, 2));
        bag.setItem(10, new ItemStack(billet));
        bag.setItem(11, new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("mass_pellet")), 16));
        bag.setItem(12, new ItemStack(JetForge.cassette, 2));
        player.teleportTo(.5, 112, 2.5);
        machine = (JetForge) world.getBlockEntity(POS);
    }

    private boolean ready() {
        if (!check.isDone()) return false;
        check.join();
        return true;
    }

    private static void use(Minecraft client, BlockPos pos) {
        int empty = client.player.getInventory().getFreeSlot();
        require(empty >= 0 && empty < 9, "Empty hand");
        client.player.getInventory().selected = empty;
        client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0, .49), Direction.SOUTH, pos, false));
    }

    private boolean pixels(Minecraft client, int color) {
        if (shot == null) return false;
        var path = client.gameDirectory.toPath().resolve("screenshots/singulo-accelerator-" + shot + ".png");
        if (!Files.isRegularFile(path)) return false;
        try {
            var image = ImageIO.read(path.toFile());
            if (image == null) return false;
            var window = client.getWindow();
            int scale = (int) window.getGuiScale();
            int left = (window.getGuiScaledWidth() - JetForgeMenu.WIDTH) / 2;
            int top = (window.getGuiScaledHeight() - JetForgeMenu.HEIGHT) / 2;
            int led = 0, star = 0, bars = 0;
            for (int y = 4; y < 15; y++) for (int x = 187; x < 206; x++) {
                if ((image.getRGB((left + x) * scale + scale / 2, (top + y) * scale + scale / 2) & 0xFFFFFF) == color) led++;
            }
            for (int y = 86; y < 99; y++) for (int x = 85; x < 98; x++) {
                if ((image.getRGB((left + x) * scale + scale / 2, (top + y) * scale + scale / 2) & 0xFFFFFF) == 0xFFB070) star++;
            }
            for (int i = 0; i < 4; i++) {
                int x = left + JetForgeMenu.CONTENT_X + 132 + 5 * i;
                if ((image.getRGB(x * scale + scale / 2, (top + 26) * scale + scale / 2) & 0xFFFFFF) == 0xBFE6FF) bars++;
            }
            if (step == Step.READY) require(bars == 4, "Default parallel indicator");
            require(led >= 6 && (step == Step.READY ? star >= 4 : star == 0), "Status or ignition icon: " + shot);
            LoggerFactory.getLogger(ClientJetForgeProbe.class).info("SINGULO_JET_FORGE_PIXELS_OK {} {}x{} scale={} led={} star={} bars={}",
                    shot, image.getWidth(), image.getHeight(), scale, led, star, bars);
            shot = null;
            return true;
        } catch (IOException e) {
            return false; // The screenshot worker may still be writing the file.
        }
    }

    boolean tick(Minecraft client) {
        var server = client.getSingleplayerServer();
        var panel = client.screen instanceof JetForgeScreen f ? f : null;
        var menu = panel == null ? null : panel.getMenu();
        switch (step) {
            case PLACE -> {
                if (client.screen != null) return false;
                check = server.submit(() -> place(server.overworld()));
                step = Step.OPEN;
            }
            case OPEN -> {
                if (!ready() || !client.level.getBlockState(POS).is(JetForge.controller)
                        || client.player.distanceToSqr(Vec3.atCenterOf(POS)) > 9) return false;
                use(client, POS);
                step = Step.INCOMPLETE;
            }
            case INCOMPLETE -> {
                if (!pixels(client, BAD)) return false;
                require(menu != null && menu.slots.size() == 43 && menu.value(BATCH) == 1, "Initial menu");
                client.player.closeContainer();
                check = server.submit(() -> { server.overworld().setBlockAndUpdate(COIL, JetForge.CONFINEMENT_COIL.defaultBlockState()); });
                step = Step.LINK;
            }
            case LINK -> {
                if (!ready() || client.screen != null) return false;
                check = server.submit(() -> {
                    var world = server.overworld();
                    if (!machine.formed) return;
                    require(((AcceleratorPort) world.getBlockEntity(PORT)).owner() == machine, "Unlinked port");
                    try (var tx = Transaction.openOuter()) {
                        var fluid = FluidStorage.SIDED.find(world, PORT, Direction.UP);
                        require(fluid.insert(FluidVariant.of(LaserCooler.LIQUID_HELIUM), FluidConstants.BUCKET, tx)
                                == FluidConstants.BUCKET, "Helium");
                        tx.commit();
                    }
                    connected = true;
                });
                step = Step.LOAD;
            }
            case LOAD -> {
                if (!ready()) return false;
                if (!connected) { step = Step.LINK; return false; }
                use(client, PORT);
                step = Step.READY;
            }
            case READY -> {
                if (menu == null || !menu.getSlot(7).hasItem() || menu.value(FORMED) == 0) return false;
                if (!loaded) {
                    require(menu.getSlot(7).getItem().getCount() == 2 && menu.value(IGNITION_GFE) == 25, "Seed and cost");
                    for (int slot : new int[]{7, 7, 8, 9, 10, 10})
                        client.gameMode.handleInventoryMouseClick(menu.containerId, slot, 0, ClickType.QUICK_MOVE, client.player);
                    loaded = true;
                    return false;
                }
                if (!pixels(client, WARN)) return false;
                require(menu.getSlot(0).getItem().getCount() == 1 && menu.getSlot(7).getItem().getCount() == 1
                        && menu.getSlot(1).getItem().is(billet) && menu.getSlot(2).getItem().getCount() == 16, "Shift feed");
                require(menu.getSlot(SLOT_CASSETTE).getItem().is(JetForge.cassette)
                        && menu.getSlot(SLOT_CASSETTE).getItem().getCount() == 1
                        && menu.getSlot(10).getItem().getCount() == 1, "Cassette rail limit");
                double x = (panel.width - JetForgeMenu.WIDTH) / 2 + JetForgeMenu.CONTENT_X + 85;
                double y = (panel.height - JetForgeMenu.HEIGHT) / 2 + 92;
                require(panel.mouseClicked(x, y, 0), "Ignition click");
                panel.mouseReleased(x, y, 0);
                step = Step.LIGHT;
            }
            case LIGHT -> {
                if (!pixels(client, WARN)) return false;
                require(!menu.getSlot(0).mayPickup(client.player) && menu.value(IGNITION_SECS) > 0, "Unlocked ignition");
                client.gameMode.handleInventoryMouseClick(menu.containerId, 0, 0, ClickType.QUICK_MOVE, client.player);
                original = Language.getInstance();
                Language.inject(ClientLanguage.loadFrom(client.getResourceManager(), List.of("en_us"), false));
                check = server.submit(() -> { server.overworld().setBlockAndUpdate(POS.south(), Blocks.REDSTONE_BLOCK.defaultBlockState()); });
                step = Step.HOLD;
            }
            case HOLD -> {
                if (!ready() || !pixels(client, WARN)) return false;
                require(menu.value(PHASE) == JetForge.IDLE && menu.value(CORE) == 1 && !menu.getSlot(0).hasItem()
                        && menu.getSlot(7).getItem().getCount() == 1 && menu.value(COOLANT) == 1000, "Redstone did not hold");
                Language.inject(original);
                check = server.submit(() -> { server.overworld().setBlockAndUpdate(POS.south(), Blocks.AIR.defaultBlockState()); });
                step = Step.RUN;
            }
            case RUN -> {
                if (!ready() || !pixels(client, OK)) return false;
                require(menu.value(BATCH) == 1 && menu.value(TOTAL) == 1570 && menu.value(IRRADIATE_FE) == 250_000_000 && menu.value(COOLANT) == 0
                        && !menu.getSlot(1).hasItem() && !menu.getSlot(2).hasItem(), "Reservation or timing");
                step = Step.STOP;
            }
            case STOP -> {
                if (!pixels(client, WARN)) return false;
                require(menu.value(ELAPSED) == 92 && menu.value(BUFFER_MFE) == 0 && menu.value(PAYMENT_FE) == 0, "Unpaid work");
                client.gameMode.handleInventoryMouseClick(menu.containerId, SLOT_CASSETTE, 0, ClickType.QUICK_MOVE, client.player);
                check = server.submit(() -> { server.overworld().setBlockAndUpdate(COIL, Blocks.AIR.defaultBlockState()); });
                step = Step.BREAK;
            }
            case BREAK -> {
                if (!ready() || !pixels(client, BAD)) return false;
                check = server.submit(() -> {
                    require(machine.items.getItem(SLOT_CASSETTE).isEmpty()
                            && server.overworld().players().getFirst().getInventory().countItem(JetForge.cassette) == 2,
                            "Cassette removal or duplicate");
                    require(!machine.formed && machine.consumed == 2_000_000_000L && machine.ticks == 32, "Lost payment");
                    server.overworld().setBlockAndUpdate(COIL, JetForge.CONFINEMENT_COIL.defaultBlockState());
                });
                step = Step.RESUME;
            }
            case RESUME -> {
                if (!ready() || menu == null || menu.value(FORMED) == 0 || menu.value(HOLD) != JetForge.NO_POWER) return false;
                check = server.submit(() -> pay(server.overworld(), 62_500_000));
                step = Step.CHECK;
            }
            case CHECK -> {
                if (!ready() || menu == null || menu.value(PHASE_TICK) != 33 || menu.value(HOLD) != JetForge.NO_POWER) return false;
                require(menu.value(ELAPSED) == 93 && menu.value(BUFFER_MFE) == 0 && !menu.getSlot(4).hasItem(), "Resume");
                LoggerFactory.getLogger(ClientJetForgeProbe.class).info(
                        "SINGULO_JET_FORGE_SCREEN_OK controller=1 port=1 ignition=1 redstone=1 paid=32 repaired=33 screens=7 cassette=1 removed=1");
                return true;
            }
        }
        return false;
    }

    private boolean loaded, connected;
}
