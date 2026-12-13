package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.construction.ConstructionPlan;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Action;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Instruction;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToDoubleFunction;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.construction.RecordedPlacement;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** 各護衛の施工判断。設計図と手荷物から毎回選び直し、行き詰まった経路はその機体だけが避ける。 */
final class AndroidBuilder {
    private ConstructionPlan plan;
    private int layer;
    private List<BlockPos> parts = List.of();
    private final Map<BlockPos, Long> avoidUntil = new HashMap<>();
    private long nextSearch;
    private int lastRevision;
    private int missedWalks;
    private Instruction walking;
    private BlockPos lastTarget;
    private Vec3 lastPosition;
    private long moved;

    void reset() {
        plan = null;
        parts = List.of();
        avoidUntil.clear();
        walking = null;
        lastTarget = null;
        nextSearch = 0;
        missedWalks = 0;
    }

    void avoid(RuinAndroid worker, Instruction step) {
        long now = worker.level().getGameTime();
        avoidUntil.put(step.target(), now + 20);
        if (!worker.blockPosition().equals(step.stand())) avoidUntil.put(step.stand(), now + 40);
        walking = null;
        nextSearch = 0;
    }

    void unreachable(ConstructionStationBlockEntity station, RuinAndroid worker, Instruction step) {
        avoid(worker, step);
        station.unreachable(worker, step);
        if (++missedWalks >= 2) {
            station.offerCargo(worker);
            missedWalks = 0;
        }
    }

    void reached(Instruction step, boolean placed) {
        missedWalks = 0;
        if (placed) lastTarget = step.target();
    }

    @Nullable
    Instruction next(ConstructionStationBlockEntity station, RuinAndroid worker) {
        var step = station.instruction(worker);
        var design = station.blueprint(worker);
        if (design == null || step != null && step.action() != Action.WAIT && step.action() != Action.PLACE) {
            walking = null;
            nextSearch = 0;
            return step;
        }
        if (design != plan || layer != station.layer()) {
            reset();
            plan = design;
            layer = station.layer();
            parts = plan.parts(layer);
        }
        long now = worker.level().getGameTime();
        if (step != null && step.action() == Action.PLACE) {
            if (!step.equals(walking) || worker.distanceToSqr(lastPosition) >= 0.25 || worker.floating()) {
                walking = step;
                lastPosition = worker.position();
                moved = now;
            }
            if (now - moved < 40 || worker.distanceToSqr(step.stand().getX() + 0.5,
                    ConstructionPlan.standHeight(worker.level(), step.stand()), step.stand().getZ() + 0.5) < 0.03 * 0.03) return step;
            unreachable(station, worker, step);
            step = null;
        }
        if (now < nextSearch && lastRevision == station.workRevision()) return step;
        lastRevision = station.workRevision();
        nextSearch = 0;
        walking = null;
        avoidUntil.values().removeIf(until -> until <= now);
        if (!station.clearingTargets().isEmpty()) {
            var job = chooseClearance(station, worker);
            if (job != null && station.claimClearance(worker, job)) return job;
            nextSearch = now + 4;
            return step;
        }
        var held = new HashMap<Block, Integer>();
        for (var stack : worker.constructionCargo()) {
            var material = RecordedPlacement.block(stack);
            if (material != null) held.merge(material, stack.getCount(), Integer::sum);
        }
        if (!held.isEmpty()) {
            var choice = choose(station, worker, held);
            if (choice != null && station.claim(worker, choice)) return choice;
            station.requestSupply(worker);
        }
        nextSearch = now + 4;
        return step;
    }

