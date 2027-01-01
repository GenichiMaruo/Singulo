package io.github.genichimaruo.singulo.world;

import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;

/** 削除を断る実体（ほかの MOD の消去耐性など）の、ワールドへの登録。 */
public final class EntityRegistration {
    private EntityRegistration() {}

    /**
     * 登録がまだ残っていれば、本体が削除のときに行う後始末（{@link PersistentEntitySectionManager} の onRemove）を同じ順で行う。
     * 実体の remove・setRemoved とその通知は通さないので、そこで断る相手にも効く。
     */
    public static void release(PersistentEntitySectionManager<Entity> manager, Entity body, Entity.RemovalReason reason) {
        long key = SectionPos.asLong(body.blockPosition());
        var section = manager.sectionStorage.getSection(key);
        if (section == null || !section.remove(body)) return;

        boolean refused = body.getRemovalReason() == null;       // 削除そのものを断られたので、onRemoval もまだ呼ばれていない
        body.removalReason = reason;
        body.setLevelCallback(EntityInLevelCallback.NULL);
        if (reason.shouldDestroy()) body.stopRiding();
        body.getPassengers().forEach(Entity::stopRiding);
        var status = section.getStatus();
        if (status.isTicking() || body.isAlwaysTicking()) manager.stopTicking(body);
        if (status.isAccessible() || body.isAlwaysTicking()) manager.stopTracking(body);
        if (reason.shouldDestroy()) manager.callbacks.onDestroyed(body);
        manager.knownUuids.remove(body.getUUID());
        manager.removeSectionIfEmpty(key, section);
        if (refused) body.onRemoval(reason);
    }
}
