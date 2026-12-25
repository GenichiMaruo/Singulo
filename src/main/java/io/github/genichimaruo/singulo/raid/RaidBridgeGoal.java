package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.EnumSet;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/**
 * 防衛戦の架橋係（0.25.0）。ビーコンへの道が足場のなさ（谷・堀・崖・空中・溶岩）で切れているとき、ビーコンの方向へ
 * ホログラムの足場（{@link RaidHologramBlock}）を1つずつ置いて渡る。
 * <ul>
 *   <li>前が谷なら、足もとの高さのまま前に床を置く（橋）</li>
 *   <li>前が液体なら、1段上がって液体の上に橋を架ける</li>
 *   <li>ビーコンが高い所にあれば、前に段を置いて登る（階段）。前が崖なら、崖の高さぶん下がってから階段を架ける
 *       （ほかの部隊も上れる）。下がれなければ、跳んで足もとに足場を置いて真上へ登る。ビーコンの真下に来たときも同じ</li>
 *   <li>ビーコンより高いか同じ所で、前が壁なら何もしない（壊すのは {@link RaidBreachGoal}）</li>
 * </ul>
 * 足場は {@link #PLACE_TICKS} tick の投影のあとに置き、その上へ進む。足場は防衛戦が終わると消える。
 */
public class RaidBridgeGoal extends Goal {
    /** 進めていないとみなす長さ（tick）。 */
    static final int STUCK = 40;
    /** 足場を1つ投影する長さと、乗り移るのを待つ長さ（tick）。 */
    public static final int PLACE_TICKS = 10, STEP_TICKS = 30;

    private final RuinAndroid android;
    private double best = Double.MAX_VALUE;
    private long bestAt;
    @Nullable
    private Plan plan;
    private int timer;
    private boolean placed;

    /** 崖の前で、階段を架けるために下がる長さの上限（ブロック）。 */
    static final int MAX_RAMP = 12;

    /** 高さ y が、ビーコンへ足で登れないほど低いか（{@link #MAX_RAMP} ブロックを超えて下）。 */
    public static boolean tooLow(BlockPos beacon, double y) {
        return beacon.getY() - y > MAX_RAMP;
    }

    /** 置く場所と、置いたあとに立つ場所。pillar なら、跳んで足もと（from）に置く。place が null なら、置かずに stand へ歩く（下がる）。 */
    record Plan(BlockPos place, BlockPos stand, BlockPos from, boolean pillar) {
        Plan(BlockPos place, BlockPos stand, BlockPos from) {
            this(place, stand, from, false);
        }
    }