    /** 張り終わった作業階だけを担当する。天井を掘る場合も、同じ列の上側を必ず先に取る。 */
    @Nullable
    private Instruction chooseClearance(ConstructionStationBlockEntity station, RuinAndroid worker) {
        var level = worker.level();
        var jobs = station.placements();
        var busy = new HashSet<BlockPos>();
        for (var job : jobs) {
            busy.add(job.target());
            busy.add(job.stand());
        }
        var entrance = station.entranceTarget();
        if (entrance != null) {
            if (busy.contains(entrance) || station.deferred(entrance) || avoidUntil.containsKey(entrance)) return null;
            // 昇降路は手前から入り、開いた1列を上がりながら頭上を掘る。
            int base = station.shaft().getY();
            if (entrance.getY() >= base + 2 && level.isEmptyBlock(entrance.below())
                    && level.isEmptyBlock(entrance.below(2)) && !avoidUntil.containsKey(entrance.below(2))
                    && !worker.forbidden(entrance.getX(), entrance.getY() - 2, entrance.getZ())) {
                return new Instruction(Action.CLEAR, entrance.below(2), entrance);
            }
        }
        Instruction best = null;
        double nearest = Double.MAX_VALUE;
        var columns = new HashSet<Long>();
        var shaft = station.shaft();
        int feet = entrance == null ? station.clearanceFeet() : Math.max(shaft.getY(), entrance.getY() - 1);
        // 地上から上段に向かうときは待機台からの直線距離より、昇降口から先の移動を短くする。
        var from = worker.blockPosition();
        if (entrance == null && feet > shaft.getY() && !plan.onFloor(from.atY(shaft.getY()), 0)) from = shaft.atY(feet);
        for (var target : entrance == null ? station.clearingTargets() : List.of(entrance)) {
            if (target.getY() < feet || best != null && target.getY() < best.target().getY()) break;
            if (!columns.add(BlockPos.asLong(target.getX(), 0, target.getZ()))) continue;
            if (busy.contains(target) || station.deferred(target) || avoidUntil.containsKey(target)) continue;
            // 二乗距離に小さな差だけ付ける。担当外でも近場を手伝えるようにし、入口の順番は変えない。
            int zone = entrance == null && station.inZone(worker.getUUID(), target) ? -8 : 0;
            for (var side : CLEAR_FACES) {
                var stand = side == Direction.UP ? target.above() : target.relative(side).atY(feet);
                // 入口を開く前はまだ昇降路を使えない。地上から歩いて届く側だけを予約する。
                boolean ground = entrance != null && entrance.getY() < shaft.getY() + 2;
                if (ground && (side == Direction.UP || !ConstructionPlan.entranceStand(level, stand))) continue;
                // 外周の地山を掘る場合も手すりの外を作業位置にしない。塞がれた入口は地上から開ける。
                if ((entrance == null || stand.getY() > shaft.getY()) && !plan.onFloor(stand, stand.getY() - shaft.getY())
                        && !stand.atY(shaft.getY()).equals(shaft)) continue;
                // なるべく足場や地山の上から横へ掘り、壁に囲まれた部分には上から入る。
                double distance = stand.distSqr(from) + zone + (side == Direction.UP ? 4 : 0);
                if (distance >= nearest || busy.contains(stand) || avoidUntil.containsKey(stand)
                        || !level.isLoaded(stand) || !level.isEmptyBlock(stand) || !level.isEmptyBlock(stand.above())
                        || worker.forbidden(stand.getX(), stand.getY(), stand.getZ())) continue;
                if (entrance == null && !stand.equals(worker.blockPosition())) {
                    // ほかの護衛が向かっている列に集中せず、同じ位置から続けて掘れるなら移動しない。
                    for (var job : jobs) {
                        int gap = Math.abs(job.stand().getX() - stand.getX()) + Math.abs(job.stand().getZ() - stand.getZ());
                        if (gap < 3) distance += (3 - gap) * 4;
                    }
                    if (distance >= nearest) continue;
                }
                if (ground && !worker.blockPosition().equals(stand)) {
                    var path = worker.getNavigation().createPath(stand, 0);
                    if (path == null || !path.canReach()) continue;
                }
                best = new Instruction(Action.CLEAR, stand, target);
                nearest = distance;
            }
        }
        return best;
    }

    private static final List<Direction> CLEAR_FACES = List.of(Direction.NORTH, Direction.SOUTH,
            Direction.EAST, Direction.WEST, Direction.UP);

    private record Choice(BlockPos stand, BlockPos target, int priority, int score, List<BlockPos> options) {}

    /** 直前の続き、残った区間の端、途中の順。担当内で進めなくなったら同じ順で応援に回る。 */
    private int trackPriority(ConstructionStationBlockEntity station, RuinAndroid worker, BlockPos target,
                              boolean own, boolean adjacent) {
        int priority = own ? 0 : 3;
        if (adjacent) return priority;
        int open = 0;
        for (var side : Direction.Plane.HORIZONTAL) {
            var next = target.relative(side);
            if (plan.part(next) == null || own && !station.inZone(worker.getUUID(), next)) continue;
            if (worker.level().isEmptyBlock(next) && ++open == 2) return priority + 2;
        }
        return priority + 1;
    }

