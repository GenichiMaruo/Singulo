package io.github.genichimaruo.singulo.reactor;

import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloSounds;
import io.github.genichimaruo.singulo.ruin.BombDeflector;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.List;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * 設置型ブラックホール爆弾が開くブラックホール。大きさと届く範囲は質量ペレットの数（{@link ChargeYield}）で決まる。
 * <ul>
 *   <li>範囲のものをすべて引き寄せ、触れたものを消す。閉じる瞬間には、まだ範囲に残っているものもすべて消す</li>
 *   <li>まわりの地形を内側から順に飲み込む</li>
 *   <li>閉じると爆発する（{@link ChargeBlast}）</li>
 *   <li>爆弾を跳ね返すボスが近くにいるときは、小さいまま {@link #fling} で飛ばされ、着いた所で開く。年齢は開くまで負になる</li>
 * </ul>
 */
public class ChargeBlackHole extends MicroBlackHole {
    /** 飛ばされる速さ（ブロック/tick）と、飛んでいる長さ（tick）。 */
    private static final double FLING_SPEED = 2.2;
    private static final int FLING_MIN = 8, FLING_MAX = 24;
    /** 飛んでいる間の地平線の半径。 */
    private static final float SEED_HORIZON = 0.2F;
    /** 飲み込み始める年齢と、やめる年齢。一通り飲み込んだあとは、流れ込んだ液体や崩れた砂を飲み込む。 */
    private static final int EAT_FROM = 3, EAT_UNTIL = LIFE - 12;
    /** 飲み込むために、1 tick に使ってよい時間（ナノ秒）。 */
    private static final long BUDGET = 20_000_000;
    /** 1 tick に見せる、崩れて吸い込まれるブロックの数。引き寄せる強さに比例して増やす。 */
    private static final int SHOWN_PER_TICK = 3;

    private static final EntityDataAccessor<Integer> PELLETS = SynchedEntityData.defineId(ChargeBlackHole.class, EntityDataSerializers.INT);
    /** 飛ばされているときの、1 tick の動き。 */
    private static final EntityDataAccessor<org.joml.Vector3fc> DRIFT = SynchedEntityData.defineId(ChargeBlackHole.class, EntityDataSerializers.VECTOR3);

    private boolean opened;
    private ChargeBlast.@Nullable Wave meal;
    /** 飛んでいる間の位置は、同じ動きから両側で求める。届いた位置は捨てる。 */
    private final InterpolationHandler flight = new InterpolationHandler(this, 0) {
        @Override
        public void interpolateTo(Vec3 position, float yRot, float xRot) {
        }
    };

    public ChargeBlackHole(EntityType<? extends ChargeBlackHole> type, Level level) {
        super(type, level);
    }

    public ChargeBlackHole(Level level, Vec3 at, int pellets) {
        this(SinguloEntities.CHARGE_BLACK_HOLE.get(), level);
        setPos(at);
        entityData.set(PELLETS, pellets);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(PELLETS, 0);
        builder.define(DRIFT, new Vector3f());
    }

    public int pellets() {
        return entityData.get(PELLETS);
    }

    /** まだ飛んでいて、開いていないか。 */
    public boolean flying() {
        return age() <= 0;
    }

    public Vec3 drift() {
        return new Vec3(entityData.get(DRIFT));
    }

    /** 開く前に to まで飛ばす。地形は通り抜ける。 */
    public void fling(Vec3 to) {
        Vec3 way = to.subtract(position());
        int ticks = Mth.clamp(Mth.ceil(way.length() / FLING_SPEED), FLING_MIN, FLING_MAX);
        startAt(-ticks);
        entityData.set(DRIFT, way.scale(1.0 / ticks).toVector3f());
    }

    /**
     * ボスが飛ばす先。爆発のダメージも届かない距離で、ボスから見て爆弾のあった側へ飛ばす。
     * 読み込まれていない所と、ほかのボスを巻き込む所は避け、どこもだめなら真上へ飛ばす。
     */
    public static Vec3 landing(ServerLevel level, LivingEntity boss, Vec3 from, int pellets) {
        double harm = ChargeYield.harmRadius(pellets), far = harm + 4;
        Vec3 c = boss.getBoundingBox().getCenter(), away = from.subtract(c).multiply(1, 0, 1);
        double base = away.lengthSqr() < 0.01 ? Math.toRadians(boss.getYRot() + 90) : Math.atan2(away.z, away.x);
        for (double rise : new double[]{15, 35, 60}) {
            for (int i = 0; i < 16; i++) {
                double turn = base + (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * Math.PI / 8, up = Math.toRadians(rise);
                Vec3 to = c.add(Math.cos(turn) * Math.cos(up) * far, Math.sin(up) * far, Math.sin(turn) * Math.cos(up) * far);
                BlockPos at = BlockPos.containing(to);
                if (LoadedChunks.at(level, at) && level.isPositionEntityTicking(at)
                        && BombDeflector.nearest(level, to, harm) == null) {
                    return to;
                }
            }
        }
        return c.add(0, far, 0);
    }

    @Override
    public float scale() {
        return ChargeYield.lookScale(pellets());
    }

    @Override
    protected float maxHorizon() {
        return ChargeYield.horizon(pellets());
    }

    @Override
    public float horizon(float partialTick) {
        return age() + partialTick <= 0 ? SEED_HORIZON : Math.max(SEED_HORIZON, super.horizon(partialTick));
    }

    @Override
    public void tick() {
        if (flying()) {
            setPos(position().add(drift()));
        }
        super.tick();
    }

    @Override
    public @Nullable InterpolationHandler getInterpolation() {
        return flying() ? flight : super.getInterpolation();
    }

    @Override
    protected void work(ServerLevel level, int age) {
        if (flying()) {
            return;
        }
        Vec3 c = position();
        if (!opened) {
            opened = true;
            level.playSound(null, c.x, c.y, c.z, SinguloSounds.get("black_hole.open"), SoundSource.BLOCKS, 4.0F, 0.75F);
            ChargeBlast.keepLoaded(level, c, pellets());
            meal = ChargeBlast.claim(level, c, ChargeYield.swallowRadius(pellets()));
        }
        double horizon = horizon(0) + 0.3;
        for (Entity e : prey(level, c)) {
            if (PenroseReactorBlockEntity.touches(e.getBoundingBox(), c, horizon) || EventHorizon.resistsPull(e)) {
                EventHorizon.erase(level, e);
            } else {
                drag(level, e, c);
            }
        }
        if (age >= EAT_FROM && age < EAT_UNTIL) {
            eat(level, c);
        }
    }

    /** 範囲の中の、消す相手。爆弾を跳ね返すボスは、範囲に入ってきても消さない。 */
    private List<Entity> prey(ServerLevel level, Vec3 c) {
        double range = ChargeYield.eraseRadius(pellets());
        return level.getEntities(this, AABB.ofSize(c, 2 * range, 2 * range, 2 * range), e -> EventHorizonTargets.erasable(e)
                && !(e instanceof BombDeflector) && e.getBoundingBox().distanceToSqr(c) <= range * range);
    }

    /** 渦を巻きながら中心へ引く。地面にいるものは浮かせる。 */
    private void drag(ServerLevel level, Entity e, Vec3 c) {
        Vec3 to = c.subtract(e.getBoundingBox().getCenter());
        double distance = to.length();
        if (distance < 1e-3) {
            return;
        }
        Vec3 in = to.scale(1 / distance);
        double near = Math.max(0, 1 - distance / ChargeYield.eraseRadius(pellets())), strong = ChargeYield.pull(pellets()), pull = (0.12 + 0.35 * near * near) * strong, most = 1.4 + 0.4 * strong;
        Vec3 v = e.getDeltaMovement().scale(0.86).add(in.scale(pull)).add(new Vec3(-in.z, 0, in.x).scale(0.45 * pull))
                .add(0, e.onGround() ? 0.12 : 0, 0);
        pull(level, e, v.lengthSqr() > most * most ? v.normalize().scale(most) : v);
    }

    private void eat(ServerLevel level, Vec3 c) {
        if (meal == null || meal.size() == 0) {
            return;
        }
        if (meal.finished()) {
            meal.restart();
        }
        int bite = Mth.positiveCeilDiv(meal.size(), ChargeYield.swallowTicks(pellets()));
        float strong = ChargeYield.pull(pellets()), show = Math.min(SHOWN_PER_TICK * strong, bite / 3F);
        int[] shown = {0};
        meal.advance(bite, System.nanoTime() + BUDGET, (pos, state) -> {
            if (shown[0] >= show || !state.getFluidState().isEmpty() || random.nextFloat() * bite >= show) {
                return;
            }
            level.addFreshEntity(new InfallingBlock(level, Vec3.atCenterOf(pos), state, c, horizon(0), strong));
            if (shown[0]++ == 0 && tickCount % 4 == 0) {
                var sound = state.getSoundType(level, pos, this);
                level.playSound(null, pos, sound.getBreakSound(), SoundSource.BLOCKS, 1.6F, 0.5F);
            }
        });
    }

    /** 範囲に残っているものをすべて消す。2回目は、1回目に落ちた物と経験値を消す。そのあと爆発する。 */
    @Override
    protected void close(ServerLevel level) {
        Vec3 c = position();
        for (int i = 0; i < 2; i++) {
            prey(level, c).forEach(e -> EventHorizon.erase(level, e));
        }
        level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 80, 0.4, 0.4, 0.4, 0.8);
        level.playSound(null, c.x, c.y, c.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.BLOCKS, 6.0F, 0.5F);
        ChargeBlast.start(level, c, pellets());
    }

    @Override
    protected MicroBlackHole reopened() {
        var hole = new ChargeBlackHole(level(), position(), pellets());
        hole.entityData.set(DRIFT, entityData.get(DRIFT));
        hole.opened = opened;
        hole.meal = meal;
        return hole;
    }
}
