package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import team.reborn.energy.api.EnergyStorage;

public final class ThermoelectricGameTests implements FabricGameTest {
    private static final BlockPos GENERATOR = new BlockPos(3, 2, 3);

    @GameTest(template = EMPTY_STRUCTURE)
    public void generatesAndPreservesCharge(GameTestHelper helper) {
        helper.setBlock(GENERATOR, SinguloFabric.GENERATOR);
        helper.setBlock(GENERATOR.west(), Blocks.MAGMA_BLOCK);
        helper.setBlock(GENERATOR.east(), Blocks.BLUE_ICE);
        helper.runAfterDelay(20, () -> {
            var level = helper.getLevel();
            var pos = helper.absolutePos(GENERATOR);
            var storage = EnergyStorage.SIDED.find(level, pos, Direction.NORTH);
            helper.assertTrue(storage != null, "The generator must expose Team Reborn Energy");
            long generated = storage.getAmount();
            helper.assertTrue(generated > 1_200 && generated < 1_800, "Expected 75.7 FE per tick, got " + generated);
            helper.assertTrue(level.getBlockState(pos).getValue(ThermoelectricBlock.LIT), "Active generator must light up");
            helper.assertTrue(level.getBlockState(helper.absolutePos(GENERATOR.east())).is(Blocks.BLUE_ICE),
                    "Magma and blue ice are a safe temperature difference");
            try (Transaction aborted = Transaction.openOuter()) {
                helper.assertTrue(storage.extract(100, aborted) == 100, "Test extraction failed");
            }
            helper.assertTrue(storage.getAmount() == generated, "Aborted extraction removed energy");
            try (Transaction committed = Transaction.openOuter()) {
                helper.assertTrue(storage.extract(100, committed) == 100, "Committed extraction failed");
                committed.commit();
            }
            helper.assertTrue(storage.getAmount() == generated - 100, "Committed extraction did not debit energy");
            var original = (ThermoelectricGenerator) level.getBlockEntity(pos);
            CompoundTag stored = original.saveWithoutMetadata(level.registryAccess());
            var loaded = new ThermoelectricGenerator(pos, level.getBlockState(pos));
            loaded.loadWithComponents(stored, level.registryAccess());
            helper.assertTrue(loaded.energy().getAmount() == generated - 100, "Save/load changed energy");
            var again = loaded.saveWithoutMetadata(level.registryAccess());
            helper.assertTrue(stored.getDouble("generation_fraction") == again.getDouble("generation_fraction"),
                    "Save/load changed fractional generation");
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void oneSourceIsNotEnough(GameTestHelper helper) {
        helper.setBlock(GENERATOR, SinguloFabric.GENERATOR);
        helper.setBlock(GENERATOR.west(), Blocks.MAGMA_BLOCK);
        helper.runAfterDelay(20, () -> {
            var pos = helper.absolutePos(GENERATOR);
            var level = helper.getLevel();
            var generator = (ThermoelectricGenerator) level.getBlockEntity(pos);
            helper.assertTrue(generator.energy().getAmount() == 0, "One source must not produce electricity");
            helper.assertTrue(!level.getBlockState(pos).getValue(ThermoelectricBlock.LIT), "Inactive generator must not light up");
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void completeCraftingChainIsRegistered(GameTestHelper helper) {
        var recipes = helper.getLevel().getRecipeManager();
        for (var name : new String[] {"crafting/thermoelectric_generator", "crafting/thermocouple_module",
                "crafting/basic_frame", "crafting/basic_circuit", "crafting/steel_blend",
                "crafting/unfired_ceramic", "blasting/steel_ingot", "smelting/white_ceramic_composite"}) {
            helper.assertTrue(recipes.byKey(SinguloFabric.id(name)).isPresent(), "Missing recipe " + name);
        }
        helper.succeed();
    }
}
