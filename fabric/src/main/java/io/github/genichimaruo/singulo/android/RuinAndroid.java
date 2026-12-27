package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.android.work.PathRule;
import io.github.genichimaruo.singulo.gravity.ZeroGravity;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity;

import java.util.EnumSet;
import java.util.UUID;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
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
import net.minecraft.world.item.ItemStack;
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
    public static final int STATE_SOLAR_FOLD = 7, STATE_RETREAT = 5;
    public static final int MODE_GUARD = 0, MODE_WANDER = 1, MODE_FOLLOW = 2;
    private static final int WANDER_RADIUS = 16, TOP_UP_RANGE = 24;
    private int retreatCooldown;
    private int ownedMode, retreatPercent = 30;
    private boolean escort = true;
    public static final int STATE_FLOAT_REST = 94, STATE_SEABED_REST = 95;
    private static final int LAND_SEARCH = 12, LAND_GIVE_UP = 100;
    private boolean swimming, floating;
    private int dryTicks;
    private PathNavigation groundNavigation, flightNavigation;
    private MoveControl groundMove, flightMove;
    static final int RATE_DOCK = 28, RATE_SOLAR = 14, RATE_REST = 10, FOLD_TICKS = 20, DOCK_RANGE = 32;
    protected int stateTicks;
    private int clientStateStart;
    private CompoundTag upgrades = new CompoundTag();
    private static final String ORIGIN_STAGE = "singulo_jammer_origin_stage";
    private int originStage;
    public static final net.minecraft.resources.ResourceKey<net.minecraft.world.level.storage.loot.LootTable> FACILITY_LOOT =
            net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE,
                    io.github.genichimaruo.singulo.fabric.SinguloFabric.id("entities/facility_android"));
    private final AndroidLifecycle lifecycle = new AndroidLifecycle(CHARGE_MAX);

    final AndroidWorkState work = new AndroidWorkState();

    boolean hasPitAssignmentForGear() { return pitOre.station != null; }

    @Override protected net.minecraft.world.InteractionResult mobInteract(Player player, net.minecraft.world.InteractionHand hand) {
        if (!isGuard() || player.isShiftKeyDown()) return super.mobInteract(player, hand);
        if (player instanceof net.minecraft.server.level.ServerPlayer p) FieldMenu.open(p, null, this);
        return net.minecraft.world.InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override protected void dropEquipment() {
        super.dropEquipment();
        if (level() instanceof ServerLevel && !lifecycle.dismantling()) FieldMenu.onDeath(this);
    }

    boolean canTakeFieldOrder(UUID owner) {
        return pitOre.station == null && canBuild(owner) && work.enabled;
    }

    MiningReturn workReturn() { return miningReturn; }
    private AndroidConstructionGoal construction;

    public boolean workEnabled() { return work.enabled; }
    public BlockPos constructionStation() { return construction.station(); }
    public UUID constructionStationIdentity() { return construction.stationIdentity(); }
    public boolean hasConstructionCargo() { return work.hasConstructionCargo(); }
    public ItemStack constructionCargo() { return work.constructionCargo(); }

    public boolean receiveConstructionCargo(io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity station,
                                            ItemStack stack, int sourceSlot) {
        if (!canContinueConstruction() || work.hasConstructionCargo() || !work.freeBaseSlot()
                || !station.authorizesPickup(this, stack, sourceSlot)) return false;
        work.acceptConstructionCargo(stack, sourceSlot, owner());
        return true;
    }

    public boolean readyForConstructionPlacement() { return canContinueConstruction(); }

    public boolean matchesConstructionCargo(net.minecraft.world.level.block.Block block, int count, int slot) {
        var cargo = work.constructionCargo();
        return java.util.Objects.equals(owner(), work.constructionCargoOwner()) && work.constructionSourceSlot() == slot
                && cargo.getCount() == count && (block == net.minecraft.world.level.block.Blocks.WATER ? cargo.is(net.minecraft.world.item.Items.WATER_BUCKET)
                : cargo.getItem() instanceof net.minecraft.world.item.BlockItem item && item.getBlock() == block);
    }

    public boolean debitConstructionCargo(io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity station,
                                           net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext tx, boolean water) {
        if (!canContinueConstruction() || !work.hasConstructionCargo() || !station.authorizesDryDebit(this)
                || water && !work.constructionCargo().is(net.minecraft.world.item.Items.WATER_BUCKET)) return false;
        work.debitConstructionCargo(tx, water);
        return true;
    }

    public boolean returnConstructionCargo(io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity station) {
        if (!work.hasConstructionCargo() || !java.util.Objects.equals(owner(), work.constructionCargoOwner()) || !station.acceptReturn(this, work.constructionCargo(), work.constructionSourceSlot()))
            return false;
        work.clearConstructionCargo();
        return true;
    }

    public void finishConstructionReturn(io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity station) {
        if (!hasConstructionCargo() && station.hasAuthorizedWorker(this)) clearConstructionBinding();
    }

    void orphanConstructionCargo(ServerLevel server) {
        if (!hasConstructionCargo() || work.constructionCargoOwner() == null) return;
        PendingConstructionCargo.get(server.getServer()).keep(work.constructionCargoOwner(), work.constructionCargo());
        var bound = constructionStation();
        if (bound != null && server.isLoaded(bound)
                && server.getBlockEntity(bound) instanceof io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity station)
            station.cargoOrphaned(this);
        work.clearConstructionCargo();
        clearConstructionBinding();
    }

    public boolean setWorkEnabled(Player player, boolean enabled) {
        if (!(level() instanceof ServerLevel server) || player.level() != server || !isGuard() || !player.isAlive()
                || player.isSpectator() || !player.getUUID().equals(owner())
                || server.getPlayerByUUID(owner()) != player || player.distanceToSqr(this) > 64) return false;
        work.enabled = enabled;
        if (!enabled) {
            var bound = constructionStation();
            if (work.hasConstructionCargo() && bound != null && server.isLoaded(bound)
                    && server.getBlockEntity(bound) instanceof io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity station)
                station.requestWorkerReturn(this);
            else clearConstructionBinding();
        }
        return true;
    }

    private AndroidPitOreGoal pitOre;
    private final MiningReturn miningReturn = new MiningReturn();

    private boolean canContinuePitWork() {
        return canContinueConstruction() && work.enabled && !work.hasConstructionCargo() && constructionStation() == null;
    }

    public boolean canStartPitWork(UUID builder) {
        return pitOre.station == null && builder != null && builder.equals(owner()) && canContinuePitWork()
                && charge() >= (maxCharge() + 1) / 2;
    }

    public boolean hasPitAssignment(io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity station) {
        return pitOre.station == station && station.employs(this) && canContinuePitWork()
                && charge() > Math.max(3, maxCharge() / 10);
    }
    public boolean bindPit(io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity station, UUID builder) {
        if (!canStartPitWork(builder) || !station.employs(this)) return false;
        if (!(level() instanceof ServerLevel server)) return false;
        pitOre.station = station;
        miningReturn.depart(server, station.getBlockPos());
        return true;
    }

    public boolean canBuild(UUID builder) {
        return builder != null && builder.equals(owner()) && canContinueConstruction() && constructionStation() == null
                && !work.hasConstructionCargo() && work.freeBaseSlot();
    }

    boolean canContinueConstruction() {
        return isGuard() && isAlive() && printed() && active() && (work.enabled || work.hasConstructionCargo()) && !work.hasOtherWork()
                && !isPassenger() && !isVehicle() && !isNoAi() && getTarget() == null;
    }

    public boolean bindConstruction(io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity station, Player player) {
        if (!canBuild(player.getUUID()) || !station.mayBindWorker(this, player)) return false;
        work.personalMask = work.occupiedBaseMask();
        construction.bind(station.getBlockPos(), station.custodyIdentity());
        return true;
    }

    public boolean releaseConstruction(io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity station, Player player) {
        if (!station.mayReleaseWorker(this, player)) return false;
        clearConstructionBinding();
        return true;
    }

    void clearConstructionBinding() {
        if (work.hasConstructionCargo()) return;
        var bound = constructionStation();
        if (bound != null && level() instanceof ServerLevel server && server.isLoaded(bound)
                && server.getBlockEntity(bound) instanceof io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity station)
            station.workerWithdrawn(this);
        construction.release();
        work.personalMask = 0;
    }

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
    /** Uses the original half dock rate/cost; charge only after the live station pays the whole batch. */
    public void receiveConstructionSiteCharge(ConstructionStationBlockEntity station, int ticks) {
        int state = state();
        if (!isAlive() || !printed() || ticks <= 0 || state == STATE_CHARGING || state == STATE_SOLAR
                || state == STATE_RESTING || state == STATE_FLOAT_REST || state == STATE_SEABED_REST) return;
        int rate = RATE_DOCK / 2;
        int gain = (int) Math.min(maxCharge() - charge(), (long) rate * ticks);
        if (gain <= 0) return;
        int fe = (int) Math.ceilDiv((long) gain * (OwnedAndroidStation.CHARGE_FE / 2), rate);
        if (station.payForSiteCharge(this, fe)) setCharge(charge() + gain);
    }

    protected void setCharge(int charge) { lifecycle.setCharge(charge, maxCharge()); updateLifecycleData(); }

    public void startFacilityPrint(BlockPos pos) {
        lifecycle.startFacilityPrint(GlobalPos.of(level().dimension(), pos.immutable()));
        if (level() instanceof ServerLevel server) recordFacilityOrigin(server, pos);
        applyHomeRestriction();
        updateLifecycleData();
    }

    int originStage() { return originStage; }

    private void recordFacilityOrigin(ServerLevel level, BlockPos pos) {
        var structures = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
        var manager = level.structureManager();
        originStage = 1;
        for (var structure : manager.getAllStructuresAt(pos).keySet()) {
            var id = structures.getKey(structure);
            if (id == null || !id.getNamespace().equals("singulo")) continue;
            int stage = switch (id.getPath()) {
                case "research_building" -> 2;
                case "culture_facility", "android_lab" -> 3;
                case "final_lab", "hangar" -> 4;
                case "sunken_reactor" -> 5;
                default -> 1;
            };
            if (stage > originStage && manager.getStructureWithPieceAt(pos, structure).isValid()) originStage = stage;
        }
    }

    @Override protected net.minecraft.resources.ResourceKey<net.minecraft.world.level.storage.loot.LootTable> getDefaultLootTable() {
        return facilitySpawned() ? FACILITY_LOOT : super.getDefaultLootTable();
    }

    static int supportedOwnedMode(int mode) { return mode >= MODE_GUARD && mode <= MODE_FOLLOW ? mode : MODE_GUARD; }

    final void configureOwnedMode(int mode, int retreat, boolean armedEscort) {
        if (!isGuard()) return;
        int nextMode = supportedOwnedMode(mode), nextRetreat = Math.clamp(retreat, 0, 90);
        if (ownedMode == nextMode && retreatPercent == nextRetreat && escort == armedEscort) return;
        ownedMode = nextMode;
        retreatPercent = nextRetreat;
        escort = armedEscort;
        applyHomeRestriction();
        getNavigation().stop();
        if (getTarget() != null && !targetPolicy(getTarget())) setTarget(null);
    }

    final int ownedMode() { return ownedMode; }
    final boolean armedEscort() { return escort; }

    /** Ordinary idle maintenance, separate from manual recall and emergency retreat. */
    final boolean needsIdleService() {
        int phase = tickCount % 20;
        if (phase != 7 && phase != 13) return false;
        if (!isGuard() || !active() || home() == null || ownedMode == MODE_FOLLOW || retreatCooldown > 0
                || getTarget() != null || tickCount - getLastHurtByMobTimestamp() <= 100
                || constructionStation() != null || hasConstructionCargo() || pitOre.station != null || work.hasOtherWork()) {
            return false;
        }
        if (phase == 7) return getHealth() < getMaxHealth();
        return charge() < maxCharge()
                && Vec3.atBottomCenterOf(home().above()).distanceToSqr(position()) < TOP_UP_RANGE * TOP_UP_RANGE;
    }

    final void recallToOwnedStation() {
        // RC1 allows a manual return during power loss or panel folding, even without combat power.
        boolean returningFromPowerLoss = state() == STATE_LOW_POWER || state() == STATE_SOLAR_FOLD;
        if (isGuard() && (active() || (returningFromPowerLoss && canReceiveOrders()))) {
            setTarget(null);
            setState(STATE_RETREAT);
        }
    }

    final void loseOwnedHome() {
        if (!isGuard()) return;
        lifecycle.setHome(null);
        applyHomeRestriction();
        if (state() == STATE_CHARGING || state() == STATE_RETREAT) setState(charge() == 0 ? STATE_LOW_POWER : STATE_IDLE);
    }

    protected void assignOwner(UUID owner, GlobalPos address) {
        lifecycle.assignOwner(owner, address);
        updateLifecycleData();
        applyHomeRestriction();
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
        return canReceiveOrders() && charge() > 0;
    }

    private boolean canReceiveOrders() {
        return printed() && !jammed() && !lifecycle.dismantling();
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
    /** Owned-only patterns need not belong to the ruins' random print pool. */
    protected int savedWeaponLimit() { return 2; }
    protected int weaponLevelLimit() { return kind().weaponLevels; }

    protected void syncStationUpgrades(AndroidUpgrades value) {
        entityData.set(WEAPON_LEVEL, Math.min(weaponLevelLimit(), value.weapon()));
    }

    final void applyStationUpgrades(AndroidUpgrades value) {
        upgrades = value.isNone() ? new CompoundTag() : value.save();
        syncStationUpgrades(value);
        value.applyAttributes(this);
        setHealth(getMaxHealth());
    }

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
        return state == STATE_LOW_POWER || state == STATE_RETREAT || state == STATE_CHARGING || state == STATE_SOLAR
                || state == STATE_RESTING || state == STATE_SOLAR_FOLD
                || state == STATE_FLOAT_REST || state == STATE_SEABED_REST;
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

    protected void powerDown() {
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
        construction = new AndroidConstructionGoal(this);
        goalSelector.addGoal(2, construction);
        pitOre = new AndroidPitOreGoal(this);
        goalSelector.addGoal(2, pitOre);
        goalSelector.addGoal(2, new FieldMiningGoal(this));
        registerCombat();
        goalSelector.addGoal(3, new OwnedGuardGoal());
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7) {
            @Override public boolean canUse() { return active() && (!isGuard() || ownedMode == MODE_WANDER) && super.canUse(); }
        });
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 10));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this) {
            @Override public boolean canUse() { return super.canUse() && active() && targetPolicy(getLastHurtByMob()); }
        });
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                target -> active() && targetPolicy(target)));
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, net.minecraft.world.entity.Mob.class, 5, true, false,
                target -> active() && isGuard() && targetPolicy(target)));
    }

    private Player followOwner() {
        if (owner() == null) return null;
        Player p = level().getPlayerByUUID(owner());
        return p != null && !p.isSpectator() && p.isAlive() ? p : null;
    }

    public int workTicks(int ticks) { return ticks; }
    double guardRange() { return 14; }
    public float chargeFraction() { return Math.min(1, charge() / (float) maxCharge()); }

    // Only on an actual formation request. No new goals on ordinary, unassisted units.
    interface AssistLeader {
        boolean gathersAssist(RuinAndroid ally);
        Vec3 assistFocus();
    }

    static final int COST_ASSIST = 250, STATE_ASSIST = 96;
    private AssistLeader assisting;
    private boolean assistInstalled;

    boolean isWorking() {
        return work.hasOtherWork() || hasConstructionCargo() || goalSelector.getAvailableGoals().stream()
                .anyMatch(g -> g.isRunning() && (g.getGoal() == construction || g.getGoal() == pitOre));
    }

    boolean busy() { return isWorking() || assisting != null && assisting.gathersAssist(this); }

    boolean canAssist() {
        return isAlive() && isGuard() && active() && !busy() && !isSleeping() && !isPassenger() && charge() > COST_ASSIST
                && (state() == STATE_IDLE || getTarget() != null && getTarget().isAlive());
    }

    void assist(AssistLeader leader) {
        if (!assistInstalled) {
            goalSelector.addGoal(1, new AssistGoal());
            assistInstalled = true;
        }
        assisting = leader;
    }

    /** 力を貸す構えに入っているか。 */
    boolean assists(AssistLeader leader) {
        return isAlive() && assisting == leader && state() == STATE_ASSIST;
    }

    /** 合技に力を貸す。今の技を出し切ってから構え、合技が終わるか取りやめになったら、すぐ元の行動へ戻る。 */
    private final class AssistGoal extends Goal {
        AssistGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        }

        @Override
        public boolean canUse() {
            return assisting != null && active() && state() == STATE_IDLE && assisting.gathersAssist(RuinAndroid.this);
        }

        @Override
        public boolean canContinueToUse() {
            return assisting != null && state() == STATE_ASSIST && assisting.gathersAssist(RuinAndroid.this);
        }

        @Override
        public void start() {
            getNavigation().stop();
            setState(STATE_ASSIST);
        }

        @Override
        public void stop() {
            assisting = null;
            if (state() == STATE_ASSIST) setState(STATE_IDLE);
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            Vec3 at = assisting.assistFocus();
            getNavigation().stop();
            getLookControl().setLookAt(at.x, at.y, at.z, 30, 60);
            float yaw = Mth.approachDegrees(yBodyRot, (float) (Mth.atan2(at.z - getZ(), at.x - getX()) * Mth.RAD_TO_DEG) - 90, 20);
            setYRot(yaw);
            yBodyRot = yaw;
        }
    }

    final boolean targetPolicy(LivingEntity target) {
        if (!canHit(target)) return false;
        if (!isGuard()) return true;
        if (ownedMode == MODE_FOLLOW && !escort) return false;
        Player owner = ownedMode == MODE_FOLLOW ? followOwner() : null;
        Vec3 center = owner != null ? owner.position() : home() == null ? null : Vec3.atBottomCenterOf(home().above());
        return center == null || target.distanceToSqr(center) < guardRange() * guardRange();
    }

    /** Test the android's complete body with its own collision context, including glass walls and slabs. */
    boolean safeFollowLanding(Vec3 at) {
        var box = getBoundingBox().move(at.subtract(position()));
        if (!level().hasChunksAt(BlockPos.containing(box.minX, box.minY - 1, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ)) || !level().getWorldBorder().isWithinBounds(box)
                || !level().noCollision(this, box)) return false;
        return level().getFluidState(BlockPos.containing(at)).is(net.minecraft.tags.FluidTags.WATER)
                || level().getBlockCollisions(this, box.move(0, -0.125, 0)).iterator().hasNext();
    }

    private boolean followTeleport(Player player) {
        Vec3 back = player.position().subtract(player.getLookAngle().multiply(1, 0, 1).normalize().scale(2));
        for (int dy : new int[]{0, 1, -1}) {
            for (int i = 0; i < 9; i++) {
                Vec3 at = i == 0 ? back.add(0, dy, 0) : player.position().add(
                        2 * Math.cos(i * Math.PI / 4), dy, 2 * Math.sin(i * Math.PI / 4));
                if (safeFollowLanding(at)) {
                    teleportTo(at.x, at.y, at.z);
                    getNavigation().stop();
                    return true;
                }
            }
        }
        return false;
    }

    private final class OwnedGuardGoal extends Goal {
        OwnedGuardGoal() { setFlags(EnumSet.of(Flag.MOVE)); }
        @Override public boolean canUse() { return isGuard() && active() && getTarget() == null && ownedMode != MODE_WANDER; }
        @Override public boolean requiresUpdateEveryTick() { return true; }

        @Override public void tick() {
            if (ownedMode == MODE_FOLLOW) {
                Player p = followOwner();
                if (p == null) return;
                double d = distanceTo(p);
                boolean swim = isInWater() || p.isInWater();
                if (d > 24 && (p.onGround() || p.isInWater()) && tickCount % 5 == 0 && followTeleport(p)) return;
                if (d > 4) {
                    if (getNavigation().isDone() || tickCount % (swim ? 5 : 10) == 0) {
                        getNavigation().moveTo(p, swim ? d > 8 ? 2.0 : 1.5 : d > 10 ? 1.2 : 1.0);
                    }
                } else getNavigation().stop();
            } else if (home() != null && level() instanceof ServerLevel level && validChargeDock(level, home())) {
                Vec3 dock = Vec3.atBottomCenterOf(home().above());
                Vec3 offset = dock.subtract(position()).multiply(1, 0, 1);
                if (Math.abs(offset.x) >= 0.5 || Math.abs(offset.z) >= 0.5 || Math.abs(getY() - dock.y) >= 0.125) {
                    if (tickCount % 10 == 0) getNavigation().moveTo(dock.x, dock.y, dock.z, 0.9);
                } else {
                    getNavigation().stop();
                    if (offset.length() > 0.05) setDeltaMovement(offset.x * 0.3, getDeltaMovement().y, offset.z * 0.3);
                }
            }
        }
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

    /** Hostile ruins charge at their actual loaded fabricator; owned powered stations are distinct. */
    protected boolean validChargeDock(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        var dock = level.getBlockEntity(pos);
        return isGuard() ? dock instanceof OwnedAndroidStation station && station.serves(this)
                : dock instanceof AndroidFabricatorBlockEntity fabricator && fabricator.kind() == kind();
    }

    @Override
    public void remove(RemovalReason reason) {
        if (reason.shouldDestroy()) {
            if (level() instanceof ServerLevel server) orphanConstructionCargo(server);
            clearConstructionBinding();
        }
        super.remove(reason);
        BlockPos pos = home();
        if (pos == null || !reason.shouldDestroy() || !(level() instanceof ServerLevel level) || !level.isLoaded(pos)) return;
        var dock = level.getBlockEntity(pos);
        if (!isGuard() && dock instanceof AndroidFabricatorBlockEntity fabricator) {
            fabricator.forget(getUUID(), reason == RemovalReason.KILLED);
        } else if (isGuard() && dock instanceof OwnedAndroidStation station && station.serves(this)) {
            station.forget(getUUID());
        }
    }

    /** 水面に浮かぶときの足の高さ（いる場所の水の、いちばん上の面から少し沈める。水の中でなければ今の高さ）。 */
    public double floatY() {
        BlockPos.MutableBlockPos p = blockPosition().mutable();
        if (!level().getFluidState(p).is(FluidTags.WATER)) {
            return getY();
        }
        while (p.getY() < level().getMaxBuildHeight() && level().getFluidState(p.above()).is(FluidTags.WATER)) {
            p.move(net.minecraft.core.Direction.UP);
        }
        return p.getY() + 0.1;
    }

    /** 上に水面があるか（真上へたどって、水が空気で終わるか。天井や、どこまでも水なら false）。 */
    public boolean hasWaterSurface() {
        BlockPos.MutableBlockPos p = blockPosition().mutable();
        for (int i = 0; i < 96 && p.getY() < level().getMaxBuildHeight(); i++) {
            p.move(net.minecraft.core.Direction.UP);
            if (!level().getFluidState(p).is(FluidTags.WATER)) {
                return !AndroidPathing.blocks(level(), p, this);         // 透過ガラスのふたは抜けられる
            }
        }
        return false;
    }

    /** 水面に浮かんだまま止まる（ゆっくり上下に揺れる）。 */
    void holdAtSurface() {
        double target = floatY() + 0.03 * Math.sin(tickCount * 0.08);
        double dy = Mth.clamp((target - getY()) * 0.2, -0.06, 0.06);
        Vec3 v = getDeltaMovement();
        setDeltaMovement(v.x * 0.5, dy, v.z * 0.5);
    }

    private java.util.List<PathRule> workRules = java.util.List.of(),
            patrolRules = java.util.List.of();
    /** 今の移動の行き先と、通る経由地点の決まり（なければ null）、もう通ったか、最後に {@link #moveVia} した時刻。 */
    private Vec3 viaGoal;
    private PathRule viaRule;
    private boolean viaPassed;
    private int viaTick;
    /** 今の移動で避ける進入禁止ゾーン（出発した所・行き先を含むゾーンは除いたもの）。 */
    private java.util.List<net.minecraft.world.level.levelgen.structure.BoundingBox> avoidZones = java.util.List.of();

    public void setWorkRules(java.util.List<PathRule> rules) {
        workRules = java.util.List.copyOf(rules);
    }

    public void setPatrolRules(java.util.List<PathRule> rules) {
        patrolRules = java.util.List.copyOf(rules);
    }

    public java.util.List<PathRule> workRules() {
        return workRules;
    }

    public java.util.List<PathRule> patrolRules() {
        return patrolRules;
    }

    /**
     * 経路の決まりに従って goal へ向かう（毎 tick 呼ぶ）。対象範囲の中と外を行き来する移動なら、まず経由地点へ寄り、
     * そのあいだ進入禁止ゾーンを避ける。repath なら経路を探し直す（経由地点を通ったときも探し直す）。経由地点を今通ったら true。
     */
    public boolean moveVia(Vec3 goal, double speed, java.util.List<PathRule> rules, boolean repath) {
        viaTick = tickCount;
        if (viaGoal == null || viaGoal.distanceToSqr(goal) > 1) {
            // 新しい移動: 対象範囲をまたぐ決まりのうち、経由地点が一番近いもの
            viaGoal = goal;
            viaPassed = false;
            viaRule = null;
            for (var r : rules) {
                if (r.crosses(position(), goal) && (viaRule == null || r.stand().distanceToSqr(position()) < viaRule.stand().distanceToSqr(position()))) {
                    viaRule = r;
                }
            }
            java.util.List<net.minecraft.world.level.levelgen.structure.BoundingBox> zones = new java.util.ArrayList<>();
            if (viaRule != null) {
                for (var z : viaRule.zones()) {
                    boolean exempt = PathRule.inside(z, getX(), getY(), getZ())
                            || PathRule.inside(z, goal.x, goal.y, goal.z);
                    if (!exempt) {
                        zones.add(z);
                    }
                }
            }
            avoidZones = java.util.List.copyOf(zones);
            repath = true;
        }
        boolean passed = false;
        Vec3 dest = goal;
        if (viaRule != null && !viaPassed) {
            Vec3 w = viaRule.stand();
            Vec3 d = w.subtract(position());
            if (d.horizontalDistance() < 1.5 && Math.abs(d.y) < 2) {
                viaPassed = true;                  // 経由地点を通った: 行き先へ
                passed = true;
                repath = true;
            } else {
                dest = w;
            }
        }
        if (repath || getNavigation().isDone()) {
            getNavigation().moveTo(dest.x, dest.y, dest.z, speed);
        }
        return passed;
    }

    /** 経路探しで、このブロックに入ってはいけないか（今の移動で避ける進入禁止ゾーンの中）。 */
    boolean forbidden(int x, int y, int z) {
        java.util.List<net.minecraft.world.level.levelgen.structure.BoundingBox> zones = avoidZones;
        if (zones == null) {
            return false;
        }
        for (int i = 0; i < zones.size(); i++) {
            if (PathRule.inside(zones.get(i), x + 0.5, y, z + 0.5)) {
                return true;
            }
        }
        return false;
    }

    /** 経路探しで、進入禁止ゾーンを通れないところとして扱う。 */
    @Override
    protected net.minecraft.world.entity.ai.navigation.PathNavigation createNavigation(Level level) {
        return new AndroidPathing.Ground(this, level) {
            @Override
            protected net.minecraft.world.level.pathfinder.PathFinder createPathFinder(int maxVisitedNodes) {
                this.nodeEvaluator = new net.minecraft.world.level.pathfinder.WalkNodeEvaluator() {
                    @Override
                    public net.minecraft.world.level.pathfinder.PathType getPathTypeOfMob(
                            net.minecraft.world.level.pathfinder.PathfindingContext context, int x, int y, int z, net.minecraft.world.entity.Mob mob) {
                        return avoidsPeer(x, y, z) || mob instanceof RuinAndroid a
                                && a.forbidden(x, y, z)
                                ? net.minecraft.world.level.pathfinder.PathType.BLOCKED
                                : super.getPathTypeOfMob(context, x, y, z, mob);
                    }
                };
                this.nodeEvaluator.setCanPassDoors(true);
                return new net.minecraft.world.level.pathfinder.PathFinder(this.nodeEvaluator, maxVisitedNodes);
            }
        };
    }


    @Override
    public void push(Entity other) {
        if (other instanceof RuinAndroid peer && isAlliedTo(peer) && peer.isAlliedTo(this)
                && getTarget() != peer && peer.getTarget() != this) {
            boolean moving = walking(), peerMoving = peer.walking();
            if (moving || peerMoving) {
                // 止まっている仲間を優先する。互いに歩いている場合も、同じ1体だけが道を譲る。
                RuinAndroid yielding = moving && (!peerMoving || getUUID().compareTo(peer.getUUID()) < 0) ? this : peer;
                if (yielding.getNavigation() instanceof AndroidPathing.Ground ground) {
                    ground.yieldTo(yielding == this ? peer : this);
                }
                // 迂回できない幅の通路でも、互いを押し戻さずにすれ違う。
                return;
            }
            // 工事の受け渡し口や昇降路は1マス。待機・昇降中の仲間を足場から押し出さない。
            if (constructionStation() != null && constructionStation().equals(peer.constructionStation())) return;
            if (pitOre.station != null && pitOre.station == peer.pitOre.station) return;
        }
        super.push(other);
    }

    private boolean walking() {
        // 持ち場に寄る最後の数歩は、経路を終えてから MoveControl で直接歩く。
        return !getNavigation().isDone() || getMoveControl().hasWanted() || zza != 0 || xxa != 0;
    }

    boolean flyable(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        return ZeroGravity.inZone(level(), x + 0.5, y, z + 0.5)
                || level().getFluidState(pos).is(FluidTags.WATER) || AndroidPathing.blocks(level(), pos.below(), this);
    }

    @Override public boolean isPushedByFluid() { return false; }
    @Override protected int decreaseAirSupply(int air) { return air; }

    @Override
    public void travel(Vec3 input) {
        if (isControlledByLocalInstance() && isInWater() && isNoGravity()) {
            moveRelative(0.06F, input);
            move(MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().scale(0.85F));
            calculateEntityAnimation(false);
            return;
        }
        super.travel(input);
    }

    /** Recompute the navigation mode even when the save already had NoGravity. */
    private void updateFlight() {
        double depth = getFluidHeight(FluidTags.WATER);
        if (swimming ? depth < 0.15 : depth > 0.6) {
            if (!swimming || ++dryTicks >= 6) {
                swimming = !swimming;
                dryTicks = 0;
            }
        } else dryTicks = 0;
        boolean zero = swimming || ZeroGravity.inZone(level(), getX(), getY(), getZ());
        if (isNoGravity() != zero) setNoGravity(zero);
        if (zero) resetFallDistance();
        if (zero == floating) return;
        floating = zero;
        getNavigation().stop();
        if (zero) {
            if (flightNavigation == null) {
                groundNavigation = navigation;
                groundMove = moveControl;
                flightNavigation = createFlightNavigation(level());
                flightMove = new FlyingMoveControl(this, 20, true);
            }
            navigation = flightNavigation;
            moveControl = flightMove;
            setDeltaMovement(getDeltaMovement().multiply(1, 0, 1));
        } else {
            navigation = groundNavigation;
            moveControl = groundMove;
        }
    }

    private net.minecraft.world.entity.ai.navigation.PathNavigation createFlightNavigation(Level level) {
        var nav = new net.minecraft.world.entity.ai.navigation.FlyingPathNavigation(this, level) {
            /**
             * 行き先まで、間にブロックがなければ、道の点（ブロックの格子に沿った階段のような道）をたどらずに、行き先へまっすぐ向かう
             * （点ごとに曲がって、左右にふらふら動かないように）。
             */
            @Override
            public void tick() {
                super.tick();
                net.minecraft.world.level.pathfinder.Path path = getPath();
                if (path == null || path.isDone()) {
                    return;
                }
                Vec3 end = Vec3.atBottomCenterOf(path.getEndNode().asBlockPos());
                if (mob.position().distanceToSqr(end) < 0.5 * 0.5) {
                    path.setNextNodeIndex(path.getNodeCount());   // 着いた（途中の点を飛ばしても、道を終わりにする）
                    return;
                }
                if (avoidZones.isEmpty() && clearTo(end)) {
                    mob.getMoveControl().setWantedPosition(end.x, end.y, end.z, speedModifier);
                }
            }

            /** 体の高さの下・中・上の3本の線が、どれもブロックに当たらずに行き先へ届くか。 */
            private boolean clearTo(Vec3 end) {
                float h = mob.getBbHeight();
                for (float k : new float[] {0.1F, 0.5F, 0.9F}) {
                    Vec3 from = mob.position().add(0, h * k, 0), to = end.add(0, h * k, 0);
                    if (level.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                            net.minecraft.world.level.ClipContext.Fluid.NONE, mob)).getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
                        return false;
                    }
                }
                return true;
            }

            @Override
            protected net.minecraft.world.level.pathfinder.PathFinder createPathFinder(int maxVisitedNodes) {
                this.nodeEvaluator = new net.minecraft.world.level.pathfinder.FlyNodeEvaluator() {
                    @Override
                    public net.minecraft.world.level.pathfinder.PathType getPathTypeOfMob(
                            net.minecraft.world.level.pathfinder.PathfindingContext context, int x, int y, int z, net.minecraft.world.entity.Mob mob) {
                        return forbidden(x, y, z) || !flyable(x, y, z)
                                ? net.minecraft.world.level.pathfinder.PathType.BLOCKED : super.getPathTypeOfMob(context, x, y, z, mob);
                    }
                };
                this.nodeEvaluator.setCanPassDoors(true);
                return new net.minecraft.world.level.pathfinder.PathFinder(this.nodeEvaluator, maxVisitedNodes);
            }
        };
        nav.setCanPassDoors(true);
        nav.setCanFloat(true);
        return nav;
    }

    private static boolean sunlit(ServerLevel level, BlockPos pos) {
        return level.isDay() && !level.isRaining() && level.canSeeSky(pos.above());
    }

    private final class PowerGoal extends Goal {
        private BlockPos landTarget;
        private boolean landGaveUp;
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
            if (state() == STATE_LOW_POWER || state() == STATE_RETREAT) {
                double range = state() == STATE_RETREAT ? 96 : DOCK_RANGE;
                if (state() == STATE_RETREAT && (dock == null || dock.distanceToSqr(position()) > range * range)) {
                    if (dock != null) retreatCooldown = 600; // RC1 waits 30 seconds after a distant return fails.
                    setState(charge() == 0 ? STATE_LOW_POWER : STATE_IDLE);
                    return;
                }
                if (dock == null || dock.distanceToSqr(position()) > range * range || stateTicks > (isGuard() ? 1200 : 400)) {
                    if (isInWater()) {
                        chargeFromWater(level);
                        return;
                    }
                    getNavigation().stop();
                    setState(sunlit(level, blockPosition()) ? STATE_SOLAR : STATE_RESTING);
                    playSound(FacilityEntities.ANDROID_CHARGE_START, 0.6F, 1.2F);
                } else if (dock != null && onDock(dock)) {
                    miningReturn.arrive();
                    getNavigation().stop();
                    setState(STATE_CHARGING);
                    playSound(FacilityEntities.ANDROID_CHARGE_START, 0.6F, 1.4F);
                } else if (dock != null && stateTicks % 10 == 1) {
                    // A recalled unit must reach the dock itself. The default path may end one block short.
                    int accuracy = isGuard() && state() == STATE_RETREAT ? 0 : 1;
                    getNavigation().moveTo(dock.x, dock.y, dock.z, accuracy, 0.75);
                }
                return;
            }
            // The scheduler can tick a finishing power goal once more after the guard goes idle.
            if (!usesPowerGoal(state())) return;
            getNavigation().stop();
            if (state() == STATE_CHARGING) {
                if (dock == null || !onDock(dock)) {
                    setState(charge() == 0 ? STATE_LOW_POWER : STATE_RETREAT);
                    return;
                }
                Vec3 center = dock.subtract(position()).multiply(1, 0, 1);
                if (center.length() > 0.04) setDeltaMovement(center.x * 0.3, getDeltaMovement().y, center.z * 0.3);
                else setPos(dock.x, getY(), dock.z);
            } else if (state() == STATE_SEABED_REST) {
                Vec3 v = getDeltaMovement();
                setDeltaMovement(v.x * 0.5, -0.05, v.z * 0.5);
            } else {
                if (isInWater()) holdAtSurface();
                if (stateTicks % 40 == 0) {
                    boolean sun = sunlit(level, blockPosition());
                    if (state() == STATE_SOLAR && !sun) setState(isInWater() ? STATE_FLOAT_REST : STATE_RESTING);
                    else if ((state() == STATE_RESTING || state() == STATE_FLOAT_REST) && sun) setState(STATE_SOLAR);
                }
            }
            int rate = state() == STATE_CHARGING ? RATE_DOCK : state() == STATE_SOLAR ? RATE_SOLAR : RATE_REST;
            boolean ownedDock = state() == STATE_CHARGING && isGuard();
            if (ownedDock && (charge() < maxCharge() || getHealth() < getMaxHealth())) {
                if (!(level.getBlockEntity(home) instanceof OwnedAndroidStation station) || !station.payForCharge(RuinAndroid.this)) {
                    rate = 0;
                } else if (stateTicks % 4 == 0 && getHealth() < getMaxHealth()) {
                    heal(1);
                }
            }
            setCharge(charge() + rate);
            if (stateTicks % 8 == 0 && rate > 0) sparks(level, position().add(0, state() == STATE_SOLAR ? 2.2 : 0.2, 0), 2, 0.3);
            if (charge() >= maxCharge() && (!ownedDock || getHealth() >= getMaxHealth())) {
                setState(state() == STATE_SOLAR ? STATE_SOLAR_FOLD : STATE_IDLE);
                playSound(FacilityEntities.ANDROID_CHARGED, 0.7F, 1.9F);
            }
        }

        /**
         * 水の中で充電切れ: 近くに陸があれば陸へ上がる（上がったら、ふつうにその場で充電する）。なければ水面で充電する。
         * 陸があっても、しばらく（{@link #LAND_GIVE_UP} tick）上がれなければ、あきらめて水面で充電する。
         */
        private void chargeFromWater(ServerLevel level) {
            if (!hasWaterSurface()) {
                // 上に水面がない（天井の下・水中の洞窟）: 浮き輪は出さず、底まで沈んで座って充電する
                getNavigation().stop();
                if (!onGround()) {
                    Vec3 v = getDeltaMovement();
                    setDeltaMovement(v.x * 0.5, -0.15, v.z * 0.5);
                    return;
                }
                setState(STATE_SEABED_REST);
                playSound(FacilityEntities.ANDROID_CHARGE_START, 0.6F, 1.0F);
                return;
            }
            if (stateTicks <= 1) {
                landGaveUp = false;
            }
            if (stateTicks > LAND_GIVE_UP || landGaveUp) {
                landTarget = null;                        // 陸へ行けない（道がない・遠回り）: 水面で充電する
            } else if (landTarget == null || stateTicks % 40 == 1) {
                landTarget = findLand(level);
                if (landTarget != null && !nearlyStraight(landTarget)) {
                    landTarget = null;                    // まっすぐに近い道で行けない陸は、目指さずにあきらめる
                    landGaveUp = true;
                }
            }
            if (landTarget != null) {
                if (stateTicks % 10 == 1) {
                    getNavigation().moveTo(landTarget.getX() + 0.5, landTarget.getY(), landTarget.getZ() + 0.5, 0.75);
                }
                return;
            }
            getNavigation().stop();
            if (getY() < floatY() - 0.15) {
                setDeltaMovement(getDeltaMovement().multiply(0.5, 0, 0.5).add(0, 0.12, 0));   // 水面へ浮かび上がる
                return;
            }
            setState(sunlit(level, blockPosition()) ? STATE_SOLAR : STATE_FLOAT_REST);
            playSound(FacilityEntities.ANDROID_CHARGE_START, 0.6F, 1.2F);
        }

        /** その陸へ、まっすぐに近い道で行けるか（道があり、着けて、道のりがまっすぐの距離の1.5倍＋2マスまで）。 */
        private boolean nearlyStraight(BlockPos target) {
            net.minecraft.world.level.pathfinder.Path path = getNavigation().createPath(target, 0);
            if (path == null || !path.canReach()) {
                return false;
            }
            double length = 0;
            for (int i = 1; i < path.getNodeCount(); i++) {
                length += Math.sqrt(path.getNode(i).distanceToSqr(path.getNode(i - 1)));
            }
            return length <= Math.sqrt(target.distToCenterSqr(position())) * 1.5 + 2;
        }

        /** 近くの陸の、立てる場所（水でなく、上の2マスが空いていて、足もとが固い）。一番近いもの（なければ null）。 */
        private BlockPos findLand(ServerLevel level) {
            int top = (int) Math.floor(floatY()) + 1;
            BlockPos best = null;
            double bestDist = Double.MAX_VALUE;
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int dx = -LAND_SEARCH; dx <= LAND_SEARCH; dx++) {
                for (int dz = -LAND_SEARCH; dz <= LAND_SEARCH; dz++) {
                    for (int y = top + 2; y >= top - 2; y--) {
                        p.set(getBlockX() + dx, y, getBlockZ() + dz);
                        if (standable(level, p)) {
                            double d = p.distToCenterSqr(position());
                            if (d < bestDist) {
                                bestDist = d;
                                best = p.immutable();
                            }
                            break;
                        }
                    }
                }
            }
            return best;
        }

        private boolean standable(ServerLevel level, BlockPos p) {
            BlockPos below = p.below();
            return level.getFluidState(p).isEmpty() && !AndroidPathing.blocks(level, p, RuinAndroid.this)
                    && !AndroidPathing.blocks(level, p.above(), RuinAndroid.this) && level.getFluidState(below).isEmpty()
                    && AndroidPathing.blocks(level, below, RuinAndroid.this);
        }

        private boolean onDock(Vec3 dock) {
            return Math.abs(getX() - dock.x) < 0.5 && Math.abs(getZ() - dock.z) < 0.5
                    && Math.abs(getY() - dock.y) < (floating ? 0.5 : 0.125);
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
        if (!level().isClientSide && isAlive()) {
            if (viaGoal != null && tickCount - viaTick > 40) {
                // 経路に従った移動が終わった（着いた・ほかの動きになった）: 進入禁止ゾーンを避けるのをやめる
                viaGoal = null;
                viaRule = null;
                avoidZones = java.util.List.of();
            }
            updateFlight();
        }
        super.aiStep();
        if (!(level() instanceof ServerLevel server) || !isAlive() || lifecycle.dismantling()) return;
        construction.reconcile(server);
        // A miner spends charge on extraction. Its ordinary top-up request must not stop the stall timer.
        if (miningReturn.due(this) && isGuard() && owner() != null && canReceiveOrders()
                && (active() || state() == STATE_RETREAT || state() == STATE_LOW_POWER) && ownedMode != MODE_FOLLOW
                && getTarget() == null && pitOre.station == null && constructionStation() == null
                && !hasConstructionCargo() && !work.hasOtherWork() && !isPassenger() && !isVehicle() && !isNoAi()) {
            miningReturn.tick(server, this);
        }
        if (isGuard()) {
            if (getTarget() != null && !targetPolicy(getTarget())) setTarget(null);
            BlockPos pos = home();
            if (!jammed() && retreatCooldown > 0) retreatCooldown--;
            if (pos != null) {
                boolean loaded = server.isLoaded(pos);
                if (loaded && !validChargeDock(server, pos)) loseOwnedHome();
                else if (retreatCooldown == 0 && active() && getHealth() < getMaxHealth() * retreatPercent / 100F) {
                    recallToOwnedStation();
                } else if (loaded && needsIdleService()) {
                    setState(STATE_RETREAT);
                }
            }
        }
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
        if (home == null || isGuard() && ownedMode == MODE_FOLLOW) clearRestriction();
        else restrictTo(home, isGuard() ? ownedMode == MODE_WANDER ? WANDER_RADIUS : 4 : HOME_RADIUS);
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
        construction.save(tag);
        if (isGuard()) {
            tag.putInt("mode", ownedMode);
            tag.putInt("retreat", retreatPercent);
            tag.putBoolean("escort", escort);
        }
        miningReturn.save(tag);
        work.save(tag, constructionStation() != null, registryAccess());
        if (originStage > 0) tag.putInt(ORIGIN_STAGE, originStage);
        if (!upgrades.isEmpty()) tag.put("upgrades", upgrades.copy());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        // Route cards belong to the issuer. Never retain a previous transient path on an in-place reload.
        viaGoal = null;
        viaRule = null;
        workRules = patrolRules = java.util.List.of();
        avoidZones = java.util.List.of();
        lifecycle.load(tag, level().dimension(), maxCharge());
        miningReturn.load(tag);
        work.load(tag, registryAccess());
        if (lifecycle.owner() != null && (work.enabled || work.hasConstructionCargo()) && !work.hasOtherWork()) construction.load(tag);
        else construction.release();
        ownedMode = supportedOwnedMode(tag.getInt("mode"));
        retreatPercent = tag.contains("retreat") ? Math.clamp(tag.getInt("retreat"), 0, 90) : 30;
        escort = !tag.contains("escort") || tag.getBoolean("escort");
        originStage = Math.clamp(tag.contains(ORIGIN_STAGE) ? tag.getInt(ORIGIN_STAGE)
                : tag.getCompound("NeoForgeData").getInt(ORIGIN_STAGE), 0, 5);
        upgrades = tag.getCompound("upgrades").copy();
        entityData.set(WEAPON_LEVEL, Math.max(0, Math.min(savedWeaponLimit(), upgrades.getInt("weapon"))));
        setState(lifecycle.charge() == 0 ? STATE_LOW_POWER : STATE_IDLE);

        if (lifecycle.factoryMade()) xpReward = 0;
        updateLifecycleData();
        applyHomeRestriction();
    }
}
