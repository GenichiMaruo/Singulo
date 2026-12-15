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
