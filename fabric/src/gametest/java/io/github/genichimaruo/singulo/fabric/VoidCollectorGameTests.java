package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

public final class VoidCollectorGameTests implements FabricGameTest, ModInitializer {
    @Override public void onInitialize(){VoidCollector.registerIsolated();}
    @GameTest(template=EMPTY_STRUCTURE,timeoutTicks=1380)
    public void originalEndVoidCollectorProducesAndRestoresDust(GameTestHelper h){
        var overworld=h.getLevel();
        var end=overworld.getServer().getLevel(Level.END);
        var blocked=h.absolutePos(new BlockPos(1,2,1));
        overworld.setBlockAndUpdate(blocked,VoidCollector.BLOCK.defaultBlockState());
        var baseline=(VoidCollector)overworld.getBlockEntity(blocked);
        var pos=new BlockPos(160008,80,160008);
        end.setChunkForced(pos.getX()>>4,pos.getZ()>>4,true);
        end.getChunk(pos);
        for(int y=end.getMinBuildHeight();y<pos.getY();y++) end.setBlock(pos.atY(y),Blocks.AIR.defaultBlockState(),3);
        end.setBlockAndUpdate(pos,VoidCollector.BLOCK.defaultBlockState());
        end.setBlockAndUpdate(pos.below(),Blocks.STONE.defaultBlockState());
        h.startSequence().thenIdle(35).thenExecute(()->{
            h.assertTrue(!VoidCollector.overVoid(end,pos) && !end.getBlockState(pos).getValue(VoidCollector.LIT),"One block under the collector must prevent activation");
            end.setBlockAndUpdate(pos.below(),Blocks.AIR.defaultBlockState());
        }).thenIdle(600).thenExecute(()->{
            var be=(VoidCollector)end.getBlockEntity(pos);
            var saved=be.saveWithoutMetadata(end.registryAccess());
            h.assertTrue(end.getBlockState(pos).getValue(VoidCollector.LIT) && be.isEmpty() && saved.getDouble("progress")>0 && saved.getDouble("progress")<1,
                    "Real End ticks should collect at original rates before the first item");
            end.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
            end.setBlockAndUpdate(pos,VoidCollector.BLOCK.defaultBlockState());
            end.getBlockEntity(pos).loadWithComponents(saved,end.registryAccess());
        }).thenWaitUntil(()->{
            var be=(VoidCollector)end.getBlockEntity(pos);
            h.assertTrue(be.getItem(0).is(VoidCollector.DUST),"Expected original Void Dust after restored progress");
        }).thenExecute(()->{
            var be=(VoidCollector)end.getBlockEntity(pos);
            h.assertTrue(baseline.isEmpty() && !overworld.getBlockState(blocked).getValue(VoidCollector.LIT)
                    && !be.canPlaceItemThroughFace(0,new ItemStack(Items.DIAMOND),Direction.UP)
                    && be.canTakeItemThroughFace(0,be.getItem(0),Direction.DOWN)
                    && be.removeItem(0,1).is(VoidCollector.DUST) && be.isEmpty(),
                    "Only legitimate End accumulation and extraction are allowed");
            end.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
            end.setChunkForced(pos.getX()>>4,pos.getZ()>>4,false);
        }).thenSucceed();
    }
}
