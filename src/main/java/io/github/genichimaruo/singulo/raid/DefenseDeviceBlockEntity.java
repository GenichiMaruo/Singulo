package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.energy.SinguloEnergyStorage;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.ruin.AndroidJam;
import io.github.genichimaruo.singulo.world.LoadedChunks;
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
 * <p>0.27.0: 砲台と対空レーザー塔は砲を回して敵へ向ける（{@link #turn}。1 tick に回せる角度に上限がある）。サーバーが砲の向きを
 * 回し、向きが敵に合ってから（{@link #AIM_TOLERANCE} 度以内）撃つ。クライアントは同じ決まりで砲を回して描く（狙う敵と、狙いを
 * 変えたときのサーバーの向きを送る）。撃つたびにブロックの出来事（{@link #EVENT_FIRE}）を送り、描画がビームと着弾の光を出す。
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
    /** 1 tick に回せる角度（度）、敵がいないときに見回す速さ、撃てるとみなす向きのずれ。 */
    public static final float TURRET_TURN = 20, AA_TURN = 36, IDLE_SWEEP = 0.7F, AIM_TOLERANCE = 6;
    /** 砲の上下の軸の高さ（ブロックの底から。モデルの軸と同じ）。 */
    public static final float TURRET_PIVOT_Y = 9.5F / 16, AA_PIVOT_Y = 8F / 16;
    /** 撃った（ブロックの出来事。値は撃った敵のエンティティの番号）。 */
    public static final int EVENT_FIRE = 1;
    /** ジャマー塔が妨害の波を出した（ブロックの出来事。描画が衝撃波を出し、放射腕を速く回す）。 */
    public static final int EVENT_PULSE = 2;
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
    /** 狙っている敵のエンティティの番号（-1 = いない）。クライアントへ送る。保存しない。 */
    private int targetId = -1;
    /** クライアント: 最後に撃った時刻と当たった所（ワールドの座標）。描画が使う。 */
    private long clientShotAt = Long.MIN_VALUE;
    @Nullable
    private Vec3 clientShotTo;
    /** 砲の向き（度。[0] = 左右、[1] = 上下。NaN はまだ決めていない）。サーバーはこれで撃てるかを決め、保存しない。 */
    private final float[] aim = {Float.NaN, 0};
    /** サーバー: 追っている敵。 */
    @Nullable
    private Mob tracked;
    /** クライアント: 描く砲の向きと、最後に回した時刻。 */
    public final float[] clientAim = {Float.NaN, 0};
    public double clientTurnedAt;
    /** クライアント: ジャマー塔が最後に波を出した時刻（{@link Long#MIN_VALUE} = まだ）と、放射腕の回った角度（度）と、最後に回した時刻。 */
    public long clientPulseAt = Long.MIN_VALUE;
    public float clientSpin;
    public double clientSpunAt = Double.NaN;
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
        this.energy = new SinguloEnergyStorage(this, kind.capacity, MAX_RECEIVE, 0);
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
        AbstractMachineBlock.updateLit(this, ready, 3);
        if (kind != Kind.JAMMER) {
            if (!ready || tracked != null && !stillValid(level, tracked)) {
                setTarget(null);                     // 電力がない・敵を見失った: 狙いを外す
            }
            turn(aim, kind, worldPosition, state, tracked == null ? null : aimPoint(tracked), ready, 1);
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

    /** 狙う敵を変える（変わったらクライアントへ送る）。 */
    private void setTarget(@Nullable Mob target) {
        tracked = target;
        int id = target == null ? -1 : target.getId();
        if (id != targetId && level != null) {
            targetId = id;
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
    }

    // ------------------------------------------------------------------ 砲の向き（サーバーとクライアントで同じ決まり）

    /** 狙う所（敵の胴の中ほど）。 */
    public static Vec3 aimPoint(net.minecraft.world.entity.Entity e) {
        return e.position().add(0, e.getBbHeight() * 0.5, 0);
    }

    public static float turnSpeed(Kind kind) {
        return kind == Kind.ANTI_AIR ? AA_TURN : TURRET_TURN;
    }

    /** 上下の向きの範囲（砲台 -20〜45 度、塔 15〜90 度）。 */
    public static float clampPitch(Kind kind, float pitch) {
        return kind == Kind.ANTI_AIR ? net.minecraft.util.Mth.clamp(pitch, 15, 90) : net.minecraft.util.Mth.clamp(pitch, -20, 45);
    }

    /** 休みの上下の向き（lit = 電力があって見回している）。 */
    public static float restPitch(Kind kind, boolean lit) {
        return kind == Kind.ANTI_AIR ? (lit ? 55 : 25) : (lit ? 0 : -10);
    }

    /** point へ砲を向ける向き（[0] = 左右、[1] = 上下。上下は範囲に収める）。左右は北（-Z）を 0 に、y で回す角度。 */
    public static float[] anglesTo(Kind kind, BlockPos pos, Vec3 point) {
        double dx = point.x - (pos.getX() + 0.5), dz = point.z - (pos.getZ() + 0.5);
        double dy = point.y - (pos.getY() + (kind == Kind.ANTI_AIR ? AA_PIVOT_Y : TURRET_PIVOT_Y));
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, -dz));
        float pitch = (float) Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        return new float[] {yaw, clampPitch(kind, pitch)};
    }

    /**
     * 砲を dt tick 分回す。point（狙う所）があればその方へ、なければ電力があるうちはゆっくり見回し、電力がなければ砲を下げる。
     * a が決まっていなければ、ブロックの向きを正面にする。
     */
    public static void turn(float[] a, Kind kind, BlockPos pos, BlockState state, @Nullable Vec3 point, boolean lit, float dt) {
        if (Float.isNaN(a[0])) {
            var facing = state.hasProperty(AbstractMachineBlock.FACING) ? state.getValue(AbstractMachineBlock.FACING)
                    : net.minecraft.core.Direction.NORTH;
            a[0] = 180 - facing.toYRot();
            a[1] = restPitch(kind, true);
        }
        float speed = turnSpeed(kind) * dt;
        float wantYaw, wantPitch;
        if (point != null && lit) {
            float[] want = anglesTo(kind, pos, point);
            wantYaw = want[0];
            wantPitch = want[1];
        } else if (lit) {
            wantYaw = a[0] + IDLE_SWEEP * dt;
            wantPitch = restPitch(kind, true);
        } else {
            wantYaw = a[0];
            wantPitch = restPitch(kind, false);
            speed *= 0.25F;
        }
        a[0] = net.minecraft.util.Mth.wrapDegrees(net.minecraft.util.Mth.approachDegrees(a[0], wantYaw, speed));
        a[1] = net.minecraft.util.Mth.approach(a[1], wantPitch, speed * 0.7F);
    }

    /** 砲が point に向いているか（{@link #AIM_TOLERANCE} 度以内）。 */
    private boolean aimedAt(Vec3 point) {
        float[] want = anglesTo(kind, worldPosition, point);
        return !Float.isNaN(aim[0]) && Math.abs(net.minecraft.util.Mth.degreesDifference(aim[0], want[0])) <= AIM_TOLERANCE
                && Math.abs(aim[1] - want[1]) <= AIM_TOLERANCE;
    }

    /** 追っている敵をまだ撃てるか（生きていて、射程の中で見えている。塔は空の敵だけ）。 */
    private boolean stillValid(ServerLevel level, Mob m) {
        Vec3 eye = Vec3.atCenterOf(worldPosition).add(0, kind == Kind.ANTI_AIR ? 0.8 : 0.7, 0);
        double range = kind == Kind.ANTI_AIR ? AA_RANGE : TURRET_RANGE;
        return !m.isRemoved() && hostile(m) && m.level() == level && m.distanceToSqr(eye) <= range * range
                && (kind != Kind.ANTI_AIR || airborne(level, m)) && visible(level, eye, m);
    }

    /** 敵を追い（新しい敵なら狙う敵を送る）、砲が向いていれば true。向いていなければ、次の tick にまた確かめる。 */
    private boolean track(Mob target) {
        setTarget(target);
        return aimedAt(aimPoint(target));
    }

    /** 撃ったことを、近くのクライアントへ知らせる（ビームと着弾の光）。 */
    private void announceShot(ServerLevel level, Mob target) {
        level.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_FIRE, target.getId());
    }

    /** クライアント: 狙っている敵のエンティティの番号（-1 = いない）。 */
    public int clientTarget() {
        return targetId;
    }

    /** クライアント: 最後に撃った時刻（{@link Long#MIN_VALUE} = まだ）。 */
    public long clientShotAt() {
        return clientShotAt;
    }

    /** クライアント: 最後に撃った弾が当たった所（ワールドの座標）。 */
    @Nullable
    public Vec3 clientShotTo() {
        return clientShotTo;
    }

    @Override
    public boolean triggerEvent(int id, int param) {
        if (id == EVENT_PULSE) {
            if (level != null && level.isClientSide()) clientPulseAt = level.getGameTime();
            return true;
        }
        if (id != EVENT_FIRE) {
            return super.triggerEvent(id, param);
        }
        if (level != null && level.isClientSide()) {
            targetId = param;
            clientShotAt = level.getGameTime();
            var e = level.getEntity(param);
            clientShotTo = e == null ? null : aimPoint(e);
            if (clientShotTo != null) {
                float[] want = anglesTo(kind, worldPosition, clientShotTo);   // 撃った向きに合わせる（サーバーと数度ずれていても）
                clientAim[0] = want[0];
                clientAim[1] = want[1];
            }
        }
        return true;
    }

    private void fire(ServerLevel level) {
        Mob target = tracked != null ? tracked : aim(level);
        if (target == null) {
            cooldown = 5;
            return;
        }
        if (!track(target)) {
            return;
        }
        int spent = cost();
        energy.consume(spent);
        noteSpend(level, spent);
        cooldown = TURRET_INTERVAL;
        Vec3 to = target.position().add(0, target.getBbHeight() * 0.5, 0);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, to.x, to.y, to.z, 8, 0.15, 0.15, 0.15, 0.25);
        announceShot(level, target);
        level.playSound(null, worldPosition, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.7F, 2.0F);
        RECENT_HITS.put(target, new Hit(worldPosition, level.getGameTime(), getBlockState().getBlock()));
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
        var chunk = LoadedChunks.get(level, feet.getX() >> 4, feet.getZ() >> 4);
        if (chunk == null) return false;
        var below = feet.mutable();
        for (int dy = 1; dy <= AA_CLEARANCE; dy++) {
            below.setY(feet.getY() - dy);
            if (level.isOutsideBuildHeight(below) || !chunk.getBlockState(below).getCollisionShape(level, below).isEmpty()) return false;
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
        Mob target = tracked != null ? tracked : aimAntiAir(level);
        if (target == null) {
            cooldown = 5;
            return;
        }
        if (!track(target)) {
            return;
        }
        int spent = cost();
        energy.consume(spent);
        noteSpend(level, spent);
        cooldown = AA_INTERVAL;
        Vec3 to = target.position().add(0, target.getBbHeight() * 0.5, 0);
        var red = new net.minecraft.core.particles.DustParticleOptions(0xFF5933, 0.7F);
        level.sendParticles(red, to.x, to.y, to.z, 6, 0.2, 0.2, 0.2, 0.05);
        announceShot(level, target);
        io.github.genichimaruo.singulo.registry.SinguloSounds.playAt(level, worldPosition, "anti_air.fire", 1.0F,
                0.95F + level.getRandom().nextFloat() * 0.1F);
        RECENT_HITS.put(target, new Hit(worldPosition, level.getGameTime(), getBlockState().getBlock()));
        target.hurt(level.damageSources().magic(), AA_DAMAGE);
    }

    /** 守りの設備が最後に撃った相手と時刻（防衛記録の撃破を、撃った設備に数えるため。0.26.0）。 */
    record Hit(BlockPos device, long time, net.minecraft.world.level.block.Block block) {}
    private static final java.util.Map<net.minecraft.world.entity.Entity, Hit> RECENT_HITS = new java.util.WeakHashMap<>();
    /** 撃ってからこの tick 以内に倒れたら、その設備の撃破に数える。 */
    static final int HIT_CREDIT_TICKS = 60;

    /** 少し前に e を撃った守りの設備の位置（なければ null）。 */
    @Nullable
    public static BlockPos lastHitBy(net.minecraft.world.entity.Entity e, long now) {
        Hit hit = recentHit(e, now);
        return hit == null ? null : hit.device;
    }

    /** 着弾後に設備が外されたりチャンクを離れたりしても、撃った設備として記録する。 */
    @Nullable
    static Hit recentHit(net.minecraft.world.entity.Entity e, long now) {
        Hit hit = RECENT_HITS.get(e);
        return hit != null && now >= hit.time && now - hit.time <= HIT_CREDIT_TICKS ? hit : null;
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
        level.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_PULSE, 0);   // 衝撃波は描画が出す（DefenseDeviceRenderer）
        for (int i = 0; i < 16; i++) {                                                 // 波の届く縁に、少しだけ火花
            double a = i * Math.PI * 2 / 16;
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
        if (tag.contains("energy")) {
            energy.setEnergy(tag.getIntOr("energy", 0));
        }
        if (tag.contains("target")) {
            targetId = tag.getIntOr("target", -1);          // クライアント（狙う敵と、そのときの砲の向き）
            if (tag.contains("yaw")) {
                clientAim[0] = tag.getFloatOr("yaw", 0);
                clientAim[1] = tag.getFloatOr("pitch", 0);
            }
        }
    }

    /** クライアントへは、狙っている敵と砲の向きだけを送る。 */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("target", targetId);
        if (!Float.isNaN(aim[0])) {
            tag.putFloat("yaw", aim[0]);
            tag.putFloat("pitch", aim[1]);
        }
        return tag;
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }
}
