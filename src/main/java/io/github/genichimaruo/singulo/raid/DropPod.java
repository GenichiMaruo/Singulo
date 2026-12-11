package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.registry.SinguloEntities;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 防衛戦（0.25.0）の降下ポッド（見た目だけ）。空から落ちてきて着地し、扉を開いて少し残ってから消える
 * （0.27.0 から専用の「装甲柩」。噴射で空へ帰るところまで描く）。
 * 中のアンドロイドは、着地の時刻に誘引ビーコンが出す（ポッドは保存しないので、読み込み直しても部隊は失われない）。
 */
public class DropPod extends Entity {
    private static final EntityDataAccessor<Float> GROUND = SynchedEntityData.defineId(DropPod.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> LANDED = SynchedEntityData.defineId(DropPod.class, EntityDataSerializers.INT);
    /** 落ちる速さ（ブロック/tick）と、落ちる時間（tick）。ビーコンはこれだけ前にポッドを出す。 */
    static final double SPEED = 2.0;
    public static final int FALL_TICKS = 24;
    /** 着地してから消えるまで。 */
    static final int LINGER = 80;

    public DropPod(EntityType<? extends DropPod> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /** ground に FALL_TICKS 後に着地するポッド。 */
    public DropPod(Level level, Vec3 ground) {
        this(SinguloEntities.DROP_POD.get(), level);
        setPos(ground.x, ground.y + SPEED * FALL_TICKS, ground.z);
        entityData.set(GROUND, (float) ground.y);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(GROUND, 0F);
        builder.define(LANDED, -1);
    }

    /** 着地する高さ（落ちている間の、地面までの距離を描くため）。 */
    public float groundY() {
        return entityData.get(GROUND);
    }

    /** 扉（坂になる前の面）を target の方へ向ける。向きは出現の知らせで送られる。 */
    public void faceToward(Vec3 target) {
        double dx = target.x - getX(), dz = target.z - getZ();
        if (dx * dx + dz * dz > 1e-4) setYRot((float) (Math.atan2(dz, dx) * 180 / Math.PI) - 90);
    }

    /** 着地してからの tick（まだ落ちていれば -1）。 */
    public int landedTicks() {
        int at = entityData.get(LANDED);
        return at < 0 ? -1 : tickCount - at;
    }

    @Override
    public void tick() {
        super.tick();
        float ground = entityData.get(GROUND);
        if (entityData.get(LANDED) < 0) {
            double y = Math.max(ground, getY() - SPEED);
            setPos(getX(), y, getZ());
            if (level().isClientSide()) {
                level().addParticle(ParticleTypes.FLAME, getX(), getY() + 0.2, getZ(), 0, 0.3, 0);
                level().addParticle(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1.5, getZ(), 0, 0.1, 0);
            }
            if (y <= ground && !level().isClientSide()) {
                entityData.set(LANDED, tickCount);
                ServerLevel level = (ServerLevel) level();
                level.sendParticles(ParticleTypes.EXPLOSION, getX(), ground + 0.5, getZ(), 2, 0.6, 0.2, 0.6, 0);
                level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), ground + 0.3, getZ(), 12, 1.0, 0.1, 1.0, 0.02);
                level.playSound(null, getX(), ground, getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 0.8F, 1.4F);
                level.playSound(null, getX(), ground, getZ(), SoundEvents.IRON_DOOR_OPEN, SoundSource.HOSTILE, 1.0F, 0.7F);
            }
        } else if (!level().isClientSide() && landedTicks() > LINGER) {
            discard();
        }
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(ValueInput tag) {}

    @Override
    protected void addAdditionalSaveData(ValueOutput tag) {}
}
