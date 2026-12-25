package io.github.genichimaruo.singulo.android;

import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * 大鎌型アンドロイド「エクリプス」。白銀の髪に黒のインナーカラーと、日食の縁のような白い光。頭の後ろに黒い光輪を戴く。
 * 設計は最後の記録者の光輪の中に眠っていて、特異点封入台で読み出す（運に左右されない）。
 *
 * <p>一撃の重さではなく、敵を1か所へ集めるのがいちばんうまい型。まとめた敵は、刀型の一閃や放電型のアークがよく通る。
 * <ul>
 * <li>刈り取り: 大鎌で前の広い扇を刈り、当てた相手を押し返さずに手前へ引き込む。当たれば「返し刃」で斬り上げ、軽く浮かせる。</li>
 * <li>引き寄せ: 離れた相手を、重力でまとめて目の前へ引き寄せる（壁の向こうには届かない）。</li>
 * <li>月輪: 腰の後ろの一対の円刃を、左右から挟むように投げる。行きと帰りに1回ずつ当たり、帰りは相手を手前へ引きずる。
 * 引き寄せの届かない所と、ボスや飛ぶ相手に使う。</li>
 * <li>影渡り: 足元の黒い円へ沈み、1体だけの手ごわい相手の背後から現れて斬る（安全に立てる所がなければ使わない）。</li>
 * <li>大技「皆既」: 前に小さな黒い太陽を開いて周りの敵を集め、閉じるのに合わせて一閃する。ブロックや落ちた物には触れない。</li>
 * <li>合技「四重皆既」: 同じ持ち主の、型の違う仲間が3体そばにいるときだけ撃てる。仲間の光で大きな黒い太陽を育て、まとめて斬る。</li>
 * <li>待機中: 手のひらに小さな日食を浮かべて眺める。</li>
 * </ul>
 * ボスと、吹き飛ばしを受けない相手は動かない（刃は当たる）。
 */
public class ScytheAndroid extends RuinAndroid {
    public static final int ACCENT = 0xFFF4DE;

    public static final int STATE_REAP_WINDUP = 130;
    public static final int STATE_REAP = 131;
    public static final int STATE_HOOK = 132;
    public static final int STATE_TOTALITY = 133;
    public static final int STATE_TOTALITY_CUT = 134;
    public static final int STATE_PLAY = 135;
    public static final int STATE_RISE = 136;
    public static final int STATE_RINGS = 137;
    public static final int STATE_SHADOW = 138;
    public static final int STATE_SHADOW_CUT = 139;
    public static final int STATE_GRAND_CALL = 140;
    public static final int STATE_GRAND = 141;
    public static final int STATE_GRAND_CUT = 142;

    public static final int REAP_WINDUP = 9, REAP = 9, REAP_HIT = 2;
    public static final int HOOK = 18, HOOK_PULL = 8;
    /** 皆既: 黒い太陽が開ききって引き始める tick と、開いている長さ、武器の改造1回ごとにのびる長さ。 */
    public static final int TOTALITY_OPEN = 8, TOTALITY = 44, TOTALITY_STEP = 10;
    /** 皆既の終わりに、大鎌を引いて一閃の構えに移る長さ。 */
    public static final int TOTALITY_READY = 9;
    public static final int CUT = 16, CUT_HIT = 2;
    public static final int PLAY = 100;
    /** 刈り取りが当たったとき、返し刃へつなぐ tick と、返し刃の長さ・当たる tick。 */
    public static final int REAP_CHAIN = 6, RISE = 14, RISE_HIT = 5;
    /** 月輪: 手を離れる・いちばん遠くで折り返す・手に戻る tick と、全体の長さ。 */
    public static final int RINGS_THROW = 7, RINGS_TURN = 17, RINGS_CATCH = 27, RINGS = 34;
    /** 影渡り: 沈みきって移る tick。現れたあとの長さと、当たる tick。 */
    public static final int SHADOW = 11, SHADOW_CUT = 19, SHADOW_HIT = 8;

    /** 合技: 仲間を待つ短い方と長い方（そろわなければ取りやめ）・黒い太陽の長さ・一閃の長さと当たる tick。 */
    public static final int GRAND_CALL = 14, GRAND_WAIT = 60, GRAND = 56, GRAND_CUT = 24, GRAND_HIT = 3;
    /** 合技に要る、型の違う仲間の数。 */
    public static final int PARTNERS = 3;

    public static final double REAP_REACH = 3.6, REAP_ARC = 220;
    public static final double HOOK_RADIUS = 8, HOOK_ARC = 150;
    public static final double GATHER_RADIUS = 7, CUT_RADIUS = 3.5;
    public static final double RISE_REACH = 3.4, RISE_ARC = 170;
    /** 円刃の届く距離・横へのふくらみ・当たる太さ。 */
    public static final double RINGS_REACH = 12, RINGS_BULGE = 2.6, RINGS_GRAZE = 0.7;
    public static final double SHADOW_REACH = 12, SHADOW_ARC = 120;
    public static final double PARTNER_RANGE = 20, GRAND_GATHER = 11, GRAND_RADIUS = 6;
    /** 武器の改造1回ごとに、引き寄せと皆既の届く半径がのびる分。 */
    public static final double RADIUS_STEP = 1;
    /** 刈り取りと引き寄せで集める所（体の前。大鎌の間合いの中）と、黒い太陽を開く所。 */
    public static final double GATHER_FRONT = 1.9, CORE_FRONT = 3.2, CORE_HEIGHT = 1.2;

    static final float REAP_DAMAGE = 6, HOOK_DAMAGE = 2, TIDE_DAMAGE = 1, CUT_DAMAGE = 12;
    static final float RISE_DAMAGE = 4, RINGS_OUT_DAMAGE = 4, RINGS_BACK_DAMAGE = 3, SHADOW_DAMAGE = 9, GRAND_DAMAGE = 40;
    /** 黒い太陽の中で、潮汐のダメージが入る間（tick）。 */
    static final int TIDE_INTERVAL = 10;