    /** 交代や再読込で担当が変わっても、自分の残工事に必要な手荷物を他の区域で使い切らない。 */
    private Map<Block, Integer> spareCargo(ConstructionStationBlockEntity station, RuinAndroid worker,
                                           Map<Block, Integer> held) {
        var spare = new HashMap<>(held);
        for (var pos : parts) {
            if (!station.inZone(worker.getUUID(), pos) || !plan.available(worker.level(), pos)) continue;
            var block = plan.material(worker.level(), pos);
            spare.computeIfPresent(block, (key, n) -> n - RecordedPlacement.cost(plan.part(pos)));
        }
        spare.values().removeIf(n -> n <= 0);
        station.reserveLater(worker.getUUID(), spare);
        return spare;
    }

    /** 担当内で進められる限りそこで作業する。余剰分だけは他の区域でも使える。 */
    @Nullable
    private Instruction choose(ConstructionStationBlockEntity station, RuinAndroid worker, Map<Block, Integer> held) {
        var level = worker.level();
        var id = worker.getUUID();
        var landing = station.landing();
        var here = worker.blockPosition().atY(landing.getY());
        var front = plan.back.getOpposite();
        var right = plan.back.getClockWise();
        boolean track = plan.kind == Blueprints.Kind.PARTICLE_ACCELERATOR;
        var columns = new HashSet<Integer>();
        var occupied = new HashSet<BlockPos>();
        var stands = new HashSet<BlockPos>();
        for (var job : station.placements()) {
            occupied.add(job.target());
            stands.add(job.stand());
        }
        var heights = new HashMap<BlockPos, Double>();
        ToDoubleFunction<BlockPos> height = p -> heights.computeIfAbsent(p, spot -> {
            if (occupied.contains(spot)) return Double.NaN;
            double y = ConstructionPlan.standHeight(level, spot);
            if (!Double.isFinite(y) || worker.forbidden(spot.getX(), (int) Math.floor(y), spot.getZ())) return Double.NaN;
            return AndroidPathing.blocks(level, level.isEmptyBlock(spot) ? spot.below() : spot, worker) ? y : Double.NaN;
        });
        if (held.containsKey(Blocks.WATER)) {
            var fill = fillFromShore(worker, station, here, landing, height, occupied, stands);
            if (fill != null) return fill;
        }
        // 平面では補給時に見積もった巡回順を各機が独立にたどる。普通の1手のために
        // 全マス×全立ち位置の候補を作らない。通れなければ下の探索で別の位置から施工する。
        BlockPos preferredTarget = null;
        sweep: for (var stop : station.route(id)) {
            var stand = stop.stand();
            for (var target : stop.targets()) {
                if (!level.isEmptyBlock(target) || occupied.contains(target) || stands.contains(target)
                        || avoidUntil.containsKey(target) || station.deferred(target)) continue;
                var state = plan.dryPart(target);
                if (state.is(Blocks.WATER) || RecordedPlacement.paired(state)
                        || held.getOrDefault(RecordedPlacement.material(state), 0) < RecordedPlacement.cost(state)
                        || !RecordedPlacement.supported(level, target, state)
                        || !here.equals(target) && !level.isUnobstructed(state, target, CollisionContext.empty())) continue;
                // 境界で隣の担当が先に足元や斜めの通り道を埋めたら、同じ設置先の別の立ち位置を探す。
                preferredTarget = target;
                if (!plan.onFloor(stand, layer) || avoidUntil.containsKey(stand) || stands.contains(stand)
                        || !plan.inReach(level, stand, target) || !Double.isFinite(height.applyAsDouble(stand))) break sweep;
                var preferred = new Choice(stand, target, 0, 0, List.of(stand));
                var step = accessible(station, worker, landing, height, occupied, stands, List.of(preferred));
                if (step != null) return step;
                break sweep;
            }
        }
        var choices = new ArrayList<Choice>();
        Map<Block, Integer> spare = null;
        for (var target : parts) {
            boolean submerged = plan.buildingInWater(level, target);
            if (!submerged && !level.isEmptyBlock(target)) continue;
            boolean leading = track || columns.add(plan.column(target));
            var state = plan.dryPart(target);
            if (state.is(Blocks.WATER)) continue;
            if (held.getOrDefault(RecordedPlacement.material(state), 0) < RecordedPlacement.cost(state)
                    || !RecordedPlacement.supported(level, target, state) || avoidUntil.containsKey(target)
                    || station.deferred(target) || occupied.contains(target) || stands.contains(target)) continue;
            if (!here.equals(target) && !level.isUnobstructed(state, target, CollisionContext.empty())) continue;
            boolean own = station.inZone(id, target);
            if (!own) {
                if (spare == null) spare = spareCargo(station, worker, held);
                if (spare.getOrDefault(RecordedPlacement.material(state), 0) < RecordedPlacement.cost(state)) continue;
            }
            boolean adjacent = lastTarget != null && lastTarget.distManhattan(target) == 1;
            int priority = track ? trackPriority(station, worker, target, own, adjacent)
                    : target.equals(preferredTarget) ? -1 : own ? 0 : 1;
            int penalty = track ? 0 : (leading ? 0 : 24) - (adjacent ? 12 : 0);
            var ahead = target.relative(front);
            var options = List.of(here, ahead, target.relative(right), target.relative(right.getOpposite()),
                    target.relative(plan.back), ahead.relative(front), ahead.relative(right), ahead.relative(right.getOpposite()));
            if (plan.buildFromShore(level, target)) {
                options = new ArrayList<>(options);
                options.addAll(plan.shore(target));
            }
            if (ConstructionPlan.lowCeiling(level, target)) {
                options = new ArrayList<>(options);
                for (var side : Direction.Plane.HORIZONTAL) {
                    for (int reach = 2; reach <= ConstructionPlan.ROOF_REACH; reach++) {
                        if (reach != 2 || side != front) options.add(target.relative(side, reach));
                    }
                }
            }
            for (int i = 0; i < options.size(); i++) {
                var stand = options.get(i);
                if (state.getBlock() instanceof net.minecraft.world.level.block.BedBlock
                        && stand.equals(target.relative(state.getValue(net.minecraft.world.level.block.BedBlock.FACING)))) continue;
                int score = penalty + (i == 0 ? -8 : here.distManhattan(stand) + (i == 1 ? 0 : 3));
                // 線路に立つと足元の1個を飛ばしやすい。脇から届かなければ線路上も使う。
                if (track && plan.part(stand) != null) score += 16;
                if (!plan.onFloor(stand, layer) || avoidUntil.containsKey(stand)
                        || stands.contains(stand) || !plan.inReach(level, stand, target)) continue;
                double y = height.applyAsDouble(stand);
                if (!Double.isFinite(y)) continue;
                // 同じ高さで作業できるならそのまま。囲われた穴には、既設の部材に登って横から手を伸ばす。
                if (i != 0 && y > stand.getY()) score += 12;
                choices.add(new Choice(stand, target, priority, score, options));
            }
        }
        if (choices.isEmpty()) return null;
        choices.sort(Comparator.comparingInt(Choice::priority).thenComparingInt(Choice::score));
        return accessible(station, worker, landing, height, occupied, stands, choices);
    }

