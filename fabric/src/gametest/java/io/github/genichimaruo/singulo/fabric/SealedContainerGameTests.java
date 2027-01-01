package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity;
import io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity.Phase;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

public final class SealedContainerGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 160)
    public void tierOneSealChecksKeyAndFillsOriginalLootOnce(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var level = h.getLevel();
        level.setBlockAndUpdate(pos, SealedContainers.TIER_ONE.defaultBlockState());
        var container = (SealedContainerBlockEntity) level.getBlockEntity(pos);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX(), pos.getY(), pos.getZ() + 1.5);
        container.sealWithLoot();
        container.interact(player, new ItemStack(Items.IRON_INGOT));
        h.assertTrue(container.phase() == Phase.SEALED && container.isEmpty()
                && container.getSlotsForFace(Direction.UP).length == 0, "A sealed box must reject wrong keys and automation");
        var key = new ItemStack(SealedContainerBlockEntity.keyItem(1), 2);
        container.interact(player, key);
        container.interact(player, key);
        h.assertTrue(container.phase() == Phase.UNSEALING && key.getCount() == 1 && container.isEmpty(),
                "Expected one key to start the countdown, with no early loot");
        var data = container.saveWithoutMetadata(level.registryAccess());
        h.assertTrue(data.getBoolean("Loot") && data.getString("Phase").equals("UNSEALING"), "Phase and pending loot must save");
        h.runAfterDelay(SealedContainerBlockEntity.UNSEAL_TICKS + 2, () -> {
            var memory = BuiltInRegistries.ITEM.get(SinguloFabric.id("crystal_memory"));
            var lamp = BuiltInRegistries.ITEM.get(SinguloFabric.id("ruin_lamp_amber"));
            h.assertTrue(container.phase() == Phase.OPEN && container.countItem(memory) >= 2 && container.countItem(lamp) >= 2
                    && container.getSlotsForFace(Direction.DOWN).length == 0, "Original guaranteed loot was not available");
            container.clearContent();
            SealedContainerBlockEntity.serverTick(level, pos, level.getBlockState(pos), container);
            h.assertTrue(container.isEmpty() && !container.saveWithoutMetadata(level.registryAccess()).getBoolean("Loot"),
                    "The opened box must not generate loot again");
            h.succeed();
        });
    }
}
