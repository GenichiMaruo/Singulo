package io.github.genichimaruo.singulo.android;

import java.util.UUID;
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
    private final AndroidLifecycle lifecycle = new AndroidLifecycle(CHARGE_MAX);

    protected RuinAndroid(EntityType<? extends RuinAndroid> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(PRINT, PRINT_TICKS);
        builder.define(CHARGE, CHARGE_MAX);
        builder.define(GUARD, false);
        builder.define(JAMMED, false);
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

    /** Original variant accent for persistent effect state and its renderer. */
    public abstract int accent();

    /** Owned programs, boss hunting and station access checks belong to the full original guard runtime. */
    protected abstract boolean canHitAsOwnedGuard(LivingEntity target);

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
    protected abstract void onPrintFinished(ServerLevel level);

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
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        lifecycle.load(tag, level().dimension(), maxCharge());
        if (lifecycle.factoryMade()) xpReward = 0;
        applyHomeRestriction();
        updateLifecycleData();
    }
}
