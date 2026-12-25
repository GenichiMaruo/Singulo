package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import team.reborn.energy.api.EnergyStorage;

public final class DeepSeaCollectorGameTests implements FabricGameTest {
    @GameTest(template = "singulo:deep_sea_column", timeoutTicks = 1550)
    public void originalDeepSeaAssemblyMakesPressureCrystal(GameTestHelper h) {
        var level = h.getLevel();
        var site = h.absolutePos(new BlockPos(7, 2, 6));
        var kind = VoidCollector.Kind.DEEP_SEA;
        assembleAndCollect(h, new BlockPos(2, 2, 1), site).thenExecute(() -> {
            var storage = ItemStorage.SIDED.find(level, site, Direction.DOWN);
            h.assertTrue(storage != null && !storage.supportsInsertion(), "Original collector must be output-only");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(storage.extract(ItemVariant.of(kind.product), 2, tx) == 1,
                        "Exactly one produced crystal should be extractable");
                tx.commit();
            }
            h.assertTrue(((VoidCollector) level.getBlockEntity(site)).isEmpty(), "Extraction duplicated the first crystal");
        }).thenSucceed();
    }

    private static GameTestSequence assembleAndCollect(GameTestHelper h, BlockPos at, BlockPos site) {
        return assembleAndCollect(h, at, site, h.startSequence());
    }

    private static GameTestSequence assembleAndCollect(GameTestHelper h, BlockPos at, BlockPos site, GameTestSequence seq) {
        var level = h.getLevel();
        h.setBlock(at, SinguloFabric.PRECISION_ASSEMBLER);
        ProcessingMachine board = h.getBlockEntity(at);
        var kind = VoidCollector.Kind.DEEP_SEA;
        var id = SinguloFabric.id("deep_sea_collector");
        var recipe = (ProcessingMachineRecipe) level.getRecipeManager().byKey(
                SinguloFabric.id("precision_assembler/deep_sea_collector")).orElseThrow().value();
        h.assertTrue(BuiltInRegistries.BLOCK.get(id) == kind.block
                        && BuiltInRegistries.BLOCK_ENTITY_TYPE.get(id) == kind.type
                        && BuiltInRegistries.ITEM.get(SinguloFabric.id("pressure_crystal")) == kind.product
                        && recipe.stage() == 3 && recipe.time() == 200 && recipe.energy() == 2_000,
                "Missing production machine, output or original board cost");
        var slots = board.inventory();
        var station = ProcessingStation.PRECISION_ASSEMBLER;
        // Canonical five-row pattern, independently spelled out to catch data drift.
        String cells = "  D  " + " EBE " + "BCACB" + " BBB " + "     ";
        h.assertTrue(String.join("", recipe.shape()).equals(cells), "Original board shape changed");
        for (int i = 0; i < 21; i++) {
            ItemStack ingredient = switch (cells.charAt(ProcessingStation.assemblySquare(i))) {
                case 'A' -> item("basic_frame");
                case 'B' -> item("steel_plate");
                case 'C' -> new ItemStack(Items.PISTON);
                case 'D' -> new ItemStack(Items.DIAMOND);
                case 'E' -> new ItemStack(Items.GLASS);
                default -> ItemStack.EMPTY;
            };
            slots.setItem(i, ingredient);
        }
        ItemStack muon = item("muon_catalyst");
        var catalyst = (PortCatalystItem) muon.getItem();
        slots.setItem(station.capacitySlot(), new ItemStack(SinguloFabric.CAPACITY_UPGRADE_1));
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(board.energy().insert(400_000, tx) == 400_000, "Original work budget did not fit");
            tx.commit();
        }

        long[] firstSample = new long[1];
        return seq.thenIdle(4).thenExecute(() -> {
            h.assertTrue(board.progress() == 0 && board.energy().getAmount() == 400_000,
                    "Board started without the required Muon Catalyst");
            slots.setItem(station.catalystSlot(), muon);
        }).thenWaitUntil(() -> h.assertTrue(slots.getItem(station.outputSlot()).is(kind.block.asItem()),
                "Original board did not assemble the production collector")).thenExecute(() -> {
            var produced = slots.removeItem(station.outputSlot(), 1);
            h.assertTrue(board.energy().getAmount() == 0 && slots.getItem(station.catalystSlot()).isEmpty()
                            && slots.getItem(station.spentSlot()).is(catalyst.spent)
                            && slots.getItem(station.spentSlot()).getCount() == 1
                            && slots.getItem(station.outputSlot()).isEmpty()
                            && slots.getItem(station.capacitySlot()).is(SinguloFabric.CAPACITY_UPGRADE_1)
                            && java.util.stream.IntStream.range(0, 21).allMatch(i -> slots.getItem(i).isEmpty()),
                    "RC1 400,000 FE and 24,000 catalyst uses were not charged exactly");
            var player = h.makeMockServerPlayerInLevel();
            player.setGameMode(GameType.SURVIVAL);
            player.setPos(site.getX() + 0.5, site.getY(), site.getZ() - 1.5);
            player.setItemInHand(InteractionHand.MAIN_HAND, produced);
            level.setBlockAndUpdate(site.below(), Blocks.STONE.defaultBlockState());
            var hit = new BlockHitResult(Vec3.atBottomCenterOf(site), Direction.UP, site.below(), false);
            h.assertTrue(((BlockItem) produced.getItem()).place(
                            new BlockPlaceContext(player, InteractionHand.MAIN_HAND, produced, hit)).consumesAction()
                            && produced.isEmpty() && level.getBlockState(site).is(kind.block)
                            && level.getBlockEntity(site).getType() == kind.type,
                    "The assembled item did not place its original block entity");
            h.assertTrue(EnergyStorage.SIDED.find(level, site, Direction.UP) == null,
                    "Passive collector must not accept power");
            tank(h, site);
            for (int y = 1; y <= 15; y++) water(h, site.above(y));
            h.assertTrue(VoidCollector.waterDepth(level, site) == 15 && kind.rate(level, site) == 0,
                    "A 15-block column must not start the collector");
        }).thenIdle(25).thenExecute(() -> {
            var collector = (VoidCollector) level.getBlockEntity(site);
            h.assertTrue(collector.isEmpty() && !level.getBlockState(site).getValue(VoidCollector.LIT)
                            && collector.saveWithoutMetadata(level.registryAccess()).getDouble("progress") == 0,
                    "Shallow water paid progress or switched on the active appearance");
            water(h, site.above(16));
            h.assertTrue(kind.rate(level, site) == 16.0 / 48, "The original threshold is exactly sixteen blocks");
            for (int y = 17; y <= 49; y++) water(h, site.above(y));
            h.assertTrue(VoidCollector.waterDepth(level, site) == 48 && kind.rate(level, site) == 1,
                    "Deep water must cap the collection rate at 48 blocks");
        }).thenWaitUntil(() -> h.assertTrue(level.getBlockState(site).getValue(VoidCollector.LIT),
                "Collector never started")).thenExecute(() -> {
            // The first sample is position-staggered. Measure the next 59 intervals from it.
            firstSample[0] = level.getGameTime();
            h.assertTrue(Math.abs(progress(h, site) - 1.0 / 60) < 1e-9, "Wrong first depth sample");
        }).thenIdle(585).thenExecute(() -> {
            double half = progress(h, site);
            h.assertTrue(Math.abs(half - 0.5) < 1e-9 && reload(h, site).isEmpty() && progress(h, site) == half,
                    "Half-earned pressure did not survive reload");
        }).thenWaitUntil(() -> {
            var collector = (VoidCollector) level.getBlockEntity(site);
            h.assertTrue(level.getBlockState(site).getValue(VoidCollector.LIT) && collector.getItem(0).is(kind.product),
                    "A full water column did not produce actual Pressure Crystal");
        }).thenExecute(() -> {
            h.assertTrue(level.getGameTime() - firstSample[0] == 59 * 20 && Math.abs(progress(h, site)) < 1e-9,
                    "Expected exactly one crystal on the sixtieth sample");
            var output = reload(h, site).getItem(0);
            h.assertTrue(output.is(kind.product) && output.getCount() == 1, "Lost collected crystal on reload");
            System.out.println("SINGULO_PRESSURE_CRYSTAL_OK shallow=15 threshold=16 capped=48 samples=60 saved=30 output=1");
        });
    }

    // The collector itself stays in the encounter's persistent chunk. Stop the column after
    // 90 samples so neither server shutdown nor chunk loading can add another sample.
    public static void pauseForRestart(GameTestHelper h, GameTestSequence seq, BlockPos site) {
        var world = h.getLevel();
        assembleAndCollect(h, new BlockPos(34, 2, 26), site, seq).thenIdle(30 * 20 + 5).thenExecute(() -> {
            h.assertTrue(Math.abs(progress(h, site) - 0.5) < 1e-9, "Second crystal half sample");
            world.setBlockAndUpdate(site.above(16), Blocks.GLASS.defaultBlockState());
        }).thenIdle(25).thenExecute(() -> checkPaused(h, site));
    }

    private static void checkPaused(GameTestHelper h, BlockPos site) {
        var world = h.getLevel();
        var output = ((VoidCollector) world.getBlockEntity(site)).getItem(0);
        h.assertTrue(VoidCollector.waterDepth(world, site) == 15 && !world.getBlockState(site).getValue(VoidCollector.LIT)
                && output.is(VoidCollector.Kind.DEEP_SEA.product) && output.getCount() == 1
                && Math.abs(progress(h, site) - 0.5) < 1e-9, "Lost or advanced interrupted pressure collection");
    }

    static SimpleContainer resumeForShell(GameTestHelper h, GameTestSequence seq, BlockPos site) {
        var world = h.getLevel();
        var bag = new SimpleContainer(1);
        var crystal = ItemVariant.of(VoidCollector.Kind.DEEP_SEA.product);
        long[] start = new long[1];
        seq.thenExecute(() -> {
            checkPaused(h, site);
            water(h, site.above(16));
            h.assertTrue(VoidCollector.waterDepth(world, site) == 48, "Column not restored");
        }).thenWaitUntil(() -> h.assertTrue(world.getBlockState(site).getValue(VoidCollector.LIT), "No pressure"))
        .thenExecute(() -> start[0] = world.getGameTime())
        .thenWaitUntil(() -> h.assertTrue(((VoidCollector) world.getBlockEntity(site)).getItem(0).getCount() == 2,
                "Missing second renewable crystal")).thenExecute(() -> {
            h.assertTrue(world.getGameTime() - start[0] == 29 * 20 && Math.abs(progress(h, site)) < 1e-9,
                    "Expected exactly 30 remaining samples");
            world.setBlockAndUpdate(site.above(16), Blocks.GLASS.defaultBlockState());
            var source = ItemStorage.SIDED.find(world, site, Direction.DOWN);
            var sink = InventoryStorage.of(bag, null);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(StorageUtil.move(source, sink, crystal::equals, 3, tx) == 2, "Collector rollback probe");
            }
            h.assertTrue(bag.isEmpty() && StorageUtil.move(source, sink, crystal::equals, 3, null) == 2
                    && reload(h, site).isEmpty()
                    && StorageUtil.move(ItemStorage.SIDED.find(world, site, Direction.DOWN), sink, crystal::equals, 1, null) == 0,
                    "Lost or duplicated renewable crystals");
        });
        return bag;
    }

    private static VoidCollector reload(GameTestHelper h, BlockPos pos) {
        var level = h.getLevel();
        var saved = level.getBlockEntity(pos).saveWithoutMetadata(level.registryAccess());
        level.removeBlockEntity(pos);
        var next = (VoidCollector) VoidCollector.Kind.DEEP_SEA.block.newBlockEntity(pos, level.getBlockState(pos));
        level.setBlockEntity(next);
        next.loadWithComponents(saved, level.registryAccess());
        return next;
    }

    private static double progress(GameTestHelper h, BlockPos pos) {
        var level = h.getLevel();
        return level.getBlockEntity(pos).saveWithoutMetadata(level.registryAccess()).getDouble("progress");
    }

    private static void tank(GameTestHelper h, BlockPos site) {
        for (int y = 1; y <= 49; y++) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                h.getLevel().setBlock(site.above(y).relative(side), Blocks.GLASS.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    // This separate saturation fixture preloads only the occupied output slot. The additional
    // crystal has to accrue all sixty samples before we interrupt the column and free the slot.
    @GameTest(template = "singulo:deep_sea_column", timeoutTicks = 1320)
    public void deepSeaSettlesBlockedCrystalAfterPressureLoss(GameTestHelper h) {
        var level = h.getLevel();
        var site = h.absolutePos(new BlockPos(7, 2, 6));
        var kind = VoidCollector.Kind.DEEP_SEA;
        level.setBlockAndUpdate(site, kind.block.defaultBlockState());
        var collector = (VoidCollector) level.getBlockEntity(site);
        collector.setItem(0, new ItemStack(kind.product, 64));
        tank(h, site);
        for (int y = 1; y <= 49; y++) water(h, site.above(y));
        h.startSequence().thenIdle(1_160).thenExecute(() -> {
            h.assertTrue(progress(h, site) > 0.93 && progress(h, site) < 1
                    && collector.getItem(0).getCount() == 64, "Full output skipped or lost partial work");
        }).thenWaitUntil(() -> h.assertTrue(progress(h, site) == 1, "Full collector did not retain completed work"))
                .thenExecute(() -> {
            level.setBlockAndUpdate(site.above(16), Blocks.GLASS.defaultBlockState());
            h.assertTrue(VoidCollector.waterDepth(level, site) == 15, "Water above a gap counted");
        }).thenIdle(25).thenExecute(() -> {
            h.assertTrue(!level.getBlockState(site).getValue(VoidCollector.LIT) && progress(h, site) == 1,
                    "Pressure loss discarded the completed unit");
            var out = ItemStorage.SIDED.find(level, site, Direction.DOWN);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(out.extract(ItemVariant.of(kind.product), 65, tx) == 64, "Full buffer did not empty");
                tx.commit();
            }
            h.assertTrue(reload(h, site).isEmpty() && progress(h, site) == 1, "Pending unit did not survive reload");
        }).thenIdle(25).thenExecute(() -> {
            var stored = reload(h, site).getItem(0);
            h.assertTrue(stored.is(kind.product) && stored.getCount() == 1 && progress(h, site) == 0
                    && !level.getBlockState(site).getValue(VoidCollector.LIT), "Expected one completed unit while idle");
        }).thenIdle(25).thenExecute(() -> {
            var collectorNow = (VoidCollector) level.getBlockEntity(site);
            h.assertTrue(collectorNow.getItem(0).getCount() == 1 && progress(h, site) == 0,
                    "Shallow collector duplicated settled work");
            System.out.println("SINGULO_PRESSURE_BLOCKED_OK buffered=64 pending=1 depth=15 settled=1 repeat=0");
        }).thenSucceed();
    }

    static BlockPos collectForAssembly(GameTestHelper h, SimpleContainer stock) {
        var level = h.getLevel();
        var site = h.absolutePos(new BlockPos(29, 2, 25));
        var crystal = ItemVariant.of(VoidCollector.Kind.DEEP_SEA.product);
        assembleAndCollect(h, new BlockPos(25, 2, 25), site).thenWaitUntil(() -> h.assertTrue(
                ((VoidCollector) level.getBlockEntity(site)).getItem(0).getCount() == 2,
                "Second anvil crystal missing")).thenExecute(() -> {
            var source = ItemStorage.SIDED.find(level, site, Direction.DOWN);
            h.assertTrue(StorageUtil.move(source, InventoryStorage.of(stock, null), crystal::equals, 3, null) == 2
                    && reload(h, site).isEmpty(), "Lost or replayed anvil crystals");
        }).thenWaitUntil(() -> h.assertTrue(((VoidCollector) level.getBlockEntity(site)).getItem(0).getCount() == 1,
                "Missing third crystal")).thenExecute(() ->
                level.setBlockAndUpdate(site.above(16), Blocks.GLASS.defaultBlockState()));
        return site;
    }

    static void feedFurnace(GameTestHelper h, BlockPos furnace, BlockPos site) {
        var level = h.getLevel();
        var crystal = ItemVariant.of(VoidCollector.Kind.DEEP_SEA.product);
        var machine = (DegenerateCompactor) level.getBlockEntity(furnace);
        h.assertTrue(machine.slots.countItem(BuiltInRegistries.ITEM.get(SinguloFabric.id("compressed_block_2"))) == 6
                && machine.slots.countItem(VoidCollector.Kind.DEEP_SEA.product) == 0 && machine.paid() == 0
                && machine.slots.getItem(4).isEmpty()
                && EnergyStorage.SIDED.find(level, furnace, Direction.UP).getAmount() == 4_000_000,
                "Furnace consumed power or started without the collected crystal");
        var source = ItemStorage.SIDED.find(level, site, Direction.DOWN);
        var inlet = ItemStorage.SIDED.find(level, furnace, Direction.UP);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(!source.supportsInsertion() && source.insert(crystal, 1, tx) == 0
                    && StorageUtil.move(source, inlet, crystal::equals, 2, tx) == 1, "Crystal transfer probe");
        }
        h.assertTrue(machine.slots.countItem(VoidCollector.Kind.DEEP_SEA.product) == 0
                && StorageUtil.move(source, inlet, crystal::equals, 2, null) == 1
                && machine.slots.countItem(VoidCollector.Kind.DEEP_SEA.product) == 1
                && reload(h, site).isEmpty(), "Aborted or committed crystal transfer lost material");
        var current = ItemStorage.SIDED.find(level, site, Direction.DOWN);
        h.assertTrue(StorageUtil.move(source, inlet, crystal::equals, 1, null) == 0
                && StorageUtil.move(current, inlet, crystal::equals, 1, null) == 0, "Replayed crystal after reload");
        System.out.println("SINGULO_PRESSURE_TRANSFER_OK boardFE=400000 uses=24000 collectFE=0 harvested=3 anvil=2 lv2=6 moved=1 repeat=0");
    }

    private static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id)));
    }

    private static void water(GameTestHelper h, BlockPos at) {
        h.getLevel().setBlock(at, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
    }
}
