package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.UsesData;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import team.reborn.energy.api.EnergyStorage;

public final class LaserCoolerGameTests implements FabricGameTest {
    private static final long MB = FluidConstants.BUCKET / 1_000;

    private static Block cooler() { return BuiltInRegistries.BLOCK.get(SinguloFabric.id("laser_cooler")); }

    private static ItemStack item(String id, int count) { return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id)), count); }

    private static void feed(EnergyStorage power, int amount, GameTestHelper h) {
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(power.insert(amount, tx) == amount, "Original FE intake did not accept a paid tick");
            tx.commit();
        }
    }

    private static void insert(Storage<FluidVariant> port, FluidVariant key, long amount, GameTestHelper h) {
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(port.insert(key, amount, tx) == amount, "Exact liquid input could not be filled");
            tx.commit();
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void laserCoolerMenuGuardsAndResumes(GameTestHelper h) {
        var pos = new BlockPos(1, 1, 1);
        var level = h.getLevel();
        h.setBlock(pos, cooler());
        ProcessingMachine machine = h.getBlockEntity(pos);
        var target = h.absolutePos(pos);
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var bag = player.getInventory();
        player.setPos(target.getX() + .5, target.getY(), target.getZ() + 1.5);
        var menu = (ProcessingMachineMenu) machine.createMenu(1, bag, player);
        int power = ProcessingMachineMenu.TOGGLE_POWER, eject = ProcessingMachineMenu.EJECT_CATALYST;
        h.assertTrue(menu.isLaserCooler() && menu.stillValid(player) && !menu.clickMenuButton(player, power),
                "An unopened cooler accepted a button");
        player.containerMenu = menu;
        h.assertTrue(menu.screenHeight() == 184 && menu.slots.size() == 44
                && menu.getSlot(0).x == 68 && menu.getSlot(0).y == 35 && menu.getSlot(3).x == 86 && menu.getSlot(3).y == 53
                && menu.getSlot(4).x == 136 && menu.getSlot(4).y == 44 && !menu.getSlot(4).mayPlace(new ItemStack(Items.DIRT))
                && menu.laserCatalystSlot().index == 5 && menu.upgradeSlot().index == 6 && menu.capacitySlot().index == 7
                && !menu.clickMenuButton(player, ProcessingMachineMenu.CYCLE_MASS) && menu.clickMenuButton(player, power),
                "Unexpected cooler layout or command");
        var muon = item("muon_catalyst", 1);
        muon.set(SinguloFabric.USES, new UsesData(6_000, 24_000, 0));
        h.assertTrue(!menu.getSlot(1).mayPlace(muon) && !menu.getSlot(5).mayPlace(item("spent_muon_catalyst", 1))
                && !menu.getSlot(5).mayPlace(item("bose_condensate_catalyst", 1)), "Wrong catalyst routing");
        bag.setItem(9, muon.copy());
        bag.setItem(10, new ItemStack(SinguloFabric.OVERCLOCK_CHIP));
        bag.setItem(11, new ItemStack(SinguloFabric.CAPACITY_UPGRADE_1));
        for (int i = 8; i <= 10; i++) h.assertTrue(!menu.quickMoveStack(player, i).isEmpty(), "Shift insertion failed");
        h.assertTrue(menu.getSlot(5).hasItem() && menu.getSlot(6).hasItem() && menu.getSlot(7).hasItem()
                && menu.capacity() == ProcessingStation.MK1_CAPACITY && !menu.clickMenuButton(player, eject),
                "Reserve, upgrade or capacity slot misrouted");
        menu.quickMoveStack(player, 6);
        menu.quickMoveStack(player, 7);
        insert(machine.fluidPort(), FluidVariant.of(SinguloFabric.NITROGEN), 2000 * MB, h);
        insert(machine.fluidPort(), FluidVariant.of(LaserCooler.LIQUID_HELIUM), 3000 * MB, h);
        feed(machine.energy(), 12_000, h);
        var worn = item("degraded_cold_atom_trap", 1);
        worn.set(SinguloFabric.USES, new UsesData(0, 0, 2));
        bag.setItem(9, worn);
        bag.setItem(10, item("steel_plate", 2));
        bag.setItem(11, new ItemStack(Items.DIAMOND));
        for (int i = 8; i <= 10; i++) h.assertTrue(!menu.quickMoveStack(player, i).isEmpty(), "Missing repair input");
        ProcessingMachine.tick(level, target, level.getBlockState(target), machine);
        h.assertTrue(!menu.powered() && menu.capacity() == 400_000 && machine.energy().getAmount() == 12_000
                && menu.value(ProcessingMachineMenu.NITROGEN_MB) == 2000 && menu.value(ProcessingMachineMenu.HELIUM_MB) == 3000
                && menu.value(ProcessingMachineMenu.LOADED_FILL) == 750 && menu.value(ProcessingMachineMenu.LOADED_USES) == 18_000
                && !menu.getSlot(5).hasItem(), "Paused cooler lost charge or liquids");
        menu.setCarried(new ItemStack(Items.DIRT));
        h.assertTrue(!menu.clickMenuButton(player, eject), "Ejected onto occupied cursor");
        menu.setCarried(ItemStack.EMPTY);
        player.setPos(target.getX() + 10, target.getY(), target.getZ());
        h.assertTrue(!menu.clickMenuButton(player, power) && !menu.clickMenuButton(player, eject), "Remote interaction");
        player.setPos(target.getX() + .5, target.getY(), target.getZ() + 1.5);
        h.assertTrue(menu.clickMenuButton(player, power), "Could not start repair");
        ProcessingMachine.tick(level, target, level.getBlockState(target), machine);
        h.assertTrue(machine.progress() == 1 && menu.value(ProcessingMachineMenu.POWER_USAGE) == 4000
                && menu.clickMenuButton(player, power), "Wrong paid tick");
        var snapshot = machine.saveWithoutMetadata(level.registryAccess());
        h.setBlock(pos, Blocks.AIR);
        for (var drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(target).inflate(1))) drop.discard();
        h.setBlock(pos, cooler());
        ProcessingMachine restored = h.getBlockEntity(pos);
        restored.loadWithComponents(snapshot, level.registryAccess());
        ProcessingMachine.tick(level, target, level.getBlockState(target), restored);
        h.assertTrue(!menu.stillValid(player) && !menu.clickMenuButton(player, eject)
                && !menu.clickMenuButton(player, power), "Replaced cooler left stale controls active");
        var reopened = (ProcessingMachineMenu) restored.createMenu(2, bag, player);
        player.containerMenu = reopened;
        h.assertTrue(!reopened.powered() && restored.progress() == 1 && restored.energy().getAmount() == 8000
                && ItemStack.matches(restored.loadedCatalyst(), muon) && reopened.clickMenuButton(player, eject)
                && !reopened.clickMenuButton(player, eject) && bag.countItem(muon.getItem()) == 1
                && bag.items.stream().anyMatch(s -> ItemStack.matches(s, muon))
                && reopened.clickMenuButton(player, power), "Pause, ejection or restored charge mismatch");
        ProcessingMachine.tick(level, target, level.getBlockState(target), restored);
        h.assertTrue(restored.progress() == 2 && restored.energy().getAmount() == 4000
                && restored.heliumAmount() == 3000 * MB && restored.loadedCatalyst().isEmpty(),
                "Repair failed to resume after returning an unrelated catalyst");
        System.out.println("SINGULO_LASER_MENU_OK partial=18000/24000 paid=2x4000 tanks=2000/3000 returned=1 stale=blocked");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 950)
    public void normalLaserCoolerRepairsAndReusesOriginalTrap(GameTestHelper h) {
        var pos = new BlockPos(1, 1, 1);
        var level = h.getLevel();
        h.setBlock(pos, cooler());
        ProcessingMachine laser = h.getBlockEntity(pos);
        var target = h.absolutePos(pos);
        var fluid = FluidStorage.SIDED.find(level, target, Direction.NORTH);
        var itemPort = ItemStorage.SIDED.find(level, target, Direction.NORTH);
        var power = EnergyStorage.SIDED.find(level, target, Direction.NORTH);
        var helium = FluidVariant.of(LaserCooler.LIQUID_HELIUM);
        h.assertTrue(laser.getType() == LaserCooler.TYPE && fluid != null && itemPort != null && power != null,
                "Missing normal laser cooler or its registered ports");
        var original = item("degraded_cold_atom_trap", 1);
        original.set(SinguloFabric.USES, new UsesData(0, 0, 2));
        var overWorn = original.copy();
        overWorn.set(SinguloFabric.USES, new UsesData(0, 0, 4));
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(itemPort.insert(ItemVariant.of(overWorn), 1, tx) == 0, "Exhausted repair limit accepted");
            h.assertTrue(itemPort.insert(ItemVariant.of(original), 1, tx) == 1
                            && itemPort.insert(ItemVariant.of(item("steel_plate", 1)), 2, tx) == 2
                            && itemPort.insert(ItemVariant.of(Items.DIAMOND), 1, tx) == 1,
                    "Original restoration materials could not enter normal storage");
            tx.commit();
        }
        insert(fluid, helium, 49 * MB, h);
        feed(power, 4000, h);
        int[] phase = {0}, restoreTicks = {1}, atomTicks = {0};
        h.onEachTick(() -> {
            if (power.getAmount() != 0 || !laser.inventory().getItem(4).isEmpty()) return;
            if (phase[0] == 1) {
                feed(power, 4000, h);
                restoreTicks[0]++;
            } else if (phase[0] == 2) {
                feed(power, 4000, h);
                atomTicks[0]++;
            }
        });
        h.startSequence().thenIdle(8).thenExecute(() -> {
            h.assertTrue(laser.progress() == 0 && power.getAmount() == 4000 && laser.heliumAmount() == 49 * MB
                            && ItemStack.matches(laser.inventory().getItem(0), original),
                    "Underfilled helium changed the actual repair inputs or power");
            laser.inventory().setItem(4, new ItemStack(Items.COBBLESTONE, 64));
            insert(fluid, helium, MB, h);
        }).thenIdle(8).thenExecute(() -> {
            h.assertTrue(laser.progress() == 0 && power.getAmount() == 4000 && laser.heliumAmount() == 50 * MB,
                    "Blocked restoration output spent power, progress or helium");
            laser.inventory().removeItem(4, 64);
            phase[0] = 1;
        }).thenWaitUntil(() -> h.assertTrue(laser.progress() >= 300, "Original restoration did not start")).thenExecute(() -> {
            h.assertTrue(laser.heliumAmount() == 50 * MB && ItemStack.matches(laser.inventory().getItem(0), original)
                            && laser.inventory().getItem(1).getCount() == 2 && laser.inventory().getItem(2).is(Items.DIAMOND),
                    "In-progress restoration consumed inputs before completion");
        }).thenWaitUntil(() -> h.assertTrue(LaserCooler.isTrap(laser.inventory().getItem(4)),
                "Original restoration did not make a usable trap")).thenExecute(() -> {
            var restored = laser.inventory().getItem(4).copy();
            h.assertTrue(new UsesData(0, 18, 2).equals(restored.get(SinguloFabric.USES))
                            && restoreTicks[0] == 600 && power.getAmount() == 0 && laser.heliumAmount() == 0
                            && laser.inventory().getItem(0).isEmpty() && laser.inventory().getItem(1).isEmpty()
                            && laser.inventory().getItem(2).isEmpty(),
                    "Restoration paid the wrong energy, helium, items or repair wear");
            try (var tx = Transaction.openOuter()) {
                // Insertion in a separate transaction mirrors an actual extracted output re-entering the same machine.
                h.assertTrue(itemPort.extract(ItemVariant.of(restored), 1, tx) == 1, "Restored trap could not exit");
                tx.commit();
            }
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(itemPort.insert(ItemVariant.of(restored), 1, tx) == 1
                                && itemPort.insert(ItemVariant.of(item("stardust", 1)), 1, tx) == 1
                                && itemPort.insert(ItemVariant.of(Items.QUARTZ), 1, tx) == 1,
                        "Repaired trap could not be used for the original cold-atom cycle");
                tx.commit();
            }
            insert(fluid, helium, 11 * MB, h);
            phase[0] = 2;
        }).thenWaitUntil(() -> h.assertTrue(EntanglementSynthesizer.matches(laser.inventory().getItem(4), "cold_atoms", 2),
                "Repaired trap never completed the original two-atom batch")).thenExecute(() -> {
            h.assertTrue(new UsesData(1, 18, 2).equals(laser.inventory().getItem(0).get(SinguloFabric.USES))
                            && atomTicks[0] == 200 && power.getAmount() == 0 && laser.heliumAmount() == MB
                            && laser.inventory().getItem(1).isEmpty() && laser.inventory().getItem(2).isEmpty(),
                    "Cold-atom cycle consumed the wrong repair credit, materials, energy or helium");
        }).thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 1450)
    public void originalLaserCoolerResumesAtomicDualFluidBose(GameTestHelper h) {
        var level = h.getLevel();
        var pos = new BlockPos(2, 2, 2);
        var target = h.absolutePos(pos);
        h.setBlock(pos, cooler());
        var state = new java.util.concurrent.atomic.AtomicReference<ProcessingMachine>(h.getBlockEntity(pos));
        var laser = state.get();
        var tank = FluidStorage.SIDED.find(level, target, Direction.DOWN);
        var nitrogen = FluidVariant.of(SinguloFabric.NITROGEN);
        var helium = FluidVariant.of(LaserCooler.LIQUID_HELIUM);
        h.assertTrue(tank != null && tank.supportsInsertion() && !tank.supportsExtraction() && laser.inventory().getContainerSize() == 8,
                "Expected two independent input stores and original 4+1+1+2 cells");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(tank.insert(FluidVariant.of(Fluids.WATER), 20 * MB, tx) == 0, "A foreign fluid entered either tank");
        }

        var towerBlock = SinguloFabric.COOLING_TOWER_CONTROLLER;
        var towerPos = h.absolutePos(new BlockPos(4, 2, 5));
        var back = Direction.EAST;
        level.setBlockAndUpdate(towerPos, towerBlock.defaultBlockState().setValue(ProcessingMachineBlock.FACING, back.getOpposite()));
        for (int y = 0; y < 7; y++) for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            var part = CoolingTower.expected(x, y, z, 7, towerBlock);
            if (part != null && part != towerBlock)
                level.setBlockAndUpdate(CoolingTower.position(towerPos, back, x, y, z), part.defaultBlockState());
        }
        ProcessingMachine tower = (ProcessingMachine) level.getBlockEntity(towerPos);
        var towerPort = FluidStorage.SIDED.find(level, towerPos, Direction.DOWN);
        h.assertTrue(towerPort != null, "Missing real tower nitrogen output");

        var trap = item("cold_atom_trap", 1);
        trap.set(SinguloFabric.USES, new UsesData(30, 32, 0));
        var bag = laser.inventory();
        bag.setItem(0, item("stardust", 2));
        bag.setItem(1, new ItemStack(Items.QUARTZ, 2));
        bag.setItem(2, trap);
        // The exact original helium fluid is the fixture. Neither gaseous helium nor extra nitrogen may satisfy it.
        insert(tank, helium, 20 * MB, h);
        int[] phase = {0};
        int[] paidAtoms = {0}, paidBose = {0};
        h.onEachTick(() -> {
            if (phase[0] == 0 && tower.energy().getAmount() == 0 && tower.nitrogenAmount() == 0) feed(tower.energy(), 1786, h);
            var m = state.get();
            if (m.energy().getAmount() != 0) return;
            if (phase[0] == 0 && m.inventory().getItem(4).getCount() < 4) {
                feed(m.energy(), 4000, h);
                paidAtoms[0]++;
            }
            if (phase[0] == 2 && m.inventory().getItem(4).isEmpty()) {
                feed(m.energy(), 8000, h);
                paidBose[0]++;
            }
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(laser.inventory().getItem(4).getCount() == 4, "No four genuine cold atoms")).thenExecute(() -> {
            var worn = laser.inventory().getItem(2);
            h.assertTrue(paidAtoms[0] == 400 && laser.energy().getAmount() == 0 && laser.heliumAmount() == 0
                    && LaserCooler.isWornTrap(worn) && worn.get(SinguloFabric.USES).repairs() == 1
                    && laser.inventory().getItem(0).isEmpty() && laser.inventory().getItem(1).isEmpty(),
                    "Cold atoms did not spend exact helium/FE and return the worn original trap");
            var sided = ItemStorage.SIDED.find(level, target, Direction.DOWN);
            h.assertTrue(sided != null, "Missing real Fabric item API");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(sided.extract(ItemVariant.of(worn), 1, tx) == 1, "Worn trap cannot be returned without touching other inputs");
                tx.commit();
            }
            var coldAtoms = laser.inventory().removeItem(4, 4);
            var muon = item("muon_catalyst", 1);
            h.assertTrue(!laser.inventory().canPlaceItem(2, muon) && laser.inventory().canPlaceItem(5, muon)
                    && laser.inventory().canPlaceItem(2, item("spent_muon_catalyst", 1)), "Original active/spent catalyst slots confused");
            laser.inventory().setItem(0, coldAtoms);
            laser.inventory().setItem(1, item("superconducting_wire", 2));
            laser.inventory().setItem(5, muon);
            h.assertTrue(StorageUtil.move(towerPort, tank, nitrogen::equals, 21 * MB, null) == 21 * MB
                    && tower.nitrogenAmount() == 79 * MB, "Original tower nitrogen was not transferred exactly");
            insert(tank, helium, 24 * MB, h);
            feed(laser.energy(), 8000, h);
            phase[0] = 1;
        }).thenIdle(6).thenExecute(() -> {
            h.assertTrue(laser.progress() == 0 && laser.energy().getAmount() == 8000
                    && laser.nitrogenAmount() == 21 * MB && laser.heliumAmount() == 24 * MB
                    && laser.inventory().getItem(5).isEmpty() && LaserCooler.activeMuon(laser.loadedCatalyst()),
                    "Insufficient helium spent nitrogen/power, or actual active catalyst was not loaded");
            insert(tank, helium, 2 * MB, h);
            paidBose[0] = 1;
            phase[0] = 2;
        }).thenWaitUntil(() -> h.assertTrue(laser.progress() >= 350, "Bose condenser did not start")).thenExecute(() -> {
            var snapshot = laser.saveWithoutMetadata(level.registryAccess());
            int progress = laser.progress();
            h.setBlock(pos, Blocks.AIR);
            for (var drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(target).inflate(1))) drop.discard();
            h.setBlock(pos, cooler());
            ProcessingMachine replica = h.getBlockEntity(pos);
            replica.loadWithComponents(snapshot, level.registryAccess());
            state.set(replica);
            h.assertTrue(replica.progress() == progress && replica.nitrogenAmount() == 21 * MB && replica.heliumAmount() == 26 * MB
                    && LaserCooler.activeMuon(replica.loadedCatalyst()), "Saved machine lost fluid identity, progress or catalyst");
        }).thenWaitUntil(() -> h.assertTrue(EntanglementSynthesizer.matches(state.get().inventory().getItem(4), "bose_condensate_catalyst", 1),
                "No genuine Bose product")).thenExecute(() -> {
            var m = state.get();
            var out = m.inventory().getItem(4);
            h.assertTrue(m.energy().getAmount() == 0 && paidBose[0] == 800 && m.nitrogenAmount() == MB && m.heliumAmount() == MB
                    && m.loadedCatalyst().isEmpty() && m.inventory().getItem(0).isEmpty() && m.inventory().getItem(1).isEmpty()
                    && out.getItem() instanceof PortCatalystItem c && c.data(out).remaining() == 36_000,
                    "Dual finish did not pay exact 800×8000 FE, 20mB nitrogen, 25mB helium, original materials and a whole active muon");
        }).thenSucceed();
    }
}
