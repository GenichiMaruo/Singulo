package io.github.genichimaruo.singulo.world;

import io.github.genichimaruo.singulo.mixin.HorizonRemovalAccess;
import io.github.genichimaruo.singulo.mixin.HorizonSectionAccess;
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
    @SuppressWarnings("unchecked")
    public static void release(PersistentEntitySectionManager<Entity> entities, Entity body, Entity.RemovalReason reason) {
        var manager = (HorizonSectionAccess<Entity>) (Object) entities;
        long key = SectionPos.asLong(body.blockPosition());
        var section = manager.singulo$sectionStorage().getSection(key);
        if (section == null || !section.remove(body)) return;

        ((HorizonRemovalAccess) body).singulo$removalReason(reason);
        body.setLevelCallback(EntityInLevelCallback.NULL);
        if (reason.shouldDestroy()) body.stopRiding();
        body.getPassengers().forEach(Entity::stopRiding);
        var status = section.getStatus();
        if (status.isTicking() || body.isAlwaysTicking()) manager.singulo$stopTicking(body);
        if (status.isAccessible() || body.isAlwaysTicking()) manager.singulo$stopTracking(body);
        if (reason.shouldDestroy()) manager.singulo$callbacks().onDestroyed(body);
        manager.singulo$knownUuids().remove(body.getUUID());
        manager.singulo$removeSectionIfEmpty(key, section);
        if (reason.shouldDestroy()) body.invalidateCaps();
    }
}
