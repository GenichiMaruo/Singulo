package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RaidRecoveryGameTests {
    private static final BlockPos AT = new BlockPos(3, 2, 3);

    private static LureBeaconBlockEntity place(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.LURE_BEACON.get());
        return (LureBeaconBlockEntity) h.getBlockEntity(AT);
    }

    private static int drops(GameTestHelper h, Item item) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds()).stream()
                .map(ItemEntity::getItem).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    @GameTest(template = "empty")
    public static void removedBeaconCannotGiveOutTheSameRewardDuringDrops(GameTestHelper h) {
        var beacon = place(h);
        beacon.deposit(new ItemStack(Items.DIAMOND, 7));
        var rewards = beacon.rewards();
        int[] trades = {0, 0};
        Consumer<EntityJoinLevelEvent> listener = event -> {
            if (event.getLevel() == h.getLevel() && event.getEntity() instanceof ItemEntity drop
                    && h.getBounds().contains(drop.position()) && drop.getItem().is(Items.DIAMOND)) {
                trades[0]++;
                trades[1] += rewards.extractItem(0, 64, false).getCount();
            }
        };
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            h.setBlock(AT, Blocks.AIR);
            h.assertTrue(trades[0] == 1 && trades[1] == 0 && drops(h, Items.DIAMOND) == 7, "撤去中に報酬を二重に受け取れた");
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void dismantlingFullBeaconReturnsQueuedRewardsOnce(GameTestHelper h) {
        var beacon = place(h);
        int slots = beacon.rewards().getSlots();
        for (int i = 0; i < slots; i++) beacon.deposit(new ItemStack(Items.COBBLESTONE, 64));
        beacon.deposit(new ItemStack(Items.DIAMOND, 7));
        beacon.deposit(new ItemStack(Items.EMERALD, 11));
        var registry = h.getLevel().registryAccess();
        beacon.loadWithComponents(beacon.saveWithoutMetadata(registry), registry);
        h.assertTrue(beacon.waitingCount() == 18, "満杯の報酬枠の待機列を復元できない");
        h.setBlock(AT, Blocks.AIR);
        h.assertTrue(drops(h, Items.COBBLESTONE) == 64 * slots, "報酬枠から出た丸石の数が違う");
        h.assertTrue(drops(h, Items.DIAMOND) == 7 && drops(h, Items.EMERALD) == 11,
                "撤去中に空いた枠に待機中の報酬を補充してしまった");
        beacon.onBroken(h.getLevel());
        h.assertTrue(beacon.waitingCount() == 0 && drops(h, Items.DIAMOND) == 7 && drops(h, Items.EMERALD) == 11,
                "撤去済みの台に報酬が残っていた");
        h.succeed();
    }
}
