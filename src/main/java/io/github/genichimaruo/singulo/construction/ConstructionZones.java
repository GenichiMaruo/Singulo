package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;

/** 段ごとの部材数をほぼ等分し、担当の境界を途中で動かさない。 */
final class ConstructionZones {
    private final ConstructionPlan plan;
    private final Function<BlockPos, Block> material;
    private final List<UUID> crew;
    private final List<UUID> activeCrew;
    private final int workLayer;
    private final Map<BlockPos, UUID> zones = new HashMap<>();
    private final Map<BlockPos, Integer> pickupOrder = new HashMap<>();
    private final Map<UUID, List<List<ConstructionStop>>> routes = new HashMap<>();

    ConstructionZones(ConstructionPlan plan, Collection<UUID> workers) {
        this(plan, workers, p -> RecordedPlacement.material(plan.part(p)));
    }

    ConstructionZones(ConstructionPlan plan, Collection<UUID> workers, Function<BlockPos, Block> material) {
        this(plan, workers, material, p -> true);
    }

    ConstructionZones(ConstructionPlan plan, Collection<UUID> workers, Function<BlockPos, Block> material,
                      Predicate<BlockPos> remaining) {
        this(plan, workers, workers, -1, material, remaining);
    }

    ConstructionZones(ConstructionPlan plan, Collection<UUID> workers, Collection<UUID> activeWorkers, int workLayer,
                      Function<BlockPos, Block> material, Predicate<BlockPos> remaining) {
        this.plan = plan;
        this.material = material;
        crew = List.copyOf(workers);
        activeCrew = List.copyOf(activeWorkers);
        this.workLayer = workLayer;
        for (var id : crew) routes.put(id, new ArrayList<>());
        if (crew.isEmpty()) return; // 担当がいなければ分担しない（等分の割り算をしない）。
        boolean ring = plan.kind == Blueprints.Kind.PARTICLE_ACCELERATOR;
        int extra = 0;
        for (int index = 0; index < plan.layers.size(); index++) {
            var layer = plan.layers.get(index);
            var cohort = index == workLayer ? activeCrew : crew;
            for (var id : crew) routes.get(id).add(List.of());
            var ordered = ring ? new ArrayList<>(plan.drawing().keySet()) : new ArrayList<>(layer);
            if (ring) {
                // Blueprints.accelerator の周回順を保ち、コントローラーの奥で輪を開く。
                // 3体なら手前から左右へ延びる2区間と、その奥をつなぐ1区間になる。
                ordered.remove(plan.controller);
                Collections.rotate(ordered, -ordered.indexOf(plan.controller.relative(plan.machineBack)));
                ordered.add(0, plan.controller);
            } else ordered.sort(Comparator.comparingInt(plan::column));
            // 着工・復帰・交代の時点の残工事を分担。施工のたびに境界をずらさない。
            ordered.removeIf(remaining.negate());
            int start = 0;
            for (int i = 0; i < cohort.size(); i++) {
                int size = ordered.size() / cohort.size();
                if (Math.floorMod(i - extra, cohort.size()) < ordered.size() % cohort.size()) size++;
                var id = cohort.get(i);
                var area = ordered.subList(start, start + size);
                start += size;
                var stops = ring ? List.<ConstructionStop>of() : ConstructionStop.sweep(plan, area);
                routes.get(id).set(index, stops);
                // 手持ちの引当、積込限界、空輸の上限をすべて同じ巡回順で切る。
                // 各担当から1仕事ずつ交互に数え、1便の途中でも他機の作業分を残す。
                int rank = i;
                for (var pos : area) {
                    zones.put(pos, id);
                    if (stops.isEmpty()) {
                        rankPickup(pos, rank);
                        rank += cohort.size();
                    }
                }
                for (var stop : stops) for (var pos : stop.targets()) {
                    rankPickup(pos, rank);
                    rank += cohort.size();
                }
            }
            // Future material owners must not rotate just because the active crew or
            // unfinished block count changed on the layer below.
            extra = (extra + (workLayer < 0 ? ordered.size() : layer.size())) % crew.size();
        }
    }

    private void rankPickup(BlockPos pos, int rank) {
        // 壁掛け松明は同じ段の壁が必要。空き1枠でも松明と壁を交換し続けないようにする。
        var state = plan.part(pos);
        if (RecordedPlacement.material(state) != state.getBlock()) rank += plan.total + crew.size();
        pickupOrder.put(pos, rank);
    }

    boolean matches(Collection<UUID> workers) { return workLayer < 0 && crew.equals(List.copyOf(workers)); }

