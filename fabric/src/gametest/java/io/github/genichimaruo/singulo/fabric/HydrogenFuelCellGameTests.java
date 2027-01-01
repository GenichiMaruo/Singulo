package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import team.reborn.energy.api.EnergyStorage;

public final class HydrogenFuelCellGameTests implements FabricGameTest {
    private static final BlockPos CENTER = new BlockPos(2, 2, 2), RESTART = new BlockPos(47, -57, 55);
    private static final long MB = HydrogenFuelCell.MB;

    @GameTest(template = EMPTY_STRUCTURE)
    public void sharedMachinePortsRespectFacesAndTransactions(GameTestHelper h) {
        var level = h.getLevel();
        var p = h.absolutePos(CENTER);
        var q = p.east();
        h.setBlock(CENTER, SinguloFabric.ELECTROLYZER);
        h.setBlock(CENTER.east(), SinguloFabric.FUEL_CELL);
        h.setBlock(CENTER.south(), SinguloFabric.SMES_CELL);
        var water = FluidVariant.of(Fluids.WATER);
        var gas = FluidVariant.of(SinguloFabric.HYDROGEN);
        var input = EnergyStorage.SIDED.find(level, p, Direction.WEST);
        var liquid = FluidStorage.SIDED.find(level, p, Direction.UP);
        var output = EnergyStorage.SIDED.find(level, q, Direction.EAST);
        var gases = FluidStorage.SIDED.find(level, q, Direction.DOWN);
        h.assertTrue(input.getCapacity() == 20_000 && output.getCapacity() == 50_000
                && FluidStorage.SIDED.find(level, p, null) == null && FluidStorage.SIDED.find(level, q, null) == null
                && EnergyStorage.SIDED.find(level, p, null) == input, "Changed capacity or unsided access");
        for (var side : Direction.values()) {
            h.assertTrue(EnergyStorage.SIDED.find(level, p, side) == input
                    && EnergyStorage.SIDED.find(level, q, side) == output
                    && FluidStorage.SIDED.find(level, p, side) == liquid
                    && FluidStorage.SIDED.find(level, q, side) == gases, "Split machine buffer on " + side);
        }
        var front = MachineTransfer.neighbor(EnergyStorage.SIDED, level, p, Direction.SOUTH);
        var rear = MachineTransfer.neighbor(EnergyStorage.SIDED, level, p.south(2), Direction.NORTH);
        h.assertTrue(front.supportsExtraction() && !front.supportsInsertion()
                && !rear.supportsExtraction() && rear.supportsInsertion(), "Lookup did not reverse the queried face");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(input.insert(700, tx) == 700 && input.extract(700, tx) == 0
                    && output.insert(1, tx) == 0 && liquid.insert(gas, 1, tx) == 0
                    && gases.insert(water, 1, tx) == 0, "Port direction or resource filter");
            try (var nested = tx.openNested()) {
                h.assertTrue(input.insert(Long.MAX_VALUE, nested) == 1_300
                        && liquid.insert(water, Long.MAX_VALUE, nested) == 8_000 * MB
                        && gases.insert(gas, Long.MAX_VALUE, nested) == 16_000 * MB
                        && gases.extract(gas, 1, nested) == 0, "Capacity or gas backflow");
            }
            h.assertTrue(input.getAmount() == 700 && input.insert(1_300, tx) == 1_300
                    && liquid.insert(water, 1, tx) == 1 && gases.insert(gas, 1, tx) == 1, "Nested rollback");
        }
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(input.insert(2_000, tx) == 2_000
                    && EnergyStorage.SIDED.find(level, p, Direction.UP).insert(1, tx) == 0
                    && liquid.insert(water, Long.MAX_VALUE, tx) == 8_000 * MB
                    && gases.insert(gas, Long.MAX_VALUE, tx) == 16_000 * MB, "Rollback or per-face budget duplication");
        }
        var isolated = p.above(2);
        h.setBlock(CENTER.above(2), SinguloFabric.FUEL_CELL);
        var generator = cell(level, isolated);
        feed(h, generator, 1_000 * MB, 500 * MB);
        for (int step = 0; step < 20; step++) tick(level, isolated, generator);
        try (var tx = Transaction.openOuter()) {
            var top = EnergyStorage.SIDED.find(level, isolated, Direction.UP);
            var bottom = EnergyStorage.SIDED.find(level, isolated, Direction.DOWN);
            h.assertTrue(top.extract(Long.MAX_VALUE, tx) == 2_000 && bottom.extract(Long.MAX_VALUE, tx) == 2_000
                    && bottom.getAmount() == 800, "Fuel cell export is limited per call, not per tick");
        }
        h.assertTrue(generator.energy().getAmount() == 4_800, "Aborted fuel cell export lost FE");
        var origin = CENTER.above(2);
        h.setBlock(origin.east(3), SinguloFabric.ELECTROLYZER);
        h.setBlock(origin.east(2), SinguloFabric.COPPER_WIRE);
        h.setBlock(origin.east(), SinguloFabric.COPPER_WIRE);
        tick(level, isolated, generator);
        var receiver = EnergyStorage.SIDED.find(level, isolated.east(3), Direction.WEST);
        h.assertTrue(generator.energy().getAmount() == 2_800 && receiver.getAmount() == 1_998,
                "Two copper links must debit 2,000 FE and deliver 1,998 FE once");
        h.setBlock(CENTER, net.minecraft.world.level.block.Blocks.AIR);
        h.setBlock(CENTER, SinguloFabric.ELECTROLYZER);
        try (var tx = Transaction.openOuter()) {
            var current = MachineTransfer.neighbor(EnergyStorage.SIDED, level, q, Direction.WEST);
            h.assertTrue(input.insert(1, tx) == 0 && liquid.insert(water, 1, tx) == 0
                    && current != input && current.insert(1, tx) == 1, "Removed machine view remained live");
        }
        var cold = new BlockPos(1_000_000, p.getY(), 1_000_000);
        var chunks = level.getChunkSource();
        h.assertTrue(!chunks.hasChunk(cold.getX() >> 4, cold.getZ() >> 4)
                && MachineTransfer.neighbor(EnergyStorage.SIDED, level, cold.west(), Direction.EAST) == null
                && MachineTransfer.neighbor(FluidStorage.SIDED, level, cold.west(), Direction.EAST) == null
                && !chunks.hasChunk(cold.getX() >> 4, cold.getZ() >> 4), "Cold neighbor lookup loaded a chunk");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void sharedMachineLoopAcrossChunksAfterRestart(GameTestHelper h) {
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var level = h.getLevel();
        var p = phase.equals("standard") ? h.absolutePos(CENTER) : new BlockPos(47, -57, 119);
        var q = p.east();
        if (!phase.equals("standard")) {
            h.assertTrue((p.getX() >> 4) != (q.getX() >> 4), "Expected a chunk edge");
            level.getChunkAt(p);
            level.getChunkAt(q);
        }
        if (!phase.equals("reopen")) {
            level.setBlockAndUpdate(p, SinguloFabric.ELECTROLYZER.defaultBlockState());
            level.setBlockAndUpdate(q, SinguloFabric.FUEL_CELL.defaultBlockState());
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(EnergyStorage.SIDED.find(level, p, Direction.UP).insert(1_600, tx) == 1_600
                        && FluidStorage.SIDED.find(level, p, Direction.NORTH).insert(
                                FluidVariant.of(Fluids.WATER), 200 * MB + 1, tx) == 200 * MB + 1, "Initial charge");
                tx.commit();
            }
        }
        var electro = (ProcessingMachine) level.getBlockEntity(p);
        var fuel = cell(level, q);
        if (phase.equals("reopen")) checkLoop(h, electro, fuel);
        // Leave the initial receipt tick before the fuel cell returns power on the opposite face.
        h.runAfterDelay(2, () -> {
            for (int i = 0; i < 21; i++) ProcessingMachine.tick(level, p, level.getBlockState(p), electro);
            for (int i = 0; i < 5; i++) tick(level, q, fuel);
            checkLoop(h, electro, fuel);
            h.succeed();
        });
    }

    private static void checkLoop(GameTestHelper h, ProcessingMachine electro, HydrogenFuelCell fuel) {
        var registries = h.getLevel().registryAccess();
        var machine = electro.saveWithoutMetadata(registries);
        var cell = fuel.saveWithoutMetadata(registries);
        h.assertTrue(machine.getLong("water_droplets") == 1 && machine.getInt("energy") == 960
                && machine.getLong("hydrogen_droplets") == 0 && machine.getLong("oxygen_droplets") == 0
                && cell.getLong("hydrogen_droplets") == 0 && cell.getLong("oxygen_droplets") == 0
                && cell.getInt("energy") == 0 && cell.getInt("generation_fraction_units") == 0,
                "One 1,600 FE batch must return exactly 960 FE once and preserve the last droplet");
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void electrolysisFeedsFuelCellAndCable(GameTestHelper h) {
        var p = h.absolutePos(CENTER);
        var level = h.getLevel();
        h.assertTrue(level.getRecipeManager().byKey(SinguloFabric.id("crafting/hydrogen_fuel_cell")).isPresent(),
                "Missing original crafting recipe");
        h.setBlock(CENTER.west(2), SinguloFabric.ELECTROLYZER);
        h.setBlock(CENTER.west(), SinguloFabric.FLUID_PIPE);
        h.setBlock(CENTER, SinguloFabric.FUEL_CELL);
        h.setBlock(CENTER.east(), SinguloFabric.COPPER_WIRE);
        h.setBlock(CENTER.east(2), SinguloFabric.SMES_CELL);
        var source = p.west(2);
        var electrolyzer = (ProcessingMachine) level.getBlockEntity(source);
        try (Transaction tx = Transaction.openOuter()) {
            h.assertTrue(FluidStorage.SIDED.find(level, source, Direction.UP)
                    .insert(FluidVariant.of(Fluids.WATER), 200 * MB, tx) == 200 * MB, "Cannot load electrolyzer");
            h.assertTrue(electrolyzer.energy().insert(1_600, tx) == 1_600, "Cannot power electrolyzer");
            tx.commit();
        }
        h.runAfterDelay(70, () -> {
            var cell = cell(level, p);
            var data = cell.saveWithoutMetadata(level.registryAccess());
            var sink = EnergyStorage.SIDED.find(level, p.east(2), Direction.WEST);
            h.assertTrue(sink.getAmount() == 960 && cell.energy().getAmount() == 0
                    && data.getLong("hydrogen_droplets") == 0 && data.getLong("oxygen_droplets") == 0
                    && electrolyzer.energy().getAmount() == 0, "Electrolysis must return exactly 60% through fluid pipe and cable");
            h.assertTrue(!level.getBlockState(p).getValue(BlockStateProperties.LIT), "Empty fuel cell still lit");
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void fuelCellPreservesFractionAndStandbyAcrossRestart(GameTestHelper h) {
        var level = h.getLevel();
        String phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var p = phase.equals("standard") ? h.absolutePos(CENTER) : RESTART;
        var q = p.above(2);
        level.getChunkAt(p);
        if (!phase.equals("reopen")) {
            level.setBlockAndUpdate(p, SinguloFabric.FUEL_CELL.defaultBlockState());
            level.setBlockAndUpdate(q, SinguloFabric.FUEL_CELL.defaultBlockState());
            var cell = cell(level, p);
            var port = FluidStorage.SIDED.find(level, p, Direction.NORTH);
            try (Transaction tx = Transaction.openOuter()) {
                h.assertTrue(port.insert(FluidVariant.of(Fluids.WATER), MB, tx) == 0
                        && port.insert(FluidVariant.of(SinguloFabric.HYDROGEN), 20 * MB, tx) == 20 * MB,
                        "Fluid filter or insert simulation failed");
            }
            h.assertTrue(cell.saveWithoutMetadata(level.registryAccess()).getLong("hydrogen_droplets") == 0,
                    "Aborted insertion committed");
            feed(h, cell, 3, 1);
            tick(level, p, cell);
            var nbt = cell.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(cell.energy().getAmount() == 0 && nbt.getInt("generation_fraction_units") == 16
                    && nbt.getLong("hydrogen_droplets") == 1 && nbt.getLong("oxygen_droplets") == 0,
                    "A single pair should yield only a fraction; odd hydrogen must remain");
            h.assertTrue(level.getBlockState(p).getValue(BlockStateProperties.LIT) && level.getBlockState(p).getLightEmission() == 7, "Cell did not light while producing");
            var full = cell(level, q);
            var data = full.saveWithoutMetadata(level.registryAccess());
            data.putInt("energy", 49_000);
            full.loadWithComponents(data, level.registryAccess());
            feed(h, full, 200 * MB, 100 * MB);
            tick(level, q, full);
            h.assertTrue(full.saveWithoutMetadata(level.registryAccess()).getBoolean("standby"), "98% must enter standby");
            drain(h, full, 11_500);
            tick(level, q, full);
            h.assertTrue(full.energy().getAmount() == 37_500, "75% remains in standby");
        } else {
            var cell = cell(level, p);
            var nbt = cell.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(nbt.getInt("generation_fraction_units") == 16 && nbt.getLong("hydrogen_droplets") == 1,
                    "Fraction or unmatched gas lost across reload");
            feed(h, cell, 267, 134);
            tick(level, p, cell);
            h.assertTrue(cell.energy().getAmount() == 16
                    && cell.saveWithoutMetadata(level.registryAccess()).getInt("generation_fraction_units") == 0,
                    "135 gas pairs must yield exactly 16 FE across restart");
            var full = cell(level, q);
            var data = full.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(data.getBoolean("standby") && full.energy().getAmount() == 37_500
                    && data.getLong("hydrogen_droplets") == 200 * MB && data.getLong("oxygen_droplets") == 100 * MB,
                    "Standby must preserve both gases and remember hysteresis across restart");
            drain(h, full, 1);
            tick(level, q, full);
            h.assertTrue(full.energy().getAmount() == 37_739
                    && full.saveWithoutMetadata(level.registryAccess()).getLong("hydrogen_droplets") == 150 * MB,
                    "Below 75%, return to generation capped at 240 FE/t");
        }
        h.succeed();
    }

    private static HydrogenFuelCell cell(Level level, BlockPos pos) { return (HydrogenFuelCell) level.getBlockEntity(pos); }
    private static void tick(Level level, BlockPos pos, HydrogenFuelCell cell) {
        HydrogenFuelCell.tick(level, pos, level.getBlockState(pos), cell);
    }
    private static void drain(GameTestHelper h, HydrogenFuelCell cell, long amount) {
        while (amount > 0) {
            var part = Math.min(amount, HydrogenFuelCell.EXPORT);
            try (Transaction tx = Transaction.openOuter()) {
                h.assertTrue(cell.energy().extract(part, tx) == part, "Cannot drain fixture");
                tx.commit();
            }
            amount -= part;
        }
    }
    private static void feed(GameTestHelper h, HydrogenFuelCell cell, long hydrogen, long oxygen) {
        var h2 = FluidVariant.of(SinguloFabric.HYDROGEN);
        var o2 = FluidVariant.of(SinguloFabric.OXYGEN);
        try (Transaction tx = Transaction.openOuter()) {
            h.assertTrue(cell.fluids().insert(h2, hydrogen, tx) == hydrogen
                    && cell.fluids().insert(o2, oxygen, tx) == oxygen
                    && cell.fluids().extract(h2, 1, tx) == 0, "Wrong fuel-cell fluid access");
            tx.commit();
        }
    }
}
