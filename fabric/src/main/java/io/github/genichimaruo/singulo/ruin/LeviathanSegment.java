package io.github.genichimaruo.singulo.ruin;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.phys.AABB;

/** A parent-owned hitbox. Never spawned, independently tracked, saved or registered. */
public final class LeviathanSegment extends Entity {
    private final ErgosphereLeviathan parent;
    final int index;
    private final EntityDimensions size;

    LeviathanSegment(ErgosphereLeviathan parent, int index, float width) {
        super(parent.getType(), parent.level());
        this.parent = parent;
        this.index = index;
        this.size = EntityDimensions.scalable(width, width);
        noPhysics = true;
        refreshDimensions();
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    @Override public boolean shouldBeSaved() { return false; }
    @Override public boolean isPickable() { return parent.isAlive(); }
    @Override public boolean is(Entity entity) { return this == entity || parent == entity; }
    @Override public EntityDimensions getDimensions(Pose pose) { return size; }

    @Override public boolean hurt(DamageSource source, float amount) {
        return !isInvulnerableTo(source) && parent.hurtPart(this, source, amount);
    }

    /** Only the head search expands. Vanilla's original swept box and predicate still apply to each part. */
    public static void addArrowTargets(List<Entity> targets, ServerLevel level, Arrow arrow,
                                       AABB area, Predicate<Entity> accepts) {
        if (!(arrow.getOwner() instanceof ServerPlayer)) return;
        double length = ErgosphereLeviathan.HEAD_GAP + ErgosphereLeviathan.SPACING * ErgosphereLeviathan.SEGMENTS + 2;
        for (var actor : level.getEntitiesOfClass(ErgosphereLeviathan.class, area.inflate(length),
                boss -> boss.isAlive() && boss.hasTrail())) {
            for (int i = 0; i < ErgosphereLeviathan.SEGMENTS; i++) {
                var part = actor.segment(i);
                if (area.intersects(part.getBoundingBox()) && accepts.test(part)) targets.add(part);
            }
        }
    }
}
