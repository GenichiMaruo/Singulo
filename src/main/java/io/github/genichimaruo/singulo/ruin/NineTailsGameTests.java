package io.github.genichimaruo.singulo.ruin;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.compat.KnownMovement;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloDamageTypes;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** 九尾（0.24.0）: 浮かぶ高さ・尾の数と段階・素顔・薙ぎの高さ・持ち込まれた護衛を巻き込まない。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class NineTailsGameTests {
    private static final String EMPTY = "empty";

    private NineTailsGameTests() {}

    /** At the reported combat distance Suspend used to be the last attack and the sole eligible one. */
    @GameTest(template = EMPTY)
    public static void nineTailsCanRepeatTheOnlyWeightedAttack(GameTestHelper h) {
        var suspend = NineTails.Move.BELL_SUSPEND;
        var gate = NineTails.Move.BELL_GATE;
        var peal = NineTails.Move.BELL_PEAL;
        RandomSource actual = RandomSource.create(251);
        for (boolean elevated : List.of(false, true)) {
            int weight = suspend.weight * NineTails.affinity(suspend, 12.54, elevated);
            var only = new ArrayList<>(Collections.nCopies(weight, suspend));
            h.assertTrue(NineTails.drawMove(only, suspend, actual) == suspend, "唯一の候補を再使用できない");
        }
        h.assertTrue(NineTails.drawMove(List.of(), suspend, actual) == null, "射程外で技を選んだ");
        // With an alternative, skip the previous attack but preserve every other ticket's weight.
        RandomSource expected = RandomSource.create(997);
        actual.setSeed(997);
        List<NineTails.Move> others = List.of(gate, peal, peal, peal);
        for (int i = 0; i < 80; i++) {
            var choices = new ArrayList<>(List.of(suspend, gate, peal, suspend, peal, peal));
            h.assertTrue(NineTails.drawMove(choices, suspend, actual) == others.get(expected.nextInt(others.size())),
                    "前回以外の技の抽選比率が変わった");
        }
        h.succeed();
    }

    /** 近くにプレイヤーがいないので、自分からは狙わない（技は手で始める）。 */
    private static NineTails boss(GameTestHelper h, BlockPos at) {
        NineTails b = SinguloEntities.NINE_TAILS.get().create(h.getLevel());
        b.moveTo(h.absolutePos(at), 0, 0);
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

    /**
     * 尾の高い薙ぎは立っている相手に当たる。低い薙ぎは段差に逃げた相手にも（その足場の高さで）当たり、跳んでいる相手
     * （足もとの下の地面から 0.6 より上）には当たらない。
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "boss_sweep_heights")
    public static void nineTailsSweepsHaveHeights(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(h, 2);
        NineTails high = boss(h, new BlockPos(1, 0, 2));
        Husk standing = dummy(h, new BlockPos(1, 0, 5));
        h.setBlock(new BlockPos(6, 0, 5), Blocks.STONE);
        NineTails low = boss(h, new BlockPos(6, 0, 2));
        Husk stepped = dummy(h, new BlockPos(6, 1, 5));
        Husk[] airborne = new Husk[1];
        int len = NineTails.Move.SWEEP_HIGH.length;
        // 扇が重ならないように、1つずつ振る
        h.runAfterDelay(20, () -> high.startMove(NineTails.Move.SWEEP_HIGH, standing));
        h.runAfterDelay(20 + len + 2, () -> {
            h.assertTrue(standing.getHealth() < standing.getMaxHealth(), "高い薙ぎが立っている相手に当たらない");
            stepped.setHealth(stepped.getMaxHealth());
            low.startMove(NineTails.Move.SWEEP_LOW, stepped);
        });
        h.runAfterDelay(20 + 2 * (len + 2), () -> {
            h.assertTrue(stepped.getHealth() < stepped.getMaxHealth(), "段差に逃げた相手に低い薙ぎが当たらない");
            standing.discard();
            stepped.setHealth(stepped.getMaxHealth());
            airborne[0] = dummy(h, new BlockPos(1, 0, 5));
            airborne[0].setNoGravity(true);
            airborne[0].setDeltaMovement(Vec3.ZERO);
            airborne[0].setPos(airborne[0].getX(), airborne[0].getY() + 1.2, airborne[0].getZ());
            airborne[0].setOnGround(false);
            high.startMove(NineTails.Move.SWEEP_LOW, airborne[0]);
        });
        h.runAfterDelay(20 + 3 * (len + 2), () -> {
            h.assertTrue(airborne[0].getHealth() == airborne[0].getMaxHealth(), "跳んでいる相手に低い薙ぎが当たった");
            high.discard();
            low.discard();
            h.succeed();
        });
    }

    /** 柱の上（高所）に逃げた相手には、その高さまで浮き上がる。 */
    @GameTest(template = EMPTY, timeoutTicks = 120)
    public static void nineTailsRisesToAPerchedTarget(GameTestHelper h) {
        for (int y = 0; y < 4; y++) {
            h.setBlock(new BlockPos(4, y, 6), Blocks.STONE);
        }
        NineTails b = boss(h, new BlockPos(4, 0, 2));
        Husk perched = dummy(h, new BlockPos(4, 4, 6));
        double ground = b.getY();                           // 出したときは床に立っている
        double[] top = {ground};
        h.onEachTick(() -> {
            if (b.isAlive()) {
                b.setTarget(perched);
                top[0] = Math.max(top[0], b.getY());     // 技で相手が柱から落ちると降りるので、いちばん高い所を見る
            }
        });
        h.runAfterDelay(80, () -> {
            h.assertTrue(top[0] - ground > 4.2, "高所の相手の高さまで浮き上がらない: " + (top[0] - ground));
            b.discard();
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
        guard.moveTo(h.absolutePos(new BlockPos(4, 0, 5)), 0, 0);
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

    @GameTest(template = "huge", timeoutTicks = 120)
    public static void nineTailsGravityWellLocksAndDrawsBeforeCrush(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(4, 0, 1));
        Husk aim = dummy(h, new BlockPos(4, 0, 4));
        Husk inner = dummy(h, new BlockPos(4, 0, 5));
        Husk drawn = dummy(h, new BlockPos(1, 0, 4));
        Husk rim = dummy(h, new BlockPos(4, 0, 10));
        Husk airborne = dummy(h, new BlockPos(4, 0, 7));
        Husk covered = dummy(h, new BlockPos(7, 0, 4));
        h.setBlock(new BlockPos(6, 0, 4), Blocks.STONE);
        h.setBlock(new BlockPos(6, 1, 4), Blocks.STONE);
        Vec3 cast = aim.position();
        h.runAfterDelay(10, () -> {
            b.startMove(NineTails.Move.GRAVITY_WELL, aim);
            aim.setPos(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(0, 0, 12))));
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
                    h.assertTrue(rim.position().subtract(cast).horizontalDistance() < 5.8, "6ブロック先まで井戸の引力が届かない");
                    airborne.setPos(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 3, 7))));
                    airborne.setDeltaMovement(0, 0, 0);
                    h.assertTrue(untouched(inner) && untouched(drawn), "井戸が収縮前にダメージを与えた");
                    h.assertTrue(Math.abs(covered.position().subtract(cast).horizontalDistance() - 3) < 0.05, "壁越しに引き寄せた");
                })
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.WELL_HIT))
                .thenExecute(() -> {
                    h.assertTrue(!untouched(inner) && untouched(aim) && untouched(covered), "井戸の中心・退避・遮蔽の判定が違う");
                    h.assertTrue(airborne.getY() > cast.y + 2.5 && !untouched(airborne), "広がった内円の上空に圧壊が届かない");
                    b.discard();
                }).thenSucceed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 145)
    public static void nineTailsBellGateLeavesGapsAndStopsAtCover(GameTestHelper h) {
        NineTails b = unmasked(h, new BlockPos(4, 0, 1));
        Husk center = dummy(h, new BlockPos(4, 0, 5));
        Husk flank = dummy(h, new BlockPos(1, 0, 5));
        Husk gap = dummy(h, new BlockPos(6, 0, 5));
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

    @GameTest(template = "huge", timeoutTicks = 145)
    public static void nineTailsBellPealAlternatesOuterAndInner(GameTestHelper h) {
        NineTails b = unmasked(h, new BlockPos(4, 0, 4));
        Husk inner = dummy(h, new BlockPos(4, 0, 5));
        Husk outer = dummy(h, new BlockPos(4, 0, 7));
        Husk evades = dummy(h, new BlockPos(5, 0, 4));
        Husk outside = dummy(h, new BlockPos(14, 0, 4));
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

    @GameTest(template = EMPTY, timeoutTicks = 140, batch = "boss_bell_suspend")
    public static void nineTailsBellSuspendCanBeBracedOrLeft(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(h, 2);
        NineTails b = unmasked(h, new BlockPos(4, 0, 1));
        Husk aim = dummy(h, new BlockPos(4, 0, 5));
        Husk standing = dummy(h, new BlockPos(4, 0, 6));
        Husk crouched = dummy(h, new BlockPos(5, 0, 5));
        crouched.setShiftKeyDown(true);
        double floor = standing.getY();
        h.runAfterDelay(NineTails.UNMASK_TICKS + 5, () -> {
            b.startMove(NineTails.Move.BELL_SUSPEND, aim);
            aim.setPos(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(0, 0, 1))));
        });
        h.startSequence()
                .thenWaitUntil(() -> {
                    // Observe the warning on its exact tick, rather than an action that can run on the hit tick on 1.20.1.
                    atMoveTick(h, b, NineTails.SUSPEND_HIT - 1);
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

    @GameTest(template = "huge", timeoutTicks = 150)
    public static void nineTailsBellCascadeLocksEachOfThreeMarks(GameTestHelper h) {
        NineTails b = unmasked(h, new BlockPos(7, 0, 2));
        Husk runner = dummy(h, new BlockPos(3, 0, 6));
        Husk first = dummy(h, new BlockPos(3, 0, 7));
        Husk second = dummy(h, new BlockPos(8, 0, 7));
        Husk finalRim = dummy(h, new BlockPos(14, 0, 11));
        Vec3 markTwo = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(8, 0, 6)));
        Vec3 markThree = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(11, 0, 11)));
        int one = NineTails.CASCADE_FIRST, two = one + NineTails.CASCADE_GAP, three = two + NineTails.CASCADE_GAP;
        h.runAfterDelay(NineTails.UNMASK_TICKS + 5, () -> {
            b.startMove(NineTails.Move.BELL_CASCADE, runner);
            runner.setPos(markTwo);
        });
        h.startSequence().thenWaitUntil(() -> atMoveTick(h, b, one - 1))
                .thenExecute(() -> h.assertTrue(untouched(first) && untouched(runner), "連鈴の初撃が予告中に当たった"))
                .thenWaitUntil(() -> atMoveTick(h, b, one))
                .thenExecute(() -> h.assertTrue(!untouched(first) && untouched(second) && untouched(runner), "初撃が固定した印から外れた"))
                .thenWaitUntil(() -> atMoveTick(h, b, two - NineTails.CASCADE_LOCK))
                .thenExecute(() -> {
                    h.assertTrue(b.aim().distanceTo(markTwo) < 0.01, "第二の印を相手の足元に移していない");
                    runner.setPos(markThree);
                })
                .thenWaitUntil(() -> atMoveTick(h, b, two))
                .thenExecute(() -> h.assertTrue(!untouched(second) && untouched(runner) && untouched(finalRim), "第二の印が移動中の相手を追った"))
                .thenWaitUntil(() -> atMoveTick(h, b, three - NineTails.CASCADE_LOCK))
                .thenExecute(() -> {
                    h.assertTrue(b.aim().distanceTo(markThree) < 0.01, "終撃の印を新しい足元に移していない");
                    runner.setPos(markTwo);
                })
                .thenWaitUntil(() -> atMoveTick(h, b, three))
                .thenExecute(() -> {
                    h.assertTrue(untouched(runner) && finalRim.getHealth() < first.getHealth(), "終撃の広い縁・威力・退避の判定が違う");
                    b.discard();
                }).thenSucceed();
    }

    @GameTest(template = "huge", timeoutTicks = 150)
    public static void nineTailsBellCascadeCanBeOutrun(GameTestHelper h) {
        NineTails b = unmasked(h, new BlockPos(7, 0, 2));
        Husk runner = dummy(h, new BlockPos(1, 0, 8));
        h.runAfterDelay(NineTails.UNMASK_TICKS + 5, () -> b.startMove(NineTails.Move.BELL_CASCADE, runner));
        h.onEachTick(() -> {
            if (b.move() == NineTails.Move.BELL_CASCADE) {
                runner.setDeltaMovement(0.28, runner.getDeltaMovement().y, 0);
            }
        });
        int finish = NineTails.CASCADE_FIRST + 2 * NineTails.CASCADE_GAP;
        h.startSequence().thenWaitUntil(() -> atMoveTick(h, b, finish + 1))
                .thenExecute(() -> {
                    double escaped = runner.position().subtract(b.aim()).horizontalDistance();
                    h.assertTrue(untouched(runner) && escaped > NineTails.CASCADE_FINISH_RADIUS,
                            "通常のダッシュ速度でも三連の印を抜けられない: " + escaped);
                    b.discard();
                }).thenSucceed();
    }

    @GameTest(template = "huge", timeoutTicks = 150)
    public static void nineTailsBellBreakerTravelsThroughJumpsWithAnOpenBack(GameTestHelper h) {
        NineTails b = unmasked(h, new BlockPos(7, 0, 4));
        Husk front = dummy(h, new BlockPos(7, 0, 8));
        Husk far = dummy(h, new BlockPos(13, 0, 14));
        Husk center = dummy(h, new BlockPos(7, 0, 5));
        Husk back = dummy(h, new BlockPos(7, 0, 1));
        Husk jumper = dummy(h, new BlockPos(9, 0, 7));
        Husk covered = dummy(h, new BlockPos(11, 0, 4));
        h.setBlock(new BlockPos(9, 0, 4), Blocks.GLASS);
        h.setBlock(new BlockPos(9, 1, 4), Blocks.GLASS);
        h.runAfterDelay(NineTails.UNMASK_TICKS + 5, () -> b.startMove(NineTails.Move.BELL_BREAKER, front));
        h.startSequence().thenWaitUntil(() -> atMoveTick(h, b, NineTails.BREAKER_HIT))
                .thenExecute(() -> {
                    h.assertTrue(untouched(front) && untouched(far), "波が出た瞬間に遠くまで当たった");
                    jumper.setDeltaMovement(0, 0.42, 0);
                })
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.BREAKER_HIT + 7))
                .thenExecute(() -> h.assertTrue(!untouched(front) && untouched(far) && !untouched(jumper), "波の到達前に遠方へ当たった、またはジャンプで重力波を抜けた"))
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.BREAKER_HIT + NineTails.BREAKER_TRAVEL))
                .thenExecute(() -> {
                    h.assertTrue(!untouched(far) && untouched(center) && untouched(back) && untouched(covered),
                            "射程・内側・背中の切れ目・遮蔽のどれかが違う");
                    b.discard();
                }).thenSucceed();
    }

    /** 尾の旋回: 全方位（背中側も）の届く円の中を薙いで外へはじき飛ばし、円の外には当たらない。予告の間は当たらない。 */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void nineTailsWhirlHitsAllAroundAndThrowsOutward(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(4, 0, 4));
        Husk front = dummy(h, new BlockPos(4, 0, 7));
        Husk behind = dummy(h, new BlockPos(4, 0, 1));
        Husk far = dummy(h, new BlockPos(0, 0, 0));
        h.runAfterDelay(10, () -> b.startMove(NineTails.Move.TAIL_WHIRL, front));
        h.startSequence().thenWaitUntil(() -> atMoveTick(h, b, NineTails.WHIRL_WINDUP))
                .thenExecute(() -> h.assertTrue(untouched(front) && untouched(behind), "旋回の構えの間に当たった"))
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.WHIRL_WINDUP + NineTails.WHIRL_SPIN))
                .thenExecute(() -> {
                    h.assertTrue(!untouched(front) && !untouched(behind) && untouched(far), "旋回が全方位に届かない、または遠くに当たった");
                    double pushed = behind.position().subtract(b.position()).horizontalDistance();
                    h.assertTrue(pushed > 3.6, "外へはじき飛ばさない: " + pushed);
                    b.discard();
                }).thenSucceed();
    }

    /** 懐に居座ると、間を待たずに尾の旋回で払う。 */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void nineTailsPunishesHuggingWithAWhirl(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(4, 0, 4));
        Husk hugger = dummy(h, new BlockPos(5, 0, 4));
        b.setTarget(hugger);
        h.onEachTick(() -> {
            if (b.isAlive() && hugger.isAlive()) {
                Vec3 at = b.position().add(1.4, 0, 0);
                hugger.setPos(at.x, hugger.getY(), at.z);
                b.setTarget(hugger);
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(b.move() == NineTails.Move.TAIL_WHIRL, "懐に居座っても旋回しない: " + b.move());
            b.discard();
        });
    }

    /** 間合いで選ぶ技が変わる: 懐では旋回と薙ぎ、遠くでは砲が選ばれやすい。 */
    @GameTest(template = EMPTY)
    public static void nineTailsPrefersMovesForTheRange(GameTestHelper h) {
        h.assertTrue(NineTails.affinity(NineTails.Move.TAIL_WHIRL, 2) > NineTails.affinity(NineTails.Move.TAIL_WHIRL, 6), "懐で旋回を選びやすくない");
        h.assertTrue(NineTails.affinity(NineTails.Move.SWEEP_HIGH, 2) > NineTails.affinity(NineTails.Move.THRUST, 2), "懐で薙ぎより槍を選びやすい");
        h.assertTrue(NineTails.affinity(NineTails.Move.MORTAR, 14) > NineTails.affinity(NineTails.Move.MORTAR, 5), "遠くで砲を選びやすくない");
        h.assertTrue(NineTails.affinity(NineTails.Move.THRUST, 6) > NineTails.affinity(NineTails.Move.THRUST, 2), "中くらいで槍を選びやすくない");
        h.succeed();
    }

    /** 必殺技「光砲」: 部屋の上空へ浮き上がって溜め、照射の間に当たる所が相手へ寄っていき、届くと焼く（溜めの間は当たらない）。 */
    // 天井の囲いがあると光線が床へ届かない。光線がほかの検査の場所へ届かないよう、別の組で走らせる
    @GameTest(template = EMPTY, timeoutTicks = 260, batch = "nine_tails_rays")
    public static void nineTailsRaysRiseAndBurnTheTarget(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(4, 0, 4));
        Husk target = dummy(h, new BlockPos(4, 0, 7));
        double ground = b.getY();
        h.onEachTick(() -> {
            if (b.isAlive()) b.setTarget(target);
        });
        h.runAfterDelay(10, () -> b.startMove(NineTails.Move.RAYS, target));
        h.startSequence().thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_FIRE - 1))
                .thenExecute(() -> {
                    h.assertTrue(untouched(target), "溜めの間に光線が当たった");
                    h.assertTrue(b.getY() - ground > NineTails.RAY_HEIGHT - 2, "上空へ浮き上がらない: " + (b.getY() - ground));
                })
                .thenWaitUntil(() -> h.assertTrue(!untouched(target), "光線が相手に届かない"))
                .thenExecute(() -> {
                    h.assertTrue(b.move() == NineTails.Move.RAYS && b.moveTicks() < NineTails.RAY_FIRE + NineTails.RAY_TIME,
                            "照射の間に当たらなかった");
                    h.assertTrue(target.isOnFire(), "光線で燃えない");
                    h.assertTrue(target.getDeltaMovement().horizontalDistanceSqr() < 1e-6, "光線が相手を押した: " + target.getDeltaMovement());
                    b.discard();
                }).thenSucceed();
    }

    /** 光砲は続けて当たるので、押したり、動きをサーバーの値で上書きしたり（hurtMarked）しない。歩いて抜け出せるように。 */
    @GameTest(setupTicks = 20, template = EMPTY)
    public static void nineTailsRayLeavesItsTargetFreeToWalk(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(h);
        NineTails b = boss(h, new BlockPos(1, 0, 1));
        for (boolean ray : new boolean[] {true, false}) {
            Husk target = dummy(h, new BlockPos(4, 0, 4));
            target.setDeltaMovement(0.2, 0, 0);
            target.hurtMarked = false;
            h.assertTrue(target.hurt(ray ? SinguloDamageTypes.tailRay(h.getLevel(), b) : h.getLevel().damageSources().mobAttack(b), 7),
                    "攻撃が当たらない");
            boolean free = !target.hurtMarked && target.getDeltaMovement().equals(new Vec3(0.2, 0, 0));
            h.assertTrue(free == ray, (ray ? "光砲が動きを止めた: " : "比べる相手の近接攻撃が押していない: ") + target.getDeltaMovement());
            target.discard();
        }
        b.discard();
        h.succeed();
    }

    @GameTest(template = "forge", timeoutTicks = 170, batch = "nine_tails_salvos")
    public static void nineTailsSoloWithSpectatorsFiresFiveRays(GameTestHelper h) {
        checkSalvo(h, 1, false);
    }

    @GameTest(template = "forge", timeoutTicks = 170, batch = "nine_tails_salvos")
    public static void nineTailsDuoSplitsSevenRays(GameTestHelper h) {
        checkSalvo(h, 2, false);
    }

    @GameTest(template = "forge", timeoutTicks = 170, batch = "nine_tails_salvos")
    public static void nineTailsTrioSplitsNineRaysAndLosesBrokenPorts(GameTestHelper h) {
        checkSalvo(h, 3, true);
    }

    @GameTest(template = "forge", timeoutTicks = 170, batch = "nine_tails_salvos")
    public static void nineTailsLargerPartySharesNineRays(GameTestHelper h) {
        checkSalvo(h, 4, false);
    }

    /** 走る挑戦者: 歩きは、手元から届く移動の通知としてサーバーへ伝える（サーバーの側の速度には、歩きが入らない）。 */
    private static ServerPlayer runner(GameTestHelper h, Vec3 feet) {
        ServerPlayer player = rayPlayer(h, feet, GameType.SURVIVAL);
        // 瞬間移動を受け取ったと返すまで、移動の通知は捨てられる
        for (Object sent : ((EmbeddedChannel) player.connection.connection.channel()).outboundMessages()) {
            if (sent instanceof ClientboundPlayerPositionPacket move) {
                player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(move.getId()));
            }
        }
        return player;
    }

    private static void run(ServerPlayer player, Vec3 step) {
        Vec3 to = player.position().add(step);
        player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(to.x, to.y, to.z, true));
    }

    /** 目の高さは 1.21.1 と同じ（狙い・視線・飛び道具の出る所に効く）。 */
    @GameTest(template = "empty")
    public static void eyesSitAtTheSameHeightAsIn1211(GameTestHelper h) {
        int androids = 0;
        for (var type : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE) {
            if (type.create(h.getLevel()) instanceof RuinAndroid android) {
                androids++;
                h.assertTrue(Math.abs(android.getEyeHeight() - 1.46F) < 1e-4, type + " の目の高さ: " + android.getEyeHeight());
            }
        }
        h.assertTrue(androids == 11, "アンドロイドの種類が違う: " + androids);
        NineTails boss = SinguloEntities.NINE_TAILS.get().create(h.getLevel());
        h.assertTrue(Math.abs(boss.getEyeHeight() - NineTails.HEIGHT * 0.88F) < 1e-4, "九尾の目の高さ: " + boss.getEyeHeight());
        h.succeed();
    }

    /** 実際の動きは、手元から届いた移動で決まる。自分で操る乗り物も、乗り物だけを見ても同じ。復活や乗り換えで、古い動きを引き継がない。 */
    @GameTest(template = "huge", batch = "known_movement")
    public static void knownMovementFollowsThePlayersOwnSteps(GameTestHelper h) {
        ServerPlayer player = runner(h, Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 0, 2))));
        h.assertTrue(KnownMovement.of(player).lengthSqr() == 0, "動く前から動いている: " + KnownMovement.of(player));
        run(player, new Vec3(0.28, 0, 0));
        h.assertTrue(KnownMovement.of(player).distanceTo(new Vec3(0.28, 0, 0)) < 1e-6 && player.getDeltaMovement().horizontalDistanceSqr() < 1e-9,
                "歩いた動きと違う: " + KnownMovement.of(player));

        var boat = new net.minecraft.world.entity.vehicle.Boat(h.getLevel(), player.getX() + 2, player.getY() + 1, player.getZ() + 2);
        h.getLevel().addFreshEntity(boat);
        TestScope.of(h).defer(boat::discard);
        h.assertTrue(player.startRiding(boat, true), "ボートに乗れない");
        player.connection.tick();                          // 操っている乗り物を、受け口に覚えさせる
        Vec3 at = boat.position(), step = new Vec3(0, 0, 0.35);
        boat.setPos(at.add(step));
        var packet = new net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket(boat);
        boat.setPos(at);
        player.connection.handleMoveVehicle(packet);
        h.assertTrue(KnownMovement.of(player).distanceTo(step) < 1e-4 && KnownMovement.of(boat).distanceTo(step) < 1e-4,
                "ボートの動きと違う: " + KnownMovement.of(player) + " " + KnownMovement.of(boat));
        h.succeed();
    }

    /** 重力井戸は足を引くだけで、外へ走る速さを打ち消さない（打ち消すと、技と同時に走り出しても逃げられない）。 */
    @GameTest(template = "huge", timeoutTicks = 120, batch = "nine_tails_runner_well")
    public static void nineTailsGravityWellKeepsARunningPlayersPace(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(4, 0, 1));
        TestScope.of(h).defer(b::discard);
        ServerPlayer player = runner(h, Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 0, 4))));
        Vec3 pace = new Vec3(0, 0, 0.28);
        double[] start = {player.getZ()};
        h.runAfterDelay(10, () -> b.startMove(NineTails.Move.GRAVITY_WELL, player));
        h.onEachTick(() -> {
            if (b.moveTicks() > 0 && b.moveTicks() < NineTails.WELL_HIT) run(player, pace);
        });
        h.startSequence()
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.GRAVITY_PULL_START + NineTails.GRAVITY_PULL_EVERY + 1))
                .thenExecute(() -> {
                    h.assertTrue(player.getZ() > start[0] + 1, "走らせた挑戦者が動いていない: " + (player.getZ() - start[0]));
                    double left = player.getDeltaMovement().z;
                    h.assertTrue(left > 0 && left < pace.z, "外へ走る速さを打ち消した、または引いていない: " + left);
                }).thenSucceed();
    }

    /** 尾の砲の3連射は、走っているプレイヤーの先を狙う。 */
    @GameTest(template = "huge", timeoutTicks = 120, batch = "nine_tails_runner_shot")
    public static void nineTailsTripleShotLeadsARunningPlayer(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(4, 0, 1));
        TestScope.of(h).defer(b::discard);
        ServerPlayer player = runner(h, Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 0, 9))));
        Vec3 pace = new Vec3(0.28, 0, 0);
        h.runAfterDelay(10, () -> {
            b.setTarget(player);
            b.startMove(NineTails.Move.TRIPLE_SHOT, player);
        });
        Vec3[] shotAt = new Vec3[1];
        h.onEachTick(() -> {
            if (b.moveTicks() == NineTails.SHOT_FIRST) shotAt[0] = player.position();
            if (b.moveTicks() > 0) run(player, pace);
        });
        h.startSequence()
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.SHOT_FIRST + 1))
                .thenExecute(() -> {
                    // 九尾は自分でも相手を見つけて寄るので、撃つときの距離は毎回違う。先読みの長さは距離から求める
                    double flight = b.cannonMuzzle(2).distanceTo(shotAt[0].add(0, player.getBbHeight() * 0.5, 0)) / NineTails.SHOT_SPEED;
                    double lead = b.aim().x - shotAt[0].x, want = pace.x * flight * NineTails.SHOT_LEAD;
                    h.assertTrue(want > 0.5 && Math.abs(lead - want) < 0.05, "走っている先を狙っていない: " + lead + " / " + want);
                }).thenSucceed();
    }

    /** 重力鈴は真上へ打ち上げるだけで、走っている向きの速さを残す。 */
    @GameTest(template = "huge", timeoutTicks = 140, batch = "nine_tails_runner_suspend")
    public static void nineTailsBellSuspendKeepsARunningPlayersPace(GameTestHelper h) {
        NineTails b = unmasked(h, new BlockPos(4, 0, 1));
        TestScope.of(h).defer(b::discard);
        ServerPlayer player = runner(h, Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 0, 5))));
        Vec3 pace = new Vec3(0.12, 0, 0);
        h.runAfterDelay(NineTails.UNMASK_TICKS + 5, () -> b.startMove(NineTails.Move.BELL_SUSPEND, player));
        h.onEachTick(() -> {
            if (b.moveTicks() > 0 && b.moveTicks() <= NineTails.SUSPEND_HIT) run(player, pace);
        });
        h.startSequence()
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.SUSPEND_HIT + 1))
                .thenExecute(() -> {
                    Vec3 v = player.getDeltaMovement();
                    h.assertTrue(v.y > 0.6, "打ち上げていない: " + v);
                    h.assertTrue(Math.abs(v.x - pace.x) < 0.02, "打ち上げで、走っている速さが消えた: " + v);
                }).thenSucceed();
    }

    static ServerPlayer rayPlayer(GameTestHelper h, Vec3 feet, GameType mode) {
        var level = h.getLevel();
        UUID id = UUID.randomUUID();
        var profile = new GameProfile(id, "ray-" + id.toString().substring(0, 8));
        var player = new ServerPlayer(level.getServer(), level, profile);
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player);
        TestScope.ownPlayer(h, player);
        player.setGameMode(mode);
        player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(250);
        player.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        player.setHealth(250);
        player.teleportTo(level, feet.x, feet.y, feet.z, 0, 0);
        return player;
    }

    private static void checkSalvo(GameTestHelper h, int party, boolean shed) {
        NineTails b = boss(h, new BlockPos(21, 0, 10));
        TestScope.of(h).defer(b::discard);
        Vec3 center = b.center();
        Vec3[] offsets = {new Vec3(7, 0, 0), new Vec3(0, 0, 6), new Vec3(0, 0, -6), new Vec3(-6, 0, 0)};
        List<ServerPlayer> players = new ArrayList<>();
        for (int i = 0; i < party; i++) players.add(rayPlayer(h, center.add(offsets[i]), GameType.SURVIVAL));
        if (party == 1) {
            rayPlayer(h, center.add(2, 0, 3), GameType.SPECTATOR);
            rayPlayer(h, center.add(3, 0, -2), GameType.CREATIVE);
            rayPlayer(h, center.add(23, 0, 0), GameType.SURVIVAL);
        }
        int expected = party == 1 ? 5 : party == 2 ? 7 : 9;
        Vec3[] marks = new Vec3[NineTails.MAX_RAYS];
        Direction[] faces = new Direction[NineTails.MAX_RAYS];
        h.runAfterDelay(8, () -> b.startMove(NineTails.Move.RAYS, players.get(0)));
        var sequence = h.startSequence().thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_AIM))
                .thenExecute(() -> {
                    assertSalvoPorts(h, b, expected);
                    // An outside mark can strike a gallery wall even when the fighter stands on the floor.
                    for (int i = 0; i < marks.length; i++) if (b.isRayActive(i)) {
                        marks[i] = b.rayPoint(i);
                        faces[i] = b.rayFace(i);
                        assertSalvoContact(h, b, i);
                    }
                }).thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_FIRE))
                .thenExecute(() -> {
                    assertSalvoPorts(h, b, expected);
                    for (int i = 0; i < marks.length; i++) if (marks[i] != null) {
                        assertSalvoContact(h, b, i);
                        h.assertTrue(marks[i].distanceTo(b.rayPoint(i)) < .005 && b.rayFace(i) == faces[i],
                                "予告と初弾の接地面が一致しない: " + i + " / " + marks[i] + " " + faces[i]
                                        + " -> " + b.rayPoint(i) + " " + b.rayFace(i));
                    }
                }).thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_FIRE + 48))
                .thenExecute(() -> assertRayShares(h, b, players, expected));
        if (shed) {
            // Transitioning from phase one intentionally cancels the move. Start a new cast with
            // eight surviving tails, then break three more while those very rays are firing.
            sequence.thenExecute(() -> b.setHealth(b.getMaxHealth() * .45F))
                    .thenWaitUntil(() -> h.assertTrue(b.tails() == 8, "尾が8本まで減らない"))
                    .thenExecute(() -> b.startMove(NineTails.Move.RAYS, players.get(0)))
                    .thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_FIRE))
                    .thenExecute(() -> {
                        assertSalvoPorts(h, b, 8);
                        b.setHealth(b.getMaxHealth() * .02F);
                    }).thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_FIRE + 2))
                    .thenExecute(() -> assertSalvoPorts(h, b, 5));
        } else if (party == 2) {
            sequence.thenExecute(() -> players.get(players.size() - 1).setGameMode(GameType.SPECTATOR))
                    .thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_FIRE + 113))
                    .thenExecute(() -> assertRayShares(h, b, players.subList(0, 1), 5));
        }
        sequence.thenSucceed();
    }

    private static void assertSalvoContact(GameTestHelper h, NineTails boss, int beam) {
        Vec3 end = boss.rayPoint(beam);
        Direction face = boss.rayFace(beam);
        h.assertTrue(face != null, "着弾面のない予告: " + beam);
        Vec3 from = boss.rayOrigin(beam, boss.position(), boss.getYRot());
        Vec3 beyond = end.add(end.subtract(from).normalize().scale(.04));
        var hit = h.getLevel().clip(new ClipContext(from, beyond, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
        h.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == face && hit.getLocation().distanceTo(end) < .02,
                "砲口から最初に当たる面と違う: " + beam + " / " + face + " " + end + " / " + hit);
    }

    private static void assertSalvoPorts(GameTestHelper h, NineTails boss, int expected) {
        h.assertTrue(boss.rayCount() == expected, "照射本数が違う: " + boss.rayCount() + " / " + expected);
        var guns = new java.util.HashSet<Integer>();
        for (int rank = 0; rank < NineTails.MAX_RAYS; rank++) {
            int beam = boss.rayForTail(NineTails.tailSlot(rank));
            if (beam < 0) continue;
            h.assertTrue(rank < boss.tails() && boss.isRayActive(beam) && guns.add(beam),
                    "破壊された尾または重複した砲口で照射: " + beam + " / " + rank);
        }
        for (int i = 0; i < NineTails.MAX_RAYS; i++) {
            h.assertTrue(boss.isRayActive(i) == guns.contains(i), "砲口のない照射: " + i);
        }
        h.assertTrue(guns.size() == expected, "実際の砲口数が違う: " + guns);
    }

    private static void assertRayShares(GameTestHelper h, NineTails boss, List<ServerPlayer> players, int total) {
        assertSalvoPorts(h, boss, total);
        int[] near = new int[players.size()];
        for (int i = 0; i < NineTails.MAX_RAYS; i++) {
            if (!boss.isRayActive(i)) continue;
            int nearest = 0;
            double best = Double.MAX_VALUE;
            for (int j = 0; j < players.size(); j++) {
                ServerPlayer player = players.get(j);
                Vec3 cross = rayAtHeight(boss, i, player.getY() + player.getBbHeight() * .60);
                double squared = player.position().subtract(cross).horizontalDistanceSqr();
                if (squared < best) { best = squared; nearest = j; }
            }
            h.assertTrue(best < .25, "光線がどの挑戦者の胴体にも追いつかない: " + i + " / " + Math.sqrt(best));
            near[nearest]++;
        }
        for (int share : near) h.assertTrue(share >= total / players.size() && share <= (total + players.size() - 1) / players.size(),
                "火力が挑戦者に均等に分配されない: " + java.util.Arrays.toString(near));
    }

    private static Vec3 rayAtHeight(NineTails boss, int beam, double y) {
        Vec3 from = boss.rayOrigin(beam, boss.position(), boss.getYRot());
        Vec3 to = boss.rayPoint(beam);
        return from.lerp(to, (y - from.y) / (to.y - from.y));
    }

    @GameTest(template = "huge", timeoutTicks = 180)
    public static void nineTailsJetHeatsOnlyTheContactFace(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(4, 3, 4));
        Direction face = Direction.WEST;
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(face, .5), face, pos, false);
        int[] coolingSounds = {0};
        Consumer<PlayLevelSoundEvent.AtPosition> listen = event -> {
            if (event.getLevel() == level && event.getPosition().distanceToSqr(hit.getLocation()) < .1
                    && event.getSound() != null && event.getSound().value() == SoundEvents.LAVA_EXTINGUISH) coolingSounds[0]++;
        };
        MinecraftForge.EVENT_BUS.addListener(listen);
        TestScope.of(h).defer(() -> MinecraftForge.EVENT_BUS.unregister(listen));
        Block[][] materials = {
                {Blocks.MOSSY_STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS},
                {SinguloBlocks.PRISTINE_RUIN_PANEL.get(), SinguloBlocks.CRACKED_RUIN_PANEL.get()},
                {SinguloBlocks.INTACT_RUIN_GLASS.get(), SinguloBlocks.RUIN_GLASS.get()},
                {Blocks.RED_SAND, SinguloBlocks.FULGURITE_BLOCK.get()},
                {Blocks.GRASS_BLOCK, Blocks.DIRT}, {Blocks.MUD, Blocks.CLAY},
                {Blocks.OBSIDIAN, Blocks.OBSIDIAN}
        };
        level.setBlockAndUpdate(pos.below(), Blocks.STONE_BRICKS.defaultBlockState());
        for (Block[] pair : materials) {
            int expected = coolingSounds[0] + (pair[0] == pair[1] ? 0 : 1);
            level.setBlockAndUpdate(pos, pair[0].defaultBlockState());
            NineTailsJetImpact.apply(level, hit);
            NineTailsJetImpact.apply(level, hit);
            h.assertTrue(level.getBlockState(pos).is(pair[1]), "着弾面の変換が違う: " + pair[0]);
            h.assertTrue(coolingSounds[0] == expected, "変換した瞬間の消火音が欠けるか重複した: " + pair[0]);
        }
        level.setBlockAndUpdate(pos, Blocks.OAK_PLANKS.defaultBlockState());
        BlockPos air = pos.relative(face);
        int beforeFire = coolingSounds[0];
        level.setBlockAndUpdate(air, Blocks.WATER.defaultBlockState());
        NineTailsJetImpact.apply(level, hit);
        h.assertTrue(level.getBlockState(air).is(Blocks.WATER), "火が水を上書きした");
        level.setBlockAndUpdate(air, Blocks.AIR.defaultBlockState());
        NineTailsJetImpact.apply(level, hit);
        h.assertTrue(level.getBlockState(air).is(Blocks.FIRE), "木の着弾面に着火しない");
        NineTailsJetImpact.apply(level, hit);
        h.assertTrue(coolingSounds[0] == beforeFire + 1, "着火時の消火音が欠けるか重複した");
        h.assertTrue(level.getBlockState(pos.below()).is(Blocks.STONE_BRICKS), "着弾面の隣の建材までひび割れた");
        h.runAfterDelay(150, () -> {
            h.assertTrue(level.getBlockState(air).is(Blocks.FIRE) && level.getBlockState(pos).is(Blocks.OAK_PLANKS),
                    "着火した木がすぐに燃え尽きた");
            level.removeBlock(air, false);
            h.succeed();
        });
    }

    /** 光砲は宙にいる相手の体ではなく、足もとの地面から胴の高さを狙う（跳んだり打ち上げられたりしても光線が上下しない）。 */
    @GameTest(template = "huge", timeoutTicks = 140, batch = "nine_tails_rays_airborne")
    public static void nineTailsRaysAimAboveTheFootingWhileAirborne(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(7, 0, 7));
        Husk target = dummy(h, new BlockPos(2, 0, 7));
        double[] floor = new double[1];
        h.runAfterDelay(5, () -> {
            floor[0] = target.getY();
            target.setNoGravity(true);
            b.startMove(NineTails.Move.RAYS, target);
        });
        h.onEachTick(() -> {
            if (b.move() == NineTails.Move.RAYS && b.moveTicks() >= NineTails.RAY_FIRE) {
                target.teleportTo(target.getX(), floor[0] + 2.5, target.getZ());   // 打ち上げられて宙にいる
                target.setDeltaMovement(Vec3.ZERO);
            }
        });
        h.startSequence().thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_FIRE + 8))
                .thenExecute(() -> {
                    double torso = floor[0] + target.getDimensions(net.minecraft.world.entity.Pose.STANDING).height * 0.60;
                    h.assertTrue(Math.abs(b.aim().y - torso) < 0.05, "宙にいる相手の体を狙った: " + (b.aim().y - floor[0]));
                    b.discard();
                }).thenSucceed();
    }

    @GameTest(template = "huge", timeoutTicks = 140, batch = "nine_tails_rays")
    public static void nineTailsRaysReadMovementButCommitTheFirstMarks(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(7, 0, 7));
        Husk runner = dummy(h, new BlockPos(2, 0, 7));
        Vec3[] locked = new Vec3[NineTails.RAY_COUNT];
        Vec3[] previous = new Vec3[NineTails.RAY_COUNT];
        h.onEachTick(() -> {
            double speed = b.moveTicks() <= NineTails.RAY_AIM ? 0.16 : -0.16;
            runner.setDeltaMovement(speed, runner.getDeltaMovement().y, 0);
        });
        h.runAfterDelay(5, () -> b.startMove(NineTails.Move.RAYS, runner));
        h.startSequence().thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_AIM))
                .thenExecute(() -> {
                    double meanX = 0;
                    for (int i = 0; i < locked.length; i++) {
                        locked[i] = b.rayPoint(i);
                        meanX += rayAtHeight(b, i, b.aim().y).x / locked.length;
                    }
                    double lead = meanX - runner.getX();
                    h.assertTrue(lead > 1.6 && lead < 3.6, "五つの予告が移動先に展開していない: " + lead);
                })
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_FIRE - 1))
                .thenExecute(() -> h.assertTrue(untouched(runner), "発射する前に当たった"))
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_FIRE))
                .thenExecute(() -> {
                    for (int i = 0; i < locked.length; i++) {
                        h.assertTrue(b.rayPoint(i).distanceTo(locked[i]) < 0.002 && b.rayFace(i) == Direction.UP,
                                "相手が切り返すと予告と初弾がずれた: " + i);
                    }
                })
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_FIRE + 4))
                .thenExecute(() -> {
                    for (int i = 0; i < previous.length; i++) previous[i] = rayAtHeight(b, i, b.aim().y);
                })
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_FIRE + 5))
                .thenExecute(() -> {
                    h.assertTrue(b.aim().x < runner.getX() - 0.7, "新しい移動方向へ照射を誘導しない: " + b.aim().subtract(runner.position()));
                    for (int i = 0; i < previous.length; i++) {
                        Vec3 chase = rayAtHeight(b, i, b.aim().y).subtract(previous[i]).multiply(1, 0, 1);
                        Vec3 goal = b.aim().subtract(previous[i]).multiply(1, 0, 1).normalize();
                        h.assertTrue(chase.length() <= NineTails.RAY_SPEED + 0.001 && chase.dot(goal) > NineTails.RAY_SPEED * 0.85,
                                "光線が先読みの方向へ一定の速さで追わない: " + i + " / " + chase);
                    }
                    b.discard();
                }).thenSucceed();
    }

    @GameTest(template = "forge", timeoutTicks = 100, batch = "nine_tails_rays")
    public static void nineTailsFocusedRayGrazesOnlyInsideItsMarkedRadius(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(20, 0, 9));
        Husk target = dummy(h, new BlockPos(25, 0, 9));
        Husk grazing = dummy(h, new BlockPos(22, 0, 6));
        Husk clear = dummy(h, new BlockPos(22, 0, 12));
        h.runAfterDelay(5, () -> b.startMove(NineTails.Move.RAYS, target));
        h.startSequence().thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_FIRE - 1))
                .thenExecute(() -> {
                    Vec3 facing = NineTails.direction(b.getYRot());
                    Vec3 forward = Vec3.atLowerCornerOf(Direction.getNearest(facing.x, 0, facing.z).getNormal());
                    Vec3 side = new Vec3(-forward.z, 0, forward.x);
                    Vec3 end = b.rayPoint(0);
                    for (int i = 1; i < NineTails.RAY_COUNT; i++) {
                        if (b.rayPoint(i).dot(forward) > end.dot(forward)) end = b.rayPoint(i);
                    }
                    // All five muzzles are behind the leading mark. Measure to the closest corner
                    // of each body just beyond it, with a small gap between the two husks.
                    double grazingHalf = grazing.getBbWidth() / 2, clearHalf = clear.getBbWidth() / 2;
                    grazing.setPos(end.add(forward.scale(NineTails.RAY_WIDTH - .05 + grazingHalf)).add(side.scale(grazingHalf + .03)).add(0, .02, 0));
                    clear.setPos(end.add(forward.scale(NineTails.RAY_WIDTH + .08 + clearHalf)).subtract(side.scale(clearHalf + .03)).add(0, .02, 0));
                })
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_FIRE))
                .thenExecute(() -> {
                    h.assertTrue(!untouched(grazing) && grazing.isOnFire(), "予告の半径の内側をかすめても当たらない");
                    h.assertTrue(untouched(clear) && !clear.isOnFire(), "細くした光線の外側で被弾した");
                    b.discard();
                }).thenSucceed();
    }

    @GameTest(template = "forge", timeoutTicks = 180, batch = "nine_tails_rays")
    public static void nineTailsRaysClearTheMaskedBody(GameTestHelper h) {
        checkRayPerch(h, false);
    }

    @GameTest(template = "forge", timeoutTicks = 180, batch = "nine_tails_rays")
    public static void nineTailsRaysClearTheFiveTailBody(GameTestHelper h) {
        checkRayPerch(h, true);
    }

    private static void checkRayPerch(GameTestHelper h, boolean shed) {
        // The projector can perch anywhere inside the arena, which extends past the short side of the template.
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(h, 0, 7);
        NineTails b = boss(h, new BlockPos(20, 0, 9));
        Husk mover = dummy(h, new BlockPos(13, 0, 9));
        Vec3 center = b.center();
        if (shed) b.setHealth(b.getMaxHealth() * 0.05F);
        h.runAfterDelay(8, () -> b.startMove(NineTails.Move.RAYS, mover));
        h.startSequence().thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_FIRE))
                .thenExecute(() -> {
                    Vec3 inward = NineTails.direction(b.getYRot());
                    Vec3 toCenter = center.subtract(b.position()).multiply(1, 0, 1);
                    h.assertTrue(toCenter.length() > 9.5 && toCenter.length() < 11.5 && inward.dot(toCenter.normalize()) > 0.98,
                            "wall perch/yaw: " + b.position() + " / " + b.getYRot());
                    h.assertTrue(!shed || (b.phase() == 2 && b.tails() == 5), "five-tail phase missing");
                    Vec3 across = new Vec3(-inward.z, 0, inward.x);
                    double previous = Double.NEGATIVE_INFINITY;
                    for (int i = 0; i < NineTails.RAY_COUNT; i++) {
                        double muzzle = b.rayOrigin(i, b.position(), b.getYRot()).subtract(b.position()).dot(across);
                        h.assertTrue(i < 2 ? muzzle <= -2 : muzzle >= 2, "barrel across the mask: " + muzzle);
                        double mark = rayAtHeight(b, i, b.aim().y).subtract(b.position()).dot(across);
                        h.assertTrue(mark + 0.001 >= previous, "warning lines crossed before ignition");
                        previous = mark;
                    }
                    // Deliberately run behind the projector. The lenses must never turn through the head or torso.
                    Vec3 behind = b.position().subtract(inward.scale(2.7));
                    mover.teleportTo(behind.x, center.y, behind.z);
                })
                .thenWaitUntil(() -> h.assertTrue(b.moveTicks() == NineTails.RAY_FIRE + 75,
                        "Expected exact sustained ray tick " + (NineTails.RAY_FIRE + 75) + ", got " + b.moveTicks()
                        + "; move=" + b.move() + "; entityTicks=" + b.tickCount + "; pos=" + b.blockPosition()
                        + "; entityTicking=" + h.getLevel().isPositionEntityTicking(b.blockPosition())
                        + "; alive=" + b.isAlive() + "; removed=" + b.isRemoved()))
                .thenExecute(() -> {
                    var body = b.getBoundingBox().inflate(0.55, 0.40, 0.55).inflate(NineTails.RAY_WIDTH);
                    Vec3 forward = NineTails.direction(b.getYRot());
                    for (int i = 0; i < NineTails.RAY_COUNT; i++) {
                        Vec3 from = b.rayOrigin(i, b.position(), b.getYRot()), to = b.rayPoint(i);
                        h.assertTrue(!body.contains(from) && body.clip(from, to).isEmpty(), "beam entered body: " + i);
                        h.assertTrue(from.subtract(b.position()).dot(forward) > 2.5 &&
                                        to.subtract(b.position()).dot(forward) >= 2.34,
                                "beam reversed through caster: " + i + " / " + to);
                    }
                    b.discard();
                }).thenSucceed();
    }

    @GameTest(template = "forge", timeoutTicks = 140, batch = "nine_tails_rays")
    public static void nineTailsRayWarningStopsOnTheActualWall(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(20, 0, 9));
        Husk target = dummy(h, new BlockPos(25, 0, 9));
        int[] subject = {0};
        Direction[] face = {Direction.WEST};
        Vec3[] surface = {Vec3.ZERO};
        var previous = new java.util.HashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
        h.runAfterDelay(5, () -> b.startMove(NineTails.Move.RAYS, target));
        h.startSequence().thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_AIM))
                .thenExecute(() -> {
                    Vec3 centerGun = b.rayOrigin(2, b.position(), b.getYRot());
                    Vec3 aim = target.position().subtract(centerGun);
                    boolean eastWest = Math.abs(aim.x) > Math.abs(aim.z);
                    face[0] = eastWest ? (aim.x > 0 ? Direction.WEST : Direction.EAST)
                            : (aim.z > 0 ? Direction.NORTH : Direction.SOUTH);
                    Vec3 towardGun = Vec3.atLowerCornerOf(face[0].getNormal());
                    for (int i = 1; i < NineTails.RAY_COUNT; i++) {
                        if (b.rayPoint(i).subtract(b.rayPoint(subject[0])).dot(towardGun) < 0) subject[0] = i;
                    }
                    BlockPos middle = BlockPos.containing(centerGun.lerp(target.position(), 0.52));
                    int floorY = (int)Math.floor(b.center().y);
                    BlockPos low = new BlockPos(middle.getX() - (eastWest ? 0 : 8), floorY, middle.getZ() - (eastWest ? 8 : 0));
                    BlockPos high = new BlockPos(middle.getX() + (eastWest ? 0 : 8), floorY + 15, middle.getZ() + (eastWest ? 8 : 0));
                    surface[0] = Vec3.atCenterOf(middle).add(towardGun.scale(0.5));
                    for (BlockPos p : BlockPos.betweenClosed(low, high)) {
                        previous.put(p.immutable(), h.getLevel().getBlockState(p));
                        h.getLevel().setBlockAndUpdate(p, Blocks.STONE_BRICKS.defaultBlockState());
                    }
                })
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_FIRE - 1))
                .thenExecute(() -> {
                    h.assertTrue(previous.keySet().stream().allMatch(p -> h.getLevel().getBlockState(p).is(Blocks.STONE_BRICKS)),
                            "点火前に壁がひび割れた");
                    h.assertTrue(b.rayFace(subject[0]) == face[0]
                                && Math.abs(b.rayPoint(subject[0]).subtract(surface[0]).dot(Vec3.atLowerCornerOf(face[0].getNormal()))) < 0.001,
                        "予告が壁を貫いた: " + b.rayPoint(subject[0]) + " / " + b.rayFace(subject[0]));
                })
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_FIRE + 6))
                .thenExecute(() -> {
                    h.assertTrue(untouched(target), "壁の向こうで光線に当たった");
                    BlockPos struck = BlockPos.containing(b.rayPoint(subject[0]).relative(face[0], -.01));
                    h.assertTrue(h.getLevel().getBlockState(struck).is(Blocks.CRACKED_STONE_BRICKS), "着弾した壁にひびが入らない");
                    previous.forEach((p, state) -> h.getLevel().setBlockAndUpdate(p, state));
                })
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_FIRE + 8))
                .thenExecute(() -> {
                    h.assertTrue(b.rayFace(subject[0]) == Direction.UP
                                    && b.rayPoint(subject[0]).subtract(surface[0]).dot(Vec3.atLowerCornerOf(face[0].getNormal())) < -2,
                            "遮蔽がなくなっても光線が壁に取り残された: " + b.rayPoint(subject[0]));
                    b.discard();
                }).thenSucceed();
    }

    @GameTest(template = "huge", timeoutTicks = 140, batch = "nine_tails_rays")
    public static void nineTailsRayCannotBurnThroughASlab(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(7, 0, 6));
        Husk target = dummy(h, new BlockPos(7, 0, 7));
        Husk sheltered = dummy(h, new BlockPos(1, 0, 1));
        h.runAfterDelay(5, () -> b.startMove(NineTails.Move.RAYS, target));
        h.startSequence().thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_AIM))
                .thenExecute(() -> {
                    Vec3 mark = b.rayPoint(0);
                    sheltered.setPos(mark);
                    BlockPos roof = BlockPos.containing(mark.add(0, 2.01, 0));
                    for (BlockPos p : BlockPos.betweenClosed(roof.offset(-2, 0, -2), roof.offset(2, 0, 2))) {
                        h.getLevel().setBlockAndUpdate(p, Blocks.SMOOTH_STONE_SLAB.defaultBlockState());
                    }
                })
                .thenWaitUntil(() -> atMoveTick(h, b, NineTails.RAY_FIRE + 1))
                .thenExecute(() -> {
                    h.assertTrue(b.rayFace(0) == Direction.UP && b.rayPoint(0).y - sheltered.getY() > 2.4,
                            "半ブロックの上に当たっていない");
                    h.assertTrue(untouched(sheltered) && !sheltered.isOnFire(), "光線の太さが半ブロックを貫通した");
                    b.discard();
                }).thenSucceed();
    }

    private static net.minecraft.world.entity.projectile.Arrow arrow(GameTestHelper h, Husk shooter, Vec3 at, Vec3 velocity) {
        var a = EntityType.ARROW.create(h.getLevel());
        a.moveTo(at.x, at.y, at.z, 0, 0);
        a.setDeltaMovement(velocity);
        a.setOwner(shooter);
        h.assertTrue(h.getLevel().addFreshEntity(a), "矢を出せない");
        return a;
    }

    /** 盾の尾: 正面から来た矢は撃った相手の方へはね返し、傷つかない。後ろから来た矢は当たる。 */
    @GameTest(template = EMPTY, timeoutTicks = 120)
    public static void nineTailsShieldDeflectsFrontProjectilesOnly(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(4, 0, 3));
        Husk front = dummy(h, new BlockPos(4, 0, 7));
        Husk back = dummy(h, new BlockPos(4, 0, 0));
        net.minecraft.world.entity.projectile.Arrow[] shots = new net.minecraft.world.entity.projectile.Arrow[2];
        h.runAfterDelay(20, () -> b.startMove(NineTails.Move.TAIL_SHIELD, front));
        h.runAfterDelay(20 + NineTails.SHIELD_UP + 2, () -> {
            h.assertTrue(b.shieldUp(), "盾を組んでいない");
            double y = b.getY() + 1.2;
            shots[0] = arrow(h, front, new Vec3(b.getX(), y, b.getZ() + 2.6), new Vec3(0, 0, -1.2));
        });
        h.runAfterDelay(20 + NineTails.SHIELD_UP + 10, () -> {
            h.assertTrue(b.getHealth() == b.getMaxHealth(), "正面の矢が当たった: " + b.getHealth());
            h.assertTrue(shots[0].isRemoved() || shots[0].getDeltaMovement().z > 0.3, "正面の矢をはね返していない: " + shots[0].getDeltaMovement() + " rel " + shots[0].position().subtract(b.position()));
            h.assertTrue(b.shieldHit() > 0 || shots[0].isRemoved(), "はね返した光が出ない");
            double y = b.getY() + 1.2;
            shots[1] = arrow(h, back, new Vec3(b.getX(), y, b.getZ() - 2.4), new Vec3(0, 0, 1.2));
        });
        h.runAfterDelay(20 + NineTails.SHIELD_UP + 18, () -> {
            h.assertTrue(b.getHealth() < b.getMaxHealth(), "後ろから来た矢まで防いだ");
            b.discard();
            h.succeed();
        });
    }

    /** 盾の尾: 正面からの近接攻撃は防いで押し返し、小さなダメージを返す。横や後ろからは通る。ほどいたあとは正面からも通る。 */
    @GameTest(template = EMPTY, timeoutTicks = 140)
    public static void nineTailsShieldParriesFrontMeleeOnly(GameTestHelper h) {
        NineTails b = boss(h, new BlockPos(4, 0, 4));
        Husk front = dummy(h, new BlockPos(4, 0, 6));
        Husk back = dummy(h, new BlockPos(4, 0, 2));
        h.runAfterDelay(20, () -> b.startMove(NineTails.Move.TAIL_SHIELD, front));
        h.runAfterDelay(20 + NineTails.SHIELD_UP + 2, () -> {
            h.assertTrue(!b.hurt(b.damageSources().mobAttack(front), 10), "正面の近接攻撃が通った");
            h.assertTrue(b.getHealth() == b.getMaxHealth(), "正面の近接攻撃で傷ついた");
            h.assertTrue(front.getHealth() < front.getMaxHealth(), "はね返しのダメージがない: " + front.getHealth());
            h.assertTrue(b.shieldHit() == NineTails.SHIELD_FLASH, "はね返した光が出ない");
        });
        h.runAfterDelay(20 + NineTails.SHIELD_UP + 14, () -> {
            float before = b.getHealth();
            b.hurt(b.damageSources().mobAttack(back), 10);
            h.assertTrue(b.getHealth() < before, "後ろからの近接攻撃まで防いだ");
        });
        h.runAfterDelay(20 + NineTails.Move.TAIL_SHIELD.length + 4, () -> {
            h.assertTrue(!b.shieldUp(), "盾がほどけない");
            float before = b.getHealth();
            b.invulnerableTime = 0;
            b.hurt(b.damageSources().mobAttack(front), 10);
            h.assertTrue(b.getHealth() < before, "盾をほどいたあとも正面を防いだ");
            b.discard();
            h.succeed();
        });
    }

    /**
     * ブラックホール爆弾はどんな状況でも打ち返す: 盾を組んでいなくても、背中から投げても、パージした素顔でも。
     * 打ち返した爆弾は九尾の近くでは開かない。
     */
    @GameTest(template = EMPTY, batch = "nine_tails_bomb", timeoutTicks = 160)
    public static void nineTailsAlwaysDeflectsBlackHoleBombs(GameTestHelper h) {
        TestScope.clearBlackHoles(h);
        NineTails b = boss(h, new BlockPos(4, 0, 3));
        Husk thrower = dummy(h, new BlockPos(4, 0, 0));
        var bombs = new io.github.genichimaruo.singulo.reactor.BlackHoleBomb[2];
        Runnable[] throwAt = new Runnable[2];
        for (int k = 0; k < 2; k++) {
            int n = k;
            throwAt[k] = () -> {
                var bomb = new io.github.genichimaruo.singulo.reactor.BlackHoleBomb(h.getLevel(), thrower);
                bomb.moveTo(b.getX(), b.getY() + 1, b.getZ() - 2.5, 0, 0);   // 背中側（九尾は +Z を向いている）
                bomb.setDeltaMovement(0, 0, 0.9);
                h.getLevel().addFreshEntity(bomb);
                bombs[n] = bomb;
            };
        }
        h.runAfterDelay(10, throwAt[0]);
        h.runAfterDelay(14, () -> h.assertTrue(bombs[0].deflectedBy(b), "盾を組んでいない九尾が、背中の爆弾を打ち返さない"));
        h.runAfterDelay(20, () -> {
            b.hurt(b.damageSources().fellOutOfWorld(), 99999);
            h.assertTrue(b.unmaskTicks() > 0, "パージしない");
        });
        h.runAfterDelay(24, throwAt[1]);
        h.runAfterDelay(28, () -> h.assertTrue(bombs[1].deflectedBy(b), "パージの途中の九尾が爆弾を打ち返さない"));
        h.runAfterDelay(90, () -> {
            h.assertTrue(h.getLevel().getEntitiesOfClass(io.github.genichimaruo.singulo.reactor.MicroBlackHole.class,
                    b.getBoundingBox().inflate(NineTails.BOMB_SAFE_DISTANCE - 1)).isEmpty(), "打ち返した爆弾が九尾の近くで開いた");
            b.discard();
            h.succeed();
        });
    }

    /** 九尾は水の中に沈められても窒息しない（息が尽きない）。 */
    @GameTest(template = EMPTY, timeoutTicks = 120)
    public static void nineTailsDoesNotDrown(GameTestHelper h) {
        for (int x = 2; x <= 6; x++) {
            for (int z = 2; z <= 6; z++) {
                for (int y = 1; y <= 5; y++) {
                    h.setBlock(new BlockPos(x, y, z), Blocks.WATER);
                }
            }
        }
        NineTails b = boss(h, new BlockPos(4, 1, 4));
        h.runAfterDelay(5, () -> b.setAirSupply(0));
        h.runAfterDelay(90, () -> {
            h.assertTrue(b.isEyeInFluid(net.minecraft.tags.FluidTags.WATER), "九尾が水に沈んでいない");
            h.assertTrue(b.getHealth() == b.getMaxHealth(), "水の中で窒息した: " + b.getHealth());
            b.discard();
            h.succeed();
        });
    }
}