    public RaidBridgeGoal(RuinAndroid android) {
        this.android = android;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        if (!android.raider() || !android.raidBuilder() || android.isGuard() || !android.active() || android.getTarget() != null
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
        if (flanking(android, beacon.getBlockPos())) {
            plan = plan(level, beacon, android.blockPosition());
            if (plan != null) return true;
        }
        if (RaidAssaultGoal.near(android, beacon.getBlockPos()) || dist < best - RaidBreachGoal.PROGRESS || now - android.raidProgressAt() < 20) {
            best = dist;
            bestAt = now;
            return false;
        }
        Path path = android.getNavigation().getPath();
        boolean unreachable = path != null && !path.canReach() && path.isDone();
        if (now - bestAt < STUCK && !unreachable) {
            return false;
        }
        plan = plan(level, beacon, android.blockPosition());
        if (plan == null) {
            bestAt = now;                              // 足場で渡れる所ではない: しばらくしてまた見る
            return false;
        }
        return true;
    }

    /** from に立っているとき、次に置く足場。置く所がなければ null。 */
    @Nullable
    Plan plan(ServerLevel level, LureBeaconBlockEntity beacon, BlockPos from) {
        if (!android.onGround() || !LoadedChunks.at(level, from)) {
            return null;
        }
        BlockPos b = beacon.getBlockPos();
        int dx = b.getX() - from.getX(), dz = b.getZ() - from.getZ();
        if (dx == 0 && dz == 0) {
            return b.getY() > from.getY() ? rise(level, from) : null;
        }
        // 離れている方の軸を先に（交互に選ばれて、斜めにも進む）
        Direction ax = dx > 0 ? Direction.EAST : Direction.WEST, az = dz > 0 ? Direction.SOUTH : Direction.NORTH;
        Direction[] dirs = Math.abs(dx) >= Math.abs(dz)
                ? (dz == 0 ? new Direction[]{ax} : new Direction[]{ax, az})
                : (dx == 0 ? new Direction[]{az} : new Direction[]{az, ax});
        int targetY = b.getY() + (flanking(android, b) ? 3 : 0);
        boolean up = targetY > from.getY();
        Direction wall = null;
        for (Direction d : dirs) {
            BlockPos ahead = from.relative(d);
            if (!LoadedChunks.at(level, ahead)) continue; // 未読込の先を壁や谷と見なさない
            if (!open(level, ahead) || !open(level, ahead.above())) {
                if (wall == null) wall = d;            // 壁: ビーコンが上なら登り、そうでなければ壊すのは別の役
                continue;
            }
            BlockPos floor = ahead.below();
            boolean ground = !open(level, floor);
            boolean liquid = !level.getFluidState(floor).isEmpty();
            boolean headroom = open(level, from.above(2)) && open(level, ahead.above(2));
            if ((up || liquid && !ground) && level.getBlockState(ahead).isAir() && headroom) {
                return new Plan(ahead, ahead.above(), from);   // 段を置いて登る（液体の上は1段上に橋を架ける）
            }
            if (!ground && !liquid && level.getBlockState(floor).isAir()) {
                return new Plan(floor, ahead, from);           // 谷: 前に床を置く
            }
        }
        if (up && wall != null) {
            BlockPos back = rampStart(level, from, wall, targetY - from.getY());
            if (back != null) {
                return new Plan(null, back, from);            // 崖: 高さぶん下がって、そこから階段を架ける
            }
            if (pillar(level, from)) {
                return new Plan(from, from.above(), from, true);   // 下がれない: 跳んで足もとに置き、真上へ
            }
        }
        return null;
    }

    /** ビーコンの真下: 足もとに足場を積んで登る。草などで置けなければ、置ける隣のマスへ移ってから登る。 */
    @Nullable
    private Plan rise(ServerLevel level, BlockPos from) {
        if (pillar(level, from)) return new Plan(from, from.above(), from, true);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos side = from.relative(d);
            if (LoadedChunks.at(level, side) && open(level, side) && open(level, side.above()) && !open(level, side.below()) && pillar(level, side)) {
                return new Plan(null, side, from);
            }
        }
        return null;
    }

