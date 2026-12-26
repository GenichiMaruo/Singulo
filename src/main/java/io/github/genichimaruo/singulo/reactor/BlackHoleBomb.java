package io.github.genichimaruo.singulo.reactor;

import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 投げたブラックホール爆弾。当たった所で小さなブラックホールを開く。
 * ホライズン・ウォーデン・九尾に打ち返された爆弾は、打ち返したボスの近く（BOMB_SAFE_DISTANCE 以内）に落ちると開かずに消える。
 */
public class BlackHoleBomb extends ThrowableItemProjectile {
    /** 捕らえて吸い込もうとしている最後の記録者（いる間は開かない）。 */
    private java.util.@org.jspecify.annotations.Nullable UUID captor;

    /** 最後の記録者に捕らえられる（着弾せず、記録者の頭の特異点へ吸い込まれていく）。 */
    public void capture(net.minecraft.world.entity.Entity by) {
        captor = by.getUUID();
        setNoGravity(true);
    }

    public boolean captured() {
        return captor != null;
    }

    /** 打ち返したウォーデン。 */
    private java.util.@org.jspecify.annotations.Nullable UUID deflector;
    private boolean spent;

    public BlackHoleBomb(EntityType<? extends BlackHoleBomb> type, Level level) {
        super(type, level);
    }

    public BlackHoleBomb(Level level, LivingEntity owner) {
        super(SinguloEntities.BLACK_HOLE_BOMB.get(), owner, level, new net.minecraft.world.item.ItemStack(SinguloItems.BLACK_HOLE_BOMB.get()));
    }

