package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.construction.ConstructionPlan;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Action;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Instruction;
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
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** 各護衛の施工判断。設計図と手荷物から毎回選び直し、行き詰まった経路はその機体だけが避ける。 */
final class AndroidBuilder {
    private ConstructionPlan plan;
    private int layer;
    private List<BlockPos> parts = List.of();
    private final Map<BlockPos, Long> avoidUntil = new HashMap<>();
    private long nextSearch;
    private int missedWalks;
    private Instruction walking;
    private Vec3 lastPosition;
    private long moved;

    void reset() {
        plan = null;
        parts = List.of();
        avoidUntil.clear();
        walking = null;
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

    void reached() {
        missedWalks = 0;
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
        if (now < nextSearch) return step;
        walking = null;
        avoidUntil.values().removeIf(until -> until <= now);
        var held = new HashSet<Block>();
        for (var stack : worker.constructionCargo()) {
            if (stack.getItem() instanceof BlockItem item) held.add(item.getBlock());
        }
        if (!held.isEmpty()) {
            var choice = choose(station, worker, held);
            if (choice != null && station.claim(worker, choice)) return choice;
            station.requestSupply(worker);
        }
        nextSearch = now + 4;
        return step;
    }

    private record Choice(BlockPos stand, BlockPos target, int score) {}

    /** 奥から進めると帰路が残りやすい。前の列・担当外も候補に残し、今の位置から届く連続作業を優先。 */
    @Nullable
    private Instruction choose(ConstructionStationBlockEntity station, RuinAndroid worker, Set<Block> held) {
        var level = worker.level();
        var id = worker.getUUID();
        var landing = station.landing();
        var here = worker.blockPosition().atY(landing.getY());
        var front = plan.back.getOpposite();
        var right = plan.back.getClockWise();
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
        var choices = new ArrayList<Choice>();
        for (var target : parts) {
            if (!level.isEmptyBlock(target)) continue;
            boolean leading = columns.add(plan.column(target));
            var state = plan.part(target);
            if (!held.contains(state.getBlock()) || avoidUntil.containsKey(target)
                    || station.deferred(target) || occupied.contains(target) || stands.contains(target)) continue;
            if (!here.equals(target) && !level.isUnobstructed(state, target, CollisionContext.empty())) continue;
            int penalty = (leading ? 0 : 24) + (station.inZone(id, target) ? 0 : 10);
            var ahead = target.relative(front);
            var options = List.of(here, ahead, target.relative(right), target.relative(right.getOpposite()),
                    target.relative(plan.back), ahead.relative(front), ahead.relative(right), ahead.relative(right.getOpposite()));
            for (int i = 0; i < options.size(); i++) {
                var stand = options.get(i);
                int score = penalty + (i == 0 ? -8 : here.distManhattan(stand) + (i == 1 ? 0 : 3));
                if (!plan.onFloor(stand, layer) || avoidUntil.containsKey(stand)
                        || stands.contains(stand) || !plan.inReach(level, stand, target)) continue;
                double y = height.applyAsDouble(stand);
                if (!Double.isFinite(y)) continue;
                // 同じ高さで作業できるならそのまま。囲われた穴には、既設の部材に登って横から手を伸ばす。
                if (i != 0 && y > stand.getY()) score += 12;
                choices.add(new Choice(stand, target, score));
            }
        }
        if (choices.isEmpty()) return null;
        choices.sort(Comparator.comparingInt(Choice::score));

        // ほかの機体の予約も設置済みとみなす。同時に別々の出口を塞がない。
        var needed = new HashSet<BlockPos>();
        for (var p : parts) if (level.isEmptyBlock(p)) needed.add(p);
        needed.addAll(stands);
        var open = connected(landing, height, worker);
        needed.retainAll(open);
        var unsafe = new HashSet<BlockPos>();
        for (var choice : choices) {
            if (!open.contains(choice.stand) || unsafe.contains(choice.target)) continue;
            double top = ConstructionPlan.surface(level, choice.target, plan.part(choice.target));
            double future = Double.isFinite(top) && !worker.forbidden(choice.target.getX(), (int) Math.floor(top),
                    choice.target.getZ()) ? top : Double.NaN;
            var after = connected(landing, pos -> pos.equals(choice.target) ? future : height.applyAsDouble(pos), worker);
            if (!after.contains(choice.stand)) continue;
            // すでに塞がれていた場所は他の施工を止めない。新しく孤立させる場所だけを調べる。
            if (needed.stream().anyMatch(p -> !p.equals(choice.target) && !after.contains(p))) {
                unsafe.add(choice.target);
                continue;
            }
            return new Instruction(Action.PLACE, choice.stand, choice.target);
        }
        return null;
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
