package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;

public final class CosmicMuonGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1420)
    public void originalMuonCollectorRespondsToAltitudeAndSkyAndRestoresOutput(GameTestHelper h) {
        var world = h.getLevel();
        var origin = h.absolutePos(new BlockPos(1, 0, 1));
        var p = origin.atY(201);
        var half = origin.offset(2,0,0).atY(150);
        var low = origin.offset(4,0,0).atY(100);
        var block = CosmicMuonCollector.BLOCK.defaultBlockState();
        world.setBlockAndUpdate(p, block);
        world.setBlockAndUpdate(p.above(2), Blocks.STONE.defaultBlockState());
        h.startSequence().thenIdle(40).thenExecute(() -> {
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
            world.setBlockAndUpdate(p.above(2), Blocks.AIR.defaultBlockState());
        }).thenIdle(600).thenExecute(() -> {
            var collector = (CosmicMuonCollector) world.getBlockEntity(p);
            var state = collector.saveWithoutMetadata(world.registryAccess());
            h.assertTrue(world.getBlockState(p).getValue(CosmicMuonCollector.LIT)
                    && collector.isEmpty() && Math.abs(state.getDouble("progress") - 0.5) < 0.05,
                    "Original collection rate before first bundle");
            world.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
            world.setBlockAndUpdate(p, block);
            world.getBlockEntity(p).loadWithComponents(state, world.registryAccess());
        }).thenWaitUntil(() -> {
            var collector = (CosmicMuonCollector) world.getBlockEntity(p);
            h.assertTrue(collector.getItem(0).is(CosmicMuonCollector.BUNDLE), "First bundle should use restored progress");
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
}
