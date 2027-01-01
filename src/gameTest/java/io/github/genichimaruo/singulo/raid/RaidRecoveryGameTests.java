package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import io.github.genichimaruo.singulo.test.harness.PendingNoticeCheck;
import io.github.genichimaruo.singulo.test.harness.TestNbt;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RaidRecoveryGameTests {
    private static final BlockPos AT = new BlockPos(3, 2, 3);

    private static LureBeaconBlockEntity place(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.LURE_BEACON.get());
        return (LureBeaconBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
    }

    private static int drops(GameTestHelper h, Item item) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds()).stream()
                .map(ItemEntity::getItem).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    @GameTest(template = "empty")
    public static void raidReturnSkipsDamagedNotices(GameTestHelper h) {
        var at = h.absolutePos(new BlockPos(2, 2, 2));
        var notice = new PendingRaidReturns.Return(at, UUID.randomUUID(), 123L, null, null,
                List.of(new ItemStack(Items.DIAMOND, 7)), null, false);
        PendingNoticeCheck.check(h, notice, PendingRaidReturns::load, "pos", "session");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void breachReturnsBlocksIfTheCarrierDisappearsDuringRemoval(GameTestHelper h) {
        var level = h.getLevel();
        var beacon = place(h);
        var raider = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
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
        var raider = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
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

    /** 襲撃のドローンは、読み直しても同じ襲撃・同じ役のまま（忘れると、ビーコンの名簿から外れて普通のドローンになる）。 */
    @GameTest(template = "empty")
    public static void raidDronesKeepTheirRaidAfterReload(GameTestHelper h) {
        var level = h.getLevel();
        var beacon = GlobalPos.of(level.dimension(), h.absolutePos(AT));
        for (boolean carrier : new boolean[]{true, false}) {
            var drone = SinguloEntities.SECURITY_DRONE.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            drone.setPos(h.absolutePos(AT.above(3)).getCenter());
            drone.joinRaid(beacon, 7_000_000_001L, 1.5F);
            drone.setRaidRole(carrier);
            var restored = SinguloEntities.SECURITY_DRONE.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            TestNbt.load(restored, TestNbt.save(drone));
            h.assertTrue(beacon.equals(restored.raidBeacon()) && restored.raidSession() == 7_000_000_001L && restored.raidAttack() == 1.5F,
                    "襲撃の場所・回・攻撃力を忘れた: " + restored.raidBeacon() + " " + restored.raidSession() + " " + restored.raidAttack());
            h.assertTrue(restored.raidCarrier() == carrier && restored.raidHunter() == !carrier, "運搬・狩りの役を忘れた");
            h.assertFalse(restored.removeWhenFarAway(1_000_000), "離れると消えるようになった");
        }
        var plain = SinguloEntities.SECURITY_DRONE.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        TestNbt.load(plain, TestNbt.save(plain));
        h.assertTrue(plain.raidBeacon() == null && !plain.raidCarrier() && !plain.raidHunter(), "襲撃でないドローンに襲撃が付いた");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "raid_returns")
    public static void delayedRaidRewardsAndCreditSurviveReload(GameTestHelper h) {
        var level = h.getLevel();
        var registry = level.registryAccess();
        var beacon = place(h);
        beacon.start(level, 1);
        var saved = beacon.saveWithoutMetadata(registry);
        saved.putInt("wave", LureBeaconBlockEntity.MEDIC_WAVE);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(beacon, saved, registry);
        try {
            var stored = new PendingRaidReturns();
            var stack = new ItemStack(Items.DIAMOND, 7);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal("回収品"));
            var credit = new RaidLog.Killer(RaidLog.K_DEVICE, "123", Component.literal("砲台"));
            var notice = new PendingRaidReturns.Return(beacon.getBlockPos(), UUID.randomUUID(), beacon.session(), null,
                    UUID.randomUUID(), List.of(stack), credit, true);
            stored.keep(notice);
            stored.keep(notice);
            var data = PendingRaidReturns.load(stored.save(new CompoundTag(), registry), registry);
            data.deliverReady(level);
            data.deliverReady(level);
            h.assertTrue(ItemStack.matches(beacon.rewards().getStackInSlot(0), stack) && drops(h, Items.DIAMOND) == 0,
                    "オフライン中の撃破者の回収品を名前・個数ごと戻せない");
            var log = beacon.raidLog();
            h.assertTrue(log.killers.size() == 1 && log.killers.getFirst().kills == 1
                    && log.killers.getFirst().name.getString().equals("砲台"), "撃破記録が消えたか重複した");
            h.assertTrue(beacon.choices() == 1 && !beacon.rewards().getStackInSlot(1).isEmpty()
                    && data.save(new CompoundTag(), registry).getListOrEmpty("pending").isEmpty(),
                    "指揮官の報酬と設計メモリが一度だけ届かない");
        } finally {
            beacon.finish(level, true);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void delayedKillCannotAwardTheNextRaid(GameTestHelper h) {
        var level = h.getLevel();
        var beacon = place(h);
        var raider = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        beacon.adoptForTest(level, raider);
        beacon.rememberSource(raider);
        var stored = new PendingRaidReturns();
        stored.keep(new PendingRaidReturns.Return(beacon.getBlockPos(), raider.getUUID(), beacon.session(),
                LureBeaconBlockEntity.lootSource(raider), null, List.of(new ItemStack(Items.DIAMOND, 7)), null, true));
        beacon.finish(level, true);
        beacon.start(level, 2);
        try {
            stored.deliverReady(level);
            h.assertTrue(beacon.choices() == 0 && beacon.rewards().getStackInSlot(0).getCount() == 7,
                    "建材を返却できないか、前の防衛戦の指揮官を新しい防衛戦で数えた");
        } finally {
            beacon.finish(level, true);
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "raid_delivery_tick")
    public static void readyBeaconGetsItsPendingItemsOnTheNextTick(GameTestHelper h) {
        var level = h.getLevel();
        var beacon = place(h);
        var raider = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        beacon.adoptForTest(level, raider);
        raider.raidLoot().add(new ItemStack(Items.EMERALD, 11));
        PendingRaidReturns.defer(level, beacon.getBlockPos(), raider, null, null);
        h.assertTrue(raider.raidLoot().isEmpty() && beacon.rewards().getStackInSlot(0).isEmpty(), "未処理の建材が両方に残った");
        h.runAfterDelay(2, () -> {
            var stack = beacon.rewards().getStackInSlot(0);
            h.assertTrue(stack.is(Items.EMERALD) && stack.getCount() == 11 && drops(h, Items.EMERALD) == 0,
                    "読み込み後の通知でビーコンに建材が戻らない");
            beacon.finish(level, true);
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void raiderReturnsStolenItemsWithoutLoadingTheBeacon(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var raider = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        raider.setPos(h.absolutePos(AT.north()).getCenter());
        PendingChunks.check(h, 258_000, pos -> {
            raider.joinRaid(GlobalPos.of(level.dimension(), pos), 7L, 1, false);
            raider.raidLoot().add(new ItemStack(Items.DIAMOND, 7));
            LureBeaconBlockEntity.forget(level, raider, false);
            h.assertTrue(level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null,
                    "未読込のビーコンに建材を戻すために読み込んだ");
            h.assertTrue(raider.raidLoot().isEmpty() && drops(h, Items.DIAMOND) == 0, "準備中のビーコンを撤去済みとみなし地面に落とした");
        });
        h.succeed();
    }

    private static void returnToOriginal(GameTestHelper h, boolean replace) {
        var level = h.getLevel();
        var original = place(h);
        var raider = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        raider.setPos(h.absolutePos(AT.north()).getCenter());
        original.adoptForTest(level, raider);
        var site = AT.east(2);
        h.setBlock(site, Blocks.DIAMOND_BLOCK);
        h.assertTrue(RaidBreach.breakAndCarry(level, raider, original, h.absolutePos(site)) && raider.raidLoot().size() == 1,
                "部隊が建材を持ち去らない");
        // 未読込になった個体は撤収時に見つからず、ビーコンの再起動後に戻ることがある。
        var saved = io.github.genichimaruo.singulo.test.harness.TestNbt.save(raider);
        var returning = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(returning, saved);
        original.finish(level, true);
        var home = original;
        if (replace) {
            h.setBlock(AT, Blocks.AIR);
            home = place(h);
        }
        var registry = level.registryAccess();
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(home, home.saveWithoutMetadata(registry), registry);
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
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(beacon, beacon.saveWithoutMetadata(registry), registry);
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
