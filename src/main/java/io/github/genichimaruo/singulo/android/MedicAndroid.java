package io.github.genichimaruo.singulo.android;

import java.util.EnumSet;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 支援型アンドロイド「メリス」（0.26.0）。淡い桜色の髪にミントのひと房と、ミントの光。拠点防衛戦の指揮官を10波目以降で倒すと、
 * ビーコンの報酬の枠に設計メモリが入る（{@link AndroidKind.Origin#RAID}）。
 *
 * <p>背中に救護の背嚢（バックパックを兼ねる）を背負い、右腕に修理の照射器を着ける。戦うのは苦手で、仲間を支える。
 * 支える相手は同じ持ち主の護衛のアンドロイド（障壁だけは、持ち主と同じチームのプレイヤーも）。持ち主のいない個体は支えない。
 *
 * <ul>
 * <li>修理: {@link #REPAIR_INTERVAL} tick ごとに、{@link #REPAIR_RANGE} ブロック以内の見えている仲間のうち、体力の割合が
 *     いちばん低い1体（{@link #REPAIR_BELOW} 未満）を {@link #REPAIR_AMOUNT}（武器の改造1回ごとに +1）直す。1回 {@link #COST_REPAIR}。</li>
 * <li>障壁: 体力が {@link #BARRIER_BELOW} 未満で、直前（{@link #BARRIER_HURT_WINDOW} tick）に攻撃を受けた仲間か持ち主たちへ、
 *     衝撃吸収（{@link #BARRIER_ABSORB} 相当）を {@link #BARRIER_TICKS} tick 張る。{@link #BARRIER_COOLDOWN} tick に1回、
 *     同時に1体だけ。すでに吸収のある相手には張らない。1回 {@link #COST_BARRIER}。</li>
 * <li>給電: {@link #FEED_INTERVAL} tick ごとに、充電が {@link #FEED_BELOW} 未満でいちばん少ない仲間へ、自分の満タンの
 *     {@link #FEED_SHARE} を分ける。自分は {@link #FEED_KEEP} を残す（分けた分だけ自分が減り、合計は変わらない）。</li>
 * <li>護身: 近づいた敵を照射器の電撃で突いて押し返す（{@link #PROD_DAMAGE}）。ふだんは敵から離れ、仲間の後ろにいる。</li>
 * </ul>
 */
public class MedicAndroid extends RuinAndroid {
    public static final int ACCENT = 0x7CFFC0;

    public static final int STATE_PROD = 120;
    public static final int STATE_REPAIR = 121;
    public static final int STATE_BARRIER = 122;

    /** 突き・修理の仕草・障壁の仕草の長さ（PROD_HIT tick 目に当てる）。 */
    public static final int PROD = 12, PROD_HIT = 4, REPAIR_POSE = 14, BARRIER_POSE = 18;
    /** 光の筋が残る tick。 */
    public static final int FLASH = 8;

    public static final double REPAIR_RANGE = 8, BARRIER_RANGE = 10, FEED_RANGE = 8, PROD_REACH = 2.4;
    public static final int REPAIR_INTERVAL = 30, FEED_INTERVAL = 40, BARRIER_COOLDOWN = 300;
    public static final float REPAIR_AMOUNT = 3, REPAIR_BELOW = 0.9F;
    public static final float BARRIER_BELOW = 0.5F, BARRIER_ABSORB = 8;
    public static final int BARRIER_TICKS = 200, BARRIER_HURT_WINDOW = 60;
    public static final float FEED_SHARE = 0.03F, FEED_BELOW = 0.5F, FEED_KEEP = 0.4F;
    static final float PROD_DAMAGE = 4;

    static final int COST_REPAIR = 30, COST_BARRIER = 150, COST_PROD = 40;

    /** 光の筋の種類（描画で色と形を変える）。 */
    public static final int BEAM_NONE = 0, BEAM_REPAIR = 1, BEAM_FEED = 2, BEAM_BARRIER = 3;

    private static final EntityDataAccessor<Integer> BEAM_TARGET = SynchedEntityData.defineId(MedicAndroid.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> BEAM_KIND = SynchedEntityData.defineId(MedicAndroid.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> BEAM_FLASH = SynchedEntityData.defineId(MedicAndroid.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> BARRIER_TARGET = SynchedEntityData.defineId(MedicAndroid.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> BARRIER_LEFT = SynchedEntityData.defineId(MedicAndroid.class, EntityDataSerializers.INT);

    private int nextRepair = REPAIR_INTERVAL, nextFeed = FEED_INTERVAL, nextBarrier;

    public MedicAndroid(EntityType<? extends MedicAndroid> type, Level level) {
        super(type, level);
    }

    /** 体は細めで、守りは軽い（前に出ない）。 */
    public static AttributeSupplier.Builder createAttributes() {
        return RuinAndroid.createAttributes()
                .add(Attributes.MAX_HEALTH, 26)
                .add(Attributes.ARMOR, 4)
                .add(Attributes.MOVEMENT_SPEED, 0.31)
                .add(Attributes.ATTACK_DAMAGE, 3)
                .add(Attributes.FOLLOW_RANGE, 32);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(BEAM_TARGET, -1);
        builder.define(BEAM_KIND, BEAM_NONE);
        builder.define(BEAM_FLASH, 0);
        builder.define(BARRIER_TARGET, -1);
        builder.define(BARRIER_LEFT, 0);
    }

    @Override
    public AndroidKind kind() {
        return AndroidKind.MEDIC;
    }

    /** 救護の背嚢がバックパックを兼ねる。 */
    @Override
    public boolean builtInPack() {
        return true;
    }

    @Override
    public int accent() {
        return ACCENT;
    }

    @Override
    protected void registerCombat() {
        goalSelector.addGoal(2, new CombatGoal());
    }

    public static boolean combat(int s) {
        return s == STATE_PROD;
    }

    @Override
    protected double moveReach() {
        return beamKind() != BEAM_NONE || barrierLeft() > 0 ? BARRIER_RANGE + 1 : 0;
    }

    // ------------------------------------------------------------------ 光（クライアントへ送る）

    @Nullable
    public Entity beamTarget() {
        int id = entityData.get(BEAM_TARGET);
        return id < 0 ? null : level().getEntity(id);
    }

    public int beamKind() {
        return entityData.get(BEAM_KIND);
    }

    public int beamFlash() {
        return entityData.get(BEAM_FLASH);
    }

    @Nullable
    public Entity barrierTarget() {
        int id = entityData.get(BARRIER_TARGET);
        return id < 0 ? null : level().getEntity(id);
    }

    /** 張った障壁の残りの tick（0 は張っていない）。 */
    public int barrierLeft() {
        return entityData.get(BARRIER_LEFT);
    }

    private void beam(Entity target, int kind) {
        entityData.set(BEAM_TARGET, target.getId());
        entityData.set(BEAM_KIND, kind);
        entityData.set(BEAM_FLASH, FLASH);
    }

    /** 右腕の照射器のおおよその先（光の筋はここから出る）。 */
    public Vec3 emitter() {
        Vec3 fwd = Vec3.directionFromRotation(0, yBodyRot);
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        return position().add(0, 1.0, 0).add(fwd.scale(0.45)).add(right.scale(0.22));
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        AABB box = super.getBoundingBoxForCulling();
        Entity t = beamTarget();
        if (t != null && beamFlash() > 0) box = box.minmax(t.getBoundingBox());
        Entity b = barrierTarget();
        if (b != null && barrierLeft() > 0) box = box.minmax(b.getBoundingBox().inflate(0.6));
        return box;
    }

    // ------------------------------------------------------------------ 支える相手

    /** 同じ持ち主の護衛のアンドロイド（自分を除く。印刷が終わり、生きている）。持ち主がいなければ空。 */
    private List<RuinAndroid> allies(ServerLevel level, double range) {
        if (!isGuard() || owner() == null) return List.of();
        return level.getEntitiesOfClass(RuinAndroid.class, getBoundingBox().inflate(range),
                a -> a != this && a.isAlive() && a.isGuard() && owner().equals(a.owner()) && a.printed() && distanceToSqr(a) <= range * range);
    }

    /** 障壁を張れるプレイヤー: 持ち主と、持ち主と同じチームのプレイヤー（観戦者と創造モードは除く）。 */
    private List<Player> friends(ServerLevel level, double range) {
        if (!isGuard() || owner() == null) return List.of();
        Player master = level.getPlayerByUUID(owner());
        return level.getEntitiesOfClass(Player.class, getBoundingBox().inflate(range),
                p -> p.isAlive() && !p.isSpectator() && !p.isCreative() && distanceToSqr(p) <= range * range
                        && (p.getUUID().equals(owner()) || master != null && p.isAlliedTo(master)));
    }

    private static float healthFraction(LivingEntity e) {
        return e.getMaxHealth() <= 0 ? 1 : e.getHealth() / e.getMaxHealth();
    }

    private boolean recentlyHurt(LivingEntity e) {
        return e.getLastHurtByMob() != null && e.tickCount - e.getLastHurtByMobTimestamp() <= BARRIER_HURT_WINDOW
                || e.hurtTime > 0;
    }

    public float repairAmount() {
        return REPAIR_AMOUNT + weaponLevel();
    }

    // ------------------------------------------------------------------ 技（サーバー）

    /** 修理: 体力の割合がいちばん低い仲間を直す。直した量を返す（直さなければ 0）。 */
    public float repair(ServerLevel level) {
        if (!active()) return 0;
        RuinAndroid worst = null;
        for (RuinAndroid a : allies(level, REPAIR_RANGE)) {
            if (healthFraction(a) < REPAIR_BELOW && hasLineOfSight(a) && (worst == null || healthFraction(a) < healthFraction(worst))) {
                worst = a;
            }
        }
        if (worst == null || !spend(COST_REPAIR)) return 0;
        float before = worst.getHealth();
        worst.heal(repairAmount());
        float healed = worst.getHealth() - before;
        beam(worst, BEAM_REPAIR);
        if (state() == STATE_IDLE) setState(STATE_REPAIR);
        Vec3 c = worst.getBoundingBox().getCenter();
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, c.x, c.y, c.z, 6, 0.3, 0.4, 0.3, 0);
        sound("medic_repair", 0.8F, 1.0F + random.nextFloat() * 0.1F);
        return healed;
    }

    /** 障壁: 危ない仲間（アンドロイドかプレイヤー）に衝撃吸収を張る。張った相手を返す（張らなければ null）。 */
    @Nullable
    public LivingEntity barrier(ServerLevel level) {
        if (!active() || nextBarrier > 0 || barrierLeft() > 0) return null;
        LivingEntity worst = null;
        List<LivingEntity> candidates = new java.util.ArrayList<>(allies(level, BARRIER_RANGE));
        candidates.addAll(friends(level, BARRIER_RANGE));
        for (LivingEntity e : candidates) {
            if (healthFraction(e) >= BARRIER_BELOW || !recentlyHurt(e) || e.getAbsorptionAmount() > 0 || !hasLineOfSight(e)) continue;
            if (worst == null || healthFraction(e) < healthFraction(worst)) worst = e;
        }
        if (worst == null || !spend(COST_BARRIER)) return null;
        // 衝撃吸収 II は 8 の吸収（BARRIER_ABSORB）
        worst.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, BARRIER_TICKS, 1, false, true), this);
        entityData.set(BARRIER_TARGET, worst.getId());
        entityData.set(BARRIER_LEFT, BARRIER_TICKS);
        nextBarrier = BARRIER_COOLDOWN;
        beam(worst, BEAM_BARRIER);
        if (state() == STATE_IDLE || state() == STATE_REPAIR) setState(STATE_BARRIER);
        Vec3 c = worst.getBoundingBox().getCenter();
        level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 16, 0.5, 0.6, 0.5, 0.02);
        sound("medic_barrier", 1.0F, 1.0F);
        return worst;
    }

    /** 給電: 充電のいちばん少ない仲間へ分ける。分けた量を返す。 */
    public int feed(ServerLevel level) {
        if (!active() || chargeFraction() <= FEED_KEEP) return 0;
        RuinAndroid needy = null;
        for (RuinAndroid a : allies(level, FEED_RANGE)) {
            if (a.chargeFraction() < FEED_BELOW && hasLineOfSight(a) && (needy == null || a.chargeFraction() < needy.chargeFraction())) {
                needy = a;
            }
        }
        if (needy == null) return 0;
        int spare = charge() - (int) Math.ceil(maxCharge() * FEED_KEEP);
        int amount = Math.min(Math.min((int) (maxCharge() * FEED_SHARE), spare), needy.maxCharge() - needy.charge());
        if (amount <= 0) return 0;
        setCharge(charge() - amount);
        needy.setCharge(needy.charge() + amount);
        if (beamFlash() == 0) beam(needy, BEAM_FEED);
        sound("medic_feed", 0.4F, 1.2F);
        return amount;
    }

    /** 護身: 前の PROD_REACH 以内の相手を突いて押し返す。当たった数を返す。 */
    public int prod(ServerLevel level) {
        Vec3 fwd = Vec3.directionFromRotation(0, yBodyRot);
        int hits = 0;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(PROD_REACH), this::canHit)) {
            Vec3 to = e.position().subtract(position()).multiply(1, 0, 1);
            if (to.lengthSqr() > PROD_REACH * PROD_REACH + 1 || to.normalize().dot(fwd) < 0.35 || !hasLineOfSight(e)) continue;
            if (e.hurt(damageSources().mobAttack(this), PROD_DAMAGE)) {
                hits++;
                Vec3 push = to.lengthSqr() < 1e-4 ? fwd : to.normalize();
                e.setDeltaMovement(e.getDeltaMovement().add(push.x * 0.9, 0.3, push.z * 0.9));
                e.hurtMarked = true;
            }
            Vec3 c = e.getBoundingBox().getCenter();
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 8, 0.2, 0.3, 0.2, 0.2);
        }
        sound("medic_prod", 0.9F, 1.1F);
        return hits;
    }

    private void sound(String name, float volume, float pitch) {
        playSound(io.github.genichimaruo.singulo.registry.SinguloSounds.get("android." + name), volume, pitch);
    }

    // ------------------------------------------------------------------ 毎 tick

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) return;
        if (beamFlash() > 0) {
            entityData.set(BEAM_FLASH, beamFlash() - 1);
            if (beamFlash() == 0) {
                entityData.set(BEAM_TARGET, -1);
                entityData.set(BEAM_KIND, BEAM_NONE);
            }
        }
        int left = barrierLeft();
        if (left > 0) {
            Entity t = barrierTarget();
            // 障壁が割れた（吸収がなくなった）か、相手がいなくなったら消す
            if (left == 1 || !(t instanceof LivingEntity le) || !le.isAlive() || le.getAbsorptionAmount() <= 0) {
                entityData.set(BARRIER_LEFT, 0);
                entityData.set(BARRIER_TARGET, -1);
            } else {
                entityData.set(BARRIER_LEFT, left - 1);
            }
        }
        if (nextBarrier > 0) nextBarrier--;
        if (--nextRepair <= 0) {
            nextRepair = REPAIR_INTERVAL;
            repair(level);
        }
        if (nextBarrier <= 0 && tickCount % 5 == 0) barrier(level);
        if (--nextFeed <= 0) {
            nextFeed = FEED_INTERVAL;
            feed(level);
        }
        int s = state();
        if (s == STATE_REPAIR && stateTicks >= REPAIR_POSE || s == STATE_BARRIER && stateTicks >= BARRIER_POSE) setState(STATE_IDLE);
    }

    private final class CombatGoal extends Goal {
        private int nextProd;

        CombatGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        }

        @Override
        public boolean canUse() {
            LivingEntity t = getTarget();
            return active() && (combat(state()) || t != null && t.isAlive());
        }

        @Override
        public boolean canContinueToUse() {
            return canUse();
        }

        @Override
        public void stop() {
            if (active() && combat(state())) setState(STATE_IDLE);
            getNavigation().stop();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            if (!(level() instanceof ServerLevel level) || !active()) return;
            LivingEntity target = getTarget();
            boolean hasTarget = target != null && target.isAlive();
            if (state() == STATE_PROD) {
                getNavigation().stop();
                if (hasTarget) getLookControl().setLookAt(target, 60, 60);
                if (stateTicks == PROD_HIT) prod(level);
                if (stateTicks >= PROD) {
                    setState(STATE_IDLE);
                    nextProd = 30;
                }
                return;
            }
            if (!hasTarget) return;
            getLookControl().setLookAt(target, 30, 30);
            nextProd -= rapidCooldown() ? 2 : 1;
            double dist = distanceTo(target);
            if (dist <= PROD_REACH && nextProd <= 0 && hasLineOfSight(target) && spend(COST_PROD)) {
                getNavigation().stop();
                setState(STATE_PROD);
                return;
            }
            // 支える相手がいれば、敵から離れて仲間のそばにいる。いなければ、近づいて突く
            boolean support = isGuard() && owner() != null && !allies(level, REPAIR_RANGE + 4).isEmpty();
            if (support && dist < 5) {
                if (stateTicks % 10 == 0 || getNavigation().isDone()) {
                    Vec3 away = position().subtract(target.position()).multiply(1, 0, 1);
                    away = away.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, yBodyRot + 180) : away.normalize();
                    getNavigation().moveTo(getX() + away.x * 4, getY(), getZ() + away.z * 4, 1.1);
                }
            } else if (!support || dist > 9) {
                if (stateTicks % 8 == 0 || getNavigation().isDone()) getNavigation().moveTo(target, 1.0);
            } else {
                getNavigation().stop();
            }
        }
    }

    /** 障壁の仕草の強さ（0〜1。描画用）。 */
    public float barrierPose(float partialTick) {
        return state() == STATE_BARRIER ? Mth.clamp(stateTime(partialTick) / 6F, 0, 1) : 0;
    }

    /** テスト用: 技の待ち時間をなくす。 */
    public void readyAllForTest() {
        nextBarrier = 0;
        nextRepair = 1;
        nextFeed = 1;
    }
}
