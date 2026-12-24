package io.github.genichimaruo.singulo.fabric;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.ruin.RuinCacheBlockEntity;
import io.github.genichimaruo.singulo.ruin.RuinDiscovery;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import io.github.genichimaruo.singulo.ruin.FactoryConveyorBlock;
import io.github.genichimaruo.singulo.ruin.lab.InstrumentPanelBlock;
import io.github.genichimaruo.singulo.ruin.lab.LabPoweredBlock;
import io.github.genichimaruo.singulo.ruin.lab.LabTerminalBlock;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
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
        // Both original facility lighting recipes use the existing reusable lighting plan.
        var lightingPlan = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("blueprint_lighting")));
        lightingPlan.set(DataComponents.CUSTOM_NAME, Component.literal("Lighting plans"));
        for (String name : List.of("facility_light", "emergency_light")) {
            var top = new ItemStack(name.equals("facility_light") ? Items.REDSTONE : Items.RED_DYE);
            var bottom = new ItemStack(name.equals("facility_light") ? Items.GLOWSTONE_DUST : Items.REDSTONE);
            var grid = CraftingInput.of(3, 2, List.of(ceramic, top, ceramic, bottom, lightingPlan, bottom));
            var lightRecipe2 = recipes.getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow();
            var lights = lightRecipe2.value().assemble(grid, level.registryAccess());
            h.assertTrue(lightRecipe2.id().equals(SinguloFabric.id("crafting/" + name))
                    && lights.is(block(name).asItem()) && lights.getCount() == 4
                    && ItemStack.matches(lightingPlan, lightRecipe2.value().getRemainingItems(grid).get(4)),
                    "Original facility lighting craft or reusable blueprint differs: " + name);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void originalWhiteGlassCraftingAndJoinedFaces(GameTestHelper h) {
        var world = h.getLevel();
        var recipes = world.getRecipeManager();
        var ceramic = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("white_ceramic_composite")));
        var glass = new ItemStack(Items.GLASS);
        var panelGrid = CraftingInput.of(3, 3, List.of(ceramic, glass, ceramic, glass, glass, glass, ceramic, glass, ceramic));
        var panelRecipe = recipes.getRecipeFor(RecipeType.CRAFTING, panelGrid, world).orElseThrow();
        var panel = panelRecipe.value().assemble(panelGrid, world.registryAccess());
        var plain = block("white_glass_panel");
        var patterned = block("white_star_glass_panel");
        h.assertTrue(panelRecipe.id().equals(SinguloFabric.id("crafting/white_glass_panel"))
                && panel.is(plain.asItem()) && panel.getCount() == 8, "Wrong original white glass crafting output");
        var starGrid = CraftingInput.of(3, 3, List.of(panel, panel, panel, panel, new ItemStack(Items.QUARTZ),
                panel, panel, panel, panel));
        var starRecipe = recipes.getRecipeFor(RecipeType.CRAFTING, starGrid, world).orElseThrow();
        var stars = starRecipe.value().assemble(starGrid, world.registryAccess());
        h.assertTrue(starRecipe.id().equals(SinguloFabric.id("crafting/white_star_glass_panel"))
                && stars.is(patterned.asItem()) && stars.getCount() == 8, "Wrong star-patterned glass crafting output");
        var state = plain.defaultBlockState();
        h.assertTrue(state.skipRendering(patterned.defaultBlockState(), Direction.EAST)
                && patterned.defaultBlockState().skipRendering(state, Direction.WEST)
                && state.skipRendering(block("intact_ruin_glass").defaultBlockState(), Direction.NORTH)
                && !state.skipRendering(net.minecraft.world.level.block.Blocks.GLASS.defaultBlockState(), Direction.NORTH),
                "White glass should join the original glass family, not vanilla glass");
        for (var member : List.of(plain, patterned))
            h.assertTrue(member.defaultBlockState().is(BlockTags.MINEABLE_WITH_PICKAXE)
                    && member.defaultBlockState().is(BlockTags.NEEDS_IRON_TOOL), "Wrong glass harvest tag");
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
        var chair = block("operator_chair").defaultBlockState();
        var pos = h.absolutePos(new net.minecraft.core.BlockPos(1, 1, 1));
        var level = h.getLevel();
        h.assertTrue(chair.getShape(level, pos).bounds().maxY == 9.0 / 16.0
                && block("operator_desk").defaultBlockState().getShape(level, pos).bounds().maxY == 14.0 / 16.0,
                "Original lab furniture geometry differs");
        var dial = block("dial_panel").defaultBlockState().setValue(InstrumentPanelBlock.CHANNEL, 2);
        h.assertTrue(dial.rotate(net.minecraft.world.level.block.Rotation.CLOCKWISE_90)
                .getValue(InstrumentPanelBlock.CHANNEL) == 2
                && dial.rotate(net.minecraft.world.level.block.Rotation.CLOCKWISE_90)
                .getValue(BlockStateProperties.HORIZONTAL_FACING) == Direction.EAST,
                "Instrument kind or orientation lost during authored rotation");
        for (String name : List.of("facility_light", "emergency_light", "lab_reactor_core", "power_conduit", "server_rack")) {
            var off = block(name).defaultBlockState();
            int expectedOff = name.equals("emergency_light") ? 7 : name.equals("lab_reactor_core") ? 3 : 0;
            int expectedOn = switch (name) {
                case "facility_light", "lab_reactor_core" -> 15;
                case "power_conduit" -> 10;
                case "server_rack" -> 4;
                default -> 0;
            };
            h.assertTrue(!off.getValue(LabPoweredBlock.POWERED) && off.getLightEmission() == expectedOff
                    && off.setValue(LabPoweredBlock.POWERED, true).getLightEmission() == expectedOn,
                    "Original facility powered/default light differences: " + name);
        }
        var terminal = (LabTerminalBlock) block("lab_terminal");
        var terminalState = terminal.defaultBlockState().setValue(LabTerminalBlock.LOG, 15)
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
        level.setBlockAndUpdate(pos, terminalState);
        h.assertTrue(level.getBlockState(pos).getValue(LabTerminalBlock.LOG) == 15
                && terminalState.getValue(BlockStateProperties.HORIZONTAL_FACING) == Direction.EAST
                && terminalState.getLightEmission() == 4 && terminalState.is(BlockTags.MINEABLE_WITH_PICKAXE),
                "Lab terminal lost its authored log, facing, light or tool tag");
        for (int log = 0; log < 16; log++) {
            Component[] lines = LabTerminalBlock.lines(log);
            h.assertTrue(((TranslatableContents) lines[0].getContents()).getKey().equals("lab.singulo.log." + log + ".title")
                    && ((TranslatableContents) lines[1].getContents()).getKey().equals("lab.singulo.log." + log),
                    "Lab terminal selected the wrong record " + log);
        }
        level.removeBlock(pos, false);
        // The real conveyor uses the original capped tangent push only when running.
        var conveyor = (FactoryConveyorBlock) block("factory_conveyor");
        var moving = conveyor.defaultBlockState().setValue(FactoryConveyorBlock.FACING, Direction.EAST)
                .setValue(FactoryConveyorBlock.RUNNING, true).setValue(FactoryConveyorBlock.WARN, true);
        var cargo = new net.minecraft.world.entity.item.ItemEntity(level, pos.getX() + .5, pos.getY() + 1,
                pos.getZ() + .5, new ItemStack(Items.APPLE));
        cargo.setDeltaMovement(new net.minecraft.world.phys.Vec3(0, .08, .03));
        conveyor.stepOn(level, pos, moving, cargo);
        conveyor.stepOn(level, pos, moving, cargo);
        conveyor.stepOn(level, pos, moving, cargo);
        var speed = cargo.getDeltaMovement();
        h.assertTrue(Math.abs(speed.x - FactoryConveyorBlock.SPEED) < 1e-8
                && speed.y == .08 && speed.z == .03, "Conveyor changed non-tangent motion or exceeded cap");
        conveyor.stepOn(level, pos, moving.setValue(FactoryConveyorBlock.RUNNING, false), cargo);
        h.assertTrue(cargo.getDeltaMovement().equals(speed), "Stopped conveyor applied motion");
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

    @GameTest(template = EMPTY_STRUCTURE)
    public void observationDelayChangesPreserveTheEmptyTimestamp(GameTestHelper h) throws java.io.IOException {
        var level = h.getLevel();
        var server = level.getServer();
        var at = new net.minecraft.core.BlockPos(1, 1, 1);
        h.setBlock(at, RuinCaches.CACHE);
        var cache = (io.github.genichimaruo.singulo.ruin.RuinCacheBlockEntity) level.getBlockEntity(h.absolutePos(at));
        cache.setRuin("observation_post");
        long now = level.getGameTime();
        long week = 7 * 24_000L;
        var p = new java.util.Properties();
        h.assertTrue(cache.regenTicks() == week && RuinCaches.observationDelay(p) == week, "Default delay changed");
        for (var bad : new String[]{"NaN", "Infinity", "invalid"}) {
            p.setProperty("regenDaysMultiplier", bad);
            h.assertTrue(RuinCaches.observationDelay(p) == week, "Malformed multiplier changed the default");
        }
        p.setProperty("regenDaysMultiplier", "-1");
        h.assertTrue(RuinCaches.observationDelay(p) == -1, "Negative delay must disable replenishment");
        p.setProperty("regenDaysMultiplier", "11");
        h.assertTrue(RuinCaches.observationDelay(p) == week * 10, "Maximum delay changed");
        p.setProperty("regenDaysMultiplier", "0.00001");
        h.assertTrue(RuinCaches.observationDelay(p) == 2, "Fractional ticks must round to nearest");

        // Synchronous, no yields and no writes to the world's shared settings file.
        var file = java.nio.file.Files.createTempFile("singulo-observation-", ".properties");
        try {
            java.nio.file.Files.writeString(file, "regenDaysMultiplier=0\n");
            RuinCaches.loadObservation(server, file);
            h.assertTrue(cache.regenTicks() == -1, "Disabled delay not applied");
            var unopened = cache.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(!unopened.getBoolean("filled") && unopened.getLong("emptied_at") == -1, "Reload opened the cache");
            cache.loadWithComponents(unopened, level.registryAccess());
            cache.refillIfDue(level, now);
            assertObservationLoot(h, cache);
            cache.clearContent();
            cache.refillIfDue(level, now);
            var empty = cache.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(empty.getBoolean("filled") && empty.getLong("emptied_at") == now, "Missing empty timestamp");
            cache.refillIfDue(level, now + 12 * week);
            h.assertTrue(empty.equals(cache.saveWithoutMetadata(level.registryAccess())), "Disabled cache changed");

            var legacy = empty.copy();
            legacy.remove("emptied_at");
            cache.loadWithComponents(legacy, level.registryAccess());
            cache.refillIfDue(level, now + 12 * week);
            h.assertTrue(cache.isEmpty() && cache.saveWithoutMetadata(level.registryAccess()).getLong("emptied_at") == now + 12 * week,
                    "Missing legacy timestamp should start at first observed empty time");

            java.nio.file.Files.writeString(file, "regenDaysMultiplier=2\n");
            RuinCaches.loadObservation(server, file);
            cache.loadWithComponents(empty, level.registryAccess());
            cache.refillIfDue(level, now + week);
            h.assertTrue(cache.regenTicks() == 2 * week && empty.equals(cache.saveWithoutMetadata(level.registryAccess())),
                    "Longer delay reset the timestamp or refilled early");
            java.nio.file.Files.writeString(file, "regenDaysMultiplier=1.5\ngeneral.preset=casual\nlootCountMultiplier=10\n");
            RuinCaches.loadObservation(server, file);
            cache.loadWithComponents(empty, level.registryAccess());
            long due = now + 3 * week / 4;
            cache.refillIfDue(level, due - 1);
            h.assertTrue(cache.isEmpty() && cache.regenTicks() == due - now, "Shorter delay refilled early");
            cache.refillIfDue(level, due);
            assertObservationLoot(h, cache);
            var filled = cache.saveWithoutMetadata(level.registryAccess());
            java.nio.file.Files.delete(file);
            RuinCaches.loadObservation(server, file);
            cache.refillIfDue(level, now + 12 * week);
            h.assertTrue(cache.regenTicks() == week && filled.getLong("emptied_at") == -1
                    && filled.equals(cache.saveWithoutMetadata(level.registryAccess())), "Reload replaced unclaimed contents");
        } finally {
            RuinCaches.reloadObservation(server);
            java.nio.file.Files.deleteIfExists(file);
        }
        h.succeed();
    }

    private static final List<String> PATH = List.of("root", "steel", "circuit", "archive", "ruin_observation");

    private static void checkPath(GameTestHelper h, ServerPlayer player, int completed) {
        var manager = h.getLevel().getServer().getAdvancements();
        for (int i = 0; i < PATH.size(); i++) {
            var goal = manager.get(SinguloFabric.id(PATH.get(i)));
            h.assertTrue(goal != null && manager.tree().get(goal) != null, "Missing tree node " + PATH.get(i));
            var parent = goal.value().parent();
            h.assertTrue(i == 0 ? parent.isEmpty() : parent.orElseThrow().equals(SinguloFabric.id(PATH.get(i - 1))),
                    "Wrong parent for " + PATH.get(i));
            h.assertTrue(player.getAdvancements().getOrStartProgress(goal).isDone() == (i < completed),
                    "Wrong progress for " + PATH.get(i) + " at step " + completed);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void observationAdvancementsFollowEventsAndPersist(GameTestHelper h) {
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var id = phase.equals("standard") ? UUID.randomUUID() : UUID.fromString("df07d2f5-1476-4d7a-98bb-85df35ec33bf");
        var level = h.getLevel();
        var server = level.getServer();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(id, "ObservationPath"), false);
        var player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        try {
            player.setGameMode(GameType.SURVIVAL);
            if (phase.equals("reopen")) {
                // Before any new tick, inventory event or cache interaction.
                checkPath(h, player, 5);
                var saved = RuinDiscovery.discovered(player);
                h.assertTrue(saved.size() == 1 && saved.getFirst().ruin().equals("observation_post"),
                        "Discovery lost on reopen");
            } else {
                checkPath(h, player, 0);
                player.tick();
                checkPath(h, player, 1);
                var items = List.of("steel_ingot", "basic_circuit", "archive_terminal");
                for (int i = 0; i < items.size(); i++) {
                    var item = BuiltInRegistries.ITEM.getOptional(SinguloFabric.id(items.get(i))).orElseThrow();
                    player.getInventory().setItem(9 + i, new ItemStack(item));
                    player.inventoryMenu.broadcastChanges();
                    checkPath(h, player, i + 2);
                }

                var relative = new BlockPos(1, 1, 1);
                h.setBlock(relative, RuinCaches.CACHE);
                var pos = h.absolutePos(relative);
                var cache = (RuinCacheBlockEntity) level.getBlockEntity(pos);
                cache.setRuin("observation_post");
                player.teleportTo(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
                player.getInventory().selected = 8;
                var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
                Runnable open = () -> player.gameMode.useItemOn(player, level, player.getMainHandItem(),
                        InteractionHand.MAIN_HAND, hit);
                cache.setSealed(true);
                open.run();
                checkPath(h, player, 4);
                h.assertTrue(player.containerMenu == player.inventoryMenu && RuinDiscovery.discovered(player).isEmpty(),
                        "Sealed cache counted as a discovery");
                cache.setSealed(false);
                open.run();
                checkPath(h, player, 5);
                var expected = List.of(new RuinDiscovery.Discovered("observation_post", pos));
                h.assertTrue(player.containerMenu != player.inventoryMenu && RuinDiscovery.discovered(player).equals(expected),
                        "Opening did not record the exact site");
                player.closeContainer();
                var goal = server.getAdvancements().get(SinguloFabric.id("ruin_observation"));
                var progress = player.getAdvancements().getOrStartProgress(goal);
                var first = progress.getCriterion("done").getObtained();
                open.run();
                h.assertTrue(first.equals(progress.getCriterion("done").getObtained())
                        && RuinDiscovery.discovered(player).equals(expected), "Repeated opening duplicated progress");
                player.closeContainer();
                // Model a pre-port discovery with no advancement, without editing the attachment.
                h.assertTrue(player.getAdvancements().revoke(goal, "done"), "Expected a completed criterion");
                player.tick();
                checkPath(h, player, 4);
                h.assertTrue(RuinDiscovery.discovered(player).equals(expected), "Prior record was overwritten");
                open.run();
                checkPath(h, player, 5);
                h.assertTrue(RuinDiscovery.discovered(player).equals(expected), "Revisit duplicated the old record");
            }
            System.out.println("SINGULO_OBSERVATION_PATH_OK " + phase + " completed=5 discoveries=1");
        } finally {
            player.closeContainer();
            server.getPlayerList().remove(player);
            channel.finishAndReleaseAll();
        }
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
