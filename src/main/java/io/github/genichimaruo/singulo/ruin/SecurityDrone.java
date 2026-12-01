package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.registry.SinguloSounds;
import java.util.EnumSet;
import org.jspecify.annotations.Nullable;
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
public class SecurityDrone extends Monster {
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
        goalSelector.addGoal(1, new CombatGoal());
        goalSelector.addGoal(5, new WaterAvoidingRandomFlyingGoal(this, 1.0));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 12));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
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

    /** 壊れかけか（体力が最大の {@link #CRIPPLED_AT} 以下）。 */
    public boolean crippled() {
        return getHealth() <= getMaxHealth() * CRIPPLED_AT;
    }

    /** 真下のいちばん近い足場の上の高さ（{@link #GROUND_SEARCH} ブロックまで探す。なければ今の高さから探した深さだけ下）。 */
    double groundBelow() {
        net.minecraft.core.BlockPos.MutableBlockPos p = blockPosition().mutable();
        for (int i = 0; i <= GROUND_SEARCH; i++) {
            if (!level().getBlockState(p).getCollisionShape(level(), p).isEmpty()) {
                return p.getY() + level().getBlockState(p).getCollisionShape(level(), p).max(net.minecraft.core.Direction.Axis.Y);
            }
            p.move(net.minecraft.core.Direction.DOWN);
        }
        return getY() - GROUND_SEARCH;
    }

    private double flightCeiling() {
        double height = crippled() ? LOW_FLIGHT : MAX_FLIGHT;
        double ceiling = groundBelow() + height;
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
        super.die(source);
        if (facilitySpawned && source.getEntity() instanceof net.minecraft.world.entity.player.Player && hasHome()
                && level().getBlockEntity(getHomePosition()) instanceof GuardDockBlockEntity dock) {
            dock.recordKill(getUUID());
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
