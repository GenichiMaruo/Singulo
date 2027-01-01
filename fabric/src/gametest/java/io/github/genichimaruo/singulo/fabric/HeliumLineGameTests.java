package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluids;
import team.reborn.energy.api.EnergyStorage;

public final class HeliumLineGameTests implements FabricGameTest {
    private static final long MB = FluidConstants.BUCKET / 1_000;

    private static ItemStack item(String id) { return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id))); }

    private static void feed(EnergyStorage port, int fe, GameTestHelper h) {
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(port.insert(fe, tx) == fe, "Unexpected processing-machine energy receipt");
            tx.commit();
        }
    }

    private static void form(GameTestHelper h, BlockPos pos, Direction back, int height) {
        Block tower = SinguloFabric.COOLING_TOWER_CONTROLLER;
        for (int y = 0; y < height; y++) for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            var part = CoolingTower.expected(x, y, z, height, tower);
            if (part != null && part != tower)
                h.getLevel().setBlockAndUpdate(CoolingTower.position(pos, back, x, y, z), part.defaultBlockState());
        }
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 160)
    public void quenchesWaterInOriginalTower(GameTestHelper h) {
        quench(h, FluidVariant.of(Fluids.WATER), Items.PACKED_ICE);
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 160)
    public void quenchesLavaInOriginalTower(GameTestHelper h) {
        quench(h, FluidVariant.of(Fluids.LAVA), Items.OBSIDIAN);
    }

    private static void quench(GameTestHelper h, FluidVariant feedstock, net.minecraft.world.item.Item output) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4, 2, 5));
        var back = Direction.EAST;
        var block = SinguloFabric.COOLING_TOWER_CONTROLLER;
        level.setBlockAndUpdate(pos, block.defaultBlockState().setValue(ProcessingMachineBlock.FACING, back.getOpposite()));
        form(h, pos, back, 10);
        var tower = (ProcessingMachine) level.getBlockEntity(pos);
        long fullNitrogen = 8 * FluidConstants.BUCKET; // Stops the free nitrogen recipe when output is blocked.
        var initial = tower.saveWithoutMetadata(level.registryAccess());
        initial.putLong("nitrogen_droplets", fullNitrogen);
        tower.loadWithComponents(initial, level.registryAccess());
        var port = FluidStorage.SIDED.find(level, pos, Direction.DOWN);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(port.insert(feedstock, FluidConstants.BUCKET, tx) == FluidConstants.BUCKET,
                    "Tower refused the original quenching feed");
            h.assertTrue(port.insert(FluidVariant.of(LaserCooler.HELIUM), MB, tx) == 0,
                    "Tower mixed two fluids in its single feed tank");
            tx.commit();
        }
        tower.inventory().setItem(tower.outputSlot(), new ItemStack(Items.STICK, 64));
        feed(tower.energy(), 2000, h);
        h.startSequence().thenIdle(25).thenExecute(() -> {
            h.assertTrue(tower.state() == ProcessingMachine.OUTPUT_FULL && tower.progress() == 0
                    && tower.energy().getAmount() == 2000 && tower.nitrogenAmount() == fullNitrogen,
                    "Blocked quench consumed energy or nitrogen");
            var saved = tower.saveWithoutMetadata(level.registryAccess());
            tower.loadWithComponents(saved, level.registryAccess());
            tower.inventory().setItem(tower.outputSlot(), ItemStack.EMPTY);
        }).thenWaitUntil(() -> h.assertTrue(tower.inventory().getItem(tower.outputSlot()).is(output),
                "The original quench did not finish after restoring its feed")).thenExecute(() -> {
            h.assertTrue(tower.inventory().getItem(tower.outputSlot()).getCount() == 1
                    && tower.energy().getAmount() == 0 && tower.nitrogenAmount() == fullNitrogen - 50 * MB,
                    "The height-ten quench did not use exactly 2,000 FE and 50 mB of nitrogen");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(port.insert(FluidVariant.of(LaserCooler.HELIUM), MB, tx) == MB,
                        "Quenching did not empty the external feed tank");
            }
        }).thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 300)
    public void fillsOriginalCartridgeWithoutConsumingBlockedInputs(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4, 2, 5));
        var back = Direction.EAST;
        var block = SinguloFabric.COOLING_TOWER_CONTROLLER;
        level.setBlockAndUpdate(pos, block.defaultBlockState().setValue(ProcessingMachineBlock.FACING, back.getOpposite()));
        form(h, pos, back, 10);
        var tower = (ProcessingMachine) level.getBlockEntity(pos);
        // Full saved product tanks prevent unrelated nitrogen/liquefaction recipes
        // from running as a fallback when the cartridge output is blocked.
        long tankCapacity = 8 * FluidConstants.BUCKET;
        long remainingNitrogen = 99 * MB;
        var starting = tower.saveWithoutMetadata(level.registryAccess());
        starting.putLong("nitrogen_droplets", tankCapacity);
        starting.putLong("liquid_helium_droplets", tankCapacity);
        tower.loadWithComponents(starting, level.registryAccess());
        var port = FluidStorage.SIDED.find(level, pos, Direction.DOWN);
        h.assertTrue(port != null, "Cooling Tower has no gas port");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(port.insert(FluidVariant.of(LaserCooler.HELIUM), 250 * MB, tx) == 250 * MB,
                    "Cooling Tower refused 250mB gaseous helium");
            tx.commit();
        }
        tower.inventory().setItem(0, item("empty_coolant_cartridge"));
        tower.inventory().setItem(tower.outputSlot(), new ItemStack(Items.STICK, 64));
        feed(tower.energy(), 2000, h);
        int[] paid = {1};
        h.onEachTick(() -> {
            if (tower.inventory().getItem(tower.outputSlot()).isEmpty() && tower.energy().getAmount() == 0) {
                feed(tower.energy(), 2000, h);
                paid[0]++;
            }
        });
        h.startSequence().thenIdle(25).thenExecute(() -> {
            h.assertTrue(tower.towerHeight() == 10 && tower.state() == ProcessingMachine.OUTPUT_FULL,
                    "Formed tower did not report blocked cartridge output");
            h.assertTrue(tower.heliumGasAmount() == 250 * MB && tower.heliumAmount() == tankCapacity
                    && tower.nitrogenAmount() == tankCapacity, "Blocked cartridge changed a fluid tank");
            h.assertTrue(tower.energy().getAmount() == 2000 && tower.progress() == 0,
                    "Blocked cartridge spent FE or advanced progress");
            h.assertTrue(tower.inventory().getItem(0).is(item("empty_coolant_cartridge").getItem()),
                    "Blocked cartridge consumed the empty container");
            // Both cartridges use the same empty item. Remove enough nitrogen to
            // make only the helium cartridge eligible before opening the output.
            try (var tx = Transaction.openOuter()) {
                long toDrain = tankCapacity - remainingNitrogen;
                h.assertTrue(port.extract(FluidVariant.of(SinguloFabric.NITROGEN), toDrain, tx) == toDrain,
                        "Cooling Tower refused to drain its competing nitrogen input");
                tx.commit();
            }
            h.assertTrue(tower.nitrogenAmount() == remainingNitrogen, "Unexpected nitrogen after draining");
            tower.inventory().setItem(tower.outputSlot(), ItemStack.EMPTY);
        }).thenWaitUntil(() -> h.assertTrue(!tower.inventory().getItem(tower.outputSlot()).isEmpty(),
                "Cooling Tower did not fill any cartridge")).thenExecute(() -> {
            var output = tower.inventory().getItem(tower.outputSlot());
            h.assertTrue(EntanglementSynthesizer.matches(output, "helium_cartridge", 1),
                    "Unexpected cartridge: " + output + "; nitrogen droplets: " + tower.nitrogenAmount());
            h.assertTrue(paid[0] == 125 && tower.energy().getAmount() == 0,
                    "Filling did not use exactly 125 paid ticks");
            h.assertTrue(tower.heliumGasAmount() == 0 && tower.inventory().getItem(0).isEmpty(),
                    "Filling did not consume exactly 250mB of gas and one container");
            h.assertTrue(tower.heliumAmount() == tankCapacity && tower.nitrogenAmount() == remainingNitrogen,
                    "Filling changed the unrelated product tanks");
        }).thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 1320)
    public void originalDeepStoneThroughGasLiquidAndLaser(GameTestHelper h) {
        var level = h.getLevel();
        var pc = new BlockPos(1, 2, 1);
        var pl = new BlockPos(3, 2, 1);
        var pt = h.absolutePos(new BlockPos(4, 2, 5));
        var back = Direction.EAST;
        var towerBlock = SinguloFabric.COOLING_TOWER_CONTROLLER;
        level.setBlockAndUpdate(pt, towerBlock.defaultBlockState().setValue(ProcessingMachineBlock.FACING, back.getOpposite()));
        form(h, pt, back, 7);
        h.setBlock(pc, SinguloFabric.COMPRESSOR);
        h.setBlock(pl, BuiltInRegistries.BLOCK.get(SinguloFabric.id("laser_cooler")));
        ProcessingMachine compressor = h.getBlockEntity(pc);
        ProcessingMachine laser = h.getBlockEntity(pl);
        var towerRef = new java.util.concurrent.atomic.AtomicReference<>((ProcessingMachine) level.getBlockEntity(pt));
        var towerPort = FluidStorage.SIDED.find(level, pt, Direction.DOWN);
        var compressorPort = FluidStorage.SIDED.find(level, h.absolutePos(pc), Direction.DOWN);
        var laserPort = FluidStorage.SIDED.find(level, h.absolutePos(pl), Direction.DOWN);
        var gas = FluidVariant.of(LaserCooler.HELIUM);
        var liquid = FluidVariant.of(LaserCooler.LIQUID_HELIUM);
        var nitrogen = FluidVariant.of(SinguloFabric.NITROGEN);
        h.assertTrue(towerPort != null && compressorPort != null && laserPort != null, "Original machines lack sided transfer APIs");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(compressorPort.insert(gas, 3 * MB, tx) == 0 && towerPort.insert(liquid, 3 * MB, tx) == 0
                    && towerPort.insert(nitrogen, 3 * MB, tx) == 0
                    && laserPort.insert(gas, 3 * MB, tx) == 0, "An input accepted the wrong phase or material");
        }

        // Ordinary vanilla deep-stone item inputs; no generated helium is injected anywhere in the line.
        compressor.inventory().setItem(0, new ItemStack(Items.STICK, 64));
        feed(compressor.energy(), 20, h);
        int[] phase = {0}, compTicks = {0}, nitrateTicks = {0}, liquidTicks = {0}, laserTicks = {0};
        h.onEachTick(() -> {
            var tower = towerRef.get();
            if (phase[0] == 1 && compressor.heliumGasAmount() < 100 * MB && compressor.energy().getAmount() == 0) {
                feed(compressor.energy(), 20, h);
                compTicks[0]++;
            }
            if (phase[0] == 2 && tower.nitrogenAmount() == 0 && tower.energy().getAmount() == 0) {
                feed(tower.energy(), 1786, h);
                nitrateTicks[0]++;
            }
            if (phase[0] == 3 && tower.towerHeight() == 10 && tower.heliumAmount() == 0 && tower.energy().getAmount() == 0) {
                feed(tower.energy(), 2000, h);
                liquidTicks[0]++;
            }
            if (phase[0] == 4 && laser.inventory().getItem(4).isEmpty() && laser.energy().getAmount() == 0) {
                feed(laser.energy(), 4000, h);
                laserTicks[0]++;
            }
        });

        h.startSequence().thenIdle(6).thenExecute(() -> {
            h.assertTrue(compressor.progress() == 0 && compressor.heliumGasAmount() == 0 && compressor.energy().getAmount() == 20,
                    "Compressor converted ordinary sticks or spent FE without an original ingredient");
            compressor.inventory().setItem(0, new ItemStack(Items.COBBLED_DEEPSLATE, 64));
            compTicks[0] = 1;
            phase[0] = 1;
        }).thenWaitUntil(() -> h.assertTrue(compressor.heliumGasAmount() == 80 * MB, "Deep stone did not yield four compressor batches"))
          .thenExecute(() -> {
            h.assertTrue(compressor.inventory().getItem(0).isEmpty() && compressor.inventory().getItem(1).isEmpty(),
                    "Original compressor left deep stone unspent or emitted an item");
            compressor.inventory().setItem(0, new ItemStack(Items.SMOOTH_BASALT, 16));
        }).thenWaitUntil(() -> h.assertTrue(compressor.heliumGasAmount() == 100 * MB, "Basalt did not yield the final batch")).thenExecute(() -> {
            var tower = towerRef.get();
            h.assertTrue(compTicks[0] == 800 && compressor.energy().getAmount() == 0
                    && compressor.inventory().getItem(0).isEmpty(), "Compressor failed exact 80 stones and 5×160×20 FE");
            h.assertTrue(StorageUtil.move(compressorPort, towerPort, gas::equals, 100 * MB, null) == 100 * MB
                    && compressor.heliumGasAmount() == 0 && tower.heliumGasAmount() == 100 * MB, "Actual gas could not reach the tower");
            phase[0] = 2;
        }).thenWaitUntil(() -> h.assertTrue(towerRef.get().nitrogenAmount() == 100 * MB, "Ordinary height-seven nitrogen path regressed")).thenExecute(() -> {
            var tower = towerRef.get();
            h.assertTrue(nitrateTicks[0] == 14 && tower.towerHeight() == 7 && tower.heliumGasAmount() == 100 * MB && tower.heliumAmount() == 0,
                    "Tower below ten levels liquefied gas or changed nitrogen's fixed batch");
            form(h, pt, back, 10);
            phase[0] = 3;
        }).thenWaitUntil(() -> h.assertTrue(towerRef.get().towerHeight() == 10 && towerRef.get().progress() >= 25,
                "Genuine height ten did not select liquefaction ahead of free nitrogen")).thenExecute(() -> {
            // Recreate the actual tower from its own in-progress NBT; all three fluid stores have independent saved values.
            var before = towerRef.get();
            var saved = before.saveWithoutMetadata(level.registryAccess());
            int progress = before.progress();
            level.removeBlockEntity(pt);
            ProcessingMachine replacement = (ProcessingMachine) ((ProcessingMachineBlock)towerBlock).newBlockEntity(pt, level.getBlockState(pt));
            level.setBlockEntity(replacement);
            replacement.loadWithComponents(saved, level.registryAccess());
            towerRef.set(replacement);
            h.assertTrue(replacement.progress() == progress && replacement.heliumGasAmount() == 100 * MB
                    && replacement.nitrogenAmount() == 100 * MB && replacement.heliumAmount() == 0,
                    "Tower's saved gas, nitrogen or pending progress changed");
        }).thenWaitUntil(() -> h.assertTrue(towerRef.get().heliumAmount() == 100 * MB, "Tower did not complete genuine liquefaction")).thenExecute(() -> {
            var tower = towerRef.get();
            h.assertTrue(liquidTicks[0] == 50 && tower.energy().getAmount() == 0 && tower.heliumGasAmount() == 0
                    && tower.nitrogenAmount() == 100 * MB, "Tall tower did not independently conserve 100mB and pay 50×2000FE");
            var outlet = FluidStorage.SIDED.find(level, pt, Direction.DOWN);
            h.assertTrue(outlet != null && StorageUtil.move(outlet, laserPort, liquid::equals, 15 * MB, null) == 15 * MB
                    && laser.heliumAmount() == 15 * MB && tower.heliumAmount() == 85 * MB, "Real liquefied helium did not transfer to the Laser Cooler");
            laser.inventory().setItem(0, item("stardust"));
            laser.inventory().setItem(1, new ItemStack(Items.QUARTZ));
            laser.inventory().setItem(2, item("cold_atom_trap"));
            phase[0] = 4;
        }).thenWaitUntil(() -> h.assertTrue(EntanglementSynthesizer.matches(laser.inventory().getItem(4), "cold_atoms", 2),
                "No authentic Laser product from liquefied deep-stone helium")).thenExecute(() -> {
            h.assertTrue(laserTicks[0] == 200 && laser.energy().getAmount() == 0 && laser.heliumAmount() == 5 * MB
                    && laser.inventory().getItem(2).get(SinguloFabric.USES).remaining() == 31,
                    "The Laser consumed more than the original 10mB, 200×4000FE, or one trap use");
        }).thenSucceed();
    }
}
