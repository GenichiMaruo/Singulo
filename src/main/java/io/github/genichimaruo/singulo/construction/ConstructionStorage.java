package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.android.work.SupplyPortBlockEntity;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraftforge.items.ItemHandlerHelper;

/** ステーションの隣の収納。窓口を持ち越さず、集計・出庫・返却のたびに権限と接続先を確認する。 */
record ConstructionStorage(ServerLevel level, BlockPos station, UUID owner) {
    private static final Direction[] SIDES = Direction.values();

    /** key は共有倉庫の印も含むため、保存するときは座標の3整数をそのまま残す。 */
    record Withdrawal(Direction side, BlockPos key, ItemStack stack) {}

    /** 権限の照会イベント中に差し替えられた収納の古い窓口には出し入れしない。 */
    @Nullable
    private SupplyPortBlockEntity.ItemStore connected(Direction side) {
        var pos = station.relative(side);
        var state = LoadedChunks.state(level, pos);
        if (state == null || state.isAir()) return null;
        var blockEntity = level.getBlockEntity(pos);
        // 他の現場の搬入口は建材専用。回収品を入れるとこの現場から取り戻せない。
        if (blockEntity instanceof ConstructionStationBlockEntity) return null;
        var other = state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                ? pos.relative(ChestBlock.getConnectedDirection(state)) : null;
        if (other != null && !LoadedChunks.at(level, other)) return null;
        var pair = other == null ? null : level.getBlockEntity(other);
        var store = SupplyPortBlockEntity.adjacentStore(level, station, side, owner);
        if (store == null || LoadedChunks.state(level, pos) != state || level.getBlockEntity(pos) != blockEntity
                || other != null && (!LoadedChunks.at(level, other) || level.getBlockEntity(other) != pair)) return null;
        return store;
    }

    Map<Block, Integer> counts() {
        return counts(null);
    }