    static final int COST_REAP = 90, COST_HOOK = 120, COST_TOTALITY = 400;
    static final int COST_RISE = 45, COST_RINGS = 110, COST_SHADOW = 160, COST_GRAND = 400;

    /** 作業の速さ（珍しい型の強み）。 */
    public static final float WORK_PACE = 1.5F;
    private static final net.minecraft.resources.Identifier WORK_SPEED_ID = io.github.genichimaruo.singulo.Singulo.id("scythe_work_speed");

    /** 黒い太陽の位置、または円刃の折り返す所（基準点からの差）。 */
    private static final EntityDataAccessor<BlockPos> FX_ORIGIN = SynchedEntityData.defineId(ScytheAndroid.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<org.joml.Vector3fc> CORE_AT = SynchedEntityData.defineId(ScytheAndroid.class, EntityDataSerializers.VECTOR3);
    /** 円刃が横へふくらむ割合（狭い所では、壁に当たらないように細くなる）。 */
    private static final EntityDataAccessor<Float> RINGS_OPEN = SynchedEntityData.defineId(ScytheAndroid.class, EntityDataSerializers.FLOAT);

    /** 手元だけ: 大鎌を出している割合（各部の動きへの割り振りは ScytheGear.Drawn）。 */
    private float scytheOut = 1, scytheOutO = 1;
    /** 大鎌を出し入れする速さ（1 tick の割合）: 接敵・取り出す・作業や休憩の前にしまう・眠る前にしまう。 */
    private static final float DRAW_COMBAT = 0.2F, DRAW = 0.065F, STOW = 0.08F, STOW_NAP = 0.045F;
    /** 合技に力を貸している仲間（エンティティの番号。いなければ -1）。 */
    private static final List<EntityDataAccessor<Integer>> PARTNER_IDS = List.of(
            SynchedEntityData.defineId(ScytheAndroid.class, EntityDataSerializers.INT),
            SynchedEntityData.defineId(ScytheAndroid.class, EntityDataSerializers.INT),
            SynchedEntityData.defineId(ScytheAndroid.class, EntityDataSerializers.INT));
    /** 月輪を投げた所（壁際で手を引いた分も含む、折り返し点と同じ基準点からの差）。 */
    private static final EntityDataAccessor<org.joml.Vector3fc> RINGS_START = SynchedEntityData.defineId(ScytheAndroid.class, EntityDataSerializers.VECTOR3);
    /** サーバーだけ: 合技に呼んだ仲間。 */
    private List<RuinAndroid> partners = List.of();
    /** サーバーだけ: 今の月輪で、行きと帰りにもう当てた相手。 */
    private final java.util.Set<Integer> cutOut = new java.util.HashSet<>(), cutBack = new java.util.HashSet<>();
    private int nextPlay = 20 * (10 + random.nextInt(12));

    public ScytheAndroid(EntityType<? extends ScytheAndroid> type, Level level) {
        super(type, level);
    }

    /** 敵の真ん中で戦うので、換装型より少し丈夫で、押されにくい。 */
    public static AttributeSupplier.Builder createAttributes() {
        return RuinAndroid.createAttributes()
                .add(Attributes.MAX_HEALTH, 36)
                .add(Attributes.ARMOR, 6)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.5)
                .add(Attributes.FOLLOW_RANGE, 40);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(FX_ORIGIN, BlockPos.ZERO);
        builder.define(CORE_AT, new Vector3f());
        builder.define(RINGS_OPEN, 1F);
        for (var id : PARTNER_IDS) builder.define(id, -1);
        builder.define(RINGS_START, new Vector3f());
    }

    @Override
    public AndroidKind kind() {
        return AndroidKind.SCYTHE;
    }

    /** 珍しい型の強み: バックパックを内蔵している。 */
    @Override
    public boolean builtInPack() {
        return true;
    }

    /** 珍しい型の強み: バッテリーを1つ内蔵している（充電の満タンが1.5倍）。 */
    @Override
    public int builtInBatteries() {
        return 1;
    }

    @Override
    public int workTicks(int ticks) {
        return Math.max(1, Math.round(ticks / WORK_PACE));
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
        return s >= STATE_REAP_WINDUP && s <= STATE_GRAND_CUT && s != STATE_PLAY;
    }

    /** 引き寄せの届く半径（武器の改造でのびる）。 */
    public double hookRadius() {
        return HOOK_RADIUS + RADIUS_STEP * weaponLevel();
    }

    /** 黒い太陽が敵を集める半径（武器の改造でのびる）。 */
    public double gatherRadius() {
        return GATHER_RADIUS + RADIUS_STEP * weaponLevel();
    }

    /** 黒い太陽が開いている長さ（武器の改造でのびる）。 */
    public int totalityTicks() {
        return TOTALITY + TOTALITY_STEP * weaponLevel();
    }

    @Override
    protected double moveReach() {
        return switch (state()) {
            case STATE_TOTALITY, STATE_TOTALITY_CUT -> CORE_FRONT + gatherRadius() + 1;
            case STATE_HOOK -> hookRadius() + 1;
            case STATE_RINGS -> RINGS_REACH + 2;
            case STATE_GRAND_CALL, STATE_GRAND, STATE_GRAND_CUT -> RINGS_REACH + GRAND_RADIUS + 2;
            case STATE_REAP_WINDUP, STATE_REAP, STATE_RISE, STATE_SHADOW, STATE_SHADOW_CUT -> REAP_REACH + 1;
            default -> 1.5;                       // 担いだ大鎌は、体の箱からはみ出す
        };
    }

    /** 飛ぶ相手への円刃と、頭上に開く合技の黒い太陽は、上にも大きくはみ出す。 */
    @Override
    public AABB getBoundingBoxForCulling() {
        int s = state();
        return s == STATE_RINGS || leadingGrand(s) ? super.getBoundingBoxForCulling().inflate(0, 10, 0)
                : super.getBoundingBoxForCulling();
    }

