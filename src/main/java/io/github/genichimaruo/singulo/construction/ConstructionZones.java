package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.drone.ConstructionAirlift;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;

/** 段ごとの部材数をほぼ等分し、担当の境界を途中で動かさない。 */
final class ConstructionZones {
    private final ConstructionPlan plan;
    private final List<UUID> crew;
    private final Map<BlockPos, UUID> zones = new HashMap<>();
    private final Map<BlockPos, Integer> trackPickupOrder = new HashMap<>();
    /** 今回の補給見積もりで、手荷物だけで施工できる数。受け取りのたびに全員分を引き直す。 */
    private final Map<Integer, Map<UUID, Integer>> carriedByLayer = new HashMap<>();

    ConstructionZones(ConstructionPlan plan, Collection<UUID> workers) {
        this.plan = plan;
        crew = List.copyOf(workers);
        boolean ring = plan.kind == Blueprints.Kind.PARTICLE_ACCELERATOR;
        int extra = 0;
        for (var layer : plan.layers) {
            var ordered = ring ? new ArrayList<>(plan.drawing().keySet()) : new ArrayList<>(layer);
            if (ring) {
                // Blueprints.accelerator の周回順を保ち、コントローラーの奥で輪を開く。
                // 3体なら手前から左右へ延びる2区間と、その奥をつなぐ1区間になる。
                ordered.remove(plan.controller);
                Collections.rotate(ordered, -ordered.indexOf(plan.controller.relative(plan.back)));
                ordered.addFirst(plan.controller);
            } else ordered.sort(Comparator.comparingInt(plan::column));
            int start = 0;
            for (int i = 0; i < crew.size(); i++) {
                int size = layer.size() / crew.size();
                if (Math.floorMod(i - extra, crew.size()) < layer.size() % crew.size()) size++;
                for (int j = 0; j < size; j++) {
                    var pos = ordered.get(start++);
                    zones.put(pos, crew.get(i));
                    if (ring) trackPickupOrder.put(pos, j * crew.size() + i);
                }
            }
            extra = (extra + layer.size()) % crew.size();
        }
    }

    boolean matches(Collection<UUID> workers) { return crew.equals(List.copyOf(workers)); }
    boolean owns(UUID id, BlockPos p) { return id.equals(zones.get(p)); }

    /** 先に担当者の手持ちを引き当て、余っている分は隣の区域にも回す。 */
    List<BlockPos> uncovered(List<BlockPos> positions, Map<UUID, Map<Block, Integer>> cargo, Map<Block, Integer> stock) {
        carriedByLayer.clear();
        var held = new LinkedHashMap<UUID, Map<Block, Integer>>();
        cargo.forEach((id, items) -> held.put(id, new HashMap<>(items)));
        var open = new ArrayList<BlockPos>();
        // 上段の担当分を先に押さえて、下段で使えるはずの同じ部材を取りに戻らない。
        for (int start = 0; start < positions.size();) {
            int y = positions.get(start).getY();
            var unassigned = new ArrayList<BlockPos>();
            while (start < positions.size() && positions.get(start).getY() == y) {
                var pos = positions.get(start++);
                var owner = zones.get(pos);
                if (!assignHeld(held, owner, y, part(pos), cost(pos))) unassigned.add(pos);
            }
            for (var pos : unassigned) {
                var block = part(pos);
                boolean carried = false;
                for (var worker : held.keySet()) {
                    if (assignHeld(held, worker, y, block, cost(pos))) {
                        carried = true;
                        break;
                    }
                }
                if (!carried && use(stock, block, cost(pos))) {
                    for (int i = 0; i < cost(pos); i++) open.add(pos);
                }
            }
        }
        return open;
    }

    private boolean assignHeld(Map<UUID, Map<Block, Integer>> held, UUID worker, int y, Block block, int cost) {
        var items = held.get(worker);
        if (items == null || !use(items, block, cost)) return false;
        carriedByLayer.computeIfAbsent(y, ignored -> new HashMap<>()).merge(worker, 1, Integer::sum);
        return true;
    }

    private static boolean use(Map<Block, Integer> items, Block block, int amount) {
        int count = items.getOrDefault(block, 0);
        if (count < amount) return false;
        items.put(block, count - amount);
        return true;
    }

