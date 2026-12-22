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
 * <li>刈り取り: 大鎌で前の広い扇を刈り、当てた相手を押し返さずに手前へ引き込む。</li>
 * <li>引き寄せ: 離れた相手を、重力でまとめて目の前へ引き寄せる（壁の向こうには届かない）。</li>
 * <li>大技「皆既」: 前に小さな黒い太陽を開いて周りの敵を集め、閉じるのに合わせて一閃する。ブロックや落ちた物には触れない。</li>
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

    public static final int REAP_WINDUP = 9, REAP = 9, REAP_HIT = 2;
    public static final int HOOK = 18, HOOK_PULL = 8;
    /** 皆既: 黒い太陽が開ききって引き始める tick と、開いている長さ、武器の改造1回ごとにのびる長さ。 */
    public static final int TOTALITY_OPEN = 8, TOTALITY = 44, TOTALITY_STEP = 10;
    /** 皆既の終わりに、大鎌を引いて一閃の構えに移る長さ。 */
    public static final int TOTALITY_READY = 9;
    public static final int CUT = 16, CUT_HIT = 2;
    public static final int PLAY = 100;

    public static final double REAP_REACH = 3.6, REAP_ARC = 220;
    public static final double HOOK_RADIUS = 8, HOOK_ARC = 150;
    public static final double GATHER_RADIUS = 7, CUT_RADIUS = 3.5;
    /** 武器の改造1回ごとに、引き寄せと皆既の届く半径がのびる分。 */
    public static final double RADIUS_STEP = 1;
    /** 刈り取りと引き寄せで集める所（体の前。大鎌の間合いの中）と、黒い太陽を開く所。 */
    public static final double GATHER_FRONT = 1.9, CORE_FRONT = 3.2, CORE_HEIGHT = 1.2;

    static final float REAP_DAMAGE = 6, HOOK_DAMAGE = 2, TIDE_DAMAGE = 1, CUT_DAMAGE = 12;
    /** 黒い太陽の中で、潮汐のダメージが入る間（tick）。 */
    static final int TIDE_INTERVAL = 10;

    static final int COST_REAP = 90, COST_HOOK = 120, COST_TOTALITY = 400;

    /** 作業の速さ（珍しい型の強み）。 */
    public static final float WORK_PACE = 1.5F;
    private static final net.minecraft.resources.ResourceLocation WORK_SPEED_ID = io.github.genichimaruo.singulo.Singulo.id("scythe_work_speed");

    /** 黒い太陽の位置（基準点からの差）。 */
    private static final EntityDataAccessor<BlockPos> FX_ORIGIN = SynchedEntityData.defineId(ScytheAndroid.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Vector3f> CORE_AT = SynchedEntityData.defineId(ScytheAndroid.class, EntityDataSerializers.VECTOR3);

    /** 手元だけ: 大鎌を出している割合（しまうと手の中へ光がたたまれるように縮む）。 */
    private float scytheOut = 1, scytheOutO = 1;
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
        return s >= STATE_REAP_WINDUP && s <= STATE_TOTALITY_CUT;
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
            case STATE_REAP_WINDUP, STATE_REAP -> REAP_REACH + 1;
            default -> 1.5;                       // 担いだ大鎌は、体の箱からはみ出す
        };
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
        return !isBoss(e) && !e.getType().is(net.neoforged.neoforge.common.Tags.EntityTypes.BOSSES) && !e.isPassenger()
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
            if (e.hurt(damageSources().mobAttack(this), REAP_DAMAGE)) {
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
            e.hurt(damageSources().mobAttack(this), HOOK_DAMAGE);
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
        BlockPos o = blockPosition();
        entityData.set(FX_ORIGIN, o);
        entityData.set(CORE_AT, to.subtract(Vec3.atLowerCornerOf(o)).toVector3f());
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
        Vec3 c = core();
        int pulled = 0;
        for (LivingEntity e : nearCore(level, gatherRadius())) {
            if (t % TIDE_INTERVAL == 0) {
                e.invulnerableTime = 0;
                e.hurt(damageSources().mobAttack(this), TIDE_DAMAGE);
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
            if (e.hurt(damageSources().mobAttack(this), CUT_DAMAGE)) hits++;
            Vec3 at = e.getBoundingBox().getCenter();
            sparks(level, at, 10, 0.3);
        }
        sound("scythe_totality_cut", 2.5F, 1.0F);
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
        super.tick();
        if (!(level() instanceof ServerLevel)) {
            scytheOutO = scytheOut;
            scytheOut = Mth.approach(scytheOut, scytheHeld() ? 1 : 0, 0.2F);
            return;
        }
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
            if (active() && combat(state())) finish();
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
                    if (t == REAP_HIT) reap();
                    if (t >= REAP) {
                        finish();
                        nextReap = 16 + random.nextInt(8);
                    }
                }
                case STATE_HOOK -> {
                    getNavigation().stop();
                    if (hasTarget && t < HOOK_PULL) face(target.position());
                    if (t == HOOK_PULL) hook(level);
                    if (t >= HOOK) {
                        finish();
                        nextHook = 90 + random.nextInt(40);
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

        private void approach(ServerLevel level, LivingEntity target) {
            getLookControl().setLookAt(target, 30, 30);
            int pace = rapidCooldown() ? 2 : 1;             // 連撃モジュール: 待ち時間が早く減る
            nextReap -= pace;
            nextHook -= pace;
            nextTotality -= pace;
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
            // 皆既は、集める相手がいるとき（3体から）か、手ごわい相手に使う
            if (nextTotality <= 0 && dist <= CORE_FRONT + 3 && energy >= COST_TOTALITY && onGround()
                    && (target.getHealth() > CUT_DAMAGE * 1.5F || crowd(level, target) >= 3)) {
                begin(STATE_TOTALITY, COST_TOTALITY);
                face(target.position(), 180);                // 黒い太陽は、必ず相手の側に開く
                openCore();
                sound("scythe_totality", 2.0F, 1.0F);
                return;
            }
            if (nextReap <= 0 && dist <= REAP_REACH) {
                begin(STATE_REAP_WINDUP, COST_REAP);
            } else if (nextHook <= 0 && dist > REAP_REACH && dist <= hookRadius() && energy >= COST_HOOK && pullable(target)) {
                begin(STATE_HOOK, COST_HOOK);
                sound("scythe_hook", 1.2F, 1.0F);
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
    }

    /** テスト用: すべての技の待ち時間をなくす。 */
    public void readyAllMovesForTest() {
        CombatGoal c = combatGoal();
        c.nextReap = c.nextHook = c.nextTotality = 0;
    }
}