    /** 大鎌を手に出しているか（作業・休憩・充電の間はしまう。大きいので、座ると椅子や床に刺さる）。 */
    private boolean scytheHeld() {
        int s = state();
        return (s == STATE_IDLE || s == STATE_PLAY || combat(s)) && !weaponStowed() && !napping();
    }

    /** 大鎌を出している割合（0〜1。クライアント）。 */
    public float scytheOut(float partialTick) {
        return Mth.lerp(partialTick, scytheOutO, scytheOut);
    }

    /** 大鎌をしまい終えてから眠り込む。 */
    @Override
    public boolean dozing() {
        return super.dozing() && scytheOut < 0.1F;
    }

    /** クライアント: 大鎌の出し入れを進める。 */
    private void tickStow() {
        boolean held = scytheHeld(), fighting = combat(state());
        float scythe = held ? 1 : 0;
        if (tickCount <= 1) {                           // 見え始めたときにもう寝ている個体は、しまう動きを見せない
            scytheOutO = scytheOut = scythe;
            return;
        }
        if (!fighting && !isSilent() && scytheOut == 1 - scythe) {
            level().playLocalSound(getX(), getY() + 1, getZ(), io.github.genichimaruo.singulo.registry.SinguloSounds.get("android.scythe_play"),
                    getSoundSource(), 0.35F, held ? 1.15F : 0.85F, false);
        }
        scytheOutO = scytheOut;
        scytheOut = Mth.approach(scytheOut, scythe, fighting ? DRAW_COMBAT : held ? DRAW : state() == STATE_IDLE ? STOW_NAP : STOW);
    }

    // ------------------------------------------------------------------ 技

    private Vec3 forward() {
        return Vec3.directionFromRotation(0, yBodyRot);
    }

    private void sound(String name, float volume, float pitch) {
        playSound(io.github.genichimaruo.singulo.registry.SinguloSounds.get("android." + name), volume, pitch);
    }

    private boolean blocked(Vec3 from, Vec3 to) {
        return level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS;
    }

    /** 黒い太陽の中心。 */
    public Vec3 core() {
        return Vec3.atLowerCornerOf(entityData.get(FX_ORIGIN)).add(new Vec3(entityData.get(CORE_AT)));
    }

