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
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootTable;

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

    @GameTest(template = EMPTY_STRUCTURE)
    public void singularitySealKeepsMissingLootAcrossRestart(GameTestHelper h) {
        var level = h.getLevel();
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var pos = phase.equals("standard") ? h.absolutePos(new BlockPos(2, 2, 2)) : new BlockPos(169, -57, 169);
        level.getChunkAt(pos);
        var key = ResourceKey.create(Registries.LOOT_TABLE, SinguloFabric.id("sealed/tier_4"));
        var registries = level.getServer().reloadableRegistries();
        h.assertTrue(registries.get().registryOrThrow(Registries.LOOT_TABLE).getOptional(key).isEmpty()
                && registries.getLootTable(key) == LootTable.EMPTY, "Expected missing tier four and vanilla empty fallback");
        // A real item lookup is independent of table availability. Never silently fall back to AIR.
        for (String name : new String[]{"sealed_record", "jet_condensate", "hawking_condensate", "exotic_matter",
                "crystal_memory", "dimensional_pocket", "ruin_lamp_crimson", "singularity_key"}) {
            var item = BuiltInRegistries.ITEM.getOptional(SinguloFabric.id(name)).orElseThrow();
            var stack = new ItemStack(item);
            h.assertTrue(!stack.isEmpty(), "Unresolved tier-four dependency " + name);
            SinguloFabric.LOGGER.info("Tier-four dependency {}: {} rarity {}", name, item.getClass().getSimpleName(), stack.getRarity());
        }
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX(), pos.getY(), pos.getZ() + 1.5);
        var held = new ItemStack(SealedContainerBlockEntity.keyItem(4), 2);
        if (!phase.equals("reopen")) {
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            var box = (SealedContainerBlockEntity) level.getBlockEntity(pos);
            var authored = new CompoundTag();
            authored.putInt("Loot", 1); // Both original antechamber containers have only this tag.
            box.loadWithComponents(authored, level.registryAccess());
            box.interact(player, held);
            h.assertTrue(box.phase() == Phase.SEALED && held.getCount() == 2
                    && box.saveWithoutMetadata(level.registryAccess()).getBoolean("Loot"),
                    "Missing definition must not charge a fresh key or clear pending loot");

            // Existing save after payment, with the table lost during the countdown.
            var paid = box.saveWithoutMetadata(level.registryAccess());
            paid.putString("Phase", "UNSEALING");
            paid.putLong("PhaseStart", -SealedContainerBlockEntity.UNSEAL_TICKS);
            box.loadWithComponents(paid, level.registryAccess());
            box.setChanged();
        }
        var restored = (SealedContainerBlockEntity) level.getBlockEntity(pos);
        h.assertTrue(restored != null && restored.tier() == 4 && restored.phase() == Phase.UNSEALING,
                "Missing paid tier-four container");
        for (int i = 0; i < 2; ++i) {
            SealedContainerBlockEntity.serverTick(level, pos, level.getBlockState(pos), restored);
            restored.interact(player, held);
            var saved = restored.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(restored.phase() == Phase.UNSEALING && saved.getBoolean("Loot")
                    && saved.getLong("PhaseStart") == -SealedContainerBlockEntity.UNSEAL_TICKS
                    && held.getCount() == 2 && restored.isEmpty() && !restored.stillValid(player)
                    && !restored.canPlaceItem(0, held) && restored.createMenu(1, player.getInventory(), player) == null,
                    "A paid unresolved seal must remain inaccessible and retry without charging again");
        }
        h.succeed();
    }
}
