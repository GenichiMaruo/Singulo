package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.construction.ConstructionMaterials.Source;
import io.github.genichimaruo.singulo.drone.ConstructionAirlift;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.items.ItemStackHandler;

/** 飛行中・荷下ろし後の未受取分。現物は本体のこのリストだけにあり、各荷の返却先も残す。 */
final class ConstructionFreight {
    private final List<Source> cargo = new ArrayList<>();

    boolean empty() { return cargo.isEmpty(); }

    void countInto(Map<Block, Integer> totals) {
        for (var source : cargo) totals.merge(source.block(), source.count(),
                (a, b) -> (int) Math.min(Integer.MAX_VALUE, (long) a + b));
    }

    /** 同じ設置先の連続した材料（ダブルハーフなど）を2便に分けない。 */
    List<BlockPos> batch(List<BlockPos> need, @Nullable List<BlockPos> paid, Function<BlockPos, Block> part) {
        var remaining = new HashMap<Block, Integer>();
        boolean reserved = !empty() || paid != null;
        // 容量を下げても、出庫済みの現物や一時停止時の運賃記録を切り捨てない。
        int limit = reserved ? ConstructionAirlift.CAPACITY : ConstructionAirlift.capacity();
        if (!empty()) countInto(remaining);
        else if (paid != null) for (var p : paid) remaining.merge(part.apply(p), 1, Integer::sum);
        var batch = new ArrayList<BlockPos>(Math.min(limit, need.size()));
        for (int i = 0; i < need.size();) {
            var pos = need.get(i);
            int end = i + 1;
            while (end < need.size() && pos.equals(need.get(end))) end++;
            int count = end - i;
            if (count > limit - batch.size()) break;
            if (reserved) {
                var block = part.apply(pos);
                int left = remaining.getOrDefault(block, 0);
                if (left < count) {
                    i = end;
                    continue;
                }
                remaining.put(block, left - count);
            }
            while (i < end) batch.add(need.get(i++));
        }
        return batch;
    }

    /** 出庫中に外部から中止されても、それまでに取り出した現物は一度だけ精算する。 */
    boolean reserve(List<BlockPos> batch, Function<BlockPos, Block> part, ConstructionStorage storage,
                    ItemStackHandler inventory, ConstructionMaterials materials, BooleanSupplier requested) {
        if (!cargo.isEmpty() || batch.isEmpty() || batch.size() > ConstructionAirlift.CAPACITY) return false;
        var amounts = new LinkedHashMap<Block, Integer>();
        for (var pos : batch) amounts.merge(part.apply(pos), 1, Integer::sum);
        var collected = new ArrayList<Source>();
        try {
            for (var entry : amounts.entrySet()) {
                var block = entry.getKey();
                var sample = RecordedPlacement.stack(block);
                int left = entry.getValue();
                for (int slot = 1; slot < inventory.getSlots() && left > 0; slot++) {
                    if (!requested.getAsBoolean()) return false;
                    if (!ItemStack.isSameItemSameComponents(sample, inventory.getStackInSlot(slot))) continue;
                    var taken = inventory.extractItem(slot, left, false);
                    if (taken.isEmpty()) continue;
                    collected.add(new Source(block, slot, null, null, taken.getCount()));
                    left -= taken.getCount();
                }
                while (left > 0) {
                    if (!requested.getAsBoolean()) return false;
                    var taken = storage.take(block, left, requested);
                    if (taken == null) return false;
                    collected.add(new Source(block, 0, taken.side(), taken.key(), taken.stack().getCount()));
                    left -= taken.stack().getCount();
                    // 外部収納が要求数を超えて渡したときも、保存上限を越える荷を作らず全量を戻す。
                    if (left < 0) return false;
                }
            }
            if (!requested.getAsBoolean()) return false;
            cargo.addAll(collected);
            collected.clear();
            return true;
        } finally {
            for (var src : collected) materials.refund(storage, src, false);
        }
    }

    /** 護衛が一括して持てる分だけ移す。空きが途中で減ったときも、設置先単位の荷は分割しない。 */
    boolean handOver(RuinAndroid worker, ConstructionMaterials materials, Block block, int count) {
        if (count <= 0 || count > ConstructionAirlift.CAPACITY) return false;
        int available = 0;
        for (var src : cargo) if (src.block() == block) available += src.count();
        if (available < count || !worker.loadConstruction(List.of(RecordedPlacement.stack(block).copyWithCount(count)))) return false;
        for (var it = cargo.listIterator(); it.hasNext() && count > 0;) {
            var src = it.next();
            if (src.block() != block) continue;
            int n = Math.min(count, src.count());
            if (n == src.count()) {
                it.remove();
                materials.accept(worker.getUUID(), src);
            } else {
                it.set(src.remaining(n));
                materials.accept(worker.getUUID(), new Source(block, src.slot(), src.side(), src.key(), n));
            }
            count -= n;
        }
        return true;
    }

    void refund(ConstructionStorage storage, ConstructionMaterials materials, boolean dismantling) {
        var unclaimed = List.copyOf(cargo);
        cargo.clear();
        for (var src : unclaimed) materials.refund(storage, src, dismantling);
    }

    void save(CompoundTag tag) {
        if (cargo.isEmpty()) return;
        var entries = new ListTag();
        for (var src : cargo) entries.add(src.save());
        tag.put("flightCargo", entries);
    }

    void load(CompoundTag tag) {
        cargo.clear();
        int left = ConstructionAirlift.CAPACITY;
        for (var t : tag.getList("flightCargo", Tag.TAG_COMPOUND)) {
            if (left == 0) break;
            var src = Source.load((CompoundTag) t);
            if (src == null || src.count() > left || src.slot() < 0 || src.slot() >= ConstructionStationBlockEntity.SLOTS
                    || RecordedPlacement.block(RecordedPlacement.stack(src.block())) != src.block()) continue;
            cargo.add(src);
            left -= src.count();
        }
    }
}