    /** 引き寄せてよい相手か。ボス・乗り物に乗った相手・吹き飛ばしを受けない相手は動かさない。 */
    private static boolean pullable(LivingEntity e) {
        return !isBoss(e) && !e.is(net.neoforged.neoforge.common.Tags.EntityTypes.BOSSES) && !e.isPassenger()
                && e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) < 1;
    }

    /** e を to の手前で止まる速さで、小さく浮かせて引く（吹き飛ばし耐性の分だけ弱い）。引いたか。 */
    private static boolean pull(LivingEntity e, Vec3 to) {
        if (!pullable(e)) return false;
        Vec3 way = to.subtract(e.position()).multiply(1, 0, 1);
        double weight = 1 - Math.max(0, e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
        // 浮いている間の空気の抵抗と着地後のすべりを合わせると、初速のおよそ5.3倍進む
        Vec3 v = way.scale(weight / 5.3);
        if (v.length() > 1.8) v = v.normalize().scale(1.8);
        e.setDeltaMovement(v.x, 0.24 * weight, v.z);
        e.hurtMarked = true;
        return true;
    }

    /** 体の前の扇（半径 reach、角度 arc 度）の中の、見えている相手。 */
    private List<LivingEntity> inFront(double reach, double arc) {
        Vec3 look = forward();
        double cos = Math.cos(Math.toRadians(arc / 2));
        return level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(reach, 2.5, reach), e -> {
            if (!canHit(e)) return false;
            Vec3 to = e.position().subtract(position()).multiply(1, 0, 1);
            double dist = to.length();
            return dist <= reach + e.getBbWidth() / 2 && (dist < 0.6 || to.scale(1 / dist).dot(look) >= cos) && hasLineOfSight(e);
        });
    }

    /** 刈り取り: 前の広い扇を刈り、当てた相手を体の前へ引き込む。当たった数を返す。 */
    public int reap() {
        Vec3 to = position().add(forward().scale(GATHER_FRONT));
        int hits = 0;
        for (LivingEntity e : inFront(REAP_REACH, REAP_ARC)) {
            if (e.hurtOrSimulate(damageSources().mobAttack(this), REAP_DAMAGE)) {
                hits++;
                pull(e, to);                      // ダメージの押し返しを上書きする
            }
        }
        sound("scythe_reap", 1.0F, 0.95F + random.nextFloat() * 0.1F);
        return hits;
    }

    /** 引き寄せ: 前の広い扇の相手を、まとめて目の前へ引く。引いた数を返す。 */
    public int hook(ServerLevel level) {
        Vec3 to = position().add(forward().scale(GATHER_FRONT));
        int pulled = 0;
        for (LivingEntity e : inFront(hookRadius(), HOOK_ARC)) {
            e.hurtOrSimulate(damageSources().mobAttack(this), HOOK_DAMAGE);
            if (e.isAlive() && pull(e, to)) pulled++;
            Vec3 c = e.getBoundingBox().getCenter();
            sparks(level, c, 5, 0.25);
        }
        return pulled;
    }

    /** 皆既の始まり: 体の前（壁があればその手前）に黒い太陽の場所を決める。 */
    public void openCore() {
        Vec3 from = position().add(0, CORE_HEIGHT, 0), to = from.add(forward().scale(CORE_FRONT));
        var clip = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (clip.getType() != HitResult.Type.MISS) {
            to = from.add(forward().scale(Math.max(0, clip.getLocation().distanceTo(from) - 0.6)));
        }
        placeFx(to);
    }

    void placeFx(Vec3 at) {
        BlockPos o = blockPosition();
        entityData.set(FX_ORIGIN, o);
        entityData.set(CORE_AT, at.subtract(Vec3.atLowerCornerOf(o)).toVector3f());
    }

    /** 黒い太陽から radius の中の、壁に隠れていない相手。 */
    private List<LivingEntity> nearCore(ServerLevel level, double radius) {
        Vec3 c = core();
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(radius),
                e -> canHit(e) && e.getBoundingBox().getCenter().distanceToSqr(c) <= radius * radius
                        && !blocked(c, e.getBoundingBox().getCenter()));
    }

    /** 黒い太陽が開いている間（毎 tick）: 周りの相手を中心へ引く。TIDE_INTERVAL ごとに弱いダメージ。引いた数を返す。 */
    public int gather(ServerLevel level, int t) {
        return gather(level, t, gatherRadius());
    }

    private int gather(ServerLevel level, int t, double radius) {
        Vec3 c = core();
        int pulled = 0;
        for (LivingEntity e : nearCore(level, radius)) {
            if (t % TIDE_INTERVAL == 0) {
                e.invulnerableTime = 0;
                e.hurtOrSimulate(damageSources().mobAttack(this), TIDE_DAMAGE);
            }
            if (!e.isAlive() || !pullable(e)) continue;
            // 遠いほど速く、中心の近くではゆるめて、行き過ぎずに集める。足が床から離れるので、段差や溝でも止まらない
            Vec3 way = c.subtract(e.getBoundingBox().getCenter());
            double dist = way.length(), weight = 1 - Math.max(0, e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
            Vec3 want = dist < 1e-3 ? Vec3.ZERO : way.scale(Math.min(0.5, 0.12 + dist * 0.09) * Math.min(1, dist / 0.8) / dist);
            e.setDeltaMovement(e.getDeltaMovement().lerp(want, 0.5 * weight));
            e.resetFallDistance();
            e.hurtMarked = true;
            pulled++;
        }
        return pulled;
    }

    /** 皆既の一閃: 集めた相手をまとめて斬る。当たった数を返す。 */
    public int totalityCut(ServerLevel level) {
        int hits = 0;
        for (LivingEntity e : nearCore(level, CUT_RADIUS)) {
            e.invulnerableTime = 0;
            if (e.hurtOrSimulate(damageSources().mobAttack(this), CUT_DAMAGE)) hits++;
            Vec3 at = e.getBoundingBox().getCenter();
            sparks(level, at, 10, 0.3);
        }
        sound("scythe_totality_cut", 2.5F, 1.0F);
        return hits;
    }

    /** 返し刃: 刈った向きの逆へ斬り上げ、当てた相手を軽く浮かせる。当たった数を返す。 */
    public int rise() {
        int hits = 0;
        for (LivingEntity e : inFront(RISE_REACH, RISE_ARC)) {
            e.invulnerableTime = 0;                             // 刈り取りのすぐあとに当たる
            if (!e.hurtOrSimulate(damageSources().mobAttack(this), RISE_DAMAGE)) continue;
            hits++;
            if (!pullable(e)) continue;
            double weight = 1 - Math.max(0, e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
            e.setDeltaMovement(0, 0.42 * weight, 0);            // その場で浮かせ、間合いから出さない
            e.hurtMarked = true;
        }
        sound("scythe_rise", 1.0F, 0.96F + random.nextFloat() * 0.08F);
        return hits;
    }

    // ---------- 月輪

    /** 円刃が手を離れ、また戻る所。 */
    private static Vec3 ringHand(Vec3 feet, float yaw) {
        Vec3 f = Vec3.directionFromRotation(0, yaw);
        return feet.add(f.x * 0.5 + f.z * 0.15, 1.15, f.z * 0.5 - f.x * 0.15);
    }

    private Vec3 ringStart() {
        return Vec3.atLowerCornerOf(entityData.get(FX_ORIGIN)).add(new Vec3(entityData.get(RINGS_START)));
    }

    /** 飛んでいる円刃の位置。投げたあとに体が動いても、当たり判定と描画は壁を調べたときと同じ軌道を使う。 */
    public Vec3 ringAt(int side, float t) {
        return ringAt(ringStart(), core(), side, t, entityData.get(RINGS_OPEN));
    }

    private static Vec3 ringAt(Vec3 hand, Vec3 turn, int side, float t, float open) {
        boolean back = t > RINGS_TURN;
        float u = back ? (float) (RINGS_CATCH - t) / (RINGS_CATCH - RINGS_TURN) : (t - RINGS_THROW) / (RINGS_TURN - RINGS_THROW);
        u = Mth.clamp(u, 0, 1);
        Vec3 way = turn.subtract(hand);
        double flat = way.horizontalDistance();
        Vec3 across = flat < 1e-3 ? Vec3.ZERO : new Vec3(-way.z / flat, 0, way.x / flat);
        // 行きは大きく左右へ開いて挟み、帰りは入れ替わって細く戻る
        double bulge = Math.min(RINGS_BULGE, flat * 0.35) * open * side * (back ? -0.55 : 1) * Mth.sin(Mth.PI * u);
        float eased = 1 - (1 - u) * (1 - u) * 0.6F - (1 - u) * 0.4F;
        return hand.add(way.scale(eased)).add(across.scale(bulge));
    }

    /** 月輪の構え始め: 円刃の道を手元へ戻す。前の道が残っていると、次の道が手元へ届くまでの一瞬、前に投げた所に円刃が映る。 */
    private void holdRings() {
        placeFx(ringHand(position(), yBodyRot));
        entityData.set(RINGS_START, entityData.get(CORE_AT));
    }

    /** 月輪の投げ始め: at へ向けて道を決める。壁があれば手前で折り返し、狭い所では横へのふくらみを抑える。 */
    public void aimRings(Vec3 at) {
        Vec3 hand = ringHand(position(), yBodyRot);
        if (blocked(position().add(0, 1.15, 0), hand)) hand = position().add(0, 1.15, 0);
        Vec3 way = at.subtract(hand);
        if (way.length() > RINGS_REACH) at = hand.add(way.scale(RINGS_REACH / way.length()));
        var clip = level().clip(new ClipContext(hand, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (clip.getType() != HitResult.Type.MISS) {
            double d = clip.getLocation().distanceTo(hand);
            at = d < 1e-3 ? hand : hand.add(at.subtract(hand).scale(Math.max(0, d - 0.4) / at.distanceTo(hand)));
        }
        placeFx(at);
        entityData.set(RINGS_START, hand.subtract(Vec3.atLowerCornerOf(entityData.get(FX_ORIGIN))).toVector3f());
        // 同期時の丸めを含め、実際に通る座標で調べる。
        hand = ringStart();
        at = core();
        float open = 1;
        while (open > 0.1F && !ringsClear(hand, at, open)) open -= 0.25F;
        entityData.set(RINGS_OPEN, Math.max(0, open));
        cutOut.clear();
        cutBack.clear();
    }

    private boolean ringsClear(Vec3 hand, Vec3 turn, float open) {
        // 帰りは左右が入れ替わって別の道を通るので、手に戻るまで調べる
        for (int side = -1; side <= 1; side += 2) {
            Vec3 last = hand;
            for (int t = RINGS_THROW + 1; t <= RINGS_CATCH; t++) {
                Vec3 at = ringAt(hand, turn, side, t, open);
                if (blocked(last, at)) return false;
                last = at;
            }
        }
        return true;
    }

    /** 飛んでいる円刃の、この tick に通った所の相手へ当てる（行きと帰りに1体1回ずつ）。当たった数を返す。 */
    public int sweepRings(ServerLevel level, int t) {
        if (t <= RINGS_THROW || t > RINGS_CATCH) return 0;
        boolean back = t > RINGS_TURN;
        var done = back ? cutBack : cutOut;
        Vec3 front = position().add(forward().scale(GATHER_FRONT));
        int hits = 0;
        for (int side = -1; side <= 1; side += 2) {
            Vec3 a = ringAt(side, t - 1), b = ringAt(side, t);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(a, b).inflate(RINGS_GRAZE), this::canHit)) {
                AABB box = e.getBoundingBox().inflate(RINGS_GRAZE);
                if (done.contains(e.getId()) || !box.contains(a) && box.clip(a, b).isEmpty() || blocked(b, e.getBoundingBox().getCenter())) continue;
                done.add(e.getId());
                e.invulnerableTime = 0;
                if (e.hurtOrSimulate(damageSources().mobAttack(this), back ? RINGS_BACK_DAMAGE : RINGS_OUT_DAMAGE)) hits++;
                if (back && e.isAlive() && pull(e, front) && e.getY() - getY() > 1.5) {
                    Vec3 v = e.getDeltaMovement();              // 飛んでいる相手は、手前へ引き下ろす
                    e.setDeltaMovement(v.x, -Math.abs(v.y) * 1.8, v.z);
                }
                sparks(level, e.getBoundingBox().getCenter(), 5, 0.2);
            }
        }
        return hits;
    }

    // ---------- 影渡り

    /** e の背後で、安全に立てて e まで見通せる所（なければ null）。壁の中・足場のない所・溶岩や水の中には出ない。 */
    @org.jetbrains.annotations.Nullable
    public Vec3 shadowSpot(LivingEntity e) {
        if (!e.onGround() || isPassenger() || isLeashed()) return null;
        double reach = e.getBbWidth() / 2 + 1.7;
        for (int turn : new int[]{0, 35, -35, 70, -70}) {
            Vec3 back = Vec3.directionFromRotation(0, e.yBodyRot + 180 + turn).scale(reach);
            for (int dy = 0; dy >= -1; dy--) {
                Vec3 at = new Vec3(e.getX() + back.x, e.blockPosition().getY() + dy, e.getZ() + back.z);
                if (!safeFollowLanding(at)) continue;
                BlockPos p = BlockPos.containing(at);
                if (net.minecraft.world.level.pathfinder.WalkNodeEvaluator.getPathTypeStatic(this, p) != net.minecraft.world.level.pathfinder.PathType.WALKABLE
                        || blocked(at.add(0, 1.1, 0), e.getBoundingBox().getCenter())) continue;
                return at;
            }
        }
        return null;
    }

    /** 影から影へ移る。移れたか（移る直前にも足場を確かめ直す）。 */
    public boolean shadowStep(ServerLevel level, LivingEntity e) {
        Vec3 at = shadowSpot(e);
        if (at == null) return false;
        getNavigation().stop();
        setDeltaMovement(Vec3.ZERO);
        teleportTo(at.x, at.y, at.z);
        resetFallDistance();
        Vec3 to = e.position().subtract(at);
        float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90;
        setYRot(yaw);
        yBodyRot = yBodyRotO = yHeadRot = yHeadRotO = yaw;
        return true;
    }

    /** 影から現れての一太刀。当たった数を返す。 */
    public int shadowCut(ServerLevel level) {
        int hits = 0;
        for (LivingEntity e : inFront(REAP_REACH, SHADOW_ARC)) {
            e.invulnerableTime = 0;
            if (e.hurtOrSimulate(damageSources().mobAttack(this), SHADOW_DAMAGE)) hits++;
            sparks(level, e.getBoundingBox().getCenter(), 8, 0.25);
        }
        sound("scythe_shadow_cut", 1.4F, 1.0F);
        return hits;
    }

    // ---------- 合技「四重皆既」

    private static boolean leadingGrand(int state) {
        return state >= STATE_GRAND_CALL && state <= STATE_GRAND_CUT;
    }

    /** 最初に狙った相手が倒れても、技を出し終えるまでは充電や修理に戻らない（皆既や合技は、ほかの相手を集めている途中のことがある）。 */
    @Override
    boolean busy() {
        return combat(state()) || super.busy();
    }

    /** 力を貸せる仲間: 同じ持ち主で、互いに型の違う護衛を、近い順に PARTNERS 体（足りなければ空）。大鎌型どうしは数えない。 */
    public List<RuinAndroid> findPartners(ServerLevel level) {
        if (!isGuard() || owner() == null) return List.of();
        var found = level.getEntitiesOfClass(RuinAndroid.class, getBoundingBox().inflate(PARTNER_RANGE),
                a -> a != this && a.kind() != AndroidKind.SCYTHE && owner().equals(a.owner()) && a.canAssist() && distanceToSqr(a) <= PARTNER_RANGE * PARTNER_RANGE);
        found.sort(java.util.Comparator.comparingDouble(this::distanceToSqr));
        var kinds = EnumSet.noneOf(AndroidKind.class);
        found.removeIf(a -> !kinds.add(a.kind()));
        return found.size() < PARTNERS ? List.of() : List.copyOf(found.subList(0, PARTNERS));
    }

    /** a の力を今も借りているか（仲間の側が、構えを続けるかを決めるのに聞く）。 */
    boolean gathersAssist(RuinAndroid a) {
        return isAlive() && !isRemoved() && leadingGrand(state()) && partners.contains(a) && distanceToSqr(a) < 28 * 28;
    }

    /** 仲間が手をかざす先（呼びかけの間は自分の頭上、開いたら黒い太陽）。 */
    Vec3 assistFocus() {
        return state() == STATE_GRAND_CALL ? position().add(0, 3, 0) : core();
    }

    /** 力を貸している i 番目の仲間（クライアントでも見える。いなければ null）。 */
    @org.jetbrains.annotations.Nullable
    public RuinAndroid partner(int i) {
        int id = entityData.get(PARTNER_IDS.get(i));
        return id >= 0 && level().getEntity(id) instanceof RuinAndroid a ? a : null;
    }

    void call(List<RuinAndroid> found) {
        partners = found;
        for (int i = 0; i < PARTNERS; i++) {
            entityData.set(PARTNER_IDS.get(i), i < found.size() ? found.get(i).getId() : -1);
        }
        for (RuinAndroid a : found) a.assist(this);
    }

    /** 合技の黒い太陽を、狙う相手 e を含む群れの真ん中の上に開く（天井があればその下、壁があればその手前）。 */
    public void openGrandCore(LivingEntity e) {
        Vec3 from = e.getBoundingBox().getCenter(), to = from.add(0, 2.6, 0);
        var clip = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 up = clip.getType() == HitResult.Type.MISS ? to : new Vec3(from.x, Math.max(from.y, clip.getLocation().y - 1.2), from.z);
        double x = 0, z = 0;
        int n = 0;
        for (LivingEntity o : level().getEntitiesOfClass(LivingEntity.class, e.getBoundingBox().inflate(GRAND_GATHER, 4, GRAND_GATHER),
                o -> canHit(o) && !blocked(up, o.getBoundingBox().getCenter()))) {
            x += o.getX();
            z += o.getZ();
            n++;
        }
        if (n < 2) {
            placeFx(up);
            return;
        }
        // 引けない相手（ボスなど）が一閃から外れないように、狙う相手からは離しすぎない
        Vec3 way = new Vec3(x / n - up.x, 0, z / n - up.z);
        double most = pullable(e) ? GRAND_GATHER * 0.7 : GRAND_RADIUS * 0.6;
        if (way.length() > most) way = way.normalize().scale(most);
        Vec3 mid = up.add(way);
        var side = level().clip(new ClipContext(up, mid, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (side.getType() != HitResult.Type.MISS) mid = up.add(way.normalize().scale(Math.max(0, side.getLocation().distanceTo(up) - 1.2)));
        placeFx(mid);
    }

    /** 合技の一閃: 集めた相手をまとめて斬る。当たった数を返す。 */
    public int grandCut(ServerLevel level) {
        int hits = 0;
        for (LivingEntity e : nearCore(level, GRAND_RADIUS)) {
            e.invulnerableTime = 0;
            if (e.hurtOrSimulate(damageSources().mobAttack(this), GRAND_DAMAGE)) hits++;
            sparks(level, e.getBoundingBox().getCenter(), 14, 0.4);
        }
        sound("scythe_grand_cut", 3.5F, 1.0F);
        return hits;
    }

    // ------------------------------------------------------------------ 毎 tick

    boolean idleForPlay() {
        return isAlive() && active() && !isNoAi() && (state() == STATE_IDLE || state() == STATE_PLAY) && (getTarget() == null || !getTarget().isAlive())
                && !isWorking() && !napping() && !life.busy() && gesture() == GESTURE_NONE && !showsHeldDecor() && onGround() && !isPassenger()
                && !isInWater() && getNavigation().isDone() && position().distanceToSqr(xo, yo, zo) < 0.0001;
    }

    @Override
    public void tick() {
        if (level().isClientSide()) tickStow();           // まぶたが dozing() を見るので、先に進める
        super.tick();
        if (!(level() instanceof ServerLevel)) return;
        int s = state();
        if (s == STATE_PLAY) {
            if (stateTicks == 16) sound("scythe_play", 0.6F, 1.0F);
            if (!idleForPlay() || stateTicks >= PLAY) setState(STATE_IDLE);
        } else if (s == STATE_IDLE && idleForPlay()) {
            if (tickCount >= nextPlay) {
                nextPlay = tickCount + PLAY + 20 * (30 + random.nextInt(30));
                setState(STATE_PLAY);
            }
        } else {
            nextPlay = Math.max(nextPlay, tickCount + 40);
        }
        var speed = getAttribute(Attributes.MOVEMENT_SPEED);
        boolean working = isWorking();
        if (speed != null && working != speed.hasModifier(WORK_SPEED_ID)) {
            if (working) {
                speed.addTransientModifier(new AttributeModifier(WORK_SPEED_ID, WORK_PACE - 1, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
            } else {
                speed.removeModifier(WORK_SPEED_ID);
            }
        }
    }

    private final class CombatGoal extends Goal {
        private int nextReap = 6;
        private int nextHook = 20;
        private int nextTotality = 120;
        private int nextRings = 40;
        private int nextShadow = 60;
        /** 次に合技を呼びかけてよい tickCount。技を続けている間も進むように、ほかの技とは別に数える。 */
        private int grandAt = 100;
        private int reaped;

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
            if (!partners.isEmpty()) endGrand(300);
            else if (active() && combat(state())) finish();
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
            int t = stateTicks;
            switch (state()) {
                case STATE_REAP_WINDUP -> {
                    getNavigation().stop();
                    if (hasTarget) face(target.position());
                    if (t >= REAP_WINDUP) setState(STATE_REAP);
                }
                case STATE_REAP -> {
                    getNavigation().stop();
                    if (t == REAP_HIT) reaped = reap();
                    if (t >= REAP_CHAIN && reaped > 0 && charge() >= COST_RISE && !inFront(RISE_REACH, RISE_ARC).isEmpty()) {
                        reaped = 0;
                        begin(STATE_RISE, COST_RISE);
                        return;
                    }
                    if (t >= REAP) {
                        finish();
                        nextReap = 16 + random.nextInt(8);
                    }
                }
                case STATE_RISE -> {
                    getNavigation().stop();
                    if (t == RISE_HIT) rise();
                    if (t >= RISE) {
                        finish();
                        nextReap = 24 + random.nextInt(8);      // 2回斬った分だけ、次の刈り取りは遅い
                    }
                }
                case STATE_RINGS -> {
                    getNavigation().stop();
                    if (hasTarget && t < RINGS_THROW) face(target.position());
                    if (t == RINGS_THROW) {
                        aimRings(hasTarget ? target.getBoundingBox().getCenter() : position().add(forward().scale(6)).add(0, 1, 0));
                        sound("scythe_rings", 1.3F, 1.0F);
                    }
                    sweepRings(level, t);
                    if (t >= RINGS) {
                        finish();
                        nextRings = 100 + random.nextInt(40);
                        nextHook = Math.max(nextHook, 40);
                        nextReap = Math.min(nextReap, 4);
                    }
                }
                case STATE_SHADOW -> {
                    getNavigation().stop();
                    if (t < SHADOW) return;
                    Vec3 was = position();
                    if (hasTarget && shadowStep(level, target)) sparks(level, was.add(0, 0.2, 0), 8, 0.4);
                    setState(STATE_SHADOW_CUT);                 // 移れなければ、その場に浮かび上がる
                }
                case STATE_SHADOW_CUT -> {
                    getNavigation().stop();
                    if (hasTarget && t < SHADOW_HIT - 2) face(target.position());
                    if (t == SHADOW_HIT) shadowCut(level);
                    if (t >= SHADOW_CUT) {
                        finish();
                        nextShadow = 180 + random.nextInt(60);
                        nextReap = Math.max(nextReap, 12);
                        nextRings = Math.max(nextRings, 40);
                    }
                }
                case STATE_GRAND_CALL -> {
                    getNavigation().stop();
                    if (hasTarget) face(target.position());
                    boolean ready = partners.size() == PARTNERS && partners.stream().allMatch(a -> a.assists(ScytheAndroid.this) && a.charge() >= COST_ASSIST);
                    if (ready && hasTarget && t >= GRAND_CALL && charge() >= COST_GRAND) {
                        // 全員がそろってはじめて、充電を使う
                        setCharge(charge() - COST_GRAND);
                        for (RuinAndroid a : partners) a.setCharge(a.charge() - COST_ASSIST);
                        openGrandCore(target);
                        setState(STATE_GRAND);
                        sound("scythe_grand", 3.0F, 1.0F);
                    } else if (!hasTarget || t >= GRAND_WAIT || partners.stream().anyMatch(a -> !a.isAlive() || !a.active())) {
                        endGrand(200);
                    }
                }
                case STATE_GRAND -> {
                    getNavigation().stop();
                    face(core());
                    if (!alliesHold()) {
                        endGrand(300);                          // 1体でも欠けたら、黒い太陽は閉じてしまう
                        return;
                    }
                    if (t >= TOTALITY_OPEN) gather(level, t, GRAND_GATHER);
                    if (t >= GRAND) setState(STATE_GRAND_CUT);
                }
                case STATE_GRAND_CUT -> {
                    getNavigation().stop();
                    if (t <= GRAND_HIT && !alliesHold()) {
                        endGrand(300);                          // 当たる瞬間までは、全員の力がいる
                        return;
                    }
                    if (t == GRAND_HIT) grandCut(level);
                    if (t >= GRAND_CUT) {
                        endGrand(1000 + random.nextInt(200));
                        nextTotality = Math.max(nextTotality, 160);
                        nextReap = 10;
                    }
                }
                case STATE_HOOK -> {
                    getNavigation().stop();
                    if (hasTarget && t < HOOK_PULL) face(target.position());
                    if (t == HOOK_PULL) hook(level);
                    if (t >= HOOK) {
                        finish();
                        nextHook = 90 + random.nextInt(40);
                        nextRings = Math.max(nextRings, 40);
                        nextReap = Math.min(nextReap, 2);       // 引き寄せた所を、すぐに刈る
                    }
                }
                case STATE_TOTALITY -> {
                    getNavigation().stop();
                    face(core());
                    if (t >= TOTALITY_OPEN) gather(level, t);
                    if (t >= totalityTicks()) setState(STATE_TOTALITY_CUT);
                }
                case STATE_TOTALITY_CUT -> {
                    getNavigation().stop();
                    if (t == CUT_HIT) totalityCut(level);
                    if (t >= CUT) {
                        finish();
                        nextTotality = 280 + random.nextInt(80);
                        nextReap = 10;
                        nextHook = Math.max(nextHook, 40);
                    }
                }
                default -> {
                    if (hasTarget) approach(level, target);
                }
            }
        }

        private void face(Vec3 at) {
            face(at, 30);
        }

        private void face(Vec3 at, float step) {
            getLookControl().setLookAt(at.x, at.y + 1, at.z, 60, 60);
            double dx = at.x - getX(), dz = at.z - getZ();
            if (dx * dx + dz * dz < 0.04) return;
            float want = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90;
            float yaw = Mth.approachDegrees(yBodyRot, want, step);
            setYRot(yaw);
            yBodyRot = yaw;
        }

        private boolean alliesHold() {
            return partners.stream().allMatch(a -> a.assists(ScytheAndroid.this));
        }

        private void endGrand(int wait) {
            finish();
            call(List.of());
            grandAt = tickCount + wait;
        }

        private void approach(ServerLevel level, LivingEntity target) {
            getLookControl().setLookAt(target, 30, 30);
            int pace = rapidCooldown() ? 2 : 1;             // 連撃モジュール: 待ち時間が早く減る
            nextReap -= pace;
            nextHook -= pace;
            nextTotality -= pace;
            nextRings -= pace;
            nextShadow -= pace;
            int energy = charge();
            if (energy < COST_REAP) {
                powerDown();
                return;
            }
            double dist = distanceTo(target);
            boolean seen = hasLineOfSight(target);
            if (dist > REAP_REACH - 0.8 || !seen) {
                if (stateTicks % 8 == 0 || getNavigation().isDone()) getNavigation().moveTo(target, 1.0);
            } else {
                getNavigation().stop();
            }
            if (!seen) return;
            // 合技は、ボスか、とても手ごわい相手か、大きな群れに使う
            if (tickCount >= grandAt && dist <= RINGS_REACH && energy >= COST_GRAND && onGround()
                    && (isBoss(target) || target.getHealth() >= GRAND_DAMAGE * 1.5F || crowd(level, target) >= 5)) {
                var found = findPartners(level);
                if (found.isEmpty()) {
                    grandAt = tickCount + 40;                   // 仲間を探すのは2秒に1回まで
                } else {
                    getNavigation().stop();
                    setState(STATE_GRAND_CALL);
                    call(found);
                    sound("scythe_grand_call", 2.0F, 1.0F);
                    return;
                }
            }
            // 皆既は、集める相手がいるとき（3体から）か、手ごわい相手に使う
            if (nextTotality <= 0 && dist <= CORE_FRONT + 3 && energy >= COST_TOTALITY && onGround()
                    && (target.getHealth() > CUT_DAMAGE * 1.5F || crowd(level, target) >= 3)) {
                begin(STATE_TOTALITY, COST_TOTALITY);
                face(target.position(), 180);                // 黒い太陽は、必ず相手の側に開く
                openCore();
                sound("scythe_totality", 2.0F, 1.0F);
                return;
            }
            // 影渡りは、集める相手のいない、1体だけの手ごわい相手に使う
            if (nextShadow <= 0 && dist <= SHADOW_REACH && energy >= COST_SHADOW && onGround()
                    && (target.getHealth() > CUT_DAMAGE * 1.5F || !pullable(target)) && crowd(level, target) < 3 && shadowSpot(target) != null) {
                begin(STATE_SHADOW, COST_SHADOW);
                sound("scythe_shadow", 1.2F, 1.0F);
                return;
            }
            boolean high = target.getY() - getY() > 2.2;
            if (nextReap <= 0 && dist <= REAP_REACH) {
                begin(STATE_REAP_WINDUP, COST_REAP);
            } else if (nextHook <= 0 && dist > REAP_REACH && dist <= hookRadius() && energy >= COST_HOOK && pullable(target) && !high) {
                begin(STATE_HOOK, COST_HOOK);
                sound("scythe_hook", 1.2F, 1.0F);
            } else if (nextRings <= 0 && (dist > REAP_REACH + 1 || high) && dist <= RINGS_REACH && energy >= COST_RINGS) {
                begin(STATE_RINGS, COST_RINGS);
                holdRings();
            }
        }

        private int crowd(ServerLevel level, LivingEntity target) {
            return level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(gatherRadius() - 1), ScytheAndroid.this::canHit).size();
        }

        private void begin(int state, int cost) {
            // 最後の電力で払った技は、充電へ移る前に出し切る
            setCharge(charge() - cost);
            getNavigation().stop();
            setState(state);
        }

        private void finish() {
            if (!active()) return;
            if (charge() == 0) powerDown();
            else setState(STATE_IDLE);
        }
    }

    private CombatGoal combatGoal() {
        for (var g : goalSelector.getAvailableGoals()) {
            if (g.getGoal() instanceof CombatGoal c) return c;
        }
        throw new IllegalStateException("戦いの行動がない");
    }

    /** テスト用: 次に出す技だけ、待ち時間をなくす（ほかの技は遠ざける）。 */
    public void readyOnlyForTest(int state) {
        CombatGoal c = combatGoal();
        int far = Integer.MAX_VALUE / 2;
        c.nextReap = state == STATE_REAP ? 0 : far;
        c.nextHook = state == STATE_HOOK ? 0 : far;
        c.nextTotality = state == STATE_TOTALITY ? 0 : far;
        c.nextRings = state == STATE_RINGS ? 0 : far;
        c.nextShadow = state == STATE_SHADOW ? 0 : far;
        c.grandAt = state == STATE_GRAND_CALL ? 0 : far;
    }

    /** テスト用: すべての技の待ち時間をなくす。 */
    public void readyAllMovesForTest() {
        CombatGoal c = combatGoal();
        c.nextReap = c.nextHook = c.nextTotality = c.nextRings = c.nextShadow = c.grandAt = 0;
    }
}
