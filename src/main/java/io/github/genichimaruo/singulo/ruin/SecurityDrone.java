package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.android.PendingAndroidLosses;
import io.github.genichimaruo.singulo.registry.SinguloSounds;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomFlyingGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 白い警備ドローン。遺構の警備機ドックからだけ出撃する。強さは3段階（地表観測拠点=1、研究棟=2、封鎖培養施設と最終実験施設=3）。
 * 相手の周りを回りながら光弾を撃ち（段階2は3連射、段階3は追尾の3連射）、ときどき止まってレンズを光らせてから突進する。
 * 段階3は近づかれると、ためてから電磁パルスの輪を放つ（ダメージ・鈍足）。攻撃で相手を吹き飛ばさない。
 * 体力が {@link #CRIPPLED_AT} を切ると壊れかけになり、地面から {@link #LOW_FLIGHT} ブロックより上へは飛べなくなる（煙と火花を出す）。
 */
public class SecurityDrone extends Monster implements io.github.genichimaruo.singulo.raid.Raider {
    private static final EntityDataAccessor<Integer> TIER = SynchedEntityData.defineId(SecurityDrone.class, EntityDataSerializers.INT);
    /** 今の動き（見た目に使う）。 */
    private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(SecurityDrone.class, EntityDataSerializers.INT);
    /** 携帯ジャマーで止まっているか。止まっている間はレンズが消え、回転翼が止まって床へ落ちる。 */
    private static final EntityDataAccessor<Boolean> JAMMED = SynchedEntityData.defineId(SecurityDrone.class, EntityDataSerializers.BOOLEAN);
    public static final int STATE_ORBIT = 0;
    public static final int STATE_RAM_WINDUP = 1;
    public static final int STATE_RAM = 2;
    public static final int STATE_PULSE = 3;

    static final double[] HEALTH = {6, 14, 24};
    /** 突進のダメージ。 */
    static final double[] DAMAGE = {2, 3, 4};
    /** 光弾のダメージと、1回に撃つ数。 */
    static final float[] BOLT_DAMAGE = {1, 2, 3};
    static final int[] BURST = {1, 3, 3};
    /** 段階ごとの光の色（レンズ・光弾）。 */
    public static final int[] COLORS = {0x78D2F0, 0xF0B450, 0xE86060};
    static final float PULSE_DAMAGE = 4;
    /** 壊れかけになる体力の割合と、壊れかけで飛べる地面からの高さ（ブロック）。 */
    static final float CRIPPLED_AT = 0.5F;
    static final double LOW_FLIGHT = 1.5;
    static final double MAX_FLIGHT = 2.5;
    static final double COMBAT_HEIGHT = 1.25;
    /** 地面を探す深さ（これより下に足場がなければ、地面は見つからない扱いで沈み続ける）。 */
    static final int GROUND_SEARCH = 12;
    static final double PULSE_RADIUS = 4.5;
    static final int RAM_WINDUP = 12;
    static final int RAM_TICKS = 16;
    static final int PULSE_CHARGE = 20;

    public SecurityDrone(EntityType<? extends SecurityDrone> type, Level level) {
        super(type, level);
        this.moveControl = new FlyingMoveControl(this, 20, true);
        this.setNoGravity(true);
        this.xpReward = 3;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, HEALTH[0])
                .add(Attributes.FLYING_SPEED, 0.6)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, DAMAGE[0])
                .add(Attributes.FOLLOW_RANGE, 24);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(TIER, 1);
        builder.define(STATE, STATE_ORBIT);
        builder.define(JAMMED, false);
    }

    /** 携帯ジャマーで止まっている残りの tick（保存する）。 */
    private int jamTicks;

    /** 携帯ジャマーで止まっているか（手元でも分かる）。 */
    public boolean jammed() {
        return level().isClientSide() ? entityData.get(JAMMED) : jamTicks > 0;
    }

    /** 携帯ジャマー: ticks のあいだ止める（もっと長く止まっていれば、そのまま）。狙いを外し、構えをやめる。 */
    public void jamFor(int ticks) {
        if (jamTicks <= 0) {
            playSound(SoundEvents.BEACON_DEACTIVATE, 0.7F, 1.8F);
        }
        jamTicks = Math.max(jamTicks, ticks);
        entityData.set(JAMMED, true);
        setTarget(null);
        setState(STATE_ORBIT);
        getNavigation().stop();
    }

    /** 止まっている間は、考えも動きもしない（goal を回さない）。 */
    @Override
    protected boolean isImmobile() {
        return super.isImmobile() || jammed();
    }

    public int tier() {
        return entityData.get(TIER);
    }

    public final DroneRotation clientRotation = new DroneRotation(0.05, 1.8);

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (level().isClientSide() && (STATE.equals(key) || JAMMED.equals(key))) {
            boolean alert = state() == STATE_RAM_WINDUP || state() == STATE_PULSE;
            clientRotation.changeSpeed(tickCount, jammed() ? 0 : alert ? 0.6 : 0.05);
        }
    }

    public int state() {
        return entityData.get(STATE);
    }

    void setState(int state) {
        entityData.set(STATE, state);
    }

    /** 強さを決め、体力と攻撃力をその段階の値にする。 */
    public void setTier(int tier) {
        int t = Mth.clamp(tier, 1, 3);
        entityData.set(TIER, t);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(HEALTH[t - 1]);
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(DAMAGE[t - 1]);
        setHealth(getMaxHealth());
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        FlyingPathNavigation nav = new FlyingPathNavigation(this, level);
        nav.setCanOpenDoors(false);
        nav.setCanFloat(true);
        nav.getNodeEvaluator().setCanPassDoors(true);
        return nav;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new CarryGoal());         // 防衛戦の運び手: アンドロイドを区画の縁まで運んで降ろす
        goalSelector.addGoal(1, new CombatGoal());
        goalSelector.addGoal(2, new RaidGoal());          // 防衛戦: ビーコンへ飛んで撃つ
        goalSelector.addGoal(5, new WaterAvoidingRandomFlyingGoal(this, 1.0) {
            @Override
            public boolean canUse() {
                return !raider() && super.canUse();
            }
        });
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 12));
        // 防衛戦の部隊は、すぐそばで打ってきた相手にだけ仕返しする（自分からはビーコンを狙う）
        targetSelector.addGoal(1, new HurtByTargetGoal(this) {
            @Override
            public boolean canUse() {
                return super.canUse() && (!raider() || getLastHurtByMob() != null && distanceToSqr(getLastHurtByMob()) <= RAID_RETALIATE * RAID_RETALIATE);
            }
        });
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false, (p, targetLevel) -> !raider()));
        // 防衛戦の狩り手: ビーコンのそばのプレイヤーと、守りのアンドロイドを狙う
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, true, false, (target, targetLevel) -> huntable(target)) {
            @Override
            public boolean canUse() {
                return raidHunter && raider() && super.canUse();
            }
        });
    }

    @Override
    protected boolean considersEntityAsAlly(net.minecraft.world.entity.Entity other) {
        return RuinGuards.isGuard(other) || super.considersEntityAsAlly(other);
    }

    @Override
    public boolean hurtServer(net.minecraft.server.level.ServerLevel damageLevel, net.minecraft.world.damagesource.DamageSource source, float amount) {
        if (RuinGuards.friendlyFire(source)) {
            return false;
        }
        return super.hurtServer(damageLevel, source, amount);
    }

    // ------------------------------------------------------------------ 防衛戦（0.25.0）

    /** 降りてきた誘引ビーコン（保存する）。 */
    @Nullable
    private net.minecraft.core.GlobalPos raidBeacon;
    private long raidSession;
    private float raidAttack = 1;
    private final java.util.List<net.minecraft.world.item.ItemStack> raidLoot = new java.util.ArrayList<>();
    /** 仕返しする距離と、仕返しをやめてビーコンへ戻る距離。ビーコンを撃つ距離（水平・上下）と間隔。 */
    static final double RAID_RETALIATE = 8, RAID_LEASH = 12, RAID_REACH = 3, RAID_HOVER = 3;
    static final int RAID_SHOT = 30;
    /** 狩り手が狙う範囲（ビーコンからの水平の距離）と、追う距離。 */
    static final double RAID_HUNT_RANGE = 40, RAID_HUNT_LEASH = 24;
    /** 運び手: 区画の縁からさらに外へ離れて降ろす距離、運ぶときにぶら下げたアンドロイドの足もとの空き、降ろす高さ。 */
    static final double CARRY_OUTSIDE = 6, CARRY_CLEARANCE = 2.5, CARRY_RELEASE = 0.8;
    /** 運び手が壁に阻まれて、その場で下ろすまでの tick。 */
    static final int CARRY_STUCK = 40;
    /** 空中の加速（バニラの 0.02）。運び手と、狙う相手のいない防衛戦のドローンは速く飛ぶ（降下帯から100ブロック近く飛ぶため）。 */
    static final float CARRY_FLYING_SPEED = 0.04F, RAID_FLYING_SPEED = 0.035F;

    @Override
    protected float getFlyingSpeed() {
        if (carrying()) return CARRY_FLYING_SPEED;
        if (raidBeacon != null && getTarget() == null) return RAID_FLYING_SPEED;
        return super.getFlyingSpeed();
    }
    /** 運び手か（アンドロイドをぶら下げている間）と、狩り手か（保存する）。運び手は降ろしたあと狩り手になる。 */
    private boolean raidCarrier, raidHunter;

    /** 防衛戦の役: 運び手（アンドロイドを運ぶ）か、狩り手（プレイヤーと守りを撃つ）か。 */
    public void setRaidRole(boolean carrier) {
        raidCarrier = carrier;
        raidHunter = !carrier;
    }

    public boolean raidCarrier() {
        return raidCarrier;
    }

    public boolean raidHunter() {
        return raidHunter;
    }

    /** アンドロイドを運んでいる最中か。 */
    public boolean carrying() {
        return raidCarrier && isVehicle();
    }

    /** 狩り手が狙う相手: ビーコンの近く（{@link #RAID_HUNT_RANGE}）にいるプレイヤーと、守りのアンドロイド。 */
    private boolean huntable(LivingEntity e) {
        if (!(e instanceof Player p && !p.isCreative() && !p.isSpectator())
                && !(e instanceof io.github.genichimaruo.singulo.android.RuinAndroid a && a.isGuard())) return false;
        if (raidBeacon == null) return false;
        var c = raidBeacon.pos();
        double dx = e.getX() - (c.getX() + 0.5), dz = e.getZ() - (c.getZ() + 0.5);
        return dx * dx + dz * dz <= RAID_HUNT_RANGE * RAID_HUNT_RANGE;
    }

    /** 運び手: 降ろすときは、つかんでいたアンドロイドを放し、狩り手になる。 */
    public void release() {
        ejectPassengers();
        if (raidCarrier) {
            raidCarrier = false;
            raidHunter = true;
            playSound(SoundEvents.CHAIN_BREAK, 0.8F, 1.4F);
        }
    }

    /** ぶら下げたアンドロイドが勝手に動かす（操る）ことはない。 */
    @Override
    @Nullable
    public LivingEntity getControllingPassenger() {
        return null;
    }

    /** 乗っている者は、座らずにぶら下がる。 */
    @Override
    public boolean shouldRiderSit() {
        return false;
    }

    /** ぶら下げる位置: 機体の真下（頭が機体の底に付く）。 */
    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, net.minecraft.world.entity.EntityDimensions dimensions, float scale) {
        return new Vec3(0, -passenger.getBbHeight() - 0.05, 0);
    }

    /** 防衛戦の部隊に加える。 */
    public void joinRaid(net.minecraft.core.GlobalPos beacon, long session, float attack) {
        raidBeacon = beacon;
        raidSession = session;
        raidAttack = attack;
    }

    @Override
    @Nullable
    public net.minecraft.core.GlobalPos raidBeacon() {
        return raidBeacon;
    }

    @Override
    public long raidSession() {
        return raidSession;
    }

    @Override
    public float raidAttack() {
        return raidAttack;
    }

    @Override
    public void noteRaidProgress() {
    }

    @Override
    public java.util.List<net.minecraft.world.item.ItemStack> raidLoot() {
        return raidLoot;
    }

    @Override
    public net.minecraft.world.entity.Mob raidSelf() {
        return this;
    }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (!dead && facilitySpawned && reason.shouldDestroy() && hasHome() && level() instanceof ServerLevel level) {
            PendingAndroidLosses.facility(level, getHomePosition(), getUUID(), false);
        }
        if (raidBeacon != null && reason.shouldDestroy() && level() instanceof ServerLevel level) {
            io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity.forget(level, this, reason == RemovalReason.KILLED);
        }
    }

    /** 防衛戦の部隊: ビーコンの上へ飛び、届けば光弾でビーコンを撃つ。 */
    private final class RaidGoal extends Goal {
        private int cooldown = RAID_SHOT;

        RaidGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return raider() && getTarget() == null && !jammed() && level() instanceof ServerLevel level
                    && io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity.beaconOf(level, SecurityDrone.this, true) != null;
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            if (!(level() instanceof ServerLevel level)) return;
            var beacon = io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity.beaconOf(level, SecurityDrone.this, true);
            if (beacon == null) return;
            Vec3 c = Vec3.atCenterOf(beacon.getBlockPos());
            getLookControl().setLookAt(c.x, c.y, c.z);
            double dx = c.x - getX(), dz = c.z - getZ();
            boolean near = dx * dx + dz * dz < RAID_REACH * RAID_REACH && Math.abs(getY() - c.y) < RAID_HOVER + 2;
            if (!near) {
                getMoveControl().setWantedPosition(c.x, c.y + RAID_HOVER, c.z, 1.0);
                return;
            }
            getMoveControl().setWantedPosition(getX(), c.y + RAID_HOVER, getZ(), 0.5);
            if (--cooldown <= 0) {
                cooldown = RAID_SHOT;
                // 光弾の筋（ビーコンへ）
                Vec3 from = position().add(0, 0.3, 0);
                Vec3 step = c.subtract(from).normalize().scale(0.4);
                for (int i = 0; i < 10; i++) {
                    Vec3 q = from.add(step.scale(i));
                    level.sendParticles(ParticleTypes.ELECTRIC_SPARK, q.x, q.y, q.z, 1, 0, 0, 0, 0);
                }
                playSound(SoundEvents.BLAZE_SHOOT, 0.6F, 1.8F);
                beacon.strike(level, SecurityDrone.this);
            }
        }
    }

    /**
     * 防衛戦の運び手: ビーコンの区画の縁の外（{@link #CARRY_OUTSIDE}）まで、ぶら下げたアンドロイドを運ぶ。着いたら地面の近くまで
     * 下りて放す（壁の内側へは降ろさない）。ビーコンがなくなったら、その場で放す。
     */
    private final class CarryGoal extends Goal {
        private int lowering, stuck;

        CarryGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return carrying() && !jammed();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void start() {
            lowering = 0;
            stuck = 0;
        }

        @Override
        public void tick() {
            if (!(level() instanceof ServerLevel level) || !carrying()) return;
            var beacon = io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity.beaconOf(level, SecurityDrone.this, true);
            if (beacon == null) {
                release();
                return;
            }
            Vec3 c = Vec3.atCenterOf(beacon.getBlockPos());
            double dx = getX() - c.x, dz = getZ() - c.z;
            double dist = Math.sqrt(dx * dx + dz * dz);
            double drop = beacon.zoneRadius() + CARRY_OUTSIDE;
            Entity rider = getFirstPassenger();
            double riderHeight = rider == null ? 0 : rider.getBbHeight();
            double ground = groundBelow();
            // 高い壁や建物に阻まれて進めない: その場で下ろす（アンドロイドは歩いて、壊して進む）
            stuck = horizontalCollision ? stuck + 1 : Math.max(0, stuck - 1);
            if (stuck > CARRY_STUCK && lowering == 0) {
                lowering = 1;
            }
            // 高所の降下足場の上に現れたら、縁までの距離によらず、そこへ降ろす
            boolean overPad = io.github.genichimaruo.singulo.raid.RaidLandingPad.under(level, beacon.getBlockPos(), position());
            if (dist > drop + 1.5 && lowering == 0 && !overPad) {
                // まだ遠い: ビーコンへ向かって、地面からぶら下げた高さで飛ぶ
                double k = (dist - drop) / Math.max(1e-3, dist);
                getMoveControl().setWantedPosition(getX() - dx * k, ground + riderHeight + CARRY_CLEARANCE, getZ() - dz * k, 1.2);
                getLookControl().setLookAt(c.x, getEyeY(), c.z);
                return;
            }
            // 着いた: 地面の近くまで下りて放す（下りきれなくても 3 秒で放す）
            lowering++;
            getMoveControl().setWantedPosition(getX(), ground + riderHeight + CARRY_RELEASE, getZ(), 0.6);
            if (getY() - ground <= riderHeight + CARRY_RELEASE + 0.5 || lowering > 60) {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() - 0.1, getZ(), 8, 0.3, 0.1, 0.3, 0.08);
                release();
            }
        }
    }

    /** 防衛戦の部隊は、プレイヤーが離れても消えない（防衛戦はだれもいなくても続く）。 */
    @Override
    public boolean removeWhenFarAway(double distance) {
        return raidBeacon == null && super.removeWhenFarAway(distance);
    }

    /** 壊れかけか（体力が最大の {@link #CRIPPLED_AT} 以下）。 */
    public boolean crippled() {
        return getHealth() <= getMaxHealth() * CRIPPLED_AT;
    }

    /** 真下のいちばん近い足場の上の高さ（{@link #GROUND_SEARCH} ブロックまで探す。なければ今の高さから探した深さだけ下）。 */
    double groundBelow() {
        net.minecraft.core.BlockPos.MutableBlockPos p = blockPosition().mutable();
        for (int i = 0; i <= GROUND_SEARCH; i++) {
            var shape = level().getBlockState(p).getCollisionShape(level(), p);
            if (!shape.isEmpty()) return p.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
            p.move(net.minecraft.core.Direction.DOWN);
        }
        return getY() - GROUND_SEARCH;
    }

    private double flightCeiling() {
        if (carrying()) {
            Entity rider = getFirstPassenger();
            return groundBelow() + (rider == null ? 0 : rider.getBbHeight()) + CARRY_CLEARANCE;
        }
        double height = crippled() ? LOW_FLIGHT : MAX_FLIGHT;
        double ground = groundBelow(), ceiling = ground + height;
        // 高い所のビーコンへ攻めるときは、足もとに地面がない・はるか下でも、ビーコンを撃てる高さまで上がれる
        if (raidBeacon != null && !crippled() && (ground <= getY() - GROUND_SEARCH
                || io.github.genichimaruo.singulo.raid.RaidBridgeGoal.tooLow(raidBeacon.pos(), ground))) {
            ceiling = Math.max(ceiling, raidBeacon.pos().getY() + 0.5 + RAID_HOVER + 0.5);
        }
        LivingEntity target = getTarget();
        return target != null && target.isAlive() ? Math.min(ceiling, target.getY() + height) : ceiling;
    }

    /** 高空からは降下する。壊れかけならさらに低く飛び、煙と火花を出す。 */
    @Override
    public void aiStep() {
        super.aiStep();
        if (!(level() instanceof ServerLevel level) || !isAlive()) {
            return;
        }
        if (raidBeacon != null && (tickCount + getId()) % 40 == 0
                && !io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity.stillRaiding(level, this)) {
            io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity.withdraw(level, this);   // 終わった防衛戦の残り
            return;
        }
        if (raidCarrier && !isVehicle()) {
            release();                                    // 運んでいたアンドロイドが倒された・降りた
        }
        if (carrying()) {
            setTarget(null);                              // 運んでいる間は戦わない
        }
        double leash = raidHunter ? RAID_HUNT_LEASH : RAID_LEASH;
        if (raidBeacon != null && getTarget() != null && (distanceToSqr(getTarget()) > leash * leash
                || raidHunter && !huntable(getTarget()) && distanceToSqr(getTarget()) > RAID_RETALIATE * RAID_RETALIATE)) {
            setTarget(null);
        }
        if (jamTicks > 0) {
            // 止まっている間: 回転翼が止まり、床へ落ちて火花を散らす
            setTarget(null);
            Vec3 v = getDeltaMovement();
            setDeltaMovement(v.x * 0.5, onGround() ? 0 : Math.max(v.y - 0.06, -0.5), v.z * 0.5);
            if (tickCount % 9 == 0) {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 0.3, getZ(), 2, 0.2, 0.1, 0.2, 0.06);
            }
            if (--jamTicks == 0) {
                entityData.set(JAMMED, false);
                playSound(SoundEvents.BEACON_ACTIVATE, 0.6F, 1.8F);
            }
            return;
        }
        double ceiling = flightCeiling();
        Vec3 v = getDeltaMovement();
        if (getY() > ceiling) {
            setDeltaMovement(v.x, Math.min(v.y, -0.18), v.z);
        } else if (v.y > 0 && getY() + v.y > ceiling) {
            setDeltaMovement(v.x, Math.max(0, ceiling - getY()), v.z);
        }
        if (!crippled()) return;
        if (tickCount % 6 == 0) {
            level.sendParticles(ParticleTypes.SMOKE, getX(), getY() + 0.3, getZ(), 1, 0.15, 0.1, 0.15, 0.01);
        }
        if (random.nextInt(25) == 0) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 0.3, getZ(), 3, 0.2, 0.1, 0.2, 0.05);
            playSound(SinguloSounds.get("security_drone.sputter"), 0.6F, 0.9F + random.nextFloat() * 0.3F);
        }
    }

    /** 光弾を1発撃つ（段階3は追尾）。 */
    void shoot(LivingEntity target) {
        if (getY() > Math.min(flightCeiling(), target.getY() + MAX_FLIGHT) + 0.25) return;
        int t = tier() - 1;
        Vec3 from = position().add(0, getBbHeight() * 0.35, 0).add(getLookAngle().scale(0.5));
        HorizonBolt bolt = new HorizonBolt(level(), this).style(COLORS[t], 0.55F, BOLT_DAMAGE[t]).armored(true);
        if (tier() == 3) {
            bolt.homing(target);
        }
        bolt.setPos(from);
        Vec3 d = target.getEyePosition().subtract(from).normalize();
        bolt.shoot(d.x, d.y, d.z, 1.1F, 2.0F);
        level().addFreshEntity(bolt);
        playSound(SoundEvents.BEACON_POWER_SELECT, 0.6F, 2.0F);
    }

    /** 段階3: 電磁パルスの輪を放つ。 */
    void pulse(ServerLevel level) {
        playSound(SoundEvents.TRIDENT_THUNDER.value(), 0.8F, 1.6F);
        for (int i = 0; i < 24; i++) {
            double a = Math.PI * 2 * i / 24;
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX() + Math.cos(a) * PULSE_RADIUS * 0.7, getY() + 0.3,
                    getZ() + Math.sin(a) * PULSE_RADIUS * 0.7, 2, 0.2, 0.2, 0.2, 0.3);
        }
        level.sendParticles(net.minecraft.core.particles.ColorParticleOption.create(net.minecraft.core.particles.ParticleTypes.FLASH, 0xFFFFFFFF), getX(), getY() + 0.3, getZ(), 1, 0, 0, 0, 0);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(PULSE_RADIUS),
                e -> e != this && e.isAlive() && !(e instanceof SecurityDrone) && !(e instanceof HorizonWarden))) {
            if (e.distanceTo(this) > PULSE_RADIUS) {
                continue;
            }
            hurtWithoutKnockback(e, damageSources().mobAttack(this), PULSE_DAMAGE);
            e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 1));
        }
    }

    /** Keep existing movement (including jumps), suppress only this hit's impulse. */
    static boolean hurtWithoutKnockback(Entity target, DamageSource source, float damage) {
        Vec3 velocity = target.getDeltaMovement();
        try { return target.hurtOrSimulate(source, damage); }
        finally { target.setDeltaMovement(velocity); }
    }

    @Override
    public boolean doHurtTarget(ServerLevel attackLevel, Entity target) {
        Vec3 velocity = target.getDeltaMovement();
        try { return super.doHurtTarget(attackLevel,target); }
        finally { target.setDeltaMovement(velocity); }
    }

    @Override
    public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    protected void checkFallDamage(double y, boolean onGround, BlockState state, net.minecraft.core.BlockPos pos) {}

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.IRON_GOLEM_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.IRON_GOLEM_DEATH;
    }

    /** 警備機ドックが出した個体か。この個体だけが、プレイヤーに倒されると部品を少し落とす（スポーンエッグなどの個体は落とさない）。 */
    private boolean facilitySpawned;
    public static final net.minecraft.resources.ResourceKey<net.minecraft.world.level.storage.loot.LootTable> FACILITY_LOOT = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE, io.github.genichimaruo.singulo.Singulo.id("entities/facility_drone"));

    public void markFacilitySpawned() {
        facilitySpawned = true;
    }

    /** ドックの個体がプレイヤーに倒されたら、ドックに知らせる（一波を全部倒したときだけメモリが出る）。 */
    @Override
    public void die(net.minecraft.world.damagesource.DamageSource source) {
        boolean wasDead = dead;
        super.die(source);
        if (wasDead || !dead) return;
        if (isVehicle()) {
            ejectPassengers();                            // 運び手が落とされたら、アンドロイドはその場に落ちる
        }
        if (!(level() instanceof ServerLevel level)) return;
        if (raidBeacon != null) {
            io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity.onDeath(level, this, source);
        }
        if (facilitySpawned && hasHome()) {
            PendingAndroidLosses.facility(level, getHomePosition(), getUUID(), source.getEntity() instanceof Player);
        }
    }

    public boolean facilitySpawned() {
        return facilitySpawned;
    }

    public java.util.Optional<net.minecraft.resources.ResourceKey<net.minecraft.world.level.storage.loot.LootTable>> effectiveLootTable() {
        return facilitySpawned ? java.util.Optional.of(FACILITY_LOOT) : getLootTable();
    }
    @Override
    protected void dropFromLootTable(ServerLevel level, DamageSource source, boolean playerKilled) {
        if (facilitySpawned) super.dropFromLootTable(level, source, playerKilled, effectiveLootTable().orElseThrow());
        else super.dropFromLootTable(level, source, playerKilled);
    }

    @Override
    public void addAdditionalSaveData(net.minecraft.world.level.storage.ValueOutput values) {
        CompoundTag tag = new CompoundTag();
        super.addAdditionalSaveData(values);
        tag.putInt("tier", tier());
        tag.putBoolean("facility_spawned", facilitySpawned);
        if (jamTicks > 0) {
            tag.putInt("jam_ticks", jamTicks);
        }
        // 出撃したドックと行動範囲（バニラは保存しないので、読み込み直すとドックに撃破を知らせられなくなる）
        if (hasHome()) {
            tag.put("home", io.github.genichimaruo.singulo.compat.NbtCompat.writeBlockPos(getHomePosition()));
            tag.putFloat("home_radius", getHomeRadius());
        }
        if (raidBeacon != null) {
            CompoundTag raid = new CompoundTag();
            raid.put("pos", io.github.genichimaruo.singulo.compat.NbtCompat.writeBlockPos(raidBeacon.pos()));
            raid.putString("dimension", raidBeacon.dimension().identifier().toString());
            raid.putLong("session", raidSession);
            raid.putFloat("attack", raidAttack);
            raid.putBoolean("carrier", raidCarrier);
            raid.putBoolean("hunter", raidHunter);
            tag.put("raid", raid);
        }

        values.store(tag);
    }

    @Override
    public void readAdditionalSaveData(net.minecraft.world.level.storage.ValueInput values) {
        CompoundTag tag = io.github.genichimaruo.singulo.compat.ValueIoCompat.read(values);
        super.readAdditionalSaveData(values);
        facilitySpawned = tag.getBooleanOr("facility_spawned", false);
        jamTicks = Math.max(0, tag.getIntOr("jam_ticks", 0));
        entityData.set(JAMMED, jamTicks > 0);
        if (tag.contains("tier")) {
            entityData.set(TIER, Mth.clamp(tag.getIntOr("tier", 0), 1, 3));
        }
        io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(tag, "home").ifPresent(home -> setHomeTo(home, (int) tag.getFloatOr("home_radius", 0.0F)));
        raidBeacon = null;
        tag.getCompound("raid").ifPresent(raid -> {
            var dimension = net.minecraft.resources.Identifier.tryParse(raid.getStringOr("dimension", ""));
            var pos = io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(raid, "pos").orElse(null);
            if (dimension == null || pos == null) return;
            raidBeacon = net.minecraft.core.GlobalPos.of(net.minecraft.resources.ResourceKey.create(
                    net.minecraft.core.registries.Registries.DIMENSION, dimension), pos);
            raidSession = raid.getLongOr("session", 0L);
            raidAttack = Math.max(0, raid.getFloatOr("attack", 0F));
            raidCarrier = raid.getBooleanOr("carrier", false);
            raidHunter = raid.getBooleanOr("hunter", false);
        });
    }

    /**
     * 戦い方: ふだんは相手の周りを回りながら光弾を撃つ。ときどき止まってレンズを光らせてから突進する（よけられる）。
     * 段階3は近づかれると電磁パルスをためて放つ。
     */
    private final class CombatGoal extends Goal {
        private int timer;
        private int shotCooldown = 30;
        private int burstLeft;
        private int nextMove = 60;
        private double orbitAngle;
        @Nullable
        private Vec3 ramDir;

        CombatGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity target = getTarget();
            return target != null && target.isAlive();
        }

        @Override
        public void start() {
            orbitAngle = random.nextDouble() * Math.PI * 2;
            setState(STATE_ORBIT);
        }

        @Override
        public void stop() {
            setState(STATE_ORBIT);
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            LivingEntity target = getTarget();
            if (target == null || !(level() instanceof ServerLevel level)) {
                return;
            }
            switch (state()) {
                case STATE_RAM_WINDUP -> {
                    // 止まって少し下がり、レンズを光らせる（前触れ）
                    getLookControl().setLookAt(target, 60, 60);
                    Vec3 back = position().subtract(target.getEyePosition()).normalize().scale(0.04);
                    setDeltaMovement(getDeltaMovement().scale(0.6).add(back));
                    if (--timer <= 0) {
                        ramDir = target.getEyePosition().subtract(position()).normalize();
                        timer = RAM_TICKS;
                        setState(STATE_RAM);
                        playSound(SoundEvents.FIREWORK_ROCKET_LAUNCH, 1.0F, 0.7F);
                    }
                }
                case STATE_RAM -> {
                    // 突進: ほぼまっすぐ（少しだけ追う）
                    Vec3 want = target.getEyePosition().subtract(position()).normalize();
                    ramDir = ramDir == null ? want : ramDir.lerp(want, 0.08).normalize();
                    setDeltaMovement(ramDir.scale(0.85));
                    getLookControl().setLookAt(target, 60, 60);
                    level.sendParticles(ParticleTypes.END_ROD, getX(), getY() + 0.3, getZ(), 1, 0.05, 0.05, 0.05, 0);
                    if (distanceToSqr(target) < 1.8 * 1.8) {
                        doHurtTarget((ServerLevel) level(), target);
                        timer = 0;
                    }
                    if (--timer <= 0 || horizontalCollision || verticalCollision) {
                        setDeltaMovement(getDeltaMovement().scale(-0.3));
                        setState(STATE_ORBIT);
                        nextMove = 50 + random.nextInt(40);
                    }
                }
                case STATE_PULSE -> {
                    setDeltaMovement(getDeltaMovement().scale(0.5));
                    if (timer % 4 == 0) {
                        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 0.3, getZ(), 4, 0.4, 0.3, 0.4, 0.05);
                    }
                    if (--timer <= 0) {
                        pulse(level);
                        setState(STATE_ORBIT);
                        nextMove = 60 + random.nextInt(40);
                    }
                }
                default -> orbit(level, target);
            }
        }

        /** 相手の周りを回りながら撃つ。ときどき突進か電磁パルスに移る。 */
        private void orbit(ServerLevel level, LivingEntity target) {
            orbitAngle += 0.035;
            double r = 6;
            Vec3 want = target.position().add(Math.cos(orbitAngle) * r, COMBAT_HEIGHT, Math.sin(orbitAngle) * r);
            want = new Vec3(want.x, Math.min(want.y, flightCeiling() - 0.5), want.z);
            getMoveControl().setWantedPosition(want.x, want.y, want.z, 1.1);
            getLookControl().setLookAt(target, 30, 30);
            boolean seen = hasLineOfSight(target);
            if (burstLeft > 0) {
                if (--shotCooldown <= 0 && seen) {
                    shoot(target);
                    burstLeft--;
                    shotCooldown = burstLeft > 0 ? 4 : 40 + random.nextInt(20);
                }
            } else if (--shotCooldown <= 0 && seen && distanceToSqr(target) < 16 * 16) {
                burstLeft = BURST[tier() - 1];
                shotCooldown = 0;
            }
            if (--nextMove <= 0) {
                if (tier() == 3 && distanceToSqr(target) < 5 * 5) {
                    timer = PULSE_CHARGE;
                    setState(STATE_PULSE);
                    playSound(SoundEvents.BEACON_ACTIVATE, 0.8F, 2.0F);
                } else if (seen) {
                    timer = RAM_WINDUP;
                    setState(STATE_RAM_WINDUP);
                    playSound(SoundEvents.BEACON_POWER_SELECT, 1.0F, 0.6F);
                } else {
                    nextMove = 20;
                }
            }
        }
    }
}
