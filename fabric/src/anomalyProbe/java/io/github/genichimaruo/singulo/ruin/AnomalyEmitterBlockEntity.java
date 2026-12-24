package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 異常場の発生器の場。上の {@value #WIDTH}×{@value #HEIGHT}×{@value #WIDTH} の空間（中心が発生器の真上）にいる生き物に、
 * {@value #INTERVAL} tick ごとに場の効果を与え直す。場を出ると、効果はすぐ切れる（短い時間だけ与えるので）。
 */
public class AnomalyEmitterBlockEntity extends BlockEntity {
    // Six vanilla entries only in this test profile. The canonical tag also requires
    // singulo:horizon_warden and singulo:gravity_remnant, both currently unavailable.
    static final TagKey<EntityType<?>> GRAVITY_IMMUNE =
            TagKey.create(Registries.ENTITY_TYPE, SinguloFabric.id("gravity_immune"));

    public static final int WIDTH = 5, HEIGHT = 7;
    static final int INTERVAL = 4;
    /** 効果の長さ（tick）。場を出てから切れるまで。 */
    static final int DURATION = 10;
    /** 重い場で毎回加える、下向きの速さ（ブロック/tick）。 */
    static final double HEAVY_PULL = 0.09;

    public AnomalyEmitterBlockEntity(BlockPos pos, BlockState state) {
        super(AnomalyEmitterBlock.TYPE, pos, state);
    }

    public AABB area() {
        double r = WIDTH / 2.0;
        return new AABB(worldPosition.getX() + 0.5 - r, worldPosition.getY() + 1, worldPosition.getZ() + 0.5 - r,
                worldPosition.getX() + 0.5 + r, worldPosition.getY() + 1 + HEIGHT, worldPosition.getZ() + 0.5 + r);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, AnomalyEmitterBlockEntity be) {
        if (level.getGameTime() % INTERVAL != 0 || !state.hasProperty(AnomalyEmitterBlock.FIELD)) {
            return;
        }
        AnomalyEmitterBlock.Field field = state.getValue(AnomalyEmitterBlock.FIELD);
        ServerLevel server = (ServerLevel) level;
        AABB area = be.area();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area, e -> e.isAlive() && !e.isSpectator())) {
            apply(e, field);
        }
    }

    /** 場の効果を1回ぶん与える。 */
    public static void apply(LivingEntity e, AnomalyEmitterBlock.Field field) {
        if (field.gravity() && (e.getType().is(GRAVITY_IMMUNE) || e instanceof Player p && p.getAbilities().flying)) {
            return;
        }
        switch (field) {
            case LIFT -> e.addEffect(new MobEffectInstance(MobEffects.LEVITATION, DURATION, 1, true, false, true));
            case HEAVY -> {
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, DURATION, 1, true, false, true));
                if (!e.onGround()) {
                    Vec3 v = e.getDeltaMovement();
                    e.setDeltaMovement(v.x, Math.min(v.y, 0.2) - HEAVY_PULL, v.z);
                    e.hurtMarked = true;
                }
            }
            case SLOW -> {
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, DURATION, 2, true, false, true));
                e.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, DURATION, 1, true, false, true));
            }
            case FAST -> {
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, DURATION, 1, true, false, true));
                e.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, DURATION, 0, true, false, true));
            }
        }
    }
}
