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
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 支援型アンドロイド「メリス」（0.26.0）: 入手（防衛戦の報酬）と一覧、修理・障壁・給電の決まり（同じ持ち主の仲間だけ、
 * 待ち時間と上限、電力は増えも消えもしない）。仲間を周りから探すので、テストごとに組を分ける。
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
        T a = type.create(h.getLevel());
        a.setNoAi(true);
        a.moveTo(Vec3.atBottomCenterOf(h.absolutePos(at)), 0, 0);
        a.yBodyRot = 0;
        h.getLevel().addFreshEntity(a);
        return a;
    }

    /** 同じ持ち主の護衛にする（ステーションに登録する）。 */
    private static UUID team(GameTestHelper h, RuinAndroid... androids) {
        UUID owner = UUID.randomUUID();
        BlockPos home = h.absolutePos(new BlockPos(7, 0, 7));
        h.setBlock(new BlockPos(7, 0, 7), SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity station = h.getBlockEntity(new BlockPos(7, 0, 7));
        var registry = h.getLevel().registryAccess();
        var saved = station.saveWithoutMetadata(registry);
        saved.putUUID("owner", owner);
        for (int i = 0; i < androids.length; i++) {
            saved.putUUID("android" + i, androids[i].getUUID());
        }
        saved.putInt("mode", RuinAndroid.MODE_FOLLOW);
        station.loadWithComponents(saved, registry);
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
            h.assertTrue(BuiltInRegistries.ITEM.get(Singulo.id(id)) != Items.AIR, "アイテムが登録されていない: " + id);
            h.assertFalse(SinguloItems.HIDDEN.contains(id), "一覧から隠している: " + id);
            h.assertTrue(SinguloItems.TAB_ORDER.stream().anyMatch(i -> i.getId().getPath().equals(id)), "クリエイティブタブにない: " + id);
        }
        ItemStack memory = new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id(AndroidKind.MEDIC.memoryId())));
        h.assertTrue(AndroidStationBlockEntity.memoryKind(memory) == AndroidKind.MEDIC, "組立ステーションが支援型と認識しない");
        MedicAndroid m = android(h, SinguloEntities.MEDIC_ANDROID.get(), new BlockPos(2, 1, 2));
        h.assertTrue(m.kind() == AndroidKind.MEDIC && m.builtInPack(), "背嚢がバックパックを兼ねない");
        m.discard();
        h.succeed();
    }

    /** 修理: 範囲の、いちばん傷んだ同じ持ち主の仲間だけを直す。持ち主のいない敵は直さない。傷んだ仲間がいなければ直さず、電力も使わない。 */
    @GameTest(template = HUGE, batch = "medic_repair")
    public static void repairFixesTheWorstAllyOnly(GameTestHelper h) {
        floor(h);
        var level = h.getLevel();
        MedicAndroid m = android(h, SinguloEntities.MEDIC_ANDROID.get(), new BlockPos(5, 1, 5));
        RuinAndroid hurt = android(h, SinguloEntities.BLADE_ANDROID.get(), new BlockPos(8, 1, 5));
        RuinAndroid scratched = android(h, SinguloEntities.WHIP_ANDROID.get(), new BlockPos(5, 1, 8));
        RuinAndroid stranger = android(h, SinguloEntities.SABER_ANDROID.get(), new BlockPos(3, 1, 5));   // 持ち主のいない個体
        team(h, m, hurt, scratched);
        m.setCharge(m.maxCharge());
        hurt.setHealth(hurt.getMaxHealth() * 0.3F);
        scratched.setHealth(scratched.getMaxHealth() * 0.8F);
        stranger.setHealth(2);
        float hurtBefore = hurt.getHealth(), scratchedBefore = scratched.getHealth();
        int charge = m.charge();
        float healed = m.repair(level);
        h.assertTrue(healed > 0 && hurt.getHealth() > hurtBefore, "いちばん傷んだ仲間を直さない");
        h.assertTrue(scratched.getHealth() == scratchedBefore && stranger.getHealth() == 2, "ほかの相手まで直した");
        h.assertTrue(m.charge() == charge - MedicAndroid.COST_REPAIR, "修理の電力が違う: " + (charge - m.charge()));
        h.assertTrue(healed <= m.repairAmount(), "1回の修理の上限を超えた: " + healed);
        hurt.setHealth(hurt.getMaxHealth());
        scratched.setHealth(scratched.getMaxHealth());
        int full = m.charge();
        h.assertTrue(m.repair(level) == 0 && m.charge() == full, "傷んだ仲間がいないのに直した・電力を使った");
        // 持ち主のいない支援型は支えない
        MedicAndroid wild = android(h, SinguloEntities.MEDIC_ANDROID.get(), new BlockPos(3, 1, 3));
        wild.setCharge(wild.maxCharge());
        h.assertTrue(wild.repair(level) == 0, "持ち主のいない支援型が直した");
        h.succeed();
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

    /** 給電: 分けた分だけ自分が減る（電力の合計は変わらない）。自分は4割を残し、満ちている仲間には分けない。 */
    @GameTest(template = HUGE, batch = "medic_feed")
    public static void feedSharesPowerWithoutCreatingIt(GameTestHelper h) {
        floor(h);
        var level = h.getLevel();
        MedicAndroid m = android(h, SinguloEntities.MEDIC_ANDROID.get(), new BlockPos(5, 1, 7));
        RuinAndroid ally = android(h, SinguloEntities.BLADE_ANDROID.get(), new BlockPos(9, 1, 7));
        team(h, m, ally);
        m.setCharge(m.maxCharge());
        ally.setCharge(ally.maxCharge() / 4);
        int before = m.charge() + ally.charge();
        int given = m.feed(level);
        h.assertTrue(given > 0 && given <= (int) (m.maxCharge() * MedicAndroid.FEED_SHARE), "給電の量が違う: " + given);
        h.assertTrue(m.charge() + ally.charge() == before, "給電で電力の合計が変わった");
        m.setCharge((int) (m.maxCharge() * MedicAndroid.FEED_KEEP));
        h.assertTrue(m.feed(level) == 0, "自分が4割しかないのに分けた");
        m.setCharge(m.maxCharge());
        ally.setCharge(ally.maxCharge());
        h.assertTrue(m.feed(level) == 0, "満ちている仲間に分けた");
        h.succeed();
    }

    /** 入手: 10波目以降で指揮官を倒すと、その防衛戦で1つだけ報酬の枠に入る。9波目までは入らない。次の防衛戦ではまた入る。保存しても1つのまま。 */
    @GameTest(template = "empty", batch = "medic_raid")
    public static void commandersFromWaveTenGiveOneMedicMemory(GameTestHelper h) {
        for (BlockPos p : BlockPos.betweenClosed(0, 0, 0, 6, 0, 6)) h.setBlock(p, Blocks.STONE);
        h.setBlock(new BlockPos(3, 1, 3), SinguloBlocks.LURE_BEACON.get());
        var be = (LureBeaconBlockEntity) h.getBlockEntity(new BlockPos(3, 1, 3));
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
        be.loadWithComponents(be.saveWithoutMetadata(reg), reg);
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