    private boolean pillar(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).isAir() && open(level, p.above(2));
    }

    /** 崖（toward の向き）の前から、高さ height の階段を架け始める場所（平らで通れる地面が続くとき）。なければ null。 */
    @Nullable
    private BlockPos rampStart(ServerLevel level, BlockPos from, Direction toward, int height) {
        if (height < 1 || height > MAX_RAMP) {
            return null;
        }
        BlockPos p = from;
        for (int i = 0; i < height; i++) {
            p = p.relative(toward.getOpposite());
            if (!LoadedChunks.at(level, p) || !open(level, p) || !open(level, p.above()) || !open(level, p.above(2))
                    || open(level, p.below())) {
                return null;
            }
        }
        return p;
    }

    static boolean flanking(RuinAndroid a, BlockPos beacon) {
        int distance = Math.max(Math.abs(a.getBlockX() - beacon.getX()), Math.abs(a.getBlockZ() - beacon.getZ()));
        return a.raidTactic(RaidWaves.ROLE_CLIMBER) && distance >= 4 && distance <= 12;
    }

    /** 体が通れる（当たり判定がない）か。 */
    private boolean open(ServerLevel level, BlockPos p) {
        return !RaidBreach.obstructs(level, p, android);
    }

    @Override
    public void start() {
        android.getNavigation().stop();
        timer = 0;
        placed = false;
    }

    @Override
    public boolean canContinueToUse() {
        return plan != null && android.raider() && android.active() && android.getTarget() == null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void stop() {
        plan = null;
        best = Double.MAX_VALUE;
        bestAt = android.level().getGameTime();
    }

    @Override
    public void tick() {
        if (!(android.level() instanceof ServerLevel level) || plan == null) {
            return;
        }
        LureBeaconBlockEntity beacon = LureBeaconBlockEntity.beaconOf(level, android, true);
        if (beacon == null || !LoadedChunks.at(level, plan.stand()) || !LoadedChunks.at(level, plan.from())) {
            plan = null;
            return;
        }
        android.getNavigation().stop();
        timer++;
        if (!placed && plan.place() == null) {
            placed = true;                             // 下がるだけ
            timer = 0;
        }
        if (!placed) {
            // 足もとのまん中に寄って、足場を投影する
            Vec3 mid = Vec3.atBottomCenterOf(plan.from());
            android.getMoveControl().setWantedPosition(mid.x, mid.y, mid.z, 0.6);
            Vec3 at = Vec3.atCenterOf(plan.place());
            android.getLookControl().setLookAt(at.x, at.y, at.z);
            if (timer % 3 == 0) {
                beam(level, at);
            }
            if (timer < PLACE_TICKS) {
                return;
            }
            var there = level.getBlockState(plan.place());
            if (there.getBlock() instanceof RaidHologramBlock) {
                placed = true;                         // 仲間が先に置いた: そのまま乗る
                timer = 0;
                return;
            }
            if (!there.isAir()) {
                plan = null;                           // 先に何か置かれた: 見直す
                return;
            }
            if (plan.pillar()) {
                // 跳んで、足が足場の高さを越えたら足もとに置く
                if (android.onGround() && timer % 10 == 0) {
                    android.getJumpControl().jump();
                }
                if (android.getY() < plan.from().getY() + 1.02) {
                    if (timer > PLACE_TICKS + 40) plan = null;
                    return;
                }
            }
            if (!beacon.placeHologram(level, android, plan.place())) {
                if (timer > PLACE_TICKS + 40) plan = null;   // 置けない（体が重なっている・保護・数の上限）
                return;
            }
            android.swing(InteractionHand.MAIN_HAND);
            placed = true;
            timer = 0;
            return;
        }
        // 置いた足場へ乗り移る
        Vec3 to = Vec3.atBottomCenterOf(plan.stand());
        android.getMoveControl().setWantedPosition(to.x, to.y, to.z, 0.8);
        android.getLookControl().setLookAt(to.x, to.y + 1, to.z);
        double hx = to.x - android.getX(), hz = to.z - android.getZ();
        boolean arrived = hx * hx + hz * hz < 0.09 && Math.abs(android.getY() - to.y) < 0.6 && android.onGround();
        if (arrived) {
            android.noteRaidProgress();
            Plan next = plan(level, beacon, plan.stand());
            plan = next;                               // 渡り終えた（地面がある・壁）なら終わり、ビーコンへの歩きに戻る
            placed = false;
            timer = 0;
        } else if (timer > STEP_TICKS + 15 * Math.sqrt(hx * hx + hz * hz) && timer > STEP_TICKS * 2 || timer > 400) {
            plan = null;                               // 乗り移れなかった: 見直す
        }
    }

    /** 手から足場への光の線。 */
    private void beam(ServerLevel level, Vec3 at) {
        Vec3 from = android.position().add(0, android.getBbHeight() * 0.6, 0);
        Vec3 step = at.subtract(from);
        double len = step.length();
        step = step.normalize();
        for (double t = 0.3; t < len; t += 0.35) {
            Vec3 p = from.add(step.scale(t));
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
        level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 2, 0.3, 0.3, 0.3, 0.0);
    }
}
