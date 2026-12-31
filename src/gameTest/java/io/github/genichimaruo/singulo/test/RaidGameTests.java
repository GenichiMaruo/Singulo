package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.raid.DropPod;
import io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity;
import io.github.genichimaruo.singulo.raid.LureBeaconMenu;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import io.github.genichimaruo.singulo.raid.RaidBreach;
import io.github.genichimaruo.singulo.raid.RaidWaves;
import io.github.genichimaruo.singulo.raid.Raider;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.ruin.lab.PressureHullBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/** 拠点防衛戦（0.25.0）: 波の決まり、誘引触媒での起動、部隊の攻撃、時間で来る波と報酬の枠。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RaidGameTests {
    private static final String EMPTY = "empty";
    /** 防衛戦の参加者は半径80ブロックで数えるので、ほかのテストのプレイヤーと混ざらないよう組を分ける。 */
    private static final String BATCH = "lure_beacon";
    private static final BlockPos BEACON = new BlockPos(3, 1, 3);

    private RaidGameTests() {}

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.getValue(Singulo.id(id));
    }

    /** 床を敷いてビーコンを置く。 */
    private static LureBeaconBlockEntity beacon(GameTestHelper helper) {
        for (int x = 0; x < 7; x++) {
            for (int z = 0; z < 7; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        helper.setBlock(BEACON, SinguloBlocks.LURE_BEACON.get());
        return helper.getBlockEntity(BEACON, LureBeaconBlockEntity.class);
    }

    /**
     * 波の決まり: 1波目から群れで来て、数は波ごとに5体ずつ増え、指揮官の波で1体足す。体力の伸びは複利にしない（11波目で 2.2 倍）。
     * 方向は 1〜3波で1つ、4〜8波で2つ、9波から3つで、互いに60度以上離れる。報酬は深い波と指揮官の波で増える。
     */
    @GameTest(template = EMPTY)
    public static void raidWavesGrowLinearly(GameTestHelper helper) {
        helper.assertTrue(RaidWaves.count(2, 1) == 8 && RaidWaves.count(2, 4) == 23, "群れの数が違う: " + RaidWaves.count(2, 1));
        helper.assertTrue(RaidWaves.count(5, 1) > RaidWaves.count(2, 1), "段階が上でも数が増えない");
        helper.assertTrue(RaidWaves.count(2, 5) == 8 + 20 + 1, "指揮官の波に指揮官が足されない: " + RaidWaves.count(2, 5));
        helper.assertTrue(RaidWaves.commander(2, 5, RaidWaves.count(2, 5) - 1) && !RaidWaves.commander(2, 4, 13), "指揮官が最後の1体でない");
        double growth = RaidWaves.healthFactor(2, 11, 1) / RaidWaves.healthFactor(2, 1, 1);
        helper.assertTrue(Math.abs(growth - 2.2) < 1e-6, "体力の伸びが複利になっている: " + growth);
        helper.assertTrue(RaidWaves.healthFactor(2, 1, 2) > RaidWaves.healthFactor(2, 1, 1), "参加者が増えても強くならない");
        helper.assertTrue(RaidWaves.concurrent(1) == 64 && RaidWaves.concurrent(3) == 80, "同時に出る数の上限が違う");
        helper.assertTrue(RaidWaves.count(5, Integer.MAX_VALUE) == Integer.MAX_VALUE, "深い波で部隊数が負になる");
        for (int role : new int[]{RaidWaves.ROLE_RUNNER, RaidWaves.ROLE_ARMORED}) {
            int early = 0, late = 0;
            for (int i = 0; i < RaidWaves.count(2, 4); i++) if (RaidWaves.role(2, 4, i) == role) early++;
            for (int i = 0; i < RaidWaves.count(2, 9); i++) if (RaidWaves.role(2, 9, i) == role) late++;
            helper.assertTrue(early > 0 && late > early, "後の波で強化兵が増えない");
        }
        RandomSource random = RandomSource.create(7);
        for (int wave = 1; wave <= 12; wave++) {
            List<Float> dirs = RaidWaves.directions(wave, random);
            int expect = wave <= 3 ? 1 : wave <= 8 ? 2 : 3;
            helper.assertTrue(dirs.size() == expect, wave + "波目の方向の数が違う: " + dirs.size());
            for (int i = 0; i < dirs.size(); i++) {
                for (int j = i + 1; j < dirs.size(); j++) {
                    float gap = Math.abs(Mth.wrapDegrees(dirs.get(i) - dirs.get(j)));
                    helper.assertTrue(gap >= 59.9F, wave + "波目の方向が近すぎる: " + gap);
                }
            }
        }
        helper.assertTrue(RaidWaves.rewardRolls(5) > RaidWaves.rewardRolls(4) + 2, "指揮官の波で報酬が大きく増えない");
        helper.assertTrue(RaidWaves.rewardRolls(31) == RaidWaves.rewardRolls(16) && RaidWaves.rewardRolls(16) > RaidWaves.rewardRolls(13),
                "報酬の回数の伸びが15波で止まらない");
        helper.succeed();
    }

    /**
     * 枠の誘引触媒を1つ使って起動し、触媒の段階が部隊の段階になる。触媒でない物は枠に入らず、空・起動中では
     * 起動しない（触媒も減らない）。
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void lureBeaconStartsWithCatalyst(GameTestHelper helper) {
        LureBeaconBlockEntity be = beacon(helper);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        helper.assertFalse(be.tryStart(helper.getLevel(), player), "触媒がないのに起動した");
        helper.assertFalse(be.catalyst().isItemValid(0, new ItemStack(item("observation_log"))), "遺構の素材がそのまま枠に入る");
        helper.assertTrue(LureBeaconBlockEntity.stageOf(new ItemStack(item("observation_log"))) == 0, "遺構の素材で起動できる");
        be.catalyst().setStackInSlot(0, new ItemStack(item("lure_catalyst_3"), 2));
        helper.assertTrue(be.tryStart(helper.getLevel(), player), "誘引触媒で起動しない");
        helper.assertTrue(be.catalyst().getStackInSlot(0).getCount() == 1 && be.active() && be.stage() == 3 && be.wave() == 0,
                "起動の状態が違う: stage=" + be.stage());
        helper.assertFalse(be.tryStart(helper.getLevel(), player), "防衛戦の最中にもう一度起動した");
        be.finish(helper.getLevel(), false);
        helper.assertFalse(be.active(), "負けても終わらない");
        helper.assertTrue(be.tryStart(helper.getLevel(), player) && be.catalyst().getStackInSlot(0).isEmpty(),
                "負けたあと、すぐに起動できない");
        var registries = helper.getLevel().registryAccess();
        helper.assertTrue(be.getUpdateTag(registries).getIntOr("core_stage", 0) == 3, "消費した触媒の色が消えた");
        be.finish(helper.getLevel(), false);
        helper.assertTrue(be.getUpdateTag(registries).getIntOr("core_stage", 0) == 0, "空のビーコンに触媒の色が残った");
        for (int n = 2; n <= 5; n++) {
            be.catalyst().setStackInSlot(0, new ItemStack(item("lure_catalyst_" + n)));
            helper.assertTrue(be.getUpdateTag(registries).getIntOr("core_stage", 0) == n, "投入した触媒の色が違う: " + n);
        }
        helper.succeed();
    }

    /** 部隊の個体はビーコンへ届くと叩き、ビーコンの耐久が減る。防衛戦が終わると、残った個体（複数）は引き上げる。 */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 200)
    public static void raidersStrikeTheBeacon(GameTestHelper helper) {
        LureBeaconBlockEntity be = beacon(helper);
        RuinAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = helper.absoluteVec(new Vec3(3.5, 1, 5.3));
        a.snapTo(at.x, at.y, at.z, 180, 0);
        helper.getLevel().addFreshEntity(a);
        be.adoptForTest(helper.getLevel(), a);
        // 2体目（動かない）: 終わるときに複数を引き上げても落ちないこと
        RuinAndroid b = SinguloEntities.WHIP_ANDROID.get().create(helper.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 bt = helper.absoluteVec(new Vec3(0.5, 1, 0.5));
        b.snapTo(bt.x, bt.y, bt.z, 0, 0);
        b.setNoAi(true);
        helper.getLevel().addFreshEntity(b);
        be.adoptForTest(helper.getLevel(), b);
        helper.assertTrue(a.raider() && LureBeaconBlockEntity.stillRaiding(helper.getLevel(), a), "部隊に加わらない");
        helper.succeedWhen(() -> {
            helper.assertTrue(be.integrity() < LureBeaconBlockEntity.MAX_INTEGRITY, "ビーコンを叩かない: " + be.integrity());
            be.finish(helper.getLevel(), true);
            helper.assertTrue(a.isRemoved() && b.isRemoved() && !be.active() && be.raiders().isEmpty(), "撤収しても部隊が残る");
        });
    }

    /**
     * 波は時間で来る: 前の波の敵が残っていても、近くにだれもいなくても次の波が来て、守り切った波の報酬がビーコンの報酬の枠へ出る。
     * 残った敵は降ろし直さない。撤収しても報酬は枠に残る。
     */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 200)
    public static void wavesComeOnTimerAndPayIntoTheBeacon(GameTestHelper helper) {
        LureBeaconBlockEntity be = beacon(helper);
        RuinAndroid a = SinguloEntities.WHIP_ANDROID.get().create(helper.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = helper.absoluteVec(new Vec3(0.5, 1, 0.5));
        a.snapTo(at.x, at.y, at.z, 0, 0);
        a.setNoAi(true);                                   // 動かない・倒されない: 前の波の敵が残ったまま
        helper.getLevel().addFreshEntity(a);
        be.adoptForTest(helper.getLevel(), a);
        be.setWavesForTest(helper.getLevel(), 20, false);
        helper.succeedWhen(() -> {
            helper.assertTrue(be.wave() >= 3, "時間で次の波が来ない: " + be.wave());
            helper.assertTrue(be.active() && !a.isRemoved() && be.raiders().contains(a.getUUID()), "残った敵が降ろし直された・防衛戦が止まった");
            helper.assertTrue(rewardCount(be) > 0, "守り切った波の報酬が枠に出ない");
            int paid = rewardCount(be);
            be.finish(helper.getLevel(), true);
            helper.assertTrue(!be.active() && a.isRemoved() && rewardCount(be) == paid, "撤収で報酬が消えた・部隊が残った");
            be.catalyst().setStackInSlot(0, new ItemStack(item("lure_catalyst_2")));
            helper.assertTrue(be.tryStart(helper.getLevel(), null), "撤収のあとに起動できない");
            be.finish(helper.getLevel(), true);
        });
    }

    /** 報酬の枠は取り出すだけで、いっぱいなら残りは中で待ち、取り出して空いた分だけ入る（捨てない）。 */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void rewardsWaitWhenSlotsAreFull(GameTestHelper helper) {
        LureBeaconBlockEntity be = beacon(helper);
        int slots = LureBeaconBlockEntity.REWARD_SLOTS;
        for (int i = 0; i < slots + 2; i++) {
            be.deposit(new ItemStack(Items.COBBLESTONE, 64));
        }
        helper.assertTrue(rewardCount(be) == slots * 64 && be.waitingCount() == 128, "入りきらない分が待っていない: " + be.waitingCount());
        helper.assertTrue(be.rewards().insertItem(0, new ItemStack(Items.DIRT), true).getCount() == 1, "報酬の枠に外から入れられる");
        be.rewards().extractItem(0, 64, false);
        helper.assertTrue(rewardCount(be) == slots * 64 && be.waitingCount() == 64, "空いた枠に待っている報酬が入らない: " + be.waitingCount());
        var registries = helper.getLevel().registryAccess();
        var saved = be.saveWithoutMetadata(registries);
        saved.getCompoundOrEmpty("catalyst").putInt("Size", 0);
        saved.getCompoundOrEmpty("rewards").putInt("Size", -1);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(be, saved, registries);
        helper.assertTrue(be.catalyst().getSlots() == 1 && be.catalyst().getStackInSlot(0).isEmpty()
                && be.rewards().getSlots() == slots && rewardCount(be) == slots * 64 && be.waitingCount() == 64,
                "保存された枠数が壊れていると報酬を復元できない");
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var inventory = player.getInventory();
        for (int i = 0; i < 36; i++) inventory.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        inventory.getItem(0).shrink(1);
        var menu = new LureBeaconMenu(1, inventory, be.getBlockPos(), be.catalyst(), be.rewards(),
                SyncedInts.client(LureBeaconBlockEntity.COUNT));
        menu.quickMoveStack(player, 1);
        helper.assertTrue(inventory.getItem(0).getCount() == 64 && be.waitingCount() == 63 && rewardCount(be) == slots * 64,
                "部分的なShiftクリックで報酬の待機列が補充されない");
        helper.succeed();
    }

    @GameTest(template = EMPTY, batch = BATCH)
    public static void raidReloadSkipsDamagedEntries(GameTestHelper helper) {
        var be = beacon(helper);
        var registries = helper.getLevel().registryAccess();
        be.mark(be.getBlockPos().east(), Blocks.STONE.defaultBlockState());
        var saved = be.saveWithoutMetadata(registries);
        var marks = saved.getListOrEmpty("marks");
        var broken = marks.getCompoundOrEmpty(0).copy();
        broken.getCompoundOrEmpty("state").putString("Name", "broken block name");
        marks.add(0, broken);
        var drops = new ListTag();
        var valid = new CompoundTag();
        valid.putString("kind", "blade");
        valid.putDouble("x", be.getBlockPos().getX());
        valid.putDouble("y", be.getBlockPos().getY());
        valid.putDouble("z", be.getBlockPos().getZ());
        var invalid = valid.copy();
        invalid.putDouble("x", Double.NaN);
        drops.add(invalid);
        var missing = valid.copy();
        missing.remove("z");
        drops.add(missing);
        var outsideWorld = valid.copy();
        outsideWorld.putDouble("y", Double.MAX_VALUE);
        drops.add(outsideWorld);
        drops.add(valid);
        saved.put("pending", drops);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(be, saved, registries);
        helper.assertTrue(be.marks().size() == 1 && be.marks().getFirst().state().is(Blocks.STONE), "正常な建て直しの印が残らない");
        var restored = be.saveWithoutMetadata(registries).getListOrEmpty("pending");
        helper.assertTrue(restored.size() == 1 && restored.getCompoundOrEmpty(0).getDoubleOr("x", Double.NaN) == valid.getDoubleOr("x", Double.NaN), "不正な降下座標を除外できない");
        var update = be.getUpdateTag(registries);
        marks = update.getListOrEmpty("marks");
        var template = marks.getCompoundOrEmpty(0);
        for (int i = 0; i < LureBeaconBlockEntity.MARK_LIMIT; i++) {
            var mark = template.copy();
            mark.putLong("pos", be.getBlockPos().east(i + 2).asLong());
            marks.add(mark);
        }
        marks.add(broken);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(be, update, registries);
        helper.assertTrue(be.marks().size() == LureBeaconBlockEntity.MARK_LIMIT
                && be.marks().getFirst().pos().equals(be.getBlockPos().east(2))
                && be.marks().getLast().pos().equals(be.getBlockPos().east(LureBeaconBlockEntity.MARK_LIMIT + 1)),
                "同期する印の上限を超えたとき、新しい有効な印が順番に残らない");
        helper.succeed();
    }

    @GameTest(template = EMPTY, batch = BATCH)
    public static void delayedRaidDropKeepsScheduledWave(GameTestHelper helper) {
        var be = beacon(helper);
        var level = helper.getLevel();
        var registries = level.registryAccess();
        be.start(level, 2);
        try {
            var saved = be.saveWithoutMetadata(registries);
            saved.putInt("wave", 12);
            var drop = new CompoundTag();
            var at = Vec3.atBottomCenterOf(be.getBlockPos().east());
            drop.putDouble("x", at.x);
            drop.putDouble("y", at.y);
            drop.putDouble("z", at.z);
            drop.putString("kind", "blade");
            drop.putInt("role", RaidWaves.ROLE_NORMAL);
            drop.putInt("origin_wave", 2);
            drop.putLong("land", level.getGameTime());
            var drops = new ListTag();
            drops.add(drop);
            saved.put("pending", drops);
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(be, saved, registries);
            helper.assertTrue(be.saveWithoutMetadata(registries).getListOrEmpty("pending").getCompoundOrEmpty(0).getIntOr("origin_wave", 0) == 2,
                    "Persist the scheduled wave");
            LureBeaconBlockEntity.serverTick(level, be.getBlockPos(), be.getBlockState(), be);
            helper.assertTrue(be.raiders().size() == 1, "Track the arriving raider");
            Entity spawned = level.getEntity(be.raiders().iterator().next());
            helper.assertTrue(spawned instanceof Raider raider && Math.abs(raider.raidAttack() - RaidWaves.attackFactor(2, 2)) < 1.0e-5,
                    "Use the scheduled wave's attack scaling for a late arrival");
        } finally {
            be.finish(level, true);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY, batch = BATCH)
    public static void retreatDuringPodLaunch(GameTestHelper helper) {
        restartDuringDrop(helper, RaidWaves.ROLE_NORMAL);
    }

    @GameTest(template = EMPTY, batch = BATCH)
    public static void retreatDuringCarrierArrival(GameTestHelper helper) {
        restartDuringDrop(helper, RaidWaves.ROLE_CARRIER);
    }

    private static void restartDuringDrop(GameTestHelper helper, int role) {
        var be = beacon(helper);
        var level = helper.getLevel();
        be.start(level, 2);
        var saved = be.saveWithoutMetadata(level.registryAccess());
        var drop = new CompoundTag();
        var at = Vec3.atBottomCenterOf(be.getBlockPos().east());
        drop.putDouble("x", at.x);
        drop.putDouble("y", at.y);
        drop.putDouble("z", at.z);
        drop.putString("kind", "blade");
        drop.putInt("role", role);
        drop.putLong("land", level.getGameTime());
        var drops = new ListTag();
        drops.add(drop);
        saved.put("pending", drops);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(be, saved, level.registryAccess());
        var oldSession = be.session();
        var arrivals = new ArrayList<Entity>();
        Consumer<EntityJoinLevelEvent> restart = event -> {
            var entity = event.getEntity();
            if (event.getLevel() != level || entity.getX() != at.x || entity.getZ() != at.z) return;
            if (!(entity instanceof DropPod) && !(entity instanceof Raider)) return;
            arrivals.add(entity);
            if (be.session() == oldSession) {
                be.finish(level, true);
                be.start(level, 2);
            }
        };
        NeoForge.EVENT_BUS.addListener(restart);
        try {
            LureBeaconBlockEntity.serverTick(level, be.getBlockPos(), be.getBlockState(), be);
            helper.assertTrue(be.active() && be.session() != oldSession && arrivals.size() == 1 && arrivals.getFirst().isRemoved(),
                    "撤収した防衛戦の降下が、新しい防衛戦に残った");
        } finally {
            NeoForge.EVENT_BUS.unregister(restart);
            be.finish(level, true);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY, batch = BATCH + "_limit")
    public static void raidReservesRoomForPassengerAndCommander(GameTestHelper helper) {
        var be = beacon(helper);
        var level = helper.getLevel();
        be.start(level, 5);
        var registries = level.registryAccess();
        var saved = be.saveWithoutMetadata(registries);
        saved.putInt("wave", 19);
        saved.putLong("next_wave_at", level.getGameTime());
        var drops = saved.getListOrEmpty("pending");
        for (int i = 0; i < 59; i++) {
            var drop = new net.minecraft.nbt.CompoundTag();
            drop.putDouble("x", be.getBlockPos().getX());
            drop.putDouble("y", be.getBlockPos().getY());
            drop.putDouble("z", be.getBlockPos().getZ());
            drop.putString("kind", "blade");
            drop.putInt("role", i == 0 ? RaidWaves.ROLE_CARRIER : RaidWaves.ROLE_NORMAL);
            drop.putLong("land", level.getGameTime() + 1_000);
            drops.add(drop);
        }
        saved.put("pending", drops);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(be, saved, registries);
        LureBeaconBlockEntity.serverTick(level, be.getBlockPos(), be.getBlockState(), be);
        be.reinforce(level, 0, 5);
        var queued = be.saveWithoutMetadata(registries).getListOrEmpty("pending");
        helper.assertTrue(queued.size() == 63 && queued.getCompoundOrEmpty(62).getIntOr("role", -1) == RaidWaves.ROLE_COMMANDER,
                "運び手・同乗兵・指揮官を含めて64体の枠を予約できない");
        be.finish(level, true);
        helper.succeed();
    }

    /** 設置できる高さの上限にある足場へ降りるときは、足もとの座標だけが範囲の外に出る。それでも待ち続けずに降りる。 */
    @GameTest(template = EMPTY, batch = BATCH + "_ceiling")
    public static void troopsLandOnTheBuildLimit(GameTestHelper helper) {
        var be = beacon(helper);
        var level = helper.getLevel();
        be.start(level, 2);
        var registries = level.registryAccess();
        var saved = be.saveWithoutMetadata(registries);
        var drop = new net.minecraft.nbt.CompoundTag();
        drop.putDouble("x", be.getBlockPos().getX() + 0.5);
        drop.putDouble("y", level.getMaxY() + 1);
        drop.putDouble("z", be.getBlockPos().getZ() + 0.5);
        drop.putString("kind", "blade");
        drop.putInt("role", RaidWaves.ROLE_NORMAL);
        drop.putLong("land", level.getGameTime());
        var drops = new net.minecraft.nbt.ListTag();
        drops.add(drop);
        saved.put("pending", drops);
        saved.putLong("next_wave_at", level.getGameTime() + 10_000);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(be, saved, registries);
        helper.assertTrue(be.pendingDrops() == 1, "降下待ちの部隊を読み込めない");
        LureBeaconBlockEntity.serverTick(level, be.getBlockPos(), be.getBlockState(), be);
        int waiting = be.pendingDrops(), landed = be.raiders().size();
        be.finish(level, true);
        helper.assertTrue(waiting == 0 && landed == 1, "高さの上限へ降りる部隊が降りてこない: 待機 " + waiting + "、着地 " + landed);
        helper.succeed();
    }

    /** 落ちる場所の予告（光の柱）は、ビーコンの見た目の同期で手元へ届き、降りると消える。 */
    @GameTest(template = EMPTY, batch = BATCH + "_warn")
    public static void dropWarningsReachTheClient(GameTestHelper helper) {
        var be = beacon(helper);
        var level = helper.getLevel();
        be.start(level, 2);
        var registries = level.registryAccess();
        var saved = be.saveWithoutMetadata(registries);
        var drops = new net.minecraft.nbt.ListTag();
        for (int i = 0; i < 2; i++) {
            var drop = new net.minecraft.nbt.CompoundTag();
            drop.putDouble("x", be.getBlockPos().getX() + 0.5 + i);
            drop.putDouble("y", be.getBlockPos().getY());
            drop.putDouble("z", be.getBlockPos().getZ() + 0.5);
            drop.putString("kind", "blade");
            drop.putInt("role", i == 0 ? RaidWaves.ROLE_COMMANDER : RaidWaves.ROLE_NORMAL);
            drop.putLong("land", level.getGameTime() + 1_000 + i);
            drops.add(drop);
        }
        saved.put("pending", drops);
        saved.putLong("next_wave_at", level.getGameTime() + 10_000);
        be.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, registries, saved));
        var tag = be.getUpdateTag(registries);
        var client = new LureBeaconBlockEntity(be.getBlockPos(), be.getBlockState());
        client.handleUpdateTag(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, registries, tag));
        var warnings = client.warnings();
        helper.assertTrue(warnings.size() == 2 && warnings.get(0).commander() && !warnings.get(1).commander()
                        && warnings.get(1).land() == level.getGameTime() + 1_001
                        && warnings.get(1).at().x == be.getBlockPos().getX() + 1.5,
                "落ちる場所の予告が手元へ届かない: " + warnings);
        be.finish(level, true);
        client.handleUpdateTag(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, registries, be.getUpdateTag(registries)));
        helper.assertTrue(client.warnings().isEmpty(), "防衛戦が終わっても予告が残る");
        helper.succeed();
    }

    /**
     * 役: 1波目は架橋係とふつうの部隊。2波目から破砕型と運び手のドローン、3波目から狩り手のドローン。特別な役は先頭に並ぶ
     * （同時に出る数の上限で削られない）。指揮官は指揮官の波の最後の1体。
     */
    @GameTest(template = EMPTY)
    public static void raidRolesMixBreakersAndDrones(GameTestHelper helper) {
        helper.assertTrue(RaidWaves.role(2, 1, 0) == RaidWaves.ROLE_BUILDER, "1波目の先頭が架橋係でない");
        for (int i = 1; i < RaidWaves.count(2, 1); i++) {
            helper.assertTrue(RaidWaves.role(2, 1, i) == RaidWaves.ROLE_NORMAL, "1波目にふつうでない役がいる: " + i);
        }
        helper.assertTrue(RaidWaves.role(2, 2, 0) == RaidWaves.ROLE_BREAKER && RaidWaves.role(2, 2, 1) == RaidWaves.ROLE_BUILDER
                && RaidWaves.role(2, 2, 2) == RaidWaves.ROLE_CARRIER && RaidWaves.role(2, 2, 3) == RaidWaves.ROLE_NORMAL,
                "2波目の先頭が破砕型・架橋係・運び手でない");
        helper.assertTrue(RaidWaves.role(2, 3, 2) == RaidWaves.ROLE_CARRIER && RaidWaves.role(2, 3, 3) == RaidWaves.ROLE_DRONE
                && RaidWaves.role(2, 3, 4) == RaidWaves.ROLE_RUNNER, "3波目に運び手と狩り手が並ばない");
        // 深い波でも、ドローンは同時に出る数の上限（1人で64）より前に並ぶ
        int wave = 30, drones = 0;
        for (int i = 0; i < RaidWaves.concurrent(1); i++) {
            int role = RaidWaves.role(5, wave, i);
            if (role == RaidWaves.ROLE_DRONE || role == RaidWaves.ROLE_CARRIER) drones++;
        }
        helper.assertTrue(drones == RaidWaves.drones(wave) + RaidWaves.carriers(wave), "上限で削られるドローンがいる: " + drones);
        int last = RaidWaves.count(2, 5) - 1;
        helper.assertTrue(RaidWaves.role(2, 5, last) == RaidWaves.ROLE_COMMANDER && RaidWaves.role(2, 5, last - 1) != RaidWaves.ROLE_COMMANDER,
                "指揮官の波の最後が指揮官でない");
        helper.assertTrue(RaidWaves.breakers(30) == 4 && RaidWaves.drones(40) == 4 && RaidWaves.carriers(40) == 4
                && RaidWaves.builders(40) == 3, "破砕型・ドローン・架橋係の上限が違う");
        helper.assertTrue(RaidWaves.BREAKER_SPEED > 0, "破砕型がふつうの型より遅い");
        helper.succeed();
    }

    /**
     * 報酬表: 戦術複合材が出る（控えめに）。ボスの素材（融合回路・精密アクチュエーター・クリスタルメモリ）は出ない。
     * 守りの設備の素材は、1回引くごとに数 % だけ出る。
     */
    @GameTest(template = EMPTY)
    public static void rewardsAreCompositeNotBossParts(GameTestHelper helper) {
        var level = helper.getLevel();
        var params = new net.minecraft.world.level.storage.loot.LootParams.Builder(level)
                .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, helper.absoluteVec(Vec3.ZERO))
                .create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.CHEST);
        List<Item> boss = List.of(item("fusion_circuit"), item("precision_actuator"), item("crystal_memory"));
        List<Item> defense = List.of(item("particle_focus_lens"), item("gravity_well_core"), item("regenerative_plating"), item("jamming_signal_core"));
        int draws = 2000;
        for (int stage = RaidWaves.MIN_STAGE; stage <= RaidWaves.MAX_STAGE; stage++) {
            var table = level.getServer().reloadableRegistries().getLootTable(net.minecraft.resources.ResourceKey.create(
                    net.minecraft.core.registries.Registries.LOOT_TABLE, Singulo.id("raid/stage_" + stage)));
            int composite = 0, rare = 0;
            for (int i = 0; i < draws; i++) {
                for (ItemStack st : table.getRandomItems(params)) {
                    helper.assertFalse(boss.contains(st.getItem()), "防衛戦の報酬にボスの素材が出る: " + st);
                    if (st.is(item("tactical_composite"))) composite++;
                    if (defense.contains(st.getItem())) rare++;
                }
            }
            // 1回あたり 3〜12% で1個（装備は消耗しないので控えめ）
            helper.assertTrue(composite > draws / 100 && composite < draws / 5, "段階" + stage + "の戦術複合材の量が違う: " + composite);
            helper.assertTrue(rare > 0 && rare < draws / 12, "段階" + stage + "の守りの素材の出方が違う: " + rare);
        }
        helper.succeed();
    }

    /**
     * 高脅威の誘引触媒: 段階は同じで、起動すると高脅威の防衛戦になる（保存される）。報酬表は遺構の素材が約2倍、守りの素材が
     * 多く、戦術複合材は同じくらい（使い道として減るように）。
     */
    @GameTest(template = EMPTY, batch = BATCH + "_threat")
    public static void threatCatalystsHardenTheForce(GameTestHelper helper) {
        ItemStack hard = new ItemStack(item("high_threat_lure_catalyst_4"));
        helper.assertTrue(LureBeaconBlockEntity.stageOf(hard) == 4 && LureBeaconBlockEntity.threatOf(hard), "高脅威の触媒の段階が違う");
        helper.assertFalse(LureBeaconBlockEntity.threatOf(new ItemStack(item("lure_catalyst_4"))), "ふつうの触媒が高脅威になる");
        helper.assertTrue(RaidWaves.THREAT_HEALTH > 1 && RaidWaves.THREAT_ATTACK > 1, "高脅威の部隊が強くならない");
        helper.assertTrue(LureBeaconBlockEntity.barColor(0, true) == net.minecraft.world.BossEvent.BossBarColor.BLUE
                && LureBeaconBlockEntity.barColor(3, true) == net.minecraft.world.BossEvent.BossBarColor.PURPLE
                && LureBeaconBlockEntity.barColor(3, false) == net.minecraft.world.BossEvent.BossBarColor.RED, "ボスバーの色が違う");

        LureBeaconBlockEntity be = beacon(helper);
        helper.assertTrue(be.catalyst().isItemValid(0, hard), "高脅威の触媒が枠に入らない");
        be.catalyst().setStackInSlot(0, hard.copy());
        helper.assertTrue(be.tryStart(helper.getLevel(), null), "高脅威の触媒で起動しない");
        helper.assertTrue(be.active() && be.stage() == 4 && be.threat() && be.catalyst().getStackInSlot(0).isEmpty(), "高脅威の起動の状態が違う");
        var registries = helper.getLevel().registryAccess();
        helper.assertTrue(be.saveWithoutMetadata(registries).getBooleanOr("threat", false), "高脅威が保存されない");
        be.finish(helper.getLevel(), true);
        be.catalyst().setStackInSlot(0, new ItemStack(item("lure_catalyst_4")));
        helper.assertTrue(be.tryStart(helper.getLevel(), null) && !be.threat(), "ふつうの触媒でも高脅威のまま");
        be.finish(helper.getLevel(), true);

        var level = helper.getLevel();
        var params = new net.minecraft.world.level.storage.loot.LootParams.Builder(level)
                .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, helper.absoluteVec(Vec3.ZERO))
                .create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.CHEST);
        List<Item> defense = List.of(item("particle_focus_lens"), item("gravity_well_core"), item("regenerative_plating"), item("jamming_signal_core"));
        int draws = 3000;
        for (int stage = RaidWaves.MIN_STAGE; stage <= RaidWaves.MAX_STAGE; stage++) {
            int[] normal = new int[3], threat = new int[3];   // 遺構の素材の山の数、守りの素材、戦術複合材
            for (String name : List.of("raid/stage_", "raid/threat_")) {
                int[] out = name.equals("raid/stage_") ? normal : threat;
                var table = level.getServer().reloadableRegistries().getLootTable(net.minecraft.resources.ResourceKey.create(
                        net.minecraft.core.registries.Registries.LOOT_TABLE, Singulo.id(name + stage)));
                for (int i = 0; i < draws; i++) {
                    for (ItemStack st : table.getRandomItems(params, 7919L * stage + i)) {   // 種を固定する: 毎回ちがう抽選だと、まれに個数の幅を外れる
                        if (defense.contains(st.getItem())) out[1]++;
                        else if (st.is(item("tactical_composite"))) out[2]++;
                        else out[0]++;
                    }
                }
            }
            helper.assertTrue(threat[0] > normal[0] * 17 / 10 && threat[0] < normal[0] * 23 / 10,
                    "段階" + stage + "の高脅威で遺構の素材が約2倍にならない: " + normal[0] + " → " + threat[0]);
            helper.assertTrue(threat[1] > normal[1] * 13 / 10, "段階" + stage + "の高脅威で守りの素材が増えない: " + normal[1] + " → " + threat[1]);
            helper.assertTrue(threat[2] < normal[2] * 3 / 2 + 10 && threat[2] > normal[2] / 2 - 10,
                    "段階" + stage + "の高脅威で戦術複合材の量が変わった: " + normal[2] + " → " + threat[2]);
        }
        helper.succeed();
    }

    /**
     * 星界の誘引触媒（0.26.0）: 段階5の高脅威で、天文観測所で銀河の5つの形と重力波を記録するまで起動できない（触媒は使わない）。
     * 起動すると星界の防衛戦になり（保存される・記録に残る）、どの波ももう1方向から来て、ボスバーは白。報酬表は高脅威より遺構の素材が多く、
     * 星屑が出る。宇宙の記録はワールド全体のものなので、別の組で動かす。
     */
    @GameTest(template = EMPTY, batch = BATCH + "_stellar")
    public static void stellarCatalystNeedsSpaceRecords(GameTestHelper helper) throws ReflectiveOperationException {
        ItemStack star = new ItemStack(item(LureBeaconBlockEntity.STELLAR_CATALYST));
        helper.assertTrue(LureBeaconBlockEntity.stageOf(star) == 5 && LureBeaconBlockEntity.threatOf(star) && LureBeaconBlockEntity.stellarOf(star),
                "星界の触媒の段階が違う");
        helper.assertFalse(LureBeaconBlockEntity.stellarOf(new ItemStack(item("high_threat_lure_catalyst_5"))), "高脅威の触媒が星界になる");
        helper.assertTrue("stellar_records".equals(LureBeaconBlockEntity.problem(LureBeaconBlockEntity.IDLE, 5, true, false, true)),
                "記録が足りないわけを出さない");
        helper.assertTrue(RaidWaves.STELLAR_HEALTH > 1 && RaidWaves.STELLAR_ATTACK > 1, "星界の部隊が強くならない");
        RandomSource random = RandomSource.create(7);
        helper.assertTrue(RaidWaves.directions(1, random, true).size() == 2 && RaidWaves.directions(9, random, true).size() == 4
                && RaidWaves.directions(9, random, false).size() == 3, "星界の波の方向の数が違う");
        helper.assertTrue(LureBeaconBlockEntity.barColor(3, true, true) == net.minecraft.world.BossEvent.BossBarColor.WHITE
                && LureBeaconBlockEntity.barColor(0, true, true) == net.minecraft.world.BossEvent.BossBarColor.BLUE, "星界のボスバーの色が違う");

        // 記録がそろっていなければ起動せず、触媒も残る（形は4つと重力波だけ）
        int fourForms = 0b01111 | (1 << io.github.genichimaruo.singulo.astro.SpaceRecords.GRAVITY_WAVE);
        var records = AstroGameTests.withRecords(helper, fourForms);
        LureBeaconBlockEntity be = beacon(helper);
        helper.assertTrue(be.catalyst().isItemValid(0, star), "星界の触媒が枠に入らない");
        be.catalyst().setStackInSlot(0, star.copy());
        helper.assertFalse(be.tryStart(helper.getLevel(), null), "記録が足りないのに星界の防衛戦が始まった");
        helper.assertTrue(!be.active() && be.catalyst().getStackInSlot(0).getCount() == 1, "起動できなかったのに触媒を使った");

        // 5つの形と重力波がそろうと起動できる
        records.add(4);
        helper.assertTrue(records.stellarReady(), "5つの形と重力波でそろわない");
        helper.assertTrue(be.tryStart(helper.getLevel(), null), "記録がそろっても星界の防衛戦が始まらない");
        helper.assertTrue(be.active() && be.stage() == 5 && be.threat() && be.stellar() && be.catalyst().getStackInSlot(0).isEmpty(),
                "星界の起動の状態が違う");
        var registries = helper.getLevel().registryAccess();
        CompoundTag saved = be.saveWithFullMetadata(registries);
        helper.assertTrue(saved.getBooleanOr("stellar", false) && saved.getBooleanOr("threat", false), "星界が保存されない");
        var loaded = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(helper.absolutePos(BEACON), helper.getBlockState(BEACON),
                saved, registries);
        helper.assertTrue(loaded instanceof LureBeaconBlockEntity l && l.stellar() && l.threat(), "保存した星界を読めない");
        be.finish(helper.getLevel(), true);
        var history = be.raidLog().history;
        helper.assertTrue(!history.isEmpty() && history.get(history.size() - 1).stellar(), "記録に星界が残らない");
        // ふつうの高脅威では星界にならない
        be.catalyst().setStackInSlot(0, new ItemStack(item("high_threat_lure_catalyst_5")));
        helper.assertTrue(be.tryStart(helper.getLevel(), null) && be.threat() && !be.stellar(), "高脅威の触媒でも星界のまま");
        be.finish(helper.getLevel(), true);
        // 古い記録（stellar のない）は星界でない
        helper.assertFalse(new io.github.genichimaruo.singulo.raid.RaidLog.Run(5, true, 3, 0, 0, 0).stellar(), "古い記録が星界になる");

        // 報酬表: 遺構の素材は高脅威より多く、星屑が出る
        var level = helper.getLevel();
        var params = new net.minecraft.world.level.storage.loot.LootParams.Builder(level)
                .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, helper.absoluteVec(Vec3.ZERO))
                .create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.CHEST);
        int draws = 2000;
        int[] threat = new int[2], stellar = new int[2];   // 遺構の素材などの山の数、星屑
        for (String name : List.of("raid/threat_5", "raid/stellar")) {
            int[] out = name.equals("raid/stellar") ? stellar : threat;
            var table = level.getServer().reloadableRegistries().getLootTable(net.minecraft.resources.ResourceKey.create(
                    net.minecraft.core.registries.Registries.LOOT_TABLE, Singulo.id(name)));
            for (int i = 0; i < draws; i++) {
                for (ItemStack st : table.getRandomItems(params)) {
                    if (st.is(item("stardust"))) out[1]++;
                    else out[0]++;
                }
            }
        }
        helper.assertTrue(stellar[0] > threat[0] * 13 / 10, "星界で遺構の素材が増えない: " + threat[0] + " → " + stellar[0]);
        helper.assertTrue(threat[1] == 0 && stellar[1] > draws / 4 && stellar[1] < draws * 9 / 20, "星屑の出方が違う: " + stellar[1]);
        helper.succeed();
    }

    /** 隠し型: 段階4は10波目、段階5は6波目から少しずつ混ざる（35% まで）。段階2・3と、それより前の波には出ない。 */
    @GameTest(template = EMPTY)
    public static void hiddenAndroidsJoinDeepWaves(GameTestHelper helper) {
        helper.assertTrue(RaidWaves.hiddenChance(2, 50) == 0 && RaidWaves.hiddenChance(3, 50) == 0, "段階2・3に隠し型が出る");
        helper.assertTrue(RaidWaves.hiddenChance(4, 9) == 0 && RaidWaves.hiddenChance(4, 10) > 0, "段階4の出始めが10波目でない");
        helper.assertTrue(RaidWaves.hiddenChance(5, 5) == 0 && RaidWaves.hiddenChance(5, 6) > 0, "段階5の出始めが6波目でない");
        helper.assertTrue(RaidWaves.hiddenChance(5, 7) > RaidWaves.hiddenChance(5, 6) && RaidWaves.hiddenChance(5, 99) == 0.35,
                "隠し型の割合が増えない・上限が違う");
        var random = net.minecraft.util.RandomSource.create(7);
        int early = 0, deep = 0;
        for (int i = 0; i < 400; i++) {
            if (RaidWaves.kind(4, 9, i, random).origin == io.github.genichimaruo.singulo.android.AndroidKind.Origin.HIDDEN) early++;
            if (RaidWaves.kind(5, 20, i, random).origin == io.github.genichimaruo.singulo.android.AndroidKind.Origin.HIDDEN) deep++;
        }
        helper.assertTrue(early == 0 && deep > 60 && deep < 220, "隠し型の混ざり方が違う: " + early + ", " + deep);
        helper.succeed();
    }

    /** 壊せる区画: ビーコンから水平に半径まで（上下も同じ）。半径は 16〜48 で、防衛戦の間は変えられない。 */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void breakableZoneFollowsTheRadius(GameTestHelper helper) {
        LureBeaconBlockEntity be = beacon(helper);
        BlockPos c = helper.absolutePos(BEACON);
        be.setZoneRadius(16);
        helper.assertTrue(be.inZone(c.offset(16, 0, 0)) && be.inZone(c.offset(0, -16, 11)), "区画の内側が外になっている");
        helper.assertTrue(!be.inZone(c.offset(17, 0, 0)) && !be.inZone(c.offset(12, 0, 12)) && !be.inZone(c.above(17)), "区画の外が内になっている");
        be.setZoneRadius(4);
        helper.assertTrue(be.zoneRadius() == LureBeaconBlockEntity.ZONE_MIN, "半径の下限が効かない: " + be.zoneRadius());
        be.start(helper.getLevel(), 2);
        be.setZoneRadius(40);
        helper.assertTrue(be.zoneRadius() == LureBeaconBlockEntity.ZONE_MIN, "防衛戦の間に半径が変わった");
        be.finish(helper.getLevel(), true);
        helper.succeed();
    }

    /** 工場モニターの報告と、プログラムが読む近くの防衛戦: 起動前は待機で見つからず、起動すると稼働で見つかり、撤収で消える。 */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void monitorAndProgramsSeeTheDefense(GameTestHelper helper) {
        LureBeaconBlockEntity be = beacon(helper);
        var level = helper.getLevel();
        var near = Vec3.atCenterOf(be.getBlockPos()).add(1, 0, 0);
        helper.assertTrue(be.report().state() == io.github.genichimaruo.singulo.machine.MachineReport.State.IDLE, "起動前が待機でない");
        helper.assertTrue(LureBeaconBlockEntity.activeNear(level, near) != be, "起動前に防衛戦が見つかった");
        be.start(level, 2);
        var report = be.report();
        helper.assertTrue(report.state() == io.github.genichimaruo.singulo.machine.MachineReport.State.RUN, "防衛戦が稼働と出ない: " + report.state());
        helper.assertTrue(report.details().size() == 3 && report.maxProgress() == LureBeaconBlockEntity.MAX_INTEGRITY, "耐久と次の波が報告にない");
        helper.assertTrue(LureBeaconBlockEntity.activeNear(level, near) == be, "近くの防衛戦が見つからない");
        helper.assertTrue(LureBeaconBlockEntity.activeNear(level, near.add(LureBeaconBlockEntity.PARTICIPATION, 0, 0)) != be, "範囲の外で防衛戦が見つかった");
        be.finish(level, true);
        helper.assertTrue(LureBeaconBlockEntity.activeNear(level, near) != be, "撤収しても防衛戦が残っている");
        helper.succeed();
    }

    /**
     * 通常兵も破砕型もガラスとチェストを壊せる。壊した物は中身ごと持ち去り、元の場所に建て直しの印が付く。
     * 起動した人以外に倒されると、持ち去った物はビーコンの枠へ戻る（中身ごと）。
     */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 100)
    public static void breakersCarryOffContainersWithTheirContents(GameTestHelper helper) {
        LureBeaconBlockEntity be = beacon(helper);
        var level = helper.getLevel();
        BlockPos glass = new BlockPos(1, 1, 1), chest = new BlockPos(5, 1, 5);
        helper.setBlock(glass, Blocks.GLASS);
        helper.setBlock(chest, Blocks.CHEST);
        var box = helper.getBlockEntity(chest, net.minecraft.world.level.block.entity.ChestBlockEntity.class);
        box.setItem(0, new ItemStack(Items.DIAMOND, 5));
        RuinAndroid grunt = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        RuinAndroid breaker = SinguloEntities.AXE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        for (RuinAndroid a : List.of(grunt, breaker)) {
            Vec3 at = helper.absoluteVec(new Vec3(3.5, 1, 0.5));
            a.snapTo(at.x, at.y, at.z, 0, 0);
            a.setNoAi(true);
            level.addFreshEntity(a);
            be.adoptForTest(level, a);
        }
        breaker.setRaidBreaker(true);
        helper.assertTrue(RaidBreach.mayBreak(level, grunt, be, helper.absolutePos(glass)), "ふつうの部隊がガラスを壊せない");
        helper.assertTrue(RaidBreach.mayBreak(level, grunt, be, helper.absolutePos(chest)), "ふつうの部隊がチェストを壊せない");
        helper.assertFalse(RaidBreach.mayBreak(level, breaker, be, helper.absolutePos(BEACON)), "ビーコン自体を壊せる");
        helper.assertTrue(RaidBreach.mayBreak(level, breaker, be, helper.absolutePos(chest)), "破砕型がチェストを壊せない");
        RaidBreach.breakAndCarry(level, breaker, be, helper.absolutePos(chest));
        helper.assertBlockNotPresent(Blocks.CHEST, chest);
        helper.assertTrue(breaker.raidLoot().size() == 1 && breaker.raidLoot().get(0).is(Items.CHEST)
                && breaker.raidLoot().get(0).has(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA), "チェストを中身ごと持ち去らない");
        helper.assertTrue(be.marks().size() == 1 && be.marks().get(0).state().is(Blocks.CHEST), "建て直しの印が付かない");
        // 部隊のホログラムの足場は、削られても印を付けない（建て直す物ではない）
        BlockPos holo = new BlockPos(3, 1, 5);
        helper.setBlock(holo, SinguloBlocks.RAID_HOLOGRAM.get());
        helper.assertTrue(RaidBreach.breakAndCarry(level, grunt, be, helper.absolutePos(holo)), "ホログラムの足場を壊せない");
        helper.assertBlockNotPresent(SinguloBlocks.RAID_HOLOGRAM.get(), holo);
        helper.assertTrue(be.marks().size() == 1 && grunt.raidLoot().isEmpty(), "ホログラムの足場に建て直しの印が付いた・持ち去った");
        breaker.kill(level);                                   // 起動した人以外（だれでもない）に倒された: ビーコンの枠へ
        helper.assertTrue(breaker.raidLoot().isEmpty(), "倒しても持ち去った物が残る");
        boolean back = false;
        for (int i = 0; i < be.rewards().getSlots(); i++) {
            ItemStack st = be.rewards().getStackInSlot(i);
            back |= st.is(Items.CHEST) && st.has(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA);
        }
        helper.assertTrue(back, "取り返したチェストがビーコンの枠に入らない");
        helper.setBlock(glass, Blocks.POTTED_DANDELION);
        helper.assertTrue(RaidBreach.breakAndCarry(level, grunt, be, helper.absolutePos(glass))
                && grunt.raidLoot().stream().anyMatch(s -> s.is(Items.FLOWER_POT))
                && grunt.raidLoot().stream().anyMatch(s -> s.is(Items.DANDELION)), "植木鉢か中の花が失われた");
        helper.setBlock(glass, Blocks.POTTED_DANDELION);
        helper.setBlock(chest, Blocks.CHEST);              // 置き直すと印は消える
        helper.succeedWhen(() -> helper.assertTrue(be.marks().isEmpty(), "置き直しても印が消えない"));
    }

    @GameTest(template = EMPTY, batch = BATCH)
    public static void troopsRespectSurvivalMiningRules(GameTestHelper helper) {
        var be = beacon(helper);
        var level = helper.getLevel();
        var grunt = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        var pos = new BlockPos(1, 1, 1);
        var absolute = helper.absolutePos(pos);
        grunt.snapTo(Vec3.atCenterOf(absolute.above()));
        be.adoptForTest(level, grunt);
        for (var block : List.of(Blocks.STONE, Blocks.OBSIDIAN, SinguloBlocks.GENESIS_CORE.get(), SinguloBlocks.RAID_HOLOGRAM.get())) {
            helper.setBlock(pos, block);
            helper.assertTrue(RaidBreach.mayBreak(level, grunt, be, absolute), "採掘できない: " + block);
        }
        var hull = SinguloBlocks.PRESSURE_HULL.get().defaultBlockState();
        helper.setBlock(pos, hull.setValue(PressureHullBlock.SEALED, true));
        helper.assertFalse(RaidBreach.mayBreak(level, grunt, be, absolute), "封印中の耐圧殻を壊せる");
        helper.setBlock(pos, hull);
        helper.assertTrue(RaidBreach.mayBreak(level, grunt, be, absolute), "封印解除後の耐圧殻を壊せない");
        helper.setBlock(pos, Blocks.BEDROCK);
        helper.assertFalse(RaidBreach.breakAndCarry(level, grunt, be, absolute), "岩盤を壊せる");
        helper.assertBlockPresent(Blocks.BEDROCK, pos);
        be.finish(level, true);
        helper.succeed();
    }

    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 120)
    public static void raidersShareOneGlassWall(GameTestHelper h) {
        var beacon = beacon(h);
        var level = h.getLevel();
        BlockPos wall = new BlockPos(1, 1, 3);
        h.setBlock(wall, Blocks.GLASS);
        var miners = new java.util.ArrayList<RuinAndroid>();
        for (int i = 0; i < 2; i++) {
            var a = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            a.snapTo(h.absoluteVec(new Vec3(0.5, 1, 3.5)));
            a.setNoAi(true);
            level.addFreshEntity(a);
            beacon.adoptForTest(level, a);
            miners.add(a);
        }
        h.runAfterDelay(25, () -> {
            var goals = new java.util.ArrayList<io.github.genichimaruo.singulo.raid.RaidBreachGoal>();
            for (var a : miners) {
                a.tickCount -= a.tickCount % 5;
                var goal = new io.github.genichimaruo.singulo.raid.RaidBreachGoal(a);
                goal.forceStuckForTest();
                h.assertTrue(goal.canUse(), "ガラスを採掘対象に選ばない");
                goal.start();
                h.assertTrue(a.state() == RuinAndroid.STATE_MINING, "採掘モーションにならない");
                goals.add(goal);
            }
            int total = RaidBreach.breakTicks(level, h.absolutePos(wall));
            for (int tick = 0; tick < (total + 1) / 2; tick++) goals.forEach(g -> g.tick());
            h.assertBlockNotPresent(Blocks.GLASS, wall);
            h.assertTrue(miners.stream().mapToInt(a -> a.raidLoot().size()).sum() == 1, "壁の持ち去りが重複した");
            goals.forEach(g -> g.stop());
            // A single breaker keeps working while it has a combat target and finishes just as fast.
            h.setBlock(wall, Blocks.GLASS);
            var breaker = miners.get(0);
            breaker.setRaidBreaker(true);
            h.assertTrue(breaker.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE) >= 0.85,
                    "破砕型のノックバック耐性がない");
            breaker.setTarget(miners.get(1));
            var breach = goals.get(0);
            h.assertTrue(breach.canUse(), "破砕型が壁より反撃を優先した");
            breach.start();
            for (int tick = 0; tick < total / 2; tick++) {
                if (!breach.canContinueToUse()) break;
                breach.tick();
            }
            h.assertBlockNotPresent(Blocks.GLASS, wall);
            breach.stop();
            // A combat target is visible through the gate glass but unreachable through barrier glass behind it.
            var grunt = miners.get(1);
            breaker.snapTo(h.absoluteVec(new Vec3(3.5, 1, 3.5)));
            grunt.setTarget(breaker);
            var gate = SinguloBlocks.ANDROID_GATE_GLASS.get();
            var barrier = SinguloBlocks.ANDROID_BARRIER_GLASS_PATTERNED.get();
            h.setBlock(wall.above(), gate);
            var goal = goals.get(1);
            h.assertFalse(goal.canUse(), "護衛に届くのに透過ガラスを掘ろうとした");
            var blocking = wall.offset(1, 1, 0);
            h.setBlock(blocking, barrier);
            h.assertTrue(goal.canUse(), "護衛との間にある遮断ガラスを無視した");
            goal.start();
            int ticks = RaidBreach.breakTicks(level, h.absolutePos(blocking));
            for (int tick = 0; tick < ticks; tick++) goal.tick();
            h.assertBlockNotPresent(barrier, blocking);
            h.assertBlockPresent(gate, wall.above());
            goal.stop();
            beacon.finish(level, true);
            h.succeed();
        });
    }

    private static LureBeaconBlockEntity tacticArena(GameTestHelper h, BlockPos beaconPos) {
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) {
            for (int y = 0; y < beaconPos.getY(); y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        }
        h.setBlock(beaconPos, SinguloBlocks.LURE_BEACON.get());
        return h.getBlockEntity(beaconPos, LureBeaconBlockEntity.class);
    }

    private static RuinAndroid deploy(GameTestHelper h, LureBeaconBlockEntity beacon, int y, int role) {
        var a = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        a.snapTo(h.absoluteVec(new Vec3(0.5, y, 3.5)));
        a.setRaidTactic(role);
        a.setRaidBuilder(role == RaidWaves.ROLE_CLIMBER);
        h.getLevel().addFreshEntity(a);
        beacon.adoptForTest(h.getLevel(), a);
        return a;
    }

    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 600)
    public static void raiderTunnelsUnderFlatApproach(GameTestHelper h) {
        var beacon = tacticArena(h, new BlockPos(6, 3, 3));
        deploy(h, beacon, 3, RaidWaves.ROLE_TUNNELER);
        h.succeedWhen(() -> {
            h.assertTrue(beacon.marks().stream().anyMatch(m -> m.pos().getY() < beacon.getBlockPos().getY()), "地面を掘らなかった");
            h.assertTrue(beacon.integrity() < LureBeaconBlockEntity.MAX_INTEGRITY, "掘削後にビーコンに届かない");
            beacon.finish(h.getLevel(), true);
        });
    }

    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 450)
    public static void raiderClimbsOverFlatApproach(GameTestHelper h) {
        var beacon = tacticArena(h, new BlockPos(6, 1, 3));
        deploy(h, beacon, 1, RaidWaves.ROLE_CLIMBER);
        h.succeedWhen(() -> {
            h.assertTrue(beacon.holograms().stream().anyMatch(p -> p.getY() > beacon.getBlockPos().getY()), "高所に足場を架けない");
            h.assertTrue(beacon.integrity() < LureBeaconBlockEntity.MAX_INTEGRITY, "高所からビーコンに届かない");
            beacon.finish(h.getLevel(), true);
        });
    }

    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 120)
    public static void chargeBreachesOnImpact(GameTestHelper h) {
        var beacon = tacticArena(h, new BlockPos(6, 1, 3));
        BlockPos wall = new BlockPos(4, 1, 3);
        h.setBlock(wall, Blocks.GLASS);
        var charger = deploy(h, beacon, 1, RaidWaves.ROLE_CHARGER);
        h.succeedWhen(() -> {
            h.assertTrue(h.getLevel().getBlockState(h.absolutePos(wall)).isAir(), "突進が壁に届かない: " + charger.position().subtract(Vec3.atLowerCornerOf(h.absolutePos(BlockPos.ZERO))) + " pose=" + charger.state());
            h.assertTrue(charger.raidLoot().size() == 1, "突進で壊した壁を持ち去らない");
            beacon.finish(h.getLevel(), true);
        });
    }

    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 240)
    public static void raiderMinesBarrierGlassWithinBeaconReach(GameTestHelper helper) {
        var beacon = beacon(helper);
        var level = helper.getLevel();
        var glass = SinguloBlocks.ANDROID_BARRIER_GLASS.get();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                for (int y = 0; y < 3; y++) helper.setBlock(BEACON.offset(dx, y, dz), glass);
            }
        }
        var grunt = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        grunt.snapTo(helper.absoluteVec(new Vec3(1.5, 1, 3.5)));
        level.addFreshEntity(grunt);
        beacon.adoptForTest(level, grunt);
        helper.succeedWhen(() -> {
            helper.assertTrue(beacon.marks().stream().anyMatch(mark -> mark.state().is(glass)), "至近距離の遮断ガラスを壊さない");
            beacon.finish(level, true);
        });
    }

    /** 石の壁で囲まれたビーコン: 外に降りた部隊は、遠回りの道もないので、壁の石を壊して入る（囲いの内側には降りない）。 */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void walledInBeaconIsBreachedFromOutside(GameTestHelper helper) {
        LureBeaconBlockEntity be = beacon(helper);
        var level = helper.getLevel();
        for (int x = 1; x <= 5; x++) {
            for (int z = 1; z <= 5; z++) {
                if (x == 1 || x == 5 || z == 1 || z == 5) {
                    helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
                    helper.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
                }
            }
        }
        RuinAndroid grunt = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = helper.absoluteVec(new Vec3(0.5, 1, 3.5));
        grunt.snapTo(at.x, at.y, at.z, 0, 0);
        level.addFreshEntity(grunt);
        be.adoptForTest(level, grunt);
        helper.succeedWhen(() -> {
            helper.assertTrue(be.marks().stream().anyMatch(m -> m.state().is(Blocks.STONE)), "壁の石を壊さない");
            be.finish(level, true);
        });
    }

    /** 架橋係: ビーコンが崖の上にあると、足場を置いて登り、ビーコンを叩く。足場は防衛戦が終わると消える。 */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 600)
    public static void buildersClimbWithHologramsThatVanish(GameTestHelper helper) {
        var level = helper.getLevel();
        for (int x = 0; x < 7; x++) {
            for (int z = 0; z < 7; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                if (x >= 4) {
                    for (int y = 1; y <= 3; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);   // 高さ3の崖
                }
            }
        }
        BlockPos top = new BlockPos(5, 4, 3);
        helper.setBlock(top, SinguloBlocks.LURE_BEACON.get());
        LureBeaconBlockEntity be = helper.getBlockEntity(top, LureBeaconBlockEntity.class);
        RuinAndroid builder = SinguloEntities.BIT_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 3.5));
        builder.snapTo(at.x, at.y, at.z, 0, 0);
        level.addFreshEntity(builder);
        be.adoptForTest(level, builder);
        builder.setRaidBuilder(true);
        helper.succeedWhen(() -> {
            helper.assertTrue(be.integrity() < LureBeaconBlockEntity.MAX_INTEGRITY, "崖の上のビーコンへ届かない（足場 " + be.holograms().size() + "）");
            helper.assertTrue(!be.holograms().isEmpty(), "足場を置かずに届いた");
            var placed = List.copyOf(be.holograms());
            be.finish(level, true);
            for (BlockPos p : placed) {
                helper.assertTrue(level.getBlockState(p).isAir(), "防衛戦が終わっても足場が残る: " + p);
            }
        });
    }

    /** 架橋係: 深い谷（落ちれば戻れない）の向こうのビーコンへは、足もとの高さのまま谷に橋を架けて渡る。 */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 600)
    public static void buildersBridgeARavine(GameTestHelper helper) {
        var level = helper.getLevel();
        for (int x = 0; x < 7; x++) {
            for (int z = 0; z < 7; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                if (x <= 1 || x >= 4) helper.setBlock(new BlockPos(x, 5, z), Blocks.STONE);   // 高さ5の台が2つ、間が谷
            }
        }
        BlockPos top = new BlockPos(5, 6, 3);
        helper.setBlock(top, SinguloBlocks.LURE_BEACON.get());
        LureBeaconBlockEntity be = helper.getBlockEntity(top, LureBeaconBlockEntity.class);
        RuinAndroid builder = SinguloEntities.BIT_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = helper.absoluteVec(new Vec3(0.5, 6, 3.5));
        builder.snapTo(at.x, at.y, at.z, 0, 0);
        level.addFreshEntity(builder);
        be.adoptForTest(level, builder);
        builder.setRaidBuilder(true);
        helper.succeedWhen(() -> {
            helper.assertTrue(be.integrity() < LureBeaconBlockEntity.MAX_INTEGRITY, "谷の向こうのビーコンへ届かない（足場 " + be.holograms().size() + "）");
            helper.assertTrue(be.holograms().contains(helper.absolutePos(new BlockPos(2, 5, 3)))
                    && be.holograms().contains(helper.absolutePos(new BlockPos(3, 5, 3))), "谷に橋を架けていない: " + be.holograms());
            var bridge = java.util.Set.copyOf(be.holograms());
            var removed = new java.util.HashSet<BlockPos>();
            Consumer<BlockEvent.NeighborNotifyEvent> notice = event -> {
                if (event.getLevel() == level && event.getState().isAir() && bridge.contains(event.getPos())) {
                    removed.add(event.getPos());
                    be.mark(event.getPos(), SinguloBlocks.RAID_HOLOGRAM.get().defaultBlockState());
                }
            };
            NeoForge.EVENT_BUS.addListener(notice);
            try {
                be.finish(level, true);
            } finally {
                NeoForge.EVENT_BUS.unregister(notice);
            }
            helper.assertTrue(removed.equals(bridge) && be.holograms().isEmpty(), "撤収時のブロック更新で足場が残った");
        });
    }

    /** 防衛戦の部隊に持たせた装甲板（重装型）は、倒しても落ちない。 */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void raidersDropNoLentEquipment(GameTestHelper helper) {
        LureBeaconBlockEntity be = beacon(helper);
        var level = helper.getLevel();
        RuinAndroid armored = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = helper.absoluteVec(new Vec3(0.5, 1, 0.5));
        armored.snapTo(at.x, at.y, at.z, 0, 0);
        armored.setNoAi(true);
        level.addFreshEntity(armored);
        be.adoptForTest(level, armored);
        armored.inventory().setItem(RuinAndroid.SLOT_PLATE, new ItemStack(io.github.genichimaruo.singulo.registry.SinguloItems.ANDROID_ARMOR_PLATE_3.get()));
        armored.kill(level);
        var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(4),
                e -> e.getItem().getItem() instanceof io.github.genichimaruo.singulo.android.AndroidArmorPlateItem);
        helper.assertTrue(drops.isEmpty(), "部隊の装甲板が落ちた");
        be.finish(level, true);
        helper.succeed();
    }

    /** 起動した人が倒すと、持ち去られた物はその人の持ち物へすぐ入る。 */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void starterTakesBackLootDirectly(GameTestHelper helper) {
        LureBeaconBlockEntity be = beacon(helper);
        var level = helper.getLevel();
        var player = TestScope.player(helper);
        player.setGameMode(GameType.SURVIVAL);
        RuinAndroid a = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        a.snapTo(at.x, at.y, at.z, 0, 0);
        a.setNoAi(true);
        level.addFreshEntity(a);
        be.adoptForTest(level, a);
        be.setStarterForTest(player.getUUID());
        a.raidLoot().add(new ItemStack(Items.OAK_DOOR));
        a.hurt(level.damageSources().playerAttack(player), 10_000);
        helper.assertTrue(player.getInventory().contains(new ItemStack(Items.OAK_DOOR)), "起動した人の持ち物に戻らない");
        helper.assertTrue(rewardCount(be) == 0, "起動した人が倒したのに、ビーコンの枠へ入った");
        be.finish(level, true);
        helper.succeed();
    }

    /** 指揮官を倒すと、防衛素材を1つ選べる。選ぶと、その素材が報酬の枠へ入る。 */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void commanderDefeatLetsYouPickAMaterial(GameTestHelper helper) {
        LureBeaconBlockEntity be = beacon(helper);
        var level = helper.getLevel();
        RuinAndroid a = SinguloEntities.SABER_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        a.snapTo(at.x, at.y, at.z, 0, 0);
        a.setNoAi(true);
        level.addFreshEntity(a);
        be.adoptForTest(level, a);
        a.joinRaid(net.minecraft.core.GlobalPos.of(level.dimension(), helper.absolutePos(BEACON)), be.session(), 1, true);
        a.kill(level);
        helper.assertTrue(be.choices() == 1, "指揮官を倒しても選べない: " + be.choices());
        be.press(level, TestScope.player(helper), LureBeaconBlockEntity.BUTTON_CHOOSE + 2);
        helper.assertTrue(be.choices() == 0 && rewardCount(be) == LureBeaconBlockEntity.CHOICE_COUNT
                && be.rewards().getStackInSlot(0).is(item("regenerative_plating")), "選んだ素材が枠に入らない");
        be.finish(level, true);
        helper.succeed();
    }

    /** 自己修復の装甲壁: 部隊に崩されると通り抜けられ、しばらくするとその場で直る。持ち去られない。 */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = io.github.genichimaruo.singulo.raid.RaidArmorWallBlock.REPAIR_TICKS + 60)
    public static void armorWallRepairsItself(GameTestHelper helper) {
        LureBeaconBlockEntity be = beacon(helper);
        var level = helper.getLevel();
        BlockPos wall = new BlockPos(1, 1, 3);
        helper.setBlock(wall, SinguloBlocks.REGENERATING_ARMOR_WALL.get());
        RuinAndroid a = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = helper.absoluteVec(new Vec3(5.5, 1, 5.5));
        a.snapTo(at.x, at.y, at.z, 0, 0);
        a.setNoAi(true);
        level.addFreshEntity(a);
        be.adoptForTest(level, a);
        helper.assertTrue(RaidBreach.mayBreak(level, a, be, helper.absolutePos(wall)), "ふつうの部隊が装甲壁を崩せない");
        RaidBreach.breakAndCarry(level, a, be, helper.absolutePos(wall));
        var down = level.getBlockState(helper.absolutePos(wall));
        helper.assertTrue(down.is(SinguloBlocks.REGENERATING_ARMOR_WALL.get())
                && !io.github.genichimaruo.singulo.raid.RaidArmorWallBlock.standing(down)
                && down.getCollisionShape(level, helper.absolutePos(wall)).isEmpty(), "崩れた壁を通り抜けられない");
        helper.assertTrue(a.raidLoot().isEmpty() && be.marks().isEmpty(), "装甲壁が持ち去られた・印が付いた");
        be.finish(level, true);
        helper.succeedWhen(() -> helper.assertTrue(io.github.genichimaruo.singulo.raid.RaidArmorWallBlock.standing(
                level.getBlockState(helper.absolutePos(wall))), "装甲壁が直らない"));
    }

    /** 重力井戸の罠: まわりの敵を引き寄せて足を止め、しばらく休む。破砕型は何度か妨害を受けると振り切る。 */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void gravityTrapRootsEnemiesAndBreakersShrug(GameTestHelper helper) {
        LureBeaconBlockEntity be = beacon(helper);
        var level = helper.getLevel();
        BlockPos trap = new BlockPos(3, 0, 1);
        helper.setBlock(trap, SinguloBlocks.GRAVITY_WELL_TRAP.get());
        var zombie = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(5, 1, 1));
        var state = level.getBlockState(helper.absolutePos(trap));
        level.removeBlockEntity(helper.absolutePos(trap));          // 0.26.0 までに置いた罠（見た目のブロックエンティティがない）
        int n = io.github.genichimaruo.singulo.raid.GravityWellTrapBlock.spring(level, helper.absolutePos(trap), state);
        helper.assertTrue(level.getBlockEntity(helper.absolutePos(trap)) instanceof io.github.genichimaruo.singulo.raid.GravityWellTrapBlockEntity t
                        && t.sprungAt() == level.getGameTime()
                        && t.getUpdateTag(level.registryAccess()).getLongOr("sprung_at", -1L) == level.getGameTime()
                        && t.saveWithoutMetadata(level.registryAccess()).getLongOr("sprung_at", -1L) == level.getGameTime(),
                "働いた罠が、休みの残りを描く時刻を持たない・送らない・保存しない");
        helper.assertTrue(n >= 1 && zombie.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS), "罠が敵の足を止めない");
        helper.assertFalse(level.getBlockState(helper.absolutePos(trap)).getValue(io.github.genichimaruo.singulo.machine.AbstractMachineBlock.LIT),
                "罠が休まない");
        RuinAndroid breaker = SinguloEntities.AXE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = helper.absoluteVec(new Vec3(5.5, 1, 5.5));
        breaker.snapTo(at.x, at.y, at.z, 0, 0);
        breaker.setNoAi(true);
        level.addFreshEntity(breaker);
        be.adoptForTest(level, breaker);
        breaker.setRaidBreaker(true);
        helper.assertTrue(breaker.raidFx(RuinAndroid.RAID_FX_BREAKER) && !breaker.raidFx(RuinAndroid.RAID_FX_SHRUG),
                "破砕型の装甲を描く印が手元へ送られない");
        for (int i = 0; i < RaidBreach.SHRUG_AFTER; i++) {
            breaker.jamFor(20);
        }
        helper.assertTrue(breaker.jammed() && breaker.raidShrugging(), "妨害を何度受けても振り切りの構えにならない");
        helper.assertTrue(breaker.raidResistsDisruption(), "振り切りの構えでも妨害を受ける");
        helper.assertTrue(breaker.raidFx(RuinAndroid.RAID_FX_SHRUG), "振り切りの構えの光を描く印が手元へ送られない");
        breaker.endRaidShrug();
        helper.assertTrue(!breaker.raidFx(RuinAndroid.RAID_FX_SHRUG) && breaker.raidFx(RuinAndroid.RAID_FX_BREAKER),
                "振り切ったあとも構えの光が残る");
        BlockPos dome = helper.absolutePos(new BlockPos(1, 4, 1));
        breaker.setRaidDrain(dome);
        breaker.setRaidCalling(true);
        helper.assertTrue(breaker.raidFx(RuinAndroid.RAID_FX_DRAIN) && breaker.raidLink().equals(dome) && breaker.raidFx(RuinAndroid.RAID_FX_CALL),
                "吸い取りの線と合図の輪を描く印が送られない");
        breaker.setRaidDrain(null);
        breaker.setRaidCalling(false);
        helper.assertTrue(!breaker.raidFx(RuinAndroid.RAID_FX_DRAIN) && !breaker.raidFx(RuinAndroid.RAID_FX_CALL), "吸い取りの線と合図の輪が消えない");
        be.finish(level, true);
        helper.succeed();
    }

    /** 警備ドローンの部隊は、ビーコンの上へ飛んで撃ち、耐久を削る。 */
    @GameTest(template = EMPTY, batch = BATCH + "_drone", timeoutTicks = 300)   // 単独で: 隣の試験の砲台・ジャマーに落とされない
    public static void raidDronesShootTheBeacon(GameTestHelper helper) {
        LureBeaconBlockEntity be = beacon(helper);
        var level = helper.getLevel();
        var drone = SinguloEntities.SECURITY_DRONE.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = helper.absoluteVec(new Vec3(3.5, 3, 5.5));
        drone.snapTo(at.x, at.y, at.z, 0, 0);
        level.addFreshEntity(drone);
        be.adoptForTest(level, drone);
        long checkAfter = level.getGameTime() + 101;
        helper.succeedWhen(() -> {
            helper.assertTrue(level.getGameTime() >= checkAfter, "部隊一覧の定期更新を待つ");
            helper.assertTrue(be.raiders().contains(drone.getUUID()), "生きているドローンが部隊一覧から外れた");
            helper.assertTrue(be.integrity() < LureBeaconBlockEntity.MAX_INTEGRITY, "ドローンがビーコンを撃たない");
            be.finish(level, true);
            helper.assertTrue(drone.isRemoved(), "撤収してもドローンが残る");
        });
    }

    /**
     * 運び手のドローン: ぶら下げたアンドロイドは、運ばれている間は動かず、区画の縁で下ろされると動き出す。下ろしたドローンは
     * 狩り手になる。運び手が落とされたら、アンドロイドはその場に落ちる。
     */
    @GameTest(template = EMPTY, batch = BATCH + "_carrier", timeoutTicks = 200)
    public static void carrierDronesDropTheirAndroid(GameTestHelper helper) {
        LureBeaconBlockEntity be = beacon(helper);
        var level = helper.getLevel();
        var carrier = SinguloEntities.SECURITY_DRONE.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        var shotDown = SinguloEntities.SECURITY_DRONE.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        RuinAndroid carried = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        RuinAndroid falling = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = helper.absoluteVec(new Vec3(3.5, 4.5, 5.5)), at2 = helper.absoluteVec(new Vec3(1.5, 4.5, 1.5));
        carrier.snapTo(at.x, at.y, at.z, 0, 0);
        shotDown.snapTo(at2.x, at2.y, at2.z, 0, 0);
        carried.snapTo(at.x, at.y - 2, at.z, 0, 0);
        falling.snapTo(at2.x, at2.y - 2, at2.z, 0, 0);
        for (var e : List.of(carrier, shotDown, carried, falling)) {
            level.addFreshEntity(e);
            be.adoptForTest(level, (io.github.genichimaruo.singulo.raid.Raider) e);
        }
        carrier.setRaidRole(true);
        shotDown.setRaidRole(true);
        helper.assertTrue(carried.startRiding(carrier, true, false) && falling.startRiding(shotDown, true, false) && carrier.carrying(),
                "運び手がアンドロイドをつかまない");
        helper.assertTrue(carried.getY() < carrier.getY(), "アンドロイドがドローンの下にぶら下がらない");
        shotDown.kill(level);
        helper.assertFalse(falling.isPassenger(), "落とされた運び手が、アンドロイドを放さない");
        helper.succeedWhen(() -> {
            helper.assertFalse(carried.isPassenger(), "運び手がアンドロイドを下ろさない");
            helper.assertTrue(carrier.raidHunter() && !carrier.raidCarrier(), "下ろしたあと狩り手にならない");
            be.finish(level, true);
        });
    }

    /** 狩り手のドローンは、ビーコンのそばの護衛のアンドロイドを狙う（運び手は運んでいる間は戦わない）。 */
    @GameTest(template = EMPTY, batch = BATCH + "_hunter", timeoutTicks = 200)
    public static void hunterDronesTargetGuards(GameTestHelper helper) {
        LureBeaconBlockEntity be = beacon(helper);
        var level = helper.getLevel();
        var hunter = SinguloEntities.SECURITY_DRONE.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = helper.absoluteVec(new Vec3(3.5, 3.5, 0.5));
        hunter.snapTo(at.x, at.y, at.z, 0, 0);
        level.addFreshEntity(hunter);
        be.adoptForTest(level, hunter);
        hunter.setRaidRole(false);
        RuinAndroid guard = SinguloEntities.SABER_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 gt = helper.absoluteVec(new Vec3(5.5, 1, 5.5));
        guard.snapTo(gt.x, gt.y, gt.z, 0, 0);
        guard.setNoAi(true);
        level.addFreshEntity(guard);
        guard.makeGuard(null, helper.absolutePos(new BlockPos(5, 1, 5)), RuinAndroid.MODE_GUARD, 0);
        helper.succeedWhen(() -> {
            helper.assertTrue(hunter.getTarget() == guard, "狩り手が護衛を狙わない");
            be.finish(level, true);
            guard.discard();
        });
    }

    /**
     * 防衛戦の過密: 段階2の割増なしの砲台は2台。電力の入った砲台が3台あると、3台とも1発の電力が1.2倍になる。電力のない砲台は数えない。
     * 防衛戦が終わると割増は消える。
     */
    @GameTest(template = EMPTY, batch = BATCH + "_crowd")
    public static void crowdedTurretsUseMorePower(GameTestHelper helper) {
        LureBeaconBlockEntity be = beacon(helper);
        var level = helper.getLevel();
        RuinAndroid a = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = helper.absoluteVec(new Vec3(0.5, 1, 0.5));
        a.snapTo(at.x, at.y, at.z, 0, 0);
        a.setNoAi(true);
        level.addFreshEntity(a);
        be.adoptForTest(level, a);                  // 段階2の防衛戦を始める
        List<io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity> turrets = new java.util.ArrayList<>();
        for (int i = 0; i < 4; i++) {
            BlockPos pos = new BlockPos(i * 2, 1, 6);
            helper.setBlock(pos, SinguloBlocks.BEAM_TURRET.get());
            var t = helper.getBlockEntity(pos, io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity.class);
            if (i < 3) t.energy().setEnergy(t.energy().getMaxEnergyStored());   // 4台目は電力なし
            TestScope.of(helper).defer(() -> t.energy().setEnergy(0));
            turrets.add(t);
        }
        int base = io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity.TURRET_FE;
        // 置いた設備が数えられるのは、読み込み（onLoad）が済んでから（次の tick）
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(RaidWaves.turretAllowance(2) == 2 && RaidWaves.jammerAllowance(5) == 2, "割増なしの数が違う");
            for (var t : turrets) {
                helper.assertTrue(t.cost() == base * 6 / 5, "過密の砲台の電力が1.2倍にならない: " + t.cost());
            }
            turrets.get(2).energy().setEnergy(0);
            turrets.forEach(t -> t.updateCrowding(level));
            helper.assertTrue(turrets.get(0).cost() == base, "電力のない砲台まで数えている: " + turrets.get(0).cost());
            turrets.get(2).energy().setEnergy(turrets.get(2).energy().getMaxEnergyStored());
            be.finish(level, true);
            turrets.forEach(t -> t.updateCrowding(level));
            // 全部のテストを流すと、近くのほかのテストのビーコンが防衛戦をしていることがある（そのときはそちらが数える）
            var other = LureBeaconBlockEntity.defendingNear(level, turrets.get(0).getBlockPos(), LureBeaconBlockEntity.DEVICE_RANGE);
            helper.assertTrue(other != be, "終わった防衛戦のビーコンが設備を数えている");
            if (other == null) helper.assertTrue(turrets.get(0).cost() == base, "防衛戦のあとも割増が残る");
            helper.succeed();
        });
    }

    /** 護衛: 迎撃に参加する護衛はビーコンの範囲の部隊を狙い、続ける護衛は打ってきた相手にだけ応じる。 */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void guardsInterceptOnlyWhenAsked(GameTestHelper helper) {
        LureBeaconBlockEntity be = beacon(helper);
        var level = helper.getLevel();
        RuinAndroid raider = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        RuinAndroid guard = SinguloEntities.SABER_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = helper.absoluteVec(new Vec3(0.5, 1, 0.5));
        raider.snapTo(at.x, at.y, at.z, 0, 0);
        raider.setNoAi(true);
        level.addFreshEntity(raider);
        be.adoptForTest(level, raider);
        Vec3 gt = helper.absoluteVec(new Vec3(5.5, 1, 5.5));
        guard.snapTo(gt.x, gt.y, gt.z, 0, 0);
        guard.setNoAi(true);
        level.addFreshEntity(guard);
        var owner = TestScope.loggedInPlayer(helper, "raid-owner");
        guard.makeGuard(owner.getUUID(), helper.absolutePos(new BlockPos(5, 1, 5)), RuinAndroid.MODE_GUARD, 0);
        helper.assertTrue(guard.raidIntercept() && guard.guardTargetsForTest(raider), "迎撃に参加する護衛が部隊を狙わない");
        guard.setRaidIntercept(false);
        helper.assertFalse(guard.guardTargetsForTest(raider), "続ける護衛が、打ってこない部隊を狙う");
        owner.setLastHurtByMob(raider);
        helper.assertTrue(guard.guardTargetsForTest(raider), "作業中の護衛が主人を襲った部隊に応戦しない");
        be.finish(level, true);
        helper.succeed();
    }

    private static int rewardCount(LureBeaconBlockEntity be) {
        int n = 0;
        for (int i = 0; i < be.rewards().getSlots(); i++) {
            n += be.rewards().getStackInSlot(i).getCount();
        }
        return n;
    }

    /**
     * 部隊が持ち去ったバニラの入れ物を、プレイヤーがふつうに置き直しても中身が戻る（0.25.0 では、置いたときに物の「中身」の部品で
     * 空に上書きされていた。0.26.0）。
     */
    @GameTest(template = "empty")
    public static void carriedVanillaChestKeepsContentsWhenPlacedByHand(GameTestHelper h) {
        BlockPos at = new BlockPos(2, 1, 2);
        h.setBlock(at, Blocks.CHEST);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, at);
        chest.setItem(3, new ItemStack(Items.EMERALD, 7));
        ItemStack packed = RaidBreach.packContents(h.getLevel(), chest, new ItemStack(Items.CHEST));
        h.setBlock(at, Blocks.AIR);
        Player player = TestScope.player(h);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, packed);
        // 置く場所そのもの（空気は置き換えられる）を指す。下の段は、テンプレートによっては空気で、そこに置かれてしまう
        var hit = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(h.absolutePos(at)), net.minecraft.core.Direction.UP,
                h.absolutePos(at), false);
        var result = ((net.minecraft.world.item.BlockItem) packed.getItem()).place(new net.minecraft.world.item.context.BlockPlaceContext(
                player, net.minecraft.world.InteractionHand.MAIN_HAND, packed, hit));
        h.assertTrue(result.consumesAction(), "Packed chest not placed");
        net.minecraft.world.level.block.entity.ChestBlockEntity placed = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, at);
        h.assertTrue(placed.getItem(3).is(Items.EMERALD) && placed.getItem(3).getCount() == 7, "Contents lost: " + placed.getItem(3));
        h.succeed();
    }
}