    /** 出現処理中に手から投げる物がなくなった場合は、飛び始める前に取り消す。 */
    public static boolean launch(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (!stack.is(SinguloItems.BLACK_HOLE_BOMB.get())) return false;
        BlackHoleBomb bomb = new BlackHoleBomb(level, player);
        bomb.setItem(stack.copyWithCount(1));
        bomb.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F, 1.2F, 1.0F);
        if (!level.addFreshEntity(bomb) || bomb.isRemoved()) return false;
        if (stack.isEmpty() || player.getItemInHand(hand) != stack) {
            bomb.finish();
            return false;
        }
        return true;
    }

    /** ウォーデンが打ち返した印をつける（同じウォーデンはもう打ち返さない）。 */
    public void markDeflected(net.minecraft.world.entity.Entity by) {
        deflector = by.getUUID();
    }

    public boolean deflectedBy(net.minecraft.world.entity.Entity by) {
        return by.getUUID().equals(deflector);
    }

    @Override
    protected Item getDefaultItem() {
        return SinguloItems.BLACK_HOLE_BOMB.get();
    }

    void finish() {
        spent = true;
        discard();
    }

    @Override
    protected void onBelowWorld() {
        finish();
    }

    /** setRemoved の直呼びも、飛んでいる間はワールドの登録を外す前に取り消す。 */
    @Override
    public void setLevelCallback(EntityInLevelCallback callback) {
        if (level().isClientSide() || callback == EntityInLevelCallback.NULL) {
            super.setLevelCallback(callback);
            return;
        }
        super.setLevelCallback(new EntityInLevelCallback() {
            @Override public void onMove() { callback.onMove(); }

            @Override public void onRemove(RemovalReason reason) {
                if (!spent && reason.shouldDestroy()) {
                    unsetRemoved();
                } else {
                    callback.onRemove(reason);
                }
            }
        });
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        // 通常の飛び道具では狙えない敵にも直撃する。
        return super.canHitEntity(target) || (EventHorizon.hostile(target) && target.isAlive()
                && !target.isSpectator() && target != getOwner());
    }

    @Override
    public void tick() {
        if (captor != null && level() instanceof net.minecraft.server.level.ServerLevel server) {
            // 渦を巻きながら記録者の頭へ吸い込まれていく（ぶつかっても開かない）
            if (!(server.getEntity(captor) instanceof io.github.genichimaruo.singulo.ruin.LastArchivist a) || !a.isAlive()) {
                server.sendParticles(ParticleTypes.REVERSE_PORTAL, getX(), getY(), getZ(), 30, 0.3, 0.3, 0.3, 0.3);
                finish();
                return;
            }
            Vec3 head = a.position().add(0, io.github.genichimaruo.singulo.ruin.LastArchivist.HEAD_Y, 0);
            Vec3 to = head.subtract(position());
            double d = to.length();
            if (d < 1.0) {
                a.absorbBomb(server, this);
                finish();
                return;
            }
            Vec3 dir = to.scale(1 / d);
            Vec3 side = dir.cross(new Vec3(0, 1, 0));
            side = side.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : side.normalize();
            double speed = Math.min(0.9, 0.25 + tickCount * 0.02);
            setDeltaMovement(dir.scale(speed).add(side.scale(Math.min(0.5, d * 0.06))));
            setPos(position().add(getDeltaMovement()));
            needsSync = true;
            server.sendParticles(ParticleTypes.REVERSE_PORTAL, getX(), getY(), getZ(), 3, 0.1, 0.1, 0.1, 0.05);
            server.sendParticles(ParticleTypes.END_ROD, getX(), getY(), getZ(), 1, 0, 0, 0, 0);
            return;
        }
        super.tick();
    }

    /**
     * 飛んでくる爆弾に気づけるのは Singulo のモブだけ。ほかのモブ（ブリーズや他の mod のモブ）の打ち返し（{@code deflection}）は
     * 効かず、当たった所でそのまま開く。
     */
    @Override
    protected net.minecraft.world.entity.projectile.ProjectileDeflection hitTargetOrDeflectSelf(HitResult result) {
        if (result instanceof net.minecraft.world.phys.EntityHitResult hit && !io.github.genichimaruo.singulo.Singulo.MODID.equals(
                net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(hit.getEntity().getType()).getNamespace())) {
            onHit(result);
            return net.minecraft.world.entity.projectile.ProjectileDeflection.NONE;
        }
        return super.hitTargetOrDeflectSelf(result);
    }

    @Override
    protected void onHit(HitResult result) {
        if (captor != null) {
            return;                                     // 捕らえられている間は、何に当たっても開かない
        }
        super.onHit(result);
        if (level().isClientSide()) {
            return;
        }
        Vec3 at = result.getLocation();
        if (result instanceof BlockHitResult block) {
            // ブロックに当たったら、面から少し離れた所に開く
            at = at.add(Vec3.atLowerCornerOf(block.getDirection().getUnitVec3i()).scale(0.6));
        }
        net.minecraft.world.entity.Entity boss = deflector != null && level() instanceof net.minecraft.server.level.ServerLevel server
                ? server.getEntity(deflector) : null;
        double safe = boss instanceof io.github.genichimaruo.singulo.ruin.HorizonWarden ? io.github.genichimaruo.singulo.ruin.HorizonWarden.BOMB_SAFE_DISTANCE
                : boss instanceof io.github.genichimaruo.singulo.ruin.NineTails ? io.github.genichimaruo.singulo.ruin.NineTails.BOMB_SAFE_DISTANCE : 0;
        if (boss != null && boss.distanceToSqr(at) < safe * safe && level() instanceof net.minecraft.server.level.ServerLevel server) {
            // ウォーデンの近くでは開かせない（打ち返しが壁に当たった場合など）。光って消える
            server.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y, at.z, 40, 0.4, 0.4, 0.4, 0.3);
            server.sendParticles(net.minecraft.core.particles.ColorParticleOption.create(net.minecraft.core.particles.ParticleTypes.FLASH, 0xFFFFFFFF), at.x, at.y, at.z, 1, 0, 0, 0, 0);
            level().playSound(null, at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(),
                    net.minecraft.sounds.SoundSource.HOSTILE, 1.5F, 1.4F);
            finish();
            return;
        }
        MicroBlackHole hole = new MicroBlackHole(SinguloEntities.MICRO_BLACK_HOLE.get(), level());
        hole.setPos(at);
        level().addFreshEntity(hole);
        // 開く音は鳴った瞬間に破裂する（形成の音は2秒ほどためてから鳴るので、開いた見た目より遅れていた）
        level().playSound(null, at.x, at.y, at.z, io.github.genichimaruo.singulo.registry.SinguloSounds.get("black_hole.open"),
                net.minecraft.sounds.SoundSource.PLAYERS, 2.0F, 1.0F);
        finish();
    }
}
