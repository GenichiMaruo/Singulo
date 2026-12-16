package io.github.genichimaruo.singulo.reactor;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloDamageTypes;
import io.github.genichimaruo.singulo.mixin.HorizonLevelAccess;
import io.github.genichimaruo.singulo.mixin.HorizonRemovalAccess;
import io.github.genichimaruo.singulo.mixin.HorizonSectionAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.entity.EntityInLevelCallback;

/**
 * 事象の地平線に触れたものを必ず消す。どんなに体力・耐性・無敵があっても助からない。
 * <ol>
 *   <li>専用のダメージ（singulo:event_horizon）を上限なしで与える。無敵・防具・耐性・効果・エンチャント・盾・
 *       不死のトーテムをすべて無視する（ダメージタイプのタグ）</li>
 *   <li>それでも生きていれば（ほかの MOD がダメージや死を取り消したなど）、体力を 0 にして死なせる</li>
 *   <li>それでも残っていれば、世界から取り除く</li>
 * </ol>
 * 生き物でないもの（落ちているアイテム・矢・トロッコなど）は飲み込まれて消える。
 * クリエイティブとスペクテイターのプレイヤーは対象にしない（呼び出し側で外す）。
 */
public final class EventHorizon {
    private EventHorizon() {}

    /** 爆弾の引力に抵抗する敵への処理。固有の決着や打ち返しを持つ相手は従来どおり扱う。 */
    static boolean hostile(Entity entity) {
        return entity instanceof Mob && entity instanceof Enemy && !(entity instanceof EnderDragon)
                && !(entity instanceof net.minecraft.world.Container)
                && !Singulo.MODID.equals(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getNamespace());
    }

    static boolean resistsPull(Entity entity) {
        return hostile(entity) && (entity.noPhysics || !entity.isPickable()
                || entity instanceof LivingEntity living && !Float.isFinite(living.getHealth()));
    }

    public static void consume(ServerLevel level, Entity entity) {
        if (entity.isRemoved()) {
            return;
        }
        if (!(entity instanceof LivingEntity living)) {
            if (entity instanceof BlackHoleBomb bomb) {
                bomb.finish();
            } else {
                entity.discard();
            }
            return;
        }
        if (living.isDeadOrDying()) {
            return;
        }
        DamageSource source = SinguloDamageTypes.eventHorizon(level);
        living.invulnerableTime = 0;
        living.hurt(source, Float.MAX_VALUE);
        if (!living.isDeadOrDying()) {
            living.setHealth(0);
            living.die(source);
        }
        if (!living.isDeadOrDying() && !living.isRemoved()) {
            living.discard();
        }
    }

    /**
     * {@link #consume} のあと、死ぬ演出を待たずにその場で消す。kill・discard を受け付けない実体も残さない。
     * プレイヤーは死なせるだけで取り除かず、エンダードラゴンは死ぬ演出が終わると戦いの決着がつくので、そのまま任せる。
     */
    public static void erase(ServerLevel level, Entity entity) {
        Entity body = entity instanceof net.minecraftforge.entity.PartEntity<?> part ? part.getParent() : entity;
        consume(level, body);
        if (body instanceof Player || body instanceof EnderDragon) return;
        if (!body.isRemoved()) body.setRemoved(Entity.RemovalReason.KILLED);
        // 削除を拒んだ場合に限る。ID が再利用されていても別の実体を取り除かない。
        if (hostile(body) && level.getEntity(body.getId()) == body && level.getEntity(body.getUUID()) == body) {
            detach(level, body);
        }
    }

    /** setRemoved またはその通知が取り消されたとき、バニラのセクション管理と同じ順で登録を解く。 */
    @SuppressWarnings("unchecked")
    private static void detach(ServerLevel level, Entity body) {
        var manager = (HorizonSectionAccess<Entity>) (Object) ((HorizonLevelAccess) level).singulo$entityManager();
        long key = SectionPos.asLong(body.blockPosition());
        var section = manager.singulo$sectionStorage().getSection(key);
        if (section == null || !section.remove(body)) return;

        ((HorizonRemovalAccess) body).singulo$removalReason(Entity.RemovalReason.KILLED);
        body.setLevelCallback(EntityInLevelCallback.NULL);
        body.stopRiding();
        body.getPassengers().forEach(Entity::stopRiding);
        if (section.getStatus().isTicking() || body.isAlwaysTicking()) manager.singulo$stopTicking(body);
        manager.singulo$stopTracking(body);
        manager.singulo$callbacks().onDestroyed(body);
        manager.singulo$knownUuids().remove(body.getUUID());
        manager.singulo$removeSectionIfEmpty(key, section);
    }
}
