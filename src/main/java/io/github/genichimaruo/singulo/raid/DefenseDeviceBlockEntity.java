package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.energy.SinguloEnergyStorage;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.ruin.AndroidJam;
import java.util.Comparator;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 電力で動く守りの設備（0.25.0。対空レーザー塔は 0.26.0）。どれも防衛戦の外でも働く。
 * <ul>
 *   <li>粒子ビーム砲台（{@link #turret}）: {@link #TURRET_RANGE} ブロック以内で見えている一番近い敵（敵対モブ。護衛のアンドロイド・
 *       飼われた動物は除く）を、{@link #TURRET_INTERVAL} tick ごとに撃つ（{@link #TURRET_DAMAGE} ダメージ、1発 {@link #TURRET_FE} FE）。
 *       ほかの MOD の敵にも効く</li>
 *   <li>待ち伏せジャマー塔（{@link #jammer}）: {@link #JAMMER_INTERVAL} tick ごとに、{@link #JAMMER_RADIUS} ブロック以内の遺構の
 *       アンドロイドと警備ドローンを {@link #JAMMER_TICKS} tick 止める（1回 {@link #JAMMER_FE} FE。止める相手がいるときだけ使う）。
 *       指揮官には効きにくく、破砕型は何度か受けると振り切る</li>
 *   <li>対空レーザー塔（{@link #antiAir}、0.26.0）: {@link #AA_RANGE} ブロック以内で見えている、空の敵だけを
 *       {@link #AA_INTERVAL} tick ごとに撃つ（{@link #AA_DAMAGE} ダメージ、1発 {@link #AA_FE} FE）。遺構の警備ドローン
 *       （防衛戦の運び手・狩り手）を先に、次に飛ぶモブ（ファントム・ガスト・ヴェックス・ブレイズなど、浮いている敵）を狙う。
 *       地上の敵は撃たない（粒子ビーム砲台と役目を分ける）</li>
 * </ul>
 * 電力が1回分あるあいだ灯がつく。
 */
public class DefenseDeviceBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity implements io.github.genichimaruo.singulo.machine.MachineReport.Source {
    public static final int TURRET_CAPACITY = 200_000, TURRET_FE = 4_000, TURRET_INTERVAL = 20;
    public static final double TURRET_RANGE = 20;
    public static final float TURRET_DAMAGE = 10;
    public static final int JAMMER_CAPACITY = 400_000, JAMMER_FE = 30_000, JAMMER_INTERVAL = 160, JAMMER_TICKS = 60;
    public static final double JAMMER_RADIUS = 12;
    public static final int AA_CAPACITY = 200_000, AA_FE = 3_000, AA_INTERVAL = 10;
    public static final double AA_RANGE = 32;
    public static final float AA_DAMAGE = 12;
    /** 地面からこの高さより上にいる敵は、飛ぶモブでなくても空の敵とみなす（落ちている・運ばれている）。 */
    static final int AA_CLEARANCE = 3;
    static final int MAX_RECEIVE = 20_000;

    /** 設備の種類（保存しない。ブロックの種類で決まる）。 */
    public enum Kind {
        TURRET(TURRET_CAPACITY, TURRET_FE), JAMMER(JAMMER_CAPACITY, JAMMER_FE), ANTI_AIR(AA_CAPACITY, AA_FE);

        final int capacity, fe;

        Kind(int capacity, int fe) {
            this.capacity = capacity;
            this.fe = fe;
        }

        /** 防衛戦の間、割増なしに動かせる数。 */
        public int allowance(int stage) {
            return switch (this) {
                case TURRET -> RaidWaves.turretAllowance(stage);
                case JAMMER -> RaidWaves.jammerAllowance(stage);
                case ANTI_AIR -> RaidWaves.antiAirAllowance(stage);
            };
        }
    }

    private final Kind kind;
    private final SinguloEnergyStorage energy;
    private int cooldown;
    /**
     * 防衛戦の過密の割増（0.25.0）。防衛戦をしているビーコンの {@link LureBeaconBlockEntity#DEVICE_RANGE} 以内に、同じ種類で
     * 電力の入った設備が段階の数（{@link RaidWaves#turretAllowance}・{@link RaidWaves#jammerAllowance}）より多くあると、
     * その範囲の同じ種類の設備はすべて、1回の消費電力が {@link RaidWaves#crowding} 倍になる（どれが超えた分かは決めない）。
     * 1回分が蓄電を超えると撃てない。{@link #CROWD_CHECK} tick ごとに数え直す（保存しない）。
     */
    private int crowdCount, crowdAllowance;
    private double crowdFactor = 1;
    private long crowdCheckedAt = Long.MIN_VALUE;
    static final int CROWD_CHECK = 20;
    /** 読み込まれている設備（数えるため）。 */
    private static final java.util.Map<Level, java.util.Set<DefenseDeviceBlockEntity>> LOADED = new java.util.WeakHashMap<>();

    public DefenseDeviceBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, Kind kind) {
        super(type, pos, state);
        this.kind = kind;
        this.energy = new SinguloEnergyStorage(kind.capacity, MAX_RECEIVE, 0, this::setChanged);
    }

    public static DefenseDeviceBlockEntity turret(BlockPos pos, BlockState state) {
        return new DefenseDeviceBlockEntity(SinguloBlockEntities.BEAM_TURRET.get(), pos, state, Kind.TURRET);
    }

    public static DefenseDeviceBlockEntity jammer(BlockPos pos, BlockState state) {
        return new DefenseDeviceBlockEntity(SinguloBlockEntities.JAMMER_TOWER.get(), pos, state, Kind.JAMMER);
    }

    public static DefenseDeviceBlockEntity antiAir(BlockPos pos, BlockState state) {
        return new DefenseDeviceBlockEntity(SinguloBlockEntities.ANTI_AIR_LASER_TOWER.get(), pos, state, Kind.ANTI_AIR);
    }

    public Kind kind() {
        return kind;
    }

    public SinguloEnergyStorage energy() {
        return energy;
    }

    public boolean isJammer() {
        return kind == Kind.JAMMER;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide()) {
            LOADED.computeIfAbsent(level, l -> java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>())).add(this);
        }
    }

    @Override
    public void setRemoved() {
        if (level != null && !level.isClientSide()) {
            var set = LOADED.get(level);
            if (set != null) set.remove(this);
        }
        super.setRemoved();
    }

    private int baseCost() {
        return kind.fe;
    }

    /** 今の1回の消費電力（防衛戦の過密の割増を含む）。 */
    public int cost() {
        return (int) Math.min(Integer.MAX_VALUE, Math.round(baseCost() * crowdFactor));   // 1.2 倍などの端数の誤差で 1 FE 増えないよう四捨五入
    }

    public double crowdFactor() {
        return crowdFactor;
    }

    /** 過密を数え直す（防衛戦をしているビーコンがなければ割増なし）。 */
    public void updateCrowding(ServerLevel level) {
        crowdCheckedAt = level.getGameTime();
        var beacon = LureBeaconBlockEntity.defendingNear(level, worldPosition, LureBeaconBlockEntity.DEVICE_RANGE);
        if (beacon == null) {
            crowdCount = 0;
            crowdAllowance = 0;
            crowdFactor = 1;
            return;
        }
        BlockPos c = beacon.getBlockPos();
        double r = LureBeaconBlockEntity.DEVICE_RANGE;
        int n = 0;
        for (DefenseDeviceBlockEntity d : LOADED.getOrDefault(level, java.util.Set.of())) {
            if (d.isRemoved() || d.kind != kind || d.energy.getEnergyStored() < d.baseCost()) continue;
            double dx = d.worldPosition.getX() - c.getX(), dz = d.worldPosition.getZ() - c.getZ();
            if (dx * dx + dz * dz <= r * r) n++;
        }
        crowdCount = n;
        crowdAllowance = kind.allowance(beacon.stage());
        crowdFactor = RaidWaves.crowding(n - crowdAllowance);
    }

    /**
     * 工場モニター・Jade: 1回分の電力があれば稼働（待ち受け中）、なければ電力不足。防衛戦の過密の割増がかかっている間は注意にして、
     * 範囲の台数と倍率を出す。
     */
    @Override
    public io.github.genichimaruo.singulo.machine.MachineReport report() {
        boolean ready = energy.getEnergyStored() >= cost();
        boolean crowded = crowdFactor > 1;
        var state = !ready ? io.github.genichimaruo.singulo.machine.MachineReport.State.NO_POWER
                : crowded ? io.github.genichimaruo.singulo.machine.MachineReport.State.WARN
                : io.github.genichimaruo.singulo.machine.MachineReport.State.RUN;
        java.util.List<net.minecraft.network.chat.Component> details = crowded ? java.util.List.of(
                net.minecraft.network.chat.Component.translatable("gui.singulo.defense_device.crowded", crowdCount, crowdAllowance,
                        String.format(java.util.Locale.ROOT, "%.2f", crowdFactor))) : java.util.List.of();
        return new io.github.genichimaruo.singulo.machine.MachineReport(state, getBlockState().getBlock().getName(), details, 0, 0,
                energy.getEnergyStored(), energy.getMaxEnergyStored(), 0, 0, net.minecraft.world.item.ItemStack.EMPTY, 0,
                java.util.List.of(), 0);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, DefenseDeviceBlockEntity be) {
        be.tick((ServerLevel) level, state);
    }

    private void tick(ServerLevel level, BlockState state) {
        long now = level.getGameTime();
        if (crowdCheckedAt == Long.MIN_VALUE || now < crowdCheckedAt || now - crowdCheckedAt >= CROWD_CHECK) {
            updateCrowding(level);
        }
        int cost = cost();
        boolean ready = energy.getEnergyStored() >= cost;
        if (state.hasProperty(AbstractMachineBlock.LIT) && state.getValue(AbstractMachineBlock.LIT) != ready) {
            level.setBlock(worldPosition, state.setValue(AbstractMachineBlock.LIT, ready), 3);
        }
        if (cooldown > 0) {
            cooldown--;
            return;
        }
        if (!ready) {
            return;
        }
        switch (kind) {
            case JAMMER -> pulse(level);
            case ANTI_AIR -> fireAntiAir(level);
            default -> fire(level);
        }
    }

    /** 敵か（敵対モブ。護衛のアンドロイド・飼われた動物は除く）。 */
    public static boolean hostile(Mob m) {
        return m.isAlive() && m instanceof Enemy && !(m instanceof RuinAndroid a && a.isGuard())
                && !(m instanceof TamableAnimal t && t.isTame());
    }

    @Nullable
    private Mob aim(ServerLevel level) {
        Vec3 eye = Vec3.atCenterOf(worldPosition).add(0, 0.7, 0);
        return level.getEntitiesOfClass(Mob.class, new AABB(worldPosition).inflate(TURRET_RANGE),
                        m -> hostile(m) && m.distanceToSqr(eye) <= TURRET_RANGE * TURRET_RANGE && visible(level, eye, m))
                .stream().min(Comparator.comparingDouble(m -> m.distanceToSqr(eye))).orElse(null);
    }

    private boolean visible(ServerLevel level, Vec3 eye, Mob m) {
        Vec3 to = m.getEyePosition();
        var hit = level.clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, m));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(worldPosition);
    }

    private void fire(ServerLevel level) {
        Mob target = aim(level);
        if (target == null) {
            cooldown = 5;
            return;
        }
        int spent = cost();
        energy.consume(spent);
        noteSpend(level, spent);
        cooldown = TURRET_INTERVAL;
        Vec3 eye = Vec3.atCenterOf(worldPosition).add(0, 0.7, 0);
        Vec3 to = target.position().add(0, target.getBbHeight() * 0.5, 0);
        Vec3 step = to.subtract(eye);
        double len = step.length();
        step = step.normalize();
        for (double t = 0.6; t < len; t += 0.4) {
            Vec3 p = eye.add(step.scale(t));
            level.sendParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
        level.sendParticles(net.minecraft.core.particles.ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFFF), to.x, to.y, to.z, 1, 0, 0, 0, 0);
        level.playSound(null, worldPosition, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.7F, 2.0F);
        RECENT_HITS.put(target, new Hit(worldPosition, level.getGameTime()));
        target.hurt(level.damageSources().magic(), TURRET_DAMAGE);
    }

    /**
     * 空の敵か: 遺構の警備ドローン、飛ぶモブ（ファントム・ガストなど）、ヴェックス・ブレイズ、重力を受けない敵、
     * 足元の {@link #AA_CLEARANCE} ブロックが空いている敵（落ちている・運ばれている）。読み込まれていない場所は調べない。
     */
    public static boolean airborne(Level level, Mob m) {
        if (m instanceof io.github.genichimaruo.singulo.ruin.SecurityDrone || m.getMoveControl() instanceof net.minecraft.world.entity.ai.control.FlyingMoveControl
                // Ghasts and phantoms have their own movement controls in 26.1.2, not FlyingMoveControl.
                || m.getType() == net.minecraft.world.entity.EntityType.GHAST
                || m.getType() == net.minecraft.world.entity.EntityType.PHANTOM
                || m instanceof net.minecraft.world.entity.monster.Vex || m instanceof net.minecraft.world.entity.monster.Blaze
                || m.isNoGravity()) {
            return true;
        }
        if (m.isPassenger()) {
            return m.getVehicle() instanceof Mob v && airborne(level, v);   // 運ばれている: 運び手が空にいるか
        }
        if (m.onGround() || m.isInWater()) {
            return false;
        }
        BlockPos feet = m.blockPosition();
        for (int dy = 1; dy <= AA_CLEARANCE; dy++) {
            BlockPos below = feet.below(dy);
            if (!level.isLoaded(below) || !level.getBlockState(below).getCollisionShape(level, below).isEmpty()) return false;
        }
        return true;
    }

    /** 対空の狙い: 見えている空の敵のうち、遺構の警備ドローンを先に、同じ組では近い順。 */
    @Nullable
    private Mob aimAntiAir(ServerLevel level) {
        Vec3 eye = Vec3.atCenterOf(worldPosition).add(0, 0.8, 0);
        return level.getEntitiesOfClass(Mob.class, new AABB(worldPosition).inflate(AA_RANGE),
                        m -> hostile(m) && m.distanceToSqr(eye) <= AA_RANGE * AA_RANGE && airborne(level, m) && visible(level, eye, m))
                .stream().min(Comparator.<Mob>comparingInt(m -> m instanceof io.github.genichimaruo.singulo.ruin.SecurityDrone ? 0 : 1)
                        .thenComparingDouble(m -> m.distanceToSqr(eye))).orElse(null);
    }

    private void fireAntiAir(ServerLevel level) {
        Mob target = aimAntiAir(level);
        if (target == null) {
            cooldown = 5;
            return;
        }
        int spent = cost();
        energy.consume(spent);
        noteSpend(level, spent);
        cooldown = AA_INTERVAL;
        Vec3 eye = Vec3.atCenterOf(worldPosition).add(0, 0.8, 0);
        Vec3 to = target.position().add(0, target.getBbHeight() * 0.5, 0);
        Vec3 step = to.subtract(eye);
        double len = step.length();
        step = step.normalize();
        var red = new net.minecraft.core.particles.DustParticleOptions(0xFF4033, 0.9F);
        for (double t = 0.6; t < len; t += 0.5) {
            Vec3 p = eye.add(step.scale(t));
            level.sendParticles(red, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
        level.sendParticles(net.minecraft.core.particles.ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFFFFF), to.x, to.y, to.z, 1, 0, 0, 0, 0);
        io.github.genichimaruo.singulo.registry.SinguloSounds.playAt(level, worldPosition, "anti_air.fire", 1.0F,
                0.95F + level.getRandom().nextFloat() * 0.1F);
        RECENT_HITS.put(target, new Hit(worldPosition, level.getGameTime()));
        target.hurt(level.damageSources().magic(), AA_DAMAGE);
    }

    /** 守りの設備が最後に撃った相手と時刻（防衛記録の撃破を、撃った設備に数えるため。0.26.0）。 */
    private record Hit(BlockPos device, long time) {}
    private static final java.util.Map<net.minecraft.world.entity.Entity, Hit> RECENT_HITS = new java.util.WeakHashMap<>();
    /** 撃ってからこの tick 以内に倒れたら、その設備の撃破に数える。 */
    static final int HIT_CREDIT_TICKS = 60;

    /** 少し前に e を撃った守りの設備の位置（なければ null）。 */
    @Nullable
    public static BlockPos lastHitBy(net.minecraft.world.entity.Entity e, long now) {
        Hit hit = RECENT_HITS.get(e);
        return hit != null && now - hit.time <= HIT_CREDIT_TICKS ? hit.device : null;
    }

    public static void clearHits() {
        RECENT_HITS.clear();
    }

    private void noteSpend(ServerLevel level, int fe) {
        var beacon = LureBeaconBlockEntity.defendingNear(level, worldPosition, LureBeaconBlockEntity.DEVICE_RANGE);
        if (beacon != null) beacon.noteSpend(level.getGameTime(), fe);
    }

    private void pulse(ServerLevel level) {
        Vec3 c = Vec3.atCenterOf(worldPosition);
        boolean any = !level.getEntitiesOfClass(Mob.class, new AABB(worldPosition).inflate(JAMMER_RADIUS),
                m -> (m instanceof RuinAndroid a && !a.isGuard() && !a.jammed() || m instanceof io.github.genichimaruo.singulo.ruin.SecurityDrone d && !d.jammed())
                        && m.isAlive() && m.distanceToSqr(c) <= JAMMER_RADIUS * JAMMER_RADIUS).isEmpty();
        if (!any) {
            cooldown = 10;
            return;
        }
        int spent = cost();
        energy.consume(spent);
        noteSpend(level, spent);
        cooldown = JAMMER_INTERVAL;
        AndroidJam.jamFor(level, c, JAMMER_RADIUS, JAMMER_TICKS);
        level.playSound(null, worldPosition, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.BLOCKS, 0.6F, 1.8F);
        for (int i = 0; i < 48; i++) {
            double a = i * Math.PI * 2 / 48;
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x + Math.cos(a) * JAMMER_RADIUS, c.y, c.z + Math.sin(a) * JAMMER_RADIUS, 1, 0, 0.2, 0, 0);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("energy", energy.getEnergyStored());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        energy.setEnergy(tag.getIntOr("energy", 0));
    }
}
