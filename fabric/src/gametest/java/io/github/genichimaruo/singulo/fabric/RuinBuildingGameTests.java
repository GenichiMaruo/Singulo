package io.github.genichimaruo.singulo.fabric;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class RuinBuildingGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void ruinRecipesKeepBlueprintAndOriginalOutput(GameTestHelper h) {
        var level = h.getLevel();
        var manager = level.getRecipeManager();
        var blueprint = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("blueprint_ruin_panels")));
        blueprint.set(DataComponents.CUSTOM_NAME, Component.literal("Salvaged plans"));
        var ceramic = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("white_ceramic_composite")));
        var stone = new ItemStack(Items.COBBLESTONE);
        var input = CraftingInput.of(3, 3, List.of(stone, ceramic, stone, ceramic, blueprint, ceramic, stone, ceramic, stone));
        var recipe = manager.getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow();
        var output = recipe.value().assemble(input, level.registryAccess());
        h.assertTrue(recipe.id().equals(SinguloFabric.id("crafting/ruin_panel")) && output.is(block("ruin_panel").asItem())
                && output.getCount() == 8, "Original blueprint recipe did not make eight panels");
        var rest = recipe.value().getRemainingItems(input);
        h.assertTrue(ItemStack.matches(blueprint, rest.get(4)), "Recipe must return the original named blueprint");
        for (int i = 0; i < rest.size(); i++) if (i != 4) h.assertTrue(rest.get(i).isEmpty(), "Recipe returned extra materials");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void survivalWhitePanelsCraftLightAndCutOriginalShapes(GameTestHelper h) {
        var level = h.getLevel();
        var recipes = level.getRecipeManager();
        var ceramic = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("white_ceramic_composite")));
        var steel = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("steel_plate")));
        var air = ItemStack.EMPTY;
        var panelGrid = CraftingInput.of(3, 3, List.of(air, ceramic, air, ceramic, steel, ceramic, air, ceramic, air));
        var panelRecipe = recipes.getRecipeFor(RecipeType.CRAFTING, panelGrid, level).orElseThrow();
        var panel = panelRecipe.value().assemble(panelGrid, level.registryAccess());
        h.assertTrue(panelRecipe.id().equals(SinguloFabric.id("crafting/white_panel"))
                && panel.is(block("white_panel").asItem()) && panel.getCount() == 8,
                "Original steel and ceramic grid did not yield eight white BlockItems");
        var lightGrid = CraftingInput.of(3, 3,
                List.of(panel, panel, panel, panel, new ItemStack(Items.GLOWSTONE_DUST), panel, panel, panel, panel));
        var lightRecipe = recipes.getRecipeFor(RecipeType.CRAFTING, lightGrid, level).orElseThrow();
        var light = lightRecipe.value().assemble(lightGrid, level.registryAccess());
        h.assertTrue(lightRecipe.id().equals(SinguloFabric.id("crafting/white_light_panel"))
                && light.is(block("white_light_panel").asItem()) && light.getCount() == 8
                && block("white_light_panel").defaultBlockState().getLightEmission() == 15,
                "Original panels and glowstone recipe did not produce the bright blocks");
        for (String name : List.of("white_panel_stairs", "white_panel_wall")) {
            var cutting = recipes.getAllRecipesFor(RecipeType.STONECUTTING).stream()
                    .filter(r -> r.id().equals(SinguloFabric.id("stonecutting/" + name))).findFirst().orElseThrow();
            var single = new net.minecraft.world.item.crafting.SingleRecipeInput(panel.copyWithCount(1));
            var output = cutting.value().assemble(single, level.registryAccess());
            h.assertTrue(cutting.value().matches(single, level) && output.is(block(name).asItem())
                    && output.getCount() == 1 && block(name).defaultBlockState().is(BlockTags.NEEDS_IRON_TOOL),
                    "Original white panel cut or harvest tier differs: " + name);
        }
        h.assertTrue(block("white_panel_stairs") instanceof StairBlock
                && block("white_panel_stairs").defaultBlockState().is(BlockTags.STAIRS)
                && block("white_panel_wall") instanceof WallBlock
                && block("white_panel_wall").defaultBlockState().is(BlockTags.WALLS),
                "White panel shape or vanilla connection tag differs");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void ruinPaletteKeepsShapesLightingAndGrading(GameTestHelper h) {
        var slate = block("mossy_ruin_panel_slab");
        var stairs = block("ruin_panel_stairs");
        var wall = block("ruin_panel_wall");
        var pristine = block("pristine_ruin_tile_slab");
        var glass = block("intact_ruin_glass").defaultBlockState();
        h.assertTrue(slate instanceof SlabBlock && slate.defaultBlockState().hasProperty(BlockStateProperties.WATERLOGGED)
                && slate.defaultBlockState().is(BlockTags.SLABS) && stairs instanceof StairBlock
                && wall instanceof WallBlock && wall.defaultBlockState().is(BlockTags.WALLS),
                "Ruin palette lost its original shapes, waterlogging, or tags");
        h.assertTrue(pristine.defaultBlockState().is(BlockTags.NEEDS_IRON_TOOL)
                && block("ruin_lamp").defaultBlockState().getLightEmission() == 12
                && block("pristine_ruin_light").defaultBlockState().getLightEmission() == 11,
                "Ruin palette lost the iron requirement or light levels");
        h.assertTrue(glass.skipRendering(block("broken_ruin_glass").defaultBlockState(), Direction.EAST),
                "Joining two types of ruin glass should hide their shared face");
        h.assertTrue(BuiltInRegistries.STRUCTURE_TYPE.get(SinguloFabric.id("graded")) == RuinBuilding.GRADED,
                "Original graded structure codec did not register");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void meteorMaterialsFollowNaturalGrowthAndOreLoot(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new net.minecraft.core.BlockPos(1, 1, 1));
        var crust = (MeteoriteCrustBlock) MeteorMaterials.METEORITE_CRUST;
        var placed = crust.defaultBlockState();
        var natural = placed.setValue(MeteoriteCrustBlock.NATURAL, true);
        h.assertTrue(!crust.isRandomlyTicking(placed) && crust.isRandomlyTicking(natural),
                "Only the original natural crust may grow crystals");
        long seed = 0;
        net.minecraft.util.RandomSource random;
        do {
            random = net.minecraft.util.RandomSource.create(seed++);
        } while (random.nextInt(MeteoriteCrustBlock.GROW_CHANCE) != 0 || Direction.getRandom(random) != Direction.EAST);
        level.setBlockAndUpdate(pos, natural);
        level.setBlockAndUpdate(pos.east(), net.minecraft.world.level.block.Blocks.WATER.defaultBlockState());
        crust.randomTick(natural, level, pos, net.minecraft.util.RandomSource.create(seed - 1));
        var grown = level.getBlockState(pos.east());
        h.assertTrue(grown.is(MeteorMaterials.STARDUST_CLUSTER)
                && grown.getValue(BlockStateProperties.FACING) == Direction.EAST
                && grown.getValue(BlockStateProperties.WATERLOGGED), "Natural crust did not grow a waterlogged crystal");

        var chunk = MeteorMaterials.METEORIC_IRON_CHUNK.defaultBlockState();
        var raw = BuiltInRegistries.ITEM.get(SinguloFabric.id("raw_meteoric_iron"));
        var ingot = BuiltInRegistries.ITEM.get(SinguloFabric.id("meteoric_iron_ingot"));
        var drops = Block.getDrops(chunk, level, pos, null, null, new ItemStack(Items.IRON_PICKAXE));
        h.assertTrue(chunk.is(BlockTags.NEEDS_IRON_TOOL) && drops.size() == 1 && drops.getFirst().is(raw)
                && drops.getFirst().getCount() >= 2 && drops.getFirst().getCount() <= 3, "Original meteor ore loot did not load");
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.BLASTING,
                new net.minecraft.world.item.crafting.SingleRecipeInput(new ItemStack(raw)), level).orElseThrow();
        h.assertTrue(recipe.value().getResultItem(level.registryAccess()).is(ingot), "Original meteor iron recipe did not load");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void meteorCompassClearsMinedTargetAndCrafts(GameTestHelper h) {
        var level = h.getLevel();
        var relative = new net.minecraft.core.BlockPos(1, 1, 1);
        var pos = h.absolutePos(relative);
        h.setBlock(relative, MeteorMaterials.METEORITE_CORE);
        var compass = new ItemStack(MeteorMaterials.METEOR_COMPASS);
        var target = net.minecraft.core.GlobalPos.of(level.dimension(), pos);
        compass.set(DataComponents.LODESTONE_TRACKER, new net.minecraft.world.item.component.LodestoneTracker(
                java.util.Optional.of(target), false));
        var holder = new net.minecraft.world.entity.item.ItemEntity(level, pos.getX(), pos.getY(), pos.getZ(), compass);
        MeteorMaterials.METEOR_COMPASS.inventoryTick(compass, level, holder, 0, false);
        h.assertTrue(target.equals(MeteorCompassItem.pointing(compass)), "The compass lost an intact target");
        h.setBlock(relative, net.minecraft.world.level.block.Blocks.AIR);
        h.assertTrue(MeteorCores.mined(level, pos), "Core removal did not record its position");
        MeteorMaterials.METEOR_COMPASS.inventoryTick(compass, level, holder, 0, false);
        h.assertTrue(MeteorCompassItem.pointing(compass) == null, "The compass retained a mined target");
        var iron = new ItemStack(Items.IRON_INGOT);
        var amethyst = new ItemStack(Items.AMETHYST_SHARD);
        var grid = CraftingInput.of(3, 3, List.of(iron, amethyst, iron, amethyst,
                new ItemStack(Items.COMPASS), amethyst, iron, amethyst, iron));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow();
        h.assertTrue(recipe.value().assemble(grid, level.registryAccess()).is(MeteorMaterials.METEOR_COMPASS),
                "The original meteor compass recipe did not produce the registered compass");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void observationCacheRefillsWithOriginalLoot(GameTestHelper h) {
        var relative = new net.minecraft.core.BlockPos(1, 1, 1);
        h.setBlock(relative, RuinCaches.CACHE);
        var level = h.getLevel();
        var pos = h.absolutePos(relative);
        var cache = (io.github.genichimaruo.singulo.ruin.RuinCacheBlockEntity) level.getBlockEntity(pos);
        cache.setRuin("observation_post");
        long now = level.getGameTime();
        cache.refillIfDue(level, now);
        assertObservationLoot(h, cache);
        for (Direction direction : Direction.values()) {
            h.assertTrue(cache.getSlotsForFace(direction).length == 0
                    && !cache.canPlaceItemThroughFace(0, new ItemStack(Items.DIAMOND), direction)
                    && !cache.canTakeItemThroughFace(0, new ItemStack(Items.DIAMOND), direction),
                    "A cache must not export or accept items from a hopper");
        }
        cache.setSealed(true);
        h.assertTrue(cache.isSealed() && !cache.canTakeItem(cache, 0, new ItemStack(Items.DIAMOND)),
                "Sealed cache allows manual removal");
        cache.setSealed(false);
        var stored = cache.saveWithoutMetadata(level.registryAccess());
        var restored = new io.github.genichimaruo.singulo.ruin.RuinCacheBlockEntity(pos, RuinCaches.CACHE.defaultBlockState());
        restored.loadWithComponents(stored, level.registryAccess());
        h.assertTrue(stored.equals(restored.saveWithoutMetadata(level.registryAccess())),
                "Reload did not preserve cache contents, state, and progression metadata");
        cache.clearContent();
        cache.refillIfDue(level, now);
        long sevenDays = 7 * 24_000L;
        cache.refillIfDue(level, now + sevenDays - 1);
        h.assertTrue(cache.isEmpty(), "Cache refilled before the original seven-day delay");
        cache.refillIfDue(level, now + sevenDays);
        assertObservationLoot(h, cache);
        cache.clearContent();
        cache.markPlacedByPlayer();
        cache.refillIfDue(level, now + sevenDays * 2);
        h.assertTrue(cache.isEmpty(), "Placed cache generated loot");
        h.succeed();
    }

    private static void assertObservationLoot(GameTestHelper h, io.github.genichimaruo.singulo.ruin.RuinCacheBlockEntity cache) {
        h.assertTrue(cache.getContainerSize() == 27 && cache.ruin().equals("observation_post"),
                "Cache lost the original size or ruin identifier");
        int logs = 0, units = 0, crystals = 0;
        for (int i = 0; i < cache.getContainerSize(); i++) {
            var stack = cache.getItem(i);
            if (stack.is(BuiltInRegistries.ITEM.get(SinguloFabric.id("observation_log")))) logs += stack.getCount();
            if (stack.is(SinguloFabric.DEGRADED_CONTROL_UNIT)) units += stack.getCount();
            if (stack.is(BuiltInRegistries.ITEM.get(SinguloFabric.id("crystal_memory")))) crystals += stack.getCount();
        }
        h.assertTrue(logs >= 3 && logs <= 5 && units >= 6 && units <= 10 && crystals >= 1 && crystals <= 2,
                "Observation-post cache did not load the original loot table");
    }

    private static Block block(String path) { return BuiltInRegistries.BLOCK.get(SinguloFabric.id(path)); }
}
