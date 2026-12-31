package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.reactor.EventHorizon;
import io.github.genichimaruo.singulo.reactor.MicroBlackHole;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.ChunkEntities;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraft.world.level.entity.EntityPersistentStorage;
import net.minecraft.world.level.entity.LevelCallback;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.entity.Visibility;
import net.minecraft.world.phys.Vec3;

/** ほかの MOD の消去耐性: ダメージ・死亡・削除と、削除したことの通知を断る実体。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RefusedRemovalGameTests {
    private RefusedRemovalGameTests() {}

    /** 動いたことだけを伝え、消えたことはワールドに伝えない。 */
    private static EntityInLevelCallback silent(EntityInLevelCallback callback) {
        return callback == EntityInLevelCallback.NULL ? callback : new EntityInLevelCallback() {
            @Override public void onMove() { callback.onMove(); }
            @Override public void onRemove(Entity.RemovalReason reason) {}
        };
    }

    private static final class StubbornCow extends Cow {
        StubbornCow(Level level) {
            super(EntityType.COW, level);
            setNoAi(true);
            setNoGravity(true);
        }

        @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount) { return false; }
        @Override public void setHealth(float health) { if (health > 0) super.setHealth(health); }
        @Override public void die(DamageSource source) {}
        @Override public void remove(RemovalReason reason) {}
        @Override public void setLevelCallback(EntityInLevelCallback callback) { super.setLevelCallback(silent(callback)); }
    }

    private static final class StubbornArrow extends Arrow {
        StubbornArrow(Level level) {
            super(EntityType.ARROW, level);
            setNoGravity(true);
        }

        @Override public void tick() {}
        @Override public void remove(RemovalReason reason) {}
        @Override public void setLevelCallback(EntityInLevelCallback callback) { super.setLevelCallback(silent(callback)); }
    }

    private static final class StubbornChest extends MinecartChest {
        StubbornChest(Level level) {
            super(EntityType.CHEST_MINECART, level);
            setNoGravity(true);
        }

        @Override public void remove(RemovalReason reason) {}
    }

    private static <T extends Entity> T put(GameTestHelper helper, T entity, double x, double y, double z) {
        entity.setPos(helper.absoluteVec(new Vec3(x, y, z)));
        helper.assertTrue(helper.getLevel().addFreshEntity(entity), "出現しない " + entity);
        return entity;
    }

    private static void assertGone(GameTestHelper helper, Entity entity) {
        var level = helper.getLevel();
        helper.assertTrue(entity.isRemoved() && level.getEntity(entity.getId()) == null && level.getEntity(entity.getUUID()) == null
                && !entity.isAddedToLevel(), "登録が残った " + entity);
        var next = new StubbornArrow(level);
        next.setUUID(entity.getUUID());
        put(helper, next, 3.5, 2, 3.5);
        EventHorizon.erase(level, next);
        helper.assertTrue(level.getEntity(next.getUUID()) == null, "同じ UUID の実体を消せない");
    }

    /** Pリアクター・はぐれブラックホール・ジェット鍛造炉が使う飲み込み。死ねる相手には、これまでどおり死ぬ演出を残す。 */
    @GameTest(template = "empty")
    public static void horizonConsumesEntitiesThatRefuseRemoval(GameTestHelper helper) {
        var level = helper.getLevel();
        for (Entity entity : List.of(new StubbornCow(level), new StubbornArrow(level))) {
            put(helper, entity, 1.5, 2, 1.5);
            EventHorizon.consume(level, entity);
            assertGone(helper, entity);
        }
        var plain = new Cow(EntityType.COW, level);
        put(helper, plain, 1.5, 2, 3.5);
        EventHorizon.consume(level, plain);
        helper.assertTrue(plain.isDeadOrDying() && !plain.isRemoved(), "普通の動物が、死ぬ演出を待たずに消えた");

        var chest = put(helper, new StubbornChest(level), 3.5, 2, 1.5);
        EventHorizon.consume(level, chest);
        helper.assertTrue(level.getEntity(chest.getUUID()) == chest, "中身を持つ相手の拒否を無視した");
        chest.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        helper.succeed();
    }

    @GameTest(template = "huge", batch = "bomb_refused_removal")
    public static void openBlackHoleSwallowsEntitiesThatRefuseRemoval(GameTestHelper helper) {
        TestScope.clearBlackHoles(helper);
        var level = helper.getLevel();
        var entities = List.of(put(helper, new StubbornCow(level), 7.5, 6.5, 7.5), put(helper, new StubbornArrow(level), 7.5, 7, 7.5));
        var hole = new MicroBlackHole(SinguloEntities.MICRO_BLACK_HOLE.get(), level);
        put(helper, hole, 7.5, 7, 7.5);
        helper.runAtTickTime(6, () -> {
            entities.forEach(entity -> assertGone(helper, entity));
            helper.succeed();
        });
    }

    /** 読み込みを終えるときの削除を断られても登録を残さず、読み込み直すと保存したほうが1体だけ現れる。 */
    @GameTest(template = "empty")
    public static void unloadedChunkForgetsEntitiesThatRefuseRemoval(GameTestHelper helper) {
        var level = helper.getLevel();
        var tracked = new ArrayList<Entity>();
        var ticking = new ArrayList<Entity>();
        var destroyed = new ArrayList<Entity>();
        var callbacks = new LevelCallback<Entity>() {
            @Override public void onCreated(Entity entity) {}
            @Override public void onDestroyed(Entity entity) { destroyed.add(entity); }
            @Override public void onTickingStart(Entity entity) { ticking.add(entity); }
            @Override public void onTickingEnd(Entity entity) { ticking.remove(entity); }
            @Override public void onTrackingStart(Entity entity) { tracked.add(entity); }
            @Override public void onTrackingEnd(Entity entity) { tracked.remove(entity); }
            @Override public void onSectionChange(Entity entity) {}
        };
        var at = helper.absoluteVec(new Vec3(2.5, 2, 2.5));
        var stubborn = new StubbornCow(level);
        var vehicle = new Cow(EntityType.COW, level);
        var rider = new StubbornCow(level);
        var saved = new ArrayList<UUID>();
        var storage = new EntityPersistentStorage<Entity>() {
            @Override public CompletableFuture<ChunkEntities<Entity>> loadEntities(ChunkPos pos) {
                var copies = new ArrayList<Entity>();
                for (UUID uuid : saved) {
                    var copy = new Cow(EntityType.COW, level);
                    copy.setUUID(uuid);
                    copy.setPos(at);
                    copies.add(copy);
                }
                return CompletableFuture.completedFuture(new ChunkEntities<>(pos, copies));
            }
            @Override public void storeEntities(ChunkEntities<Entity> entities) {
                saved.clear();
                entities.getEntities().forEach(entity -> saved.add(entity.getUUID()));
            }
            @Override public void flush(boolean synchronize) {}
        };
        var manager = new PersistentEntitySectionManager<>(Entity.class, callbacks, storage);
        for (Entity entity : List.of(stubborn, vehicle, rider)) entity.setPos(at);
        var chunk = stubborn.chunkPosition();
        manager.updateChunkStatus(chunk, Visibility.TICKING);
        manager.tick();
        for (Entity entity : List.of(stubborn, vehicle, rider)) helper.assertTrue(manager.addNewEntity(entity), "登録できない " + entity);
        helper.assertTrue(rider.startRiding(vehicle, true, false) && tracked.size() == 3 && ticking.size() == 3, "前提が違う " + tracked + ticking);

        manager.updateChunkStatus(chunk, Visibility.HIDDEN);
        manager.tick();
        helper.assertTrue(tracked.isEmpty() && ticking.isEmpty() && destroyed.isEmpty(), "読み込みを終えた実体を追い続けた " + tracked + ticking);
        for (Entity entity : List.of(stubborn, vehicle, rider)) {
            helper.assertFalse(manager.isLoaded(entity.getUUID()), "読み込みを終えた実体の登録が残った " + entity);
        }
        helper.assertTrue(saved.equals(List.of(stubborn.getUUID(), vehicle.getUUID())), "保存の内容が変わった " + saved);

        manager.updateChunkStatus(chunk, Visibility.TICKING);
        manager.tick();
        helper.assertTrue(tracked.size() == 2 && !tracked.contains(stubborn) && !tracked.contains(vehicle) && ticking.size() == 2,
                "読み込み直したとき、保存したほうが現れない " + tracked);
        helper.succeed();
    }
}
