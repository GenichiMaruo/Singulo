package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.GravityBootsItem;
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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

public final class ResearchSealGameTests implements FabricGameTest, ModInitializer {
    private static SealedContainerBlock block;
    private static GravityBootsItem boots;

    @Override public void onInitialize() {
        block = SealedContainers.registerTierTwoIsolated();
        boots = GravityBootsItem.registerIsolated();
        Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("muon_bundle"), new SinguloItem(new Item.Properties(), 2, false));
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 260)
    public void originalQuantumSealKeepsOneTimeAuthenticLoot(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        var first = (SealedContainerBlockEntity) level.getBlockEntity(pos);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var wrong = new ItemStack(SealedContainerBlockEntity.keyItem(1));
        var actual = new ItemStack(SealedContainerBlockEntity.keyItem(2), 3);
        first.sealWithLoot();
        h.assertTrue(Block.getDrops(level.getBlockState(pos), level, pos, first).isEmpty(), "Sealed block must shatter, not drop");
        first.interact(player, wrong);
        h.assertTrue(first.phase() == Phase.SEALED && wrong.getCount() == 1 && first.isEmpty(), "Tier one key must not open the quantum lock");
        first.interact(player, actual);
        first.interact(player, actual);
        h.assertTrue(actual.getCount() == 2 && first.phase() == Phase.UNSEALING && first.isEmpty(), "Only one key until animation finishes");
        var opening = first.saveWithoutMetadata(level.registryAccess());
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        var restored = (SealedContainerBlockEntity) level.getBlockEntity(pos);
        restored.loadWithComponents(opening, level.registryAccess());
        h.assertTrue(restored.getType() == SealedContainers.TYPE && restored.tier() == 2 && restored.phase() == Phase.UNSEALING,
                "Original shared block entity id and in-progress state must survive restoration");
        h.runAfterDelay(94, () -> {
            h.assertTrue(restored.phase() == Phase.OPEN && restored.countItem(item("cold_atoms")) == 4
                    && restored.countItem(item("ruin_lamp_verdant")) >= 2 && restored.countItem(item("ruin_lamp_verdant")) <= 4,
                    "Original guaranteed Quantum lock loot missing");
            var victim = h.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(1, 2, 1));
            var wearer = h.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(3, 2, 1));
            wearer.setItemSlot(EquipmentSlot.FEET, new ItemStack(boots));
            h.assertTrue(victim.causeFallDamage(9, 1, victim.damageSources().fall()) && victim.getHealth() < victim.getMaxHealth()
                    && !wearer.causeFallDamage(9, 1, wearer.damageSources().fall()) && wearer.getHealth() == wearer.getMaxHealth(),
                    "Boots must suppress genuine fall damage only while equipped");
            var drops = Block.getDrops(level.getBlockState(pos), level, pos, restored);
            h.assertTrue(drops.size() == 1 && drops.getFirst().is(block.asItem()), "Opened block must drop its exact original item");
            restored.clearContent();
            // Re-seal with a second paid key, preserving the cleared, already-paid loot state.
            player.setShiftKeyDown(true);
            restored.interact(player, actual);
            h.assertTrue(actual.getCount() == 1 && restored.phase() == Phase.SEALING, "Second key must seal through original secondary use");
            h.runAfterDelay(53, () -> {
                restored.interact(player, actual);
                h.assertTrue(actual.isEmpty(), "Reopening must consume one last key");
                h.runAfterDelay(93, () -> {
                    h.assertTrue(restored.phase() == Phase.OPEN && restored.isEmpty()
                            && !restored.saveWithoutMetadata(level.registryAccess()).getBoolean("Loot"),
                            "Reopening must not duplicate generated loot");
                    h.succeed();
                });
            });
        });
    }

    private static Item item(String name) { return BuiltInRegistries.ITEM.get(SinguloFabric.id(name)); }
}
