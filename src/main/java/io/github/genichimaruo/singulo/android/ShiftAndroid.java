package io.github.genichimaruo.singulo.android;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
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
 * 換装型アンドロイド「ルナール」。薄緑の髪に白のインナーカラーと、九尾と同じ青白い光。狐の耳の形のセンサーを着ける。
 * 機体格納庫の九尾を初めて倒すと保管庫に設計メモリが入り、覚醒した九尾もときどき残す。
 *
 * <p>腰の後ろから伸びる1本の機械の尾が武器で、先の道具を相手との間合いで切り替える（九尾の尾と同じ作り）。
 * <ul>
 * <li>刃（{@link #BLADE_RANGE} より近い）: 尾を腰の高さで前へ回し、前の広い扇を薙ぐ。</li>
 * <li>槍（{@link #LANCE_RANGE} まで）: 尾を肩越しに伸ばし、一直線に貫く（線の上の相手すべて）。</li>
 * <li>砲（それより遠い）: 尾の先の砲から光弾を撃つ（壁は抜けない）。</li>
 * <li>大技「三変」: 踏み込んで刃で薙ぎ、跳び退きながら槍で貫き、最後に砲で撃ち抜く。1つの技の中で道具を2回変える。</li>
 * <li>待機中: 尾を体の前へ回して、先の房を手で整える。</li>
 * </ul>
 * 道具を変える間（{@link #SHIFT}）は攻撃しない。
 */
public class ShiftAndroid extends RuinAndroid {
    public static final int ACCENT = 0x96E6FF;

    public static final int STATE_SHIFT = 110;
    public static final int STATE_SLASH = 111;
    public static final int STATE_THRUST = 112;
    public static final int STATE_SHOT = 113;
    public static final int STATE_SANPEN = 114;
    public static final int STATE_PLAY = 115;

    /** 尾の先の道具。 */
    public static final int FORM_BLADE = 0, FORM_LANCE = 1, FORM_CANNON = 2;

    /** 道具を変える長さと、変わる（同期する道具を切り替える）tick。 */
    public static final int SHIFT = 8, SHIFT_SWAP = 4;
    public static final int SLASH = 12, SLASH_HIT = 5;
    public static final int THRUST = 14, THRUST_HIT = 6;
    public static final int SHOT_FIRE = 7;
    /** 武器の改造で砲を続けて撃つときの間（tick）。 */
    public static final int SHOT_GAP = 3;
    /** 武器の改造2回目からの、道具を変える時間の短縮（tick。変わる時刻 SHIFT_SWAP より後だけを縮める）。 */
    public static final int FAST_SHIFT = 3;
    /** 三変: 刃で薙ぐ・槍へ変える・貫く・砲へ変える・撃つ tick と、全体の長さ。 */
    public static final int SANPEN_SLASH = 7, SANPEN_TO_LANCE = 11, SANPEN_THRUST = 19, SANPEN_TO_CANNON = 23, SANPEN_SHOT = 31, SANPEN = 40;
    public static final int PLAY = 80;
    /** 光の残る tick。 */
    public static final int FLASH = 6;
    public static final int SHOT = SHOT_FIRE + FLASH + 4;

    public static final double BLADE_RANGE = 3.5, LANCE_RANGE = 7.5, SHOT_RANGE = 16;
    public static final double SLASH_REACH = 3.3, SLASH_ARC = 200;
    public static final double THRUST_REACH = 7.5, THRUST_WIDTH = 0.6;

    static final float SLASH_DAMAGE = 6, THRUST_DAMAGE = 8, SHOT_DAMAGE = 7;
    static final float SANPEN_SLASH_DAMAGE = 7, SANPEN_THRUST_DAMAGE = 9, SANPEN_SHOT_DAMAGE = 13;

    static final int COST_SLASH = 60, COST_THRUST = 90, COST_SHOT = 110, COST_SANPEN = 400;

    /** 作業の速さ（珍しい型の強み）。 */
    public static final float WORK_PACE = 1.5F;
    private static final net.minecraft.resources.Identifier WORK_SPEED_ID = io.github.genichimaruo.singulo.Singulo.id("shift_work_speed");

    private static final EntityDataAccessor<Integer> FORM = SynchedEntityData.defineId(ShiftAndroid.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> NEXT_FORM = SynchedEntityData.defineId(ShiftAndroid.class, EntityDataSerializers.INT);
    /** 槍と砲の光の線（基準点からの差）と、その光の残り。 */
    private static final EntityDataAccessor<BlockPos> FX_ORIGIN = SynchedEntityData.defineId(ShiftAndroid.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<org.joml.Vector3fc> LINE_FROM = SynchedEntityData.defineId(ShiftAndroid.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<org.joml.Vector3fc> LINE_TO = SynchedEntityData.defineId(ShiftAndroid.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Integer> LINE_FLASH = SynchedEntityData.defineId(ShiftAndroid.class, EntityDataSerializers.INT);
    /** 光の線が槍か（偽なら砲の光弾）。 */
    private static final EntityDataAccessor<Boolean> LINE_LANCE = SynchedEntityData.defineId(ShiftAndroid.class, EntityDataSerializers.BOOLEAN);

    private int nextPlay = 20 * (10 + random.nextInt(12));
    /** 道具を変え終えたら移る技（STATE_IDLE なら移らない）。 */
    private int afterShift = STATE_IDLE;
    /** 手元だけ: 道具が変わった時刻（描画の変形）と、その前の道具。 */
    private int clientForm = FORM_BLADE, clientPrevForm = FORM_BLADE;
    private int clientFormAt = -100;
    private int clientFlashEnded = -100;

    public ShiftAndroid(EntityType<? extends ShiftAndroid> type, Level level) {
        super(type, level);
    }

    /** 刀型と放電型の間の頑丈さ（前に出る型だが、砲で後ろからも戦う）。 */
    public static AttributeSupplier.Builder createAttributes() {
        return RuinAndroid.createAttributes()
                .add(Attributes.MAX_HEALTH, 32)
                .add(Attributes.ARMOR, 5)
                .add(Attributes.MOVEMENT_SPEED, 0.32)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.3)
                .add(Attributes.FOLLOW_RANGE, 40);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(FORM, FORM_BLADE);
        builder.define(NEXT_FORM, FORM_BLADE);
        builder.define(FX_ORIGIN, BlockPos.ZERO);
        builder.define(LINE_FROM, new Vector3f());
        builder.define(LINE_TO, new Vector3f());
        builder.define(LINE_FLASH, 0);
        builder.define(LINE_LANCE, true);
    }

    @Override
    public AndroidKind kind() {
        return AndroidKind.SHIFT;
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
        return s >= STATE_SHIFT && s <= STATE_SANPEN;
    }

    @Override
    protected double moveReach() {
        int s = state();
        if (lineFlash() > 0 || s == STATE_SHOT || s == STATE_SANPEN) return SHOT_RANGE + 1;
        // The plume sticks out behind the hips at rest, and a retracting tool can still be on screen.
        return s == STATE_THRUST ? THRUST_REACH + 1 : combat(s) ? 4 : 2;
    }

    // ------------------------------------------------------------------ 道具

    /** 今の尾の先の道具（{@link #FORM_BLADE} など）。 */
    public int form() {
        return entityData.get(FORM);
    }

    void setForm(int form) {
        entityData.set(FORM, Mth.clamp(form, FORM_BLADE, FORM_CANNON));
    }

    /** 砲で1回に撃つ数（武器の改造1回目と3回目で +1）。 */
    public int shots() {
        int w = weaponLevel();
        return 1 + (w >= 1 ? 1 : 0) + (w >= 3 ? 1 : 0);
    }

    public int lastShotTick() {
        return SHOT_FIRE + (shots() - 1) * SHOT_GAP;
    }

    public int shotTicks() {
        return lastShotTick() + SHOT - SHOT_FIRE;
    }

    /** 道具を変える時間（武器の改造2回目から短い）。 */
    public int shiftTicks() {
        return weaponLevel() >= 2 ? SHIFT - FAST_SHIFT : SHIFT;
    }

    /** The tail can line up with its next stance before the latch changes the actual attachment. */
    public int nextForm() {
        return entityData.get(NEXT_FORM);
    }

    /** 相手との距離に合う道具。 */
    public static int formFor(double dist) {
        return dist < BLADE_RANGE ? FORM_BLADE : dist < LANCE_RANGE ? FORM_LANCE : FORM_CANNON;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (LINE_FLASH.equals(key) && level().isClientSide() && lineFlash() == 0) clientFlashEnded = tickCount;
        if (FORM.equals(key) && level().isClientSide()) {
            // Use the packet's tick for both the world and the menu. An off-screen swap still finishes on time.
            clientPrevForm = tickCount == 0 ? form() : clientForm;
            clientForm = form();
            clientFormAt = tickCount;
        }
    }

    /** Previous attachment and progress through its retraction and the new attachment's deployment. */
    public float[] formBlend(float age) {
        return formBlend((double) age);
    }

    public float[] formBlend(double age) {
        float k = clientPrevForm == form() ? 1 : Mth.clamp((float) (age - clientFormAt) / (SHIFT - SHIFT_SWAP + 1), 0, 1);
        return new float[] {clientPrevForm, k};
    }

    // ------------------------------------------------------------------ 光の線（クライアントへ送る）

    private Vec3 fxOrigin() {
        return Vec3.atLowerCornerOf(entityData.get(FX_ORIGIN));
    }

    public Vec3 lineFrom() {
        return fxOrigin().add(new Vec3(entityData.get(LINE_FROM)));
    }

    public Vec3 lineTo() {
        return fxOrigin().add(new Vec3(entityData.get(LINE_TO)));
    }

    public int lineFlash() {
        return entityData.get(LINE_FLASH);
    }

    /** A late flash packet must still finish at the deployed muzzle before the return stroke begins. */
    public float cannonPoseTime(float t, float partialTick) {
        float release = (state() == STATE_SANPEN ? SANPEN_SHOT : lastShotTick()) + FLASH;
        if (t <= release) return t;
        float elapsed = lineFlash() > 0 ? 0 : tickCount - clientFlashEnded + partialTick;
        return Math.min(t, release + elapsed);
    }

    public boolean lineLance() {
        return entityData.get(LINE_LANCE);
    }

    private void showLine(Vec3 from, Vec3 to, boolean lance) {
        BlockPos o = blockPosition();
        entityData.set(FX_ORIGIN, o);
        Vec3 base = Vec3.atLowerCornerOf(o);
        entityData.set(LINE_FROM, from.subtract(base).toVector3f());
        entityData.set(LINE_TO, to.subtract(base).toVector3f());
        entityData.set(LINE_LANCE, lance);
        entityData.set(LINE_FLASH, FLASH);
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        AABB box = super.getBoundingBoxForCulling();
        if (lineFlash() > 0) box = box.minmax(new AABB(lineFrom(), lineTo()).inflate(0.5));
        return box;
    }

    // ------------------------------------------------------------------ 技

    private Vec3 forward() {
        return Vec3.directionFromRotation(0, yBodyRot);
    }

    /** 槍の付け根（右肩の上。尾が肩越しに前へ伸びる）。 */
    public Vec3 lanceRoot() {
        Vec3 fwd = forward();
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        return position().add(0, 1.55, 0).add(right.scale(0.4)).add(fwd.scale(0.2));
    }

    /** 右腰の脇に構えた砲口。 */
    public Vec3 muzzle() {
        Vec3 fwd = forward();
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        return position().add(0, 0.99, 0).add(right.scale(0.45)).add(fwd.scale(0.39));
    }

    private boolean blocked(Level level, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS;
    }

    private void sound(net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        playSound(sound, volume, pitch);
    }

    private void sound(String name, float volume, float pitch) {
        playSound(io.github.genichimaruo.singulo.registry.SinguloSounds.get("android." + name), volume, pitch);
    }

    /** 刃: 前の広い扇を薙ぐ。当たった数を返す。 */
    public int slash(float damage) {
        sound("shift_slash", 1.0F, 0.95F + random.nextFloat() * 0.1F);
        return sweep(SLASH_REACH, SLASH_ARC, damage, 0.6);
    }

    /** 槍: 付け根から target の方へ一直線に貫く（線の上の相手すべて。壁で止まる）。当たった数を返す。 */
    public int thrust(ServerLevel level, LivingEntity target, float damage) {
        Vec3 from = lanceRoot();
        Vec3 dir = target.getBoundingBox().getCenter().subtract(from);
        dir = dir.lengthSqr() < 1e-6 ? forward() : dir.normalize();
        Vec3 to = from.add(dir.scale(THRUST_REACH));
        var clip = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (clip.getType() != HitResult.Type.MISS) to = clip.getLocation();
        int hits = 0;
        AABB span = new AABB(from, to).inflate(THRUST_WIDTH);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, span, this::canHit)) {
            if (e.getBoundingBox().inflate(THRUST_WIDTH).clip(from, to).isEmpty() && !e.getBoundingBox().inflate(THRUST_WIDTH).contains(from)) {
                continue;
            }
            e.invulnerableTime = 0;
            if (e.hurtServer(level, damageSources().mobAttack(this), damage)) {
                hits++;
                e.setDeltaMovement(e.getDeltaMovement().add(dir.x * 0.5, 0.15, dir.z * 0.5));
                e.hurtMarked = true;
            }
            Vec3 c = e.getBoundingBox().getCenter();
            sparks(level, c, 6, 0.2);
        }
        showLine(from, to, true);
        sound("shift_thrust", 1.0F, 1.0F);
        return hits;
    }

    /** 砲: 砲口から target の体の中心へ光弾を撃つ（壁は抜けない）。当たったか。 */
    public boolean shoot(ServerLevel level, LivingEntity target, float damage) {
        Vec3 from = muzzle();
        Vec3 at = target.getBoundingBox().getCenter();
        Vec3 to = at;
        var clip = level.clip(new ClipContext(from, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        boolean hit = false;
        if (clip.getType() != HitResult.Type.MISS) {
            to = clip.getLocation();
        } else if (canHit(target)) {
            target.invulnerableTime = 0;
            hit = target.hurtServer(level, damageSources().mobAttack(this), damage);
            level.sendParticles(net.minecraft.core.particles.ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFFFFF), at.x, at.y, at.z, 1, 0, 0, 0, 0);
        }
        sparks(level, to, 8, 0.25);
        showLine(from, to, false);
        sound("shift_shot", 1.0F, 0.95F + random.nextFloat() * 0.1F);
        return hit;
    }

    // ------------------------------------------------------------------ 毎 tick

    boolean idleForPlay() {
        return isAlive() && active() && !isNoAi() && (state() == STATE_IDLE || state() == STATE_PLAY) && (getTarget() == null || !getTarget().isAlive())
                && !isWorking() && !napping() && !life.busy() && gesture() == GESTURE_NONE && onGround() && !isPassenger()
                && !isInWater() && getNavigation().isDone() && position().distanceToSqr(xo, yo, zo) < 0.0001;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel)) return;
        if (lineFlash() > 0) entityData.set(LINE_FLASH, lineFlash() - 1);
        int s = state();
        if (s == STATE_PLAY) {
            if (stateTicks == 21 || stateTicks == 42) sound("shift_tend", 0.6F, stateTicks == 21 ? 1.0F : 1.15F);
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
                speed.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(WORK_SPEED_ID, WORK_PACE - 1,
                        net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
            } else {
                speed.removeModifier(WORK_SPEED_ID);
            }
        }
    }

    @Override
    public void addAdditionalSaveData(net.minecraft.world.level.storage.ValueOutput tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("form", form());
    }

    @Override
    public void readAdditionalSaveData(net.minecraft.world.level.storage.ValueInput tag) {
        super.readAdditionalSaveData(tag);
        setForm(tag.getIntOr("form", 0));
    }

    private final class CombatGoal extends Goal {
        private int nextSlash = 6;
        private int nextThrust = 10;
        private int nextShot = 14;
        private int nextSanpen = 140;
        private boolean fired;
        /** この砲撃で撃った数（武器の改造で1回に何発も撃つ）。 */
        private int shotsFired;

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
                case STATE_SHIFT -> {
                    getNavigation().stop();
                    if (hasTarget) face(target);
                    if (t == 1) sound("shift_change", 0.8F, 1.0F);
                    if (t == SHIFT_SWAP) {
                        setForm(nextForm());
                    }
                    if (t >= shiftTicks()) {
                        int next = afterShift;
                        afterShift = STATE_IDLE;
                        if (hasTarget && next != STATE_IDLE) beginAttack(next);
                        else finish();
                    }
                }
                case STATE_SLASH -> {
                    getNavigation().stop();
                    if (hasTarget) face(target);
                    if (t == SLASH_HIT) slash(SLASH_DAMAGE);
                    if (t >= SLASH) {
                        finish();
                        nextSlash = 14 + random.nextInt(8);
                    }
                }
                case STATE_THRUST -> {
                    getNavigation().stop();
                    if (hasTarget) face(target);
                    if (!fired && t >= THRUST_HIT) {
                        fired = true;
                        if (hasTarget) thrust(level, target, THRUST_DAMAGE);
                    }
                    if (t >= THRUST) {
                        finish();
                        nextThrust = 22 + random.nextInt(10);
                    }
                }
                case STATE_SHOT -> {
                    getNavigation().stop();
                    if (hasTarget) face(target);
                    if (shotsFired < shots() && t >= SHOT_FIRE + SHOT_GAP * shotsFired) {
                        shotsFired++;
                        if (hasTarget) shoot(level, target, SHOT_DAMAGE);
                    }
                    if (t >= shotTicks() && lineFlash() == 0) {
                        finish();
                        nextShot = 20 + random.nextInt(12);
                    }
                }
                case STATE_SANPEN -> tickSanpen(level, target, hasTarget, t);
                default -> {
                    if (hasTarget) approach(level, target);
                }
            }
        }

        /** 三変: 踏み込んで刃 → 跳び退きながら槍 → 砲。 */
        private void tickSanpen(ServerLevel level, LivingEntity target, boolean hasTarget, int t) {
            getNavigation().stop();
            if (hasTarget) face(target);
            Vec3 fwd = forward();
            if (t < SANPEN_SLASH - 1 && hasTarget && distanceTo(target) > 2.0) {
                setDeltaMovement(fwd.x * 0.55, getDeltaMovement().y, fwd.z * 0.55);       // 踏み込む
            }
            if (t == SANPEN_SLASH) slash(SANPEN_SLASH_DAMAGE);
            if (t == SANPEN_TO_LANCE - 4 || t == SANPEN_TO_CANNON - 4) sound("shift_change", 0.8F, 1.05F);
            if (t == SANPEN_TO_LANCE) {
                setForm(FORM_LANCE);
            }
            if (t > SANPEN_TO_LANCE && t < SANPEN_THRUST && onGround()) {
                setDeltaMovement(-fwd.x * 0.45, t == SANPEN_TO_LANCE + 1 ? 0.32 : getDeltaMovement().y, -fwd.z * 0.45);   // 跳び退く
            }
            if (t == SANPEN_THRUST && hasTarget) thrust(level, target, SANPEN_THRUST_DAMAGE);
            if (t == SANPEN_TO_CANNON) {
                setForm(FORM_CANNON);
            }
            if (t == SANPEN_SHOT && hasTarget) shoot(level, target, SANPEN_SHOT_DAMAGE);
            if (t % 4 == 0) sparks(level, muzzle(), 2, 0.2);
            if (t >= SANPEN) {
                finish();
                nextSanpen = 240 + random.nextInt(80);
                nextSlash = nextThrust = nextShot = 10;
            }
        }

        private void face(LivingEntity target) {
            getLookControl().setLookAt(target, 60, 60);
            double dx = target.getX() - getX(), dz = target.getZ() - getZ();
            float want = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90;
            float yaw = Mth.approachDegrees(yBodyRot, want, 30);
            setYRot(yaw);
            yBodyRot = yaw;
        }

        private void approach(ServerLevel level, LivingEntity target) {
            getLookControl().setLookAt(target, 30, 30);
            int pace = rapidCooldown() ? 2 : 1;             // 連撃モジュール: 待ち時間が早く減る
            nextSlash -= pace;
            nextThrust -= pace;
            nextShot -= pace;
            nextSanpen -= pace;
            double dist = distanceTo(target);
            boolean seen = hasLineOfSight(target);
            int energy = charge();
            if (energy < COST_SLASH) {
                powerDown();
                return;
            }
            int affordable = energy >= COST_SHOT ? FORM_CANNON : energy >= COST_THRUST ? FORM_LANCE : FORM_BLADE;
            int want = Math.min(formFor(dist), affordable);
            double range = want == FORM_BLADE ? SLASH_REACH : want == FORM_LANCE ? THRUST_REACH : SHOT_RANGE;
            // 槍の間合い（4〜6ブロック）を基本に、詰め寄られたら刃、離れたら砲で戦う
            if (dist > range || !seen) {
                if (stateTicks % 8 == 0 || getNavigation().isDone()) getNavigation().moveTo(target, 1.0);
            } else if (dist > 6.5 && nextShot > 0) {
                if (stateTicks % 8 == 0 || getNavigation().isDone()) getNavigation().moveTo(target, 1.0);
            } else {
                getNavigation().stop();
            }
            if (!seen) return;
            if (nextSanpen <= 0 && dist <= 6 && target.getHealth() > SANPEN_SLASH_DAMAGE && energy >= COST_SANPEN) {
                prepareAttack(FORM_BLADE, STATE_SANPEN);
                sound("shift_sanpen", 1.0F, 1.0F);
                return;
            }
            int move = want == FORM_BLADE ? STATE_SLASH : want == FORM_LANCE ? STATE_THRUST : STATE_SHOT;
            int ready = want == FORM_BLADE ? nextSlash : want == FORM_LANCE ? nextThrust : nextShot;
            if (ready <= 0 && dist <= range) prepareAttack(want, move);
        }

        private void prepareAttack(int want, int move) {
            if (form() != want) {
                entityData.set(NEXT_FORM, want);
                afterShift = move;
                getNavigation().stop();
                setState(STATE_SHIFT);
            } else {
                beginAttack(move);
            }
        }

        private void beginAttack(int state) {
            int cost = switch (state) {
                case STATE_SANPEN -> COST_SANPEN;
                case STATE_SHOT -> COST_SHOT;
                case STATE_THRUST -> COST_THRUST;
                default -> COST_SLASH;
            };
            if (charge() < cost) {
                finish(); // Re-evaluate after a swap if the remaining charge changed.
                return;
            }
            // The last paid attack must land before the recharge goal takes over.
            setCharge(charge() - cost);
            fired = false;
            shotsFired = 0;
            getNavigation().stop();
            if (state == STATE_SANPEN) setForm(FORM_BLADE);
            setState(state);
        }

        private void finish() {
            afterShift = STATE_IDLE;
            if (charge() == 0) powerDown();
            else setState(STATE_IDLE);
        }
    }

    /** テスト用: 技の待ち時間をなくす。 */
    public void readyAllMovesForTest() {
        for (var g : goalSelector.getAvailableGoals()) {
            if (g.getGoal() instanceof CombatGoal c) {
                c.nextSlash = 0;
                c.nextThrust = 0;
                c.nextShot = 0;
                c.nextSanpen = 0;
            }
        }
    }

    /** テスト用: 大技を遠ざける（ふつうの技だけを見る）。 */
    public void holdSanpenForTest() {
        for (var g : goalSelector.getAvailableGoals()) {
            if (g.getGoal() instanceof CombatGoal c) c.nextSanpen = Integer.MAX_VALUE / 2;
        }
    }
}
