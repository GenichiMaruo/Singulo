package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.android.PendingConstructionCargo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.items.ItemStackHandler;

/** 建材の現物は倉庫・空輸枠・作業員のいずれかにある。ここで記録するのは作業員の荷の返却先だけ。 */
final class ConstructionMaterials {
    record Source(Block block, int slot, Direction side, BlockPos key, int count) {
        Source remaining(int amount) {
            return new Source(block, slot, side, key, count - amount);
        }

        CompoundTag save() {
            var entry = new CompoundTag();
            entry.putString("block", BuiltInRegistries.BLOCK.getKey(block).toString());
            entry.putInt("count", count);
            entry.putInt("slot", slot);
            if (side != null) {
                entry.putString("side", side.getName());
                entry.put("key", io.github.genichimaruo.singulo.compat.NbtCompat.writeBlockPos(key));
            }
            return entry;
        }

        static Source load(CompoundTag entry) {
            var name = Identifier.tryParse(entry.getStringOr("block", ""));
            if (name == null || entry.getIntOr("count", 0) <= 0) return null;
            var block = BuiltInRegistries.BLOCK.getOptional(name).orElse(null);
            if (block == null) return null;
            var key = io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(entry, "key").orElse(null);
            Direction side = key == null ? null : Direction.byName(entry.getStringOr("side", ""));
            return new Source(block, entry.getIntOr("slot", 0), side, key, entry.getIntOr("count", 0));
        }
    }

    private final Map<UUID, List<Source>> sources = new HashMap<>();
    private final ItemStackHandler inventory;

    ConstructionMaterials(ItemStackHandler inventory) {
        this.inventory = inventory;
    }

    static void count(Map<Block, Integer> counts, ItemStack stack) {
        var block = RecordedPlacement.block(stack);
        if (block != null) {
            counts.merge(block, stack.getCount(), (a, b) -> (int) Math.min(Integer.MAX_VALUE, (long) a + b));
        }
    }

    void addLocal(Map<Block, Integer> counts) {
        for (int slot = 1; slot < inventory.getSlots(); slot++) count(counts, inventory.getStackInSlot(slot));
    }

    /** 1種類ずつ空きを確かめる。隣の倉庫から取る分はステーションの枠を通さない。 */
    int load(RuinAndroid worker, ConstructionStorage storage, Block block, int amount) {
        return load(worker, storage, block, amount, () -> true);
    }

    int load(RuinAndroid worker, ConstructionStorage storage, Block block, int amount, BooleanSupplier requested) {
        if (amount <= 0 || !requested.getAsBoolean() || !storage.station().equals(worker.constructionStation())) return 0;
        var sample = RecordedPlacement.stack(block);
        int limit = Math.min(amount, worker.constructionCapacity(sample));
        if (limit <= 0) return 0;
        int left = limit;
        var local = new ArrayList<Source>();
        for (int slot = 1; slot < inventory.getSlots() && left > 0; slot++) {
            if (!ItemStack.isSameItemSameComponents(sample, inventory.getStackInSlot(slot))) continue;
            var stack = inventory.extractItem(slot, left, false);
            if (stack.isEmpty()) continue;
            local.add(new Source(block, slot, null, null, stack.getCount()));
            left -= stack.getCount();
        }
        if (!local.isEmpty()) {
            // 同じ品を枠ごとに試し積みせず、本体からの分はまとめて1回。
            if (!worker.loadConstruction(List.of(sample.copyWithCount(limit - left)))) {
                for (var src : local) keep(storage, storeLocal(sample.copyWithCount(src.count), src.slot));
                return 0;
            }
            sources.computeIfAbsent(worker.getUUID(), k -> new ArrayList<>()).addAll(local);
        }
        while (left > 0 && requested.getAsBoolean()) {
            var withdrawal = storage.take(block, left, requested);
            if (withdrawal == null) break;
            var stack = withdrawal.stack();
            // 護衛の持ち物側で空き枠に分割する。記録するのはこの収納から渡した合計。
            if (!requested.getAsBoolean() || !storage.station().equals(worker.constructionStation())
                    || !worker.loadConstruction(List.of(stack))) {
                // 外部収納のコールバック中に状態が変わった場合。
                keep(storage, restore(storage, new Source(block, 0, withdrawal.side(), withdrawal.key(), stack.getCount()), stack, false));
                break;
            }
            sources.computeIfAbsent(worker.getUUID(), k -> new ArrayList<>())
                    .add(new Source(block, 0, withdrawal.side(), withdrawal.key(), stack.getCount()));
            left -= stack.getCount();
        }
        return limit - left;
    }

    private static void keep(ConstructionStorage storage, ItemStack stack) {
        if (!stack.isEmpty()) PendingConstructionCargo.get(storage.level().getServer()).keep(storage.owner(), stack);
    }

    private ItemStack storeLocal(ItemStack stack, int preferred) {
        if (preferred > 0 && preferred < inventory.getSlots()) stack = inventory.insertItem(preferred, stack, false);
        for (int slot = 1; slot < inventory.getSlots() && !stack.isEmpty(); slot++) {
            if (slot != preferred) stack = inventory.insertItem(slot, stack, false);
        }
        return stack;
    }

    private static Source reserveOne(List<Source> list, Block block) {
        for (var it = list.listIterator(); it.hasNext();) {
            Source src = it.next();
            if (src.block != block) continue;
            if (src.count == 1) it.remove();
            else it.set(src.remaining(1));
            return new Source(block, src.slot, src.side, src.key, 1);
        }
        return new Source(block, 0, null, null, 1);
    }

