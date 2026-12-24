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
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** 大鎌型アンドロイド「エクリプス」（1.0.0）: 型の扱いと強み・光輪からの設計・刈り取り・返し刃・引き寄せ・月輪・影渡り・大技「皆既」・合技「四重皆既」。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ScytheGameTests {
    private static final String HUGE = "huge";

    private ScytheGameTests() {}

    private static void floor(GameTestHelper helper) {
        // 床が構造ブロックを上書きすると範囲を取れなくなるので、先に覚える
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(helper);
        // 前のテストの敵が近くに残ると、群れの数に入る
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateQuietProgramFixture(helper);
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
        io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(s, Vec3.atBottomCenterOf(helper.absolutePos(at)), 0, 0);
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
    @GameTest(setupTicks = 20, template = "empty")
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
    @GameTest(setupTicks = 20, template = "empty")
    public static void haloHoldsTheScytheDesign(GameTestHelper helper) {
        ItemStack halo = item("archivist_halo"), memory = item(AndroidKind.SCYTHE.memoryId());
        int found = 0;
        for (var holder : helper.getLevel().getRecipeManager().getRecipes()) {
            if (!ItemStack.isSameItem(holder.getResultItem(helper.getLevel().registryAccess()), memory)) continue;
            found++;
            helper.assertTrue(holder instanceof MachineRecipe r && r.station().equals("singularity_encapsulator")
                    && r.ingredients().stream().anyMatch(i -> i.ingredient().test(halo) && i.count() == 1), "光輪を使わない作り方がある: " + holder.getId());
        }
        helper.assertTrue(found == 1, "設計メモリの作り方が1つでない: " + found);
        helper.succeed();
    }

    /** 刈り取り: 前の広い扇に当たり、当てた相手を押し返さずに手前へ引き込む。真後ろには当たらない。 */
    @GameTest(setupTicks = 20, template = HUGE, batch = "scythe_moves", timeoutTicks = 60)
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
    @GameTest(setupTicks = 20, template = HUGE, batch = "scythe_moves_2", timeoutTicks = 60)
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
    @GameTest(setupTicks = 20, template = HUGE, batch = "scythe_totality", timeoutTicks = 200)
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
    @GameTest(setupTicks = 20, template = HUGE, batch = "scythe_moves_3")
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
    @GameTest(setupTicks = 20, template = HUGE, batch = "scythe_ai", timeoutTicks = 500)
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
    @GameTest(setupTicks = 20, template = HUGE, batch = "scythe_low_charge", timeoutTicks = 200)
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
    @GameTest(setupTicks = 20, template = HUGE, batch = "scythe_moves_4", timeoutTicks = 60)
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

    /** 返し刃: 刈り取りの直後でも当たり、相手をその場で浮かせる（間合いから押し出さない）。 */
    @GameTest(setupTicks = 20, template = HUGE, batch = "scythe_moves_5", timeoutTicks = 60)
    public static void riseLiftsFoesInPlace(GameTestHelper helper) {
        floor(helper);
        ScytheAndroid s = scythe(helper, new BlockPos(7, 1, 5));
        Zombie foe = dummy(helper, new BlockPos(7, 1, 7));
        double[] top = {foe.getY()};
        helper.onEachTick(() -> top[0] = Math.max(top[0], foe.getY()));
        helper.runAfterDelay(3, () -> {
            s.reap();
            float was = foe.getHealth();
            helper.assertTrue(s.rise() == 1, "返し刃が当たらない");
            helper.assertTrue(Math.abs(was - foe.getHealth() - ScytheAndroid.RISE_DAMAGE) < 0.01, "返し刃のダメージが違う: " + (was - foe.getHealth()));
            double y = foe.getY();
            Vec3 at = foe.position();
            helper.runAfterDelay(16, () -> {
                helper.assertTrue(top[0] > y + 0.4, "浮かない: " + (top[0] - y));
                helper.assertTrue(foe.position().subtract(at).horizontalDistance() < 1, "横へ押し出した");
                helper.succeed();
            });
        });
    }

    /** 月輪: 行きと帰りに1回ずつ当たり、帰りに手前へ引く。壁の向こうには届かず、ボスには当たるが動かさない。 */
    @GameTest(setupTicks = 20, template = HUGE, batch = "scythe_rings", timeoutTicks = 100)
    public static void ringBladesCutTwiceAndDrag(GameTestHelper helper) {
        floor(helper);
        ScytheAndroid s = scythe(helper, new BlockPos(7, 1, 2));
        Zombie far = dummy(helper, new BlockPos(7, 1, 11)), heavy = dummy(helper, new BlockPos(7, 1, 7)), aside = dummy(helper, new BlockPos(13, 1, 4));
        heavy.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        int[] t = {0};
        Vec3[] was = new Vec3[2];
        helper.onEachTick(() -> {
            t[0]++;
            if (t[0] < 3) return;
            int at = t[0] - 3 + ScytheAndroid.RINGS_THROW;
            if (at == ScytheAndroid.RINGS_THROW) {
                was[0] = far.position();
                was[1] = heavy.position();
                s.aimRings(far.getBoundingBox().getCenter());
            }
            s.sweepRings(helper.getLevel(), at);
            if (at == ScytheAndroid.RINGS_TURN) {
                helper.assertTrue(Math.abs(200 - far.getHealth() - ScytheAndroid.RINGS_OUT_DAMAGE) < 0.01, "行きに1回だけ当たっていない: " + far.getHealth());
            }
            if (at != ScytheAndroid.RINGS_CATCH + 10) return;
            float once = ScytheAndroid.RINGS_OUT_DAMAGE + ScytheAndroid.RINGS_BACK_DAMAGE;
            helper.assertTrue(Math.abs(200 - far.getHealth() - once) < 0.01, "行きと帰りの1回ずつになっていない: " + far.getHealth());
            helper.assertTrue(far.getZ() < was[0].z - 4, "帰りに手前へ引かない: " + (was[0].z - far.getZ()));
            helper.assertTrue(heavy.position().distanceTo(was[1]) < 0.6, "吹き飛ばしを受けない相手が動いた");
            helper.assertTrue(aside.getHealth() == 200, "道から外れた相手に当たった");
            helper.succeed();
        });
    }

    /** 投げる前の円刃は手元にある（前に投げた所や、ほかの技の中心に残っていない。クライアントは新しい道が届く前に描き始めることがある）。 */
    @GameTest(template = HUGE, batch = "scythe_rings", timeoutTicks = 200)
    public static void ringBladesStartFromTheHand(GameTestHelper helper) {
        floor(helper);
        ScytheAndroid s = scythe(helper, new BlockPos(2, 1, 2));
        s.targetSelector.removeAllGoals(g -> true);
        s.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        s.aimRings(s.position().add(0, 1.15, 8));
        s.placeFx(helper.absoluteVec(new Vec3(12, 2, 12)));
        s.setPos(helper.absoluteVec(new Vec3(12.5, 1, 4.5)));
        Zombie foe = dummy(helper, new BlockPos(12, 1, 10));
        s.setCharge(s.maxCharge());
        s.readyOnlyForTest(ScytheAndroid.STATE_RINGS);
        s.setTarget(foe);
        s.setNoAi(false);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(s.state() == ScytheAndroid.STATE_RINGS, "月輪を使わない"))
                .thenExecuteFor(ScytheAndroid.RINGS_THROW - 1, () -> {
                    for (int side = -1; side <= 1; side += 2) {
                        double away = s.ringAt(side, ScytheAndroid.RINGS_THROW + 0.5F).distanceTo(s.position().add(0, 1.15, 0));
                        helper.assertTrue(away < 1, "投げる前の円刃が手元にない: " + away);
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(foe.getHealth() < 200, "円刃が当たらない"))
                .thenSucceed();
    }

    /** 円刃は壁の手前で折り返し、狭い通路では横へふくらまない。 */
    @GameTest(setupTicks = 20, template = HUGE, batch = "scythe_rings_2")
    public static void ringBladesStayInsideWalls(GameTestHelper helper) {
        floor(helper);
        ScytheAndroid s = scythe(helper, new BlockPos(7, 1, 2));
        for (int y = 1; y <= 3; y++) {
            for (int z = 1; z <= 10; z++) {
                helper.setBlock(new BlockPos(6, y, z), Blocks.STONE);
                helper.setBlock(new BlockPos(8, y, z), Blocks.STONE);
            }
            helper.setBlock(new BlockPos(7, y, 9), Blocks.STONE);
        }
        s.aimRings(s.position().add(0, 1, 11));
        double z = s.core().z - s.getZ();
        helper.assertTrue(z > 5 && z < 6.5, "壁の手前で折り返さない: " + z);
        ringsAvoidBlocks(helper, s);
        // 帰りだけ通る所（行きと左右が入れ替わる）に石が1個だけある
        for (BlockPos p : BlockPos.betweenClosed(6, 1, 1, 8, 3, 10)) helper.setBlock(p, Blocks.AIR);
        helper.setBlock(new BlockPos(6, 2, 9), Blocks.STONE);
        s.aimRings(s.position().add(0, 1.15, 11));
        helper.assertTrue(s.core().z - s.getZ() > 10, "開いた所で手前に折り返した");
        ringsAvoidBlocks(helper, s);

        // 体の正面は空いているが、右手だけが壁の角に入る。胴から投げる補正を行き帰りの軌道にも使う。
        helper.setBlock(new BlockPos(6, 2, 9), Blocks.AIR);
        for (int wallZ = 3; wallZ <= 6; wallZ++) helper.setBlock(new BlockPos(8, 2, wallZ), Blocks.STONE);
        s.setPos(s.position().add(0.40, 0, 0.18));
        s.aimRings(s.position().add(0, 1.15, 11));
        helper.assertTrue(s.core().z - s.getZ() > 10, "壁の角で投げられない");
        ringsAvoidBlocks(helper, s);
        helper.succeed();
    }

    private static void ringsAvoidBlocks(GameTestHelper helper, ScytheAndroid s) {
        for (int t = ScytheAndroid.RINGS_THROW; t <= ScytheAndroid.RINGS_CATCH; t++) {
            for (int side = -1; side <= 1; side += 2) {
                Vec3 at = s.ringAt(side, t);
                helper.assertTrue(helper.getLevel().getBlockState(BlockPos.containing(at)).isAir(), "円刃が壁の中を通った: " + t + ", " + at.subtract(s.position()));
            }
        }
    }

    /** 影渡り: 相手の背後の安全な足場へ移り、相手を向く。背後が壁や穴でふさがっていれば移らない。 */
    @GameTest(setupTicks = 20, template = HUGE, batch = "scythe_shadow")
    public static void shadowStepLandsBehindOnSafeGround(GameTestHelper helper) {
        floor(helper);
        ScytheAndroid s = scythe(helper, new BlockPos(7, 1, 2));
        Zombie foe = dummy(helper, new BlockPos(7, 1, 7));
        foe.setNoAi(true);
        foe.setOnGround(true);
        foe.setYRot(180);
        foe.yBodyRot = 180;                                     // 大鎌型の方（北）を向いている
        helper.assertTrue(s.shadowStep(helper.getLevel(), foe), "背後へ移らない");
        helper.assertTrue(s.getZ() > foe.getZ() + 1.5 && Math.abs(s.getX() - foe.getX()) < 0.1 && Math.abs(s.getY() - foe.getY()) < 0.01,
                "背後の床に立っていない: " + s.position().subtract(foe.position()));
        helper.assertTrue(s.shadowCut(helper.getLevel()) == 1, "移った先から当たらない");
        s.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(7, 1, 2))));
        // 背後と両脇を、壁・穴・溶岩でふさぐ
        for (int x = 4; x <= 10; x++) {
            for (int z = 7; z <= 11; z++) {
                BlockPos p = new BlockPos(x, 1, z);
                if (x == 7 && z == 7) continue;
                if (x < 7) helper.setBlock(p, Blocks.STONE);
                else if (x == 7) helper.setBlock(p.below(), Blocks.AIR);
                else helper.setBlock(p, Blocks.LAVA);
                if (x < 7) helper.setBlock(p.above(), Blocks.STONE);
            }
        }
        Vec3 was = s.position();
        helper.assertTrue(!s.shadowStep(helper.getLevel(), foe) && s.position().equals(was), "危ない所へ移った: " + s.position().subtract(foe.position()));
        for (BlockPos p : BlockPos.betweenClosed(4, 0, 6, 11, 2, 12)) helper.setBlock(p, Blocks.AIR);
        helper.succeed();
    }

    /** AI つき: 刈り取りが当たれば返し刃へつなぎ、離れた引けない相手には円刃を、1体だけの手ごわい相手には影渡りを使う。 */
    @GameTest(setupTicks = 20, template = HUGE, batch = "scythe_ai_moves", timeoutTicks = 500)
    public static void combatChoosesRingsShadowAndRise(GameTestHelper helper) {
        floor(helper);
        ScytheAndroid s = scythe(helper, new BlockPos(7, 1, 2));
        Zombie target = dummy(helper, new BlockPos(7, 1, 9));
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        s.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        s.setTarget(target);
        s.setNoAi(false);
        s.readyOnlyForTest(ScytheAndroid.STATE_RINGS);
        helper.onEachTick(() -> {
            if (s.getTarget() == null && target.isAlive()) s.setTarget(target);
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(s.state() == ScytheAndroid.STATE_RINGS, "離れた引けない相手に円刃を使わない"))
                .thenWaitUntil(() -> helper.assertTrue(s.state() == RuinAndroid.STATE_IDLE, "円刃のあと構えに戻らない"))
                .thenExecute(() -> {
                    helper.assertTrue(target.getHealth() <= 200 - ScytheAndroid.RINGS_OUT_DAMAGE - ScytheAndroid.RINGS_BACK_DAMAGE, "円刃が2回当たっていない");
                    s.readyOnlyForTest(ScytheAndroid.STATE_SHADOW);
                })
                .thenWaitUntil(() -> helper.assertTrue(s.state() == ScytheAndroid.STATE_SHADOW_CUT, "影渡りを使わない"))
                .thenExecute(() -> helper.assertTrue(s.distanceTo(target) < ScytheAndroid.REAP_REACH, "相手のそばに現れない: " + s.distanceTo(target)))
                .thenWaitUntil(() -> helper.assertTrue(s.state() == RuinAndroid.STATE_IDLE, "影渡りのあと構えに戻らない"))
                .thenExecute(() -> s.readyOnlyForTest(ScytheAndroid.STATE_REAP))
                .thenWaitUntil(() -> helper.assertTrue(s.state() == ScytheAndroid.STATE_RISE, "刈り取りから返し刃へつながない"))
                .thenSucceed();
    }

    private static RuinAndroid ally(GameTestHelper helper, EntityType<? extends RuinAndroid> type, BlockPos at, java.util.UUID owner) {
        RuinAndroid a = type.create(helper.getLevel());
        io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(a, Vec3.atBottomCenterOf(helper.absolutePos(at)), 0, 0);
        helper.getLevel().addFreshEntity(a);
        a.makeGuard(owner, helper.absolutePos(at), RuinAndroid.MODE_GUARD, 0);
        a.targetSelector.removeAllGoals(g -> true);
        a.setCharge(a.maxCharge());
        return a;
    }

    /** 合技の仲間: 型の違う3体がそろってはじめて見つかる。同じ型の重なり・別の持ち主・大鎌型は数えない。 */
    @GameTest(setupTicks = 20, template = HUGE, batch = "scythe_partners")
    public static void grandNeedsThreeDifferentAllies(GameTestHelper helper) {
        floor(helper);
        var owner = java.util.UUID.randomUUID();
        ScytheAndroid s = scythe(helper, new BlockPos(7, 1, 2));
        s.makeGuard(owner, helper.absolutePos(new BlockPos(7, 1, 2)), RuinAndroid.MODE_GUARD, 0);
        ally(helper, SinguloEntities.BLADE_ANDROID.get(), new BlockPos(4, 1, 2), owner);
        ally(helper, SinguloEntities.BLADE_ANDROID.get(), new BlockPos(3, 1, 2), owner);
        ally(helper, SinguloEntities.AXE_ANDROID.get(), new BlockPos(10, 1, 2), owner);
        ally(helper, SinguloEntities.SCYTHE_ANDROID.get(), new BlockPos(11, 1, 2), owner);
        ally(helper, SinguloEntities.WHIP_ANDROID.get(), new BlockPos(12, 1, 2), java.util.UUID.randomUUID());
        helper.assertTrue(s.findPartners(helper.getLevel()).isEmpty(), "型の違う仲間が3体いないのに、合技を撃てる");
        RuinAndroid last = ally(helper, SinguloEntities.SABER_ANDROID.get(), new BlockPos(6, 1, 4), owner);
        helper.assertTrue(s.findPartners(helper.getLevel()).size() == ScytheAndroid.PARTNERS, "型の違う3体がそろっても見つからない");
        last.setCharge(RuinAndroid.COST_ASSIST);
        helper.assertTrue(s.findPartners(helper.getLevel()).isEmpty(), "充電の足りない仲間を呼んだ");
        for (RuinAndroid a : helper.getLevel().getEntitiesOfClass(RuinAndroid.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(helper))) a.discard();
        helper.succeed();
    }

    /** 合技: 4体で黒い太陽を育てて一閃する。全員が1回ずつ充電を使い、終われば仲間は元の行動へ戻る。 */
    @GameTest(setupTicks = 20, template = HUGE, batch = "scythe_grand", timeoutTicks = 400)
    public static void grandTotalityStrikesWithAllies(GameTestHelper helper) {
        grand(helper, null, false);
    }

    /** 発動後に最初の相手がいなくなっても、大鎌型と仲間は合技を終えるまで充電と修理に戻らない。 */
    @GameTest(template = HUGE, batch = "scythe_grand_station", timeoutTicks = 400)
    public static void grandAlliesDoNotLeaveToRecharge(GameTestHelper helper) {
        grand(helper, null, true);
    }

    /** 黒い太陽が開ききってから一閃が当たるまでの間に仲間が欠けても、一閃は出ない。 */
    @GameTest(template = HUGE, batch = "scythe_grand_late", timeoutTicks = 400)
    public static void grandTotalityFailsWhenAnAllyFallsBeforeTheHit(GameTestHelper helper) {
        grand(helper, ScytheAndroid.STATE_GRAND_CUT, false);
    }

    /** 合技の途中で仲間が欠けたら、一閃は出ず、残った仲間もすぐ元へ戻る。 */
    @GameTest(setupTicks = 20, template = HUGE, batch = "scythe_grand_broken", timeoutTicks = 400)
    public static void grandTotalityFailsWhenAnAllyFalls(GameTestHelper helper) {
        grand(helper, ScytheAndroid.STATE_GRAND, false);
    }

    /** 合技の黒い太陽は、狙う相手の真上ではなく群れの真ん中に開く。引けない相手は一閃の範囲に残し、壁は越えない。 */
    @GameTest(setupTicks = 20, template = HUGE, batch = "scythe_grand_core")
    public static void grandCoreOpensOverTheCrowd(GameTestHelper helper) {
        floor(helper);
        ScytheAndroid s = scythe(helper, new BlockPos(7, 1, 1));
        Zombie near = dummy(helper, new BlockPos(7, 1, 3));
        for (int x : new int[]{3, 5, 9, 11}) dummy(helper, new BlockPos(x, 1, 12));
        s.openGrandCore(near);
        double z = s.core().z - near.getZ();
        helper.assertTrue(Math.abs(z - 7.2) < 0.1 && Math.abs(s.core().x - near.getX()) < 0.1, "群れの真ん中に開かない: " + z);
        near.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        s.openGrandCore(near);
        helper.assertTrue(near.getBoundingBox().getCenter().distanceTo(s.core()) < ScytheAndroid.GRAND_RADIUS, "引けない相手が一閃から外れる");
        near.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0);
        for (int x = 0; x <= 14; x++) helper.setBlock(new BlockPos(x, 4, 7), Blocks.STONE);
        s.openGrandCore(near);
        helper.assertTrue(s.core().z < helper.absoluteVec(new Vec3(0, 0, 7)).z, "壁の向こうに開いた");
        for (int x = 0; x <= 14; x++) helper.setBlock(new BlockPos(x, 4, 7), Blocks.AIR);
        helper.succeed();
    }

    /** 合技の待ち時間は、ほかの技を出し続けている間も進む（戦い続けていても、やがて撃てる）。 */
    @GameTest(setupTicks = 20, template = HUGE, batch = "scythe_grand_wait", timeoutTicks = 300)
    public static void grandBecomesReadyDuringNonstopFighting(GameTestHelper helper) {
        floor(helper);
        var owner = java.util.UUID.randomUUID();
        ScytheAndroid s = scythe(helper, new BlockPos(7, 1, 5));
        s.makeGuard(owner, helper.absolutePos(new BlockPos(7, 1, 5)), RuinAndroid.MODE_GUARD, 0);
        s.targetSelector.removeAllGoals(g -> true);
        RuinAndroid[] allies = {ally(helper, SinguloEntities.BLADE_ANDROID.get(), new BlockPos(3, 1, 3), owner),
                ally(helper, SinguloEntities.KATANA_ANDROID.get(), new BlockPos(11, 1, 3), owner), ally(helper, SinguloEntities.AXE_ANDROID.get(), new BlockPos(5, 1, 2), owner)};
        Zombie target = dummy(helper, new BlockPos(7, 1, 7));
        s.setCharge(s.maxCharge());
        s.setTarget(target);
        s.setNoAi(false);
        boolean[] fought = {false};
        helper.onEachTick(() -> {
            if (s.getTarget() == null && target.isAlive()) s.setTarget(target);
            target.setHealth(200);
            fought[0] |= s.state() == ScytheAndroid.STATE_REAP;
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(s.state() == ScytheAndroid.STATE_GRAND_CALL, "戦い続けると合技を呼びかけない"))
                .thenExecute(() -> {
                    helper.assertTrue(fought[0], "呼びかけの前に戦っていない");
                    s.discard();
                    for (RuinAndroid a : allies) a.discard();
                })
                .thenSucceed();
    }

    /** 1体で使う皆既も、最初に狙った相手が倒れたからといって、残りの相手を集めたまま充電に戻らない。 */
    @GameTest(template = HUGE, batch = "scythe_totality_station", timeoutTicks = 300)
    public static void totalityIsFinishedBeforeRecharging(GameTestHelper helper) {
        floor(helper);
        var owner = java.util.UUID.randomUUID();
        ScytheAndroid s = scythe(helper, new BlockPos(7, 1, 3));
        BlockPos home = new BlockPos(7, 1, 1);
        helper.setBlock(home, io.github.genichimaruo.singulo.registry.SinguloBlocks.ANDROID_STATION.get());
        s.makeGuard(owner, helper.absolutePos(home), RuinAndroid.MODE_GUARD, 0);
        register(io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, home), s);
        s.targetSelector.removeAllGoals(g -> true);
        s.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        Zombie first = dummy(helper, new BlockPos(7, 1, 8)), other = dummy(helper, new BlockPos(9, 1, 9));
        s.setCharge(s.maxCharge());
        s.tickCount = 200;                              // 出てきてから5秒は帰らない決まりを、過ぎたことにする
        s.readyOnlyForTest(ScytheAndroid.STATE_TOTALITY);
        s.setTarget(first);
        s.setNoAi(false);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(s.state() == ScytheAndroid.STATE_TOTALITY, "皆既を使わない"))
                .thenExecute(() -> {
                    first.discard();
                    s.setTarget(null);
                })
                .thenExecuteAfter(21, () -> helper.assertTrue(s.state() == ScytheAndroid.STATE_TOTALITY, "最初の相手が消えると皆既の途中で帰った: " + s.state()))
                .thenWaitUntil(() -> helper.assertTrue(other.getHealth() <= 200 - ScytheAndroid.CUT_DAMAGE, "残った相手に一閃が当たらない: " + other.getHealth()))
                .thenWaitUntil(() -> helper.assertTrue(s.state() == RuinAndroid.STATE_RETREAT, "技のあと充電に戻らない: " + s.state()))
                .thenExecute(s::discard)
                .thenSucceed();
    }

    private static void register(AndroidStationBlockEntity station, RuinAndroid android) {
        try {
            var field = AndroidStationBlockEntity.class.getDeclaredField("androids");
            field.setAccessible(true);
            ((java.util.UUID[]) field.get(station))[0] = android.getUUID();
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** broken: 仲間が1体欠ける時の、大鎌型の状態（null なら欠けない）。station: 4体のステーションを置き、発動後に最初の相手を消す。 */
    private static void grand(GameTestHelper helper, @org.jetbrains.annotations.Nullable Integer broken, boolean station) {
        floor(helper);
        var owner = java.util.UUID.randomUUID();
        ScytheAndroid s = scythe(helper, new BlockPos(7, 1, 3));
        s.makeGuard(owner, helper.absolutePos(new BlockPos(7, 1, 3)), RuinAndroid.MODE_GUARD, 0);
        s.targetSelector.removeAllGoals(g -> true);
        s.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        RuinAndroid[] allies = {ally(helper, SinguloEntities.BLADE_ANDROID.get(), new BlockPos(3, 1, 3), owner),
                ally(helper, SinguloEntities.KATANA_ANDROID.get(), new BlockPos(11, 1, 3), owner), ally(helper, SinguloEntities.MEDIC_ANDROID.get(), new BlockPos(5, 1, 2), owner)};
        if (station) {
            for (int i = 0; i <= allies.length; i++) {
                RuinAndroid a = i == allies.length ? s : allies[i];
                BlockPos home = new BlockPos(3 + i * 3, 1, 1);
                helper.setBlock(home, io.github.genichimaruo.singulo.registry.SinguloBlocks.ANDROID_STATION.get());
                a.makeGuard(owner, helper.absolutePos(home), RuinAndroid.MODE_GUARD, 0);
                register(io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, home), a);
                a.targetSelector.removeAllGoals(g -> true);
                a.setCharge(a.maxCharge());
                a.tickCount = 200;                      // 出てきてから5秒は帰らない決まりを、過ぎたことにする
            }
        }
        Zombie target = dummy(helper, new BlockPos(7, 1, 9)), other = dummy(helper, new BlockPos(11, 1, 10));
        s.setCharge(s.maxCharge());
        s.setTarget(target);
        s.readyOnlyForTest(ScytheAndroid.STATE_GRAND_CALL);
        s.setNoAi(false);
        int full = s.charge();
        helper.onEachTick(() -> {
            if (s.getTarget() == null && target.isAlive()) s.setTarget(target);
        });
        var steps = helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(s.state() == ScytheAndroid.STATE_GRAND_CALL, "合技を呼びかけない"))
                .thenExecute(() -> helper.assertTrue(s.charge() == full, "そろう前に充電を使った"))
                .thenWaitUntil(() -> helper.assertTrue(s.state() == ScytheAndroid.STATE_GRAND, "そろっても黒い太陽が開かない"))
                .thenExecute(() -> {
                    helper.assertTrue(s.charge() == full - ScytheAndroid.COST_GRAND, "合技の充電が違う");
                    for (RuinAndroid a : allies) {
                        helper.assertTrue(a.state() == RuinAndroid.STATE_ASSIST && a.charge() <= a.maxCharge() - RuinAndroid.COST_ASSIST, a.kind() + " が力を貸していない: " + a.charge());
                    }
                });
        if (station) {
            steps.thenExecute(() -> {
                target.discard();
                s.setTarget(null);
            }).thenExecuteAfter(20, () -> helper.assertTrue(s.state() == ScytheAndroid.STATE_GRAND, "最初の相手が消えると合技の途中で帰った"));
        }
        if (broken != null) {
            if (broken == ScytheAndroid.STATE_GRAND) steps.thenIdle(20);
            steps.thenWaitUntil(() -> helper.assertTrue(s.state() == broken, "技が進まない"))
                    .thenExecute(() -> allies[0].discard())
                    .thenWaitUntil(() -> helper.assertTrue(s.state() == RuinAndroid.STATE_IDLE, "仲間が欠けても合技が止まらない"))
                    .thenExecuteAfter(3, () -> {
                        helper.assertTrue(target.getHealth() > 200 - ScytheAndroid.GRAND_DAMAGE, "欠けたのに一閃が当たった");
                        helper.assertTrue(allies[1].state() != RuinAndroid.STATE_ASSIST && allies[2].state() != RuinAndroid.STATE_ASSIST, "残った仲間が戻らない");
                    });
        } else {
            steps.thenWaitUntil(() -> helper.assertTrue(s.state() == ScytheAndroid.STATE_GRAND_CUT, "一閃に移らない"))
                    .thenWaitUntil(() -> helper.assertTrue(s.state() == RuinAndroid.STATE_IDLE, "一閃のあと構えに戻らない"))
                    .thenExecuteAfter(3, () -> {
                        if (!station) helper.assertTrue(target.getHealth() <= 200 - ScytheAndroid.GRAND_DAMAGE, "一閃が最初の相手に当たっていない");
                        helper.assertTrue(other.getHealth() <= 200 - ScytheAndroid.GRAND_DAMAGE, "一閃がもう1体に当たっていない: " + other.getHealth());
                        for (RuinAndroid a : allies) helper.assertTrue(a.state() != RuinAndroid.STATE_ASSIST, a.kind() + " が元へ戻らない");
                    });
        }
        steps.thenExecute(() -> {
            s.discard();
            for (RuinAndroid a : allies) a.discard();
        }).thenSucceed();
    }
}
