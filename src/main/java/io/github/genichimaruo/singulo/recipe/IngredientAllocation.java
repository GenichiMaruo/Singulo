package io.github.genichimaruo.singulo.recipe;

import io.github.genichimaruo.singulo.item.CatalystHelper;
import io.github.genichimaruo.singulo.recipe.MachineRecipe.ItemInput;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.item.ItemStack;

/**
 * 材料の候補が重なり、スロット順に取ると足りない場合だけ使う。
 * 材料とスロットを結ぶ増加路を探し、個数をまとめて移す。要求個数ぶんの反復や組合せの総当たりはしない。
 */
final class IngredientAllocation {
    private final List<ItemInput> inputs;
    private final List<ItemStack> slots;
    private final int[] remaining, toolOrder;
    /** 割り当てた個数。候補にならない組は -1。 */
    private final int[][] assigned;
    private final int[] queue, viaInput, viaSlot;

    static int available(ItemStack stack, int index, boolean board) {
        return board && index < MachineRecipe.ASSEMBLY_CELLS ? Math.min(1, stack.getCount()) : stack.getCount();
    }

    private static int demand(ItemInput part) {
        return part.uses() > 0 ? 1 : part.count();
    }

    private static boolean accepts(ItemInput part, ItemStack stack) {
        return part.uses() > 0 ? part.usesFrom(stack) > 0 : part.ingredient().test(stack);
    }

    @Nullable
    static MachineRecipe.Plan retry(List<ItemInput> inputs, int failed, List<ItemStack> slots, boolean board, int restore) {
        if (failed == 0) return null;
        // 先に割り当てた分を全部戻しても足りなければ再配分の余地がない。
        ItemInput missing = inputs.get(failed);
        long candidates = 0, total = 0;
        for (int i = 0; i < slots.size(); i++) {
            if (i == restore) continue;
            var stack = slots.get(i);
            int count = available(stack, i, board);
            total += count;
            if (count > 0 && accepts(missing, stack)) candidates += count;
        }
        if (candidates < demand(missing)) return null;
        for (ItemInput part : inputs) {
            total -= demand(part);
            if (total < 0) return null;
        }
        return new IngredientAllocation(inputs, slots, board, restore).solve(restore);
    }

    private IngredientAllocation(List<ItemInput> inputs, List<ItemStack> slots, boolean board, int restore) {
        this.inputs = inputs;
        this.slots = slots;
        int m = inputs.size(), n = slots.size();
        remaining = new int[n];
        toolOrder = new int[n];
        assigned = new int[m][n];
        queue = new int[m];
        viaInput = new int[n];
        viaSlot = new int[m];
        for (int i = 0; i < n; i++) {
            var stack = slots.get(i);
            remaining[i] = i == restore ? 0 : available(stack, i, board);
            for (int p = 0; p < m; p++) {
                if (remaining[i] == 0 || !accepts(inputs.get(p), stack)) assigned[p][i] = -1;
            }
            // 使用回数で払う材料の候補は下位の触媒から。同じティアなら元の順。
            int tier = CatalystHelper.tierOf(stack), j = i;
            while (j > 0 && tier < CatalystHelper.tierOf(slots.get(toolOrder[j - 1]))) {
                toolOrder[j] = toolOrder[j - 1];
                j--;
            }
            toolOrder[j] = i;
        }
    }

    @Nullable
    private MachineRecipe.Plan solve(int restore) {
        for (int p = 0; p < inputs.size(); p++) {
            int need = demand(inputs.get(p));
            while (need > 0) {
                int end = findSpace(p);
                if (end < 0) return null;
                int move = Math.min(need, remaining[end]);
                for (int q = viaInput[end]; q != p; q = viaInput[viaSlot[q]]) {
                    move = Math.min(move, assigned[q][viaSlot[q]]);
                }
                int slot = end;
                while (true) {
                    int q = viaInput[slot];
                    assigned[q][slot] += move;
                    if (q == p) break;
                    slot = viaSlot[q];
                    assigned[q][slot] -= move;
                }
                remaining[end] -= move;
                need -= move;
            }
        }
        int[] consume = new int[slots.size()], uses = new int[slots.size()];
        if (restore >= 0) consume[restore] = 1;
        double speed = 1;
        for (int p = 0; p < inputs.size(); p++) {
            ItemInput part = inputs.get(p);
            for (int i = 0; i < slots.size(); i++) {
                if (assigned[p][i] <= 0) continue;
                if (part.uses() == 0) {
                    consume[i] += assigned[p][i];
                } else {
                    // usesFrom が認めるのは1個のスタックのみ。この枠を材料と共用することはない。
                    uses[i] = part.usesFrom(slots.get(i));
                    if (part.tier() > 0) speed *= CatalystHelper.higherSpeed(CatalystHelper.tierOf(slots.get(i)) - part.tier());
                }
            }
        }
        return new MachineRecipe.Plan(consume, uses, restore, speed);
    }

    /** 空きに届くまで、候補のスロット → 先にその枠を使った材料 → その別候補、の順にたどる。 */
    private int findSpace(int root) {
        Arrays.fill(viaInput, -1);
        Arrays.fill(viaSlot, -1);
        queue[0] = root;
        int tail = 1;
        for (int head = 0; head < tail; head++) {
            int p = queue[head];
            boolean tool = inputs.get(p).uses() > 0;
            for (int j = 0; j < slots.size(); j++) {
                int i = tool ? toolOrder[j] : j;
                if (viaInput[i] >= 0 || assigned[p][i] < 0) continue;
                viaInput[i] = p;
                if (remaining[i] > 0) return i;
                for (int q = 0; q < root; q++) {
                    if (assigned[q][i] <= 0 || viaSlot[q] >= 0) continue;
                    viaSlot[q] = i;
                    queue[tail++] = q;
                }
            }
        }
        return -1;
    }
}
