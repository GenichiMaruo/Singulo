package io.github.genichimaruo.singulo.tailor;

import io.github.genichimaruo.singulo.recipe.AttireRecipe;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import org.jspecify.annotations.Nullable;

/**
 * 一覧やJEIで選んだ装飾の材料を、持ち物から枠へ並べる手順。写しの上で最後まで並べてみて、できたときだけ {@link #apply} で移す。
 * 枠にあった物は先に持ち物へ戻す（戻しきれなければ並べない）ので、物が減ったり、こぼれたりしない。
 */
public record TailoringPlan(List<ItemStack> inventory, List<ItemStack> grid) {
    /** 使う持ち物は、防具と盾を除いた36枠。 */
    private static final int MAIN = Inventory.INVENTORY_SIZE;

    /** 並べた結果。材料が足りない・枠の物を戻せないなら null。max なら作れるだけ、そうでなければ1回分（同じ物を並べてあれば1回分足す）。 */
    @Nullable
    public static TailoringPlan of(Container table, Inventory from, AttireRecipe recipe, boolean max) {
        List<ItemStack> grid = new ArrayList<>(), inventory = new ArrayList<>();
        for (int i = 0; i < TailoringTableBlockEntity.SLOTS; i++) grid.add(table.getItem(i));
        for (int i = 0; i < MAIN; i++) inventory.add(from.getItem(i).copy());
        int sets = max ? Integer.MAX_VALUE : 1;
        if (!max && recipe.pattern().matches(CraftingInput.of(AttireRecipe.GRID, AttireRecipe.GRID, grid))) {
            sets += grid.stream().filter(s -> !s.isEmpty()).mapToInt(ItemStack::getCount).min().orElse(0);
        }
        for (ItemStack stack : grid) {
            if (!insert(inventory, stack.copy())) return null;
        }
        // 受け付ける物が少ない材料から決める（どの色でもよい羊毛が、決まった色の染料などを先に取らないように）
        int[] cells = IntStream.range(0, TailoringTableBlockEntity.SLOTS).filter(c -> !recipe.at(c).isEmpty()).boxed()
                .sorted(java.util.Comparator.comparingLong(c -> recipe.at(c).orElseThrow().items().count())).mapToInt(Integer::intValue).toArray();
        ItemStack[] placed = new ItemStack[TailoringTableBlockEntity.SLOTS];
        java.util.Arrays.fill(placed, ItemStack.EMPTY);
        int done = 0;
        while (done < sets && addSet(inventory, placed, recipe, cells)) done++;
        return done == 0 || !max && done < sets ? null : new TailoringPlan(inventory, List.of(placed));
    }

    /** 枠の物をすべて持ち物へ戻す。戻しきれないなら null。 */
    @Nullable
    static TailoringPlan clear(Container table, Inventory to) {
        List<ItemStack> inventory = new ArrayList<>();
        for (int i = 0; i < MAIN; i++) inventory.add(to.getItem(i).copy());
        for (int i = 0; i < TailoringTableBlockEntity.SLOTS; i++) {
            if (!insert(inventory, table.getItem(i).copy())) return null;
        }
        return new TailoringPlan(inventory, java.util.Collections.nCopies(TailoringTableBlockEntity.SLOTS, ItemStack.EMPTY));
    }

    /** 1回分を足す。足りなければ何も変えずに false。 */
    private static boolean addSet(List<ItemStack> inventory, ItemStack[] placed, AttireRecipe recipe, int[] cells) {
        int[] source = new int[cells.length];
        int taken = 0;
        for (; taken < cells.length; taken++) {
            ItemStack now = placed[cells[taken]];
            int slot = now.isEmpty() ? most(inventory, recipe.at(cells[taken]).orElseThrow())
                    : now.getCount() < now.getMaxStackSize() ? same(inventory, now) : -1;
            if (slot < 0) break;
            source[taken] = slot;
            ItemStack one = inventory.get(slot).split(1);
            if (now.isEmpty()) placed[cells[taken]] = one;
            else now.grow(1);
        }
        if (taken == cells.length) return cells.length > 0;
        while (--taken >= 0) {
            ItemStack back = placed[cells[taken]].split(1);
            ItemStack slot = inventory.get(source[taken]);
            if (slot.isEmpty()) inventory.set(source[taken], back);
            else slot.grow(1);
        }
        return false;
    }

    /** 材料に合う物のうち、いちばん多く持っている種類の枠。なければ -1。 */
    private static int most(List<ItemStack> inventory, Ingredient ingredient) {
        int best = -1, amount = 0;
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack stack = inventory.get(i);
            if (stack.isEmpty() || !ingredient.test(stack)) continue;
            int total = inventory.stream().filter(s -> ItemStack.isSameItemSameComponents(s, stack)).mapToInt(ItemStack::getCount).sum();
            if (total > amount) {
                best = i;
                amount = total;
            }
        }
        return best;
    }

    private static int same(List<ItemStack> inventory, ItemStack wanted) {
        for (int i = 0; i < inventory.size(); i++) {
            if (!inventory.get(i).isEmpty() && ItemStack.isSameItemSameComponents(inventory.get(i), wanted)) return i;
        }
        return -1;
    }

    private static boolean insert(List<ItemStack> inventory, ItemStack stack) {
        for (ItemStack slot : inventory) {
            if (stack.isEmpty()) return true;
            if (slot.isEmpty() || !ItemStack.isSameItemSameComponents(slot, stack)) continue;
            int moved = Math.min(stack.getCount(), slot.getMaxStackSize() - slot.getCount());
            if (moved <= 0) continue;
            slot.grow(moved);
            stack.shrink(moved);
        }
        for (int i = 0; i < inventory.size() && !stack.isEmpty(); i++) {
            if (inventory.get(i).isEmpty()) {
                inventory.set(i, stack.split(stack.getMaxStackSize()));
            }
        }
        return stack.isEmpty();
    }

    public void apply(Container table, Inventory to) {
        for (int i = 0; i < MAIN; i++) to.setItem(i, inventory.get(i));
        for (int i = 0; i < grid.size(); i++) table.setItem(i, grid.get(i));
        to.setChanged();
    }
}
