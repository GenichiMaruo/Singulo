package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;

public final class ElectrolyzerGameTests implements FabricGameTest {
    private static final long MB = FluidConstants.BUCKET / 1000;
    private static final BlockPos CENTER = new BlockPos(2, 2, 2);
    private static final BlockPos RESTART = new BlockPos(46, -57, 54);
    private static final FluidVariant WATER = FluidVariant.of(Fluids.WATER);
    private static final FluidVariant OXYGEN = FluidVariant.of(SinguloFabric.OXYGEN);
    private static final FluidVariant HYDROGEN = FluidVariant.of(SinguloFabric.HYDROGEN);

    @GameTest(template = EMPTY_STRUCTURE)
    public void electrolyzerFeedsOxygenSteelThroughPipe(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(CENTER);
        var recipeManager = level.getRecipeManager();
        for (var id : new String[]{"crafting/electrolyzer", "electrolyzer/hydrogen", "kiln/steel_ingot_from_oxygen"}) {
            h.assertTrue(recipeManager.byKey(SinguloFabric.id(id)).isPresent(), "Missing original recipe " + id);
        }
        h.setBlock(CENTER, SinguloFabric.ELECTROLYZER);
        h.setBlock(CENTER.east(), SinguloFabric.FLUID_PIPE);
        h.setBlock(CENTER.east(2), SinguloFabric.KILN);
        var electro = machine(level, pos);
        var kilnPos = pos.east(2);
        var kiln = machine(level, kilnPos);
        var input = port(level, pos);
        var kilnInput = port(level, kilnPos);
        h.assertTrue(electro.inventory().getSlotsForFace(Direction.UP).length == 0 && SinguloFabric.OXYGEN.getBucket() == Items.AIR
                && SinguloFabric.HYDROGEN.getBucket() == Items.AIR, "Electrolyzer gained item slots or placeable gas");
        try (Transaction tx = Transaction.openOuter()) {
            h.assertTrue(input.insert(WATER, 600 * MB, tx) == 600 * MB
                    && input.insert(OXYGEN, 20 * MB, tx) == 0
                    && kilnInput.insert(WATER, 20 * MB, tx) == 0, "Fluid port accepted the wrong input");
            tx.commit();
        }
        // A saved energy buffer lets this test exercise precisely 60 + 80 real
        // machine ticks without coupling to a generator or the 2 kFE/t input cap.
        setEnergy(level, electro, 4_800);
        setEnergy(level, kiln, 4_800);
        kiln.inventory().setItem(0, new ItemStack(Items.IRON_INGOT, 2));
        kiln.inventory().setItem(1, new ItemStack(Items.COAL));
        h.runAfterDelay(65, () -> {
            var e = electro.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(e.getLong("water_droplets") == 0 && e.getLong("hydrogen_droplets") == 600 * MB
                    && e.getLong("oxygen_droplets") == 0 && electro.energy().getAmount() == 0,
                    "Three batches must transfer only oxygen and preserve all hydrogen");
            try (Transaction tx = Transaction.openOuter()) {
                h.assertTrue(input.extract(HYDROGEN, 600 * MB, tx) == 600 * MB
                        && input.extract(OXYGEN, 1, tx) == 0 && input.extract(WATER, 1, tx) == 0,
                        "Gas ports must expose only intended outputs");
            }
            h.assertTrue(electro.saveWithoutMetadata(level.registryAccess()).getLong("hydrogen_droplets") == 600 * MB,
                    "Aborted extraction lost hydrogen");
            step(level, kilnPos, kiln, 80);
            var steel = kiln.inventory().getItem(2);
            h.assertTrue(steel.is(BuiltInRegistries.ITEM.get(SinguloFabric.id("steel_ingot"))) && steel.getCount() == 2
                    && kiln.inventory().getItem(0).isEmpty() && kiln.inventory().getItem(1).isEmpty()
                    && kiln.energy().getAmount() == 0 && kiln.saveWithoutMetadata(level.registryAccess())
                    .getLong("oxygen_input_droplets") == 50 * MB, "Oxygen steel must cost 250 mB and 4,800 FE");
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void electrolyzerBlocksAtomicallyAndResumesGasProductionAfterRestart(GameTestHelper h) {
        var level = h.getLevel();
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var pos = phase.equals("standard") ? h.absolutePos(CENTER) : RESTART;
        level.getChunkAt(pos);
        if (!phase.equals("reopen")) {
            level.setBlockAndUpdate(pos, SinguloFabric.ELECTROLYZER.defaultBlockState());
            var machine = machine(level, pos);
            var data = machine.saveWithoutMetadata(level.registryAccess());
            data.putLong("water_droplets", 201 * MB);
            data.putLong("hydrogen_droplets", 8_000 * MB);
            data.putLong("oxygen_droplets", 12 * MB + 1);
            data.putInt("energy", 800);
            machine.loadWithComponents(data, level.registryAccess());
            step(level, pos, machine, 5);
            data = machine.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(machine.state() == ProcessingMachine.OUTPUT_FULL && machine.progress() == 0
                    && data.getInt("energy") == 800 && data.getLong("water_droplets") == 201 * MB
                    && data.getLong("oxygen_droplets") == 12 * MB + 1, "Full hydrogen must block both products without spending power");
            try (Transaction tx = Transaction.openOuter()) {
                h.assertTrue(port(level, pos).extract(HYDROGEN, 201 * MB, tx) == 201 * MB, "Could not clear hydrogen output");
                tx.commit();
            }
            step(level, pos, machine, 10);
            h.assertTrue(machine.progress() == 10 && machine.energy().getAmount() == 0, "Expected ten paid ticks");
        } else {
            var machine = machine(level, pos);
            var data = machine.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(machine.progress() == 10 && data.getLong("water_droplets") == 201 * MB
                    && data.getLong("hydrogen_droplets") == 7_799 * MB && data.getLong("oxygen_droplets") == 12 * MB + 1,
                    "Real restart lost exact tank amounts or progress");
            try (Transaction tx = Transaction.openOuter()) {
                h.assertTrue(machine.energy().insert(800, tx) == 800, "Cannot finish paid batch");
                tx.commit();
            }
            step(level, pos, machine, 10);
            data = machine.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(machine.progress() == 0 && machine.energy().getAmount() == 0
                    && data.getLong("water_droplets") == MB && data.getLong("hydrogen_droplets") == 7_999 * MB
                    && data.getLong("oxygen_droplets") == 112 * MB + 1, "Completion did not update both products exactly once");
        }
        h.succeed();
    }

    private static ProcessingMachine machine(Level level, BlockPos p) { return (ProcessingMachine) level.getBlockEntity(p); }
    private static Storage<FluidVariant> port(Level level, BlockPos p) { return FluidStorage.SIDED.find(level, p, Direction.UP); }
    private static void setEnergy(Level level, ProcessingMachine m, int amount) {
        var data = m.saveWithoutMetadata(level.registryAccess());
        data.putInt("energy", amount);
        m.loadWithComponents(data, level.registryAccess());
    }
    private static void step(Level l, BlockPos p, ProcessingMachine m, int ticks) {
        for (int i = 0; i < ticks; i++) ProcessingMachine.tick(l, p, l.getBlockState(p), m);
    }
}
