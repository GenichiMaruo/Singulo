package io.github.genichimaruo.singulo.android;

import java.util.EnumSet;
import java.util.UUID;
import io.github.genichimaruo.singulo.fabric.FacilityEntities;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import org.joml.Vector3f;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.TamableAnimal;
import io.github.genichimaruo.singulo.ruin.SecurityDrone;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;

/**
 * Shared original print/save lifecycle. Deliberately abstract and unregistered:
 * the fabricator must not spawn a model or AI substitute for a real variant.
 */
public abstract class RuinAndroid extends Monster {
    public static final int PRINT_TICKS = AndroidLifecycle.PRINT_TICKS;
    public static final int HOME_RADIUS = AndroidLifecycle.HOME_RADIUS;
    public static final int CHARGE_MAX = AndroidLifecycle.DEFAULT_CHARGE;
    private static final EntityDataAccessor<Integer> PRINT = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> CHARGE = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> GUARD = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> JAMMED = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> WEAPON_LEVEL = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.INT);
    public static final int STATE_IDLE = 0, STATE_LOW_POWER = 1, STATE_CHARGING = 2, STATE_SOLAR = 3, STATE_RESTING = 4;
    public static final int STATE_SOLAR_FOLD = 7;
    static final int RATE_DOCK = 28, RATE_SOLAR = 14, RATE_REST = 10, FOLD_TICKS = 20, DOCK_RANGE = 32;
    protected int stateTicks;
    private int clientStateStart;
    private CompoundTag upgrades = new CompoundTag();
    private final AndroidLifecycle lifecycle = new AndroidLifecycle(CHARGE_MAX);

    protected RuinAndroid(EntityType<? extends RuinAndroid> type, Level level) {
        super(type, level);
        xpReward = 8;
        setPersistenceRequired();
        setPathfindingMalus(net.minecraft.world.level.pathfinder.PathType.WATER, 0);
        setDropChance(net.minecraft.world.entity.EquipmentSlot.CHEST, 0);
        setDropChance(net.minecraft.world.entity.EquipmentSlot.MAINHAND, 0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(PRINT, PRINT_TICKS);
        builder.define(CHARGE, CHARGE_MAX);
        builder.define(GUARD, false);
        builder.define(JAMMED, false);
        builder.define(STATE, STATE_IDLE);
        builder.define(WEAPON_LEVEL, 0);
    }

    public boolean printed() { return entityData.get(PRINT) >= PRINT_TICKS; }
    public float printProgress(float partialTick) {
        int print = entityData.get(PRINT);
        return print >= PRINT_TICKS ? 1 : Math.min(1, (print + partialTick) / PRINT_TICKS);
    }
    public int charge() { return entityData.get(CHARGE); }
    protected int maxCharge() { return CHARGE_MAX; }
    public boolean isGuard() { return entityData.get(GUARD); }
    public boolean jammed() { return entityData.get(JAMMED); }
    public boolean facilitySpawned() { return lifecycle.facilitySpawned(); }
    public UUID owner() { return lifecycle.owner(); }
    public BlockPos home() { return lifecycle.localHome(level().dimension()); }
    public GlobalPos homeAddress() { return lifecycle.address(); }

    public void startPrinting() { lifecycle.startPrinting(); updateLifecycleData(); }
    public void skipPrinting(int ticks) { lifecycle.skipPrinting(ticks); updateLifecycleData(); }
    protected void setCharge(int charge) { lifecycle.setCharge(charge, maxCharge()); updateLifecycleData(); }

    public void startFacilityPrint(BlockPos pos) {
        lifecycle.startFacilityPrint(GlobalPos.of(level().dimension(), pos.immutable()));
        applyHomeRestriction();
        updateLifecycleData();
    }

    protected void assignOwner(UUID owner, GlobalPos address) {
        lifecycle.assignOwner(owner, address);
        applyHomeRestriction();
        updateLifecycleData();
    }

    protected void makeFactoryMade(boolean prototype) {
        lifecycle.markFactory(prototype);
        xpReward = 0;
        if (!prototype) {
            var attribute = getAttribute(Attributes.MAX_HEALTH);
            attribute.setBaseValue(attribute.getBaseValue() * 0.5);
            setHealth(getMaxHealth());
        }
    }

    @Override
    protected void dropFromLootTable(DamageSource source, boolean recentlyHit) {
        if (!lifecycle.factoryMade()) super.dropFromLootTable(source, recentlyHit);
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType reason,
                                       SpawnGroupData data) {
        startPrinting();
        return super.finalizeSpawn(level, difficulty, reason, data);
    }

    public void jamFor(int ticks) { lifecycle.jamFor(ticks); interruptMotion(); updateLifecycleData(); }
    public void jam(UUID source) { lifecycle.jam(source); interruptMotion(); updateLifecycleData(); }
    public void unjam() { lifecycle.unjam(); updateLifecycleData(); }

    protected boolean isReady() {
        return printed() && charge() > 0 && !jammed() && !lifecycle.dismantling();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 30).add(Attributes.ARMOR, 4)
                .add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.FLYING_SPEED, 0.4)
                .add(Attributes.ATTACK_DAMAGE, 5).add(Attributes.FOLLOW_RANGE, 24)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.3).add(Attributes.STEP_HEIGHT, 1);
    }

    public abstract RuinAndroidKind kind();
    protected abstract void registerCombat();
    protected double moveReach() { return 0; }
    public int state() { return entityData.get(STATE); }
    public int weaponLevel() { return entityData.get(WEAPON_LEVEL); }

    protected void setState(int state) {
        entityData.set(STATE, state);
        stateTicks = 0;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key.equals(STATE) && level().isClientSide) clientStateStart = tickCount;
    }

    public int visibleStateTicks() { return level().isClientSide ? tickCount - clientStateStart : stateTicks; }

    public boolean active() { return isReady() && !usesPowerGoal(state()); }

    private static boolean usesPowerGoal(int state) {
        return state == STATE_LOW_POWER || state == STATE_CHARGING || state == STATE_SOLAR
                || state == STATE_RESTING || state == STATE_SOLAR_FOLD;
    }

    protected boolean spend(int cost) {
        if (charge() < cost) {
            if (active()) powerDown();
            return false;
        }
        setCharge(charge() - cost);
        if (charge() == 0) powerDown();
        return true;
    }

    protected boolean rapidCooldown() {
        return tickCount % 3 == 0 && getMainHandItem().getItem() instanceof AndroidWeaponModuleItem module
                && module.kind() == AndroidWeaponModuleItem.Kind.RAPID;
    }

    private void powerDown() {
        setCharge(0);
        setState(STATE_LOW_POWER);
        getNavigation().stop();
        playSound(FacilityEntities.ANDROID_POWER_DOWN, 0.8F, 1.6F);
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        AABB box = super.getBoundingBoxForCulling();
        double range = moveReach();
        return range > 0 ? box.inflate(range, 1.5, range) : box;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this) {
            @Override public boolean canUse() { return isInLava() && super.canUse(); }
        });
        goalSelector.addGoal(1, new PowerGoal());
        registerCombat();
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7) {
            @Override public boolean canUse() { return active() && !isGuard() && super.canUse(); }
        });
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 10));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this) {
            @Override public boolean canUse() { return super.canUse() && active() && canHit(getLastHurtByMob()); }
        });
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                target -> active() && target != null && canHit(target)));
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, net.minecraft.world.entity.Mob.class, 5, true, false,
                target -> active() && isGuard() && canHit(target)));
    }

    boolean canHit(LivingEntity target) {
        return target != null && canHit(isGuard(), this, target);
    }

    @Override
    public boolean isAlliedTo(Entity entity) {
        if (!isGuard()) {
            return entity instanceof RuinAndroid android && !android.isGuard() || entity instanceof SecurityDrone || super.isAlliedTo(entity);
        }
        return entity instanceof Player || entity instanceof RuinAndroid android && android.isGuard()
                || entity instanceof net.minecraft.world.entity.animal.AbstractGolem
                || entity instanceof TamableAnimal pet && pet.isTame() || super.isAlliedTo(entity);
    }

    protected boolean canHitAsOwnedGuard(LivingEntity target) {
        return target instanceof Enemy && !(target instanceof TamableAnimal)
                && !(target instanceof RuinAndroid android && android.isGuard());
    }

    /** The unavailable original station must provide the real charge supply before this route activates. */
    protected boolean validChargeDock(ServerLevel level, BlockPos pos) { return false; }

    private static boolean sunlit(ServerLevel level, BlockPos pos) {
        return level.isDay() && !level.isRaining() && level.canSeeSky(pos.above());
    }

    private final class PowerGoal extends Goal {
        PowerGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }
        @Override public boolean canUse() { return !printed() || charge() == 0 || usesPowerGoal(state()); }
        @Override public boolean requiresUpdateEveryTick() { return true; }

        @Override public void tick() {
            if (!printed() || jammed() || !(level() instanceof ServerLevel level)) return;
            if (state() == STATE_IDLE && charge() == 0) setState(STATE_LOW_POWER);
            if (state() == STATE_SOLAR_FOLD) {
                getNavigation().stop();
                if (stateTicks >= FOLD_TICKS) setState(STATE_IDLE);
                return;
            }
            BlockPos home = home();
            Vec3 dock = home == null || !validChargeDock(level, home) ? null : Vec3.atBottomCenterOf(home.above());
            if (state() == STATE_LOW_POWER) {
                if (!isInWater() && (dock == null || dock.distanceToSqr(position()) > DOCK_RANGE * DOCK_RANGE || stateTicks > 400)) {
                    getNavigation().stop();
                    setState(sunlit(level, blockPosition()) ? STATE_SOLAR : STATE_RESTING);
                    playSound(FacilityEntities.ANDROID_CHARGE_START, 0.6F, 1.2F);
                } else if (dock != null && onDock(dock)) {
                    getNavigation().stop();
                    setState(STATE_CHARGING);
                    playSound(FacilityEntities.ANDROID_CHARGE_START, 0.6F, 1.4F);
                } else if (dock != null && stateTicks % 10 == 1) {
                    getNavigation().moveTo(dock.x, dock.y, dock.z, 0.75);
                }
                return;
            }
            getNavigation().stop();
            if (state() == STATE_CHARGING) {
                if (dock == null || !onDock(dock)) {
                    setState(STATE_LOW_POWER);
                    return;
                }
                Vec3 center = dock.subtract(position()).multiply(1, 0, 1);
                if (center.length() > 0.04) setDeltaMovement(center.x * 0.3, getDeltaMovement().y, center.z * 0.3);
                else setPos(dock.x, getY(), dock.z);
            } else if (stateTicks % 40 == 0) {
                int next = sunlit(level, blockPosition()) ? STATE_SOLAR : STATE_RESTING;
                if (state() != next) setState(next);
            }
            int rate = state() == STATE_CHARGING ? RATE_DOCK : state() == STATE_SOLAR ? RATE_SOLAR : RATE_REST;
            setCharge(charge() + rate);
            if (stateTicks % 8 == 0) sparks(level, position().add(0, state() == STATE_SOLAR ? 2.2 : 0.2, 0), 2, 0.3);
            if (charge() >= maxCharge()) {
                setState(state() == STATE_SOLAR ? STATE_SOLAR_FOLD : STATE_IDLE);
                playSound(FacilityEntities.ANDROID_CHARGED, 0.7F, 1.9F);
            }
        }

        private boolean onDock(Vec3 dock) {
            return Math.abs(getX() - dock.x) < 0.5 && Math.abs(getZ() - dock.z) < 0.5
                    && Math.abs(getY() - dock.y) < 0.125;
        }
    }

    /** 前方 arcDeg 度・距離 reach の扇の中の相手に当てる（技の当たり判定）。当たった数を返す。 */
    protected int sweep(double reach, double arcDeg, float damage, double knockback) {
        if (!(level() instanceof ServerLevel)) {
            return 0;
        }
        Vec3 look = Vec3.directionFromRotation(0, yBodyRot);
        int hits = 0;
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(reach), this::canHit)) {
            Vec3 to = e.position().subtract(position()).multiply(1, 0, 1);
            double dist = to.length();
            if (dist > reach + e.getBbWidth() / 2) {
                continue;
            }
            if (arcDeg < 360 && dist > 0.6) {
                double cos = to.normalize().dot(look);
                if (cos < Math.cos(Math.toRadians(arcDeg / 2))) {
                    continue;
                }
            }
            if (e.hurt(damageSources().mobAttack(this), damage)) {
                hits++;
                Vec3 push = (dist > 0.01 ? to.normalize() : look).scale(knockback);
                e.setDeltaMovement(e.getDeltaMovement().add(push.x, 0.2 + knockback * 0.2, push.z));
                e.hurtMarked = true;
            }
        }
        return hits;
    }

    /** 光の粒（型の色）。 */
    protected void sparks(ServerLevel level, Vec3 at, int count, double spread) {
        int c = accent();
        level.sendParticles(new DustParticleOptions(new Vector3f(((c >> 16) & 0xFF) / 255F, ((c >> 8) & 0xFF) / 255F, (c & 0xFF) / 255F), 0.8F),
                at.x, at.y, at.z, count, spread, spread, spread, 0);
    }

    /** Original variant accent for persistent effect state and its renderer. */
    public abstract int accent();

    /** Owned programs, boss hunting and station access checks belong to the full original guard runtime. */

    static boolean canHit(boolean guardSide, Entity owner, LivingEntity target) {
        if (!target.isAlive() || target == owner || target instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        if (guardSide) {
            return owner instanceof RuinAndroid android ? android.canHitAsOwnedGuard(target)
                    : target instanceof Enemy && !(target instanceof TamableAnimal)
                    && !(target instanceof RuinAndroid android && android.isGuard());
        }
        return !(target instanceof SecurityDrone) && !(target instanceof RuinAndroid android && !android.isGuard())
                && !(owner != null && owner.isAlliedTo(target));
    }

    @Override
    protected boolean isImmobile() {
        return super.isImmobile() || jammed() || getVehicle() instanceof io.github.genichimaruo.singulo.ruin.SecurityDrone;
    }

    @Override
    public boolean canBeSeenAsEnemy() {
        return lifecycle.jammedBy() == null && super.canBeSeenAsEnemy();
    }

    @Override
    protected boolean shouldDespawnInPeaceful() { return !isGuard(); }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && (!printed() || lifecycle.dismantling() || lifecycle.jammedBy() != null)) return false;
        return super.hurt(source, amount);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) stateTicks++;
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (!(level() instanceof ServerLevel server) || !isAlive() || lifecycle.dismantling()) return;
        if (lifecycle.jammed()) {
            interruptMotion();
            UUID source = lifecycle.jammedBy();
            lifecycle.advanceJam(tickCount, source != null && tickCount % 20 == 0
                    && server.getEntity(source) instanceof LivingEntity entity && entity.isAlive());
            updateLifecycleData();
            return;
        }
        if (!printed()) {
            int previous = lifecycle.print();
            var motion = getDeltaMovement();
            setDeltaMovement(0, Math.min(0, motion.y), 0);
            boolean finished = lifecycle.advancePrinting();
            updateLifecycleData();
            if (finished) onPrintFinished(server);
            else if (previous % 6 == 0) playSound(SoundEvents.NOTE_BLOCK_HAT.value(), 0.4F, 1.4F + previous / (float) PRINT_TICKS);
        }
    }

    /** Real variants layer the original completion cue and station feedback here. */
    protected void onPrintFinished(ServerLevel level) {
        playSound(FacilityEntities.ANDROID_CHARGED, 0.8F, 1.8F);
    }

    private void interruptMotion() {
        getNavigation().stop();
        setTarget(null);
        setDeltaMovement(0, Math.min(0, getDeltaMovement().y), 0);
    }

    private void applyHomeRestriction() {
        BlockPos home = home();
        if (home != null) restrictTo(home, HOME_RADIUS);
        else clearRestriction();
    }

    private void updateLifecycleData() {
        entityData.set(PRINT, lifecycle.print());
        entityData.set(CHARGE, lifecycle.charge());
        entityData.set(GUARD, lifecycle.guard());
        entityData.set(JAMMED, lifecycle.jammed());
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        lifecycle.save(tag);
        if (!upgrades.isEmpty()) tag.put("upgrades", upgrades.copy());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        lifecycle.load(tag, level().dimension(), maxCharge());
        upgrades = tag.getCompound("upgrades").copy();
        entityData.set(WEAPON_LEVEL, Math.max(0, Math.min(2, upgrades.getInt("weapon"))));
        setState(lifecycle.charge() == 0 ? STATE_LOW_POWER : STATE_IDLE);

        if (lifecycle.factoryMade()) xpReward = 0;
        applyHomeRestriction();
        updateLifecycleData();
    }
}
