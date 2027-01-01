package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.UsesData;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/** A finite catalyst loaded from a reserve, with a persistent return queue. */
final class PortCatalystMagazine {
    static final int SUPPLY_LIMIT = 16;
    private ItemStack loaded = ItemStack.EMPTY;
    private final List<ItemStack> returns = new ArrayList<>();
    private final Runnable changed;

    PortCatalystMagazine(Runnable changed) { this.changed = changed; }
    ItemStack loaded() { return loaded.copy(); }
    static boolean accepts(ItemStack stack) { return remaining(stack) > 0; }
    private ItemStack current(Container supply, int slot) {
        return loaded.isEmpty() ? supply.getItem(slot).copyWithCount(1) : loaded;
    }
    ItemStack pooled(Container supply, int slot) {
        ItemStack first = current(supply, slot);
        if (loaded.isEmpty() || !(first.getItem() instanceof PortCatalystItem catalyst)) return first;
        ItemStack view = first.copy();
        view.set(SinguloFabric.USES, new UsesData(0, available(supply, slot), catalyst.data(first).repairs()));
        return view;
    }
    private static int remaining(ItemStack stack) {
        return stack.getItem() instanceof PortCatalystItem catalyst ? catalyst.data(stack).remaining() : 0;
    }
    private static boolean sameKind(ItemStack a, ItemStack b) {
        return !a.isEmpty() && !b.isEmpty() && a.getItem() instanceof PortCatalystItem && a.is(b.getItem());
    }
    private int available(Container supply, int slot) {
        ItemStack reserve = supply.getItem(slot);
        if (loaded.isEmpty()) return remaining(reserve);
        long total = remaining(loaded);
        if (sameKind(loaded, reserve)) total += (long) remaining(reserve) * reserve.getCount();
        return (int) Math.min(Integer.MAX_VALUE, total);
    }
    private void loadOne(Container supply, int slot) {
        ItemStack reserve = supply.getItem(slot);
        if (!accepts(reserve)) return;
        loaded = reserve.copyWithCount(1);
        supply.setItem(slot, reserve.copyWithCount(reserve.getCount() - 1));
        changed.run();
    }
    void tick(Container supply, int slot, UnaryOperator<ItemStack> exit) {
        flush(exit);
        ItemStack reserve = supply.getItem(slot);
        if (!accepts(reserve)) return;
        if (loaded.isEmpty()) { loadOne(supply, slot); return; }
        if (!sameKind(loaded, reserve)) {
            returns.add(loaded);
            loaded = ItemStack.EMPTY;
            loadOne(supply, slot);
            flush(exit);
        } else if (reserve.getCount() == 1 && reserve.getItem() instanceof PortCatalystItem c && c.data(reserve).used() > 0) {
            var into = c.data(loaded);
            int moved = Math.min(remaining(reserve), into.used());
            if (moved <= 0) return;
            restore(c, into, moved);
            ItemStack left = c.spend(reserve, moved);
            if (accepts(left)) supply.setItem(slot, left);
            else {
                supply.setItem(slot, ItemStack.EMPTY);
                returns.add(left);
            }
            changed.run();
            flush(exit);
        }
    }
    private void restore(PortCatalystItem c, UsesData into, int moved) {
        ItemStack target = loaded.copy();
        int used = into.used() - moved;
        if (used == 0 && into.max() == c.lifetime && into.repairs() == 0) {
            target.remove(SinguloFabric.USES);
            target.set(DataComponents.MAX_STACK_SIZE, SUPPLY_LIMIT);
        } else {
            target.set(SinguloFabric.USES, new UsesData(used, into.max(), into.repairs()));
            target.set(DataComponents.MAX_STACK_SIZE, 1);
        }
        loaded = target;
    }
    ItemStack spentBy(int payment, Container supply, int slot) {
        var first = current(supply, slot);
        int charge = remaining(first);
        if (payment <= 0 || payment > available(supply, slot) || charge <= 0 || payment < charge
                || !(first.getItem() instanceof PortCatalystItem c)) return ItemStack.EMPTY;
        var reserve = supply.getItem(slot);
        int extra = !loaded.isEmpty() && sameKind(first, reserve) && remaining(reserve) > 0
                ? Math.min(reserve.getCount(), (payment - charge) / remaining(reserve)) : 0;
        return new ItemStack(c.spent, 1 + extra);
    }
    boolean consume(int amount, Container supply, int slot) {
        if (amount <= 0 || available(supply, slot) < amount) return false;
        if (loaded.isEmpty()) loadOne(supply, slot);
        while (amount > 0 && loaded.getItem() instanceof PortCatalystItem c) {
            int take = Math.min(amount, remaining(loaded));
            amount -= take;
            ItemStack next = c.spend(loaded, take);
            if (accepts(next)) loaded = next;
            else {
                returns.add(next);
                loaded = ItemStack.EMPTY;
                loadOne(supply, slot);
            }
        }
        changed.run();
        return amount == 0;
    }
    void flush(UnaryOperator<ItemStack> exit) {
        boolean moved = false;
        for (int i = 0; i < returns.size(); i++) {
            ItemStack queued = returns.get(i);
            ItemStack rest = exit.apply(queued.copy());
            moved |= queued.getCount() != rest.getCount();
            if (rest.isEmpty()) returns.remove(i--);
            else returns.set(i, rest);
        }
        if (moved) changed.run();
    }
    List<ItemStack> contents() {
        List<ItemStack> out = new ArrayList<>(returns);
        if (!loaded.isEmpty()) out.add(loaded);
        return out;
    }
    ItemStack eject() {
        if (loaded.isEmpty()) return ItemStack.EMPTY;
        var out = loaded;
        loaded = ItemStack.EMPTY;
        changed.run();
        return out;
    }
    void clear() { loaded = ItemStack.EMPTY; returns.clear(); }
    CompoundTag save(HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        if (!loaded.isEmpty()) tag.put("loaded", loaded.save(registries));
        var list = new ListTag();
        for (ItemStack stack : returns) list.add(stack.save(registries));
        tag.put("returns", list);
        return tag;
    }
    void load(Tag saved, HolderLookup.Provider registries) {
        clear();
        if (saved == null) return; // Saves from before the magazine was added.
        if (!(saved instanceof CompoundTag tag)) {
            SinguloFabric.LOGGER.warn("Invalid assembler magazine tag type: {}", saved.getId());
            return;
        }
        // getCompound would turn a malformed non-compound stack into an empty one.
        Tag stack = tag.get("loaded");
        if (stack != null && !(stack instanceof CompoundTag compound && compound.isEmpty())) {
            loaded = ItemStack.parse(registries, stack)
                    .filter(PortCatalystMagazine::accepts).map(s -> s.copyWithCount(1)).orElse(ItemStack.EMPTY);
        }
        for (Tag entry : tag.getList("returns", Tag.TAG_COMPOUND))
            ItemStack.parse(registries, entry).filter(s -> !s.isEmpty()).ifPresent(returns::add);
    }
}
