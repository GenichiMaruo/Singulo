package io.github.genichimaruo.singulo.android;

import java.util.EnumSet;
import java.util.List;
import org.jspecify.annotations.Nullable;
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
 * <p>背中に救護の背嚢（バックパックを兼ね、修理の小型ドローン2機の巣）を背負い、右手に癒しの立方体（淡い黄緑に光る半透明の
 * 立方体の中で、緑の立体の十字が回る）を着ける。戦うのは苦手で、仲間を支える。支える相手は同じ持ち主の護衛のアンドロイド
 * （障壁だけは、持ち主と同じチームのプレイヤーも）。持ち主のいない個体は支えない。
 *
 * <ul>
 * <li>修理ドローン: {@link #DRONE_CHECK} tick ごとに、巣にいるドローンを、{@link #DRONE_RANGE} ブロック以内の見えている仲間のうち
 *     体力の割合がいちばん低い（{@link #REPAIR_BELOW} 未満で、ほかのドローンが向かっていない）1体へ飛ばす。ドローンは相手の頭の上を
 *     回りながら {@link #DRONE_WORK} tick とどまり、{@link #DRONE_PULSE} tick ごとに {@link #REPAIR_AMOUNT}（武器の改造1回ごとに +1）直して
 *     （1回 {@link #COST_REPAIR}）、巣へ戻る。相手が直りきった・倒れた・{@link #DRONE_LEASH} より離れたら早めに戻る。</li>
 * <li>鼓舞: 戦っている（狙う相手のいる）仲間が {@link #RALLY_RANGE} ブロック以内に見えていれば、まとめて {@link #RALLY_TICKS} tick の
 *     力・耐性・移動速度上昇（いずれも I）を与える。力はアンドロイドの攻撃を {@link #RALLY_ATTACK} 上げる（{@link AndroidWeaponModules}）。
 *     {@link #RALLY_COOLDOWN} tick に1回。1回 {@link #COST_RALLY}。</li>
 * <li>障壁: 体力が {@link #BARRIER_BELOW} 未満で、直前（{@link #BARRIER_HURT_WINDOW} tick）に攻撃を受けた仲間か持ち主たちへ、
 *     衝撃吸収（{@link #BARRIER_ABSORB} 相当）の光の殻を {@link #BARRIER_TICKS} tick 張る。{@link #BARRIER_COOLDOWN} tick に1回、
 *     同時に1体だけ。すでに吸収のある相手には張らない。1回 {@link #COST_BARRIER}。</li>
 * <li>護身: 近づいた敵を立方体の電撃で突いて押し返す（{@link #PROD_DAMAGE}）。ふだんは敵から離れ、仲間の後ろにいる。</li>
 * </ul>
 * ドローンは保存しない（読み込み直すと巣に戻っている）。
 */
public class MedicAndroid extends RuinAndroid {
    public static final int ACCENT = 0x7CFFC0;

    public static final int STATE_PROD = 120;
    /** ドローンを送り出す仕草。 */
    public static final int STATE_REPAIR = 121;
    public static final int STATE_BARRIER = 122;
    public static final int STATE_RALLY = 123;

    /** 突き・送り出し・障壁・鼓舞の仕草の長さ（PROD_HIT tick 目に当てる）。 */
    public static final int PROD = 12, PROD_HIT = 4, REPAIR_POSE = 14, BARRIER_POSE = 18, RALLY_POSE = 18;
    /** 光の筋が残る tick。 */
    public static final int FLASH = 8;

    public static final double DRONE_RANGE = 10, DRONE_LEASH = 16, BARRIER_RANGE = 10, RALLY_RANGE = 8, PROD_REACH = 2.4;
    public static final float REPAIR_AMOUNT = 3, REPAIR_BELOW = 0.9F;
    public static final float BARRIER_BELOW = 0.5F, BARRIER_ABSORB = 8;
    public static final int BARRIER_TICKS = 200, BARRIER_HURT_WINDOW = 60, BARRIER_COOLDOWN = 300;
    /** ドローン: 数、送り出しの見直し、相手のそばにいる長さ、直す間隔（最初の1回は FIRST_PULSE）、飛ぶ速さ（ブロック/tick）と飛ぶ時間。 */
    public static final int DRONES = 2, DRONE_CHECK = 20, DRONE_WORK = 60, DRONE_PULSE = 20, DRONE_FIRST_PULSE = 10;
    public static final double DRONE_SPEED = 0.45;
    public static final int DRONE_MIN_FLIGHT = 6, DRONE_MAX_FLIGHT = 30;
    /** ドローンの段階。 */
    public static final int DRONE_DOCKED = 0, DRONE_OUT = 1, DRONE_WORKING = 2, DRONE_BACK = 3;
    public static final int RALLY_TICKS = 200, RALLY_COOLDOWN = 400;
    /** 鼓舞（力の効果）で上がるアンドロイドの攻撃の割合（力のレベルごと）。 */
    public static final float RALLY_ATTACK = 0.2F;
    static final float PROD_DAMAGE = 4;

    static final int COST_REPAIR = 30, COST_BARRIER = 150, COST_PROD = 40, COST_RALLY = 120;

    /** 光の筋の種類（描画で色と形を変える）。 */
    public static final int BEAM_NONE = 0, BEAM_BARRIER = 3;

    private static final EntityDataAccessor<Integer> BEAM_TARGET = SynchedEntityData.defineId(MedicAndroid.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> BEAM_KIND = SynchedEntityData.defineId(MedicAndroid.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> BEAM_FLASH = SynchedEntityData.defineId(MedicAndroid.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> BARRIER_TARGET = SynchedEntityData.defineId(MedicAndroid.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> BARRIER_LEFT = SynchedEntityData.defineId(MedicAndroid.class, EntityDataSerializers.INT);
    /** 鼓舞した時刻（ワールドの時刻。描画の波紋用。まだなら −1）。 */
    private static final EntityDataAccessor<Long> RALLY_AT = SynchedEntityData.defineId(MedicAndroid.class, EntityDataSerializers.LONG);
    /** ドローンごとの相手（実体の番号、−1 はなし）、段階と飛ぶ時間（段階 | 時間 << 4）、段階の始まりの時刻。 */
    private static final EntityDataAccessor<Integer> DRONE_TARGET_0 = SynchedEntityData.defineId(MedicAndroid.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DRONE_PHASE_0 = SynchedEntityData.defineId(MedicAndroid.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> DRONE_START_0 = SynchedEntityData.defineId(MedicAndroid.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> DRONE_TARGET_1 = SynchedEntityData.defineId(MedicAndroid.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DRONE_PHASE_1 = SynchedEntityData.defineId(MedicAndroid.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> DRONE_START_1 = SynchedEntityData.defineId(MedicAndroid.class, EntityDataSerializers.LONG);

    private int nextDrone = DRONE_CHECK, nextBarrier, nextRally;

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
        builder.define(RALLY_AT, -1L);
        builder.define(DRONE_TARGET_0, -1);
        builder.define(DRONE_PHASE_0, DRONE_DOCKED);
        builder.define(DRONE_START_0, 0L);
        builder.define(DRONE_TARGET_1, -1);
        builder.define(DRONE_PHASE_1, DRONE_DOCKED);
        builder.define(DRONE_START_1, 0L);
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
        return beamKind() != BEAM_NONE || barrierLeft() > 0 || dronesOut() > 0 ? BARRIER_RANGE + 1 : 0;
    }

    // ------------------------------------------------------------------ 光とドローン（クライアントへ送る）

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

    /** 鼓舞した時刻（ワールドの時刻。まだなら −1）。 */
    public long rallyAt() {
        return entityData.get(RALLY_AT);
    }

    private EntityDataAccessor<Integer> droneTargetKey(int i) {
        return i == 0 ? DRONE_TARGET_0 : DRONE_TARGET_1;
    }

    private EntityDataAccessor<Integer> dronePhaseKey(int i) {
        return i == 0 ? DRONE_PHASE_0 : DRONE_PHASE_1;
    }

    private EntityDataAccessor<Long> droneStartKey(int i) {
        return i == 0 ? DRONE_START_0 : DRONE_START_1;
    }

    /** ドローンの相手（巣にいれば null）。 */
    @Nullable
    public Entity droneTarget(int i) {
        int id = entityData.get(droneTargetKey(i));
        return id < 0 ? null : level().getEntity(id);
    }

    /** ドローンの段階（{@link #DRONE_DOCKED} など）。 */
    public int dronePhase(int i) {
        return entityData.get(dronePhaseKey(i)) & 0xF;
    }

    /** 今の段階で飛ぶ時間（tick。行き・帰りのとき）。 */
    public int droneFlight(int i) {
        return entityData.get(dronePhaseKey(i)) >> 4;
    }

    /** 今の段階の始まりの時刻（ワールドの時刻）。 */
    public long droneStart(int i) {
        return entityData.get(droneStartKey(i));
    }

    /** 巣から出ているドローンの数。 */
    public int dronesOut() {
        int n = 0;
        for (int i = 0; i < DRONES; i++) if (dronePhase(i) != DRONE_DOCKED) n++;
        return n;
    }

    private void setDrone(int i, int phase, int flight, @Nullable Entity target) {
        entityData.set(dronePhaseKey(i), phase | flight << 4);
        entityData.set(droneStartKey(i), level().getGameTime());
        if (target != null || phase == DRONE_DOCKED) entityData.set(droneTargetKey(i), target == null ? -1 : target.getId());
    }

    private void beam(Entity target, int kind) {
        entityData.set(BEAM_TARGET, target.getId());
        entityData.set(BEAM_KIND, kind);
        entityData.set(BEAM_FLASH, FLASH);
    }

    /** 右手の癒しの立方体のおおよその位置。装備の描画位置を取得できないときだけ使う。 */
    public Vec3 emitter() {
        Vec3 fwd = Vec3.directionFromRotation(0, yBodyRot);
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        return position().add(0, 1.0, 0).add(fwd.scale(0.45)).add(right.scale(0.22));
    }

    /** ドローンの巣（背嚢の左右）。side は 0 か 1。 */
    public Vec3 dock(int side, float partialTick) {
        float yaw = Mth.rotLerp(partialTick, yBodyRotO, yBodyRot);
        Vec3 fwd = Vec3.directionFromRotation(0, yaw);
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        return getPosition(partialTick).add(0, 1.32 * getScale(), 0).add(fwd.scale(-0.26 * getScale()))
                .add(right.scale((side == 0 ? -0.2 : 0.2) * getScale()));
    }

    /** ドローンが相手のそばで回る位置（相手の頭の上）。 */
    public static Vec3 hover(Entity target, int side, float time, float partialTick) {
        return hover(target, side, (double) time, partialTick);
    }

    /** 長く稼働したワールドでも時刻の小数部とドローンの公転半径を保つ。 */
    public static Vec3 hover(Entity target, int side, double time, float partialTick) {
        double a = time * 0.12 + side * Math.PI;
        double r = Math.max(0.45, target.getBbWidth() * 0.8);
        return target.getPosition(partialTick).add(Math.cos(a) * r, target.getBbHeight() + 0.35 + 0.08 * Math.sin(time * 0.2 + side), Math.sin(a) * r);
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        AABB box = super.getBoundingBoxForCulling();
        Entity t = beamTarget();
        if (t != null && beamFlash() > 0) box = box.minmax(t.getBoundingBox());
        Entity b = barrierTarget();
        if (b != null && barrierLeft() > 0) box = box.minmax(b.getBoundingBox().inflate(0.6));
        for (int i = 0; i < DRONES; i++) {
            Entity d = droneTarget(i);
            if (d != null && dronePhase(i) != DRONE_DOCKED) box = box.minmax(d.getBoundingBox().inflate(1));
        }
        if (level().getGameTime() - rallyAt() < 30) box = box.inflate(RALLY_RANGE);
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

    private static int flightTicks(double distance) {
        return Mth.clamp((int) Math.ceil(distance / DRONE_SPEED), DRONE_MIN_FLIGHT, DRONE_MAX_FLIGHT);
    }

    // ------------------------------------------------------------------ 技（サーバー）

    /**
     * 修理ドローンを送り出す: 巣にいるドローンを、体力の割合の低い順に、まだドローンの向かっていない仲間へ1機ずつ。
     * 送り出した数を返す（電力は直すときに使う）。
     */
    public int launchDrones(ServerLevel level) {
        if (!active()) return 0;
        List<RuinAndroid> needy = new java.util.ArrayList<>();
        for (RuinAndroid a : allies(level, DRONE_RANGE)) {
            if (healthFraction(a) < REPAIR_BELOW && hasLineOfSight(a)) needy.add(a);
        }
        needy.sort(java.util.Comparator.comparingDouble(MedicAndroid::healthFraction));
        int launched = 0;
        for (RuinAndroid a : needy) {
            boolean taken = false;
            for (int i = 0; i < DRONES; i++) {
                if (dronePhase(i) != DRONE_DOCKED && entityData.get(droneTargetKey(i)) == a.getId()) taken = true;
            }
            if (taken) continue;
            int free = -1;
            for (int i = 0; i < DRONES && free < 0; i++) {
                if (dronePhase(i) == DRONE_DOCKED) free = i;
            }
            if (free < 0) break;
            setDrone(free, DRONE_OUT, flightTicks(Math.sqrt(distanceToSqr(a))), a);
            launched++;
        }
        if (launched > 0) {
            if (state() == STATE_IDLE) setState(STATE_REPAIR);
            sound("medic_drone", 0.6F, 1.2F + random.nextFloat() * 0.1F);
        }
        return launched;
    }

    /** ドローンを1 tick 進める（行き → そばで直す → 帰り → 巣）。直した量を返す。 */
    private float tickDrone(ServerLevel level, int i) {
        int phase = dronePhase(i);
        if (phase == DRONE_DOCKED) return 0;
        long elapsed = level.getGameTime() - droneStart(i);
        Entity e = droneTarget(i);
        LivingEntity target = e instanceof LivingEntity le && le.isAlive() && distanceToSqr(le) <= DRONE_LEASH * DRONE_LEASH ? le : null;
        if (phase == DRONE_BACK) {
            if (elapsed >= droneFlight(i)) setDrone(i, DRONE_DOCKED, 0, null);
            return 0;
        }
        if (target == null) {
            setDrone(i, DRONE_BACK, flightTicks(e == null ? 4 : Math.sqrt(distanceToSqr(e))), null);
            return 0;
        }
        if (phase == DRONE_OUT) {
            if (elapsed >= droneFlight(i)) setDrone(i, DRONE_WORKING, 0, null);
            return 0;
        }
        // そばで直す
        float healed = 0;
        if (elapsed >= DRONE_FIRST_PULSE && (elapsed - DRONE_FIRST_PULSE) % DRONE_PULSE == 0) {
            if (target.getHealth() < target.getMaxHealth() && spend(COST_REPAIR)) {
                float before = target.getHealth();
                target.heal(repairAmount());
                healed = target.getHealth() - before;
                Vec3 c = target.getBoundingBox().getCenter();
                level.sendParticles(ParticleTypes.HAPPY_VILLAGER, c.x, c.y, c.z, 5, 0.3, 0.4, 0.3, 0);
                level.playSound(null, target.getX(), target.getY(), target.getZ(),
                        io.github.genichimaruo.singulo.registry.SinguloSounds.get("android.medic_repair"), getSoundSource(),
                        0.5F, 1.2F + random.nextFloat() * 0.2F);
            }
        }
        if (elapsed >= DRONE_WORK || target.getHealth() >= target.getMaxHealth()) {
            setDrone(i, DRONE_BACK, flightTicks(Math.sqrt(distanceToSqr(target))), null);
        }
        return healed;
    }

    /** 鼓舞: 戦っている仲間に、力・耐性・移動速度上昇を与える。与えた数を返す。 */
    public int rally(ServerLevel level) {
        if (!active() || nextRally > 0) return 0;
        List<RuinAndroid> fighting = new java.util.ArrayList<>();
        for (RuinAndroid a : allies(level, RALLY_RANGE)) {
            LivingEntity t = a.getTarget();
            if (t != null && t.isAlive() && hasLineOfSight(a)) fighting.add(a);
        }
        if (fighting.isEmpty() || !spend(COST_RALLY)) return 0;
        for (RuinAndroid a : fighting) {
            a.addEffect(new MobEffectInstance(MobEffects.STRENGTH, RALLY_TICKS, 0, false, true), this);
            a.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, RALLY_TICKS, 0, false, true), this);
            a.addEffect(new MobEffectInstance(MobEffects.SPEED, RALLY_TICKS, 0, false, true), this);
            Vec3 c = a.getBoundingBox().getCenter();
            level.sendParticles(ParticleTypes.WAX_ON, c.x, c.y + 0.3, c.z, 8, 0.3, 0.5, 0.3, 0.05);
        }
        nextRally = RALLY_COOLDOWN;
        entityData.set(RALLY_AT, level.getGameTime());
        if (state() == STATE_IDLE || state() == STATE_REPAIR) setState(STATE_RALLY);
        sound("medic_rally", 0.9F, 1.1F);
        return fighting.size();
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

    /** 護身: 前の PROD_REACH 以内の相手を突いて押し返す。当たった数を返す。 */
    public int prod(ServerLevel level) {
        Vec3 fwd = Vec3.directionFromRotation(0, yBodyRot);
        int hits = 0;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(PROD_REACH), this::canHit)) {
            Vec3 to = e.position().subtract(position()).multiply(1, 0, 1);
            if (to.lengthSqr() > PROD_REACH * PROD_REACH + 1 || to.normalize().dot(fwd) < 0.35 || !hasLineOfSight(e)) continue;
            if (e.hurtServer(level, damageSources().mobAttack(this), PROD_DAMAGE)) {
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
        if (nextRally > 0) nextRally--;
        for (int i = 0; i < DRONES; i++) tickDrone(level, i);
        if (--nextDrone <= 0) {
            nextDrone = DRONE_CHECK;
            launchDrones(level);
        }
        if (nextBarrier <= 0 && tickCount % 5 == 0) barrier(level);
        if (nextRally <= 0 && tickCount % 10 == 3) rally(level);
        int s = state();
        if (s == STATE_REPAIR && stateTicks >= REPAIR_POSE || s == STATE_BARRIER && stateTicks >= BARRIER_POSE
                || s == STATE_RALLY && stateTicks >= RALLY_POSE) {
            setState(STATE_IDLE);
        }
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
            boolean support = isGuard() && owner() != null && !allies(level, DRONE_RANGE + 2).isEmpty();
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

    /** テスト用: 技の待ち時間をなくす（ドローンの自動の送り出しは遅らせる）。 */
    public void readyAllForTest() {
        nextBarrier = 0;
        nextRally = 0;
        nextDrone = 1000;
    }
}
