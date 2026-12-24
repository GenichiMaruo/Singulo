package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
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
    public static void breachReturnsBlocksIfTheCarrierDisappearsDuringRemoval(GameTestHelper h) {
        var level = h.getLevel();
        var beacon = place(h);
        var raider = SinguloEntities.BLADE_ANDROID.get().create(level);
        raider.setPos(h.absolutePos(AT.north()).getCenter());
        beacon.adoptForTest(level, raider);
        var site = AT.east(2);
        h.setBlock(site, Blocks.DIAMOND_BLOCK);
        var pos = h.absolutePos(site);
        Consumer<BlockEvent.NeighborNotifyEvent> listener = event -> {
            if (event.getLevel() == level && event.getPos().equals(pos) && event.getState().isAir()) raider.discard();
        };
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            h.assertTrue(RaidBreach.breakAndCarry(level, raider, beacon, pos) && raider.isRemoved() && h.getBlockState(site).isAir(),
                    "建材の撤去と退場が重ならなかった");
            var reward = beacon.rewards().getStackInSlot(0);
            h.assertTrue(raider.raidLoot().isEmpty() && reward.is(Items.DIAMOND_BLOCK) && reward.getCount() == 1,
                    "消えた個体が撤去した建材を持ち去った");
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
            beacon.finish(level, true);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void missingBeaconReturnsCarriedLootOnlyOnce(GameTestHelper h) {
        var level = h.getLevel();
        var raider = SinguloEntities.BLADE_ANDROID.get().create(level);
        raider.setPos(h.absolutePos(AT.north()).getCenter());
        raider.joinRaid(GlobalPos.of(level.dimension(), h.absolutePos(AT)), 7L, 1, false);
        raider.raidLoot().add(new ItemStack(Items.DIAMOND, 7));
        Consumer<EntityJoinLevelEvent> listener = event -> {
            if (event.getLevel() == level && event.getEntity() instanceof ItemEntity drop
                    && h.getBounds().contains(drop.position()) && drop.getItem().is(Items.DIAMOND) && !raider.isRemoved()) {
                raider.discard();
            }
        };
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            LureBeaconBlockEntity.recover(level, raider, null);
            h.assertTrue(raider.isRemoved() && raider.raidLoot().isEmpty() && drops(h, Items.DIAMOND) == 7,
                    "返却中に個体が消えると同じ建材を二度返した");
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        h.succeed();
    }

    private static void returnToOriginal(GameTestHelper h, boolean replace) {
        var level = h.getLevel();
        var original = place(h);
        var raider = SinguloEntities.BLADE_ANDROID.get().create(level);
        raider.setPos(h.absolutePos(AT.north()).getCenter());
        original.adoptForTest(level, raider);
        var site = AT.east(2);
        h.setBlock(site, Blocks.DIAMOND_BLOCK);
        h.assertTrue(RaidBreach.breakAndCarry(level, raider, original, h.absolutePos(site)) && raider.raidLoot().size() == 1,
                "部隊が建材を持ち去らない");
        // 未読込になった個体は撤収時に見つからず、ビーコンの再起動後に戻ることがある。
        var saved = raider.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        var returning = SinguloEntities.BLADE_ANDROID.get().create(level);
        returning.load(saved);
        original.finish(level, true);
        var home = original;
        if (replace) {
            h.setBlock(AT, Blocks.AIR);
            home = place(h);
        }
        var registry = level.registryAccess();
        home.loadWithComponents(home.saveWithoutMetadata(registry), registry);
        home.start(level, 1);
        try {
            LureBeaconBlockEntity.forget(level, returning, false);
            var reward = home.rewards().getStackInSlot(0);
            h.assertTrue(returning.raidLoot().isEmpty(), "個体に建材が残った");
            if (replace) {
                h.assertTrue(reward.isEmpty() && drops(h, Items.DIAMOND_BLOCK) == 1, "別のビーコンに前の防衛戦の建材を渡した");
            } else {
                h.assertTrue(reward.is(Items.DIAMOND_BLOCK) && reward.getCount() == 1 && drops(h, Items.DIAMOND_BLOCK) == 0,
                        "同じビーコンで新しい防衛戦を始めると元の建材が戻らない");
            }
        } finally {
            home.finish(level, true);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void replacedBeaconCannotClaimStolenBlocks(GameTestHelper h) {
        returnToOriginal(h, true);
    }

    @GameTest(template = "empty")
    public static void restartedBeaconCanStillTakeBackStolenBlocks(GameTestHelper h) {
        returnToOriginal(h, false);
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