    @Nullable
    private Instruction accessible(ConstructionStationBlockEntity station, RuinAndroid worker, BlockPos landing,
                                   ToDoubleFunction<BlockPos> height, Set<BlockPos> occupied, Set<BlockPos> stands,
                                   List<Choice> choices) {
        var level = worker.level();
        // ほかの機体の予約も設置済みとみなす。同時に別々の出口を塞がない。
        var needed = new HashSet<BlockPos>();
        for (var p : parts) if (level.isEmptyBlock(p)) needed.add(p);
        needed.addAll(stands);
        var open = connected(landing, height, worker);
        var unsafe = new HashSet<BlockPos>();
        // 立ち入れない軒下には、歩ける所から最短の直線を1本ずつ残す。
        // 予約中でもまだ空気なら、担当が奥に設置し終えるまで手前の最後の1列は閉じない。
        for (var target : needed) {
            if (open.contains(target) || !ConstructionPlan.lowCeiling(level, target)) continue;
            reserveReach(worker, target, open, occupied, unsafe);
        }
        needed.addAll(station.crewOnFloor());
        needed.retainAll(open);
        var alternatives = new HashMap<BlockPos, List<BlockPos>>();
        for (var choice : choices) {
            if (!open.contains(choice.stand) || unsafe.contains(choice.target)) continue;
            var reachable = alternatives.get(choice.target);
            if (reachable != null) {
                if (reachable.contains(choice.stand)) return new Instruction(Action.PLACE, choice.stand, choice.target);
                continue;
            }
            double top = ConstructionPlan.surface(level, choice.target, plan.dryPart(choice.target));
            double future = Double.isFinite(top) && !worker.forbidden(choice.target.getX(), (int) Math.floor(top),
                    choice.target.getZ()) ? top : Double.NaN;
            var after = connected(landing, pos -> pos.equals(choice.target) ? future : height.applyAsDouble(pos), worker);
            // すでに塞がれていた場所は他の施工を止めない。新しく孤立させる場所だけを調べる。
            if (needed.stream().anyMatch(p -> !p.equals(choice.target) && !after.contains(p))) {
                unsafe.add(choice.target);
                continue;
            }
            // 同じ設置先なら設置後の通路は共通。床全体を保持せず、戻れる候補だけ得点順の次の検査へ渡す。
            if (!after.contains(choice.stand)) {
                alternatives.put(choice.target, choice.options.stream().filter(after::contains).toList());
                continue;
            }
            return new Instruction(Action.PLACE, choice.stand, choice.target);
        }
        return null;
    }