    /** 作業指令台が予約済みの数を除いた、データを持たない建材の在庫。 */
    Map<Block, Integer> counts(@Nullable Set<Block> filter) {
        var result = new HashMap<Block, Integer>();
        if (filter != null && filter.isEmpty()) return result;
        var seen = new HashSet<BlockPos>();
        for (var side : SIDES) {
            var store = connected(side);
            if (store == null || !seen.add(store.key())) continue;
            var handler = store.handler();
            var stock = new HashMap<Block, Long>();
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                var stack = handler.getStackInSlot(slot);
                var block = RecordedPlacement.block(stack);
                if (block == null || filter != null && !filter.contains(block)
                        || !ItemStack.isSameItemSameTags(stack, handler.extractItem(slot, 1, true))) continue;
                stock.merge(block, (long) stack.getCount(), Long::sum);
            }
            stock.forEach((block, count) -> {
                long free = count - store.reserved(level, RecordedPlacement.stack(block));
                if (free > 0) result.put(block, (int) Math.min(Integer.MAX_VALUE, free + result.getOrDefault(block, 0)));
            });
        }
        return result;
    }

    /** 一つの収納を一度だけ走査。返す数は積載までの一時的な合計で、大口でも窓口には1スタックずつ要求する。 */
    @Nullable
    Withdrawal take(Block block, int count) {
        return take(block, count, () -> true);
    }

    @Nullable
    Withdrawal take(Block block, int count, BooleanSupplier requested) {
        var sample = RecordedPlacement.stack(block);
        if (count <= 0 || RecordedPlacement.block(sample) != block) return null;
        var seen = new HashSet<BlockPos>();
        for (var side : SIDES) {
            var store = connected(side);
            if (!requested.getAsBoolean()) return null;
            if (store == null || !seen.add(store.key())) continue;
            var handler = store.handler();
            long reserved = store.reserved(level, sample);
            var result = ItemStack.EMPTY;
            for (int slot = 0; slot < handler.getSlots() && result.getCount() < count; slot++) {
                var stack = handler.getStackInSlot(slot);
                if (!ItemStack.isSameItemSameTags(stack, sample)
                        || !ItemStack.isSameItemSameTags(sample, handler.extractItem(slot, 1, true))) continue;
                int held = (int) Math.min(reserved, stack.getCount());
                reserved -= held;
                int left = Math.min(stack.getCount() - held, count - result.getCount());
                // QIOなどは1種類で1枠。予約分を残し、1回の出庫上限を超える分も同じ枠から取る。
                while (left > 0 && requested.getAsBoolean()) {
                    var current = handler.getStackInSlot(slot);
                    if (!ItemStack.isSameItemSameTags(sample, current) || current.getCount() <= held) break;
                    int amount = Math.min(sample.getMaxStackSize(), Math.min(left, current.getCount() - held));
                    var taken = handler.extractItem(slot, amount, false);
                    if (taken.isEmpty()) break;
                    left -= taken.getCount();
                    if (result.isEmpty()) result = taken;
                    else result.grow(taken.getCount());
                }
            }
            if (!result.isEmpty()) return new Withdrawal(side, store.key(), result);
        }
        return null;
    }

    /** 同種をまとめた出力のうち、内部に収まらない分を仮入庫する。同じ空き枠を別の種類で二度数えない。 */
    boolean fitsOverflow(List<ItemStack> overflow, int empty, BooleanSupplier valid) {
        if (overflow.size() == 1) {
            var stack = overflow.get(0);
            return deposit(stack, true, valid).getCount() <= empty * stack.getMaxStackSize();
        }
        var remaining = new ArrayList<>(overflow);
        var seen = new HashSet<BlockPos>();
        for (var side : SIDES) {
            var store = connected(side);
            if (!valid.getAsBoolean()) return false;
            if (store == null || !seen.add(store.key())) continue;
            var handler = store.handler();
            for (int pass = 0; pass < 2; pass++) for (int slot = 0; slot < handler.getSlots(); slot++) {
                if (handler.getStackInSlot(slot).isEmpty() != (pass == 1)) continue;
                for (int i = 0; i < remaining.size(); i++) {
                    var stack = remaining.get(i);
                    var rest = handler.insertItem(slot, stack.copy(), true);
                    if (rest.getCount() >= stack.getCount()) continue;
                    if (rest.isEmpty()) remaining.remove(i);
                    else remaining.set(i, rest);
                    if (remaining.isEmpty()) return true;
                    break;
                }
            }
        }
        for (var stack : remaining) empty -= io.github.genichimaruo.singulo.compat.Legacy.ceilDivPositiveInt(stack.getCount(), stack.getMaxStackSize());
        return empty >= 0;
    }

    /** 撤去した建材には元の収納がない。受け入れ可能な隣接面を順に使い、残りだけを返す。 */
    ItemStack deposit(ItemStack stack, boolean simulate, BooleanSupplier valid) {
        if (stack.isEmpty() || !valid.getAsBoolean()) return stack;
        var remaining = stack;
        var seen = new HashSet<BlockPos>();
        for (var side : SIDES) {
            var store = connected(side);
            if (store == null || !seen.add(store.key())) continue;
            if (!valid.getAsBoolean()) break;
            remaining = ItemHandlerHelper.insertItemStacked(store.handler(), remaining.copy(), simulate);
            if (remaining.isEmpty()) break;
        }
        return remaining;
    }

    /** 元の面・収納にだけ戻す。満杯、未ロード、接続変更などで返せなかった分は呼び出し元に残す。 */
    ItemStack giveBack(Withdrawal withdrawal) {
        var store = connected(withdrawal.side());
        var stack = withdrawal.stack();
        if (store == null || !store.key().equals(withdrawal.key())) return stack;
        int left = stack.getCount();
        while (left > 0) {
            int offered = Math.min(left, stack.getMaxStackSize());
            var rest = ItemHandlerHelper.insertItemStacked(store.handler(), stack.copyWithCount(offered), false);
            if (rest.getCount() == offered) break;
            left -= offered - rest.getCount();
        }
        return left == 0 ? ItemStack.EMPTY : stack.copyWithCount(left);
    }
}
