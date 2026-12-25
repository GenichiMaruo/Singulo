package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 防衛戦の部隊が、行く手の守りを壊して進む（0.25.0）。ビーコンへ近づけなくなったら、ビーコンの方向にある壊せるブロックを探して壊す。
 * <ul>
 *   <li>ふつうの部隊もプレイヤーが採掘できる障害物を壊す。硬いほど時間がかかる。</li>
 *   <li>破砕型: 大槌を振りかぶって（{@link #WINDUP} tick。倒す隙）叩く。硬い物ほど多く叩く。妨害を何度も受けると、
 *       予告（{@link RaidBreach#SHRUG_WARN} tick の光と音）のあとで、妨害を受けずに一撃で振り切る</li>
 *   <li>降りる場所はいつも外の降下帯。囲いの内側には降りない</li>
 * </ul>
 */
public class RaidBreachGoal extends Goal {
    /** 進めていないとみなす長さ（tick。ふつう・破砕型）。 */
    static final int STUCK = 60, BREAKER_STUCK = 25;
    /** 破砕型の振りかぶり（tick）。 */
    public static final int WINDUP = 30;
    /** 近づいたとみなす距離の縮み（ブロック）。 */
    static final double PROGRESS = 1.0;
    /** 遠回りとみなす道のりの長さ: まっすぐの距離 × RATIO + SLACK より長い。 */
    public static final double DETOUR_RATIO = 1.6, DETOUR_SLACK = 12;

    private final RuinAndroid android;
    @Nullable
    private BlockPos target;
    private int timer, need, needHits;
    private LureBeaconBlockEntity owner;
    private LureBeaconBlockEntity.WallWork work;
    private boolean shrugging;
    private int lastCrack;
    private double best = Double.MAX_VALUE;
    private long bestAt;
    /** 壊せないと分かったブロック（しばらく選ばない）。 */
    private final Set<BlockPos> skip = new HashSet<>();
    private long skipClearAt;
    /** 今の壊し方が「道がない・遠回り」のときのものか。 */
    private boolean noRoute;

    public RaidBreachGoal(RuinAndroid android) {
        this.android = android;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!android.raider() || android.isGuard() || !android.active()
                || !(android.level() instanceof ServerLevel level) || android.tickCount % 5 != 0) {
            return false;
        }
        LureBeaconBlockEntity beacon = LureBeaconBlockEntity.beaconOf(level, android, true);
        if (beacon == null) {
            return false;
        }
        long now = level.getGameTime();
        Vec3 c = Vec3.atCenterOf(beacon.getBlockPos());
        double dx = c.x - android.getX(), dz = c.z - android.getZ();
        double dist = Math.sqrt(dx * dx + dz * dz);
        if (now >= skipClearAt) {
            skip.clear();
            skipClearAt = now + 40;
        }
        // Close combat otherwise keeps a guard behind android-only glass targeted indefinitely.
        var enemy = android.getTarget();
        if (enemy != null) {
            target = firstObstacle(level, beacon, enemy.getEyePosition());
            if (target != null) return true;
            if (!android.raidBreaker()) return false;
        }
        if (android.raidTactic(RaidWaves.ROLE_TUNNELER) && tunnelRange(android, beacon.getBlockPos())) {
            noRoute = true;
            BlockPos next = tunnelStep(android, beacon.getBlockPos());
            int rise = next.getY() - android.getBlockY();
            for (BlockPos p : new BlockPos[]{rise > 0 ? android.blockPosition().above(2) : next.above(), next, next.above()}) {
                if (ok(level, beacon, p)) {
                    target = p;
                    return true;
                }
            }
        }
        Path path = android.getNavigation().getPath();
        boolean unreachable = path != null && !path.canReach() && path.isDone();
        boolean near = RaidAssaultGoal.near(android, beacon.getBlockPos());
        int rise = beacon.getBlockPos().getY() - android.getBlockY();
        if (android.raidBuilder() && (rise > 1 || RaidBridgeGoal.flanking(android, beacon.getBlockPos()))) {
            // 真下から登ってきて床につかえたら、頭の上を壊して上がる
            BlockPos lid = android.blockPosition().above(2);
            if (rise > 2 && Math.max(Math.abs(dx), Math.abs(dz)) < 1.5 && android.onGround() && ok(level, beacon, lid)) {
                target = lid;
                return true;
            }
            return false;                              // 架橋係は、上のビーコンへは足場を架けて登る
        }
        if (near || android.horizontalCollision) {
            target = firstObstacle(level, beacon, c);
            if (target != null) return true;
        }
        // A breaker can defend itself in the open, but a wall in reach takes precedence over retaliation.
        if (android.raidBreaker() && android.getTarget() != null && !near) {
            noRoute = false;
            target = pick(level, beacon, c);
            if (target != null) return true;
        }
        boolean detour = !near && longDetour(path, android.position(), dist);
        // ビーコンに届いている・近づけている・叩いたばかりなら、進めている（ひどい遠回りの道を進んでいるときは別）
        if (!detour && (near || dist < best - PROGRESS || now - android.raidProgressAt() < 20)) {
            best = dist;
            bestAt = now;
            return false;
        }
        int stuck = android.raidBreaker() ? BREAKER_STUCK : STUCK;
        if (now - bestAt < stuck && !unreachable && !detour) {
            return false;
        }
        // 行き止まりや遠回りでは、同じ高さのビーコンに向かって直接掘る。
        noRoute = (unreachable || detour || now - bestAt >= stuck * 2) && (android.raidBreaker() || Math.abs(rise) <= 1);
        target = pick(level, beacon, c);
        if (target == null) {
            bestAt = now;                              // 進めず、壊せる物もない: しばらくしてまた探す
            return false;
        }
        return true;
    }

    /**
     * 道のりが、まっすぐの距離に比べてひどく遠回りか。道がビーコンのそばへ向かっていないとき（途中までの道）は数えない
     * （そのときは、道がつながらないことで分かる）。
     */
    static boolean longDetour(@Nullable Path path, Vec3 from, double straight) {
        if (path == null || path.isDone() || !path.canReach()) {
            return false;
        }
        double len = 0;
        double x = from.x, y = from.y, z = from.z;
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            var n = path.getNode(i);
            double nx = n.x + 0.5, ny = n.y, nz = n.z + 0.5;
            len += Math.sqrt((nx - x) * (nx - x) + (ny - y) * (ny - y) + (nz - z) * (nz - z));
            x = nx;
            y = ny;
            z = nz;
        }
        return len > straight * DETOUR_RATIO + DETOUR_SLACK;
    }

    /** ビーコンへ向かう先の、壊せるブロック（足もと・胸・頭の高さ。破砕型はもう1段上まで）。視線の先も見る。 */
    @Nullable
    private BlockPos pick(ServerLevel level, LureBeaconBlockEntity beacon, Vec3 c) {
        Vec3 from = android.position();
        Vec3 dir = new Vec3(c.x - from.x, 0, c.z - from.z);
        if (dir.lengthSqr() < 1e-4) return null;
        dir = dir.normalize();
        // 道のりの次の点の方向も見る（曲がり角の扉など）。道がない・遠回りなら、まっすぐビーコンへ
        Path path = android.getNavigation().getPath();
        Vec3[] dirs = path != null && !path.isDone() && !noRoute ? new Vec3[]{dir, step(path, from)} : new Vec3[]{dir};
        int height = android.raidBreaker() ? 3 : 2;
        for (Vec3 d : dirs) {
            if (d == null) continue;
            for (double reach : new double[]{0.9, 1.6}) {
                BlockPos column = BlockPos.containing(from.x + d.x * reach, from.y + 0.2, from.z + d.z * reach);
                for (int up = 0; up < height; up++) {
                    BlockPos p = column.above(up);
                    if (ok(level, beacon, p)) return p;
                }
            }
        }
        // 目の高さからビーコンへの線上（4ブロックまで）
        return firstObstacle(level, beacon, c);
    }

    @Nullable
    private BlockPos firstObstacle(ServerLevel level, LureBeaconBlockEntity beacon, Vec3 destination) {
        Vec3 eye = android.getEyePosition();
        Vec3 delta = destination.subtract(eye);
        Vec3 end = delta.lengthSqr() <= 16 ? destination : eye.add(delta.normalize().scale(4));
        if (!RaidBreach.rayLoaded(level, eye, end)) return null;
        var hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, android));
        return hit.getType() == HitResult.Type.BLOCK && android.distanceToSqr(Vec3.atCenterOf(hit.getBlockPos())) < 16
                && ok(level, beacon, hit.getBlockPos()) ? hit.getBlockPos() : null;
    }

    @Nullable
    private static Vec3 step(Path path, Vec3 from) {
        var node = path.getNextNode();
        Vec3 d = new Vec3(node.x + 0.5 - from.x, 0, node.z + 0.5 - from.z);
        return d.lengthSqr() < 1e-4 ? null : d.normalize();
    }

    private boolean ok(ServerLevel level, LureBeaconBlockEntity beacon, BlockPos p) {
        if (skip.contains(p)) return false;
        if (!LoadedChunks.at(level, p) || !RaidBreach.obstructs(level, p, android)) return false;
        if (RaidBreach.mayBreak(level, android, beacon, p)) return true;
        skip.add(p.immutable());
        return false;
    }

    @Override
    public void start() {
        android.getNavigation().stop();
        timer = 0;
        lastCrack = -1;
        android.raidMining(true);
        shrugging = false;
        if (android.level() instanceof ServerLevel level && target != null) {
            owner = LureBeaconBlockEntity.beaconOf(level, android, true);
            if (owner == null || !LoadedChunks.at(level, target)) return;
            work = owner.beginWall(target, level.getBlockState(target));
            need = RaidBreach.breakTicks(level, target);
            needHits = RaidBreach.breakerHits(level, target);
        }
    }

    @Override
    public boolean canContinueToUse() {
        return target != null && android.raider() && android.active()
                && android.distanceToSqr(Vec3.atCenterOf(target)) < 16
                && LoadedChunks.at(android.level(), target) && !android.level().getBlockState(target).isAir();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void stop() {
        if (target != null) {
            android.level().destroyBlockProgress(android.getId(), target, -1);
        }
        releaseWall();
        android.raidMining(false);
        target = null;
        best = Double.MAX_VALUE;
        bestAt = android.level().getGameTime();
    }

    private void releaseWall() {
        if (work != null) {
            owner.leaveWall(target, work);
            work = null;
            owner = null;
        }
    }

    static boolean tunnelRange(RuinAndroid a, BlockPos beacon) {
        BlockPos p = a.blockPosition();
        int distance = Math.max(Math.abs(beacon.getX()-p.getX()), Math.abs(beacon.getZ()-p.getZ()));
        return distance > 0 && distance <= 12 && Math.abs(p.getY()-beacon.getY()) <= 3;
    }

    static BlockPos tunnelStep(RuinAndroid a, BlockPos beacon) {
        BlockPos p = a.blockPosition();
        int dx = beacon.getX() - p.getX(), dz = beacon.getZ() - p.getZ();
        int distance = Math.max(Math.abs(dx), Math.abs(dz));
        int desired = beacon.getY() - (distance > 4 ? 2 : 0);
        return p.offset(Math.abs(dx) >= Math.abs(dz) ? Integer.signum(dx) : 0,
                Integer.compare(desired, p.getY()), Math.abs(dz) > Math.abs(dx) ? Integer.signum(dz) : 0);
    }

    @Override
    public void tick() {
        if (!(android.level() instanceof ServerLevel level) || target == null) {
            return;
        }
        LureBeaconBlockEntity beacon = LureBeaconBlockEntity.beaconOf(level, android, true);
        if (beacon == null || work == null || !LoadedChunks.at(level, target) || work.state != level.getBlockState(target)) {
            stop();
            return;
        }
        Vec3 at = Vec3.atCenterOf(target);
        android.getLookControl().setLookAt(at.x, at.y, at.z);
        android.getNavigation().stop();
        work.lastWorked = level.getGameTime();
        timer++;
        if (android.raidBreaker()) {
            tickBreaker(level, beacon, at);
            return;
        }
        if (timer % 8 == 0) {
            android.swing(InteractionHand.MAIN_HAND);
            var st = level.getBlockState(target);
            level.playSound(null, target, st.getSoundType(level, target, android).getHitSound(), SoundSource.HOSTILE, 0.8F, 0.8F);
        }
        contribute(level, beacon, 1);
    }

    /** 破砕型: 振りかぶって叩く。振り切りの構えなら、予告のあと一撃で壊す。 */
    private void tickBreaker(ServerLevel level, LureBeaconBlockEntity beacon, Vec3 at) {
        if (android.raidShrugging() && !shrugging) {
            shrugging = true;
            timer = 0;
            level.playSound(null, android.blockPosition(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 1.5F, 1.4F);
        }
        int windup = shrugging ? Math.min(RaidBreach.SHRUG_WARN, need / 2) : Math.min(WINDUP, Math.max(1, need / (2 * needHits)));
        if (timer == 1) {
            level.playSound(null, android.blockPosition(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(), SoundSource.HOSTILE, 1.2F, 0.6F);
        }
        if (timer % 4 == 0) {
            // 振りかぶっている: 頭の上に光（倒す隙）。振り切りの予告は赤い火花
            level.sendParticles(shrugging ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.CRIT,
                    android.getX(), android.getY() + android.getBbHeight() + 0.3, android.getZ(), shrugging ? 6 : 3, 0.3, 0.2, 0.3, 0.05);
        }
        if (timer < windup) {
            return;
        }
        timer = 0;
        android.swing(InteractionHand.MAIN_HAND);
        level.playSound(null, target, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 1.2F, 0.6F);
        level.playSound(null, target, SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.8F, 0.5F);
        level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 0, 0, 0, 0);

        if (shrugging) {
            shrugging = false;
            android.endRaidShrug();
            contribute(level, beacon, need);
            return;
        }
        contribute(level, beacon, (need + needHits - 1) / needHits);
    }

    private void contribute(ServerLevel level, LureBeaconBlockEntity beacon, int amount) {
        work.progress += amount;
        int crack = Math.min(9, work.progress * 10 / need);
        if (lastCrack != crack) {
            level.destroyBlockProgress(android.getId(), target, crack);
            lastCrack = crack;
        }
        if (work.progress >= need) {
            finishBreak(level, beacon);
        }
    }

    private void finishBreak(ServerLevel level, LureBeaconBlockEntity beacon) {
        BlockPos p = target;
        level.destroyBlockProgress(android.getId(), p, -1);
        if (RaidBreach.breakAndCarry(level, android, beacon, p)) {
            best = Double.MAX_VALUE;
        } else {
            skip.add(p.immutable());
        }
        releaseWall();
        target = null;
        timer = 0;
        bestAt = level.getGameTime();
    }

    /** テスト用: 進めていないことにする（すぐ壊し始められる）。 */
    public void forceStuckForTest() {
        bestAt = -1_000_000;
        best = 0;
    }
}
