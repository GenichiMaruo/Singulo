package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.raid.RaidWaves;
import io.github.genichimaruo.singulo.recipe.MachineRecipe;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 大鎌型アンドロイド「エクリプス」（1.0.0）: 型の扱いと強み・光輪からの設計・刈り取りと引き寄せ・大技「皆既」。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ScytheGameTests {
    private static final String HUGE = "huge";

    private ScytheGameTests() {}

    private static void floor(GameTestHelper helper) {
        for (BlockPos p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) {
            helper.setBlock(p, Blocks.STONE);
        }
    }

    /** 自分からは歩かないが、押されれば動く的（倒れにくいハスク）。 */
    private static Zombie dummy(GameTestHelper helper, BlockPos at) {
        Zombie z = helper.spawn(EntityType.HUSK, at);
        z.goalSelector.removeAllGoals(g -> true);
        z.targetSelector.removeAllGoals(g -> true);
        z.setPersistenceRequired();
        z.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
        z.setHealth(200);
        z.getAttribute(Attributes.ARMOR).setBaseValue(0);
        z.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0);
        return z;
    }

    /** 南（+Z）を向いた、動かない大鎌型。 */
    private static ScytheAndroid scythe(GameTestHelper helper, BlockPos at) {
        ScytheAndroid s = SinguloEntities.SCYTHE_ANDROID.get().create(helper.getLevel());
        s.setNoAi(true);
        s.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(at)), 0, 0);
        s.yBodyRot = 0;
        helper.getLevel().addFreshEntity(s);
        return s;
    }

    private static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id(id)));
    }

    /**
     * いちばん珍しい型: 印刷台にも、研究所にも、防衛戦の部隊にも出ない。スポーンエッグと設計メモリは一覧に出さない。
     * 珍しい型の強み（バックパック内蔵・満タン1.5倍・作業1.5倍速）を持つ。
     */
    @GameTest(template = "empty")
    public static void scytheKindAndStrengths(GameTestHelper helper) {
        helper.assertTrue(AndroidKind.SCYTHE.ordinal() == 10, "大鎌型の並びの位置が変わった（保存に使う）");
        for (AndroidKind[] list : new AndroidKind[][]{AndroidKind.ruinKinds(), AndroidKind.prototypes(), AndroidKind.hiddenKinds()}) {
            helper.assertFalse(Set.of(list).contains(AndroidKind.SCYTHE), "ほかの入手の型に入っている");
        }
        var random = net.minecraft.util.RandomSource.create(7);
        for (int i = 0; i < 400; i++) {
            helper.assertTrue(RaidWaves.kind(5, 20, i % 60, random) != AndroidKind.SCYTHE, "防衛戦の部隊に大鎌型が出た");
        }
        for (String id : Set.of("scythe_android_spawn_egg", AndroidKind.SCYTHE.memoryId())) {
            helper.assertTrue(BuiltInRegistries.ITEM.get(Singulo.id(id)) != Items.AIR, "アイテムが登録されていない: " + id);
            helper.assertTrue(SinguloItems.HIDDEN.contains(id), "一覧に出さないアイテムに入っていない: " + id);
        }
        ItemStack memory = item(AndroidKind.SCYTHE.memoryId());
        helper.assertTrue(memory.getRarity() == Rarity.EPIC, "設計メモリの名前が紫（エピック）でない");
        helper.assertTrue(AndroidStationBlockEntity.memoryKind(memory) == AndroidKind.SCYTHE, "組立ステーションが大鎌型と認識しない");
        ScytheAndroid s = scythe(helper, new BlockPos(2, 1, 2));
        RuinAndroid blade = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        helper.assertTrue(s.builtInPack(), "バックパックを内蔵していない");
        helper.assertTrue(s.maxCharge() * 2 == blade.maxCharge() * 3, "充電の満タンが1.5倍でない");
        helper.assertTrue(s.workTicks(30) == 20, "作業が1.5倍速でない");
        s.discard();
        helper.succeed();
    }

    /** 設計メモリは、最後の記録者の光輪1つを使って特異点封入台で作る（ほかに作り方はない）。 */
    @GameTest(template = "empty")
    public static void haloHoldsTheScytheDesign(GameTestHelper helper) {
        ItemStack halo = item("archivist_halo"), memory = item(AndroidKind.SCYTHE.memoryId());
        int found = 0;
        for (var holder : helper.getLevel().getRecipeManager().getRecipes()) {
            if (!ItemStack.isSameItem(holder.value().getResultItem(helper.getLevel().registryAccess()), memory)) continue;
            found++;
            helper.assertTrue(holder.value() instanceof MachineRecipe r && r.station().equals("singularity_encapsulator")
                    && r.ingredients().stream().anyMatch(i -> i.ingredient().test(halo) && i.count() == 1), "光輪を使わない作り方がある: " + holder.id());
        }
        helper.assertTrue(found == 1, "設計メモリの作り方が1つでない: " + found);
        helper.succeed();
    }

    /** 刈り取り: 前の広い扇に当たり、当てた相手を押し返さずに手前へ引き込む。真後ろには当たらない。 */
    @GameTest(template = HUGE, batch = "scythe_moves", timeoutTicks = 60)
    public static void reapDrawsFoesInward(GameTestHelper helper) {
        floor(helper);
        ScytheAndroid s = scythe(helper, new BlockPos(7, 1, 5));
        Zombie front = dummy(helper, new BlockPos(7, 1, 8)), side = dummy(helper, new BlockPos(10, 1, 6)), behind = dummy(helper, new BlockPos(7, 1, 2));
        Vec3 hold = s.position().add(0, 0, ScytheAndroid.GATHER_FRONT);
        helper.runAfterDelay(3, () -> {
            double sideWas = side.position().distanceTo(hold);
            helper.assertTrue(s.reap() == 2, "前と横の2体に当たらない");
            helper.assertTrue(behind.getHealth() == 200, "真後ろに当たった");
            helper.runAfterDelay(16, () -> {
                helper.assertTrue(front.position().distanceTo(hold) < 0.9, "正面の相手が手前へ来ない: " + front.position().distanceTo(hold));
                helper.assertTrue(side.position().distanceTo(hold) < sideWas * 0.5, "横の相手が手前へ来ない: " + side.position().distanceTo(hold));
                helper.succeed();
            });
        });
    }

    /** 引き寄せ: 離れた相手を目の前へまとめる。壁の向こう、敵でないモブ、吹き飛ばしを受けない相手は動かない。 */
    @GameTest(template = HUGE, batch = "scythe_moves", timeoutTicks = 60)
    public static void hookGathersDistantFoes(GameTestHelper helper) {
        floor(helper);
        ScytheAndroid s = scythe(helper, new BlockPos(7, 1, 2));
        s.makeGuard(java.util.UUID.randomUUID(), helper.absolutePos(new BlockPos(7, 1, 2)), RuinAndroid.MODE_GUARD, 0);
        Zombie far = dummy(helper, new BlockPos(7, 1, 9)), wide = dummy(helper, new BlockPos(10, 1, 7));
        Zombie walled = dummy(helper, new BlockPos(2, 1, 7)), heavy = dummy(helper, new BlockPos(8, 1, 6));
        heavy.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        Cow cow = helper.spawn(EntityType.COW, new BlockPos(6, 1, 5));
        cow.goalSelector.removeAllGoals(g -> true);
        for (int y = 1; y <= 3; y++) {
            for (int x = 1; x <= 4; x++) helper.setBlock(new BlockPos(x, y, 5), Blocks.STONE);
        }
        Vec3 hold = s.position().add(0, 0, ScytheAndroid.GATHER_FRONT);
        helper.runAfterDelay(3, () -> {
            Vec3 walledAt = walled.position(), heavyAt = heavy.position(), cowAt = cow.position();
            helper.assertTrue(s.hook(helper.getLevel()) == 2, "引いた数が2体でない");
            helper.runAfterDelay(18, () -> {
                helper.assertTrue(far.position().distanceTo(hold) < 1.6 && wide.position().distanceTo(hold) < 1.6,
                        "離れた相手が集まらない: " + far.position().distanceTo(hold) + ", " + wide.position().distanceTo(hold));
                helper.assertTrue(walled.position().distanceTo(walledAt) < 0.05 && walled.getHealth() == 200, "壁の向こうの相手に届いた");
                helper.assertTrue(heavy.position().distanceTo(heavyAt) < 0.6 && heavy.getHealth() < 200, "吹き飛ばしを受けない相手が動いた、または当たらない");
                helper.assertTrue(cow.position().distanceTo(cowAt) < 0.6 && cow.getHealth() == cow.getMaxHealth(), "敵でないモブを巻き込んだ");
                helper.succeed();
            });
        });
    }

    /** 皆既: 黒い太陽が周りの敵を中心へ集め、一閃がまとめて当たる。落ちているアイテムとブロックには触れない。 */
    @GameTest(template = HUGE, batch = "scythe_totality", timeoutTicks = 200)
    public static void totalityGathersThenCuts(GameTestHelper helper) {
        floor(helper);
        ScytheAndroid s = scythe(helper, new BlockPos(7, 1, 3));
        s.openCore();
        Vec3 core = s.core();
        helper.assertTrue(core.distanceTo(s.position().add(0, ScytheAndroid.CORE_HEIGHT, ScytheAndroid.CORE_FRONT)) < 0.01, "黒い太陽の位置が違う: " + core);
        Zombie[] foes = {dummy(helper, new BlockPos(2, 1, 7)), dummy(helper, new BlockPos(12, 1, 8)), dummy(helper, new BlockPos(7, 1, 12)), dummy(helper, new BlockPos(9, 1, 2))};
        helper.setBlock(new BlockPos(5, 1, 6), Blocks.GLASS);
        ItemEntity drop = helper.spawnItem(Items.DIAMOND, new BlockPos(7, 1, 7));
        int[] t = {0};
        Vec3[] dropAt = new Vec3[1];
        helper.onEachTick(() -> {
            t[0]++;
            if (t[0] == 5) dropAt[0] = drop.position();
            if (t[0] >= 5 && t[0] < 5 + ScytheAndroid.TOTALITY - ScytheAndroid.TOTALITY_OPEN) s.gather(helper.getLevel(), t[0]);
            if (t[0] != 5 + ScytheAndroid.TOTALITY - ScytheAndroid.TOTALITY_OPEN) return;
            float[] before = new float[foes.length];
            for (int i = 0; i < foes.length; i++) {
                double d = foes[i].getBoundingBox().getCenter().distanceTo(core);
                helper.assertTrue(d < 2, i + " 体目が中心に集まらない: " + d);
                before[i] = foes[i].getHealth();
                helper.assertTrue(before[i] < 200, i + " 体目に潮汐のダメージが入らない");
            }
            helper.assertTrue(s.totalityCut(helper.getLevel()) == foes.length, "一閃が全員に当たらない");
            for (int i = 0; i < foes.length; i++) {
                helper.assertTrue(Math.abs(before[i] - foes[i].getHealth() - ScytheAndroid.CUT_DAMAGE) < 0.01, "一閃のダメージが違う");
            }
            helper.assertTrue(drop.isAlive() && drop.position().distanceTo(dropAt[0]) < 0.3, "落ちているアイテムが動いた");
            helper.assertBlockPresent(Blocks.GLASS, new BlockPos(5, 1, 6));
            helper.succeed();
        });
    }

    /** 目の前が壁なら、黒い太陽は壁の手前に開く（壁の中や向こうに出ない）。 */
    @GameTest(template = HUGE, batch = "scythe_moves")
    public static void coreOpensInFrontOfWalls(GameTestHelper helper) {
        floor(helper);
        ScytheAndroid s = scythe(helper, new BlockPos(7, 1, 5));
        for (int y = 1; y <= 3; y++) helper.setBlock(new BlockPos(7, y, 7), Blocks.STONE);
        s.openCore();
        double z = s.core().z - s.getZ();
        helper.assertTrue(z > 0.5 && z < 1.1, "壁の手前に開かない: " + z);
        helper.succeed();
    }

    /** AI つき: 離れた相手を引き寄せて刈り、囲まれたら皆既 → 一閃までつなぐ。使った電力は技の分だけ。 */
    @GameTest(template = HUGE, batch = "scythe_ai", timeoutTicks = 500)
    public static void combatHooksReapsAndReachesTotality(GameTestHelper helper) {
        floor(helper);
        ScytheAndroid s = scythe(helper, new BlockPos(7, 1, 2));
        Zombie target = dummy(helper, new BlockPos(7, 1, 9)), other = dummy(helper, new BlockPos(9, 1, 9));
        s.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        s.setTarget(target);
        s.setNoAi(false);
        s.readyOnlyForTest(ScytheAndroid.STATE_HOOK);
        int full = s.charge();
        helper.onEachTick(() -> {
            if (s.getTarget() == null && target.isAlive()) s.setTarget(target);
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(s.state() == ScytheAndroid.STATE_HOOK, "離れた相手に引き寄せを使わない"))
                .thenExecute(() -> helper.assertTrue(s.charge() == full - ScytheAndroid.COST_HOOK, "引き寄せの電力が違う"))
                .thenWaitUntil(() -> helper.assertTrue(s.state() == ScytheAndroid.STATE_REAP, "引き寄せたあとに刈らない"))
                .thenExecute(() -> s.readyOnlyForTest(ScytheAndroid.STATE_TOTALITY))
                .thenWaitUntil(() -> helper.assertTrue(s.state() == ScytheAndroid.STATE_TOTALITY, "皆既を使わない"))
                .thenWaitUntil(() -> helper.assertTrue(s.state() == ScytheAndroid.STATE_TOTALITY_CUT, "一閃に移らない"))
                .thenWaitUntil(() -> helper.assertTrue(s.state() == RuinAndroid.STATE_IDLE, "一閃のあと構えに戻らない"))
                .thenExecute(() -> helper.assertTrue(target.getHealth() <= 200 - ScytheAndroid.CUT_DAMAGE && other.getHealth() <= 200 - ScytheAndroid.CUT_DAMAGE,
                        "皆既の一閃が2体に当たっていない"))
                .thenSucceed();
    }

    /** 最後の電力で払った技は出し切ってから、充電へ移る。 */
    @GameTest(template = HUGE, batch = "scythe_low_charge", timeoutTicks = 200)
    public static void finishesTheLastReapBeforeRecharging(GameTestHelper helper) {
        floor(helper);
        ScytheAndroid s = scythe(helper, new BlockPos(7, 1, 4));
        Zombie target = dummy(helper, new BlockPos(7, 1, 6));
        s.setCharge(ScytheAndroid.COST_REAP);
        s.readyAllMovesForTest();
        s.setTarget(target);
        s.setNoAi(false);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(target.getHealth() < 200, "最後の一振りが当たらない"))
                .thenWaitUntil(() -> helper.assertTrue(!s.active(), "最後の一振りのあと、充電へ移らない"))
                .thenSucceed();
    }

    /** ボスには刃が当たるだけで、引き寄せも黒い太陽も位置を動かさない。 */
    @GameTest(template = HUGE, batch = "scythe_moves", timeoutTicks = 60)
    public static void bossesAreNotDragged(GameTestHelper helper) {
        floor(helper);
        ScytheAndroid s = scythe(helper, new BlockPos(7, 1, 3));
        LivingEntity wither = helper.spawn(EntityType.WITHER, new BlockPos(7, 1, 9));
        ((net.minecraft.world.entity.Mob) wither).setNoAi(true);
        s.openCore();
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(s.hook(helper.getLevel()) == 0 && s.gather(helper.getLevel(), 1) == 0, "ボスを引いた");
            helper.assertTrue(wither.getDeltaMovement().horizontalDistance() < 0.5, "ボスの動きが変わった");
            wither.discard();
            helper.succeed();
        });
    }
}
