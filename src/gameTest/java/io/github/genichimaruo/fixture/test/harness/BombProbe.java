package io.github.genichimaruo.fixture.test.harness;

import static io.github.genichimaruo.singulo.test.harness.TestFixtures.assertValueEqual;

import com.google.common.collect.Iterables;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

/** Singulo のパッケージの外から、他の Mod と同じ検索を行う。 */
public final class BombProbe {
    private BombProbe() {}

    public static Iterable<Entity> all(GameTestHelper helper) {
        return helper.getLevel().getAllEntities();
    }

    public static void check(GameTestHelper helper, AABB area, Entity target, boolean visible) {
        var level = helper.getLevel();
        var seen = new java.util.ArrayList<Entity>();
        level.getEntities((Entity) null, area, e -> {
            seen.add(e);
            return true;
        });
        assertValueEqual(helper, seen.contains(target), visible, "範囲検索の判定に渡った " + target);
        assertValueEqual(helper, level.getEntitiesOfClass(target.getClass(), area).contains(target), visible, "クラス検索 " + target);
        seen.clear();
        EntityTypeTest<Entity, Entity> type = new EntityTypeTest<>() {
            @Override public Class<Entity> getBaseClass() { return Entity.class; }
            @Override public Entity tryCast(Entity entity) {
                if (entity == target) seen.add(entity);
                return entity;
            }
        };
        assertValueEqual(helper, level.getEntities(type, e -> e == target).contains(target), visible, "型検索 " + target);
        assertValueEqual(helper, seen.contains(target), visible, "型判定に渡った " + target);
        assertValueEqual(helper, Iterables.contains(level.getAllEntities(), target), visible, "全件列挙 " + target);
        assertValueEqual(helper, level.getEntity(target.getId()) == target, visible, "ID検索 " + target);
        assertValueEqual(helper, level.getEntity(target.getUUID()) == target, visible, "UUID検索 " + target);
    }
}
