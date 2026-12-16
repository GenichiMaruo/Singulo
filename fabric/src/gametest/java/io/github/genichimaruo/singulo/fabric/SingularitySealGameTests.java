package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.SinguloItem;
import io.github.genichimaruo.singulo.ruin.SealedContainerBlock;
import io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity;
import io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity.Phase;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

public final class SingularitySealGameTests implements FabricGameTest, ModInitializer {
    private static SealedContainerBlock block;
    @Override public void onInitialize() {
        block = SealedContainers.registerTierFourIsolated();
        Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("singularity_key"), new SinguloItem(new Item.Properties(), 5, false));
    }

    @GameTest(template=EMPTY_STRUCTURE, timeoutTicks=180)
    public void singularitySealConsumesCorrectKeyAndPreservesStoredItems(GameTestHelper h) {
        var level=h.getLevel();
        var pos=h.absolutePos(new BlockPos(2,2,2));
        level.setBlockAndUpdate(pos,block.defaultBlockState());
        var player=h.makeMockPlayer(GameType.SURVIVAL);
        var container=(SealedContainerBlockEntity)level.getBlockEntity(pos);
        var key=new ItemStack(SealedContainerBlockEntity.keyItem(4),2);
        var quantum=new ItemStack(SealedContainerBlockEntity.keyItem(2));
        container.setItem(3,new ItemStack(Items.IRON_INGOT,7));
        player.setShiftKeyDown(true);
        container.interact(player,key);
        h.assertTrue(container.phase()==Phase.SEALING && key.getCount()==1,"Survival sealing pays exactly one singularity key");
        h.startSequence().thenIdle(54).thenExecute(() -> {
            h.assertTrue(container.phase()==Phase.SEALED,"Stored-item seal must complete");
            container.interact(player,quantum);
            h.assertTrue(container.phase()==Phase.SEALED && quantum.getCount()==1,"Wrong tier must not open or consume");
            player.setShiftKeyDown(false);
            container.interact(player,key);
            h.assertTrue(container.phase()==Phase.UNSEALING && key.isEmpty(),"Correct original key must start opening and consume once");
            var snapshot=container.saveWithoutMetadata(level.registryAccess());
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(pos,block.defaultBlockState());
            level.getBlockEntity(pos).loadWithComponents(snapshot,level.registryAccess());
        }).thenIdle(93).thenExecute(() -> {
            var restored=(SealedContainerBlockEntity)level.getBlockEntity(pos);
            var item=restored.getItem(3);
            h.assertTrue(restored.getType()==SealedContainers.TYPE && restored.tier()==4 && restored.phase()==Phase.OPEN
                    && item.is(Items.IRON_INGOT) && item.getCount()==7 && !restored.saveWithoutMetadata(level.registryAccess()).getBoolean("Loot"),
                    "Original shared identity, paid phase and non-generated inventory must survive reload");
        }).thenSucceed();
    }
}