    /** 岸のうち帰路のある場所を各機が選ぶ。先の注水で中心部まで流水が広がっても岸から作業できる。 */
    @Nullable
    private Instruction fillFromShore(RuinAndroid worker, ConstructionStationBlockEntity station, BlockPos here,
                                      BlockPos landing, ToDoubleFunction<BlockPos> height, Set<BlockPos> occupied,
                                      Set<BlockPos> stands) {
        var level = worker.level();
        Set<BlockPos> reachable = null;
        var checked = new HashSet<BlockPos>();
        for (var target : parts) {
            if (!plan.filling(target) || !plan.available(level, target) || plan.material(level, target) != Blocks.WATER
                    || avoidUntil.containsKey(target) || station.deferred(target) || occupied.contains(target)
                    || stands.contains(target)) continue;
            if (reachable == null) reachable = connected(landing, p -> plan.filling(p) ? Double.NaN : height.applyAsDouble(p), worker);
            BlockPos best = null;
            int nearest = Integer.MAX_VALUE;
            for (var stand : plan.shore(target)) {
                if (!checked.add(stand) || !reachable.contains(stand) || stands.contains(stand)
                        || avoidUntil.containsKey(stand)) continue;
                int distance = here.distManhattan(stand);
                if (distance < nearest) {
                    best = stand;
                    nearest = distance;
                }
            }
            if (best != null) return new Instruction(Action.PLACE, best, target);
        }
        return null;
    }

    private void reserveReach(RuinAndroid worker, BlockPos target, Set<BlockPos> open, Set<BlockPos> occupied,
                              Set<BlockPos> unsafe) {
        for (int distance = 1; distance <= ConstructionPlan.ROOF_REACH; distance++) {
            for (var side : Direction.Plane.HORIZONTAL) {
                var stand = target.relative(side, distance);
                if (!open.contains(stand) || !plan.inReach(worker.level(), stand, target)) continue;
                boolean taken = false;
                for (int i = 1; i < distance; i++) taken |= occupied.contains(target.relative(side, i));
                if (taken) continue;
                for (int i = 1; i < distance; i++) unsafe.add(target.relative(side, i));
                return;
            }
        }
    }

    /** 降りた後も同じ段差を登り直して昇降口へ戻れる経路だけを数える。 */
    private Set<BlockPos> connected(BlockPos landing, ToDoubleFunction<BlockPos> height, RuinAndroid worker) {
        var open = new HashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        if (Double.isFinite(height.applyAsDouble(landing))) {
            open.add(landing);
            queue.add(landing);
        }
        while (!queue.isEmpty()) {
            var pos = queue.removeFirst();
            double y = height.applyAsDouble(pos);
            for (var side : Direction.Plane.HORIZONTAL) {
                var next = pos.relative(side);
                if (!plan.onFloor(next, layer) || open.contains(next)) continue;
                double other = height.applyAsDouble(next);
                if (!Double.isFinite(other) || Math.abs(other - y) > worker.maxUpStep()) continue;
                // 高い方に乗り移る瞬間は、低い方にも頭上の空間が要る。
                if (Math.max(y, other) + worker.getBbHeight() > pos.getY() + 2 && Math.min(y, other) <= pos.getY()
                        && !worker.level().isEmptyBlock((y < other ? pos : next).above(2))) continue;
                open.add(next);
                queue.addLast(next);
            }
        }
        return open;
    }
}
