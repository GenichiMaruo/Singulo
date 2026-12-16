package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.UsesData;
import net.fabricmc.api.ModInitializer;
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

public final class LaserCoolerGameTests implements FabricGameTest, ModInitializer {
    private static Block cooler;
    private static final long MB = FluidConstants.BUCKET / 1_000;

    @Override public void onInitialize() { cooler = LaserCooler.registerIsolated(); }

    private static ItemStack item(String id, int count) { return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id)), count); }

    private static void feed(EnergyStorage power, int amount, GameTestHelper h) {
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(power.insert(amount, tx) == amount, "Original FE intake did not accept a paid tick");
            tx.commit();
        }
    }

    private static void insert(Storage<FluidVariant> port, FluidVariant key, long amount, GameTestHelper h) {
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(port.insert(key, amount, tx) == amount, "Exact isolated liquid input could not be filled");
            tx.commit();
        }
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 1450)
    public void originalLaserCoolerResumesAtomicDualFluidBose(GameTestHelper h) {
        var level = h.getLevel();
        var pos = new BlockPos(2, 2, 2);
        var target = h.absolutePos(pos);
        h.setBlock(pos, cooler);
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
            h.setBlock(pos, cooler);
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
