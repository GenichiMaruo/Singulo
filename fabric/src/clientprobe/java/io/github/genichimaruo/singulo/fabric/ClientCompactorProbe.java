package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.client.AcceleratorScreen;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.LoggerFactory;
import team.reborn.energy.api.EnergyStorage;

/** Unlined RC1 shell in the existing disposable world. No assembly boards or special ports. */
final class ClientCompactorProbe {
    private static final BlockPos POS = new BlockPos(10, 80, 0), RAM = POS.south(2).above(3);
    private static final String RUN = "compactor-running-ja_jp", OFF = "compactor-off-en_us",
            BROKEN = "compactor-broken-ja_jp", LINED = "compactor-lined-ja_jp";
    private enum Step { PLACE, OPEN, LOAD, RUNNING, PAUSE, RESUME, BREAK, REPAIR, FINISH, RAILS, LINED }
    private Step step = Step.PLACE;
    private CompletableFuture<Void> check;
    private Language original;
    private int held, pauseTicks;
    private boolean running, paused, broken, lined, fed;

    ClientCompactorProbe() {
        DegenerateCompactor.registerPrecursor();
        DegenerateCompactor.register();
        MenuScreens.register(AcceleratorMenu.compactorType, AcceleratorScreen::new);
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof AcceleratorScreen panel) || !panel.getMenu().compactor()) return;
            ScreenEvents.afterRender(screen).register((s, graphics, x, y, delta) -> {
                var menu = panel.getMenu();
                int state = menu.value(5);
                if (step == Step.RUNNING && !running && state == ProcessingMachine.RUNNING
                        && menu.value(0) >= 2 && menu.value(20) == 20_000 && menu.value(9) == 5) {
                    require(panel.getTitle().getString().equals("縮退圧縮炉コントローラー"), "Japanese compactor title");
                    graphics.flush();
                    ClientAcceleratorProbe.capture(client, RUN);
                    running = true;
                }
                if (step == Step.LINED && !lined && state == ProcessingMachine.RUNNING
                        && menu.value(20) == 13_334 && menu.value(15) == 1 && menu.value(1) == 95) {
                    require(menu.getSlot(5).getItem().is(Accelerator.upgrade)
                            && menu.getSlot(6).getItem().is(SinguloFabric.CAPACITY_UPGRADE_1)
                            && panel.getTitle().getString().equals("縮退圧縮炉コントローラー"), "Lined controller and rails");
                    graphics.flush();
                    ClientAcceleratorProbe.capture(client, LINED);
                    lined = true;
                }
                if (step == Step.PAUSE && !paused && state == ProcessingMachine.OFF && (menu.value(10) & 1) == 0) {
                    require(panel.getTitle().getString().equals("Degenerate Compactor Controller"), "English compactor title");
                    graphics.flush();
                    ClientAcceleratorProbe.capture(client, OFF);
                    paused = true;
                }
                if (step == Step.REPAIR && !broken && state == ProcessingMachine.UNFORMED && menu.value(9) == 0) {
                    graphics.flush();
                    ClientAcceleratorProbe.capture(client, BROKEN);
                    broken = true;
                }
            });
        });
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalStateException(message);
    }

    private static ItemStack stack(String name, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(name)), count);
    }

    private static void feed(ServerLevel level) {
        try (var tx = Transaction.openOuter()) {
            var port = EnergyStorage.SIDED.find(level, POS, Direction.DOWN);
            require(port != null && port.insert(400_000, tx) == 400_000, "Compactor FE rejected");
            tx.commit();
        }
    }

    private static void place(ServerLevel level) {
        CompactorShell.build(POS, Direction.SOUTH, (part, target) -> level.setBlockAndUpdate(target, part.defaultBlockState()));
        level.setBlockAndUpdate(POS.north(2).below(), Blocks.STONE.defaultBlockState());
        var player = level.players().getFirst();
        var bag = player.getInventory();
        require(bag.getItem(9).isEmpty() && bag.getItem(10).isEmpty(), "Expected free test slots");
        bag.setItem(9, stack("compressed_block_2", 6));
        bag.setItem(10, stack("pressure_crystal", 1));
        try (var tx = Transaction.openOuter()) {
            var inlet = FluidStorage.SIDED.find(level, POS, Direction.NORTH);
            long half = 4 * FluidConstants.BUCKET;
            require(inlet.insert(FluidVariant.of(SinguloFabric.NITROGEN), half, tx) == half, "Test nitrogen rejected");
            tx.commit();
        }
        player.teleportTo(10.5, 80, -1.5);
        feed(level);
    }

    private boolean ready() {
        if (!check.isDone()) return false;
        check.join();
        return true;
    }

    boolean tick(Minecraft client) {
        var server = client.getSingleplayerServer();
        var panel = client.screen instanceof AcceleratorScreen p && p.getMenu().compactor() ? p : null;
        var menu = panel == null ? null : panel.getMenu();
        switch (step) {
            case PLACE -> {
                if (client.screen != null) return false;
                check = server.submit(() -> place(server.overworld()));
                step = Step.OPEN;
            }
            case OPEN -> {
                if (!ready() || !client.level.getBlockState(POS).is(DegenerateCompactor.controller)
                        || client.player.distanceToSqr(Vec3.atCenterOf(POS)) > 9) return false;
                int empty = client.player.getInventory().getFreeSlot();
                require(empty >= 0 && empty < 9, "Missing empty hand");
                client.player.getInventory().selected = empty;
                client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(POS).add(0, 0, -.49), Direction.NORTH, POS, false));
                step = Step.LOAD;
            }
            case LOAD -> {
                if (menu == null || menu.value(9) != 5 || !menu.getSlot(7).hasItem() || !menu.getSlot(8).hasItem()) return false;
                require(menu.value(5) == ProcessingMachine.IDLE && menu.value(2) == 400_000 && menu.value(3) == 4_000_000
                        && menu.value(16) == BuiltInRegistries.FLUID.getId(SinguloFabric.NITROGEN) + 1
                        && menu.value(17) == 4000 && menu.slots.size() == 43 && menu.value(10) == 3, "Initial compactor state");
                for (int i : new int[]{7, 8})
                    client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.QUICK_MOVE, client.player);
                step = Step.RUNNING;
            }
            case RUNNING -> {
                if (!running || menu == null) return false;
                require(menu.value(1) == 200 && menu.value(4) == 20_000 && menu.value(2) + 20_000 * menu.value(0) == 400_000,
                        "Compactor payment mismatch");
                original = Language.getInstance();
                Language.inject(ClientLanguage.loadFrom(client.getResourceManager(), List.of("en_us"), false));
                ClientAcceleratorProbe.click(panel);
                step = Step.PAUSE;
            }
            case PAUSE -> {
                if (!paused || menu == null) return false;
                held = menu.value(0);
                require(held >= 2 && menu.value(20) == 0 && menu.value(2) + held * 20_000 == 400_000, "Pause lost paid work");
                step = Step.RESUME;
            }
            case RESUME -> {
                if (++pauseTicks < 8 || !ClientAcceleratorProbe.pixels(client, RUN, 0x3DBE66, 0x5BD07E)
                        || !ClientAcceleratorProbe.pixels(client, OFF, 0xD85050, 0xA3AEB8)) return false;
                require(menu != null && menu.value(0) == held && menu.value(5) == ProcessingMachine.OFF, "Pause advanced");
                Language.inject(original);
                ClientAcceleratorProbe.click(panel);
                step = Step.BREAK;
            }
            case BREAK -> {
                if (menu == null || menu.value(0) <= held || menu.value(5) != ProcessingMachine.RUNNING) return false;
                check = server.submit(() -> {
                    var world = server.overworld();
                    require(world.getBlockState(RAM).is(DegenerateCompactor.ram), "Missing real ram");
                    world.setBlockAndUpdate(RAM, Blocks.AIR.defaultBlockState());
                });
                step = Step.REPAIR;
            }
            case REPAIR -> {
                if (!ready() || !broken || !ClientAcceleratorProbe.pixels(client, BROKEN, 0x3DBE66, 0xF06A6A)) return false;
                require(menu != null && menu.value(0) == 0 && menu.value(20) == 0 && menu.getSlot(0).getItem().getCount() == 6
                        && menu.getSlot(1).getItem().getCount() == 1 && !menu.getSlot(4).hasItem(), "Broken shell state");
                check = server.submit(() -> {
                    var world = server.overworld();
                    world.setBlockAndUpdate(RAM, DegenerateCompactor.ram.defaultBlockState());
                    feed(world);
                });
                step = Step.FINISH;
            }
            case FINISH -> {
                if (!ready() || menu == null || menu.value(9) != 5 || menu.value(5) != ProcessingMachine.RUNNING) return false;
                require(menu.value(20) == 20_000 && menu.value(0) > 0 && (menu.value(10) & 1) == 1 && menu.value(17) == 4000, "Repair did not resume");
                LoggerFactory.getLogger(ClientCompactorProbe.class).info(
                        "SINGULO_COMPACTOR_SCREEN_OK open=empty_hand quick_moves=2 power_clicks=2 held={} size=5/0/5 FE_per_tick=20000 LN2_mB=4000",
                        held);
                check = server.submit(() -> {
                    var world = server.overworld();
                    var bag = world.players().getFirst().getInventory();
                    require(bag.getItem(9).isEmpty() && bag.getItem(10).isEmpty(), "Shift input not consumed");
                    bag.setItem(9, new ItemStack(Accelerator.upgrade));
                    bag.setItem(10, new ItemStack(SinguloFabric.CAPACITY_UPGRADE_1));
                    require(world.getBlockState(POS.west()).is(DegenerateCompactor.plate), "Expected a panel");
                    world.setBlockAndUpdate(POS.west(), DegenerateCompactor.lining.defaultBlockState());
                });
                step = Step.RAILS;
            }
            case RAILS -> {
                if (!ready() || menu == null || menu.value(15) != 1 || menu.value(2) != 0
                        || !menu.getSlot(7).getItem().is(Accelerator.upgrade)
                        || !menu.getSlot(8).getItem().is(SinguloFabric.CAPACITY_UPGRADE_1)) return false;
                require(menu.value(1) == 190 && menu.value(4) == 20_000, "Lining rate");
                for (int i : new int[]{7, 8})
                    client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.QUICK_MOVE, client.player);
                step = Step.LINED;
            }
            case LINED -> {
                if (!ready() || menu == null || menu.value(1) != 95 || menu.value(4) != 13_334) return false;
                if (!fed && menu.value(2) == 0 && menu.value(5) == ProcessingMachine.NO_POWER) {
                    fed = true;
                    check = server.submit(() -> feed(server.overworld()));
                    return false;
                }
                if (!lined || !ClientAcceleratorProbe.pixels(client, LINED, 0x3DBE66, 0x5BD07E)) return false;
                require(menu.value(3) == 4_000_000 && menu.value(17) == 4000, "Lined compactor buffer");
                LoggerFactory.getLogger(ClientCompactorProbe.class).info(
                        "SINGULO_COMPACTOR_LINED_UI_OK lining=1 rails=5/6 ticks=95 FE_per_tick=13334 Mk1=4000000");
                return true;
            }
        }
        return false;
    }
}
