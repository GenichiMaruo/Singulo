package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class DeepSeaCollectorGameTests implements FabricGameTest {
    @GameTest(template = "singulo:deep_sea_column", timeoutTicks = 1550)
    public void originalDeepSeaAssemblyMakesPressureCrystal(GameTestHelper h) {
        var level = h.getLevel();
        var at = new BlockPos(2, 2, 1);
        var site = h.absolutePos(new BlockPos(7, 2, 6));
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

        h.startSequence().thenIdle(4).thenExecute(() -> {
            h.assertTrue(board.progress() == 0 && board.energy().getAmount() == 400_000,
                    "Board started without the required Muon Catalyst");
            slots.setItem(station.catalystSlot(), muon);
        }).thenWaitUntil(() -> h.assertTrue(slots.getItem(station.outputSlot()).is(kind.block.asItem()),
                "Original board did not assemble the production collector")).thenExecute(() -> {
            var produced = slots.removeItem(station.outputSlot(), 1);
            h.assertTrue(board.energy().getAmount() == 0 && slots.getItem(station.catalystSlot()).isEmpty()
                            && slots.getItem(station.spentSlot()).is(catalyst.spent)
                            && slots.getItem(station.spentSlot()).getCount() == 1,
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
            for (int y = 1; y <= 49; y++) {
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    level.setBlock(site.above(y).relative(side), Blocks.GLASS.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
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
        }).thenWaitUntil(() -> {
            var collector = (VoidCollector) level.getBlockEntity(site);
            h.assertTrue(level.getBlockState(site).getValue(VoidCollector.LIT) && collector.getItem(0).is(kind.product),
                    "A full water column did not produce actual Pressure Crystal");
        }).thenExecute(() -> {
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

    private static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id)));
    }

    private static void water(GameTestHelper h, BlockPos at) {
        h.getLevel().setBlock(at, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
    }
}