    boolean matches(Collection<UUID> workers, Collection<UUID> activeWorkers, int layer) {
        return workLayer == layer && crew.equals(List.copyOf(workers)) && activeCrew.equals(List.copyOf(activeWorkers));
    }
    boolean covers(List<BlockPos> todo) { return zones.keySet().containsAll(todo); }
    boolean owns(UUID id, BlockPos p) { return id.equals(zones.get(p)); }

    List<ConstructionStop> route(UUID id, int layer) {
        var route = routes.get(id);
        return route == null ? List.of() : route.get(layer);
    }

    /** 先に担当者の手持ちを引き当て、余っている分は隣の区域にも回す。 */
    List<BlockPos> uncovered(List<BlockPos> positions, Map<UUID, Map<Block, Integer>> cargo, Map<Block, Integer> stock) {
        var held = new LinkedHashMap<UUID, Map<Block, Integer>>();
        cargo.forEach((id, items) -> held.put(id, new HashMap<>(items)));
        // 今の段の他機に充ててしまうと、上段用に積んだ同種の建材を二重に出庫してしまう。
        var unassigned = new LinkedHashMap<BlockPos, Integer>();
        var ordered = new ArrayList<>(positions);
        ordered.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY)
                .thenComparingInt(p -> pickupOrder.getOrDefault(p, Integer.MAX_VALUE)));
        for (var pos : ordered) {
            var items = held.get(zones.get(pos));
            var block = part(pos);
            int required = cost(pos);
            if (use(items, block, required)) continue;
            // 外部収納が途中で空になった場合など、ダブルハーフの片方が既に手元にある。
            if (required == 2 && use(items, block, 1)) required--;
            unassigned.put(pos, required);
        }
        var open = new ArrayList<BlockPos>();
        missing: for (var entry : unassigned.entrySet()) {
            var pos = entry.getKey();
            var block = part(pos);
            int units = entry.getValue();
            // 分かれている手荷物は合算できない。応援する機体が単独で置ける場合だけ差し引く。
            for (var items : held.values()) if (use(items, block, cost(pos))) continue missing;
            if (use(stock, block, units)) {
                for (int i = 0; i < units; i++) open.add(pos);
            }
        }
        return open;
    }

    private static boolean use(Map<Block, Integer> items, Block block, int amount) {
        if (items == null) return false;
        int count = items.getOrDefault(block, 0);
        if (count < amount) return false;
        items.put(block, count - amount);
        return true;
    }

    private Block part(BlockPos p) { return material.apply(p); }
    private int cost(BlockPos p) { return RecordedPlacement.cost(plan.part(p)); }

    /** 窓口に来られる機体だけが変わっても、他機の担当分を積み込まない。 */
    Map<UUID, Map<Block, Integer>> divide(List<BlockPos> need, Collection<RuinAndroid> workers) {
        var packs = new HashMap<UUID, Pack>();
        workers.forEach(a -> packs.put(a.getUUID(), new Pack(a)));
        var batches = new LinkedHashMap<UUID, Map<Block, Integer>>();
        for (int index = 0; index < need.size();) {
            var pos = need.get(index++);
            int units = 1;
            while (index < need.size() && pos.equals(need.get(index))) {
                index++;
                units++;
            }
            UUID owner = zones.get(pos);
            var pack = packs.get(owner);
            if (pack == null) continue;
            Block block = part(pos);
            // 先の仕事で空き枠を埋めず、持ち切れない機体だけを次便に回す。
            if (!pack.fits(block, units)) {
                packs.remove(owner);
                if (packs.isEmpty()) break;
                continue;
            }
            for (int i = 0; i < units; i++) pack.add(block);
            batches.putIfAbsent(owner, pack.batch);
        }
        return batches;
    }

    /** 空き枠を品目間で共有し、部分スタックの残りも利用。1個試すごとの持ち物全体のコピーを避ける。 */
    private static final class Pack {
        final RuinAndroid worker;
        final Map<Block, Integer> batch = new LinkedHashMap<>();
        final Map<Block, Integer> room = new HashMap<>();
        final int initial;
        int slots;

        Pack(RuinAndroid worker) {
            this.worker = worker;
            slots = initial = worker.constructionFreeSlots();
        }

        boolean fits(Block block, int units) {
            int left = room.computeIfAbsent(block, b -> {
                var stack = RecordedPlacement.stack(b);
                return worker.constructionCapacity(stack) - initial * stack.getMaxStackSize();
            });
            return left >= units || slots > 0 && left + slots * RecordedPlacement.stack(block).getMaxStackSize() >= units;
        }

        void add(Block block) {
            int left = room.get(block);
            if (left == 0) {
                slots--;
                left = RecordedPlacement.stack(block).getMaxStackSize();
            }
            room.put(block, left - 1);
            batch.merge(block, 1, Integer::sum);
        }
    }
}
