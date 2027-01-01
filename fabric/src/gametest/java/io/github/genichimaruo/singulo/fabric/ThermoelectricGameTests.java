package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import team.reborn.energy.api.EnergyStorage;

public final class ThermoelectricGameTests implements FabricGameTest {
    private static final BlockPos GENERATOR = new BlockPos(3, 2, 3);
    // Fixed position away from the GameTest structures, in the separate restart world.
    private static final BlockPos RESTART_PROBE = new BlockPos(24, -57, 24);
    private static final int RESTART_CHARGE = 13_579;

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
            BlockEntity original = level.getBlockEntity(pos);
            helper.assertTrue(original instanceof ThermoelectricGenerator, "Missing generator block entity");
            CompoundTag stored = original.saveWithoutMetadata(level.registryAccess());
            var loaded = new ThermoelectricGenerator(pos, level.getBlockState(pos));
            BlockEntity loadedState = loaded;
            loadedState.loadWithComponents(stored, level.registryAccess());
            helper.assertTrue(loaded.energy().getAmount() == generated - 100, "Save/load changed energy");
            var again = loadedState.saveWithoutMetadata(level.registryAccess());
            helper.assertTrue(stored.getDouble("generation_fraction") == again.getDouble("generation_fraction"),
                    "Save/load changed fractional generation");
            verifyRestartPhase(helper);
            helper.succeed();
        });
    }

    private static void verifyRestartPhase(GameTestHelper helper) {
        String phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        if (phase.equals("standard")) return;
        var level = helper.getLevel();
        level.getChunkAt(RESTART_PROBE);
        if (phase.equals("seed")) {
            Block generatorBlock = SinguloFabric.GENERATOR;
            level.setBlockAndUpdate(RESTART_PROBE, generatorBlock.defaultBlockState());
            BlockEntity probe = level.getBlockEntity(RESTART_PROBE);
            helper.assertTrue(probe instanceof ThermoelectricGenerator, "Could not place restart probe");
            var tag = new CompoundTag();
            tag.putInt("energy", RESTART_CHARGE);
            tag.putDouble("generation_fraction", 0.25);
            probe.loadWithComponents(tag, level.registryAccess());
            probe.setChanged();
            SinguloFabric.LOGGER.info("Restart probe placed at {} with {} FE", RESTART_PROBE, RESTART_CHARGE);
        } else if (phase.equals("reopen")) {
            var probe = level.getBlockEntity(RESTART_PROBE);
            helper.assertTrue(probe instanceof ThermoelectricGenerator, "Restart probe missing from the saved world");
            var generator = (ThermoelectricGenerator) probe;
            helper.assertTrue(generator.energy().getAmount() == RESTART_CHARGE, "World restart changed saved charge");
            var saved = probe.saveWithoutMetadata(level.registryAccess());
            helper.assertTrue(saved.getDouble("generation_fraction") == 0.25, "World restart changed fractional charge");
            SinguloFabric.LOGGER.info("Reopened the saved world: restart probe at {} still has {} FE", RESTART_PROBE, RESTART_CHARGE);
        } else {
            throw new IllegalArgumentException("Unknown persistence phase: " + phase);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void campfirePreservesWaterAndChargesSmes(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(GENERATOR);
        level.setBlockAndUpdate(pos, SinguloFabric.GENERATOR.defaultBlockState());
        level.setBlockAndUpdate(pos.east(), Blocks.WATER.defaultBlockState());
        level.setBlockAndUpdate(pos.west(), Blocks.CAMPFIRE.defaultBlockState());
        var generator = (ThermoelectricGenerator) level.getBlockEntity(pos);
        Runnable tick = () -> ThermoelectricGenerator.tick(level, pos, level.getBlockState(pos), generator);
        // Run past the old evaporation point (391 ticks at 307 K above tolerance).
        for (int i = 0; i < 400; i++) tick.run();
        var data = generator.syncData();
        h.assertTrue(generator.energy().getAmount() == 8_000 && level.getBlockState(pos.east()).is(Blocks.WATER)
                && data.getInt(ThermoelectricGenerator.D_HOT) == 800 && data.getInt(ThermoelectricGenerator.D_COLD) == 293
                && data.getDouble(ThermoelectricGenerator.D_RATE) == 20 && data.getInt(ThermoelectricGenerator.D_MELTING) == 0,
                "Campfire must regulate output without consuming water or masking actual temperatures");
        var saved = generator.saveWithoutMetadata(level.registryAccess());
        h.assertTrue(saved.getDouble("melt") == 0, "Regulation accumulated hidden wear");
        var soul = Blocks.SOUL_CAMPFIRE.defaultBlockState();
        level.setBlockAndUpdate(pos.west(), soul.setValue(ThermoelectricBlock.LIT, false));
        generator.loadWithComponents(saved, level.registryAccess());
        tick.run();
        h.assertTrue(generator.energy().getAmount() == 8_000 && !level.getBlockState(pos).getValue(ThermoelectricBlock.LIT),
                "An unlit campfire continued generating after reload");
        level.setBlockAndUpdate(pos.west(), soul);
        generator.loadWithComponents(generator.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        level.setBlockAndUpdate(pos.north(), SinguloFabric.SMES_CELL.defaultBlockState().setValue(SmesBlock.FACING, Direction.NORTH));
        tick.run();
        var cell = EnergyStorage.SIDED.find(level, pos.north(), Direction.SOUTH);
        h.assertTrue(cell.getAmount() == 2_000 && generator.energy().getAmount() == 6_020
                && level.getBlockState(pos).getValue(ThermoelectricBlock.LIT)
                && generator.saveWithoutMetadata(level.registryAccess()).getDouble("melt") == 0,
                "Relit soul campfire did not resume at 20 FE/t and transfer stored energy exactly once");
        System.out.println("SINGULO_CAMPFIRE_OK ticks=400 water=source off=8000 soul=20 smes=2000 stored=6020");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void thermoelectricRechecksSourcesBeforeMelting(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(GENERATOR);
        // Both ticks must fall outside the normal ten-tick scan.
        h.runAfterDelay(level.getGameTime() % 10 == 9 ? 2 : 1, () -> {
            h.assertTrue(level.getGameTime() % 10 != 0, "Expected an inter-scan test tick");
            level.setBlockAndUpdate(pos, SinguloFabric.GENERATOR.defaultBlockState());
            level.setBlockAndUpdate(pos.west(), Blocks.CAMPFIRE.defaultBlockState());
            level.setBlockAndUpdate(pos.east(), Blocks.WATER.defaultBlockState());
            level.setBlockAndUpdate(pos.above(), Blocks.MAGMA_BLOCK.defaultBlockState());
            var generator = (ThermoelectricGenerator) level.getBlockEntity(pos);
            Runnable tick = () -> ThermoelectricGenerator.tick(level, pos, level.getBlockState(pos), generator);
            var legacy = new CompoundTag();
            legacy.putInt("energy", 20_000);
            legacy.putDouble("generation_fraction", 0.25);
            legacy.putLong("fabric_cold_source", pos.east().asLong());
            legacy.putDouble("melt", 119_000);
            generator.loadWithComponents(legacy, level.registryAccess());
            tick.run();
            var worn = generator.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(worn.getDouble("melt") == 119_507 && generator.syncData().getInt(ThermoelectricGenerator.D_MELTING) == 1,
                    "A weaker campfire shielded water from magma at full charge");
            level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
            tick.run();
            var regulated = generator.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(level.getBlockState(pos.east()).is(Blocks.WATER) && regulated.getDouble("melt") == 119_507
                    && regulated.getInt("energy") == 20_000 && regulated.getDouble("generation_fraction") == 0.25
                    && generator.syncData().getDouble(ThermoelectricGenerator.D_RATE) == 20
                    && generator.syncData().getInt(ThermoelectricGenerator.D_MELTING) == 0,
                    "Removing magma just before evaporation must pause wear and retain the old save");
            level.setBlockAndUpdate(pos.above(), Blocks.MAGMA_BLOCK.defaultBlockState());
            generator.loadWithComponents(regulated, level.registryAccess());
            tick.run();
            h.assertTrue(level.getBlockState(pos.east()).isAir() && generator.syncData().getDouble(ThermoelectricGenerator.D_RATE) == 0,
                    "Returning magma must finish evaporation even with a full buffer");

            level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(pos.east(), Blocks.WATER.defaultBlockState());
            level.setBlockAndUpdate(pos.south(), Blocks.ICE.defaultBlockState());
            generator.loadWithComponents(regulated, level.registryAccess());
            tick.run();
            h.assertTrue(generator.syncData().getInt(ThermoelectricGenerator.D_COLD) == 263
                    && generator.saveWithoutMetadata(level.registryAccess()).getDouble("melt") == 137,
                    "Water must not protect colder ice or transfer its accumulated wear");
            System.out.println("SINGULO_THERMAL_RECHECK_OK full=20000 fraction=0.25 paused=119507 magma=evaporated ice=137");
            h.succeed();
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
                "crafting/unfired_ceramic", "blasting/steel_ingot", "smelting/white_ceramic_composite",
                "crafting/copper_wire", "crafting/cover_frame", "crafting/limestone_powder",
                "crafting/unfired_ceramic_from_flint", "crafting/steel_plate_by_hand"}) {
            helper.assertTrue(recipes.byKey(SinguloFabric.id(name)).isPresent(), "Missing recipe " + name);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void originalCeramicAndSteelRecipeCraftWithTags(GameTestHelper helper) {
        for (var limestone : new net.minecraft.world.item.Item[] {Items.CALCITE, Items.DRIPSTONE_BLOCK}) {
            var powder = craft(helper, "limestone_powder", 1, 1, new ItemStack(limestone));
            requireStack(helper, powder, "limestone_powder", 1);
            var ceramic = craft(helper, "unfired_ceramic_from_flint", 3, 2,
                    new ItemStack(Items.CLAY_BALL), new ItemStack(Items.CLAY_BALL),
                    new ItemStack(Items.FLINT), ItemStack.EMPTY, powder,
                    new ItemStack(Items.RED_SAND));
            requireStack(helper, ceramic, "unfired_ceramic", 2);
        }
        var quartz = craft(helper, "unfired_ceramic", 3, 2, new ItemStack(Items.CLAY_BALL),
                new ItemStack(Items.CLAY_BALL), new ItemStack(Items.QUARTZ),
                new ItemStack(Items.BONE_MEAL), new ItemStack(Items.SAND), ItemStack.EMPTY);
        requireStack(helper, quartz, "unfired_ceramic", 2);
        var steel = BuiltInRegistries.ITEM.get(SinguloFabric.id("steel_ingot"));
        requireStack(helper, craft(helper, "steel_plate_by_hand", 2, 1,
                new ItemStack(steel), new ItemStack(steel)), "steel_plate", 1);
        requireStack(helper, craft(helper, "steel_blend", 3, 1, new ItemStack(Items.IRON_INGOT),
                new ItemStack(Items.COAL), new ItemStack(Items.COAL)), "steel_blend", 1);
        var level = helper.getLevel();
        var unqualified = (CraftingRecipe) level.getRecipeManager().byKey(SinguloFabric.id("crafting/steel_plate_by_hand"))
                .orElseThrow().value();
        helper.assertTrue(!unqualified.matches(CraftingInput.of(2, 1,
                java.util.List.of(new ItemStack(Items.IRON_INGOT), new ItemStack(steel))), level),
                "Iron must not be accepted in the steel plate recipe");
        helper.succeed();
    }

    private static ItemStack craft(GameTestHelper helper, String recipeId, int width, int height, ItemStack... items) {
        var level = helper.getLevel();
        var recipe = (CraftingRecipe) level.getRecipeManager().byKey(SinguloFabric.id("crafting/" + recipeId))
                .orElseThrow().value();
        var input = CraftingInput.of(width, height, java.util.List.of(items));
        helper.assertTrue(recipe.matches(input, level), "Ingredients did not match " + recipeId);
        return recipe.assemble(input, level.registryAccess());
    }

    private static void requireStack(GameTestHelper helper, ItemStack result, String path, int count) {
        helper.assertTrue(result.is(BuiltInRegistries.ITEM.get(SinguloFabric.id(path))) && result.getCount() == count,
                "Expected " + count + " " + path + ", got " + result);
    }
}
