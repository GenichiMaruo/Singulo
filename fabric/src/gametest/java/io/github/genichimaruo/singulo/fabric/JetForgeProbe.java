package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.fabric.JetForgeMenu.Forge;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import team.reborn.energy.api.EnergyStorage;

import static io.github.genichimaruo.singulo.fabric.JetForge.*;

/** The original billet chain and a separate parallel run with compactor and assembler outputs. */
final class JetForgeProbe {
    private final GameTestHelper h;
    private final ServerLevel world;
    private final BlockPos p, coil, feed, outlet;
    private JetForge forge;
    private long remaining;

    JetForgeProbe(GameTestHelper h) {
        this.h = h;
        world = h.getLevel();
        // GameTestHelper coordinates start at the structure block, NBT starts at its offset.
        var origin = h.<net.minecraft.world.level.block.entity.StructureBlockEntity>getBlockEntity(BlockPos.ZERO)
                .getStructurePos();
        p = h.absolutePos(origin.offset(16, 10, 15));
        feed = p.east();
        outlet = p.west();
        coil = h.absolutePos(origin.offset(13, 25, 10));
        h.onEachTick(() -> {
            if (remaining == 0) return;
            long payment = Math.min(remaining, Math.min(MAX_INPUT, forge.power.getCapacity() - forge.buffer));
            if (payment > 0) {
                AcceleratorGameTests.supply(h, feed, payment);
                remaining -= payment;
            }
        });
    }

    private void reload() {
        var data = forge.saveWithoutMetadata(world.registryAccess());
        world.removeBlockEntity(p);
        forge = new JetForge(p, world.getBlockState(p));
        world.setBlockEntity(forge);
        forge.loadWithComponents(data, world.registryAccess());
        h.assertTrue(!forge.formed, "Cached forge validity survived reload");
        disconnected();
    }

