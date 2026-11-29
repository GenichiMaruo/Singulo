package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloTags;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * 九尾（機体格納庫のボス。名前は仮）: 暴走したアンドロイドが、格納庫の機械から奪った9本の機械の尾と一体化したもの。
 * 床から1ブロック浮かび、尾の先の道具（刃・槍・砲）と狐火で戦う。
 * <ul>
 *   <li>段階1（体力100〜50%）: 尾9本。尾の薙ぎ（高い・低い）・尾の突進・尾の叩きつけと衝撃の輪・尾の槍（伸ばして貫く。壁に刺さると
 *       抜けるまで動けず、受けるダメージが増える）・三連の尾の槍・尾の砲（3連射・床を薙ぐ光線・曲射）・狐火・重力井戸</li>
 *   <li>段階2（50%〜）: よろめいて尾が1本ちぎれ、体力が減るほど尾が減る（8 → 5）。技の間が短くなる</li>
 *   <li>段階3: 体力が尽きると尾が落ちて面が割れる。その間は傷つかない。床に降りた素体は一対の鈴で重力場を操る。</li>
 * </ul>
 * 予告と斬撃の形（床の扇・線・円、斬撃の軌跡、衝撃の輪、光線）は描画側が技の様子（{@link #move}・{@link #moveTicks}・{@link #aim}・
 * {@link #origin}・{@link #floorY}）から描く。弾・狐火・曲射の砲弾は {@link NineTailsOrb}。ここでは当たりと音だけを扱う。
 */
public class NineTails extends RuinBoss {
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.INT);
    /** 残っている尾の数（9〜0）。 */
    private static final EntityDataAccessor<Integer> TAILS = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.INT);
    /** 今の技（{@link Move} の番号。−1 なら技を出していない）と、始めてからの tick。 */
    private static final EntityDataAccessor<Integer> MOVE = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MOVE_T = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<BlockPos> CAST_BLOCK = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.BLOCK_POS);
    /** 技の狙い（槍の行き先・突進の終わり・叩きつけの落ちる所など）と、技の始まり（槍の付け根・突進の始まり）。 */
    private static final EntityDataAccessor<Vector3f> AIM = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Vector3f> ORIGIN = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.VECTOR3);
    /** 技の床の高さ（予告を床に描く高さ）。 */
    private static final EntityDataAccessor<Float> FLOOR = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.FLOAT);
    /** 面が割れて尾が落ちる演出の残り tick。 */
    private static final EntityDataAccessor<Integer> UNMASK = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PURGE_TAILS = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> LODGED = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.BOOLEAN);
    /** 力場: 張ってからの tick（0 なら張っていない）・床の中心のブロック・壁に触れた光の残り tick と向き。 */
    private static final EntityDataAccessor<Integer> FIELD = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<BlockPos> FIELD_BASE = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Integer> FIELD_HIT = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> FIELD_HIT_YAW = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.FLOAT);

    public static final int TOOL_NONE = 0, TOOL_BLADE = 1, TOOL_LANCE = 2, TOOL_CANNON = 3;
    public static final int EMERGE_TICKS = 60, DEATH_TICKS = 60, UNMASK_TICKS = 40, STAGGER_TICKS = 36;
    public static final double HEALTH = 1000, HEALTH_NORMAL = 850;
    /** 素顔になってからの体力（全体の最大体力に対する割合）。 */
    public static final float UNMASKED_HEALTH = 0.25F;
    /** 浮かぶ高さ（床から）。 */
    public static final double HOVER = 1.0;
    /** 部屋の広さ（核から水平。円筒形のボス部屋の内側）。核がないとき（スポーンエッグ）は、現れた場所から。 */
    public static final double ROOM_RADIUS = 14;
    /** 力場（円筒）の半径と高さ（床から）、張り終えるまでの tick、妨害が届く広さ（力場の外へ）。 */
    public static final double FIELD_RADIUS = ROOM_RADIUS + 1, FIELD_HEIGHT = 22, JAM_REACH = 8;
    public static final int FIELD_RISE = 20;
    public static final float WIDTH = 0.9F, HEIGHT = 2.2F, UNMASKED_WIDTH = 0.6F, UNMASKED_HEIGHT = 1.8F;
    /** 壁に刺さった尾の槍が抜けるまでと、その間に受けるダメージの倍率。 */
    public static final int STUCK_TICKS = 70;
    public static final float STUCK_DAMAGE = 1.5F;
    // 技の時間（描画も同じ値で予告と斬撃を合わせる）
    public static final int SWEEP_HIT = 11, DASH_WINDUP = 13, DASH_TRAVEL = 6;
    public static final int SLAM_HIT = 13, SLAM_WAVE = 16, THRUST_WINDUP = 16, THRUST_LOCK = 6, THRUST_REACH = 13;
    public static final int TRIPLE_CYCLE = 10, TRIPLE_WINDUP = 6;
    public static final int BEAM_WINDUP = 15, BEAM_SWEEP = 22, BEAM_ARC = 120;
    /** 3連射の1発目と間、曲射を撃つ tick と砲弾が落ちるまで、狐火を灯す tick と飛び出すまで。 */
    public static final int SHOT_FIRST = 8, SHOT_GAP = 4, MORTAR_LAUNCH = 6, MORTAR_FALL = 22, FOXFIRE_LIGHT = 4, FOXFIRE_HOLD = 14;
    /** 弾の速さと、相手の動きを先読みする割合。 */
    public static final double SHOT_SPEED = 1.5, SHOT_LEAD = 0.7;
    public static final double SWEEP_RADIUS = 6, DASH_RADIUS = 1.8, SLAM_RADIUS = 2.4, BEAM_LENGTH = 18;
    /** 高い薙ぎが当たる高さ（床から。これより頭が上なら当たる）と、低い薙ぎ（足がこれより下なら当たる）。 */
    public static final double HIGH_SWEEP = 1.6, LOW_SWEEP = 0.6;
    public static final int GRAVITY_PULL_START = 8, GRAVITY_PULL_EVERY = 3, WELL_HIT = 22;
    public static final double WELL_RADIUS = 4.5, WELL_CORE = 1.35;
    public static final int GATE_FIRST = 13, GATE_SECOND = 26;
    public static final double GATE_LENGTH = 11, GATE_HALF_WIDTH = 0.65, GATE_OFFSET = 2.6;
    public static final int PEAL_FIRST = 13, PEAL_SECOND = 27;
    public static final double PEAL_INNER = 2.25, PEAL_OUTER = 5.5;
    public static final int SUSPEND_HIT = 18;
    public static final double SUSPEND_RADIUS = 3;
    private static final int[] TAIL_ORDER = {4, 0, 8, 2, 6, 1, 7, 3, 5};

    /** 技。開く道具・使う段階・使う距離・選ばれやすさ・長さ（tick）。 */
    public enum Move {
        SWEEP_HIGH(TOOL_BLADE, 1, 2, 0, 6.5, 3, 24),
        SWEEP_LOW(TOOL_BLADE, 1, 2, 0, 6.5, 3, 24),
        TAIL_DASH(TOOL_BLADE, 1, 2, 4, 16, 2, 30),
        TAIL_SLAM(TOOL_NONE, 1, 2, 0, 9, 2, 34),
        THRUST(TOOL_LANCE, 1, 2, 3, 14, 3, 38),
        TRIPLE_THRUST(TOOL_LANCE, 1, 2, 0, 8, 2, 36),
        TRIPLE_SHOT(TOOL_CANNON, 1, 2, 5, 32, 3, 32),
        BEAM(TOOL_CANNON, 1, 2, 4, 24, 2, 51),
        MORTAR(TOOL_CANNON, 1, 2, 6, 32, 2, 36),
        FOXFIRE(TOOL_NONE, 1, 2, 3, 32, 2, 36),
        // Retain the original wire IDs. Explicit requests for these moves use the bell equivalents.
        TWIN_DASH(TOOL_NONE, 3, 3, 3, 14, 0, 26),
        TWIN_SPIN(TOOL_NONE, 3, 3, 0, 4.5, 0, 30),
        TWIN_COMBO(TOOL_NONE, 3, 3, 0, 3.5, 0, 28),
        /** 段階2へ: よろめいて尾がちぎれ始める。 */
        STAGGER(TOOL_NONE, 2, 2, 0, 99, 0, STAGGER_TICKS),
        GRAVITY_WELL(TOOL_NONE, 1, 2, 2, 16, 4, 38),
        BELL_GATE(TOOL_NONE, 3, 3, 2, GATE_LENGTH, 3, 40),
        BELL_PEAL(TOOL_NONE, 3, 3, 0, PEAL_OUTER, 3, 40),
        BELL_SUSPEND(TOOL_NONE, 3, 3, 0, 16, 2, 36);

        public final int tool, minPhase, maxPhase, weight, length;
        public final double minDist, maxDist;

        Move(int tool, int minPhase, int maxPhase, double minDist, double maxDist, int weight, int length) {
            this.tool = tool;
            this.minPhase = minPhase;
            this.maxPhase = maxPhase;
            this.minDist = minDist;
            this.maxDist = maxDist;
            this.weight = weight;
            this.length = length;
        }
    }

    private int cooldown = 20;
    private Vec3 dashFrom = Vec3.ZERO, dashTo = Vec3.ZERO;
    private double floor;
    private final Set<UUID> hit = new HashSet<>();
    @Nullable
    private Move previousMove;
    /** 尾の槍が壁に刺さって動けない残り tick。 */
    private int stuck;
    private boolean lanceBlocked;
    @Nullable
    private Vec3 anchor;
    private final ArenaHold arena = new ArenaHold(this);
    /** 力場の中に挑戦者がいないのを確かめた回数（核のない九尾は、5回で力場を解く）。 */
    private int arenaEmpty;

    public NineTails(EntityType<? extends NineTails> type, Level level) {
        super(type, level, BossEvent.BossBarColor.BLUE);
        this.xpReward = 800;
        setNoGravity(true);
        if (!level.isClientSide) {
            setEffectiveHealth(health());
        }
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, HEALTH)
                .add(Attributes.ATTACK_DAMAGE, 10)
                .add(Attributes.ARMOR, 8)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FLYING_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 40)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.STEP_HEIGHT, 1.1);
    }

    /** 基本の体力（設定 nineTailsHealth。通常難易度は 850/1000 倍）。 */
    public static double health() {
        var spec = io.github.genichimaruo.singulo.generated.ServerConfig.SPEC;
        double base = spec.isLoaded() ? io.github.genichimaruo.singulo.generated.ServerConfig.NINE_TAILS_HEALTH.get() : HEALTH;
        return BossScaling.baseHealth(base * (BossScaling.hardMode() ? 1.0 : HEALTH_NORMAL / HEALTH));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(PHASE, 1);
        builder.define(TAILS, 9);
        builder.define(MOVE, -1);
        builder.define(MOVE_T, 0);
        builder.define(CAST_BLOCK, BlockPos.ZERO);
        builder.define(AIM, new Vector3f());
        builder.define(ORIGIN, new Vector3f());
        builder.define(FLOOR, 0F);
        builder.define(UNMASK, 0);
        builder.define(PURGE_TAILS, 0);
        builder.define(LODGED, false);
        builder.define(FIELD, 0);
        builder.define(FIELD_BASE, BlockPos.ZERO);
        builder.define(FIELD_HIT, 0);
        builder.define(FIELD_HIT_YAW, 0F);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (PHASE.equals(key)) {
            refreshDimensions();
        }
    }

    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        return phase() >= 3 ? EntityDimensions.scalable(UNMASKED_WIDTH, UNMASKED_HEIGHT).withEyeHeight(UNMASKED_HEIGHT * 0.9F)
                : EntityDimensions.scalable(WIDTH, HEIGHT).withEyeHeight(HEIGHT * 0.88F);
    }

    @Override
    public int emergeDuration() {
        return EMERGE_TICKS;
    }

    @Override
    public int deathDuration() {
        return DEATH_TICKS;
    }

    @Override
    public double spawnHeight() {
        return HOVER;
    }

    @Override
    public int arenaRadius() {
        return (int) ROOM_RADIUS + 2;
    }

    @Override
    protected BossEvent.BossBarColor awakenedColor() {
        return BossEvent.BossBarColor.PURPLE;
    }

    @Override
    protected void registerGoals() {
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, false));
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        AABB bounds = getBoundingBox().inflate(BEAM_LENGTH);
        if (fieldTicks() > 0) {
            Vec3 b = fieldBase();
            bounds = bounds.minmax(new AABB(b.x - FIELD_RADIUS, b.y - 1, b.z - FIELD_RADIUS, b.x + FIELD_RADIUS, b.y + FIELD_HEIGHT, b.z + FIELD_RADIUS));
        }
        if (move() == Move.GRAVITY_WELL || move() == Move.BELL_SUSPEND) {
            Vec3 mark = aim();
            return bounds.minmax(new AABB(mark, mark).inflate(WELL_RADIUS, 3, WELL_RADIUS));
        }
        return bounds;
    }

    // ------------------------------------------------------------------ 様子（描画にも使う）

    /** 1 尾9本、2 尾がちぎれていく、3 素顔。 */
    public int phase() {
        return entityData.get(PHASE);
    }

    /** 残っている尾の数。 */
    public int tails() {
        return entityData.get(TAILS);
    }

    @Nullable
    public Move move() {
        int m = entityData.get(MOVE);
        return m < 0 || m >= Move.values().length ? null : Move.values()[m];
    }

    public int moveTicks() {
        return entityData.get(MOVE_T);
    }

    public Vec3 aim() {
        Vector3f v = entityData.get(AIM);
        return Vec3.atLowerCornerOf(entityData.get(CAST_BLOCK)).add(v.x, v.y, v.z);
    }

    /** 技の始まり（槍の付け根・突進の始まり）。 */
    public Vec3 origin() {
        Vector3f v = entityData.get(ORIGIN);
        return Vec3.atLowerCornerOf(entityData.get(CAST_BLOCK)).add(v.x, v.y, v.z);
    }

    /** 技の床の高さ。 */
    public double floorY() {
        return entityData.get(FLOOR);
    }

    public int unmaskTicks() {
        return entityData.get(UNMASK);
    }

    /** Number of tails actually detached at the start of this purge. */
    public int purgeTails() {
        return entityData.get(PURGE_TAILS);
    }

    public static int tailSlot(int survivingRank) {
        return TAIL_ORDER[survivingRank];
    }

    public boolean stuck() {
        return entityData.get(LODGED);
    }

    /** 力場を張ってからの tick（0 なら張っていない。描画で立ち上がりに使う）。 */
    public int fieldTicks() {
        return entityData.get(FIELD);
    }

    /** 力場の床の中心。 */
    public Vec3 fieldBase() {
        return Vec3.atBottomCenterOf(entityData.get(FIELD_BASE));
    }

    /** 壁に触れた光の残り tick（10 から減る）と、その向き（{@link #direction} の度）。 */
    public int fieldHit() {
        return entityData.get(FIELD_HIT);
    }

    public float fieldHitYaw() {
        return entityData.get(FIELD_HIT_YAW);
    }

    /** 部屋の中心（核の上。核がなければ現れた場所）。 */
    public Vec3 center() {
        if (home != null) {
            return Vec3.atBottomCenterOf(home.above());
        }
        if (anchor == null) {
            anchor = position();
        }
        return anchor;
    }

    // ------------------------------------------------------------------ 出現

    @Override
    protected void onEmergeTick(ServerLevel level, int t) {
        if (t == 1) {
            playSound(SoundEvents.BEACON_ACTIVATE, 3.0F, 0.8F);
        }
        if (t % 4 == 0) {
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 0.2, getZ(), 2, 0.4, 0.1, 0.4, 0.01);
        }
        if (t == EMERGE_TICKS - 12) {
            playSound(SoundEvents.FOX_SCREECH, 3.0F, 0.6F);
        }
    }

    @Override
    protected void onEmerged(ServerLevel level) {
        playSound(SoundEvents.EVOKER_PREPARE_SUMMON, 2.5F, 1.3F);
        level.sendParticles(ParticleTypes.FLASH, getX(), getY() + 1.5, getZ(), 1, 0, 0, 0, 0);
    }

    // ------------------------------------------------------------------ 戦う

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (isDeadOrDying() || emergeTicks() > 0) {
            return;
        }
        ServerLevel level = (ServerLevel) level();
        tickArena(level);
        if (unmaskTicks() > 0) {
            tickUnmask(level);
            return;
        }
        if (phase() == 1 && getHealth() <= getMaxHealth() * enrageFraction() && move() != Move.STAGGER) {
            entityData.set(PHASE, 2);
            startMove(Move.STAGGER, null);
        }
        if (phase() == 2) {
            updateTails(level);
        }
        Move m = move();
        if (m != null) {
            int t = moveTicks() + 1;
            entityData.set(MOVE_T, t);
            if (phase() < 3 && m != Move.TAIL_DASH) {
                hover(Vec3.ZERO);
            }
            tickMove(level, m, t);
            if (t >= moveLength(m)) {
                endMove();
            }
            return;
        }
        LivingEntity target = getTarget();
        if (target == null || !target.isAlive() || !inRoom(target.position())) {
            if (phase() < 3) {
                hover(Vec3.ZERO);
            } else {
                getNavigation().stop();
            }
            return;
        }
        double dist = horizontal(target.position());
        approach(target, dist);
        if (--cooldown <= 0 && (phase() < 3 || onGround())) {
            Move next = choose(dist);
            if (next != null) {
                startMove(next, target);
            }
        }
    }

    /** 浮いている間: 床から {@link #HOVER} の高さを保ち、want の速さへなめらかに寄せる。 */
    private void hover(Vec3 want) {
        double ground = groundBelow(position());
        double bob = Math.sin(tickCount * 0.07) * 0.08;
        double dy = (ground + HOVER + bob) - getY();
        Vec3 v = getDeltaMovement();
        setDeltaMovement(new Vec3(Mth.lerp(0.25, v.x, want.x), Mth.clamp(dy * 0.3, -0.3, 0.3), Mth.lerp(0.25, v.z, want.z)));
    }

    /** 間合いへ漂う（離れすぎたら寄り、近すぎたら離れ、ちょうどよければ相手のまわりをゆっくり回る）。素顔になったら走る。 */
    private void approach(LivingEntity target, double dist) {
        getLookControl().setLookAt(target, 30, 30);
        faceTo(target.position());
        if (phase() >= 3) {
            if (dist > 2.5) {
                getNavigation().moveTo(target, 1.8);
            } else {
                getNavigation().stop();
            }
            return;
        }
        double want = 5;
        Vec3 rel = target.position().subtract(position()).multiply(1, 0, 1);
        double speed = phase() == 2 ? 0.27 : 0.21;
        Vec3 v;
        if (dist > want + 2) {
            v = rel.normalize().scale(speed);
        } else if (dist < want - 2) {
            v = rel.normalize().scale(-speed * 0.7);
        } else {
            v = new Vec3(-rel.z, 0, rel.x).normalize().scale(speed * 0.5 * (tickCount / 120 % 2 == 0 ? 1 : -1));
        }
        if (!inRoom(position().add(v.scale(4)))) {
            v = center().subtract(position()).multiply(1, 0, 1).normalize().scale(speed);
        }
        hover(v);
    }

    @Nullable
    private Move choose(double dist) {
        List<Move> pool = new ArrayList<>();
        for (Move m : Move.values()) {
            if (m.weight <= 0 || phase() < m.minPhase || phase() > m.maxPhase || dist < m.minDist || dist > m.maxDist) {
                continue;
            }
            for (int i = 0; i < m.weight; i++) {
                pool.add(m);
            }
        }
        if (pool.isEmpty()) {
            return null;
        }
        if (previousMove != null && pool.size() > previousMove.weight) {
            pool.removeIf(m -> m == previousMove);
        }
        return pool.get(random.nextInt(pool.size()));
    }

    /** 技を始める（狙いを決め、技ごとの音を出す）。 */
    public void startMove(Move m, @Nullable LivingEntity target) {
        m = switch (m) {
            case TWIN_DASH -> Move.BELL_GATE;
            case TWIN_SPIN -> Move.BELL_PEAL;
            case TWIN_COMBO -> Move.BELL_SUSPEND;
            default -> m;
        };
        entityData.set(MOVE, m.ordinal());
        entityData.set(MOVE_T, 0);
        entityData.set(CAST_BLOCK, blockPosition());
        hit.clear();
        stuck = 0;
        entityData.set(LODGED, false);
        previousMove = m;
        floor = phase() >= 3 ? getY() : groundBelow(position());
        entityData.set(FLOOR, (float) floor);
        Vec3 at = target != null ? target.position() : position().add(facing().scale(4));
        setAim(at);
        setOrigin(position());
        if (target != null) {
            faceTo(at);
        }
        switch (m) {
            case STAGGER -> {
                playSound(SoundEvents.FOX_HURT, 3.0F, 0.5F);
                playSound(SoundEvents.ANVIL_LAND, 2.0F, 0.6F);
            }
            case SWEEP_HIGH, SWEEP_LOW, TAIL_SLAM -> playSound(SoundEvents.ARMOR_EQUIP_NETHERITE.value(), 2.0F, 0.6F);
            case TAIL_DASH -> {
                dash(at, 13);
                playSound(SoundEvents.FIRECHARGE_USE, 1.8F, 0.8F);
            }
            case THRUST -> {
                lance(at, THRUST_REACH);
                playSound(SoundEvents.TRIDENT_RIPTIDE_1.value(), 2.0F, 0.7F);
            }
            case TRIPLE_THRUST -> playSound(SoundEvents.TRIDENT_THROW.value(), 2.0F, 0.9F);
            case TRIPLE_SHOT -> {
                setAim(at.add(0, target == null ? 1 : target.getBbHeight() * 0.5, 0));
                playSound(SoundEvents.BLAZE_AMBIENT, 1.8F, 1.6F);
            }
            case MORTAR -> playSound(SoundEvents.BLAZE_AMBIENT, 1.8F, 1.6F);
            case BEAM -> playSound(SoundEvents.BEACON_POWER_SELECT, 2.5F, 0.7F);
            case FOXFIRE -> playSound(SoundEvents.SOUL_ESCAPE.value(), 3.0F, 0.8F);
            case GRAVITY_WELL, BELL_GATE, BELL_PEAL, BELL_SUSPEND -> {
                lockField(m, at);
                if (m == Move.GRAVITY_WELL) {
                    playSound(SoundEvents.BEACON_AMBIENT, 1.6F, 0.55F);
                } else {
                    playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.8F, m == Move.BELL_SUSPEND ? 1.6F : 0.8F);
                }
            }
        }
    }

    private void endMove() {
        entityData.set(MOVE, -1);
        entityData.set(MOVE_T, 0);
        stuck = 0;
        entityData.set(LODGED, false);
        int base = phase() >= 3 ? 6 : phase() == 2 ? 10 : 15;
        cooldown = pace(base + random.nextInt(8));
    }

    private int moveLength(Move m) {
        return m == Move.THRUST && stuck > 0 ? THRUST_WINDUP + 6 + STUCK_TICKS : m.length;
    }

    private void tickMove(ServerLevel level, Move m, int t) {
        switch (m) {
            case STAGGER -> tickStagger(level, t);
            case SWEEP_HIGH -> tickSweep(level, t, true);
            case SWEEP_LOW -> tickSweep(level, t, false);
            case TAIL_DASH -> tickDash(t);
            case TAIL_SLAM -> tickSlam(level, t);
            case THRUST -> tickThrust(level, t);
            case TRIPLE_THRUST -> tickTripleThrust(level, t);
            case TRIPLE_SHOT -> tickTripleShot(level, t);
            case BEAM -> tickBeam(level, t);
            case MORTAR -> tickMortar(level, t);
            case FOXFIRE -> tickFoxfire(level, t);
            case GRAVITY_WELL -> tickGravityWell(t);
            case BELL_GATE -> tickBellGate(t);
            case BELL_PEAL -> tickBellPeal(t);
            case BELL_SUSPEND -> tickBellSuspend(t);
        }
    }

    // ------------------------------------------------------------------ 力場と妨害

    /**
     * 戦いの間の力場と妨害。出現の演出のあと、部屋に挑戦者が入ったら張る（中の人は倒すまで出られず、外からは入れない）。
     * 張っている間は、力場とそのまわりの護衛のアンドロイドを止める。
     */
    private void tickArena(ServerLevel level) {
        if (!arena.up()) {
            Vec3 c = center();
            Vec3 base = new Vec3(c.x, groundBelow(c), c.z);
            boolean someone = !level.getEntitiesOfClass(Player.class, new AABB(base, base).inflate(FIELD_RADIUS, FIELD_HEIGHT, FIELD_RADIUS),
                    p -> challenger(p) && p.position().subtract(base).horizontalDistance() < FIELD_RADIUS - 1.5
                            && p.getY() >= base.y - 1 && p.getY() < base.y + FIELD_HEIGHT).isEmpty();
            if (!someone) {
                return;
            }
            raiseArena(level, base);
        }
        arena.hold(level);
        if (fieldTicks() < FIELD_RISE + 2) {
            entityData.set(FIELD, fieldTicks() + 1);
        }
        if (arena.bumpTicks() != fieldHit()) {
            entityData.set(FIELD_HIT, arena.bumpTicks());
            entityData.set(FIELD_HIT_YAW, arena.bumpYaw());
        }
        if (tickCount % 20 == 0) {
            AndroidJam.jamAll(level, this, jamBox());
            if (home == null) {
                // 核のない九尾（スポーンエッグ）: 中の挑戦者が全員いなくなったら、力場を解く（核のある九尾は核へ戻る）
                arenaEmpty = arena.insiders(level).isEmpty() ? arenaEmpty + 1 : 0;
                if (arenaEmpty >= 5) {
                    lowerArena(true);
                }
            }
        }
    }

    private void raiseArena(ServerLevel level, Vec3 base) {
        arena.raise(level, base, FIELD_RADIUS, FIELD_HEIGHT);
        arenaEmpty = 0;
        entityData.set(FIELD_BASE, BlockPos.containing(base));
        entityData.set(FIELD, 1);
        level.playSound(null, BlockPos.containing(base), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 3.0F, 0.6F);
        level.playSound(null, BlockPos.containing(base), SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.HOSTILE, 2.0F, 0.7F);
        AndroidJam.jamAll(level, this, jamBox());
    }

    /** 力場を解き、止めたアンドロイドを動かす（倒されたとき・戻るとき・挑戦者がいなくなったとき）。 */
    private void lowerArena(boolean announce) {
        if (!arena.up() && fieldTicks() == 0) {
            return;
        }
        AABB box = jamBox();
        Vec3 at = arena.base();
        arena.lower();
        arenaEmpty = 0;
        entityData.set(FIELD, 0);
        entityData.set(FIELD_HIT, 0);
        if (level() instanceof ServerLevel level) {
            AndroidJam.release(level, getUUID(), box);
            if (announce) {
                level.playSound(null, BlockPos.containing(at), SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 3.0F, 0.7F);
            }
        }
    }

    /** 妨害が届く広さ（力場とそのまわり）。 */
    private AABB jamBox() {
        Vec3 b = arena.up() ? arena.base() : center();
        double r = FIELD_RADIUS + JAM_REACH;
        return new AABB(b.x - r, b.y - JAM_REACH, b.z - r, b.x + r, b.y + FIELD_HEIGHT + JAM_REACH, b.z + r);
    }

    /** 力場を張っている間、戦いを続けるかに数えるのは、中に閉じ込めた挑戦者だけ。 */
    @Override
    protected int countChallengers(ServerLevel level) {
        return arena.up() ? arena.insiders(level).size() : super.countChallengers(level);
    }

    /** 力場の中の全員が倒れたら、すぐ（5秒で）核へ戻る。 */
    @Override
    protected int resetChecks() {
        return 5;
    }

    @Override
    public void remove(RemovalReason reason) {
        // どんな形でいなくなっても、力場と妨害は残さない（チャンクの読み込み直しなら、戻ったときに張り直す）
        if (reason.shouldDestroy()) {
            lowerArena(false);
        } else {
            ArenaShield.lower(getUUID());
        }
        super.remove(reason);
    }

    // ------------------------------------------------------------------ 尾がちぎれる・面が割れる

    private void tickStagger(ServerLevel level, int t) {
        if (t == 14) {
            tailDebris(level, tailTip(tailSlot(random.nextInt(Math.max(1, tails())))));
        }
    }

    /** 段階2: 体力が減るほど尾が減る（よろめいた時に1本ちぎれて8本、尽きるとき5本）。 */
    private void updateTails(ServerLevel level) {
        float left = getHealth() / (getMaxHealth() * enrageFraction());
        int want = Mth.clamp(4 + (int) Math.ceil(4 * left), 5, 8);
        int now = tails();
        if (want < now) {
            entityData.set(TAILS, want);
            Vec3 first = tailTip(tailSlot(want));
            level.playSound(null, first.x, first.y, first.z, SoundEvents.CHAIN_BREAK, SoundSource.HOSTILE, 1.8F, 0.7F);
            if (move() != Move.STAGGER) playSound(SoundEvents.FOX_HURT, 1.2F, 0.75F);
            for (int i = want; i < now; i++) {
                tailDebris(level, tailTip(tailSlot(i)));
            }
        }
    }

    private void tailDebris(ServerLevel level, Vec3 at) {
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 8, 0.4, 0.4, 0.4, 0.22);
        level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK,
                net.minecraft.world.level.block.Blocks.QUARTZ_BLOCK.defaultBlockState()), at.x, at.y, at.z, 12, 0.45, 0.4, 0.45, 0.16);
    }

    /** 体力が尽きると尾を捨てて面を割り、地上で一対の鈴を構える。 */
    private void unmask() {
        entityData.set(MOVE, -1);
        entityData.set(MOVE_T, 0);
        stuck = 0;
        entityData.set(LODGED, false);
        entityData.set(PURGE_TAILS, tails());
        if (level() instanceof ServerLevel level) {
            playSound(SoundEvents.CHAIN_BREAK, 2.0F, 0.60F);
            level.playSound(null, blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.3F, 0.85F);
        }
        entityData.set(TAILS, 0);
        entityData.set(PHASE, 3);
        entityData.set(UNMASK, UNMASK_TICKS);
        setHealth(getMaxHealth() * UNMASKED_HEALTH);
        setNoGravity(false);
        deathTime = 0;
        hurtTime = 0;
        getNavigation().stop();
        setBarName(Component.translatable(getType().getDescriptionId() + ".unmasked"));
    }

    private void tickUnmask(ServerLevel level) {
        int left = unmaskTicks() - 1;
        entityData.set(UNMASK, left);
        setDeltaMovement(getDeltaMovement().multiply(0, 1, 0));
        int elapsed = UNMASK_TICKS - left;
        // Stagger the breaking joints as the fan sinks, then sound the mask as it detaches.
        if (elapsed <= 9 && (elapsed - 1) % 4 == 0) {
            for (int i = (elapsed - 1) / 4; i < purgeTails(); i += 3) {
                tailDebris(level, tailTip(tailSlot(i)));
            }
        }
        if (elapsed == 9) playSound(SoundEvents.GLASS_BREAK, 1.8F, 0.78F);
        if (left == UNMASK_TICKS / 2) {
            playSound(SoundEvents.FOX_SCREECH, 2.5F, 1.2F);
        }
        if (left <= 0) {
            playSound(SoundEvents.BELL_BLOCK, 1.5F, 1.35F);
            cooldown = 10;
        }
    }

    // ------------------------------------------------------------------ 尾の刃

    /** 尾の薙ぎ: 高い（立っていると当たる。しゃがむか下がる）・低い（跳ぶ）。前の扇、半径 6。 */
    private void tickSweep(ServerLevel level, int t, boolean high) {
        if (t == SWEEP_HIT) {
            playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 2.5F, 0.6F);
        }
        if (t >= SWEEP_HIT && t <= SWEEP_HIT + 2) {
            for (LivingEntity e : around(SWEEP_RADIUS + 0.5)) {
                if (inFan(e.position(), SWEEP_RADIUS, 170)) {
                    double feet = e.getY() - floor;
                    double head = feet + e.getBbHeight();
                    if (high ? head > HIGH_SWEEP : feet < LOW_SWEEP) {
                        strike("sweep_" + (high ? "high" : "low"), e, 13);
                    }
                }
            }
        }
    }

    /** 予告した線に沿って突進し、尾のそばの相手を一度ずつ斬る。 */
    private void tickDash(int t) {
        if (t > DASH_WINDUP && t <= DASH_WINDUP + DASH_TRAVEL) {
            Vec3 p = dashFrom.lerp(dashTo, (t - DASH_WINDUP) / (double) DASH_TRAVEL);
            setPos(p.x, p.y, p.z);
            setDeltaMovement(Vec3.ZERO);
            for (LivingEntity e : around(DASH_RADIUS + 1.5)) {
                if (e.position().subtract(p).horizontalDistance() <= DASH_RADIUS + e.getBbWidth() / 2
                        && fieldRay(p.add(0, 0.6, 0), e.getBoundingBox().getCenter()).getType() == HitResult.Type.MISS
                        && hit.add(e.getUUID())) {
                    strike("tail_dash", e, 14);
                    Vec3 push = dashTo.subtract(dashFrom).normalize();
                    e.setDeltaMovement(push.x * 0.8, 0.4, push.z * 0.8);
                    e.hurtMarked = true;
                }
            }
        }
    }

    /** 尾の叩きつけ: 落ちる所の円 → 尾を束ねて叩きつける（半径 2.4）→ 床を広がる衝撃の輪（跳べばかわせる）。 */
    private void tickSlam(ServerLevel level, int t) {
        Vec3 at = slamPoint();
        if (t == SLAM_HIT) {
            playSound(SoundEvents.ANVIL_LAND, 2.5F, 0.6F);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.6F, 1.4F);
            level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.3, at.z, 1, 0, 0, 0, 0);
            for (LivingEntity e : around(12)) {
                if (e.position().subtract(at).horizontalDistance() <= SLAM_RADIUS + e.getBbWidth() / 2 && hit.add(e.getUUID())) {
                    strike("tail_slam", e, 15);
                }
            }
        }
        if (t > SLAM_HIT && t <= SLAM_HIT + SLAM_WAVE) {
            double r = shockwaveRadius(t);
            for (LivingEntity e : around(r + 2)) {
                double d = e.position().subtract(at).horizontalDistance();
                if (Math.abs(d - r) < 0.7 && e.getY() - at.y < 0.5 && hit.add(e.getUUID())) {
                    strike("shockwave", e, 8);
                }
            }
        }
    }

    /** 叩きつけの落ちる所（狙いの床）。 */
    public Vec3 slamPoint() {
        Vec3 at = aim();
        return new Vec3(at.x, floorY(), at.z);
    }

    /** 衝撃の輪の半径（叩きつけから t tick）。 */
    public static double shockwaveRadius(float t) {
        return SLAM_RADIUS + (t - SLAM_HIT) * 0.5;
    }

    // ------------------------------------------------------------------ 尾の槍

    /** 尾の槍: 予告の線（はじめは相手を追い、最後の {@link #THRUST_LOCK} tick は止まる）→ 尾が伸びて線の上を貫く。壁で止まると刺さって動けない。 */
    private void tickThrust(ServerLevel level, int t) {
        LivingEntity target = getTarget();
        if (t < THRUST_WINDUP - THRUST_LOCK && target != null && target.isAlive()) {
            lance(target.position(), THRUST_REACH);
        }
        if (t == THRUST_WINDUP) {
            playSound(SoundEvents.TRIDENT_RIPTIDE_3.value(), 2.5F, 0.8F);
        }
        if (t > THRUST_WINDUP && t <= THRUST_WINDUP + 4) {
            Vec3 tip = dashFrom.lerp(dashTo, (t - THRUST_WINDUP) / 4.0);
            lanceHits(dashFrom, tip, "thrust", 18);
            if (t == THRUST_WINDUP + 4 && lanceBlocked) {
                stuck = STUCK_TICKS;                       // 壁に刺さった: 抜けるまで動けない
                entityData.set(LODGED, true);
                playSound(SoundEvents.ANVIL_PLACE, 2.5F, 0.6F);
                level.sendParticles(ParticleTypes.CRIT, dashTo.x, dashTo.y, dashTo.z, 30, 0.4, 0.4, 0.4, 0.4);
            }
        }
        if (stuck > 0) {
            stuck--;
            if (t % 4 == 0) {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, dashTo.x, dashTo.y, dashTo.z, 5, 0.3, 0.3, 0.3, 0.2);
            }
        }
    }

    /** 三連の尾の槍: 予告の線 → 1本ずつ、相手のいた所を貫く（3回）。 */
    private void tickTripleThrust(ServerLevel level, int t) {
        int k = (t - 1) / TRIPLE_CYCLE;
        int c = (t - 1) % TRIPLE_CYCLE + 1;
        if (k >= 3) {
            return;
        }
        LivingEntity target = getTarget();
        if (c == 1) {
            hit.clear();
            lance(target != null && target.isAlive() ? target.position() : aim(), 9);
        }
        if (c == TRIPLE_WINDUP) {
            playSound(SoundEvents.TRIDENT_HIT, 2.0F, 0.8F + k * 0.1F);
            lanceHits(dashFrom, dashTo, "triple_thrust", 9);
        }
    }

    /** 尾の槍の線を決める（付け根は狙う相手の側の肩の上。胸の高さへ reach。壁の手前で止める）。 */
    private void lance(Vec3 toward, double reach) {
        faceTo(toward);
        Vec3 f = facing();
        Vec3 right = new Vec3(-f.z, 0, f.x);
        Vec3 from = position().add(0, 2.0, 0).subtract(f.scale(0.3)).add(right.scale(0.9));     // 顔にかからないよう、肩の横から
        Vec3 dir = toward.add(0, 1.0, 0).subtract(from);
        dir = dir.lengthSqr() < 1e-4 ? f : dir.normalize();
        Vec3 end = from.add(dir.scale(reach));
        HitResult wall = level().clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        lanceBlocked = wall.getType() != HitResult.Type.MISS;
        if (lanceBlocked) {
            end = wall.getLocation();
        }
        dashFrom = from;
        dashTo = end;
        setOrigin(from);
        setAim(end);
    }

    private void lanceHits(Vec3 from, Vec3 tip, String name, float damage) {
        Vec3 d = tip.subtract(from);
        double len = d.length();
        if (len < 1e-3) {
            return;
        }
        Vec3 u = d.scale(1 / len);
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, new AABB(from, tip).inflate(1.2), this::hittable)) {
            Vec3 c = e.position().add(0, e.getBbHeight() / 2, 0).subtract(from);
            double along = Mth.clamp(c.dot(u), 0, len);
            if (c.subtract(u.scale(along)).length() <= 0.9 + e.getBbWidth() / 2 && hit.add(e.getUUID())) {
                strike(name, e, damage);
                e.setDeltaMovement(u.x, 0.45, u.z);
                e.hurtMarked = true;
            }
        }
    }

    // ------------------------------------------------------------------ 尾の砲・狐火

    /** 3連射: 尾の砲口が光ってから、相手の行く先（動きを先読み）へ、別々の尾から1発ずつ（弾は {@link NineTailsOrb}）。 */
    private void tickTripleShot(ServerLevel level, int t) {
        int k = t - SHOT_FIRST;
        if (k < 0 || k % SHOT_GAP != 0 || k / SHOT_GAP >= 3) {
            return;
        }
        int slot = 2 + 2 * (k / SHOT_GAP);
        Vec3 muzzle = cannonMuzzle(slot);
        LivingEntity target = getTarget();
        if (target != null && target.isAlive()) {
            Vec3 body = target.position().add(0, target.getBbHeight() * 0.5, 0);
            double flight = body.distanceTo(muzzle) / SHOT_SPEED;
            Vec3 run = target.getKnownMovement().multiply(1, 0, 1);
            setAim(body.add(run.scale(flight * SHOT_LEAD)));
        }
        Vec3 dir = aim().subtract(muzzle);
        dir = dir.lengthSqr() < 1e-4 ? facing() : dir.normalize();
        level.addFreshEntity(NineTailsOrb.shot(level, this, muzzle, dir.scale(SHOT_SPEED)));
        playSound(SoundEvents.BLAZE_SHOOT, 2.0F, 0.9F);
    }

    /** 床を薙ぐ光線: 扇の予告のあと、床すれすれの光線が 120° をなぞる（跳べば越えられる）。壁で止まる。 */
    private void tickBeam(ServerLevel level, int t) {
        if (t == BEAM_WINDUP) {
            playSound(SoundEvents.WARDEN_SONIC_BOOM, 2.0F, 1.7F);
        }
        if (t >= BEAM_WINDUP && t < BEAM_WINDUP + BEAM_SWEEP) {
            Vec3 base = new Vec3(origin().x, floor, origin().z);
            Vec3 dir = direction(beamAngle(t));
            Vec3 end = beamEnd(level(), base, dir, this);
            double reach = end.subtract(base).horizontalDistance();
            for (LivingEntity e : around(BEAM_LENGTH + 1)) {
                Vec3 rel = e.position().subtract(base).multiply(1, 0, 1);
                double along = rel.dot(dir);
                double side = Math.abs(rel.x * dir.z - rel.z * dir.x);
                if (along > 0.5 && along <= reach && side <= 0.8 + e.getBbWidth() / 2 && e.getY() - floor < 0.9 && hit.add(e.getUUID())) {
                    strike("beam", e, 11);
                    e.igniteForSeconds(2);
                }
            }
        }
    }

    /** 光線の向き（度。描画も同じ式）: 狙いの向きの −60° から +60° へなぞる。 */
    public float beamAngle(float t) {
        Vec3 o = origin();
        float to = (float) (Mth.atan2(aim().z - o.z, aim().x - o.x) * Mth.RAD_TO_DEG) - 90;
        float k = Mth.clamp((t - BEAM_WINDUP) / BEAM_SWEEP, 0, 1);
        return to - BEAM_ARC / 2F + BEAM_ARC * k;
    }

    /** 光線の届く所（床すれすれ、壁で止まる）。描画からも呼ぶ。 */
    public static Vec3 beamEnd(Level level, Vec3 base, Vec3 dir, @Nullable net.minecraft.world.entity.Entity self) {
        Vec3 from = base.add(0, 0.5, 0);
        Vec3 to = from.add(dir.scale(BEAM_LENGTH));
        HitResult wall = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                self != null ? net.minecraft.world.phys.shapes.CollisionContext.of(self) : net.minecraft.world.phys.shapes.CollisionContext.empty()));
        return wall.getType() == HitResult.Type.MISS ? to : wall.getLocation();
    }

    /** 曲射: 尾から上へ撃った砲弾が、床の予告の円に落ちてくる（挑戦者の足元と、その近くへ）。 */
    private void tickMortar(ServerLevel level, int t) {
        if (t == MORTAR_LAUNCH) {
            playSound(SoundEvents.FIREWORK_ROCKET_LAUNCH, 2.5F, 0.7F);
            List<Vec3> spots = new ArrayList<>();
            for (Player p : challengers()) {
                spots.add(p.position());
            }
            LivingEntity target = getTarget();
            Vec3 base = target != null ? target.position() : aim();
            for (int i = 0; i < 3 + phase(); i++) {
                spots.add(base.add(random.nextDouble() * 7 - 3.5, 0, random.nextDouble() * 7 - 3.5));
            }
            for (int i = 0; i < spots.size(); i++) {
                Vec3 s = clampToRoom(spots.get(i));
                level.addFreshEntity(NineTailsOrb.shell(level, this, new Vec3(s.x, groundBelow(s), s.z), MORTAR_FALL + i * 2));
            }
        }
    }

    /** 狐火: 尾の先から青白い火の玉を浮かべ、しばらく漂わせてから、1つずつ相手へ飛ばす（ゆっくり追う）。 */
    private void tickFoxfire(ServerLevel level, int t) {
        if (t == FOXFIRE_LIGHT) {
            int n = 5 + phase() + Math.min(3, tails() / 3);
            for (int i = 0; i < n; i++) {
                level.addFreshEntity(NineTailsOrb.foxfire(level, this,
                        tailTip(tailSlot(i % Math.max(1, tails()))).add(0, 0.3, 0), FOXFIRE_HOLD + i * 3));
            }
        }
    }

    // ------------------------------------------------------------------ 重力井戸・素体の重力鈴

    /** Mark once, before the windup. A wall between the caster and a distant rune catches the rune. */
    private void lockField(Move m, Vec3 target) {
        getNavigation().stop();
        getMoveControl().setWantedPosition(getX(), getY(), getZ(), 0);
        setDeltaMovement(getDeltaMovement().multiply(0, 1, 0));
        floor = groundBelow(position());
        entityData.set(FLOOR, (float) floor);
        Vec3 source = new Vec3(getX(), floor, getZ());
        setOrigin(source);
        Vec3 at = clampToRoom(target);
        at = new Vec3(at.x, groundBelow(at), at.z);
        if (m == Move.GRAVITY_WELL || m == Move.BELL_SUSPEND) {
            Vec3 from = source.add(0, 0.65, 0);
            Vec3 to = at.add(0, 0.65, 0);
            HitResult wall = fieldRay(from, to);
            if (wall.getType() != HitResult.Type.MISS) {
                Vec3 near = wall.getLocation().subtract(to.subtract(from).normalize().scale(0.1));
                at = new Vec3(near.x, groundBelow(near), near.z);
            }
        } else if (at.subtract(source).horizontalDistanceSqr() < 1.0e-6) {
            at = source.add(facing());
        }
        setAim(at);
    }

    private HitResult fieldRay(Vec3 from, Vec3 to) {
        return level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
    }

    /** Feet determine which marked floor region a target occupies. Walls and floors screen pulses. */
    private List<LivingEntity> fieldTargets(Vec3 center, double radius) {
        AABB area = new AABB(center.x - radius, center.y - 0.4, center.z - radius,
                center.x + radius, center.y + 2.5, center.z + radius);
        Vec3 from = center.add(0, 0.65, 0);
        return level().getEntitiesOfClass(LivingEntity.class, area, e -> hittable(e)
                && e.getY() >= area.minY && e.getY() < area.maxY
                && fieldRay(from, e.getBoundingBox().getCenter()).getType() == HitResult.Type.MISS);
    }

    private void tickGravityWell(int t) {
        if (t < GRAVITY_PULL_START || t > WELL_HIT) {
            return;
        }
        if (t != WELL_HIT && (t - GRAVITY_PULL_START) % GRAVITY_PULL_EVERY != 0) {
            return;
        }
        Vec3 mark = aim();
        if (t == WELL_HIT) {
            level().playSound(null, mark.x, mark.y, mark.z, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(),
                    SoundSource.HOSTILE, 1.6F, 0.8F);
        }
        for (LivingEntity e : fieldTargets(mark, WELL_RADIUS)) {
            Vec3 inward = mark.subtract(e.position()).multiply(1, 0, 1);
            double range = inward.length();
            if (range > WELL_RADIUS || e.getType().is(SinguloTags.GRAVITY_IMMUNE)) {
                continue;
            }
            if (t == WELL_HIT) {
                if (range <= WELL_CORE) {
                    strike("gravity_well", e, 15);
                }
            } else if (range > 0.15) {
                Vec3 direction = inward.scale(1 / range);
                // ServerPlayer reports actual client travel here. Velocity packets replace all three
                // components, so preserve the target's run and jump between the five gentle pulses.
                Vec3 velocity = e.getKnownMovement();
                double impulse = Mth.clamp(0.17 - velocity.dot(direction), 0, 0.13);
                if (impulse > 0) {
                    e.setDeltaMovement(velocity.add(direction.scale(impulse)));
                    e.hurtMarked = true;
                }
            }
        }
    }

    /** Fixed rail axis used by both the telegraph and its contact check. */
    public Vec3 gateForward() {
        return aim().subtract(origin()).multiply(1, 0, 1).normalize();
    }

    public Vec3 gateStart(double offset) {
        Vec3 forward = gateForward();
        return origin().add(-forward.z * offset, 0, forward.x * offset);
    }

    /** The side bells send parallel rails; each rail stops at its own first wall. */
    public double gateReach(double offset) {
        Vec3 start = gateStart(offset).add(0, 0.65, 0);
        if (offset != 0 && fieldRay(origin().add(0, 0.65, 0), start).getType() != HitResult.Type.MISS) {
            return 0;
        }
        Vec3 end = start.add(gateForward().scale(GATE_LENGTH));
        HitResult wall = fieldRay(start, end);
        return wall.getType() == HitResult.Type.MISS ? GATE_LENGTH : wall.getLocation().distanceTo(start);
    }

    private void tickBellGate(int t) {
        if (t == GATE_FIRST) {
            playSound(SoundEvents.BELL_BLOCK, 1.8F, 1.3F);
            gatePulse(0);
        } else if (t == GATE_SECOND) {
            playSound(SoundEvents.BELL_BLOCK, 2.1F, 0.8F);
            gatePulse(-GATE_OFFSET);
            gatePulse(GATE_OFFSET);
        }
    }

    private void gatePulse(double offset) {
        Vec3 start = gateStart(offset);
        Vec3 forward = gateForward();
        double reach = gateReach(offset);
        for (LivingEntity e : fieldTargets(start, reach + GATE_HALF_WIDTH)) {
            Vec3 rel = e.position().subtract(start);
            double along = rel.dot(forward);
            double side = Math.abs(rel.x * forward.z - rel.z * forward.x);
            if (along > 0 && along <= reach && side <= GATE_HALF_WIDTH) {
                strike("bell_gate", e, 11);
            }
        }
    }

    private void tickBellPeal(int t) {
        if (t != PEAL_FIRST && t != PEAL_SECOND) {
            return;
        }
        boolean outer = t == PEAL_FIRST;
        playSound(SoundEvents.BELL_BLOCK, 2.0F, outer ? 0.7F : 1.45F);
        Vec3 base = origin();
        for (LivingEntity e : fieldTargets(base, PEAL_OUTER)) {
            double radius = e.position().subtract(base).horizontalDistance();
            if (outer ? radius >= PEAL_INNER && radius <= PEAL_OUTER : radius < PEAL_INNER) {
                strike("bell_peal", e, outer ? 11 : 14);
            }
        }
    }

    private void tickBellSuspend(int t) {
        if (t != SUSPEND_HIT) {
            return;
        }
        playSound(SoundEvents.BELL_RESONATE, 1.8F, 1.5F);
        Vec3 mark = aim();
        for (LivingEntity e : fieldTargets(mark, SUSPEND_RADIUS)) {
            if (e.position().subtract(mark).horizontalDistance() > SUSPEND_RADIUS
                    || e.getType().is(SinguloTags.GRAVITY_IMMUNE) || e.onGround() && e.isShiftKeyDown()) {
                continue;
            }
            Vec3 v = e.getKnownMovement();
            strike("bell_suspend", e, 10);
            e.setDeltaMovement(v.x, Math.max(v.y, 0.48), v.z);
            e.hurtMarked = true;
        }
    }

    // ------------------------------------------------------------------ 当たり

    /** 当ててよい相手（自分・遺構の守り手・創造/観戦のプレイヤー・持ち込まれた護衛のアンドロイドは除く）。 */
    public boolean hittable(LivingEntity e) {
        if (e == this || !e.isAlive() || RuinGuards.isGuard(e)) {
            return false;
        }
        if (e instanceof Player p && (p.isCreative() || p.isSpectator())) {
            return false;
        }
        return !(e instanceof RuinAndroid a && a.isGuard());       // 持ち込まれた護衛は妨害で止まり、巻き込まない
    }

    private List<LivingEntity> around(double r) {
        return level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(r, 3, r), this::hittable);
    }

    /** 技を当てる（弾・狐火・砲弾からも呼ぶ）。 */
    public void strike(String attack, LivingEntity e, float damage) {
        float amount = BossScaling.hardMode() ? damage * 1.25F : damage;
        hurtWith(attack, e, damageSources().mobAttack(this), amount);
    }

    private List<Player> challengers() {
        Vec3 c = center();
        return level().getEntitiesOfClass(Player.class, new AABB(c, c).inflate(ROOM_RADIUS + 2, 10, ROOM_RADIUS + 2), RuinBoss::challenger);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (unmaskTicks() > 0 && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false;                                // 面が割れる演出のあいだは傷つかない
        }
        if (stuck > 0 && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            amount *= STUCK_DAMAGE;                      // 尾が壁に刺さって動けない間は、もろい
        }
        return super.hurt(source, amount);
    }

    /** 体力が尽きても倒れず、尾が落ちて素顔になる（コマンドの /kill は、そのまま倒れる）。 */
    @Override
    public void die(DamageSource source) {
        if (phase() < 3 && !source.is(DamageTypes.GENERIC_KILL) && !isRemoved()) {
            unmask();
            return;
        }
        entityData.set(MOVE, -1);
        lowerArena(true);                                // 倒されたら力場が解け、止めたアンドロイドが動き出す
        super.die(source);
    }

    @Override
    protected void onDeathTick(ServerLevel level, int t) {
        if (t % 3 == 0) {
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 1, getZ(), 6, 0.4, 0.6, 0.4, 0.03);
        }
        if (t == DEATH_TICKS * 8 / 10) {
            level.sendParticles(ParticleTypes.FLASH, getX(), getY() + 1, getZ(), 1, 0, 0, 0, 0);
            level.playSound(null, blockPosition(), SoundEvents.FOX_DEATH, SoundSource.HOSTILE, 2.5F, 0.7F);
        }
    }

    @Override
    public String combatState() {
        Move m = move();
        return super.combatState() + " phase=" + phase() + " tails=" + tails() + (m != null ? " move=" + m : "") + (stuck > 0 ? " stuck" : "");
    }

    // ------------------------------------------------------------------ 形の計算

    /** 尾 i の先の、だいたいの位置（腰の後ろから扇に広がる。弾の出どころ・ちぎれる所）。 */
    public Vec3 tailTip(int i) {
        float spread = (i - 4) / 4F;
        Vec3 f = facing();
        Vec3 right = new Vec3(-f.z, 0, f.x);
        double up = 1.2 + 2.4 * (1 - Math.abs(spread) * 0.8);
        return position().add(0, up, 0).subtract(f.scale(1.2)).add(right.scale(spread * 3.4));
    }

    /** Three surviving tails brace in fixed firing sockets. The high middle barrel clears the mask. */
    public Vec3 cannonMuzzle(int slot) {
        Vec3 f = facing();
        double side = (slot - 4) * 0.65;
        Vec3 socket = position().add(f.scale(1.25)).add(-f.z * side, slot == 4 ? 2.8 : 1.45, f.x * side);
        // A barrel folded against a wall fires from the near side, never from inside cover.
        Vec3 from = position().add(0, 1.4, 0);
        HitResult wall = fieldRay(from, socket);
        return wall.getType() == HitResult.Type.MISS ? socket
                : wall.getLocation().subtract(socket.subtract(from).normalize().scale(0.05));
    }

    private void setAim(Vec3 at) {
        entityData.set(AIM, at.subtract(Vec3.atLowerCornerOf(entityData.get(CAST_BLOCK))).toVector3f());
    }

    private void setOrigin(Vec3 at) {
        entityData.set(ORIGIN, at.subtract(Vec3.atLowerCornerOf(entityData.get(CAST_BLOCK))).toVector3f());
    }

    /** 突進の線を決める（相手の方へ length。部屋の中と壁の手前で止める）。 */
    private void dash(Vec3 toward, double length) {
        Vec3 from = position();
        Vec3 dir = toward.subtract(from).multiply(1, 0, 1);
        dir = dir.lengthSqr() < 1e-4 ? facing() : dir.normalize();
        faceTo(from.add(dir));
        Vec3 end = clampToRoom(from.add(dir.scale(length)));
        Vec3 eye = from.add(0, 0.6, 0);
        HitResult wall = level().clip(new ClipContext(eye, end.add(0, 0.6, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (wall.getType() != HitResult.Type.MISS) {
            Vec3 w = wall.getLocation();
            end = new Vec3(w.x, from.y, w.z).subtract(dir.scale(getBbWidth() * 0.6 + 0.2));
        }
        dashFrom = from;
        dashTo = end;
        setOrigin(from);
        setAim(end);
    }

    /** p の真下の床の高さ（12ブロック下まで。なければ p の高さ − 浮く高さ）。 */
    private double groundBelow(Vec3 p) {
        Vec3 top = new Vec3(p.x, p.y + 0.5, p.z);
        HitResult floorHit = level().clip(new ClipContext(top, top.add(0, -12, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        return floorHit.getType() == HitResult.Type.MISS ? p.y - HOVER : floorHit.getLocation().y;
    }

    private void faceTo(Vec3 at) {
        float yaw = yawTo(at);
        setYRot(yaw);
        setYBodyRot(yaw);
        setYHeadRot(yaw);
    }

    private float yawTo(Vec3 at) {
        return (float) (Mth.atan2(at.z - getZ(), at.x - getX()) * Mth.RAD_TO_DEG) - 90;
    }

    /** 向き（度）の水平の向き（描画も同じ式）。 */
    public static Vec3 direction(float yaw) {
        double r = (yaw + 90) * Mth.DEG_TO_RAD;
        return new Vec3(Math.cos(r), 0, Math.sin(r));
    }

    private Vec3 facing() {
        return direction(getYRot());
    }

    private boolean inFan(Vec3 p, double radius, double degrees) {
        Vec3 rel = p.subtract(position()).multiply(1, 0, 1);
        double d = rel.length();
        if (d > radius + 0.5) {
            return false;
        }
        if (d < 0.8) {
            return true;
        }
        return rel.normalize().dot(facing()) >= Math.cos(Math.toRadians(degrees / 2));
    }

    private double horizontal(Vec3 p) {
        return p.subtract(position()).horizontalDistance();
    }

    private boolean inRoom(Vec3 p) {
        Vec3 c = center();
        return p.subtract(c).horizontalDistance() <= ROOM_RADIUS + 2 && p.y > c.y - 4 && p.y < c.y + 24;
    }

    private Vec3 clampToRoom(Vec3 p) {
        Vec3 c = center();
        Vec3 rel = p.subtract(c).multiply(1, 0, 1);
        double max = ROOM_RADIUS - getBbWidth() / 2 - 0.3;
        if (rel.length() > max) {
            rel = rel.normalize().scale(max);
        }
        return new Vec3(c.x + rel.x, p.y, c.z + rel.z);
    }

    // ------------------------------------------------------------------ 音・保存

    @Override
    protected SoundEvent getAmbientSound() {
        return null;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.FOX_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return null;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("phase", phase());
        tag.putInt("tails", tails());
        tag.putInt("unmask_ticks", unmaskTicks());
        tag.putInt("purge_tails", purgeTails());
        arena.save(tag);
        if (anchor != null) {
            tag.putDouble("anchor_x", anchor.x);
            tag.putDouble("anchor_y", anchor.y);
            tag.putDouble("anchor_z", anchor.z);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(PHASE, Mth.clamp(tag.getInt("phase"), 1, 3));
        entityData.set(TAILS, tag.contains("tails") ? Mth.clamp(tag.getInt("tails"), 0, 9) : 9);
        entityData.set(UNMASK, Mth.clamp(tag.getInt("unmask_ticks"), 0, UNMASK_TICKS));
        entityData.set(PURGE_TAILS, Mth.clamp(tag.getInt("purge_tails"), 0, 9));
        arena.load(tag);
        if (arena.up()) {
            entityData.set(FIELD_BASE, BlockPos.containing(arena.base()));
            entityData.set(FIELD, FIELD_RISE + 2);
        }
        if (tag.contains("anchor_x")) {
            anchor = new Vec3(tag.getDouble("anchor_x"), tag.getDouble("anchor_y"), tag.getDouble("anchor_z"));
        }
        setNoGravity(phase() < 3);
        if (phase() >= 3) {
            setBarName(Component.translatable(getType().getDescriptionId() + ".unmasked"));
        }
        refreshDimensions();
    }
}