    /** 設置イベント中に中止されても、設置を試す1個とその返却先は他の積み荷から分けておく。 */
    boolean place(RuinAndroid worker, ConstructionStorage storage, Block block, BooleanSupplier place) {
        return place(worker, storage, block, 1, place);
    }

    boolean place(RuinAndroid worker, ConstructionStorage storage, Block block, int cost, BooleanSupplier place) {
        var part = RecordedPlacement.stack(block).copyWithCount(cost);
        if (!worker.takeConstruction(part)) return false;
        var list = sources.computeIfAbsent(worker.getUUID(), k -> new ArrayList<>());
        var reserved = new ArrayList<Source>(cost);
        for (int i = 0; i < cost; i++) reserved.add(reserveOne(list, block));
        boolean installed = false;
        try {
            installed = place.getAsBoolean();
            return installed;
        } finally {
            if (!installed) {
                if (list == sources.get(worker.getUUID()) && storage.station().equals(worker.constructionStation())
                        && worker.loadConstruction(List.of(part))) list.addAll(0, reserved);
                else for (var source : reserved) keep(storage, restore(storage, source, part.copyWithCount(1), false));
            } else if (part.is(net.minecraft.world.item.Items.WATER_BUCKET) || part.is(net.minecraft.world.item.Items.LAVA_BUCKET)) {
                keep(storage, restore(storage, reserved.getFirst(), new ItemStack(net.minecraft.world.item.Items.BUCKET), false));
            }
        }
    }

    /** 外部が閉じられていれば本体へ。外部との受け渡し中に撤去された本体の古い枠には入れない。 */
    private ItemStack restore(ConstructionStorage storage, Source src, ItemStack part, boolean dismantling) {
        var rest = src.side == null ? part : storage.giveBack(new ConstructionStorage.Withdrawal(src.side, src.key, part));
        if (rest.isEmpty() || dismantling || !LoadedChunks.at(storage.level(), storage.station())
                || !(storage.level().getBlockEntity(storage.station()) instanceof ConstructionStationBlockEntity be)
                || be.isRemoved() || be.inventory() != inventory) return rest;
        return storeLocal(rest, src.slot);
    }

    void giveBack(RuinAndroid worker, ConstructionStorage storage, boolean dismantling) {
        giveBack(worker, storage, dismantling, () -> !dismantling);
    }

    /** 外部のコールバックが再び中止・担当解除しても、同じ現物や返却先を二度処理しない。 */
    void giveBack(RuinAndroid worker, ConstructionStorage storage, boolean dismantling, BooleanSupplier canWait) {
        if (!storage.station().equals(worker.constructionStation())) return;
        var list = sources.remove(worker.getUUID());
        var cargo = new ArrayList<ItemStack>();
        for (var stack : worker.constructionCargo()) {
            var same = cargo.stream().filter(s -> ItemStack.isSameItemSameComponents(s, stack)).findFirst().orElse(null);
            if (same == null) cargo.add(stack);
            else same.grow(stack.getCount());
        }
        // 私物を除いた持ち物から、実際に取り出せた分だけを返す。
        cargo.removeIf(stack -> !worker.takeConstruction(stack));
        for (var stack : cargo) {
            int left = stack.getCount();
            if (list != null) for (var src : list) {
                if (left == 0) break;
                if (!ItemStack.isSameItemSameComponents(stack, RecordedPlacement.stack(src.block))) continue;
                int amount = Math.min(left, src.count);
                returnPart(worker, storage, dismantling, canWait, src, stack.copyWithCount(amount));
                left -= amount;
            }
            if (left > 0) {
                if (stack.getItem() instanceof BlockItem item) {
                    returnPart(worker, storage, dismantling, canWait,
                            new Source(item.getBlock(), 0, null, null, left), stack.copyWithCount(left));
                } else keep(storage, stack.copyWithCount(left));
            }
        }
    }

    private void returnPart(RuinAndroid worker, ConstructionStorage storage, boolean dismantling,
                            BooleanSupplier canWait, Source src, ItemStack part) {
        var rest = restore(storage, src, part, dismantling);
        if (rest.isEmpty()) return;
        if (canWait.getAsBoolean() && storage.station().equals(worker.constructionStation())
                && worker.loadConstruction(List.of(rest))) {
            sources.computeIfAbsent(worker.getUUID(), k -> new ArrayList<>())
                    .add(new Source(src.block, src.slot, src.side, src.key, rest.getCount()));
        } else keep(storage, rest);
    }

    void forget(UUID id) {
        sources.remove(id);
    }

    void accept(UUID worker, Source source) {
        sources.computeIfAbsent(worker, k -> new ArrayList<>()).add(source);
    }

    void refund(ConstructionStorage storage, Source source, boolean dismantling) {
        var cargo = RecordedPlacement.stack(source.block).copyWithCount(source.count);
        keep(storage, restore(storage, source, cargo, dismantling));
    }

    ListTag save() {
        var tag = new ListTag();
        sources.forEach((worker, list) -> {
            for (Source src : list) {
                var entry = src.save();
                entry.store("worker", net.minecraft.core.UUIDUtil.CODEC, worker);
                tag.add(entry);
            }
        });
        return tag;
    }

    void load(CompoundTag tag) {
        sources.clear();
        for (Tag t : tag.getListOrEmpty("sources")) {
            var e = (CompoundTag) t;
            var src = Source.load(e);
            if (src != null && e.read("worker", net.minecraft.core.UUIDUtil.CODEC).isPresent()) accept(e.read("worker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(), src);
        }
    }
}
