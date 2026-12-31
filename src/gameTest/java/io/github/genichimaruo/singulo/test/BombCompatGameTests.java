package io.github.genichimaruo.singulo.test;

import static io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds;

import io.github.genichimaruo.fixture.test.harness.BombProbe;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.reactor.BlackHoleBomb;
import io.github.genichimaruo.singulo.reactor.ChargeBlackHole;
import io.github.genichimaruo.singulo.reactor.MicroBlackHole;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class BombCompatGameTests {
    private BombCompatGameTests() {}

    private static ServerPlayer thrower(GameTestHelper h, GameType gameType) {
        var player = TestScope.player(h);
        var pos = h.absolutePos(new BlockPos(3, 1, 3));
        player.teleportTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        player.setGameMode(gameType);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(SinguloItems.BLACK_HOLE_BOMB.get(), 2));
        // 後片付けの途中では範囲を取り直せない（終了の通知中に監視を足すことになる）。
        var bounds = io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h);
        TestScope.of(h).defer(() -> h.getLevel().getEntitiesOfClass(BlackHoleBomb.class, bounds)
                .forEach(b -> b.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK)));
        return player;
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void refusedBombThrowKeepsItemAndCooldown(GameTestHelper h) {
        var player = thrower(h, GameType.SURVIVAL);
        var item = SinguloItems.BLACK_HOLE_BOMB.get();
        TestScope.cancelSpawn(h, BlackHoleBomb.class, () -> {
            var result = item.use(h.getLevel(), player, InteractionHand.OFF_HAND);
            h.assertTrue(result.getResult() == InteractionResult.FAIL && player.getOffhandItem().getCount() == 2
                    && !player.getCooldowns().isOnCooldown(item), "出現を拒否された爆弾を消費したか待ち時間が残った");
        });
        item.use(h.getLevel(), player, InteractionHand.OFF_HAND);
        h.assertTrue(player.getOffhandItem().getCount() == 1 && player.getCooldowns().isOnCooldown(item)
                && h.getLevel().getEntitiesOfClass(BlackHoleBomb.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h)).size() == 1, "拒否解除後の投擲が1回にならない");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void bombJoinCannotThrowAgainDuringCooldown(GameTestHelper h) {
        var player = thrower(h, GameType.SURVIVAL);
        Runnable launch = () -> SinguloItems.BLACK_HOLE_BOMB.get().use(h.getLevel(), player, InteractionHand.OFF_HAND);
        TestScope.onFirstSpawn(h, BlackHoleBomb.class, event -> launch.run(), launch);
        h.assertTrue(player.getOffhandItem().getCount() == 1 && h.getLevel().getEntitiesOfClass(BlackHoleBomb.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h)).size() == 1,
                "出現中に同じ手から爆弾をもう一度投げた");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void bombThrowAbortsIfStackIsMoved(GameTestHelper h) {
        var player = thrower(h, GameType.SURVIVAL);
        var bombs = player.getOffhandItem();
        var item = SinguloItems.BLACK_HOLE_BOMB.get();
        TestScope.onFirstSpawn(h, BlackHoleBomb.class, event -> player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.STICK)),
                () -> item.use(h.getLevel(), player, InteractionHand.OFF_HAND));
        h.assertTrue(player.getOffhandItem().is(Items.STICK) && bombs.getCount() == 2 && !player.getCooldowns().isOnCooldown(item)
                && h.getLevel().getEntitiesOfClass(BlackHoleBomb.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h)).isEmpty(), "持ち替えた爆弾を投げた");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void creativeBombThrowStillHasCooldownOnly(GameTestHelper h) {
        var player = thrower(h, GameType.CREATIVE);
        var item = SinguloItems.BLACK_HOLE_BOMB.get();
        item.use(h.getLevel(), player, InteractionHand.OFF_HAND);
        h.assertTrue(player.getOffhandItem().getCount() == 2 && player.getCooldowns().isOnCooldown(item)
                && h.getLevel().getEntitiesOfClass(BlackHoleBomb.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h)).size() == 1,
                "クリエイティブでの投擲結果が変わった");
        h.succeed();
    }

    /** 位置を固定し、ダメージ・死亡・通常の削除を受け付けない敵。 */
    private static final class FixedMob extends Zombie {
        private final boolean barrier;

        FixedMob(GameTestHelper helper, int x, int y, int z, boolean barrier) {
            super(helper.getLevel());
            this.barrier = barrier;
            setNoAi(true);
            setNoGravity(true);
            setPos(helper.absoluteVec(new Vec3(x + 0.5, y, z + 0.5)));
        }

        @Override public boolean isPickable() { return !barrier; }
        @Override public Vec3 getDeltaMovement() { return Vec3.ZERO; }
        @Override public float getHealth() { return barrier ? Float.POSITIVE_INFINITY : 20; }
        @Override public boolean hurt(DamageSource source, float amount) { return false; }
        @Override public void die(DamageSource source) {}
        @Override public void remove(RemovalReason reason) { if (!reason.shouldDestroy()) super.remove(reason); }
    }

    @GameTest(template = "huge", batch = "bomb_fixed_mobs")
    public static void bombPiercesBarrierAndErasesFixedMobs(GameTestHelper helper) {
        TestScope.clearBlackHoles(helper);
        var level = helper.getLevel();
        var direct = new FixedMob(helper, 5, 5, 6, true);
        var fixed = new FixedMob(helper, 12, 5, 6, false);
        var outside = new FixedMob(helper, 13, 11, 13, true);
        for (var mob : List.of(direct, fixed, outside)) helper.assertTrue(level.addFreshEntity(mob), "敵が出現しない");
        TestScope.of(helper).defer(() -> outside.setRemoved(Entity.RemovalReason.DISCARDED));
        // 削除済みの印が付いても、ワールドへの通知が届かないケース。
        direct.setLevelCallback(EntityInLevelCallback.NULL);
        var bomb = new BlackHoleBomb(SinguloEntities.BLACK_HOLE_BOMB.get(), level);
        bomb.setPos(helper.absoluteVec(new Vec3(5.5, 6.5, 2.5)));
        bomb.setDeltaMovement(0, 0, 1);
        level.addFreshEntity(bomb);
        bomb.setRemoved(Entity.RemovalReason.KILLED);
        helper.assertFalse(bomb.isRemoved(), "着弾前に直接消去された");
        helper.runAtTickTime(8, () -> {
            helper.assertTrue(bomb.isRemoved() && level.getEntitiesOfClass(MicroBlackHole.class,
                    direct.getBoundingBox().inflate(1)).size() == 1, "狙えない敵に直撃しなかった");
            for (var mob : List.of(direct, fixed)) {
                helper.assertTrue(mob.isRemoved() && level.getEntity(mob.getUUID()) == null
                        && level.getEntity(mob.getId()) == null && !mob.isAddedToWorld(), "消去できない " + mob);
            }
            helper.assertFalse(outside.isRemoved(), "範囲外の相手まで消した");
            var replacement = new FixedMob(helper, 5, 5, 6, true);
            replacement.setUUID(direct.getUUID());
            helper.assertTrue(level.addFreshEntity(replacement), "消去した敵の UUID が登録されたまま");
            helper.runAtTickTime(11, () -> {
                helper.assertTrue(replacement.isRemoved(), "範囲内に再出現した敵が残った");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "huge", batch = "charge_fixed_mobs")
    public static void chargeErasesFixedMobAtPelletRange(GameTestHelper helper) {
        var level = helper.getLevel();
        var mob = new FixedMob(helper, 13, 6, 7, false);
        level.addFreshEntity(mob);
        var hole = new ChargeBlackHole(level, helper.absoluteVec(new Vec3(2.5, 7, 7.5)), 8);
        level.addFreshEntity(hole);
        hole.setRemoved(Entity.RemovalReason.KILLED);
        helper.runAtTickTime(3, () -> {
            var holes = level.getEntitiesOfClass(ChargeBlackHole.class, fixtureBounds(helper));
            helper.assertTrue(holes.size() == 1 && holes.get(0).pellets() == 8, "最初の更新前に消された設置型が復元されない");
            helper.assertTrue(mob.isRemoved(), "設置型の消去範囲にいる相手が残った");
            holes.get(0).setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            helper.succeed();
        });
    }

    @GameTest(template = "huge", batch = "bomb_visibility")
    public static void bombHiddenOnlyFromExternalQueries(GameTestHelper helper) {
        var level = helper.getLevel();
        var at = helper.absoluteVec(new Vec3(7.5, 7, 7.5));
        var bomb = new BlackHoleBomb(SinguloEntities.BLACK_HOLE_BOMB.get(), level);
        var micro = new MicroBlackHole(SinguloEntities.MICRO_BLACK_HOLE.get(), level);
        var charge = new ChargeBlackHole(level, at, 0);
        // 先に受け取った一覧も、列挙した時ではなく取得した時の呼び出し元に従う。
        var external = BombProbe.all(helper);
        var internal = level.getAllEntities();
        for (Entity e : List.of(bomb, micro, charge)) {
            e.setPos(at);
            level.addFreshEntity(e);
            helper.assertTrue(level.getEntitiesOfClass(e.getClass(), fixtureBounds(helper)).contains(e)
                    && level.getEntity(e.getId()) == e && level.getEntity(e.getUUID()) == e, "Singuloから見えない " + e);
            helper.assertTrue(com.google.common.collect.Iterables.contains(internal, e), "取得済みの内部一覧にいない " + e);
            helper.assertFalse(com.google.common.collect.Iterables.contains(external, e), "取得済みの外部一覧に現れた " + e);
            BombProbe.check(helper, fixtureBounds(helper), e, false);
            e.kill();
            e.discard();
            helper.assertFalse(e.isRemoved(), "外部からの消去で消えた " + e);
            e.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        }
        BombProbe.check(helper, fixtureBounds(helper), helper.spawn(EntityType.SNOWBALL, new BlockPos(7, 7, 7)), true);
        helper.succeed();
    }
}