    private ServerPlayer operator() {
        var cookie = CommonListenerCookie.createInitial(
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "ForgeMenu"), false);
        var actor = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        actor.setPos(p.getX() + .5, p.getY(), p.getZ() + 1.5);
        return actor;
    }

    private void ignitionMenu() {
        var actor = operator();
        var menu = forge.createMenu(13, actor.getInventory(), actor);
        h.assertTrue(menu != null && !menu.clickMenuButton(actor, 0), "Inactive menu ignited");
        actor.containerMenu = menu;
        actor.setPos(p.getX() + JetForgeLayout.W + 10, p.getY(), p.getZ());
        h.assertTrue(!menu.stillValid(actor) && !menu.clickMenuButton(actor, 0), "Out-of-range ignition");
        actor.setPos(p.getX() + .5, p.getY(), p.getZ() + 1.5);
        h.assertTrue(!menu.clickMenuButton(actor, 1) && menu.clickMenuButton(actor, 0)
                && !menu.clickMenuButton(actor, 0) && !menu.getSlot(0).mayPickup(actor)
                && menu.quickMoveStack(actor, 0).isEmpty() && forge.items.getItem(0).getCount() == 1,
                "Invalid button, double ignition or unlocked seed");
        h.assertTrue(menu.value(JetForgeMenu.Forge.BH) == IGNITING
                && menu.value(JetForgeMenu.Forge.IGNITION_GFE) == 25, "Ignition data");
        actor.containerMenu = actor.inventoryMenu;
    }

    private void appendIgnition(GameTestSequence seq) {
        seq.thenExecute(() -> {
            h.assertTrue(world.getBlockState(coil).is(CONFINEMENT_COIL) && world.isEmptyBlock(p),
                    "Unexpected RC1 forge template");
            world.setBlockAndUpdate(coil, Blocks.AIR.defaultBlockState());
            for (var pos : new BlockPos[]{feed, outlet}) {
                h.assertTrue(world.getBlockState(pos).is(FOUNDATION), "Port outside plinth");
                world.setBlockAndUpdate(pos, AcceleratorPort.block.defaultBlockState());
            }
            world.setBlockAndUpdate(p, controller.defaultBlockState());
            forge = (JetForge) world.getBlockEntity(p);
            var in = ItemStorage.SIDED.find(world, p, Direction.UP);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(in.insert(ItemVariant.of(PenroseIgnition.SEED), 1, tx) == 1
                        && in.insert(ItemVariant.of(Items.STICK), 1, tx) == 0, "Seed or invalid input");
                h.assertTrue(!forge.ignite(), "Incomplete coil allowed ignition with seed");
            }
        }).thenIdle(43).thenExecute(() -> {
            h.assertTrue(!forge.formed && !forge.ignite(), "Incomplete coil allowed ignition");
            disconnected();
            world.setBlockAndUpdate(coil, AcceleratorPort.block.defaultBlockState());
        }).thenIdle(42).thenExecute(() -> {
            h.assertTrue(!forge.formed, "A port replaced a non-panel");
            disconnected();
            world.setBlockAndUpdate(coil, CONFINEMENT_COIL.defaultBlockState());
        }).thenWaitUntil(() -> h.assertTrue(forge.formed, "Original RC1 template not recognized")).thenExecute(() -> {
            var seed = ItemVariant.of(PenroseIgnition.SEED);
            var input = ItemStorage.SIDED.find(world, feed, Direction.UP);
            try (var tx = Transaction.openOuter()) {
                var direct = ItemStorage.SIDED.find(world, p, Direction.DOWN);
                h.assertTrue(direct.insert(seed, 64, tx) == 1 && input.insert(seed, 1, tx) == 0
                        && forge.items.countItem(PenroseIgnition.SEED) == 1, "Bulk core limit");
            }
            h.assertTrue(forge.items.isEmpty(), "Aborted core offer persisted");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(input.insert(seed, 1, tx) == 1 && input.insert(seed, 1, tx) == 0
                        && input.extract(seed, 1, tx) == 0, "Seed slot not shared");
                tx.commit();
            }
            var power = EnergyStorage.SIDED.find(world, p, Direction.NORTH);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(power.insert(1, tx) == 0 && power.getCapacity() == 4_000_000_000L, "Dormant power");
            }
            ignitionMenu();
            h.assertTrue(forge.bh == IGNITING && !forge.ignite(), "Repeated ignition");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(power.insert(MAX_INPUT + 1, tx) == MAX_INPUT && power.insert(1, tx) == 0
                        && EnergyStorage.SIDED.find(world, outlet, Direction.EAST).insert(1, tx) == 0, "Receipt cap");
            }
            h.assertTrue(forge.ignition == 0, "Aborted ignition payment committed");
            AcceleratorGameTests.supply(h, feed, MAX_INPUT);
        }).thenWaitUntil(() -> h.assertTrue(forge.elapsed == 199, "Missing ignition deadline")).thenExecute(() ->
                h.assertTrue(forge.ignition == MAX_INPUT && forge.left == 1, "Wrong ignition window"))
                .thenWaitUntil(() -> h.assertTrue(forge.bh == NONE, "Unpaid ignition persisted")).thenExecute(() -> {
            h.assertTrue(forge.items.getItem(0).is(PenroseIgnition.SEED) && forge.ignition == 0
                    && forge.buffer == 0 && forge.ignite(), "Aborted charge leaked or seed lost");
            remaining = IGNITION - 1;
        }).thenWaitUntil(() -> h.assertTrue(forge.elapsed == 50, "No partial ignition")).thenExecute(() -> {
            var stale = forge.power;
            reload();
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(stale.insert(1, tx) == 0, "Detached power accepted");
            }
            h.assertTrue(remaining == 0 && forge.ignition == IGNITION - 1 && forge.left == 150
                    && forge.bh == IGNITING && forge.elapsed == 50, "Ignition reload");
        }).thenWaitUntil(() -> h.assertTrue(forge.formed && forge.elapsed == 180, "Ignition not resumed"))
                .thenExecute(() -> AcceleratorGameTests.supply(h, feed, 1))
                .thenWaitUntil(() -> h.assertTrue(forge.elapsed == 319, "Missing charged sequence"))
                .thenExecute(() -> h.assertTrue(forge.bh == IGNITING && forge.ignition == IGNITION
                        && forge.items.getItem(0).getCount() == 1, "Seed consumed early"))
                .thenWaitUntil(() -> h.assertTrue(forge.bh == ACTIVE, "Core did not form"))
                .thenExecute(() -> h.assertTrue(forge.elapsed == 320 && forge.ignition == 0 && forge.items.isEmpty()
                        && forge.buffer == 0, "Ignition did not settle exactly once"));
    }

    private static Item item(String path) {
        return BuiltInRegistries.ITEM.get(SinguloFabric.id(path));
    }

    // Supply the unlined compactor's ingredients and the board's stock, not their products.
    void parallel(BlockPos pressPos) {
        var press = (DegenerateCompactor) world.getBlockEntity(pressPos);
        press.slots.setItem(0, new ItemStack(item("compressed_block_3"), 12));
        press.slots.setItem(1, new ItemStack(item("degenerate_precursor"), 12));
        press.slots.setItem(2, new ItemStack(item("compressed_metal_block_2"), 3));
        try (var tx = Transaction.openOuter()) {
            long required = 3600 * (FluidConstants.BUCKET / 1000);
            var nitrogen = FluidStorage.SIDED.find(world, pressPos, Direction.UP);
            h.assertTrue(nitrogen.insert(FluidVariant.of(SinguloFabric.NITROGEN), required, tx) == required, "Shell nitrogen");
            tx.commit();
        }
        var boardPos = pressPos.north(5);
        world.setBlockAndUpdate(boardPos, SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState());
        var board = (ProcessingMachine) world.getBlockEntity(boardPos);
        var grid = board.inventory();
        var pattern = java.util.List.of("  A  ", " DAD ", "BC CB", " DAD ", "  A  ");
        for (int i = 0; i < 21; i++) {
            int cell = ProcessingStation.assemblySquare(i);
            var part = switch (pattern.get(cell / 5).charAt(cell % 5)) {
                case 'A' -> "collapsar_ingot";
                case 'B' -> "superconducting_coil";
                case 'C' -> "entangled_element";
                case 'D' -> "nihonium_plate";
                default -> null;
            };
            if (part != null) grid.setItem(i, new ItemStack(item(part)));
        }
        grid.setItem(ProcessingStation.PRECISION_ASSEMBLER.capacitySlot(), new ItemStack(SinguloFabric.CAPACITY_UPGRADE_1));
        long[] budget = {80_000_000L, 135_000_000L};
        h.onEachTick(() -> {
            if (budget[0] > 0 && board.energy().getAmount() == 0) {
                AcceleratorGameTests.supply(h, boardPos, 200_000);
                budget[0] -= 200_000;
            }
            if (budget[1] > 0 && press.powerPort().getAmount() == 0) {
                AcceleratorGameTests.supply(h, pressPos, 100_000);
                budget[1] -= 100_000;
            }
        });

        var seq = h.startSequence();
        appendIgnition(seq);
        var shells = ItemVariant.of(item("degenerate_matter_shell"));
        var pellets = ItemVariant.of(item("mass_pellet"));
        var pasta = ItemVariant.of(item("nuclear_pasta"));
        var helium = FluidVariant.of(LaserCooler.LIQUID_HELIUM);
        var operator = operator();
        long dose = 6 * FluidConstants.BUCKET;
        seq.thenWaitUntil(() -> h.assertTrue(press.slots.countItem(shells.getItem()) == 3
                && grid.getItem(board.outputSlot()).is(cassette), "Missing manufactured shells or cassette")).thenExecute(() -> {
            h.assertTrue(budget[0] == 0 && board.energy().getAmount() == 0 && grid.countItem(cassette) == 1
                    && java.util.stream.IntStream.range(0, 21).allMatch(i -> grid.getItem(i).isEmpty())
                    && budget[1] == 0 && press.powerPort().getAmount() == 0 && press.menuValue(17) == 0, "Upstream cost");
            operator.getInventory().setItem(0, grid.removeItem(board.outputSlot(), 1));
            var hand = InteractionHand.MAIN_HAND;
            var hit = new BlockHitResult(Vec3.atCenterOf(p), Direction.SOUTH, p, false);
            h.assertTrue(world.getBlockState(p).useItemOn(operator.getItemInHand(hand), world, operator, hand, hit).consumesAction()
                    && operator.getItemInHand(hand).isEmpty() && grid.countItem(cassette) == 0
                    && forge.menuValue(Forge.BATCH) == 4, "Hand install");
            var input = ItemStorage.SIDED.find(world, feed, Direction.UP);
            var source = ItemStorage.SIDED.find(world, pressPos, Direction.DOWN);
            h.assertTrue(StorageUtil.move(source, input, shells::equals, 3, null) == 3 && press.slots.isEmpty(), "Shell delivery");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(input.insert(ItemVariant.of(cassette), 1, tx) == 0 && input.extract(ItemVariant.of(cassette), 1, tx) == 0
                        && input.insert(pellets, 96, tx) == 96
                        && FluidStorage.SIDED.find(world, feed, Direction.UP).insert(helium, dose, tx) == dose,
                        "Manual rail or split pellet feed");
                tx.commit();
            }
            forge.items.setItem(4, new ItemStack(Items.STICK, 64));
            remaining = 375_000_000;
        }).thenIdle(16).thenExecute(() -> {
            h.assertTrue(forge.phase == IDLE && forge.items.countItem(shells.getItem()) == 3
                    && forge.items.countItem(pellets.getItem()) == 96 && forge.tank.getAmount() == dose
                    && forge.buffer == 375_000_000 && forge.consumed == 0, "Full output consumed inputs");
            forge.items.removeItem(4, 64);
        }).thenWaitUntil(() -> h.assertTrue(forge.phase == PRIME, "No parallel pasta")).thenExecute(() -> {
            h.assertTrue(forge.menuValue(Forge.BATCH) == 3 && forge.menuValue(Forge.TOTAL) == 2170
                    && forge.menuValue(Forge.IRRADIATE_FE) == 375_000_000 && forge.tank.getAmount() == 0
                    && forge.items.countItem(shells.getItem()) == 0 && forge.items.countItem(pellets.getItem()) == 0,
                    "Parallel reservation");
        }).thenWaitUntil(() -> h.assertTrue(forge.menuValue(Forge.HOLD) == NO_POWER, "No FE hold")).thenExecute(() -> {
            h.assertTrue(forge.ticks == 4 && forge.consumed == 375_000_000 && forge.buffer == 0, "Ignition debit");
            reload();
        }).thenWaitUntil(() -> h.assertTrue(forge.formed && forge.menuValue(Forge.HOLD) == NO_POWER, "Reopen paused batch"))
                .thenExecute(() -> {
            var menu = forge.createMenu(14, operator.getInventory(), operator);
            operator.containerMenu = menu;
            h.assertTrue(menu.value(Forge.BATCH) == 3 && forge.ticks == 4 && menu.getSlot(Forge.SLOT_CASSETTE).hasItem()
                    && !menu.getSlot(Forge.SLOT_CASSETTE).mayPlace(pellets.toStack())
                    && menu.quickMoveStack(operator, Forge.SLOT_CASSETTE).is(cassette)
                    && menu.quickMoveStack(operator, Forge.SLOT_CASSETTE).isEmpty()
                    && operator.getInventory().countItem(cassette) == 1 && menu.value(Forge.BATCH) == 3, "Cassette removal");
            operator.containerMenu = operator.inventoryMenu;
            // 3 * 125 MFE * (80/4 + 90/2 + 900), including the four paid ticks.
            remaining = 361_875_000_000L - 375_000_000L;
        }).thenWaitUntil(() -> h.assertTrue(forge.phase == IRRADIATE && forge.ticks == 900, "Half pasta")).thenExecute(() -> {
            h.assertTrue(forge.consumed == 361_875_000_000L && forge.buffer == 0 && remaining == 0, "Half debit");
            reload();
        }).thenWaitUntil(() -> h.assertTrue(forge.formed && forge.menuValue(Forge.HOLD) == NO_POWER, "No mid-cycle hold"))
                .thenExecute(() -> {
            h.assertTrue(forge.menuValue(Forge.BATCH) == 3 && forge.menuValue(Forge.IRRADIATE_FE) == 375_000_000
                    && forge.ticks == 900 && forge.items.isEmpty() && forge.tank.getAmount() == 0, "Lost charge or batch");
            remaining = 337_500_000_000L;
        }).thenWaitUntil(() -> h.assertTrue(forge.phase == FINISH, "No pasta finish")).thenExecute(() -> {
            forge.items.setItem(4, new ItemStack(Items.STICK, 64));
        }).thenWaitUntil(() -> h.assertTrue(forge.menuValue(Forge.HOLD) == OUTPUT_FULL, "Missing full-output hold"))
                .thenExecute(() -> {
            reload();
            h.assertTrue(forge.items.removeItem(4, 64).getCount() == 64, "Blocker lost");
        }).thenWaitUntil(() -> h.assertTrue(forge.items.countItem(pasta.getItem()) == 3, "Missing pasta")).thenExecute(() -> {
            var out = ItemStorage.SIDED.find(world, outlet, Direction.SOUTH);
            var bag = new SimpleContainer(1);
            var sink = InventoryStorage.of(bag, null);
            h.assertTrue(StorageUtil.move(out, sink, pasta::equals, 4, null) == 3 && bag.countItem(pasta.getItem()) == 3
                    && StorageUtil.move(out, sink, pasta::equals, 1, null) == 0, "Output duplicated or lost");
            reload();
        }).thenWaitUntil(() -> h.assertTrue(forge.formed, "Final reformation")).thenExecute(() -> {
            h.assertTrue(forge.items.isEmpty() && forge.phase == IDLE && forge.menuValue(Forge.BATCH) == 1
                    && operator.getInventory().countItem(cassette) == 1 && forge.buffer == 0 && remaining == 0
                    && forge.consumed == 699_375_000_000L && forge.tank.getAmount() == 0, "Final settlement");
            System.out.println("SINGULO_JET_FORGE_PARALLEL_OK board_FE=80000000 compactor_FE=135000000 shells=3 pellets=96"
                    + " helium_mB=6000 batch=3 cassette_removed=1 paused=1 blocked=2 reload=4 FE=699375000000 pasta=3");
        }).thenSucceed();
    }

    private void disconnected() {
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(ItemStorage.SIDED.find(world, feed, Direction.UP).insert(ItemVariant.of(PenroseIgnition.SEED), 1, tx) == 0
                    && EnergyStorage.SIDED.find(world, outlet, Direction.SOUTH).getCapacity() == 0
                    && FluidStorage.SIDED.find(world, feed, Direction.DOWN)
                            .insert(FluidVariant.of(LaserCooler.LIQUID_HELIUM), 1, tx) == 0, "Detached ports accessible");
        }
    }

    private ItemVariant filledCanister(FluidVariant helium, long amount) {
        var bag = new SimpleContainer(new ItemStack(SinguloFabric.FLUID_CANISTER));
        var context = ContainerItemContext.ofSingleSlot(InventoryStorage.of(bag, null).getSlot(0));
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(context.find(FluidStorage.ITEM).insert(helium, amount, tx) == amount, "Canister fill");
            tx.commit();
        }
        return context.getItemVariant();
    }

    void append(GameTestSequence seq, SimpleContainer billet) {
        appendIgnition(seq);
        var helium = FluidVariant.of(LaserCooler.LIQUID_HELIUM);
        var pellets = ItemVariant.of(BuiltInRegistries.ITEM.get(SinguloFabric.id("mass_pellet")));
        var ingot = BuiltInRegistries.ITEM.get(SinguloFabric.id("collapsar_ingot"));
        var cartridge = ItemVariant.of(BuiltInRegistries.ITEM.get(SinguloFabric.id("helium_cartridge")));
        var spent = BuiltInRegistries.ITEM.get(SinguloFabric.id("empty_coolant_cartridge"));
        var wrong = ItemVariant.of(BuiltInRegistries.ITEM.get(SinguloFabric.id("coolant_cartridge")));
        long dose = FluidConstants.BUCKET / 4;
        var canister = filledCanister(helium, dose);

        seq.thenExecute(() -> {
            var in = ItemStorage.SIDED.find(world, feed, Direction.UP);
            h.assertTrue(StorageUtil.move(InventoryStorage.of(billet, null), in, any -> true, 1, null) == 1
                    && billet.isEmpty(), "Billet did not transfer");
            var fluid = FluidStorage.SIDED.find(world, outlet, Direction.DOWN);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(fluid.insert(helium, 17 * FluidConstants.BUCKET, tx) == 16 * FluidConstants.BUCKET
                        && FluidStorage.SIDED.find(world, feed, Direction.SOUTH).insert(helium, 1, tx) == 0
                        && forge.tank.insert(helium, 1, tx) == 0, "Tank limit was not shared");
            }
            h.assertTrue(forge.tank.getAmount() == 0, "Tank rollback");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(in.insert(wrong, 1, tx) == 0 && in.insert(ItemVariant.of(ingot), 1, tx) == 0
                        && in.insert(ItemVariant.of(spent), 1, tx) == 0 && in.insert(cartridge, 2, tx) == 2
                        && in.insert(canister, 1, tx) == 1 && in.insert(pellets, 16, tx) == 0
                        && in.extract(cartridge, 1, tx) == 0
                        && fluid.insert(FluidVariant.of(SinguloFabric.NITROGEN), 1, tx) == 0
                        && fluid.insert(helium, dose - 1, tx) == dose - 1
                        && fluid.extract(helium, 1, tx) == 0, "Incorrect feed ports");
                tx.commit();
            }
        }).thenWaitUntil(() -> h.assertTrue(forge.items.countItem(spent) == 1, "First cartridge"))
                .thenExecute(() -> {
            h.assertTrue(forge.tank.getAmount() == 2 * dose - 1 && forge.items.countItem(cartridge.getItem()) == 1,
                    "More than one container drained");
        }).thenIdle(12).thenExecute(() -> {
            h.assertTrue(forge.items.countItem(spent) == 2 && forge.tank.getAmount() == 3 * dose - 1
                    && forge.items.countItem(SinguloFabric.FLUID_CANISTER) == 1, "Blocked return consumed coolant");
            var in = ItemStorage.SIDED.find(world, feed, Direction.UP);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(in.insert(pellets, 16, tx) == 16 && in.extract(pellets, 1, tx) == 0, "Pellet feed");
                tx.commit();
            }
            var held = in.nonEmptyViews().iterator().next();
            reload();
            h.assertTrue(held.getAmount() == 0, "Stale item view");
        }).thenWaitUntil(() -> h.assertTrue(forge.formed, "Feed reconnect")).thenExecute(() -> {
            h.assertTrue(forge.items.countItem(spent) == 2 && forge.tank.getAmount() == 3 * dose - 1
                    && forge.items.countItem(pellets.getItem()) == 16, "Partial transfer reload");
            world.setBlockAndUpdate(outlet.south(), Blocks.BARREL.defaultBlockState());
        }).thenIdle(25).thenExecute(() -> {
            var barrel = (net.minecraft.world.Container) world.getBlockEntity(outlet.south());
            h.assertTrue(barrel.countItem(spent) == 2 && barrel.countItem(SinguloFabric.FLUID_CANISTER) == 1
                    && forge.items.getItem(5).isEmpty() && forge.tank.getAmount() == FluidConstants.BUCKET - 1,
                    "Returns or coolant lost after unblocking");
            for (int i = 0; i < barrel.getContainerSize(); i++) {
                var returned = barrel.getItem(i);
                if (returned.is(SinguloFabric.FLUID_CANISTER))
                    h.assertTrue(FluidCanister.contents(returned).amount() == 0, "Returned full canister");
            }
            barrel.clearContent();
            world.setBlockAndUpdate(outlet.south(), Blocks.AIR.defaultBlockState());
            AcceleratorGameTests.supply(h, feed, 15_625_000);
        }).thenIdle(12).thenExecute(() -> {
            h.assertTrue(forge.phase == IDLE && forge.buffer == 15_625_000
                    && forge.items.countItem(pellets.getItem()) == 16, "Started one droplet short");
            world.setBlockAndUpdate(p.south(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(FluidStorage.SIDED.find(world, feed, Direction.WEST).insert(helium, 1, tx) == 1,
                        "Last droplet");
                tx.commit();
            }
        }).thenIdle(12).thenExecute(() -> {
            h.assertTrue(forge.phase == IDLE && forge.tank.getAmount() == FluidConstants.BUCKET, "Redstone start hold");
            world.setBlockAndUpdate(p.south(), Blocks.AIR.defaultBlockState());
        }).thenWaitUntil(() -> h.assertTrue(forge.phase == PRIME, "Billet reservation")).thenExecute(() -> {
            h.assertTrue(forge.items.isEmpty() && forge.tank.getAmount() == 0 && forge.consumed == 0, "Partial reservation");
        }).thenWaitUntil(() -> h.assertTrue(forge.phase == IGNITE && forge.fraction == 0.125, "Quarter power curve"))
                .thenIdle(5).thenExecute(() -> {
            h.assertTrue(forge.buffer == 0 && forge.consumed == 15_625_000 && forge.ticks == 0, "Unpaid progress");
            reload();
            h.assertTrue(forge.phase == IGNITE && forge.fraction == 0.125 && forge.consumed == 15_625_000,
                    "Lost paid fraction");
        }).thenWaitUntil(() -> h.assertTrue(forge.formed, "No reformation")).thenExecute(() -> {
            // 80 ignition ticks with the first 1/8 work paid at quarter power, then focus and 600 irradiation ticks.
            remaining = 166_257_812_500L - 15_625_000;
        }).thenWaitUntil(() -> h.assertTrue(forge.phase == FOCUS, "No focus"))
                .thenExecute(() -> h.assertTrue(forge.consumed == 5_007_812_500L, "Wrong final fractional payment"))
                .thenWaitUntil(() -> h.assertTrue(forge.phase == IRRADIATE, "No irradiation"))
                .thenExecute(() -> h.assertTrue(forge.consumed == 16_257_812_500L, "Wrong focus cost"))
                .thenWaitUntil(() -> h.assertTrue(forge.ticks == 600, "Half irradiation")).thenExecute(() -> {
            h.assertTrue(remaining == 0 && forge.buffer == 0 && forge.consumed == 166_257_812_500L, "Wrong half debit");
            world.setBlockAndUpdate(coil, Blocks.AIR.defaultBlockState());
        }).thenWaitUntil(() -> h.assertTrue(!forge.formed, "Broken coil not detected")).thenExecute(() -> {
            disconnected();
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(forge.power.insert(1, tx) == 0, "Broken forge took power");
            }
            reload();
            world.setBlockAndUpdate(coil, CONFINEMENT_COIL.defaultBlockState());
        }).thenWaitUntil(() -> h.assertTrue(forge.formed, "Repaired forge not recognized")).thenExecute(() -> {
            h.assertTrue(forge.bh == ACTIVE && forge.ticks == 600 && forge.phase == IRRADIATE
                    && forge.items.isEmpty() && forge.tank.getAmount() == 0, "Restart refunded the charged batch");
            remaining = 150_000_000_000L;
        }).thenWaitUntil(() -> h.assertTrue(forge.phase == FINISH, "Missing finish")).thenExecute(() -> {
            h.assertTrue(forge.consumed == 316_257_812_500L && remaining == 0 && forge.buffer == 0, "Wrong total FE");
            forge.items.setItem(4, new ItemStack(Items.STICK, 64));
        }).thenWaitUntil(() -> h.assertTrue(forge.phase == COOL && forge.ticks == 100, "Output not held"))
                .thenExecute(() -> {
            reload();
            h.assertTrue(forge.items.removeItem(4, 64).getCount() == 64, "Blocked stack lost");
        }).thenWaitUntil(() -> h.assertTrue(forge.items.getItem(4).is(ingot), "Missing cooled ingot"))
                .thenExecute(() -> {
            AcceleratorGameTests.take(h, outlet, ingot);
            reload();
        }).thenIdle(12).thenExecute(() -> {
            h.assertTrue(forge.formed && forge.phase == IDLE && forge.bh == ACTIVE && forge.items.isEmpty()
                    && forge.buffer == 0 && forge.tank.getAmount() == 0 && forge.consumed == 316_257_812_500L,
                    "Duplicate result, seed or coolant");
            long almostFull = 16 * FluidConstants.BUCKET - dose + 1;
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(FluidStorage.SIDED.find(world, feed, Direction.NORTH).insert(helium, almostFull, tx) == almostFull
                        && ItemStorage.SIDED.find(world, outlet, Direction.SOUTH).insert(canister, 1, tx) == 1,
                        "Capacity fixture");
                tx.commit();
            }
        }).thenIdle(12).thenExecute(() -> {
            h.assertTrue(forge.tank.getAmount() == 16 * FluidConstants.BUCKET - dose + 1
                    && forge.items.getItem(5).isEmpty() && ItemVariant.of(forge.items.getItem(1)).equals(canister),
                    "Partial drain at tank limit");
            System.out.println("SINGULO_JET_FORGE_MENU_OK active=1 distance=1 bad_id=1 repeat=1 locked_seed=1");
            System.out.println("SINGULO_JET_FORGE_PORTS_OK panels=2 cartridge=2 canister=1 barrel_returns=3"
                    + " partial_reload=1 tank_mB=16000 blocked_drain=1");
            System.out.println("SINGULO_JET_FORGE_OK parts=726 timeout=200 ignition_FE=25000000000 sequence=320"
                    + " billet=1 pellets=16 helium_mB=1000 first_speed=0.125 process_FE=316257812500"
                    + " broken=1 reload=6 blocked=1 ingot=1");
        });
    }
}
