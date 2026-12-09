package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/**
 * 支援型アンドロイド「メリス」（0.26.0）: 入手（防衛戦の報酬）と一覧、修理ドローン・障壁・鼓舞の決まり（同じ持ち主の仲間だけ、
 * 待ち時間と上限、使う電力）。仲間を周りから探すので、テストごとに組を分ける。
 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class MedicGameTests {
    private static final String HUGE = "huge";

    private MedicGameTests() {}

    private static void floor(GameTestHelper h) {
        for (BlockPos p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) {
            h.setBlock(p, Blocks.STONE);
        }
    }

    private static <T extends RuinAndroid> T android(GameTestHelper h, EntityType<T> type, BlockPos at) {
        T a = type.create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        a.setNoAi(true);
        a.snapTo(Vec3.atBottomCenterOf(h.absolutePos(at)), 0, 0);
        a.yBodyRot = 0;
        h.getLevel().addFreshEntity(a);
        return a;
    }

    /** 同じ持ち主の護衛にする（ステーションに登録する）。 */
    private static UUID team(GameTestHelper h, RuinAndroid... androids) {
        UUID owner = UUID.randomUUID();
        BlockPos home = h.absolutePos(new BlockPos(7, 0, 7));
        h.setBlock(new BlockPos(7, 0, 7), SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity station = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, new BlockPos(7, 0, 7));
        var registry = h.getLevel().registryAccess();
        var saved = station.saveWithoutMetadata(registry);
        saved.store("owner", net.minecraft.core.UUIDUtil.CODEC, owner);
        for (int i = 0; i < androids.length; i++) {
            saved.store("android" + i, net.minecraft.core.UUIDUtil.CODEC, androids[i].getUUID());
        }
        saved.putInt("mode", RuinAndroid.MODE_FOLLOW);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(station, saved, registry);
        for (RuinAndroid a : androids) {
            a.makeGuard(owner, home, RuinAndroid.MODE_FOLLOW, 0);
        }
        return owner;
    }

    /** 支援型は防衛戦の報酬の型: 遺構・研究所・隠し型のどれにも入らず、スポーンエッグと設計メモリは一覧に出る。背嚢がバックパックを兼ねる。 */
    @GameTest(template = "empty")
    public static void medicComesFromRaidsAndIsListed(GameTestHelper h) {
        h.assertTrue(AndroidKind.MEDIC.origin == AndroidKind.Origin.RAID && !AndroidKind.MEDIC.ruinPrinted, "支援型が防衛戦の型でない");
        h.assertTrue(AndroidKind.MEDIC.ordinal() == AndroidKind.values().length - 1, "支援型が最後に足されていない（既存の型の並びを変えない）");
        for (AndroidKind[] list : new AndroidKind[][]{AndroidKind.ruinKinds(), AndroidKind.prototypes(), AndroidKind.hiddenKinds()}) {
            h.assertFalse(Set.of(list).contains(AndroidKind.MEDIC), "支援型がほかの入手先の型に入っている");
        }
        for (String id : Set.of("medic_android_spawn_egg", AndroidKind.MEDIC.memoryId())) {
            h.assertTrue(BuiltInRegistries.ITEM.getValue(Singulo.id(id)) != Items.AIR, "アイテムが登録されていない: " + id);
            h.assertFalse(SinguloItems.HIDDEN.contains(id), "一覧から隠している: " + id);
            h.assertTrue(SinguloItems.TAB_ORDER.stream().anyMatch(i -> i.getId().getPath().equals(id)), "クリエイティブタブにない: " + id);
        }
        ItemStack memory = new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id(AndroidKind.MEDIC.memoryId())));
        h.assertTrue(AndroidStationBlockEntity.memoryKind(memory) == AndroidKind.MEDIC, "組立ステーションが支援型と認識しない");
        MedicAndroid m = android(h, SinguloEntities.MEDIC_ANDROID.get(), new BlockPos(2, 1, 2));
        h.assertTrue(m.kind() == AndroidKind.MEDIC && m.builtInPack(), "背嚢がバックパックを兼ねない");
        m.discard();
        h.succeed();
    }

    /**
     * 修理ドローン: 傷んだ同じ持ち主の仲間へ、傷みの大きい順に1機ずつ飛んで、そばで直して巣へ戻る。持ち主のいない個体には
     * 向かわない。直すたびに電力を使い、送り出しでは使わない。傷んだ仲間がいなければ飛ばない。持ち主のいない支援型は飛ばさない。
     */
    @GameTest(template = HUGE, batch = "medic_repair", timeoutTicks = 300)
    public static void dronesHealTheWorstAlliesOnly(GameTestHelper h) {
        floor(h);
        var level = h.getLevel();
        MedicAndroid m = android(h, SinguloEntities.MEDIC_ANDROID.get(), new BlockPos(5, 1, 5));
        RuinAndroid hurt = android(h, SinguloEntities.BLADE_ANDROID.get(), new BlockPos(8, 1, 5));
        RuinAndroid scratched = android(h, SinguloEntities.WHIP_ANDROID.get(), new BlockPos(5, 1, 8));
        RuinAndroid stranger = android(h, SinguloEntities.SABER_ANDROID.get(), new BlockPos(3, 1, 5));   // 持ち主のいない個体
        team(h, m, hurt, scratched);
        m.readyAllForTest();
        m.setCharge(m.maxCharge());
        hurt.setHealth(hurt.getMaxHealth() * 0.3F);
        scratched.setHealth(scratched.getMaxHealth() * 0.7F);
        stranger.setHealth(2);
        float hurtBefore = hurt.getHealth(), scratchedBefore = scratched.getHealth();
        int charge = m.charge();
        h.assertTrue(m.launchDrones(level) == 2, "傷んだ仲間2体へドローンを飛ばさない");
        h.assertTrue(m.droneTarget(0) == hurt && m.droneTarget(1) == scratched, "いちばん傷んだ仲間から順に向かわない");
        h.assertTrue(m.dronePhase(0) == MedicAndroid.DRONE_OUT && m.charge() == charge, "送り出しの段階・電力が違う");
        h.assertTrue(m.launchDrones(level) == 0, "巣にいないドローンをもう一度飛ばした");
        // 持ち主のいない支援型は飛ばさない
        MedicAndroid wild = android(h, SinguloEntities.MEDIC_ANDROID.get(), new BlockPos(3, 1, 3));
        wild.readyAllForTest();
        wild.setCharge(wild.maxCharge());
        h.assertTrue(wild.launchDrones(level) == 0, "持ち主のいない支援型がドローンを飛ばした");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(hurt.getHealth() > hurtBefore && scratched.getHealth() > scratchedBefore,
                        "ドローンが仲間を直さない"))
                .thenExecute(() -> {
                    h.assertTrue(stranger.getHealth() == 2, "持ち主のいない個体まで直した");
                    int used = charge - m.charge();
                    h.assertTrue(used > 0 && used % MedicAndroid.COST_REPAIR == 0, "修理の電力が違う: " + used);
                    h.assertTrue(hurt.getHealth() - hurtBefore <= m.repairAmount() * 3 + 0.01F, "1機の直す量の上限を超えた");
                })
                .thenWaitUntil(() -> h.assertTrue(m.dronesOut() == 0, "ドローンが巣へ戻らない"))
                .thenExecute(() -> {
                    hurt.setHealth(hurt.getMaxHealth());
                    scratched.setHealth(scratched.getMaxHealth());
                    int full = m.charge();
                    h.assertTrue(m.launchDrones(level) == 0 && m.charge() == full, "傷んだ仲間がいないのに飛ばした・電力を使った");
                })
                .thenSucceed();
    }

    /** 修理ドローンは、相手が倒れると直さずに巣へ戻る。 */
    @GameTest(template = HUGE, batch = "medic_drone_return", timeoutTicks = 200)
    public static void dronesComeHomeWhenTheirAllyIsGone(GameTestHelper h) {
        floor(h);
        var level = h.getLevel();
        MedicAndroid m = android(h, SinguloEntities.MEDIC_ANDROID.get(), new BlockPos(5, 1, 5));
        RuinAndroid hurt = android(h, SinguloEntities.BLADE_ANDROID.get(), new BlockPos(9, 1, 5));
        team(h, m, hurt);
        m.readyAllForTest();
        m.setCharge(m.maxCharge());
        hurt.setHealth(hurt.getMaxHealth() * 0.3F);
        h.assertTrue(m.launchDrones(level) == 1, "ドローンを飛ばさない");
        int charge = m.charge();
        hurt.discard();
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(m.dronesOut() == 0, "相手がいなくなってもドローンが戻らない"))
                .thenExecute(() -> h.assertTrue(m.charge() == charge, "相手がいないのに電力を使った"))
                .thenSucceed();
    }

    /** 障壁: 攻撃を受けて体力の少ない仲間に衝撃吸収を張る。待ち時間の間と、すでに吸収のある相手、攻撃を受けていない相手には張らない。 */
    @GameTest(template = HUGE, batch = "medic_barrier", timeoutTicks = 100)
    public static void barrierGuardsAnAllyInDangerWithACooldown(GameTestHelper h) {
        floor(h);
        var level = h.getLevel();
        MedicAndroid m = android(h, SinguloEntities.MEDIC_ANDROID.get(), new BlockPos(5, 1, 5));
        RuinAndroid ally = android(h, SinguloEntities.BLADE_ANDROID.get(), new BlockPos(8, 1, 5));
        RuinAndroid calm = android(h, SinguloEntities.WHIP_ANDROID.get(), new BlockPos(5, 1, 8));
        team(h, m, ally, calm);
        m.setCharge(m.maxCharge());
        calm.setHealth(calm.getMaxHealth() * 0.3F);                // 傷んでいるが、攻撃を受けていない
        h.assertTrue(m.barrier(level) == null, "攻撃を受けていない仲間に障壁を張った");
        Zombie z = h.spawn(EntityType.ZOMBIE, new BlockPos(11, 1, 5));
        z.setNoAi(true);
        ally.hurt(level.damageSources().mobAttack(z), ally.getMaxHealth() * 0.7F);
        h.assertTrue(ally.getHealth() < ally.getMaxHealth() * MedicAndroid.BARRIER_BELOW, "前提: 仲間が危なくない");
        var shielded = m.barrier(level);
        h.assertTrue(shielded == ally && ally.hasEffect(MobEffects.ABSORPTION) && ally.getAbsorptionAmount() > 0, "危ない仲間に障壁を張らない");
        h.assertTrue(m.barrierTarget() == ally && m.barrierLeft() == MedicAndroid.BARRIER_TICKS, "障壁の相手と時間を描画へ送らない");
        // 待ち時間の間は、ほかに危ない仲間がいても張らない
        calm.hurt(level.damageSources().mobAttack(z), 1);
        h.assertTrue(m.barrier(level) == null, "待ち時間の間に2つ目の障壁を張った");
        m.readyAllForTest();
        h.assertTrue(m.barrier(level) == null, "前の障壁が残っている間に2つ目を張った（同時に1体だけ）");
        // 障壁が割れると次を張れる。すでに吸収のある相手には張らない
        ally.setAbsorptionAmount(0);
        ally.removeEffect(MobEffects.ABSORPTION);
        h.runAfterDelay(2, () -> {
            h.assertTrue(m.barrierLeft() == 0, "割れた障壁が残っている");
            m.readyAllForTest();
            calm.addEffect(new net.minecraft.world.effect.MobEffectInstance(MobEffects.ABSORPTION, 100, 0));
            h.assertTrue(m.barrier(level) == ally, "割れたあと、危ない仲間にもう一度張れない（吸収のある相手を選んだ）");
            z.discard();
            h.succeed();
        });
    }

    /**
     * 鼓舞: 戦っている同じ持ち主の仲間にだけ、力・耐性・移動速度上昇を与え、力はアンドロイドの攻撃を上げる。
     * 戦っていない仲間と持ち主のいない個体には与えない。待ち時間の間は使えない。
     */
    @GameTest(template = HUGE, batch = "medic_rally", timeoutTicks = 100)
    public static void rallyBuffsAlliesInCombatOnly(GameTestHelper h) {
        floor(h);
        var level = h.getLevel();
        MedicAndroid m = android(h, SinguloEntities.MEDIC_ANDROID.get(), new BlockPos(5, 1, 5));
        RuinAndroid fighter = android(h, SinguloEntities.BLADE_ANDROID.get(), new BlockPos(8, 1, 5));
        RuinAndroid calm = android(h, SinguloEntities.WHIP_ANDROID.get(), new BlockPos(5, 1, 8));
        RuinAndroid stranger = android(h, SinguloEntities.SABER_ANDROID.get(), new BlockPos(3, 1, 5));
        team(h, m, fighter, calm);
        m.readyAllForTest();
        m.setCharge(m.maxCharge());
        h.assertTrue(m.rally(level) == 0, "戦っている仲間がいないのに鼓舞した");
        Zombie z = h.spawn(EntityType.ZOMBIE, new BlockPos(11, 1, 5));
        z.setNoAi(true);
        fighter.setTarget(z);
        stranger.setTarget(z);
        int charge = m.charge();
        h.assertTrue(m.rally(level) == 1, "戦っている仲間1体だけに鼓舞しない");
        h.assertTrue(fighter.hasEffect(MobEffects.STRENGTH) && fighter.hasEffect(MobEffects.RESISTANCE)
                && fighter.hasEffect(MobEffects.SPEED), "鼓舞の効果がそろわない");
        h.assertFalse(calm.hasEffect(MobEffects.STRENGTH) || stranger.hasEffect(MobEffects.STRENGTH), "戦っていない仲間・持ち主のいない個体を鼓舞した");
        h.assertTrue(m.charge() == charge - MedicAndroid.COST_RALLY && m.rallyAt() == level.getGameTime(), "鼓舞の電力・時刻が違う");
        h.assertTrue(m.rally(level) == 0, "待ち時間の間にもう一度鼓舞した");
        // 力はアンドロイドの攻撃を上げる（同じ相手、同じ技の量で比べる）
        Zombie a = h.spawn(EntityType.ZOMBIE, new BlockPos(11, 1, 9));
        Zombie b = h.spawn(EntityType.ZOMBIE, new BlockPos(11, 1, 11));
        a.setNoAi(true);
        b.setNoAi(true);
        float ha = a.getHealth(), hb = b.getHealth();
        a.hurt(level.damageSources().mobAttack(fighter), 5);
        b.hurt(level.damageSources().mobAttack(calm), 5);
        float da = ha - a.getHealth(), db = hb - b.getHealth();
        h.assertTrue(da > db + 0.5F, "鼓舞の力でアンドロイドの攻撃が上がらない: " + da + " / " + db);
        m.readyAllForTest();
        h.assertTrue(m.rally(level) == 1, "待ち時間のあとに鼓舞できない");
        z.discard();
        a.discard();
        b.discard();
        h.succeed();
    }

    /** 入手: 10波目以降で指揮官を倒すと、その防衛戦で1つだけ報酬の枠に入る。9波目までは入らない。次の防衛戦ではまた入る。保存しても1つのまま。 */
    @GameTest(template = "empty", batch = "medic_raid")
    public static void commandersFromWaveTenGiveOneMedicMemory(GameTestHelper h) {
        for (BlockPos p : BlockPos.betweenClosed(0, 0, 0, 6, 0, 6)) h.setBlock(p, Blocks.STONE);
        h.setBlock(new BlockPos(3, 1, 3), SinguloBlocks.LURE_BEACON.get());
        var be = (LureBeaconBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, new BlockPos(3, 1, 3));
        var level = h.getLevel();
        be.start(level, 3);
        be.setWaveForTest(LureBeaconBlockEntity.MEDIC_WAVE - 1);
        be.giveMedicMemory(level);
        h.assertTrue(count(be) == 0, "9波目で支援型のメモリが出た");
        be.setWaveForTest(LureBeaconBlockEntity.MEDIC_WAVE);
        be.giveMedicMemory(level);
        be.giveMedicMemory(level);
        h.assertTrue(count(be) == 1, "10波目の指揮官で1つにならない: " + count(be));
        // 保存して読み直しても、同じ防衛戦ではもう出ない
        var reg = level.registryAccess();
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(be, be.saveWithoutMetadata(reg), reg);
        be.setWaveForTest(12);
        be.giveMedicMemory(level);
        h.assertTrue(count(be) == 1, "読み直すと同じ防衛戦で2つ目が出た");
        be.finish(level, true);
        be.start(level, 3);
        be.setWaveForTest(LureBeaconBlockEntity.MEDIC_WAVE);
        be.giveMedicMemory(level);
        h.assertTrue(count(be) == 2, "次の防衛戦で出ない");
        be.finish(level, true);
        h.succeed();
    }

    private static int count(LureBeaconBlockEntity be) {
        int n = 0;
        for (int i = 0; i < be.rewards().getSlots(); i++) {
            ItemStack s = be.rewards().getStackInSlot(i);
            if (AndroidStationBlockEntity.memoryKind(s) == AndroidKind.MEDIC) n += s.getCount();
        }
        return n;
    }
}
