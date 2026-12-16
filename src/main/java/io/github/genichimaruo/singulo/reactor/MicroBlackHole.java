package io.github.genichimaruo.singulo.reactor;

import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * ブラックホール爆弾が開く、小さなブラックホール（6秒ほどで蒸発する）。まわりのものを強く引き寄せ、地平線に触れたものを消し、
 * 近くのブロックと液体を次々に飲み込む（シールドの守りの中のブロックは飲み込まない）。最後は閃光と衝撃を出して消える。
 * <p>
 * 寿命が尽きるまでは、/kill やほかの mod の実体の消去（kill・discard）では消えない。消去を拒めない方法
 * （setRemoved を直に呼ぶなど）で消されたら、同じ場所に同じ年齢で開き直す（{@link #guard}）。
 * チャンクの解放やワールドの終了では、これまでどおり保存されずに消える。
 */
public class MicroBlackHole extends Entity {
    public static final int LIFE = 120;
    public static final float MAX_HORIZON = 0.5F;
    static final double PULL_RADIUS = 10;
    static final double EAT_RADIUS = 3.0;
    /** 1 tick に飲み込むブロックの数。 */
    static final int EAT_PER_TICK = 4;

    /** 開き直したときに引き継いだ年齢（クライアントの見た目も続きから描くため同期する）。 */
    private static final EntityDataAccessor<Integer> AGE_OFFSET = SynchedEntityData.defineId(MicroBlackHole.class, EntityDataSerializers.INT);
    /** 見張っている（サーバーの）小さなブラックホール。 */
    private static final java.util.Set<MicroBlackHole> WATCHED = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    /** 寿命が尽きて自分で閉じるところ（このときだけ消去を受け入れる）。 */
    private boolean closing;

    public MicroBlackHole(EntityType<? extends MicroBlackHole> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (!level().isClientSide()) WATCHED.add(this);
    }

    /** 開いてからの tick 数（開き直しても続きから数える）。 */
    public int age() {
        return tickCount + entityData.get(AGE_OFFSET);
    }

    /** 今の年齢を決める。負なら、0 になるまでまだ開いていない。 */
    protected void startAt(int age) {
        entityData.set(AGE_OFFSET, age - tickCount);
    }

    /** 投げる爆弾を 1 とした、演出の大きさ。 */
    public float scale() {
        return 1;
    }

    /** いちばん大きいときの地平線の半径。 */
    protected float maxHorizon() {
        return MAX_HORIZON;
    }

    /** 地平線の半径（生まれてすぐ大きくなり、最後に縮んで消える）。 */
    public float horizon(float partialTick) {
        float t = age() + partialTick;
        float grow = Math.min(1F, t / 10F);
        float fade = Math.min(1F, Math.max(0F, (LIFE - t) / 20F));
        return 0.08F + (maxHorizon() - 0.08F) * grow * fade;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            if (random.nextInt(2) == 0) {
                Vec3 d = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalize().scale(2.5 * scale());
                level().addParticle(ParticleTypes.ELECTRIC_SPARK, getX() + d.x, getY() + d.y, getZ() + d.z, -d.x * 0.08, -d.y * 0.08, -d.z * 0.08);
            }
            return;
        }
        ServerLevel level = (ServerLevel) level();
        int age = age();
        work(level, age);
        if (age >= LIFE) {
            close(level);
            closing = true;
            WATCHED.remove(this);
            discard();
        }
    }

    /** 毎 tick の引き寄せと飲み込み（サーバー）。 */
    protected void work(ServerLevel level, int age) {
        Vec3 c = position();
        double horizon = horizon(0);
        for (Entity e : level.getEntitiesOfClass(Entity.class, new AABB(BlockPos.containing(c)).inflate(PULL_RADIUS),
                e -> e != this && EventHorizonTargets.affected(e) && !(e instanceof MicroBlackHole))) {
            boolean touching = PenroseReactorBlockEntity.touches(e.getBoundingBox(), c, horizon + 0.15);
            if (touching || (e.getBoundingBox().distanceToSqr(c) <= PULL_RADIUS * PULL_RADIUS && EventHorizon.resistsPull(e))) {
                if (EventHorizon.hostile(e)) EventHorizon.erase(level, e);
                else EventHorizon.consume(level, e);
                continue;
            }
            Vec3 v = PenroseReactorBlockEntity.pulledVelocity(e.getDeltaMovement(), e.getBoundingBox().getCenter(), c, 3.5, 1.3);
            if (v != null && e.getBoundingBox().getCenter().distanceTo(c) <= PULL_RADIUS) {
                pull(level, e, v);
            }
        }
        // 近くのブロックと液体を、近いものから毎 tick いくつか飲み込む
        if (age >= 3 && age < LIFE - 15 && !ShieldTowerBlockEntity.shielded(level, c, 4)) {
            BlockPos at = BlockPos.containing(c);
            int r = (int) Math.ceil(EAT_RADIUS);
            java.util.List<BlockPos> near = new java.util.ArrayList<>();
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -r, -r), at.offset(r, r, r))) {
                if (!level.isLoaded(p) || ShieldTowerBlockEntity.shielded(level, Vec3.atCenterOf(p), 4)
                        || Vec3.atCenterOf(p).distanceToSqr(c) > EAT_RADIUS * EAT_RADIUS) {
                    continue;
                }
                if (!EventHorizonTargets.edibleBlock(level, p, level.getBlockState(p), true)) {
                    continue;
                }
                near.add(p.immutable());
            }
            near.sort(java.util.Comparator.comparingDouble(p -> Vec3.atCenterOf(p).distanceToSqr(c)));
            for (int i = 0; i < Math.min(EAT_PER_TICK, near.size()); i++) {
                swallow(level, near.get(i));
            }
        }
    }

    /** 引力をかけても速度をゼロに固定する敵は、その場で飲み込む。 */
    protected static void pull(ServerLevel level, Entity entity, Vec3 velocity) {
        entity.setDeltaMovement(velocity);
        if (velocity.lengthSqr() > 0 && entity.getDeltaMovement().lengthSqr() == 0 && EventHorizon.hostile(entity)) {
            EventHorizon.erase(level, entity);
            return;
        }
        entity.hurtMarked = true;
        entity.fallDistance = 0;
    }

    /** 寿命が尽きて閉じるところ（サーバー）。閃光とプラズマの殻は、消えたのを見てクライアントが描く（BlackHoleBombFx）。 */
    protected void close(ServerLevel level) {
        Vec3 c = position();
        level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 40, 0.2, 0.2, 0.2, 0.35);
        level.explode(this, c.x, c.y, c.z, 2.5F, Level.ExplosionInteraction.NONE);
    }

    /** 同じ場所に開き直す、同じ大きさのブラックホール。 */
    protected MicroBlackHole reopened() {
        MicroBlackHole hole = new MicroBlackHole(io.github.genichimaruo.singulo.registry.SinguloEntities.MICRO_BLACK_HOLE.get(), level());
        hole.setPos(position());
        return hole;
    }

    /** 途中から見え始めた人にも、今の年齢を伝える。 */
    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getAddEntityPacket(
            net.minecraft.server.level.ServerEntity entity) {
        return new net.minecraft.network.protocol.game.ClientboundAddEntityPacket(this, entity, tickCount);
    }

    @Override
    public void recreateFromPacket(net.minecraft.network.protocol.game.ClientboundAddEntityPacket packet) {
        super.recreateFromPacket(packet);
        tickCount = packet.getData();
    }

    /** 寿命の前の消去（/kill・ほかの mod の kill / discard）は受け入れない。チャンクの解放などはそのまま通す。 */
    @Override
    public void remove(RemovalReason reason) {
        if (!closing && !level().isClientSide() && (reason == RemovalReason.KILLED || reason == RemovalReason.DISCARDED)) {
            return;
        }
        super.remove(reason);
    }

    @Override
    public void kill(ServerLevel level) {
        if (closing) {
            super.kill(level);
        }
    }

    @Override
    public boolean isInvulnerable() {
        return true;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean canTeleport(Level from, Level to) {
        return false;
    }

    /**
     * 毎 tick の終わりに、消去を拒めない方法で寿命の前に消された小さなブラックホールを、同じ場所に同じ年齢で開き直す。
     * チャンクの解放・ワールドの終了で消えたものと、寿命で閉じたものは見張りをやめる。
     */
    public static void guard() {
        if (WATCHED.isEmpty()) {
            return;
        }
        java.util.List<MicroBlackHole> reopen = new java.util.ArrayList<>();
        for (var it = WATCHED.iterator(); it.hasNext(); ) {
            MicroBlackHole hole = it.next();
            if (!hole.isRemoved()) {
                continue;
            }
            it.remove();
            RemovalReason reason = hole.getRemovalReason();
            if (!hole.closing && (reason == RemovalReason.KILLED || reason == RemovalReason.DISCARDED)
                    && hole.level() instanceof ServerLevel level && level.isPositionEntityTicking(hole.blockPosition())) {
                reopen.add(hole);
            }
        }
        for (MicroBlackHole old : reopen) {
            MicroBlackHole hole = old.reopened();
            hole.startAt(old.age());
            old.level().addFreshEntity(hole);
        }
    }

    /** ワールドを閉じたとき（null ならサーバーを止めたとき）に見張りを捨てる。 */
    public static void forgetLevel(@org.jspecify.annotations.Nullable Level level) {
        WATCHED.removeIf(h -> level == null || h.level() == level);
    }

    /** ブロックを飲み込む。液体は消し、水に浸かったブロックは水を抜いてから飲み込む。 */
    private static void swallow(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) {
            level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            level.sendParticles(ParticleTypes.SPLASH, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0.1);
            return;
        }
        if (s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)
                && s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)) {
            level.setBlock(p, s.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, false), 3);
        }
        level.destroyBlock(p, false);
        // 壊した跡に液体が残ったら（流れ込んだものなど）それも消す
        if (!level.getFluidState(p).isEmpty()) {
            level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(AGE_OFFSET, 0);
    }

    @Override
    protected void readAdditionalSaveData(net.minecraft.world.level.storage.ValueInput values) {
        CompoundTag tag = io.github.genichimaruo.singulo.compat.ValueIoCompat.read(values);
    }

    @Override
    protected void addAdditionalSaveData(net.minecraft.world.level.storage.ValueOutput values) {
        CompoundTag tag = new CompoundTag();

        values.store(tag);
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override public boolean hurtServer(net.minecraft.server.level.ServerLevel level, net.minecraft.world.damagesource.DamageSource source, float amount) { return false; }
}
