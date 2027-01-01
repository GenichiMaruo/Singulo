package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.client.ProcessingMachineScreen;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.LoggerFactory;

/** Run after the accelerator proof, sharing its disposable world, empty hand and screenshot checks. */
final class ClientLaserCoolerProbe {
    private static final BlockPos POS = new BlockPos(0, 80, -2);
    private static final String JA = "cooler-ja_jp", EN = "cooler-en_us";
    private enum Step { PLACE, OPEN, INSERT, PAUSED, EJECT, VERIFY, DONE, BOARD, BOARD_INSERT, BOARD_EJECT, BOARD_RETURN, BOARD_DONE }
    private Step step = Step.PLACE;
    private CompletableFuture<Void> check;
    private boolean paused, enabled;
    private Language original;

    ClientLaserCoolerProbe() {
        LaserCooler.menuEnabled = true;
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof ProcessingMachineScreen panel) || !panel.getMenu().isLaserCooler()) return;
            ScreenEvents.afterRender(screen).register((s, graphics, x, y, delta) -> {
                var menu = panel.getMenu();
                if (menu.value(ProcessingMachineMenu.LOADED_USES) != 24_000 || menu.laserCatalystSlot().hasItem()) return;
                if (step == Step.PAUSED && !paused && !menu.powered()) {
                    labels(panel, "レーザー冷却器", "液体窒素", "液体ヘリウム");
                    graphics.flush();
                    ClientAcceleratorProbe.capture(client, JA);
                    paused = true;
                } else if (step == Step.EJECT && !enabled && menu.value(ProcessingMachineMenu.STATUS) == ProcessingMachine.IDLE) {
                    labels(panel, "Laser Cooler", "Liquid Nitrogen", "Liquid Helium");
                    graphics.flush();
                    ClientAcceleratorProbe.capture(client, EN);
                    enabled = true;
                }
            });
        });
    }

    private static void labels(ProcessingMachineScreen panel, String title, String nitrogen, String helium) {
        var lang = Language.getInstance();
        require(panel.getTitle().getString().equals(title)
                && lang.getOrDefault("fluid_type.singulo.liquid_nitrogen").equals(nitrogen)
                && lang.getOrDefault("fluid_type.singulo.liquid_helium").equals(helium)
                && lang.has("gui.singulo.catalyst.remaining") && lang.has("gui.singulo.catalyst.eject_hint"),
                "Missing localized cooler labels: " + title);
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalStateException(message);
    }

    private static void place(ServerLevel world) {
        var block = BuiltInRegistries.BLOCK.get(SinguloFabric.id("laser_cooler"));
        world.setBlockAndUpdate(POS, block.defaultBlockState());
        var machine = (ProcessingMachine) world.getBlockEntity(POS);
        require(machine.togglePower(), "Could not pause cooler");
        try (var tx = Transaction.openOuter()) {
            long bucket = FluidConstants.BUCKET;
            require(machine.energy().insert(40_000, tx) == 40_000
                    && machine.fluidPort().insert(FluidVariant.of(SinguloFabric.NITROGEN), 2 * bucket, tx) == 2 * bucket
                    && machine.fluidPort().insert(FluidVariant.of(LaserCooler.LIQUID_HELIUM), 3 * bucket, tx) == 3 * bucket,
                    "Cooler supply rejected");
            tx.commit();
        }
        var bag = world.players().getFirst().getInventory();
        require(bag.getItem(9).isEmpty(), "Occupied catalyst fixture slot");
        bag.setItem(9, new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("muon_catalyst"))));
    }

    private static void click(ProcessingMachineScreen panel, int x, int y) {
        x += (panel.width - 176) / 2;
        y += (panel.height - panel.getMenu().screenHeight()) / 2;
        require(panel.mouseClicked(x, y, 0), "Missed cooler control");
        panel.mouseReleased(x, y, 0);
    }

    boolean tick(Minecraft client) {
        var server = client.getSingleplayerServer();
        var panel = client.screen instanceof ProcessingMachineScreen p ? p : null;
        var menu = panel == null ? null : panel.getMenu();
        switch (step) {
            case PLACE -> {
                if (client.screen != null) return false;
                check = server.submit(() -> place(server.overworld()));
                step = Step.OPEN;
            }
            case OPEN -> {
                if (!check.isDone()) return false;
                check.join();
                if (!client.level.getBlockState(POS).is(BuiltInRegistries.BLOCK.get(SinguloFabric.id("laser_cooler")))) return false;
                require(client.player.getMainHandItem().isEmpty(), "Expected empty hand");
                client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(POS).add(.49, 0, 0), Direction.EAST, POS, false));
                step = Step.INSERT;
            }
            case INSERT -> {
                if (menu == null || menu.powered() || !LaserCooler.activeMuon(menu.getSlot(8).getItem())) return false;
                require(menu.isLaserCooler() && menu.value(ProcessingMachineMenu.ENERGY) == 40_000
                        && menu.value(ProcessingMachineMenu.NITROGEN_MB) == 2000
                        && menu.value(ProcessingMachineMenu.HELIUM_MB) == 3000, "Cooler gauges disagree");
                client.gameMode.handleInventoryMouseClick(menu.containerId, 8, 0, ClickType.QUICK_MOVE, client.player);
                step = Step.PAUSED;
            }
            case PAUSED -> {
                if (!paused || !ClientAcceleratorProbe.pixels(client, JA, 0xD85050, 0xA3AEB8)) return false;
                // Switch only the translations in this disposable client, keeping the same open menu and GUI scale.
                original = Language.getInstance();
                Language.inject(ClientLanguage.loadFrom(client.getResourceManager(), List.of("en_us"), false));
                click(panel, 166, 9);
                step = Step.EJECT;
            }
            case EJECT -> {
                if (!enabled || !ClientAcceleratorProbe.pixels(client, EN, 0x3DBE66, 0xA3AEB8)) return false;
                Language.inject(original);
                click(panel, 119, 74);
                step = Step.VERIFY;
            }
            case VERIFY -> {
                var muon = BuiltInRegistries.ITEM.get(SinguloFabric.id("muon_catalyst"));
                if (menu == null || menu.value(ProcessingMachineMenu.LOADED_ITEM) != -1
                        || client.player.getInventory().countItem(muon) != 1) return false;
                check = server.submit(() -> {
                    var level = server.overworld();
                    var m = (ProcessingMachine) level.getBlockEntity(POS);
                    require(m.loadedCatalyst().isEmpty() && m.inventory().getItem(5).isEmpty()
                            && m.energy().getAmount() == 40_000 && m.saveWithoutMetadata(level.registryAccess()).getBoolean("enabled")
                            && level.players().getFirst().getInventory().countItem(muon) == 1, "Cooler return/sync failed");
                });
                step = Step.DONE;
            }
            case DONE -> {
                if (!check.isDone()) return false;
                check.join();
                LoggerFactory.getLogger(ClientLaserCoolerProbe.class).info(
                        "SINGULO_LASER_SCREEN_OK open=empty_hand quick_move=1 paused=ja_jp idle=en_us FE=40000 liquids=2000/3000 returned=1");
                client.player.closeContainer();
                check = server.submit(() -> {
                    server.overworld().setBlockAndUpdate(POS, SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState());
                });
                step = Step.BOARD;
            }
            case BOARD -> {
                if (!check.isDone() || client.screen != null) return false;
                check.join();
                if (!client.level.getBlockState(POS).is(SinguloFabric.PRECISION_ASSEMBLER)) return false;
                int empty = client.player.getInventory().getFreeSlot();
                require(empty >= 0 && empty < 9, "Missing empty hand for the assembler");
                client.player.getInventory().selected = empty;
                client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(POS).add(.49, 0, 0), Direction.EAST, POS, false));
                step = Step.BOARD_INSERT;
            }
            case BOARD_INSERT -> {
                if (menu == null || !menu.hasAssemblyBoard()) return false;
                var bag = client.player.getInventory();
                var slot = menu.slots.stream().filter(s -> s.container == bag && LaserCooler.activeMuon(s.getItem()))
                        .findFirst().orElse(null);
                if (slot == null) return false;
                client.gameMode.handleInventoryMouseClick(menu.containerId, slot.index, 0, ClickType.QUICK_MOVE, client.player);
                step = Step.BOARD_EJECT;
            }
            case BOARD_EJECT -> {
                if (menu == null || menu.value(ProcessingMachineMenu.LOADED_USES) != 24_000 || menu.catalystSlot().hasItem()) return false;
                var muon = BuiltInRegistries.ITEM.get(SinguloFabric.id("muon_catalyst"));
                require(menu.value(ProcessingMachineMenu.LOADED_ITEM) == BuiltInRegistries.ITEM.getId(muon)
                        && menu.value(ProcessingMachineMenu.LOADED_FILL) == 1000
                        && client.player.getInventory().countItem(muon) == 0
                        && Language.getInstance().has("gui.singulo.catalyst.loaded_hint"), "Assembler load mismatch");
                click(panel, menu.catalystSlot().x + 8, menu.catalystSlot().y + 8);
                step = Step.BOARD_RETURN;
            }
            case BOARD_RETURN -> {
                var muon = BuiltInRegistries.ITEM.get(SinguloFabric.id("muon_catalyst"));
                if (menu == null || menu.value(ProcessingMachineMenu.LOADED_ITEM) != -1
                        || client.player.getInventory().countItem(muon) != 1) return false;
                check = server.submit(() -> {
                    var world = server.overworld();
                    var machine = (ProcessingMachine) world.getBlockEntity(POS);
                    require(machine.loadedCatalyst().isEmpty() && machine.inventory().isEmpty()
                            && world.players().getFirst().getInventory().countItem(muon) == 1, "Assembler return mismatch");
                });
                step = Step.BOARD_DONE;
            }
            case BOARD_DONE -> {
                if (!check.isDone()) return false;
                check.join();
                LoggerFactory.getLogger(ClientLaserCoolerProbe.class).info(
                        "SINGULO_ASSEMBLER_SCREEN_OK open=empty_hand shift=1 remaining=24000 click=reserve returned=1");
                return true;
            }
        }
        return false;
    }
}
