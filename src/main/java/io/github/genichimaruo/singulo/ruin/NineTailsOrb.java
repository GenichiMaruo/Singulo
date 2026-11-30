package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 九尾の飛び道具: 尾の砲の弾（まっすぐ飛ぶ光の弾）・狐火（漂ってから追ってくる青白い炎）・曲射の砲弾（空から床の予告の円へ落ちる）。
 * 動きと当たりはサーバーが決め、見た目は {@code NineTailsOrbRenderer} が形で描く。保存しない（読み込み直したら消える）。
 */
public class NineTailsOrb extends Entity {
    public static final int SHOT = 0, FOXFIRE = 1, SHELL = 2;
    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(NineTailsOrb.class, EntityDataSerializers.INT);
    /** 狐火が飛び出す tick・砲弾が落ちる tick。 */
    private static final EntityDataAccessor<Integer> WHEN = SynchedEntityData.defineId(NineTailsOrb.class, EntityDataSerializers.INT);
    /** 砲弾の落ちる所（床）。 */
    private static final EntityDataAccessor<Float> LAND_Y = SynchedEntityData.defineId(NineTailsOrb.class, EntityDataSerializers.FLOAT);
    /** 砲弾が落ちてくる高さ（落ちる所から）。 */
    public static final double SHELL_HEIGHT = 16;
    public static final double SHELL_RADIUS = 2.2;

    @Nullable
    private UUID owner;
    private Vec3 vel = Vec3.ZERO;
    @Nullable private Vec3 packetPosition;

    public NineTailsOrb(EntityType<? extends NineTailsOrb> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    private static NineTailsOrb make(Level level, NineTails owner, int kind, Vec3 pos) {
        NineTailsOrb o = new NineTailsOrb(SinguloEntities.NINE_TAILS_ORB.get(), level);
        o.owner = owner.getUUID();
        o.entityData.set(KIND, kind);
        o.setPos(pos.x, pos.y, pos.z);
        return o;
    }

    public static NineTailsOrb shot(Level level, NineTails owner, Vec3 from, Vec3 vel) {
        NineTailsOrb o = make(level, owner, SHOT, from);
        o.vel = vel;
        o.setDeltaMovement(vel);
        return o;
    }

    public static NineTailsOrb foxfire(Level level, NineTails owner, Vec3 at, int launch) {
        NineTailsOrb o = make(level, owner, FOXFIRE, at);
        o.entityData.set(WHEN, launch);
        return o;
    }

    public static NineTailsOrb shell(Level level, NineTails owner, Vec3 land, int lands) {
        NineTailsOrb o = make(level, owner, SHELL, land.add(0, SHELL_HEIGHT, 0));
        o.entityData.set(WHEN, lands);
        o.entityData.set(LAND_Y, (float) land.y);
        return o;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(KIND, SHOT);
        builder.define(WHEN, 0);
        builder.define(LAND_Y, 0F);
    }

    public int kind() {
        return entityData.get(KIND);
    }

    public int when() {
        return entityData.get(WHEN);
    }

    public Vec3 target() {
        return new Vec3(getX(), entityData.get(LAND_Y), getZ());
    }

    public float shellProgress(float partialTick) {
        // 実際の落下曲線 y = 床 + 高さ × (1 − t²) から、途中で見始めても同じ予告を描く。
        double altitude = getPosition(partialTick).y - entityData.get(LAND_Y);
        return (float) Math.sqrt(Mth.clamp(1 - altitude / SHELL_HEIGHT, 0, 1));
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        AABB box = getBoundingBox().inflate(kind() == SHOT ? 2.0 : 1.0);
        if (kind() == SHELL && when() > 0) {
            Vec3 land = target();
            return box.minmax(new AABB(land, land).inflate(SHELL_RADIUS, 0.1, SHELL_RADIUS));
        }
        return box;
    }

    @Override
    public void recreateFromPacket(ClientboundAddEntityPacket packet) {
        super.recreateFromPacket(packet);
        setDeltaMovement(packet.getXa(), packet.getYa(), packet.getZa());
    }

    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        // 更新間隔は1 tick。前の地点を保存した後で進め、描画フレームの間を補間できるようにする。
        packetPosition = new Vec3(x, y, z);
        setRot(yaw, pitch);
    }

