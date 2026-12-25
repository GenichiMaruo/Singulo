package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.Blocks;

public final class VoidCollectorGameTests implements FabricGameTest {
    // Match GravityStabilizerGameTests: generating the End chunk is separate from collection.
    private static final int END_SETUP_BUDGET = 6_000;
    private static final int TEST_BUDGET = 1380;

    @GameTest(template=EMPTY_STRUCTURE,timeoutTicks=END_SETUP_BUDGET + TEST_BUDGET)
    public void originalEndVoidCollectorProducesAndRestoresDust(GameTestHelper h){
        var overworld=h.getLevel();
        var id = SinguloFabric.id("void_collector");
        h.assertTrue(BuiltInRegistries.BLOCK.get(id) == VoidCollector.BLOCK
                && BuiltInRegistries.ITEM.get(id) == VoidCollector.BLOCK.asItem()
                && BuiltInRegistries.BLOCK_ENTITY_TYPE.get(id) == VoidCollector.TYPE
                && BuiltInRegistries.ITEM.get(SinguloFabric.id("void_dust")) == VoidCollector.DUST,
                "Ordinary profile must own the original block, block entity and items");
        var end=overworld.getServer().getLevel(Level.END);
        var blocked=h.absolutePos(new BlockPos(1,2,1));
        overworld.setBlockAndUpdate(blocked,VoidCollector.BLOCK.defaultBlockState());
        var baseline=(VoidCollector)overworld.getBlockEntity(blocked);
        var pos=new BlockPos(160008,80,160008);
        var key = new ChunkPos(pos);
        long[] started = {-1};
        end.setChunkForced(key.x, key.z, true);
        h.runAtTickTime(END_SETUP_BUDGET, () -> {
            if (started[0] >= 0) return;
            var chunk = end.getChunkSource().getChunkNow(key.x, key.z);
            end.setChunkForced(key.x, key.z, false);
            h.fail("Void collector setup timed out: status=" + (chunk == null ? "unloaded" : chunk.getFullStatus())
                    + ", entities=" + end.areEntitiesLoaded(key.toLong()) + ", ticking=" + end.shouldTickBlocksAt(key.toLong()));
        });
        h.startSequence().thenWaitUntil(() -> {
            var chunk = end.getChunkSource().getChunkNow(key.x, key.z);
            h.assertTrue(chunk != null && chunk.getFullStatus().isOrAfter(FullChunkStatus.BLOCK_TICKING)
                    && end.areEntitiesLoaded(key.toLong()) && end.shouldTickBlocksAt(key.toLong()),
                    "Waiting for End chunk to tick");
        }).thenExecute(() -> {
            started[0] = h.getTick();
            for(int y=end.getMinBuildHeight();y<pos.getY();y++) end.setBlock(pos.atY(y),Blocks.AIR.defaultBlockState(),3);
            end.setBlockAndUpdate(pos,VoidCollector.BLOCK.defaultBlockState());
            end.setBlockAndUpdate(pos.below(),Blocks.STONE.defaultBlockState());
            h.runAfterDelay(TEST_BUDGET, () -> {
                var be = (VoidCollector) end.getBlockEntity(pos);
                end.setChunkForced(key.x, key.z, false);
                h.fail("Void collector exceeded original time limit after setup at " + started[0]
                        + ", progress=" + be.saveWithoutMetadata(end.registryAccess()).getDouble("progress"));
            });
        }).thenIdle(35).thenExecute(()->{
            h.assertTrue(!VoidCollector.overVoid(end,pos) && !end.getBlockState(pos).getValue(VoidCollector.LIT),"One block under the collector must prevent activation");
            end.setBlockAndUpdate(pos.below(),Blocks.AIR.defaultBlockState());
        }).thenIdle(600).thenExecute(()->{
            var be=(VoidCollector)end.getBlockEntity(pos);
            var saved=be.saveWithoutMetadata(end.registryAccess());
            h.assertTrue(end.getBlockState(pos).getValue(VoidCollector.LIT) && be.isEmpty() && saved.getDouble("progress")>0 && saved.getDouble("progress")<1,
                    "Real End ticks should collect at original rates before the first item");
            h.assertTrue(Math.abs(saved.getDouble("progress") - 0.5) < 1e-6,
                    "Expected half a cycle after 600 active ticks, got " + saved.getDouble("progress"));
            end.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
            end.setBlockAndUpdate(pos,VoidCollector.BLOCK.defaultBlockState());
            end.getBlockEntity(pos).loadWithComponents(saved,end.registryAccess());
            h.assertTrue(end.getBlockEntity(pos).saveWithoutMetadata(end.registryAccess()).getDouble("progress")
                    == saved.getDouble("progress"), "Restoring the collector changed its progress");
        }).thenWaitUntil(()->{
            var be=(VoidCollector)end.getBlockEntity(pos);
            h.assertTrue(be.getItem(0).is(VoidCollector.DUST),"Expected original Void Dust after restored progress");
        }).thenExecute(()->{
            var be=(VoidCollector)end.getBlockEntity(pos);
            h.assertTrue(baseline.isEmpty() && !overworld.getBlockState(blocked).getValue(VoidCollector.LIT)
                    && !be.canPlaceItemThroughFace(0,new ItemStack(Items.DIAMOND),Direction.UP)
                    && be.canTakeItemThroughFace(0,be.getItem(0),Direction.DOWN)
                    && be.getItem(0).getCount() == 1,
                    "Only legitimate End accumulation and extraction are allowed");
            var port = ItemStorage.SIDED.find(end, pos, Direction.DOWN);
            var dust = ItemVariant.of(VoidCollector.DUST);
            h.assertTrue(port != null && !port.supportsInsertion(), "Missing production output-only Fabric port");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(port.insert(dust, 1, tx) == 0 && port.iterator().next().extract(dust, 1, tx) == 1,
                        "The Fabric port must refuse inputs and offer the one original drop");
            }
            h.assertTrue(be.getItem(0).getCount() == 1, "Aborted extraction consumed a drop");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(port.extract(dust, 2, tx) == 1, "Extraction duplicated or lost actual dust");
                tx.commit();
            }
            h.assertTrue(be.isEmpty(), "Committed extraction did not finish");
            end.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
            end.setChunkForced(key.x, key.z, false);
            System.out.println("SINGULO_VOID_RESTORE_OK setup=" + started[0] + " active=" + (h.getTick() - started[0] - 35)
                    + " half=1 extracted=1");
        }).thenSucceed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void voidCollectorUseKeepsOutputThatDoesNotFit(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var state = VoidCollector.BLOCK.defaultBlockState().setValue(VoidCollector.FACING, Direction.EAST);
        level.setBlockAndUpdate(pos, state);
        var collector = (VoidCollector) level.getBlockEntity(pos);
        // Model already collected dust; the real End production is covered above.
        collector.setItem(0, new ItemStack(VoidCollector.DUST, 3));
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 1.5);
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); ++slot) {
            inventory.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        }
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
        h.assertTrue(VoidCollector.BLOCK.useWithoutItem(state, level, pos, player, hit).consumesAction()
                && collector.getItem(0).getCount() == 3, "Full inventory lost collected dust");
        player.setGameMode(GameType.CREATIVE);
        VoidCollector.BLOCK.useWithoutItem(state, level, pos, player, hit);
        h.assertTrue(collector.getItem(0).getCount() == 3, "A full Creative inventory consumed the dust silently");
        player.setGameMode(GameType.SURVIVAL);
        inventory.setItem(9, new ItemStack(VoidCollector.DUST, 63));
        VoidCollector.BLOCK.useWithoutItem(state, level, pos, player, hit);
        h.assertTrue(inventory.countItem(VoidCollector.DUST) == 64 && collector.getItem(0).getCount() == 2,
                "Partial retrieval must keep the rest in the collector");
        inventory.setItem(9, ItemStack.EMPTY);
        VoidCollector.BLOCK.useWithoutItem(state, level, pos, player, hit);
        h.assertTrue(inventory.countItem(VoidCollector.DUST) == 2 && collector.isEmpty()
                && level.getBlockState(pos).equals(state), "Retrieval changed facing or duplicated dust");
        collector.setItem(0, new ItemStack(VoidCollector.DUST, 3));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        h.assertTrue(player.gameMode.destroyBlock(pos) && level.getBlockState(pos).isAir(),
                "The production block must be harvestable by the original pickaxe");
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1.0));
        int blocks = 0, dust = 0;
        for (var drop : drops) {
            if (drop.getItem().is(VoidCollector.BLOCK.asItem())) blocks += drop.getItem().getCount();
            if (drop.getItem().is(VoidCollector.DUST)) dust += drop.getItem().getCount();
        }
        h.assertTrue(blocks == 1 && dust == 3, "Mining lost or duplicated the collector or stored dust");
        h.succeed();
    }
}