    private Block part(BlockPos p) { return RecordedPlacement.material(plan.part(p)); }
    private int cost(BlockPos p) { return RecordedPlacement.cost(plan.part(p)); }

    /**
     * 空輸は1階分を施工順にまとめる。既に積んだ便は、担当区域や立ち位置が変わっても
     * 同じ品目の未受取分を別の施工位置に充てられる。途中で別の品を足すことはしない。
     */
    static Set<BlockPos> flightLoad(List<BlockPos> need, Set<BlockPos> loaded, Function<BlockPos, Block> part) {
        var remaining = new HashMap<Block, Integer>();
        for (var pos : loaded) remaining.merge(part.apply(pos), 1, Integer::sum);
        var batch = new LinkedHashSet<BlockPos>();
        for (var pos : need) {
            if (loaded.isEmpty() || use(remaining, part.apply(pos), 1)) batch.add(pos);
            if (batch.size() == ConstructionAirlift.CAPACITY || !loaded.isEmpty() && batch.size() == loaded.size()) break;
        }
        return batch;
    }

    /** 段ごとの作業数を先に均し、同数なら総携行数と担当区域で決める。上段の荷物で今の仕事を偏らせない。 */
    Map<UUID, Map<Block, Integer>> divide(List<BlockPos> need, Collection<RuinAndroid> workers) {
        var packs = new ArrayList<Pack>();
        workers.forEach(a -> packs.add(new Pack(a)));
        var batches = new LinkedHashMap<UUID, Map<Block, Integer>>();
        // 区間ごとに1個ずつ見積もる。満載時は担当区間どおりの磁石と加速管を渡し、
        // 手持ちや空き枠に偏りがあれば通常どおり他の機体にも分ける。
        if (!trackPickupOrder.isEmpty()) need = need.stream().sorted(Comparator.comparingInt(trackPickupOrder::get)).toList();
        int y = Integer.MIN_VALUE;
        for (int index = 0; index < need.size();) {
            var pos = need.get(index++);
            int units = 1;
            while (index < need.size() && pos.equals(need.get(index))) {
                index++;
                units++;
            }
            if (pos.getY() != y) {
                y = pos.getY();
                var carried = carriedByLayer.getOrDefault(y, Map.of());
                for (var pack : packs) pack.onLayer = carried.getOrDefault(pack.id, 0);
            }
            Block block = part(pos);
            Pack best = null;
            for (var pack : packs) {
                if (!pack.fits(block, units)) continue;
                if (best == null || pack.onLayer < best.onLayer || pack.onLayer == best.onLayer
                        && (pack.count < best.count || pack.count == best.count && owns(pack.id, pos))) best = pack;
            }
            // 飛ばすと、持ち切れない中間の部材を置く前に手前の部材で枠が埋まってしまう。
            if (best == null) break;
            for (int i = 0; i < units; i++) best.add(block);
            best.onLayer++;
            batches.putIfAbsent(best.id, best.batch);
        }
        return batches;
    }

    /** 空き枠を品目間で共有し、部分スタックの残りも利用。1個試すごとの持ち物全体のコピーを避ける。 */
    private static final class Pack {
        final RuinAndroid worker;
        final UUID id;
        final Map<Block, Integer> batch = new LinkedHashMap<>();
        final Map<Block, Integer> room = new HashMap<>();
        final int initial;
        int slots, count, onLayer;

        Pack(RuinAndroid worker) {
            this.worker = worker;
            id = worker.getUUID();
            slots = initial = worker.constructionFreeSlots();
            for (var stack : worker.constructionCargo()) count += stack.getCount();
        }

        boolean fits(Block block, int units) {
            int left = room.computeIfAbsent(block, b -> {
                var stack = RecordedPlacement.stack(b);
                return worker.constructionCapacity(stack) - initial * stack.getMaxStackSize();
            });
            return left >= units || slots > 0;
        }

        void add(Block block) {
            int left = room.get(block);
            if (left == 0) {
                slots--;
                left = RecordedPlacement.stack(block).getMaxStackSize();
            }
            room.put(block, left - 1);
            count++;
            batch.merge(block, 1, Integer::sum);
        }
    }
}