    @Override public double lerpTargetX() { return packetPosition == null ? getX() : packetPosition.x; }
    @Override public double lerpTargetY() { return packetPosition == null ? getY() : packetPosition.y; }
    @Override public double lerpTargetZ() { return packetPosition == null ? getZ() : packetPosition.z; }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            if (packetPosition != null) {
                setPos(packetPosition);
                packetPosition = null;
            }
            return;
        }
        NineTails boss = owner != null && level.getEntity(owner) instanceof NineTails b && b.isAlive() ? b : null;
        if (boss == null || tickCount > 200) {
            discard();
            return;
        }
        switch (kind()) {
            case SHOT -> tickShot(level, boss);
            case FOXFIRE -> tickFoxfire(level, boss);
            case SHELL -> tickShell(level, boss);
            default -> discard();
        }
    }

    private void tickShot(ServerLevel level, NineTails boss) {
        if (tickCount > 40 || !travel(level, boss, vel, "shot", 11, 0.7)) {
            burst(level);
        }
    }

    private void tickFoxfire(ServerLevel level, NineTails boss) {
        int launch = when();
        if (tickCount < launch) {
            // 漂う: 尾のまわりをゆらゆら
            Vec3 drift = new Vec3(Math.sin(tickCount * 0.2 + launch) * 0.03, Math.cos(tickCount * 0.15) * 0.02, Math.cos(tickCount * 0.2 + launch) * 0.03);
            setPos(getX() + drift.x, getY() + drift.y, getZ() + drift.z);
            return;
        }
        if (tickCount == launch) {
            level.playSound(null, getX(), getY(), getZ(), io.github.genichimaruo.singulo.registry.SinguloSounds.get("nine_tails.orb"), SoundSource.HOSTILE, 1.5F, 1.0F);
        }
        LivingEntity target = boss.getTarget();
        Vec3 want = target != null && target.isAlive()
                ? target.position().add(0, target.getBbHeight() * 0.5, 0).subtract(position()).normalize().scale(0.8) : vel;
        vel = tickCount == launch ? want : vel.lerp(want, 0.12);
        setDeltaMovement(vel);
        if (tickCount > launch + 80 || !travel(level, boss, vel, "foxfire", 10, 0.6)) {
            burst(level);
        }
    }

    /** 進む。何かに当たったか、壁にぶつかったら false。 */
    private boolean travel(ServerLevel level, NineTails boss, Vec3 v, String name, float damage, double radius) {
        Vec3 from = position();
        Vec3 next = from.add(v);
        HitResult wall = level.clip(new ClipContext(from, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 end = wall.getType() == HitResult.Type.MISS ? next : wall.getLocation();
        LivingEntity nearest = null;
        Vec3 impact = end;
        double closest = Double.POSITIVE_INFINITY;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, end).inflate(radius), boss::hittable)) {
            AABB body = e.getBoundingBox();
            AABB reach = body.inflate(radius);
            Vec3 contact = reach.contains(from) ? from : reach.clip(from, end).orElse(null);
            if (contact == null || contact.distanceToSqr(from) >= closest) continue;
            // 弾の幅だけ当たりを広げたときも、薄い壁越しに実際の体へ届かないようにする。
            Vec3 surface = new Vec3(Mth.clamp(contact.x, body.minX, body.maxX),
                    Mth.clamp(contact.y, body.minY, body.maxY), Mth.clamp(contact.z, body.minZ, body.maxZ));
            if (level.clip(new ClipContext(contact, surface, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS) continue;
            nearest = e;
            impact = contact;
            closest = from.distanceToSqr(contact);
        }
        if (nearest != null) {
            setPos(impact);
            boss.strike(name, nearest, damage);
            if (kind() == FOXFIRE) {
                nearest.igniteForSeconds(3);
            }
            return false;
        }
        setPos(end.x, end.y, end.z);
        return wall.getType() == HitResult.Type.MISS;
    }

    /** 砲弾: 決まった tick で、空から落ちる所へまっすぐ落ちる（落ちるほど速く）。 */
    private void tickShell(ServerLevel level, NineTails boss) {
        int lands = when();
        Vec3 land = target();
        double k = Math.min(1, tickCount / (double) lands);
        setPos(land.x, land.y + SHELL_HEIGHT * (1 - k * k), land.z);
        if (tickCount < lands) {
            return;
        }
        level.playSound(null, land.x, land.y, land.z, io.github.genichimaruo.singulo.registry.SinguloSounds.get("nine_tails.mortar_land"), SoundSource.HOSTILE, 2.5F, 1.0F);
        level.sendParticles(ParticleTypes.EXPLOSION, land.x, land.y + 0.4, land.z, 1, 0, 0, 0, 0);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(land, land).inflate(SHELL_RADIUS + 0.4, 3, SHELL_RADIUS + 0.4),
                boss::hittable)) {
            if (e.position().subtract(land).horizontalDistance() <= SHELL_RADIUS + e.getBbWidth() / 2) {
                boss.strike("mortar", e, 16);
            }
        }
        discard();
    }

    private void burst(ServerLevel level) {
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY(), getZ(), 10, 0.2, 0.2, 0.2, 0.06);
        discard();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
