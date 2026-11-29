package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 九尾（0.24.0）: 浮かぶ高さ・尾の数と段階・素顔・薙ぎの高さ・持ち込まれた護衛を巻き込まない。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class NineTailsGameTests {
    private static final String EMPTY = "empty";

    private NineTailsGameTests() {}

    /** 近くにプレイヤーがいないので、自分からは狙わない（技は手で始める）。 */
    private static NineTails boss(GameTestHelper h, BlockPos at) {
        NineTails b = SinguloEntities.NINE_TAILS.get().create(h.getLevel());
        b.moveTo(Vec3.atBottomCenterOf(h.absolutePos(at)), 0, 0);
        h.getLevel().addFreshEntity(b);
        b.skipEmerging();
        return b;
    }

    private static Husk dummy(GameTestHelper h, BlockPos at) {
        Husk husk = h.spawn(EntityType.HUSK, at);
        // NoAI also disables travel and ground contact. Keep normal physics without autonomous movement.
        husk.goalSelector.removeAllGoals(goal -> true);
        husk.targetSelector.removeAllGoals(goal -> true);
        husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
        husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
        husk.setHealth(200);
        return husk;
    }

    /** 床から約1ブロック浮かぶ。 */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void nineTailsHovers(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(4, 0, 4));
        h.runAfterDelay(60, () -> {
            double above = b.getY() - h.absolutePos(new BlockPos(4, 0, 4)).getY();
            h.assertTrue(Math.abs(above - NineTails.HOVER) < 0.25, "浮かぶ高さが違う: " + above);
            b.discard();
            h.succeed();
        });
    }

    /** 体力半分で段階2（尾9本からちぎれ始め、減るほど少なくなる）。尽きても倒れず、尾が全部落ちて素顔になり、その間は傷つかない。 */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void nineTailsLosesTailsAndUnmasks(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(4, 0, 4));
        h.runAfterDelay(2, () -> {
            h.assertTrue(b.tails() == 9 && b.phase() == 1, "はじめの尾の数が違う: " + b.tails());
            b.setHealth(b.getMaxHealth() * 0.45F);
        });
        h.runAfterDelay(5, () -> {
            h.assertTrue(b.phase() == 2 && b.tails() < 9 && b.tails() > 5, "段階2で尾が減り始めない: " + b.phase() + " " + b.tails());
            b.setHealth(b.getMaxHealth() * 0.02F);
        });
        h.runAfterDelay(8, () -> {
            h.assertTrue(b.tails() == 5, "体力が尽きかけて尾が5本にならない: " + b.tails());
            float max = b.getMaxHealth();
            b.hurt(b.damageSources().fellOutOfWorld(), 99999);
            h.assertTrue(b.isAlive() && b.phase() == 3 && b.tails() == 0 && b.unmaskTicks() > 0,
                    "尽きて素顔にならない: " + b.phase() + " " + b.tails() + " " + b.getHealth());
            NineTails restored = SinguloEntities.NINE_TAILS.get().create(h.getLevel());
            restored.load(b.saveWithoutId(new CompoundTag()));
            h.assertTrue(restored.purgeTails() == 5 && restored.unmaskTicks() == b.unmaskTicks(),
                    "再読み込みで外れた尾の本数・演出の時刻が変わった");
            h.assertTrue(Math.abs(b.getHealth() - max * NineTails.UNMASKED_HEALTH) < 1, "素顔の体力が違う: " + b.getHealth());
            h.assertTrue(b.getBbHeight() < 2, "素顔の大きさにならない: " + b.getBbHeight());
            float before = b.getHealth();
            b.hurt(b.damageSources().magic(), 20);
            h.assertTrue(b.getHealth() == before, "面が割れる間に傷ついた");
        });
        h.runAfterDelay(8 + NineTails.UNMASK_TICKS + 5, () -> {
            h.assertTrue(b.unmaskTicks() == 0 && !b.isNoGravity(), "素顔になって床に降りない");
            b.hurt(b.damageSources().fellOutOfWorld(), 99999);
            h.assertTrue(b.isDeadOrDying(), "素顔のあとで倒れない");
            h.succeed();
        });
    }

    /** /kill（コマンド）は、尾があってもそのまま倒す。 */
    @GameTest(template = EMPTY)
    public static void nineTailsDiesToKillCommand(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(4, 0, 4));
        b.kill();
        h.assertTrue(b.isDeadOrDying() && b.phase() == 1, "/kill で倒れない: " + b.phase());
        h.succeed();
    }

    /** 尾の高い薙ぎは立っている相手に当たり、低い薙ぎは一段高い所（足が床から 0.6 より上）の相手に当たらない。 */
    @GameTest(template = EMPTY, timeoutTicks = 140)
    public static void nineTailsSweepsHaveHeights(GameTestHelper h) {
        NineTails high = boss(h, new BlockPos(1, 0, 2));
        Husk standing = dummy(h, new BlockPos(1, 0, 5));
        h.setBlock(new BlockPos(6, 0, 5), Blocks.STONE);
        NineTails low = boss(h, new BlockPos(6, 0, 2));
        Husk raised = dummy(h, new BlockPos(6, 1, 5));
        int len = NineTails.Move.SWEEP_HIGH.length;
        // 扇が重ならないように、1つずつ振る
        h.runAfterDelay(20, () -> high.startMove(NineTails.Move.SWEEP_HIGH, standing));
        h.runAfterDelay(20 + len + 2, () -> {
            h.assertTrue(standing.getHealth() < standing.getMaxHealth(), "高い薙ぎが立っている相手に当たらない");
            raised.setHealth(raised.getMaxHealth());
            low.startMove(NineTails.Move.SWEEP_LOW, raised);
        });
        h.runAfterDelay(20 + 2 * (len + 2), () -> {
            h.assertTrue(raised.getHealth() == raised.getMaxHealth(), "低い薙ぎが一段高い相手に当たった");
            high.discard();
            low.discard();
            h.succeed();
        });
    }

    /** 尾の砲の3連射は飛び道具（NineTailsOrb）として飛び、相手に当たると消える。 */
    @GameTest(template = EMPTY, timeoutTicks = 160)
    public static void nineTailsShotsFlyAndHit(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(4, 0, 1));
        Husk target = dummy(h, new BlockPos(4, 0, 7));
        h.runAfterDelay(20, () -> b.startMove(NineTails.Move.TRIPLE_SHOT, target));
        h.runAfterDelay(20 + 16, () -> h.assertTrue(!h.getLevel().getEntitiesOfClass(NineTailsOrb.class, b.getBoundingBox().inflate(16)).isEmpty(),
                "弾が飛び道具として出ない"));
        h.runAfterDelay(20 + NineTails.Move.TRIPLE_SHOT.length + 20, () -> {
            h.assertTrue(target.getHealth() < target.getMaxHealth(), "弾が当たらない");
            h.assertTrue(h.getLevel().getEntitiesOfClass(NineTailsOrb.class, b.getBoundingBox().inflate(16)).isEmpty(), "弾が残っている");
            b.discard();
            h.succeed();
        });
    }

    /** 持ち込まれた護衛のアンドロイドは、技に巻き込まない（妨害で止まっている間は傷つかない）。 */
    @GameTest(template = EMPTY, timeoutTicks = 120)
    public static void nineTailsSparesGuardAndroids(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(4, 0, 2));
        RuinAndroid guard = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel());
        guard.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 0, 5))), 0, 0);
        h.getLevel().addFreshEntity(guard);
        guard.makeGuard(java.util.UUID.randomUUID(), h.absolutePos(new BlockPos(7, 0, 7)), RuinAndroid.MODE_FOLLOW, 0);
        guard.setNoAi(true);
        h.runAfterDelay(20, () -> b.startMove(NineTails.Move.SWEEP_HIGH, guard));
        h.runAfterDelay(20 + NineTails.Move.SWEEP_HIGH.length + 2, () -> {
            h.assertTrue(guard.getHealth() == guard.getMaxHealth(), "護衛のアンドロイドを斬った: " + guard.getHealth());
            b.discard();
            guard.discard();
            h.succeed();
        });
    }

    private static NineTails unmasked(GameTestHelper h, BlockPos at) {
        NineTails b = boss(h, at);
        b.hurt(b.damageSources().fellOutOfWorld(), 99999);
        h.assertTrue(b.purgeTails() == 9, "九本の状態からパージした尾の数が違う");
        return b;
    }

    private static void atMoveTick(GameTestHelper h, NineTails b, int t) {
        h.assertTrue(b.moveTicks() == t, "技の " + t + " tick を待機中: " + b.moveTicks());
    }

    private static boolean untouched(Husk husk) {
        return husk.getHealth() == husk.getMaxHealth();
    }

    @GameTest(template = EMPTY, timeoutTicks = 80)
    public static void nineTailsDashRespectsItsWidthAndCover(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(4, 0, 1));
        Husk target = dummy(h, new BlockPos(4, 0, 7));
        Husk inside = dummy(h, new BlockPos(3, 0, 4));
        Husk outside = dummy(h, new BlockPos(1, 0, 4));
        Husk screened = dummy(h, new BlockPos(6, 0, 4));
        for (int z = 2; z <= 7; z++) {
            h.setBlock(new BlockPos(5, 0, z), Blocks.GLASS);
            h.setBlock(new BlockPos(5, 1, z), Blocks.GLASS);
            h.setBlock(new BlockPos(5, 2, z), Blocks.GLASS);
        }
        h.runAfterDelay(10, () -> b.startMove(NineTails.Move.TAIL_DASH, target));
        h.startSequence().thenWaitUntil(() -> atMoveTick(h, b, NineTails.DASH_WINDUP))
                .thenExecute(() -> h.assertTrue(untouched(inside), "突進の予告中に命中した"))
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.DASH_WINDUP + NineTails.DASH_TRAVEL))
                .thenExecute(() -> {
                    h.assertTrue(!untouched(inside) && untouched(outside) && untouched(screened), "突進の幅・側壁の遮蔽が違う");
                    b.discard();
                }).thenSucceed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 120)
    public static void nineTailsGravityWellLocksAndDrawsBeforeCrush(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(4, 0, 1));
        Husk aim = dummy(h, new BlockPos(4, 0, 4));
        Husk inner = dummy(h, new BlockPos(4, 0, 5));
        Husk drawn = dummy(h, new BlockPos(1, 0, 4));
        Husk covered = dummy(h, new BlockPos(7, 0, 4));
        h.setBlock(new BlockPos(6, 0, 4), Blocks.STONE);
        h.setBlock(new BlockPos(6, 1, 4), Blocks.STONE);
        Vec3 cast = aim.position();
        h.runAfterDelay(10, () -> {
            b.startMove(NineTails.Move.GRAVITY_WELL, aim);
            aim.setPos(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(0, 0, 0))));
        });
        h.startSequence()
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.GRAVITY_PULL_START - 1))
                .thenExecute(() -> h.assertTrue(Math.abs(drawn.position().subtract(cast).horizontalDistance() - 3) < 0.05,
                        "予告の途中に引き寄せた"))
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.WELL_HIT - 1))
                .thenExecute(() -> {
                    h.assertTrue(b.aim().subtract(cast).horizontalDistance() < 0.005, "井戸が走り去った相手を追った");
                    double drawDistance = drawn.position().subtract(cast).horizontalDistance();
                    h.assertTrue(drawDistance < 2.88, "縁の敵を引き寄せていない: " + drawDistance);
                    h.assertTrue(untouched(inner) && untouched(drawn), "井戸が収縮前にダメージを与えた");
                    h.assertTrue(Math.abs(covered.position().subtract(cast).horizontalDistance() - 3) < 0.05, "壁越しに引き寄せた");
                })
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.WELL_HIT))
                .thenExecute(() -> {
                    h.assertTrue(!untouched(inner) && untouched(aim) && untouched(covered), "井戸の中心・退避・遮蔽の判定が違う");
                    b.discard();
                }).thenSucceed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 145)
    public static void nineTailsBellGateLeavesGapsAndStopsAtCover(GameTestHelper h) {
        NineTails b = unmasked(h, new BlockPos(4, 0, 1));
        Husk center = dummy(h, new BlockPos(4, 0, 5));
        Husk flank = dummy(h, new BlockPos(1, 0, 5));
        Husk gap = dummy(h, new BlockPos(5, 0, 5));
        Husk covered = dummy(h, new BlockPos(7, 0, 6));
        h.setBlock(new BlockPos(7, 0, 3), Blocks.STONE);
        h.setBlock(new BlockPos(7, 1, 3), Blocks.STONE);
        h.runAfterDelay(NineTails.UNMASK_TICKS + 5, () -> {
            b.startMove(NineTails.Move.TWIN_DASH, center);
            h.assertTrue(b.move() == NineTails.Move.BELL_GATE, "旧技が重力鈴の技に移行していない");
        });
        h.startSequence()
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.GATE_FIRST - 1))
                .thenExecute(() -> h.assertTrue(untouched(center) && untouched(flank), "予告の間に鈴が当たった"))
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.GATE_FIRST))
                .thenExecute(() -> h.assertTrue(!untouched(center) && untouched(flank) && untouched(gap), "初撃が中央一本になっていない"))
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.GATE_SECOND))
                .thenExecute(() -> {
                    h.assertTrue(!untouched(flank) && untouched(gap) && untouched(covered), "脇の線・安全な間・遮蔽の判定が違う");
                    h.assertTrue(b.position().subtract(b.origin()).horizontalDistance() < 0.05, "構えてから術者が足を滑らせた");
                    b.discard();
                }).thenSucceed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 145)
    public static void nineTailsBellPealAlternatesOuterAndInner(GameTestHelper h) {
        NineTails b = unmasked(h, new BlockPos(4, 0, 4));
        Husk inner = dummy(h, new BlockPos(4, 0, 5));
        Husk outer = dummy(h, new BlockPos(4, 0, 7));
        Husk evades = dummy(h, new BlockPos(5, 0, 4));
        Husk outside = dummy(h, new BlockPos(0, 0, 0));
        h.runAfterDelay(NineTails.UNMASK_TICKS + 5, () -> b.startMove(NineTails.Move.BELL_PEAL, outer));
        h.startSequence()
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.PEAL_FIRST))
                .thenExecute(() -> {
                    h.assertTrue(!untouched(outer) && untouched(inner) && untouched(evades), "初撃の輪の内側に安全地帯がない");
                    evades.setPos(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 0, 7))));
                })
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.PEAL_SECOND))
                .thenExecute(() -> {
                    h.assertTrue(!untouched(inner) && untouched(evades) && untouched(outside), "返しの鐘の内外判定が違う");
                    b.discard();
                }).thenSucceed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 140)
    public static void nineTailsBellSuspendCanBeBracedOrLeft(GameTestHelper h) {
        NineTails b = unmasked(h, new BlockPos(4, 0, 1));
        Husk aim = dummy(h, new BlockPos(4, 0, 5));
        Husk standing = dummy(h, new BlockPos(4, 0, 6));
        Husk crouched = dummy(h, new BlockPos(5, 0, 5));
        crouched.setShiftKeyDown(true);
        double floor = standing.getY();
        h.runAfterDelay(NineTails.UNMASK_TICKS + 5, () -> {
            b.startMove(NineTails.Move.BELL_SUSPEND, aim);
            aim.setPos(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(0, 0, 5))));
        });
        h.startSequence()
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.SUSPEND_HIT - 1))
                .thenExecute(() -> {
                    h.assertTrue(untouched(standing), "予告中に重力が反転した");
                    h.assertTrue(crouched.onGround(), "しゃがんだ敵が接地していない: " + crouched.position());
                })
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.SUSPEND_HIT + 1))
                .thenExecute(() -> {
                    h.assertTrue(!untouched(standing) && standing.getY() > floor + 0.2, "重力を反転して持ち上げていない");
                    h.assertTrue(untouched(aim) && untouched(crouched) && crouched.onGround(), "退避または接地中のしゃがみが効かない");
                    b.discard();
                }).thenSucceed();
    }
}
