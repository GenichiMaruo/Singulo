package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import java.util.function.Consumer;

public final class CosmicMuonGameTests implements FabricGameTest {
    // Lighting updates can lag the roof change on a freshly generated test grid.
    private static final int SKY_SETUP_BUDGET = 3_000;
    private static final int BUNDLE_BUDGET = CosmicMuonCollector.MAX_TICKS + CosmicMuonCollector.CHECK_INTERVAL;

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = SKY_SETUP_BUDGET + BUNDLE_BUDGET + 5)
    public void originalMuonCollectorRespondsToAltitudeAndSkyAndRestoresOutput(GameTestHelper h) {
        var world = h.getLevel();
        var origin = h.absolutePos(new BlockPos(1, 0, 1));
        var p = origin.atY(201);
        var half = origin.offset(2,0,0).atY(150);
        var low = origin.offset(4,0,0).atY(100);
        var block = CosmicMuonCollector.BLOCK.defaultBlockState();
        var roof = p.above(2);
        long[] exposedAt = {-1};
        world.setBlockAndUpdate(roof, Blocks.STONE.defaultBlockState());
        h.runAtTickTime(SKY_SETUP_BUDGET, () -> {
            if (exposedAt[0] < 0) h.fail("Muon sky setup timed out after " + h.getTick() + " ticks at " + p
                    + ", roof=" + world.getBlockState(roof) + ", skyLight=" + world.getBrightness(LightLayer.SKY, p.above())
                    + ", midAltitudeSky=" + world.canSeeSky(half.above())
                    + ", entitiesLoaded=" + world.areEntitiesLoaded(ChunkPos.asLong(p))
                    + ", ticking=" + world.isPositionEntityTicking(p));
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(
                world.areEntitiesLoaded(ChunkPos.asLong(p)) && world.isPositionEntityTicking(p)
                        && !world.canSeeSky(p.above()) && world.canSeeSky(half.above()),
                "Waiting for the covered collector site and exposed mid-altitude control"))
          .thenExecute(() -> world.setBlockAndUpdate(p, block))
          .thenIdle(40).thenExecute(() -> {
            double roofRate = CosmicMuonCollector.rateAt(world, p), halfRate = CosmicMuonCollector.rateAt(world, half);
            h.assertTrue(roofRate == 0 && halfRate == 0.5 && CosmicMuonCollector.rateAt(world, low) == 0,
                    "Original roof and altitude rate rules; covered=" + roofRate + ", mid-altitude=" + halfRate);
            var glass = net.minecraft.world.item.Items.GLASS.getDefaultInstance();
            var items = net.minecraft.core.registries.BuiltInRegistries.ITEM;
            var coil = items.get(SinguloFabric.id("superconducting_coil")).getDefaultInstance();
            var frame = items.get(SinguloFabric.id("basic_frame")).getDefaultInstance();
            var plate = items.get(SinguloFabric.id("steel_plate")).getDefaultInstance();
            var input = net.minecraft.world.item.crafting.CraftingInput.of(3, 3,
                    java.util.List.of(glass, coil, glass, glass, frame, glass, plate, net.minecraft.world.item.ItemStack.EMPTY, plate));
            var recipe = world.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, input, world);
            h.assertTrue(recipe.isPresent() && recipe.get().value().assemble(input, world.registryAccess()).is(CosmicMuonCollector.BLOCK.asItem()),
                    "The original crafting layout must produce the collector in the normal recipe manager");
            var collector = (CosmicMuonCollector) world.getBlockEntity(p);
            h.assertTrue(!world.getBlockState(p).getValue(CosmicMuonCollector.LIT)
                && collector.saveWithoutMetadata(world.registryAccess()).getDouble("progress") == 0, "Covered collector must not tick");
            var viewer = h.makeMockPlayer(GameType.SURVIVAL);
            var display = collector.createMenu(1, viewer.getInventory(), viewer);
            h.assertTrue(CosmicMuonMenu.WIDTH == 212 && CosmicMuonMenu.HEIGHT == 206 && display.slots.size() == 37
                            && display.getSlot(0).x == 156 && display.getSlot(0).y == 60
                            && !display.getSlot(0).mayPlace(glass)
                            && display.getSlot(1).x == 26 && display.getSlot(1).y == 124
                            && display.getSlot(28).x == 26 && display.getSlot(28).y == 182,
                    "Original RC2 collector output, inventory and hotbar layout");
            h.assertTrue(!display.sky() && display.rate() == 0 && display.altitude() == 201 && display.progress() == 0,
                    "Covered collector header must warn about sky access");
            world.setBlockAndUpdate(roof, Blocks.AIR.defaultBlockState());
        }).thenWaitUntil(() -> h.assertTrue(world.canSeeSky(p.above()), "Waiting for full sky light after roof removal"))
          .thenExecute(() -> {
            h.assertTrue(CosmicMuonCollector.rateAt(world, p) == 1.0, "Exposed collector must run at full rate");
            exposedAt[0] = h.getTick();
            com.mojang.logging.LogUtils.getLogger().info("Fabric muon fixture ready at tick {}", exposedAt[0]);
            // Keep the production deadline relative to exposure, even when setup finishes early.
            h.runAfterDelay(BUNDLE_BUDGET + 1, () -> h.fail("First bundle missing after "
                    + (h.getTick() - exposedAt[0]) + " exposed ticks at " + p
                    + ", skyLight=" + world.getBrightness(LightLayer.SKY, p.above())));
        })
          .thenIdle(600).thenExecute(() -> {
            var collector = (CosmicMuonCollector) world.getBlockEntity(p);
            var viewer = h.makeMockPlayer(GameType.SURVIVAL);
            var display = collector.createMenu(2, viewer.getInventory(), viewer);
            var state = collector.saveWithoutMetadata(world.registryAccess());
            h.assertTrue(display.sky() && display.rate() == 100 && display.altitude() == 201
                            && display.progress() == Math.round(state.getDouble("progress") * 100),
                    "Visible-sky collector stats and progress arrow must follow synchronized values");
            h.assertTrue(world.getBlockState(p).getValue(CosmicMuonCollector.LIT)
                    && collector.isEmpty() && Math.abs(state.getDouble("progress") - 0.5) < 0.05,
                    "Original collection rate before first bundle; progress=" + state.getDouble("progress")
                            + ", rate=" + CosmicMuonCollector.rateAt(world, p)
                            + ", output=" + collector.getItem(0));
            world.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
            world.setBlockAndUpdate(p, block);
            world.getBlockEntity(p).loadWithComponents(state, world.registryAccess());
            h.assertTrue(world.getBlockEntity(p).saveWithoutMetadata(world.registryAccess()).getDouble("progress")
                    == state.getDouble("progress"), "Collector must restore the exact saved progress");
        }).thenWaitUntil(() -> {
            var collector = (CosmicMuonCollector) world.getBlockEntity(p);
            h.assertTrue(collector.getItem(0).is(CosmicMuonCollector.BUNDLE) && collector.getItem(0).getCount() == 1,
                    "First bundle should use restored progress");
        }).thenExecute(() -> {
            var collector = (CosmicMuonCollector) world.getBlockEntity(p);
            var variant = ItemVariant.of(CosmicMuonCollector.BUNDLE);
            var storage = ItemStorage.SIDED.find(world, p, Direction.DOWN);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(storage != null && storage.insert(variant, 1, tx) == 0
                        && storage.extract(variant, 1, tx) == 1, "Automation is extract-only");
                tx.commit();
            }
            h.assertTrue(collector.isEmpty(), "Extraction didn't remove the output");
            world.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
        }).thenSucceed();
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 3500)
    public void collectedMuonsProduceFiniteCatalystWithOnlyNitrogen(GameTestHelper h) {
        var p = h.absolutePos(new BlockPos(2, 1, 2)).atY(201);
        collectCatalyst(h, p, muon -> assembleWithCollectedCatalyst(h, p.east(2), muon,
                (PortCatalystItem) muon.getItem()));
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 700)
    public void spentMuonCasingsReturnBundlesToTheCatalystLine(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(pos, SinguloFabric.CATALYTIC_REACTOR.defaultBlockState());
        var first = (ProcessingMachine) level.getBlockEntity(pos);
        var current = new java.util.concurrent.atomic.AtomicReference<>(first);
        var items = net.minecraft.core.registries.BuiltInRegistries.ITEM;
        var catalyst = (PortCatalystItem) items.get(SinguloFabric.id("muon_catalyst"));
        var spent = ItemVariant.of(catalyst.spend(new ItemStack(catalyst), 24_000));
        var port = ItemStorage.SIDED.find(level, pos, Direction.UP);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(port.insert(spent, 3, tx) == 3 && first.energy().insert(200, tx) == 200, "Recycling inlet");
            tx.commit();
        }
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        first.inventory().setItem(1, new ItemStack(catalyst));
        long[] paid = {200};
        h.onEachTick(() -> {
            var m = current.get();
            if (m.energy().getAmount() != 0 || !m.inventory().getItem(5).isEmpty()) return;
            try (var tx = Transaction.openOuter()) {
                paid[0] += m.energy().insert(200, tx);
                tx.commit();
            }
        });
        h.startSequence().thenIdle(4).thenExecute(() -> {
            h.assertTrue(first.progress() == 0 && first.energy().getAmount() == 200
                    && first.inventory().removeItem(1, 1).is(catalyst), "Active catalyst counted as spent");
            first.inventory().setItem(5, new ItemStack(CosmicMuonCollector.BUNDLE, 63));
            var menu = first.createMenu(1, player.getInventory(), player);
            player.getInventory().setItem(9, spent.toStack());
            menu.clicked(menu.slots.size() - 36, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(player.getInventory().getItem(9).isEmpty(), "Fourth casing rejected by reactor menu");
        }).thenIdle(4).thenExecute(() -> {
            h.assertTrue(first.energy().getAmount() == 200 && first.inventory().getItem(0).getCount() == 4
                    && first.inventory().removeItem(5, 63).getCount() == 63, "Partial output space charged");
        }).thenWaitUntil(() -> h.assertTrue(first.progress() >= 100, "Dry recycling did not start"))
        .thenExecute(() -> {
            var saved = first.saveWithoutMetadata(level.registryAccess());
            level.removeBlockEntity(pos);
            var m = new ProcessingMachine(pos, level.getBlockState(pos));
            level.setBlockEntity(m);
            m.loadWithComponents(saved, level.registryAccess());
            h.assertTrue(m.progress() == first.progress() && m.inventory().getItem(0).getCount() == 4, "Reload lost work");
            current.set(m);
        }).thenWaitUntil(() -> h.assertTrue(current.get().inventory().getItem(5).is(CosmicMuonCollector.BUNDLE), "No bundles"))
        .thenExecute(() -> {
            var m = current.get();
            var inv = m.inventory();
            var menu = m.createMenu(2, player.getInventory(), player);
            menu.clicked(5, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(player.getInventory().countItem(CosmicMuonCollector.BUNDLE) == 2 && inv.isEmpty()
                    && paid[0] - m.energy().getAmount() == 40000, "Expected two bundles for four shells and 40000 FE");
            var bundleSlot = menu.slots.stream().filter(slot -> slot.getItem().is(CosmicMuonCollector.BUNDLE))
                    .findFirst().orElseThrow();
            menu.clicked(bundleSlot.index, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(player.getInventory().countItem(CosmicMuonCollector.BUNDLE) == 0
                    && inv.getItem(0).getCount() == 2, "Could not return recycled bundles to the reactor");
            inv.setItem(1, new ItemStack(items.get(SinguloFabric.id("ceramic_substrate"))));
            inv.setItem(2, new ItemStack(Items.COPPER_INGOT, 2));
            inv.setItem(3, new ItemStack(Items.REDSTONE));
            inv.setItem(4, new ItemStack(items.get(SinguloFabric.id("data_card_observation_log"))));
        }).thenIdle(4).thenExecute(() -> {
            h.assertTrue(current.get().progress() == 0 && current.get().inventory().getItem(0).getCount() == 2,
                    "Recycled bundles bypassed nitrogen");
            var tank = net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.SIDED.find(level, pos, Direction.NORTH);
            var nitrogen = net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(SinguloFabric.NITROGEN);
            long dose = net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants.BUCKET / 50;
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(tank.insert(nitrogen, dose, tx) == dose, "Nitrogen inlet");
                tx.commit();
            }
        }).thenWaitUntil(() -> h.assertTrue(current.get().inventory().getItem(5).is(catalyst), "Missing new catalyst"))
        .thenExecute(() -> {
            var m = current.get();
            var result = m.inventory().removeItem(5, 64);
            h.assertTrue(result.getCount() == 1 && catalyst.data(result).remaining() == 24000 && m.inventory().isEmpty()
                    && m.nitrogenAmount() == 0 && paid[0] - m.energy().getAmount() == 120000, "Catalyst line balance");
        }).thenSucceed();
    }

    /** Supply the actual reactor product, never a default catalyst stack. */
    public static void collectCatalyst(GameTestHelper h, BlockPos p, Consumer<ItemStack> onReady) {
        var level = h.getLevel();
        var r = p.east();
        level.setBlockAndUpdate(p, CosmicMuonCollector.BLOCK.defaultBlockState());
        level.setBlockAndUpdate(r, SinguloFabric.CATALYTIC_REACTOR.defaultBlockState());
        var machine = (ProcessingMachine) level.getBlockEntity(r);
        var inv = machine.inventory();
        var registry = net.minecraft.core.registries.BuiltInRegistries.ITEM;
        var catalyst = (PortCatalystItem) registry.get(SinguloFabric.id("muon_catalyst"));
        var water = net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(net.minecraft.world.level.material.Fluids.WATER);
        var nitrogen = net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(SinguloFabric.NITROGEN);
        var fluids = net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.SIDED.find(level, r, Direction.NORTH);
        long mb = net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants.BUCKET / 1_000;
        h.assertTrue(fluids != null, "Reactor has no sided fluid input");
        long[] paid = {0};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(
                ((CosmicMuonCollector) level.getBlockEntity(p)).getItem(0).getCount() >= 2, "Await two world-generated bundles"))
            .thenExecute(() -> {
                inv.setItem(0, ((CosmicMuonCollector) level.getBlockEntity(p)).removeItem(0, 2));
                inv.setItem(1, registry.get(SinguloFabric.id("ceramic_substrate")).getDefaultInstance());
                inv.setItem(2, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COPPER_INGOT, 2));
                inv.setItem(3, net.minecraft.world.item.Items.REDSTONE.getDefaultInstance());
                inv.setItem(4, registry.get(SinguloFabric.id("data_card_observation_log")).getDefaultInstance());
                try (var tx = Transaction.openOuter()) {
                    h.assertTrue(fluids.insert(water, 25 * mb, tx) == 25 * mb, "Water inlet missing");
                    paid[0] += machine.energy().insert(200, tx);
                    tx.commit();
                }
            }).thenIdle(12).thenExecute(() -> {
                h.assertTrue(machine.energy().getAmount() == 200 && inv.getItem(0).getCount() == 2
                        && inv.getItem(5).isEmpty(), "Water must not substitute for nitrogen");
                try (var tx = Transaction.openOuter()) {
                    h.assertTrue(fluids.insert(nitrogen, 25 * mb, tx) == 25 * mb, "Nitrogen inlet missing");
                    tx.commit();
                }
                h.onEachTick(() -> {
                    if (!inv.getItem(5).isEmpty() || machine.energy().getAmount() != 0) return;
                    try (var tx = Transaction.openOuter()) {
                        paid[0] += machine.energy().insert(200, tx);
                        tx.commit();
                    }
                });
            }).thenWaitUntil(() -> h.assertTrue(inv.getItem(5).is(catalyst), "Await original catalyst"))
            .thenExecute(() -> {
                h.assertTrue(inv.getItem(5).getCount() == 1 && catalyst.data(inv.getItem(5)).remaining() == 24_000,
                        "Original catalyst must have exactly 24,000 uses");
                for (int i = 0; i < 5; i++) h.assertTrue(inv.getItem(i).isEmpty(), "Ingredient not consumed: " + i);
                var state = machine.saveWithoutMetadata(level.registryAccess());
                h.assertTrue(state.getLong("water_droplets") == 25 * mb && state.getLong("nitrogen_droplets") == 5 * mb
                        && paid[0] - machine.energy().getAmount() == 80_000,
                        "Exact nitrogen/FE charges, with independent unchanged water");
                onReady.accept(inv.removeItem(5, 1));
            });
    }

    static void loadCoolerBoard(GameTestHelper h, ProcessingMachine machine, ItemStack core, ItemStack muon, ItemStack coil) {
        var recipe = BlueprintBoardGameTests.recipe(h, "laser_cooler");
        var catalyst = (PortCatalystItem) BlueprintBoardGameTests.item("muon_catalyst").getItem();
        h.assertTrue(EntanglementSynthesizer.matches(core, "sentinel_core", 1)
                        && EntanglementSynthesizer.matches(coil, "superconducting_coil", 1)
                        && muon.is(catalyst) && muon.getCount() == 1 && catalyst.data(muon).remaining() == 24_000
                        && recipe.stage() == 3 && recipe.time() == 240 && recipe.energy() == 2_000
                        && recipe.shape().equals(java.util.List.of(" E E ", " BFB ", " DAD ", " ECE ", "     ")),
                "Wrong RC1 Laser Cooler parts, catalyst, layout or cost");
        BlueprintBoardGameTests.arrange(machine, recipe, symbol -> switch (symbol) {
            case 'A' -> BlueprintBoardGameTests.item("basic_frame");
            case 'B' -> new ItemStack(Items.DIAMOND);
            case 'C' -> coil;
            case 'D' -> BlueprintBoardGameTests.item("ceramic_substrate");
            case 'E' -> new ItemStack(Items.GLOWSTONE_DUST);
            case 'F' -> core;
            default -> throw new IllegalArgumentException("Unexpected Laser Cooler board symbol");
        });
        machine.inventory().setItem(ProcessingStation.PRECISION_ASSEMBLER.catalystSlot(), muon);
    }

    public static void assembleFirstLaserCooler(GameTestHelper h, BlockPos pos, ItemStack core, ItemStack muon) {
        var level = h.getLevel();
        var station = ProcessingStation.PRECISION_ASSEMBLER;
        level.setBlockAndUpdate(pos, SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState());
        var machine = (ProcessingMachine) level.getBlockEntity(pos);
        loadCoolerBoard(h, machine, core, muon, BlueprintBoardGameTests.item("superconducting_coil"));
        var inv = machine.inventory();
        var catalyst = (PortCatalystItem) muon.getItem();
        var cooler = BlueprintBoardGameTests.item("laser_cooler").getItem();
        inv.setItem(station.capacitySlot(), new ItemStack(SinguloFabric.CAPACITY_UPGRADE_1));
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(machine.energy().insert(480_000, tx) == 480_000, "Exact Laser Cooler budget did not fit");
            tx.commit();
        }
        h.startSequence().thenWaitUntil(() -> h.assertTrue(inv.getItem(station.outputSlot()).is(cooler),
                "The original board did not turn the looted core into a Laser Cooler"))
                .thenExecute(() -> h.assertTrue(machine.energy().getAmount() == 0
                        && inv.getItem(station.catalystSlot()).isEmpty()
                        && inv.getItem(station.spentSlot()).is(catalyst.spent)
                        && inv.getItem(station.spentSlot()).getCount() == 1
                        && inv.getItem(station.outputSlot()).getCount() == 1
                        && java.util.stream.IntStream.range(0, station.outputSlot()).allMatch(i -> inv.getItem(i).isEmpty()),
                        "The original craft must consume inputs, 480,000 FE and the full catalyst just once"))
                .thenSucceed();
    }

    private static void assembleWithCollectedCatalyst(GameTestHelper h, BlockPos pos,
            net.minecraft.world.item.ItemStack muon, PortCatalystItem catalyst) {
        var level = h.getLevel();
        var id = "entanglement_synthesizer";
        level.setBlockAndUpdate(pos, SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState());
        var machine = (ProcessingMachine) level.getBlockEntity(pos);
        var inv = machine.inventory();
        var station = ProcessingStation.PRECISION_ASSEMBLER;
        var recipe = (ProcessingMachineRecipe) level.getRecipeManager()
                .byKey(SinguloFabric.id("precision_assembler/" + id)).orElseThrow().value();
        var registry = net.minecraft.core.registries.BuiltInRegistries.ITEM;
        var parts = java.util.Map.of(
                'A', registry.get(SinguloFabric.id("basic_frame")),
                'B', registry.get(SinguloFabric.id("superconducting_coil")),
                'C', registry.get(SinguloFabric.id("ceramic_substrate")),
                'D', net.minecraft.world.item.Items.DIAMOND,
                'E', net.minecraft.world.item.Items.GLASS);
        for (int cell = 0; cell < station.outputSlot(); cell++) {
            int square = ProcessingStation.assemblySquare(cell);
            char symbol = recipe.shape().get(square / 5).charAt(square % 5);
            if (symbol != ' ') inv.setItem(cell, parts.get(symbol).getDefaultInstance());
        }
        h.assertTrue(muon.is(catalyst) && recipe.time() == 200 && recipe.energy() == 2_000,
                "Assembly must use the specific reactor product and original costs");
        inv.setItem(station.catalystSlot(), muon);
        inv.setItem(station.capacitySlot(), new ItemStack(SinguloFabric.CAPACITY_UPGRADE_1));
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(machine.energy().insert(400_000, tx) == 400_000, "Exact assembly budget did not fit");
            tx.commit();
        }
        h.startSequence().thenWaitUntil(() -> h.assertTrue(
                EntanglementSynthesizer.matches(inv.getItem(station.outputSlot()), id, 1),
                "Original assembler did not use the collected catalyst"))
                .thenExecute(() -> h.assertTrue(machine.energy().getAmount() == 0
                        && inv.getItem(station.catalystSlot()).isEmpty()
                        && inv.getItem(station.spentSlot()).is(catalyst.spent)
                        && inv.getItem(station.spentSlot()).getCount() == 1
                        && java.util.stream.IntStream.range(0, station.outputSlot()).allMatch(i -> inv.getItem(i).isEmpty()),
                        "Assembly must spend the whole catalyst exactly once and return one shell"))
                .thenSucceed();
    }
}
