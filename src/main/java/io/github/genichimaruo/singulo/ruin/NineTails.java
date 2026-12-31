package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloDamageTypes;
import io.github.genichimaruo.singulo.registry.SinguloTags;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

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
public class NineTails extends RuinBoss implements BombDeflector {
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.INT);
    /** 残っている尾の数（9〜0）。 */
    private static final EntityDataAccessor<Integer> TAILS = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.INT);
    /** 今の技（{@link Move} の番号。−1 なら技を出していない）と、始めてからの tick。 */
    private static final EntityDataAccessor<Integer> MOVE = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MOVE_T = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<BlockPos> CAST_BLOCK = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.BLOCK_POS);
    /** 技の狙い（槍の行き先・突進の終わり・叩きつけの落ちる所など）と、技の始まり（槍の付け根・突進の始まり）。 */
    private static final EntityDataAccessor<Vector3fc> AIM = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Vector3fc> ORIGIN = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.VECTOR3);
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
    /** 盾の尾が攻撃をはね返した光の残り tick（{@link #SHIELD_FLASH} から減る）。 */
    private static final EntityDataAccessor<Integer> SHIELD_HIT = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.INT);
    /** Contacts are relative to the cast block. Each surviving cannon keeps its network slot for the whole fight. */
    @SuppressWarnings("unchecked")
    private static final EntityDataAccessor<Vector3fc>[] RAY_POINTS = new EntityDataAccessor[] {
            SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.VECTOR3),
            SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.VECTOR3),
            SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.VECTOR3),
            SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.VECTOR3),
            SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.VECTOR3),
            SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.VECTOR3),
            SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.VECTOR3),
            SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.VECTOR3),
            SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.VECTOR3)};
    private static final EntityDataAccessor<Integer> RAY_FACES = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> RAY_LIMIT = SynchedEntityData.defineId(NineTails.class, EntityDataSerializers.INT);

    public static final int TOOL_NONE = 0, TOOL_BLADE = 1, TOOL_LANCE = 2, TOOL_CANNON = 3;
    public static final int EMERGE_TICKS = 60, DEATH_TICKS = 60, UNMASK_TICKS = 40, STAGGER_TICKS = 36;
    public static final double HEALTH = 1600, HEALTH_NORMAL = 1360;
    /** 素顔になってからの体力（全体の最大体力に対する割合）。 */
    public static final float UNMASKED_HEALTH = 0.35F;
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
    public static final int SLAM_HIT = 13, SLAM_WAVE = 16, THRUST_WINDUP = 14, THRUST_LOCK = 5, THRUST_REACH = 13;
    public static final int TRIPLE_CYCLE = 10, TRIPLE_WINDUP = 6;
    public static final int BEAM_WINDUP = 15, BEAM_SWEEP = 22, BEAM_ARC = 120;
    /** 3連射の1発目と間、曲射を撃つ tick と砲弾が落ちるまで、狐火を灯す tick と飛び出すまで。 */
    public static final int SHOT_FIRST = 8, SHOT_GAP = 4, MORTAR_LAUNCH = 6, MORTAR_FALL = 22, FOXFIRE_LIGHT = 4, FOXFIRE_HOLD = 14;
    /** 弾の速さと、相手の動きを先読みする割合。 */
    public static final double SHOT_SPEED = 1.6, SHOT_LEAD = 0.9;
    public static final double SWEEP_RADIUS = 7, DASH_RADIUS = 2.0, SLAM_RADIUS = 2.4, BEAM_LENGTH = 18;
    /** 高い薙ぎが当たる高さ（床から。これより頭が上なら当たる）と、低い薙ぎ（足がこれより下なら当たる）。 */
    public static final double HIGH_SWEEP = 1.6, LOW_SWEEP = 0.6;
    public static final int GRAVITY_PULL_START = 8, GRAVITY_PULL_EVERY = 3, WELL_HIT = 22;
    public static final double GRAVITY_HEIGHT = 4, WELL_RADIUS = 7, WELL_CORE = 3.5;
    public static final int GATE_FIRST = 12, GATE_SECOND = 24;
    public static final double GATE_LENGTH = 18, GATE_HALF_WIDTH = 1.15, GATE_OFFSET = 3.4;
    public static final int PEAL_FIRST = 12, PEAL_SECOND = 25;
    public static final double PEAL_INNER = 3, PEAL_OUTER = 9;
    public static final int SUSPEND_HIT = 16;
    public static final int CASCADE_FIRST = 14, CASCADE_GAP = 17, CASCADE_LOCK = 15;
    public static final double CASCADE_RADIUS = 2.8, CASCADE_FINISH_RADIUS = 3.8;
    public static final int BREAKER_HIT = 18, BREAKER_TRAVEL = 18;
    public static final double BREAKER_START = 1.7, BREAKER_END = 14, BREAKER_HALF_WIDTH = 0.55;
    public static final float BREAKER_HALF_ARC = 150;
    /**
     * 尾の旋回（近づいた相手への技）: 構えの tick・2回目の回転が始まる tick・1回の回転の長さ・届く半径（全方位）。
     * 近くにいる相手が {@link #CLOSE_RANGE} より内に {@link #CLOSE_TICKS} tick いると、間を待たずに出す。
     */
    public static final int WHIRL_WINDUP = 9, WHIRL_SECOND = 18, WHIRL_SPIN = 4, CLOSE_TICKS = 30;
    public static final double WHIRL_RADIUS = 4.8, CLOSE_RANGE = 2.8;
    /**
     * 盾の尾: 尾を前へ回して組み合わせ（{@link #SHIELD_UP} tick）、{@link #SHIELD_DOWN} tick まで正面の {@link #SHIELD_ARC} 度を守る。
     * 正面から来た飛び道具は撃った相手へはね返し、正面からの近接攻撃は防いで、相手を押し返して {@link #SHIELD_THORNS} を返す。
     * 守っている間は {@link #SHIELD_TURN} 度/tick でしか向き直らないので、横や後ろへ回り込めば攻撃が通る。
     * 飛び道具で撃たれてから {@link #SHIELD_PROVOKE} tick の間は選ばれやすい。
     */
    public static final int SHIELD_UP = 8, SHIELD_DOWN = 52, SHIELD_TICKS = 60, SHIELD_FLASH = 6, SHIELD_PROVOKE = 100;
    public static final double SHIELD_ARC = 150, SHIELD_RADIUS = 1.45;
    public static final float SHIELD_TURN = 4.5F, SHIELD_THORNS = 4;
    /**
     * ブラックホール爆弾: 生きている間は、どんな状況でも（技・出現・パージの途中も、向きにも盾にも関係なく）打ち返す。
     * {@link #BOMB_WATCH_RANGE} の中で近づいてくる爆弾は届く前に、すり抜けた爆弾は当たる瞬間に。
     * 打ち返した爆弾が {@link #BOMB_SAFE_DISTANCE} より近くに落ちたら、開かずに消える（BlackHoleBomb）。
     */
    public static final double BOMB_WATCH_RANGE = 16, BOMB_SAFE_DISTANCE = 13, BOMB_RETURN_SPEED = 1.9;
    /** 相手の足場がボスの床よりこれだけ高いと「高所」と見なし、その高さまで浮き上がる（段差・柱の上に逃げても届く）。 */
    public static final double PERCH = 1.5;
    /**
     * 必殺技「光砲」: 発進デッキの壁側（床から {@link #RAY_HEIGHT}）へ移り、内側に向けて尾を広げて溜め（{@link #RAY_FIRE} tick）、
     * 挑戦者数と残る尾に合わせて最大9本の光線を {@link #RAY_TIME} tick 照射する。光線は各挑戦者のまわりに分かれ、照射の間は
     * 相手へ {@link #RAY_SPEED} ずつ寄っていく（走れば振り切れる）。撃ち終えて降りる間（{@link #RAY_EXPOSED} tick）は、
     * 受けるダメージが増える。段階1・2で、決まった間ごとに出す（最初は {@link #RAY_FIRST} tick 後）。
     */
    public static final int RAY_COUNT = 5, MAX_RAYS = 9, RAY_AIM = 14, RAY_FIRE = 36, RAY_TIME = 120, RAY_EXPOSED = 40;
    public static final int RAY_FIRST = 500, RAY_INTERVAL = 700, RAY_INTERVAL_2 = 520;
    /** 覚醒した九尾の光砲の間（最初と、その後の間に掛ける）。 */
    public static final float RAY_AWAKENED = 0.7F;
    public static final double RAY_HEIGHT = 9, RAY_SPEED = 0.175, RAY_WIDTH = 0.40, RAY_SPREAD = 5.5;
    private static final double RAY_PERCH_RADIUS = 10.5, RAY_FRONT_CLEARANCE = 3.0, RAY_REACH = 40;
    // Two cannons over one shoulder and three over the other. Leave the mask and upper body visible down the firing line.
    private static final double[] RAY_SIDE = {-4.15, -2.30, 2.25, 3.65, 4.90, -3.28, 4.47, -2.10, 2.85};
    private static final double[] RAY_RISE = {2.65, 3.85, 4.20, 3.50, 2.55, 4.65, 4.35, 5.35, 5.48};
    private static final int RAY_TRACK_LEAD = 8;
    private static final double RAY_MAX_LEAD = 3.25;
    public static final float RAY_EXPOSED_DAMAGE = 1.3F;
    public static final double SUSPEND_RADIUS = 5;
    private static final int[] TAIL_ORDER = {4, 0, 8, 2, 6, 1, 7, 3, 5};
    // Physical tail slots run across the fan; slots 0, 2, 4, 6 and 8 carry the original five cannons.
    private static final int[] RAY_FOR_TAIL = {0, 5, 1, 7, 2, 8, 3, 6, 4};
    private static final int[] RAY_MASK = new int[MAX_RAYS + 1];
    static {
        for (int rank = 0; rank < MAX_RAYS; rank++) {
            RAY_MASK[rank + 1] = RAY_MASK[rank] | (1 << RAY_FOR_TAIL[TAIL_ORDER[rank]]);
        }
    }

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
        BELL_GATE(TOOL_NONE, 3, 3, 2, GATE_LENGTH, 3, 35),
        BELL_PEAL(TOOL_NONE, 3, 3, 0, PEAL_OUTER, 3, 36),
        BELL_SUSPEND(TOOL_NONE, 3, 3, 0, 18, 2, 31),
        /** 近づいた相手を、全方位の尾の旋回で2回薙ぎ、外へはじき飛ばす（跳んでもしゃがんでもかわせない。構えのうちに離れる）。 */
        TAIL_WHIRL(TOOL_BLADE, 1, 2, 0, 4.5, 4, 30),
        /** 必殺技「光砲」（選ばれず、決まった間ごとに出す）。 */
        RAYS(TOOL_NONE, 1, 2, 0, 99, 0, RAY_FIRE + RAY_TIME + RAY_EXPOSED),
        BELL_CASCADE(TOOL_NONE, 3, 3, 3, 20, 3, CASCADE_FIRST + 2 * CASCADE_GAP + 12),
        BELL_BREAKER(TOOL_NONE, 3, 3, 0, BREAKER_END, 3, 48),
        /** 盾の尾: 尾を前で組んで正面を守り、飛び道具と近接攻撃をはね返す（遠くの相手・撃たれた直後に選ばれやすい）。 */
        TAIL_SHIELD(TOOL_NONE, 1, 2, 2, 32, 2, SHIELD_TICKS);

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

    private static final Move[] MOVES = Move.values();
    /** 最後に飛び道具で撃たれた tick（盾の尾を選びやすくする。保存しない）。 */
    private int lastShot = -1000;
    private int cooldown = 20;
    @Nullable private UUID cascadeTargetId;
    /** 挑戦者が懐（{@link #CLOSE_RANGE} より内）にいる tick。 */
    private int closeTicks;
    /** 狙う相手の足場の高さ（相手がいなければ NaN）と、それが高所か。 */
    private double perchY = Double.NaN;
    private boolean perched;
    /** 次の光砲までの tick と、光線が当たった相手ごとの次に当てられる tick。 */
    private int raysIn = RAY_FIRST;
    private final Map<UUID, Integer> rayHit = new HashMap<>();
    private final Map<UUID, RayTrack> rayTracks = new HashMap<>();
    private record RayTrack(Vec3 position, Vec3 velocity, int tick) {}
    // Ground cursors keep moving behind cover; the synced ray points are only the visible contacts.
    private final Vec3[] rayCursors = new Vec3[MAX_RAYS];
    private final UUID[] rayOwners = new UUID[MAX_RAYS];
    private int rayPriority;
    private Vec3 rayPerch = Vec3.ZERO, rayForward = new Vec3(0, 0, 1);
    @Nullable private UUID rayTargetId;
    private final Vec3[] previousContacts = new Vec3[MAX_RAYS], latestContacts = new Vec3[MAX_RAYS];
    private final NineTailsMotion motion = new NineTailsMotion();
    private int lastContactTick = -1, lastContactAge, lastContactFaces;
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
        if (!level.isClientSide()) {
            setEffectiveHealth(health());
        }
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, HEALTH)
                .add(Attributes.ATTACK_DAMAGE, 10)
                .add(Attributes.ARMOR, 14)
                .add(Attributes.ARMOR_TOUGHNESS, 8)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FLYING_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 40)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.STEP_HEIGHT, 1.1);
    }

    /** 基本の体力（設定 nineTailsHealth。通常難易度は 1360/1600 倍）。 */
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
        builder.define(SHIELD_HIT, 0);
        for (EntityDataAccessor<Vector3fc> ray : RAY_POINTS) {
            builder.define(ray, new Vector3f());
        }
        builder.define(RAY_FACES, 0);
        builder.define(RAY_LIMIT, RAY_COUNT);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (PHASE.equals(key)) {
            refreshDimensions();
        }
    }

    private void sampleRayContacts() {
        if (move() != Move.RAYS || moveTicks() < RAY_AIM) {
            lastContactTick = -1;
            return;
        }
        int t = moveTicks();
        if (lastContactTick == t) return;
        int faces = entityData.get(RAY_FACES);
        for (int i = 0; i < MAX_RAYS; i++) {
            if (!isRayActive(i)) {
                previousContacts[i] = latestContacts[i] = null;
                continue;
            }
            Vec3 next = rayPoint(i);
            Vec3 old = latestContacts[i];
            previousContacts[i] = continuousContact(i, t, faces, next) ? old : next;
            latestContacts[i] = next;
        }
        lastContactTick = t;
        lastContactAge = tickCount;
        lastContactFaces = faces;
    }

    private boolean continuousContact(int i, int tick, int faces, Vec3 next) {
        int elapsed = tick - lastContactTick;
        Vec3 old = latestContacts[i];
        if (lastContactTick < 0 || elapsed < 1 || elapsed > 3 || old == null
                || next.distanceToSqr(old) >= .36 * elapsed * elapsed || ((faces ^ lastContactFaces) >> (i * 3) & 7) != 0) return false;
        Direction face = rayFace(i);
        return face == null || Math.abs(face.getAxis().choose(next.x - old.x, next.y - old.y, next.z - old.z)) < .001;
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

    /** 光砲までの間（覚醒した九尾は短い）。 */
    private int rayInterval(int ticks) {
        return awakened() ? Math.round(ticks * RAY_AWAKENED) : ticks;
    }

    /** 覚醒すると、最初の光砲も早まる。 */
    @Override
    public void makeAwakened() {
        super.makeAwakened();
        raysIn = Math.min(raysIn, rayInterval(RAY_FIRST));
    }

    /** 覚醒した九尾を倒したときの追加の報酬。 */
    @Override
    protected String[][] awakenedRewards() {
        return new String[][] {{"overclock_chip", "1"}, {"fusion_circuit", "3"}, {"precision_actuator", "2"}};
    }

    /** 換装型の設計メモリが落ちる確率（覚醒した九尾を倒したとき。人数に関係なく、1回の撃破で最大1個）。 */
    public static final float SHIFT_MEMORY_CHANCE = 0.2F;

    /** 覚醒した九尾の、人数で増えない報酬: ときどき換装型の設計メモリ（保管庫の初回の1つのほかに、もう1つ手に入る道）。 */
    @Override
    protected void dropAwakenedBonus(ServerLevel level) {
        dropShiftMemory(random.nextFloat());
    }

    /** roll が {@link #SHIFT_MEMORY_CHANCE} より小さければ、換装型の設計メモリを残す。残したか。 */
    public boolean dropShiftMemory(float roll) {
        if (roll >= SHIFT_MEMORY_CHANCE || !(level() instanceof ServerLevel server)) return false;
        spawnAtLocation(server, new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(
                io.github.genichimaruo.singulo.Singulo.id(io.github.genichimaruo.singulo.android.AndroidKind.SHIFT.memoryId()))), 1.0F);
        return true;
    }

    /** 覚醒した九尾が光砲を出すまでの残り（tick。GameTest 用）。 */
    public int raysIn() {
        return raysIn;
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

    public AABB getBoundingBoxForCulling() {
        AABB bounds = getBoundingBox().inflate(BEAM_LENGTH);
        if (move() == Move.RAYS && moveTicks() >= RAY_AIM) {
            for (int i = 0; i < MAX_RAYS; i++) {
                if (!isRayActive(i)) continue;
                Vec3 r = rayPoint(i);
                bounds = bounds.minmax(new AABB(r, r).inflate(2));
            }
        }
        if (fieldTicks() > 0) {
            Vec3 b = fieldBase();
            bounds = bounds.minmax(new AABB(b.x - FIELD_RADIUS, b.y - 1, b.z - FIELD_RADIUS, b.x + FIELD_RADIUS, b.y + FIELD_HEIGHT, b.z + FIELD_RADIUS));
        }
        if (move() == Move.GRAVITY_WELL || move() == Move.BELL_SUSPEND || move() == Move.BELL_CASCADE) {
            Vec3 mark = aim();
            return bounds.minmax(new AABB(mark, mark).inflate(WELL_RADIUS, GRAVITY_HEIGHT, WELL_RADIUS));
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
        return m < 0 || m >= MOVES.length ? null : MOVES[m];
    }

    public int moveTicks() {
        return entityData.get(MOVE_T);
    }

    public Vec3 aim() {
        Vector3fc v = entityData.get(AIM);
        return Vec3.atLowerCornerOf(entityData.get(CAST_BLOCK)).add(v.x(), v.y(), v.z());
    }

    /** 技の始まり（槍の付け根・突進の始まり）。 */
    public Vec3 origin() {
        Vector3fc v = entityData.get(ORIGIN);
        return Vec3.atLowerCornerOf(entityData.get(CAST_BLOCK)).add(v.x(), v.y(), v.z());
    }

    @Override
    public void tick() {
        super.tick();
        if (level() instanceof ServerLevel server && isAlive()) {
            deflectBombs(server);                        // AI が止まっている演出の間も見張る
        }
        if (level().isClientSide()) {
            Move current = move();
            motion.advance(current, moveTicks(), current == null ? Vec3.ZERO : aim(), current == null ? Vec3.ZERO : origin());
            sampleRayContacts();
        }
    }

    public float moveTime(float partialTick) {
        int tick = moveTicks();
        Move current = move();
        float time = motion.matches(current, tick) ? motion.time(partialTick) : tick + partialTick;
        // A delayed packet must never expose a live ray before ignition or keep it alive in recovery.
        if (current == Move.RAYS) {
            if (tick < RAY_AIM) return Math.min(time, Math.nextDown((float) RAY_AIM));
            if (tick < RAY_FIRE) return Mth.clamp(time, RAY_AIM, Math.nextDown((float) RAY_FIRE));
            int cease = RAY_FIRE + RAY_TIME;
            return tick < cease ? Mth.clamp(time, RAY_FIRE, Math.nextDown((float) cease)) : Math.max(time, cease);
        }
        return time;
    }

    public Vec3 aim(float partialTick) {
        return motion.matches(move(), moveTicks()) ? motion.aim(partialTick) : aim();
    }

    public Vec3 origin(float partialTick) {
        return motion.matches(move(), moveTicks()) ? motion.origin(partialTick) : origin();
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

    /** 盾の尾が攻撃をはね返した光の残り tick（0 ならはね返していない）。 */
    public int shieldHit() {
        return entityData.get(SHIELD_HIT);
    }

    /** 盾の尾で正面を守っている間か（組み終えてから、ほどき始めるまで）。 */
    public boolean shieldUp() {
        return move() == Move.TAIL_SHIELD && moveTicks() >= SHIELD_UP && moveTicks() < SHIELD_DOWN;
    }

    /** p が盾の守る正面（向きの左右 {@link #SHIELD_ARC} の半分ずつ）にあるか。 */
    public boolean shielded(Vec3 p) {
        Vec3 rel = p.subtract(position()).multiply(1, 0, 1);
        return rel.lengthSqr() > 1e-6 && rel.normalize().dot(facing()) >= Math.cos(Math.toRadians(SHIELD_ARC / 2));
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

    /** 九尾の効果音（tools/gen_data.py の SOUNDS の "nine_tails.*"）を、体の位置で鳴らす。 */
    private void sfx(String name, float volume, float pitch) {
        playSound(io.github.genichimaruo.singulo.registry.SinguloSounds.get("nine_tails." + name), volume, pitch);
    }

    // ------------------------------------------------------------------ 出現

    @Override
    protected void onEmergeTick(ServerLevel level, int t) {
        if (t == 1) {
            sfx("emerge", 3.0F, 1.0F);
        }
        if (t % 4 == 0) {
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 0.2, getZ(), 2, 0.4, 0.1, 0.4, 0.01);
        }
        if (t == EMERGE_TICKS - 12) {
            sfx("tail_ready", 2.5F, 0.8F);
        }
    }

    @Override
    protected void onEmerged(ServerLevel level) {
        sfx("awaken", 3.0F, 1.0F);
        sfx("bell", 1.65F, 0.95F);
        level.sendParticles(net.minecraft.core.particles.ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFFFFF), getX(), getY() + 1.5, getZ(), 1, 0, 0, 0, 0);
    }

    // ------------------------------------------------------------------ 戦う

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (isDeadOrDying() || emergeTicks() > 0) {
            return;
        }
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
        LivingEntity near = getTarget();
        boolean close = near != null && near.isAlive() && horizontal(near.position()) < CLOSE_RANGE;
        perchY = near != null && near.isAlive() && inRoom(near.position()) ? footing(near) : Double.NaN;
        perched = !Double.isNaN(perchY) && perchY - groundBelow(position()) >= PERCH;
        if (phase() < 3 && near != null && near.isAlive() && raysIn > 0) {
            raysIn--;                                     // 必殺技までの間は、戦っている間ずっと数える（技の途中も）
        }
        closeTicks = close ? closeTicks + 1 : Math.max(0, closeTicks - 2);
        Move m = move();
        if (m != null) {
            int t = moveTicks() + 1;
            entityData.set(MOVE_T, t);
            if (phase() < 3 && m != Move.TAIL_DASH && m != Move.RAYS) {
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
        if (phase() < 3 && raysIn <= 0) {
            raysIn = rayInterval(phase() == 2 ? RAY_INTERVAL_2 : RAY_INTERVAL);
            startMove(Move.RAYS, target);                 // 決まった間ごとの必殺技
            return;
        }
        if (phase() < 3 && closeTicks >= CLOSE_TICKS) {
            closeTicks = 0;
            startMove(Move.TAIL_WHIRL, target);           // 懐に居座る相手へは、間を待たずに旋回で払う
            return;
        }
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
        if (perched && phase() < 3) {
            ground = Math.max(ground, Math.min(perchY, center().y + FIELD_HEIGHT - HEIGHT - HOVER - 1));   // 高所の相手と同じ高さへ浮き上がる
        }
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
                getNavigation().moveTo(target, 2.1);
            } else {
                getNavigation().stop();
            }
            return;
        }
        double want = 4;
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
        for (Move m : MOVES) {
            if (m.weight <= 0 || phase() < m.minPhase || phase() > m.maxPhase || dist < m.minDist || dist > m.maxDist) {
                continue;
            }
            int provoked = m == Move.TAIL_SHIELD && tickCount - lastShot < SHIELD_PROVOKE ? 3 : 1;
            for (int i = 0, n = m.weight * affinity(m, dist, perched) * provoked; i < n; i++) {
                pool.add(m);
            }
        }
        return drawMove(pool, previousMove, random);
    }

    /** Each entry is a ticket, so several entries can all represent the same attack. */
    @Nullable
    static Move drawMove(List<Move> tickets, @Nullable Move previous, RandomSource random) {
        if (tickets.isEmpty()) return null;
        if (previous != null && tickets.stream().anyMatch(move -> move != previous)) {
            tickets.removeIf(move -> move == previous);
        }
        return tickets.get(random.nextInt(tickets.size()));
    }

    /**
     * 間合いに合う技ほど選ばれやすくする倍率（2 がふつう）。懐（4ブロックより内）では薙ぎと旋回、中くらい（4〜9）では突進と槍、
     * 遠く（9より先）では砲と狐火。
     */
    static int affinity(Move m, double dist) {
        return affinity(m, dist, false);
    }

    /** 高所（{@link #PERCH}）の相手には、宙を貫く槍・砲・曲射と、浮かせる鈴を選びやすくする。 */
    static int affinity(Move m, double dist, boolean perched) {
        if (perched) {
            switch (m) {
                case THRUST, TRIPLE_THRUST, TRIPLE_SHOT, MORTAR, BELL_SUSPEND, BELL_CASCADE -> {
                    return 4;
                }
                case BEAM, BELL_GATE, BELL_PEAL, BELL_BREAKER -> {
                    return 1;
                }
                default -> { }
            }
        }
        boolean close = dist < 4, far = dist > 9;
        return switch (m) {
            case TAIL_WHIRL -> close ? 4 : 1;
            case SWEEP_HIGH, SWEEP_LOW, TRIPLE_THRUST -> close ? 3 : 2;
            case TAIL_SLAM -> far ? 1 : 2;
            case TAIL_DASH, THRUST -> close ? 1 : far ? 2 : 3;
            case TRIPLE_SHOT, BEAM, MORTAR, FOXFIRE -> far ? 3 : 1;
            case BELL_CASCADE -> far ? 4 : 2;
            case BELL_PEAL -> close ? 4 : 2;
            case BELL_BREAKER -> close ? 3 : 2;
            case TAIL_SHIELD -> far ? 3 : close ? 1 : 2;
            default -> 2;
        };
    }

    /**
     * 地面の技（薙ぎ・旋回・叩きつけ・衝撃の輪・床を薙ぐ光線）の床の高さ: 相手の足場（段差や柱の上でも、その上面）。
     * 跳んでいる相手は、その下の地面（跳べばかわせる技は、跳べばかわせるまま）。相手がいなければ自分の下の床。
     */
    private double attackPlane(@Nullable LivingEntity target) {
        double base = groundBelow(position());
        if (target == null || !target.isAlive()) {
            return base;
        }
        double f = footing(target);
        return f > base - 3 && f < base + FIELD_HEIGHT ? f : base;
    }

    /** 相手の足場の高さ（立っていればその足もと、宙にいればその下の地面）。 */
    private double footing(LivingEntity e) {
        return e.onGround() ? e.getY() : groundBelow(e.position());
    }

    /** 構えの間に、技の床を相手の足場に合わせ直す。 */
    private void trackPlane(LivingEntity target) {
        floor = attackPlane(target);
        entityData.set(FLOOR, (float) floor);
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
        floor = phase() >= 3 ? getY() : attackPlane(target);
        entityData.set(FLOOR, (float) floor);
        Vec3 at = target != null ? target.position() : position().add(facing().scale(4));
        setAim(at);
        setOrigin(position());
        if (target != null) {
            faceTo(at);
        }
        switch (m) {
            case STAGGER -> sfx("stagger", 3.0F, 1.0F);
            case SWEEP_HIGH, SWEEP_LOW, TAIL_SLAM -> sfx("tail_ready", 2.5F, 1.0F);
            case RAYS -> {
                rayHit.clear();
                rayTracks.clear();
                rayTargetId = target == null ? null : target.getUUID();
                Arrays.fill(rayOwners, null);
                Arrays.fill(rayCursors, null);
                if (level() instanceof ServerLevel level) {
                    // Rotate the extra beam between casts, even in groups larger than the fan.
                    rayPriority++;
                    List<LivingEntity> fighters = rayFighters(level);
                    entityData.set(RAY_LIMIT, rayDemand(fighters.size()));
                    Vec3 party = Vec3.ZERO;
                    for (LivingEntity fighter : fighters) party = party.add(fighter.position());
                    chooseRayPerch(fighters.isEmpty() ? at : party.scale(1.0 / fighters.size()));
                }
                entityData.set(RAY_FACES, 0);
                sfx("cry", 3.0F, 0.9F);
            }
            case TAIL_WHIRL -> {
                sfx("tail_ready", 2.5F, 0.85F);
            }
            case TAIL_DASH -> {
                dash(at, 13);
                sfx("dash", 2.5F, 1.0F);
            }
            case THRUST -> {
                lance(at, THRUST_REACH);
                sfx("tail_ready", 2.2F, 1.2F);
            }
            case TRIPLE_THRUST -> sfx("tail_ready", 2.2F, 1.2F);
            case TRIPLE_SHOT -> {
                setAim(at.add(0, target == null ? 1 : target.getBbHeight() * 0.5, 0));
                sfx("cannon", 2.5F, 1.0F);
            }
            case MORTAR -> sfx("cannon", 2.5F, 0.85F);
            case BEAM -> sfx("cannon", 2.5F, 0.75F);
            case FOXFIRE -> sfx("foxfire", 3.0F, 1.0F);
            case TAIL_SHIELD -> {
                entityData.set(SHIELD_HIT, 0);
                sfx("shield", 3.0F, 1.0F);
            }
            case GRAVITY_WELL, BELL_GATE, BELL_PEAL, BELL_SUSPEND, BELL_CASCADE, BELL_BREAKER -> {
                lockField(m, at);
                if (m == Move.GRAVITY_WELL) {
                    sfx("well", 2.5F, 1.0F);
                    sfx("bell_ready", 1.6F, 0.8F);
                } else if (m == Move.BELL_CASCADE) {
                    cascadeTargetId = target == null ? null : target.getUUID();
                    sfx("bell_ready", 2.2F, 1.25F);
                } else if (m == Move.BELL_BREAKER) {
                    sfx("bell_ready", 2.2F, 0.7F);
                } else {
                    sfx("bell_ready", 2.0F, m == Move.BELL_SUSPEND ? 1.15F : 0.9F);
                }
            }
        }
    }

    private void endMove() {
        entityData.set(MOVE, -1);
        entityData.set(MOVE_T, 0);
        stuck = 0;
        entityData.set(LODGED, false);
        int base = phase() >= 3 ? 2 : phase() == 2 ? 6 : 9;
        cooldown = pace(base + random.nextInt(6));
        // 連携: ときどき、間を置かずに次の技へつなぐ（体力が減るほどつなぎやすい）
        float chain = phase() >= 3 ? 0.65F : phase() == 2 ? 0.55F : 0.35F;
        if (random.nextFloat() < chain) {
            cooldown = 2;
        }
    }

    private int moveLength(Move m) {
        return m == Move.THRUST && stuck > 0 ? THRUST_WINDUP + 6 + STUCK_TICKS : m.length;
    }

    private void tickMove(ServerLevel level, Move m, int t) {
        switch (m) {
            case STAGGER -> tickStagger(level, t);
            case SWEEP_HIGH -> tickSweep(level, t, true);
            case SWEEP_LOW -> tickSweep(level, t, false);
            case TAIL_WHIRL -> tickWhirl(level, t);
            case RAYS -> tickRays(level, t);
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
            case BELL_CASCADE -> tickBellCascade(level, t);
            case BELL_BREAKER -> tickBellBreaker(t);
            case TAIL_SHIELD -> tickShield();
        }
    }

    // ------------------------------------------------------------------ 盾の尾

    /** 盾の間: 相手の方へゆっくり向き直る（回り込めば背中を取れる）。はね返した光を減らす。 */
    private void tickShield() {
        LivingEntity target = getTarget();
        if (target != null && target.isAlive() && moveTicks() < SHIELD_DOWN) {
            float yaw = Mth.approachDegrees(getYRot(), yawTo(target.position()), SHIELD_TURN);
            setYRot(yaw);
            setYBodyRot(yaw);
            setYHeadRot(yaw);
        }
        if (shieldHit() > 0) {
            entityData.set(SHIELD_HIT, shieldHit() - 1);
        }
    }

    /** はね返した瞬間: 光・音・火花（サーバー）。 */
    private void shieldStruck(Vec3 at, float pitch) {
        entityData.set(SHIELD_HIT, SHIELD_FLASH);
        sfx("shield_reflect", 2.6F, pitch);
        if (level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 10, 0.2, 0.25, 0.2, 0.25);
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, at.x, at.y, at.z, 4, 0.15, 0.2, 0.15, 0.03);
        }
    }

    /**
     * 盾の間に正面から当たる飛び道具は、当たる瞬間に撃った相手の方へはね返す（ブリーズと同じ、当たる側が向きを決める仕組み。
     * 速い矢も取りこぼさない）。自分の狐火・砲弾には効かない。
     */
    @Override
    public net.minecraft.world.entity.projectile.ProjectileDeflection deflection(net.minecraft.world.entity.projectile.Projectile projectile) {
        if (projectile instanceof io.github.genichimaruo.singulo.reactor.BlackHoleBomb bomb && !bomb.deflectedBy(this) && isAlive()) {
            if (level() instanceof ServerLevel server) {
                deflectBomb(server, bomb);               // 見張りをすり抜けた爆弾も、当たる瞬間に打ち返す（いつでも）
            }
            return (proj, by, random) -> {
            };
        }
        if (!shieldUp() || projectile.getOwner() == this || !shielded(projectile.position())) {
            return super.deflection(projectile);
        }
        return (p, by, random) -> {
            net.minecraft.world.entity.Entity shooter = p.getOwner();
            double speed = Math.max(1.0, p.getDeltaMovement().length());
            Vec3 dir = shooter != null && shooter.isAlive() && shooter != this
                    ? shooter.getEyePosition().subtract(p.position()) : p.getDeltaMovement().scale(-1);
            dir = dir.lengthSqr() < 1e-6 ? facing() : dir.normalize();
            p.setDeltaMovement(dir.scale(speed));
            p.needsSync = true;
            if (!level().isClientSide()) {
                shieldStruck(p.position(), 0.95F + random.nextFloat() * 0.1F);
            }
        };
    }

    // ------------------------------------------------------------------ ブラックホール爆弾を打ち返す（どんな状況でも）

    /** 近づいてくるブラックホール爆弾を、届く前に打ち返す（離れていく爆弾は、近くにあるときだけ）。 */
    private void deflectBombs(ServerLevel level) {
        for (io.github.genichimaruo.singulo.reactor.BlackHoleBomb bomb : level.getEntitiesOfClass(
                io.github.genichimaruo.singulo.reactor.BlackHoleBomb.class, getBoundingBox().inflate(BOMB_WATCH_RANGE),
                b -> b.isAlive() && !b.captured() && !b.deflectedBy(this))) {
            Vec3 toMe = getBoundingBox().getCenter().subtract(bomb.position());
            if (bomb.getDeltaMovement().dot(toMe) <= 0 && toMe.lengthSqr() > BOMB_SAFE_DISTANCE * BOMB_SAFE_DISTANCE) {
                continue;
            }
            deflectBomb(level, bomb);
        }
    }

    /**
     * 爆弾を打ち返す: 投げた相手が十分に遠ければその相手へ、近ければ相手の向こうへ高く放る（開いても自分が引き込まれない所へ）。
     * 尾で打ち返すので、盾を組んでいなくても、背中からでも返す。
     */
    private void deflectBomb(ServerLevel level, io.github.genichimaruo.singulo.reactor.BlackHoleBomb bomb) {
        net.minecraft.world.entity.Entity shooter = bomb.getOwner();
        Vec3 c = getBoundingBox().getCenter();
        Vec3 v;
        if (shooter != null && shooter.isAlive() && shooter != this && shooter.distanceTo(this) > BOMB_SAFE_DISTANCE + 2) {
            v = shooter.getEyePosition().subtract(bomb.position()).normalize().scale(BOMB_RETURN_SPEED).add(0, 0.15, 0);
        } else {
            Vec3 away = new Vec3(bomb.getX() - c.x, 0, bomb.getZ() - c.z);
            if (away.lengthSqr() < 1e-4) {
                away = facing();
            }
            v = away.normalize().scale(BOMB_RETURN_SPEED).add(0, 0.6, 0);
        }
        Vec3 dir = v;
        bomb.deflect((proj, by, rnd) -> {
            proj.setDeltaMovement(dir);
            proj.needsSync = true;
            proj.hurtMarked = true;
        }, this, net.minecraft.world.entity.EntityReference.of(this), false);
        bomb.markDeflected(this);
        level.sendParticles(ParticleTypes.SONIC_BOOM, bomb.getX(), bomb.getY(), bomb.getZ(), 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, bomb.getX(), bomb.getY(), bomb.getZ(), 12, 0.2, 0.2, 0.2, 0.08);
        sfx("shield_reflect", 3.0F, 0.7F);
    }

    @Override
    public void onFlingHole(ServerLevel level) {
        sfx("shield_reflect", 4.0F, 0.6F);
    }

    /** 水の中でも息が続く（機械の体。沈められても窒息しない）。 */
    @Override
    public boolean canDrownInFluidType(net.neoforged.neoforge.fluids.FluidType type) {
        return false;
    }

    /** 盾で近接攻撃を受け止めた: 相手を押し返し、小さなダメージを返す。 */
    private void parry(LivingEntity attacker) {
        attacker.hurt(damageSources().thorns(this), SHIELD_THORNS);
        Vec3 push = attacker.position().subtract(position()).multiply(1, 0, 1);
        push = push.lengthSqr() < 1e-6 ? facing() : push.normalize();
        attacker.push(push.x * 1.1, 0.35, push.z * 1.1);
        attacker.hurtMarked = true;
        shieldStruck(position().add(push.scale(SHIELD_RADIUS)).add(0, 1.2, 0), 0.75F);
    }

    // ------------------------------------------------------------------ 力場と妨害

    /**
     * 戦いの間の力場と妨害。出現の演出のあと、部屋に挑戦者が入ったら張る（中の人は倒すまで出られず、外からは入れない）。
     * 張っている間は、力場とそのまわりの護衛のアンドロイドを止める。
     */
    private void tickArena(ServerLevel level) {
        if (intruderGuard()) {
            return;                                      // 排除モード: 入り込んだ人を外へ出すので、閉じ込めない
        }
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
        if (!arena.up()) {
            return;
        }
        arenaEmpty = 0;
        entityData.set(FIELD_BASE, BlockPos.containing(base));
        entityData.set(FIELD, 1);
        level.playSound(null, BlockPos.containing(base), io.github.genichimaruo.singulo.registry.SinguloSounds.get("nine_tails.field_up"), SoundSource.HOSTILE, 3.5F, 1.0F);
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
                level.playSound(null, BlockPos.containing(at), io.github.genichimaruo.singulo.registry.SinguloSounds.get("nine_tails.field_down"), SoundSource.HOSTILE, 3.5F, 1.0F);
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
            level.playSound(null, first.x, first.y, first.z, io.github.genichimaruo.singulo.registry.SinguloSounds.get("nine_tails.tail_break"), SoundSource.HOSTILE, 2.5F, 1.0F);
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
            sfx("purge", 3.5F, 1.0F);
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
        if (elapsed == 9) sfx("mask_break", 2.5F, 1.0F);
        if (left == UNMASK_TICKS / 2) {
            sfx("cry", 3.0F, 1.15F);
        }
        if (left <= 0) {
            sfx("bell", 2.0F, 1.35F);
            cooldown = 7;
        }
    }

    // ------------------------------------------------------------------ 尾の刃

    /** 尾の薙ぎ: 高い（立っていると当たる。しゃがむか下がる）・低い（跳ぶ）。前の扇、半径 6。 */
    private void tickSweep(ServerLevel level, int t, boolean high) {
        LivingEntity target = getTarget();
        if (t < SWEEP_HIT - 3 && target != null && target.isAlive()) {
            faceTo(target.position());                    // 構えの間は相手へ向き直る（背中へ回り込んでも逃げられない）
            trackPlane(target);                           // 段差へ逃げても、その高さを薙ぐ
        }
        if (t == SWEEP_HIT) {
            sfx("sweep", 3.0F, 1.0F);
        }
        if (t >= SWEEP_HIT && t <= SWEEP_HIT + 2) {
            for (LivingEntity e : around(SWEEP_RADIUS + 0.5)) {
                if (inFan(e.position(), SWEEP_RADIUS, 170)) {
                    double feet = e.getY() - floor;
                    double head = feet + e.getBbHeight();
                    if (high ? head > HIGH_SWEEP : feet < LOW_SWEEP) {
                        strike("sweep_" + (high ? "high" : "low"), e, 18);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ 必殺技「光砲」

    public int rayCount() {
        return Mth.clamp(Math.min(entityData.get(RAY_LIMIT), tails()), 0, MAX_RAYS);
    }

    public boolean isRayActive(int beam) {
        return beam >= 0 && beam < MAX_RAYS && (RAY_MASK[rayCount()] & (1 << beam)) != 0;
    }

    /** Beam id attached to this physical tail for this cast, or -1 if that tail has no firing barrel. */
    public int rayForTail(int slot) {
        if (slot < 0 || slot >= RAY_FOR_TAIL.length) return -1;
        int beam = RAY_FOR_TAIL[slot];
        return isRayActive(beam) ? beam : -1;
    }

    private static int rayDemand(int fighters) {
        return switch (fighters) {
            case 0 -> 0;
            case 1 -> RAY_COUNT;
            case 2 -> 7;
            default -> MAX_RAYS;
        };
    }

    /** 光線 i の当たる所。 */
    public Vec3 rayPoint(int i) {
        Vector3fc v = entityData.get(RAY_POINTS[i]);
        return Vec3.atLowerCornerOf(entityData.get(CAST_BLOCK)).add(v.x(), v.y(), v.z());
    }

    public Vec3 rayPoint(int i, float partialTick) {
        int t = moveTicks();
        if (lastContactTick >= 0 && previousContacts[i] != null &&
                (lastContactTick == t || continuousContact(i, t, entityData.get(RAY_FACES), rayPoint(i)))) {
            return previousContacts[i].lerp(latestContacts[i], Mth.clamp(tickCount - lastContactAge + partialTick, 0, 1));
        }
        return rayPoint(i);
    }

    /** The block face actually struck, absent when the beam ends over the void. */
    @Nullable
    public Direction rayFace(int i) {
        int code = entityData.get(RAY_FACES) >> (i * 3) & 7;
        return code == 0 ? null : Direction.from3DDataValue(code - 1);
    }

    private void setRayPoint(int i, Vec3 at) {
        entityData.set(RAY_POINTS[i], at.subtract(Vec3.atLowerCornerOf(entityData.get(CAST_BLOCK))).toVector3f());
    }

    /** 光線 i の出どころ（広げた尾の先。体の上に扇に並ぶ。描画も同じ式）。 */
    public Vec3 rayOrigin(int i, Vec3 at, float yaw) {
        Vec3 f = direction(yaw);
        Vec3 right = new Vec3(-f.z, 0, f.x);
        return at.add(0, RAY_RISE[i], 0).add(right.scale(RAY_SIDE[i]))
                .add(f.scale(2.60 + 0.055 * (RAY_RISE[i] - 2.5)));
    }

    /** Head for the wall opposite the challenger, inside the gallery. Try neighbouring bays when a crane or blocks obstruct the route. */
    private void chooseRayPerch(Vec3 challenger) {
        Vec3 c = center();
        double y = groundBelow(c) + RAY_HEIGHT;
        Vec3 outward = c.subtract(challenger).multiply(1, 0, 1);
        outward = outward.lengthSqr() < 0.01 ? facing().scale(-1) : outward.normalize();
        for (double radius : new double[]{RAY_PERCH_RADIUS, 7, 3.5}) {
            for (int degrees : new int[]{0, 45, -45, 90, -90, 135, -135, 180}) {
                Vec3 side = outward.yRot(degrees * Mth.DEG_TO_RAD);
                Vec3 candidate = new Vec3(c.x + side.x * radius, y, c.z + side.z * radius);
                Vec3 forward = side.scale(-1);
                if (clearRayPerch(candidate, forward)) {
                    rayPerch = candidate;
                    rayForward = forward;
                    return;
                }
            }
        }
        // A fully enclosed or rebuilt arena can have no passable bay. The boss still faces out from its actual position.
        rayPerch = position();
        rayForward = outward.scale(-1);
    }

    private boolean clearRayPerch(Vec3 perch, Vec3 forward) {
        Vec3 travel = perch.subtract(position());
        int steps = Math.max(1, Mth.ceil(travel.length()));
        for (int i = 1; i <= steps; i++) {
            if (!level().noBlockCollision(this, getBoundingBox().move(travel.scale((double) i / steps)))) return false;
        }
        float yaw = (float) (Mth.atan2(forward.z, forward.x) * Mth.RAD_TO_DEG) - 90;
        // Another challenger can join during the ascent, before the warning marks lock.
        for (int rank = 0; rank < tails(); rank++) {
            Vec3 socket = rayOrigin(RAY_FOR_TAIL[tailSlot(rank)], perch, yaw);
            if (!level().noBlockCollision(this, new AABB(socket, socket).inflate(0.65))) return false;
        }
        return true;
    }

    /** The tail cannons only traverse the inward-facing half of the deck. Even a challenger running behind the boss cannot turn a ray through it. */
    private Vec3 rayCursorInRange(Vec3 requested) {
        Vec3 deck = clampToRadius(requested, ROOM_RADIUS + 2);
        double ahead = deck.subtract(rayPerch).dot(rayForward);
        return ahead >= RAY_FRONT_CLEARANCE ? deck : deck.add(rayForward.scale(RAY_FRONT_CLEARANCE - ahead));
    }

    private void trackRayTarget(LivingEntity target, int t) {
        // Aim where the torso stands above the challenger's footing, not at the body itself:
        // jumps and knockback must not drag the jets up and down.
        double torso = target.getDimensions(net.minecraft.world.entity.Pose.STANDING).height() * 0.60;
        Vec3 now = new Vec3(target.getX(), footing(target) + torso, target.getZ());
        RayTrack old = rayTracks.get(target.getUUID());
        if (old != null && old.tick == t) return;
        Vec3 velocity = target.getKnownMovement().multiply(1, 0, 1);
        if (old != null && old.tick == t - 1) {
            Vec3 step = now.subtract(old.position).multiply(1, 0, 1);
            // A teleport is a discontinuity; do not turn it into an enormous leading shot.
            velocity = step.lengthSqr() > 1.5 * 1.5 ? Vec3.ZERO : old.velocity.lerp(step, 0.65);
        }
        rayTracks.put(target.getUUID(), new RayTrack(now, velocity, t));
    }

    /** An explicit non-player opponent can practice this cast alone. Gallery players never reserve a cannon. */
    private List<LivingEntity> rayFighters(ServerLevel level) {
        List<Player> players = arena.up() ? arena.insiders(level) : challengers();
        List<LivingEntity> fighters = new ArrayList<>();
        for (Player player : players) {
            if (challenger(player) && inRoom(player.position())) fighters.add(player);
        }
        if (fighters.isEmpty()) {
            var fallback = rayTargetId == null ? getTarget() : level.getEntity(rayTargetId);
            if (fallback instanceof LivingEntity target && !(target instanceof Player)
                    && hittable(target) && inRoom(target.position())) fighters.add(target);
        } else if (fighters.size() > 1) {
            fighters.sort(Comparator.comparing(LivingEntity::getUUID));
            Collections.rotate(fighters, -Math.floorMod(rayPriority, fighters.size()));
        }
        return fighters;
    }

    private Vec3 predictedRayTarget(UUID owner, int leadTicks) {
        RayTrack track = rayTracks.get(owner);
        Vec3 offset = track.velocity.scale(leadTicks);
        if (offset.lengthSqr() > RAY_MAX_LEAD * RAY_MAX_LEAD) {
            offset = offset.normalize().scale(RAY_MAX_LEAD);
        }
        return clampToRadius(track.position.add(offset), ROOM_RADIUS + 2);
    }

    private record RayMark(UUID owner, Vec3 point) {}

    /** Give each fighter an even share of the floor marks. Match barrels to marks from left to right before locking. */
    private void lockRayMarks(List<LivingEntity> fighters) {
        int count = rayCount();
        double turn = random.nextDouble() * Mth.TWO_PI;
        List<RayMark> marks = new ArrayList<>(count);
        Vec3 partyAim = Vec3.ZERO;
        for (int j = 0; j < fighters.size() && j < count; j++) {
            LivingEntity fighter = fighters.get(j);
            UUID owner = fighter.getUUID();
            Vec3 target = predictedRayTarget(owner, RAY_FIRE - RAY_AIM);
            partyAim = partyAim.add(target);
            int share = (count - 1 - j) / fighters.size() + 1;
            double spread = RAY_SPREAD;
            for (LivingEntity other : fighters) {
                if (other == fighter) continue;
                spread = Math.min(spread, Math.max(1.75, .40 * other.position().subtract(fighter.position()).horizontalDistance()));
            }
            for (int k = 0; k < share; k++) {
                double a = turn + Mth.TWO_PI * ((double) k / share + (double) j / count);
                Vec3 mark = target.add(Math.cos(a) * spread, 0, Math.sin(a) * spread);
                marks.add(new RayMark(owner, rayCursorInRange(mark)));
            }
        }
        setAim(partyAim.scale(1.0 / Math.min(count, fighters.size())));
        Vec3 across = new Vec3(-rayForward.z, 0, rayForward.x);
        marks.sort(Comparator.comparingDouble(mark -> across.dot(mark.point())));
        int next = 0;
        for (int beam : RAY_FOR_TAIL) {
            if (!isRayActive(beam)) continue;
            RayMark mark = marks.get(next++);
            rayOwners[beam] = mark.owner();
            rayCursors[beam] = mark.point();
        }
    }

    /** Keep all valid assignments up to each fighter's quota; only surplus or departed fighters' beams retarget. */
    private void balanceRays(List<LivingEntity> fighters) {
        int count = rayCount();
        List<UUID> available = new ArrayList<>(count);
        for (int i = 0; i < count; i++) available.add(fighters.get(i % fighters.size()).getUUID());
        for (int i = 0; i < MAX_RAYS; i++) {
            if (!isRayActive(i) || !available.remove(rayOwners[i])) rayOwners[i] = null;
        }
        for (int i = 0; i < MAX_RAYS; i++) {
            if (isRayActive(i) && rayOwners[i] == null) rayOwners[i] = available.remove(0);
        }
    }

    /** 光砲: 各挑戦者の前方へ読んだ予告を固定し、点火の次の tick から各自の行き先を追う。 */
    private void tickRays(ServerLevel level, int t) {
        Vec3 c = center();
        if (t < RAY_FIRE + RAY_TIME) {
            // Travel applies after AI. Settle one tick before the first clip, including marks on vertical cover.
            double u = Mth.clamp((double) t / (RAY_AIM - 1), 0, 1);
            Vec3 step = origin().lerp(rayPerch, u * u * (3 - 2 * u)).subtract(position());
            setDeltaMovement(step);
            faceTo(position().add(rayForward));
        } else {
            hover(Vec3.ZERO);                             // 撃ち終えたら降りる
        }
        if (t >= RAY_FIRE + RAY_TIME) return;
        List<LivingEntity> fighters = rayFighters(level);
        int demand = Math.min(tails(), rayDemand(fighters.size()));
        // Once warnings appear, losing challengers can retire beams. New barrels must be telegraphed on the next cast.
        entityData.set(RAY_LIMIT, t <= RAY_AIM ? demand : Math.min(demand, entityData.get(RAY_LIMIT)));
        for (LivingEntity fighter : fighters) trackRayTarget(fighter, t);
        if (t < RAY_AIM) return;
        if (rayCount() == 0) {
            entityData.set(RAY_FACES, 0);
            return;
        }
        if (t == RAY_AIM) {
            lockRayMarks(fighters);
            sfx("rays_charge", 4.0F, 1.0F);
        }
        if (t == RAY_FIRE) {
            sfx("rays_fire", 4.0F, 1.0F);
        }
        if (t > RAY_FIRE) {
            balanceRays(fighters);
            int assigned = Math.min(fighters.size(), rayCount());
            Vec3 partyAim = Vec3.ZERO;
            for (int j = 0; j < assigned; j++) {
                partyAim = partyAim.add(predictedRayTarget(fighters.get(j).getUUID(), RAY_TRACK_LEAD));
            }
            setAim(partyAim.scale(1.0 / assigned));
        }
        float yaw = getYRot();
        boolean scorchTerrain = t >= RAY_FIRE && EventHooks.canEntityGrief(level, this);
        int faces = 0;
        for (int i = 0; i < MAX_RAYS; i++) {
            if (!isRayActive(i)) continue;
            Vec3 cursor = rayCursors[i];
            if (t > RAY_FIRE) {
                Vec3 step = predictedRayTarget(rayOwners[i], RAY_TRACK_LEAD).subtract(cursor);
                Vec3 swirl = cursor.subtract(c);
                step = step.add(-swirl.z * 0.004, 0, swirl.x * 0.004);
                double length = step.length();
                if (length > RAY_SPEED) step = step.scale(RAY_SPEED / length);
                cursor = rayCursorInRange(cursor.add(step));
                rayCursors[i] = cursor;
            }
            Vec3 from = rayOrigin(i, position(), yaw);
            // The cursor steers the barrel. The visible jet and its damage both stop at the first solid face beyond or before it.
            Vec3 far = from.add(cursor.subtract(from).normalize().scale(RAY_REACH));
            BlockHitResult wall = level.clip(new ClipContext(from, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            boolean contact = wall.getType() == HitResult.Type.BLOCK;
            Vec3 end = wall.getLocation();
            if (contact) faces |= (wall.getDirection().get3DDataValue() + 1) << (i * 3);
            setRayPoint(i, end);
            if (t >= RAY_FIRE) {
                rayHits(level, t, from, end);
                if (contact && scorchTerrain) NineTailsJetImpact.apply(level, wall);
                // Space the contact sounds across nine tails, including when several hit the same block.
                if (contact && (t - RAY_FIRE + i * 5) % 24 == 0) {
                    level.playSound(null, end.x, end.y, end.z, io.github.genichimaruo.singulo.registry.SinguloSounds.get("nine_tails.scorch"),
                            SoundSource.HOSTILE, 0.65F, 0.9F + random.nextFloat() * 0.2F);
                }
            }
        }
        entityData.set(RAY_FACES, faces);
    }

    private void rayHits(ServerLevel level, int t, Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from);
        if (d.lengthSqr() < 1e-6) return;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(RAY_WIDTH), this::hittable)) {
            if (rayHit.getOrDefault(e.getUUID(), 0) > t) {
                continue;
            }
            AABB box = e.getBoundingBox();
            Vec3 onAxis = closestRayPoint(from, d, box);
            Vec3 body = new Vec3(Mth.clamp(onAxis.x, box.minX, box.maxX), Mth.clamp(onAxis.y, box.minY, box.maxY),
                    Mth.clamp(onAxis.z, box.minZ, box.maxZ));
            if (onAxis.distanceToSqr(body) > RAY_WIDTH * RAY_WIDTH) continue;
            // Check the body itself. An inflated beam ending on a thin wall must not burn its far side.
            HitResult cover = fieldRay(from, body);
            if (cover.getType() == HitResult.Type.BLOCK && cover.getLocation().distanceToSqr(body) > 1e-8) continue;
            rayHit.put(e.getUUID(), t + 5);
            strike("rays", e, 7, SinguloDamageTypes.tailRay(level, this));   // 続けて当たる光は、押さず、足も止めない
            e.igniteForSeconds(4);
        }
    }

    /** Distance from a point on the ray to the solid hitbox is convex along the ray. */
    private static Vec3 closestRayPoint(Vec3 from, Vec3 delta, AABB box) {
        double lo = 0, hi = 1;
        for (int n = 0; n < 14; n++) {
            double t = (lo + hi) * 0.5;
            double x = from.x + t * delta.x, y = from.y + t * delta.y, z = from.z + t * delta.z;
            double slope = (x - Mth.clamp(x, box.minX, box.maxX)) * delta.x
                    + (y - Mth.clamp(y, box.minY, box.maxY)) * delta.y + (z - Mth.clamp(z, box.minZ, box.maxZ)) * delta.z;
            if (slope < 0) lo = t;
            else hi = t;
        }
        return from.add(delta.scale((lo + hi) * 0.5));
    }

    /** 尾の旋回: 構え（尾を引き寄せる）→ 全方位を2回薙ぐ。当たった相手は外へはじき飛ばす。 */
    private void tickWhirl(ServerLevel level, int t) {
        if (t == WHIRL_WINDUP + 1 || t == WHIRL_SECOND) {
            hit.clear();
            sfx("sweep", 3.0F, 0.85F);
        }
        boolean spinning = t > WHIRL_WINDUP && t <= WHIRL_WINDUP + WHIRL_SPIN || t >= WHIRL_SECOND && t < WHIRL_SECOND + WHIRL_SPIN;
        if (!spinning) {
            return;
        }
        Vec3 hub = position().add(0, 0.6, 0);
        for (LivingEntity e : around(WHIRL_RADIUS + 1)) {
            Vec3 rel = e.position().subtract(position()).multiply(1, 0, 1);
            if (rel.length() <= WHIRL_RADIUS + e.getBbWidth() / 2 && e.getY() - floor < 3
                    && fieldRay(hub, e.getBoundingBox().getCenter()).getType() == HitResult.Type.MISS && hit.add(e.getUUID())) {
                strike("tail_whirl", e, 16);
                Vec3 out = rel.lengthSqr() < 1e-4 ? facing() : rel.normalize();
                e.setDeltaMovement(out.x * 1.1, 0.5, out.z * 1.1);
                e.hurtMarked = true;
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
                    strike("tail_dash", e, 19);
                    Vec3 push = dashTo.subtract(dashFrom).normalize();
                    e.setDeltaMovement(push.x * 0.8, 0.4, push.z * 0.8);
                    e.hurtMarked = true;
                }
            }
        }
    }

    /** 尾の叩きつけ: 落ちる所の円 → 尾を束ねて叩きつける（半径 2.4）→ 床を広がる衝撃の輪（跳べばかわせる）。 */
    private void tickSlam(ServerLevel level, int t) {
        LivingEntity target = getTarget();
        if (t < SLAM_HIT - 5 && target != null && target.isAlive()) {
            setAim(target.position());                    // 落ちる所は、最後の5 tick まで相手を追う
            faceTo(target.position());
            trackPlane(target);
        }
        Vec3 at = slamPoint();
        if (t == SLAM_HIT) {
            level.playSound(null, at.x, at.y, at.z, io.github.genichimaruo.singulo.registry.SinguloSounds.get("nine_tails.slam"), SoundSource.HOSTILE, 3.0F, 1.0F);
            level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.3, at.z, 1, 0, 0, 0, 0);
            for (LivingEntity e : around(12)) {
                if (e.position().subtract(at).horizontalDistance() <= SLAM_RADIUS + e.getBbWidth() / 2 && hit.add(e.getUUID())) {
                    strike("tail_slam", e, 21);
                }
            }
        }
        if (t > SLAM_HIT && t <= SLAM_HIT + SLAM_WAVE) {
            double r = shockwaveRadius(t);
            for (LivingEntity e : around(r + 2)) {
                double d = e.position().subtract(at).horizontalDistance();
                if (Math.abs(d - r) < 0.7 && e.getY() - at.y < 0.5 && hit.add(e.getUUID())) {
                    strike("shockwave", e, 11);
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
            sfx("lance", 3.0F, 1.0F);
        }
        if (t > THRUST_WINDUP && t <= THRUST_WINDUP + 4) {
            Vec3 tip = dashFrom.lerp(dashTo, (t - THRUST_WINDUP) / 4.0);
            lanceHits(dashFrom, tip, "thrust", 24);
            if (t == THRUST_WINDUP + 4 && lanceBlocked) {
                stuck = STUCK_TICKS;                       // 壁に刺さった: 抜けるまで動けない
                entityData.set(LODGED, true);
                sfx("lodged", 3.0F, 1.0F);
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
            sfx("lance", 2.5F, 0.95F + k * 0.1F);
            lanceHits(dashFrom, dashTo, "triple_thrust", 12);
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
        if (!isSilent()) {
            level.playSound(null, muzzle.x, muzzle.y, muzzle.z, io.github.genichimaruo.singulo.registry.SinguloSounds.get("nine_tails.shot"),
                    SoundSource.HOSTILE, 2.5F, 0.95F + random.nextFloat() * 0.1F);
        }
    }

    /** 床を薙ぐ光線: 扇の予告のあと、床すれすれの光線が 120° をなぞる（跳べば越えられる）。壁で止まる。 */
    private void tickBeam(ServerLevel level, int t) {
        if (t == BEAM_WINDUP) {
            sfx("beam", 3.0F, 1.0F);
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
                    strike("beam", e, 15);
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
    public static Vec3 beamEnd(Level level, Vec3 base, Vec3 dir, net.minecraft.world.entity.@Nullable Entity self) {
        Vec3 from = base.add(0, 0.5, 0);
        Vec3 to = from.add(dir.scale(BEAM_LENGTH));
        HitResult wall = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                self != null ? net.minecraft.world.phys.shapes.CollisionContext.of(self) : net.minecraft.world.phys.shapes.CollisionContext.empty()));
        return wall.getType() == HitResult.Type.MISS ? to : wall.getLocation();
    }

    /** 曲射: 尾から上へ撃った砲弾が、床の予告の円に落ちてくる（挑戦者の足元と、その近くへ）。 */
    private void tickMortar(ServerLevel level, int t) {
        if (t == MORTAR_LAUNCH) {
            sfx("mortar", 3.0F, 1.0F);
            List<Vec3> spots = new ArrayList<>();
            for (Player p : challengers()) {
                spots.add(p.position());
            }
            LivingEntity target = getTarget();
            Vec3 base = target != null ? target.position() : aim();
            for (int i = 0; i < 3 + phase(); i++) {
                spots.add(base.add(random.nextDouble() * 5 - 2.5, 0, random.nextDouble() * 5 - 2.5));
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
        if (m == Move.GRAVITY_WELL || m == Move.BELL_SUSPEND || m == Move.BELL_CASCADE) {
            setAim(groundMark(source, target));
            return;
        }
        Vec3 at = clampToRoom(target);
        at = new Vec3(at.x, groundBelow(at), at.z);
        if (at.subtract(source).horizontalDistanceSqr() < 1.0e-6) {
            at = source.add(facing());
        }
        setAim(at);
    }

    private Vec3 groundMark(Vec3 source, Vec3 target) {
        Vec3 at = clampToRoom(target);
        at = new Vec3(at.x, groundBelow(at), at.z);
        Vec3 from = source.add(0, 0.65, 0);
        Vec3 to = at.add(0, 0.65, 0);
        HitResult wall = fieldRay(from, to);
        if (wall.getType() == HitResult.Type.MISS) return at;
        Vec3 near = wall.getLocation().subtract(to.subtract(from).normalize().scale(0.1));
        return new Vec3(near.x, groundBelow(near), near.z);
    }

    private HitResult fieldRay(Vec3 from, Vec3 to) {
        return level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
    }

    /** Feet determine which marked floor region a target occupies. Walls and floors screen pulses. */
    private List<LivingEntity> fieldTargets(Vec3 center, double radius) {
        AABB area = new AABB(center.x - radius, center.y - 0.4, center.z - radius,
                center.x + radius, center.y + GRAVITY_HEIGHT, center.z + radius);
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
            level().playSound(null, mark.x, mark.y, mark.z, io.github.genichimaruo.singulo.registry.SinguloSounds.get("nine_tails.well_crush"),
                    SoundSource.HOSTILE, 2.5F, 1.0F);
        }
        for (LivingEntity e : fieldTargets(mark, WELL_RADIUS)) {
            Vec3 inward = mark.subtract(e.position()).multiply(1, 0, 1);
            double range = inward.length();
            if (range > WELL_RADIUS || e.getType().builtInRegistryHolder().is(SinguloTags.GRAVITY_IMMUNE)) {
                continue;
            }
            if (t == WELL_HIT) {
                if (range <= WELL_CORE) {
                    strike("gravity_well", e, 30);
                }
            } else if (range > 0.15) {
                Vec3 direction = inward.scale(1 / range);
                // ServerPlayer reports actual client travel here. Velocity packets replace all three
                // components, so preserve the target's run and jump between pull pulses.
                Vec3 velocity = e.getKnownMovement();
                double impulse = Mth.clamp(0.32 - velocity.dot(direction), 0, 0.23);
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
            sfx("bell", 2.2F, 1.3F);
            gatePulse(0);
        } else if (t == GATE_SECOND) {
            sfx("bell", 2.4F, 0.8F);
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
                strike("bell_gate", e, 22);
            }
        }
    }

    private void tickBellPeal(int t) {
        if (t != PEAL_FIRST && t != PEAL_SECOND) {
            return;
        }
        boolean outer = t == PEAL_FIRST;
        sfx("bell", 2.4F, outer ? 0.7F : 1.45F);
        Vec3 base = origin();
        for (LivingEntity e : fieldTargets(base, PEAL_OUTER)) {
            double radius = e.position().subtract(base).horizontalDistance();
            if (outer ? radius >= PEAL_INNER && radius <= PEAL_OUTER : radius < PEAL_INNER) {
                strike("bell_peal", e, outer ? 22 : 27);
            }
        }
    }

    private void tickBellSuspend(int t) {
        if (t != SUSPEND_HIT) {
            return;
        }
        sfx("bell", 2.2F, 1.5F);
        Vec3 mark = aim();
        for (LivingEntity e : fieldTargets(mark, SUSPEND_RADIUS)) {
            if (e.position().subtract(mark).horizontalDistance() > SUSPEND_RADIUS
                    || e.getType().builtInRegistryHolder().is(SinguloTags.GRAVITY_IMMUNE) || e.onGround() && e.isShiftKeyDown()) {
                continue;
            }
            Vec3 v = e.getKnownMovement();
            strike("bell_suspend", e, 22);
            e.setDeltaMovement(v.x, Math.max(v.y, 0.72), v.z);
            e.hurtMarked = true;
        }
    }

    public static int cascadeBeat(float t) {
        if (t >= CASCADE_FIRST + 2 * CASCADE_GAP - CASCADE_LOCK) return 2;
        return t >= CASCADE_FIRST + CASCADE_GAP - CASCADE_LOCK ? 1 : 0;
    }

    /** Each new rune locks before its bell rings, even when the marked player keeps moving. */
    private void tickBellCascade(ServerLevel level, int t) {
        int beat = cascadeBeat(t);
        int impact = CASCADE_FIRST + beat * CASCADE_GAP;
        if (beat > 0 && t == impact - CASCADE_LOCK) {
            LivingEntity target = getTarget();
            if ((target == null || !hittable(target)) && cascadeTargetId != null
                    && level.getEntity(cascadeTargetId) instanceof LivingEntity previous) {
                target = previous;
            }
            if (target != null && hittable(target) && inRoom(target.position())) {
                setAim(groundMark(origin(), target.position()));
            }
            sfx("bell_ready", 2.0F, beat == 1 ? 1.3F : 0.8F);
        }
        if (t != impact) return;
        boolean finalBeat = beat == 2;
        Vec3 mark = aim();
        double radius = finalBeat ? CASCADE_FINISH_RADIUS : CASCADE_RADIUS;
        float pitch = finalBeat ? 0.74F : 1.15F + beat * 0.28F;
        sfx("bell", 2.2F, pitch);
        level.playSound(null, mark.x, mark.y, mark.z, io.github.genichimaruo.singulo.registry.SinguloSounds.get("nine_tails.orb"), SoundSource.HOSTILE, 1.7F, pitch);
        level.sendParticles(ParticleTypes.END_ROD, mark.x, mark.y + 0.15, mark.z, finalBeat ? 14 : 8, radius * 0.45, 0.11, radius * 0.45, 0.06);
        for (LivingEntity e : fieldTargets(mark, radius)) {
            if (e.position().subtract(mark).horizontalDistanceSqr() <= radius * radius) {
                strike("bell_cascade", e, finalBeat ? 28 : 18);
            }
        }
    }

    public static double breakerRadius(float t) {
        return Mth.lerp(Mth.clamp((t - BREAKER_HIT) / BREAKER_TRAVEL, 0, 1), BREAKER_START, BREAKER_END);
    }

    /** A travelling gravity front. The center and the open sector behind the two bells stay safe. */
    private void tickBellBreaker(int t) {
        if (t < BREAKER_HIT || t > BREAKER_HIT + BREAKER_TRAVEL) return;
        if (t == BREAKER_HIT) {
            sfx("bell_wave", 3.0F, 0.72F);
            sfx("bell_impact", 0.82F, 0.9F);
        }
        Vec3 base = origin();
        Vec3 forward = gateForward();
        double radius = breakerRadius(t);
        double arc = Math.cos(Math.toRadians(BREAKER_HALF_ARC));
        for (LivingEntity e : fieldTargets(base, radius + BREAKER_HALF_WIDTH)) {
            Vec3 rel = e.position().subtract(base);
            double distance = rel.horizontalDistance();
            if (Math.abs(distance - radius) > BREAKER_HALF_WIDTH
                    || rel.dot(forward) < distance * arc || !hit.add(e.getUUID())) continue;
            strike("bell_breaker", e, 26);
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
        strike(attack, e, damage, damageSources().mobAttack(this));
    }

    private void strike(String attack, LivingEntity e, float damage, DamageSource source) {
        hurtWith(attack, e, source, BossScaling.hardMode() ? damage * 1.25F : damage);
    }

    private List<Player> challengers() {
        Vec3 c = center();
        return level().getEntitiesOfClass(Player.class, new AABB(c, c).inflate(ROOM_RADIUS + 2, 10, ROOM_RADIUS + 2), RuinBoss::challenger);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (unmaskTicks() > 0 && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false;                                // 面が割れる演出のあいだは傷つかない
        }
        if (shieldUp() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && source.getSourcePosition() != null
                && shielded(source.getSourcePosition())) {
            // 盾の正面: 近接攻撃ははね返し、爆発なども受け止める（飛び道具は deflection で、当たる前にはね返している）
            if (!level().isClientSide() && source.getDirectEntity() instanceof LivingEntity attacker && attacker != this) {
                parry(attacker);
            }
            return false;
        }
        if (source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.Projectile) {
            lastShot = tickCount;                        // 飛び道具で撃たれた: しばらく盾の尾を選びやすい
        }
        if (move() == Move.RAYS && moveTicks() >= RAY_FIRE + RAY_TIME && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            amount *= RAY_EXPOSED_DAMAGE;                // 光砲を撃ち終えて降りる間は、もろい
        }
        if (stuck > 0 && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            amount *= STUCK_DAMAGE;                      // 尾が壁に刺さって動けない間は、もろい
        }
        return super.hurtServer(level, source, amount);
    }

    /** 体力が尽きても倒れず、尾が落ちて素顔になる（コマンドの /kill は、そのまま倒れる）。 */
    @Override
    public void die(DamageSource source) {
        if (phase() < 3 && !source.is(DamageTypes.GENERIC_KILL) && !isRemoved()) {
            unmask();
            return;
        }
        boolean wasDead = dead;
        super.die(source);
        if (wasDead || !dead) return;
        entityData.set(MOVE, -1);
        lowerArena(true);                                // 倒されたら力場が解け、止めたアンドロイドが動き出す
    }

    @Override
    protected void onDeathTick(ServerLevel level, int t) {
        if (t % 3 == 0) {
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 1, getZ(), 6, 0.4, 0.6, 0.4, 0.03);
        }
        if (t == DEATH_TICKS * 8 / 10) {
            level.sendParticles(net.minecraft.core.particles.ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFFFFF), getX(), getY() + 1, getZ(), 1, 0, 0, 0, 0);
            level.playSound(null, blockPosition(), io.github.genichimaruo.singulo.registry.SinguloSounds.get("nine_tails.death"), SoundSource.HOSTILE, 3.0F, 1.0F);
        }
        if (t == DEATH_TICKS - 1) {
            sfx("bell", 1.8F, 0.8F);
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
        return cannonMuzzle(slot, position(), getYRot());
    }

    public Vec3 cannonMuzzle(int slot, Vec3 at, float yaw) {
        Vec3 f = direction(yaw);
        double side = (slot - 4) * 0.65;
        Vec3 socket = at.add(f.scale(1.25)).add(-f.z * side, slot == 4 ? 2.8 : 1.45, f.x * side);
        // A barrel folded against a wall fires from the near side, never from inside cover.
        Vec3 from = at.add(0, 1.4, 0);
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
        return clampToRadius(p, ROOM_RADIUS - getBbWidth() / 2 - 0.3);
    }

    private Vec3 clampToRadius(Vec3 p, double max) {
        Vec3 c = center();
        Vec3 rel = p.subtract(c).multiply(1, 0, 1);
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
        return io.github.genichimaruo.singulo.registry.SinguloSounds.get("nine_tails.hurt");
    }

    @Override
    protected SoundEvent getDeathSound() {
        return null;
    }

    @Override
    public void addAdditionalSaveData(ValueOutput tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("phase", phase());
        tag.putInt("tails", tails());
        tag.putInt("unmask_ticks", unmaskTicks());
        tag.putInt("purge_tails", purgeTails());
        CompoundTag arenaTag = new CompoundTag();
        arena.save(arenaTag);
        for (String key : java.util.List.of("arena", "arena_floor")) {
            var value = arenaTag.get(key);
            if (value != null) tag.store(key, com.mojang.serialization.Codec.PASSTHROUGH,
                    new com.mojang.serialization.Dynamic<>(net.minecraft.nbt.NbtOps.INSTANCE, value));
        }
        if (anchor != null) {
            tag.putDouble("anchor_x", anchor.x);
            tag.putDouble("anchor_y", anchor.y);
            tag.putDouble("anchor_z", anchor.z);
        }
    }

    @Override
    public void readAdditionalSaveData(ValueInput tag) {
        super.readAdditionalSaveData(tag);
        if (home != null && !HologramFloor.localAnchor(this, Vec3.atCenterOf(home))) {
            home = null;
            clearHome();
        }
        entityData.set(PHASE, Mth.clamp(tag.getIntOr("phase", 1), 1, 3));
        entityData.set(TAILS, Mth.clamp(tag.getIntOr("tails", 9), 0, 9));
        entityData.set(UNMASK, Mth.clamp(tag.getIntOr("unmask_ticks", 0), 0, UNMASK_TICKS));
        entityData.set(PURGE_TAILS, Mth.clamp(tag.getIntOr("purge_tails", 0), 0, 9));
        CompoundTag arenaTag = new CompoundTag();
        for (String key : java.util.List.of("arena", "arena_floor")) {
            tag.read(key, com.mojang.serialization.Codec.PASSTHROUGH)
                    .ifPresent(value -> arenaTag.put(key, value.convert(net.minecraft.nbt.NbtOps.INSTANCE).getValue()));
        }
        arena.load(arenaTag);
        if (arena.up()) {
            entityData.set(FIELD_BASE, BlockPos.containing(arena.base()));
            entityData.set(FIELD, FIELD_RISE + 2);
        } else {
            entityData.set(FIELD, 0);
        }
        Vec3 candidate = new Vec3(tag.getDoubleOr("anchor_x", Double.NaN), tag.getDoubleOr("anchor_y", Double.NaN),
                tag.getDoubleOr("anchor_z", Double.NaN));
        anchor = HologramFloor.localAnchor(this, candidate) ? candidate : null;
        setNoGravity(phase() < 3);
        if (phase() >= 3) {
            setBarName(Component.translatable(getType().getDescriptionId() + ".unmasked"));
        }
        refreshDimensions();
    }
}
