package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.test.harness.GameTest;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.phys.Vec3;

/** 手が空いているアンドロイドの過ごし方と小さな仕草: 最後まで進み、じゃまをせず、敵や移動ですぐにやめる。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidPastimeGameTests {
    private static final BlockPos HOME = new BlockPos(7, 0, 7), LEFT = new BlockPos(4, 1, 7), RIGHT = new BlockPos(10, 1, 7);

    private AndroidPastimeGameTests() {}

    @GameTest(template = "huge", timeoutTicks = 1800)
    public static void jankenEndsWithOneWinner(GameTestHelper h) {
        floor(h, Blocks.STONE);
        UUID owner = UUID.randomUUID();
        var a = android(h, owner, LEFT);
        var b = android(h, owner, RIGHT);
        int[] hands = {-1, -1};
        start(h, a, "JANKEN");
        h.succeedWhen(() -> {
            if (hand(a) >= 0) {
                hands[0] = hand(a);
                hands[1] = hand(b);
            }
            h.assertTrue(a.gesture() == RuinAndroid.GESTURE_WIN || b.gesture() == RuinAndroid.GESTURE_WIN, "勝負がつくのを待つ: " + a.lifeState() + " / " + b.lifeState());
            boolean won = a.gesture() == RuinAndroid.GESTURE_WIN;
            h.assertTrue((won ? b : a).gesture() == RuinAndroid.GESTURE_LOSE, "勝った相手が負けていない");
            // グー0・パー1・チョキ2: 番号が1つ大きいほうが勝つ
            h.assertTrue(hands[won ? 0 : 1] == (hands[won ? 1 : 0] + 1) % 3, "出した手と勝ち負けが合わない: " + hands[0] + "・" + hands[1]);
        });
    }

    @GameTest(template = "huge", timeoutTicks = 2000)
    public static void snowballsHurtNobodyAndLeaveSnowAlone(GameTestHelper h) {
        floor(h, Blocks.SNOW_BLOCK);
        UUID owner = UUID.randomUUID();
        var a = android(h, owner, LEFT);
        var b = android(h, owner, RIGHT);
        // 立ち位置の抽選を固定し、この2体の最初の1試合だけを観察する。
        a.getRandom().setSeed(831);
        b.getRandom().setSeed(997);
        var fromA = new java.util.HashSet<UUID>();
        var fromB = new java.util.HashSet<UUID>();
        int[] hits = {0};
        boolean[] was = {false, false}, played = {false, false};
        start(h, a, "SNOW");
        h.onEachTick(() -> {
            // 立ち位置は拠点から最大12ブロック離れる。隣の試験の雪玉は数えない。
            var area = new net.minecraft.world.phys.AABB(h.absolutePos(HOME)).inflate(15);
            for (var ball : h.getLevel().getEntitiesOfClass(AndroidLife.PlaySnowball.class, area)) {
                if (ball.getOwner() == a) fromA.add(ball.getUUID());
                if (ball.getOwner() == b) fromB.add(ball.getUUID());
            }
            for (int i = 0; i < 2; i++) {
                var player = i == 0 ? a : b;
                played[i] |= player.state() == RuinAndroid.STATE_SNOWPLAY;
                boolean now = player.gesture() == RuinAndroid.GESTURE_SNOWED;
                if (now && !was[i]) hits[0]++;
                was[i] = now;
            }
        });
        // 成否の判定まで待機条件に入れると、次の試合の投球が混ざって原因が見えなくなる。
        h.startSequence().thenWaitUntil(() -> h.assertTrue(played[0] && played[1]
                && a.state() == RuinAndroid.STATE_IDLE && b.state() == RuinAndroid.STATE_IDLE,
                "雪合戦の終了を待つ: " + a.lifeState() + " / " + b.lifeState())).thenExecute(() -> {
            h.assertTrue(fromA.size() == 3 && fromB.size() == 3,
                    "投球数が3回ずつでない: " + fromA.size() + " / " + fromB.size());
            h.assertTrue(hits[0] >= 5, "雪玉が相手に届かない: " + hits[0]);
            h.assertTrue(a.getHealth() == a.getMaxHealth() && b.getHealth() == b.getMaxHealth(), "雪玉で傷ついた");
            h.assertTrue(a.getTarget() == null && b.getTarget() == null, "雪玉で仲間に怒った");
            for (BlockPos p : BlockPos.betweenClosed(1, 0, 1, 13, 0, 13)) {
                if (!p.equals(HOME)) h.assertBlockPresent(Blocks.SNOW_BLOCK, p);
            }
        }).thenSucceed();
    }

    @GameTest(template = "huge", timeoutTicks = 1200)
    public static void pettedAnimalIsKeptOnlyForAMoment(GameTestHelper h) {
        floor(h, Blocks.STONE);
        fence(h);
        var a = android(h, UUID.randomUUID(), LEFT);
        var chicken = h.spawn(EntityType.CHICKEN, new BlockPos(8, 1, 7));
        var cow = h.spawn(EntityType.COW, new BlockPos(4, 1, 9));
        cow.setNoAi(true);
        start(h, a, "PET");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(a.state() == RuinAndroid.STATE_PET, "しゃがんでなでるのを待つ: " + a.lifeState()))
                .thenExecute(() -> h.assertTrue(a.distanceTo(chicken) < 1.5, "手の届かない所でなでている: " + a.distanceTo(chicken)))
                .thenWaitUntil(() -> h.assertTrue(a.state() == RuinAndroid.STATE_IDLE, "なで終わるのを待つ"))
                .thenExecute(() -> h.assertTrue(chicken.isAlive() && chicken.getHealth() == chicken.getMaxHealth(), "動物が傷ついた"))
                .thenSucceed();
    }

    /** 曲が鳴っているジュークボックスのそばで踊り、回り終えたところで終わる。 */
    @GameTest(template = "huge", timeoutTicks = 1200)
    public static void danceStaysByTheMusicAndEndsOnASpin(GameTestHelper h) {
        floor(h, Blocks.STONE);
        BlockPos box = new BlockPos(11, 1, 11);
        h.setBlock(box, Blocks.JUKEBOX.defaultBlockState().setValue(JukeboxBlock.HAS_RECORD, true));
        h.getBlockEntity(box, JukeboxBlockEntity.class).setTheItem(new ItemStack(Items.MUSIC_DISC_CAT));
        var a = android(h, UUID.randomUUID(), LEFT);
        start(h, a, "DANCE");
        int[] danced = {0};
        h.onEachTick(() -> {
            if (a.state() == RuinAndroid.STATE_DANCE) danced[0]++;
        });
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(a.state() == RuinAndroid.STATE_DANCE, "踊り始めるのを待つ: " + a.lifeState()))
                .thenExecute(() -> h.assertTrue(a.position().distanceTo(Vec3.atBottomCenterOf(h.absolutePos(box))) < 6, "ジュークボックスから離れて踊っている"))
                .thenWaitUntil(() -> h.assertTrue(a.state() == RuinAndroid.STATE_IDLE, "踊り終わるのを待つ"))
                .thenExecute(() -> h.assertTrue(Math.abs(danced[0] - Math.round(danced[0] / (float) RuinAndroid.DANCE_PHRASE) * RuinAndroid.DANCE_PHRASE) <= 2,
                        "回り終える前に終わった: " + danced[0]))
                .thenSucceed();
    }

    /** 敵が来たら、どの過ごし方もすぐにやめる。一緒に遊んでいた仲間も終わる。 */
    @GameTest(template = "huge", timeoutTicks = 1200)
    public static void enemyEndsThePlayForBoth(GameTestHelper h) {
        floor(h, Blocks.STONE);
        UUID owner = UUID.randomUUID();
        var a = android(h, owner, LEFT);
        var b = android(h, owner, RIGHT);
        start(h, a, "JANKEN");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(a.state() == RuinAndroid.STATE_JANKEN && b.state() == RuinAndroid.STATE_JANKEN, "じゃんけんを待つ"))
                .thenExecute(() -> {
                    var husk = h.spawn(EntityType.HUSK, new BlockPos(7, 1, 12));
                    husk.setNoAi(true);
                    a.setTarget(husk);
                })
                .thenIdle(4)
                .thenExecute(() -> h.assertTrue(!RuinAndroid.lifeState(a.state()) && !RuinAndroid.lifeState(b.state()), "敵が来ても遊んでいる: " + a.state() + "・" + b.state()))
                .thenSucceed();
    }

    @GameTest(template = "huge", timeoutTicks = 300)
    public static void walkingOrFightingEndsAFidget(GameTestHelper h) {
        floor(h, Blocks.STONE);
        var a = android(h, UUID.randomUUID(), LEFT);
        a.setNoAi(true);                               // 持ち場へ歩くかどうかを、このテストが決める
        a.setOnGround(true);
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> a.fidget(h.getLevel()))
                .thenIdle(5)
                .thenExecute(() -> h.assertTrue(RuinAndroid.fidgeting(a.gesture()), "立っているのに仕草が続かない: " + a.gesture() + " " + a.lifeState()))
                .thenExecute(() -> a.getNavigation().moveTo(a.getX() + 5, a.getY(), a.getZ(), 0.7))
                .thenIdle(2)
                .thenExecute(() -> h.assertTrue(a.gesture() == RuinAndroid.GESTURE_NONE, "歩き出しても仕草を続けている"))
                .thenExecute(() -> a.getNavigation().stop())
                .thenIdle(20)
                .thenExecute(() -> a.fidget(h.getLevel()))
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(RuinAndroid.fidgeting(a.gesture()), "2回目の仕草が始まらない");
                    var husk = h.spawn(EntityType.HUSK, new BlockPos(11, 1, 7));
                    husk.setNoAi(true);
                    a.setTarget(husk);
                })
                .thenIdle(2)
                .thenExecute(() -> h.assertTrue(!RuinAndroid.fidgeting(a.gesture()), "敵がいるのに仕草を続けている"))
                .thenSucceed();
    }

    /** 手に装飾を持っている間は、しまわずに済む仕草だけをする。 */
    @GameTest(template = "huge")
    public static void heldDecorationIsNeverPutAway(GameTestHelper h) {
        floor(h, Blocks.STONE);
        var a = android(h, UUID.randomUUID(), LEFT);
        a.wearSample(AndroidAccessoryItem.HAND, new ItemStack(SinguloItems.ANDROID_TEDDY_BEAR.get()));
        boolean[] seen = new boolean[RuinAndroid.GESTURE_CHECK + 1];
        for (int i = 0; i < 60; i++) {
            a.fidget(h.getLevel());
            h.assertTrue(a.gesture() == RuinAndroid.GESTURE_TAP && a.showsHeldDecor(), "手の装飾をしまう仕草をした: " + a.gesture());
        }
        a.wearSample(AndroidAccessoryItem.HAND, ItemStack.EMPTY);
        for (int i = 0; i < 200; i++) {
            a.fidget(h.getLevel());
            seen[a.gesture()] = true;
        }
        for (int g = RuinAndroid.GESTURE_STRETCH; g <= RuinAndroid.GESTURE_CHECK; g++) h.assertTrue(seen[g], "出ない仕草がある: " + g);
        h.succeed();
    }

    /** kind を始めるまで、毎秒すすめる（仲間が動き出す前や、よい場所が見つからなかったときは、次の秒にもう一度）。 */
    private static void start(GameTestHelper h, RuinAndroid a, String kind) {
        boolean[] begun = {false};
        h.onEachTick(() -> {
            begun[0] |= a.life.busy();
            if (!begun[0] && a.tickCount % 20 == 0) a.lifeNow(kind);
        });
    }

    private static int hand(RuinAndroid a) {
        int g = a.gesture();
        return g >= RuinAndroid.GESTURE_ROCK && g <= RuinAndroid.GESTURE_SCISSORS ? g - RuinAndroid.GESTURE_ROCK : -1;
    }

    private static void floor(GameTestHelper h, Block block) {
        for (BlockPos p : BlockPos.betweenClosed(1, 0, 1, 13, 0, 13)) h.setBlock(p, block);
        h.setBlock(HOME, SinguloBlocks.ANDROID_STATION.get());
        h.getBlockEntity(HOME, AndroidStationBlockEntity.class).press(AndroidStationBlockEntity.BUTTON_MODE_PATROL);     // 迎撃モードは暮らしをしない
    }

    /** 動物が床の外へ歩いて行かないように、床のふちを囲う。 */
    private static void fence(GameTestHelper h) {
        for (int i = 1; i <= 13; i++) for (int y = 1; y <= 2; y++) {
            for (BlockPos p : new BlockPos[]{new BlockPos(i, y, 1), new BlockPos(i, y, 13), new BlockPos(1, y, i), new BlockPos(13, y, i)}) h.setBlock(p, Blocks.GLASS);
        }
    }

    private static RuinAndroid android(GameTestHelper h, UUID owner, BlockPos at) {
        RuinAndroid a = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.LOAD);
        a.snapTo(Vec3.atBottomCenterOf(h.absolutePos(at)), 0, 0);
        a.makeGuard(owner, h.absolutePos(HOME), RuinAndroid.MODE_PATROL, 0);
        a.setCharge(a.maxCharge());
        h.getLevel().addFreshEntity(a);
        AndroidStationBlockEntity station = h.getBlockEntity(HOME, AndroidStationBlockEntity.class);
        station.setOwner(owner);
        try {
            var field = AndroidStationBlockEntity.class.getDeclaredField("androids");
            field.setAccessible(true);
            UUID[] slots = (UUID[]) field.get(station);
            slots[slots[0] == null ? 0 : 1] = a.getUUID();
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        return a;
    }
}
