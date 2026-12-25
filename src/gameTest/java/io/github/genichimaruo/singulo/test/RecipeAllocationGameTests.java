package io.github.genichimaruo.singulo.test;

import com.mojang.logging.LogUtils;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.recipe.MachineRecipe;
import io.github.genichimaruo.singulo.recipe.MachineRecipe.ItemInput;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RecipeAllocationGameTests {
    private static MachineRecipe recipe(ItemInput... parts) {
        return new MachineRecipe("singularity_encapsulator", 2, 20, 10, List.of(parts), List.of(), Optional.empty(),
                Optional.empty(), new ItemStack(Items.DIAMOND), List.of(), 0, 0, ItemStack.EMPTY);
    }

    private static ItemInput count(int n, Item... items) {
        return new ItemInput(Ingredient.of(items), n, 0);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void restoreReservesTheOnlyEligibleAlternative(GameTestHelper h) {
        var restore = Ingredient.of(Items.IRON_INGOT, Items.GOLD_INGOT);
        var r = new MachineRecipe("singularity_encapsulator", 2, 20, 10, List.of(count(1, Items.IRON_INGOT)),
                List.of(), Optional.empty(), Optional.of(restore), new ItemStack(Items.DIAMOND), List.of(), 0, 0, ItemStack.EMPTY);
        var slots = List.of(new ItemStack(Items.IRON_INGOT), new ItemStack(Items.GOLD_INGOT));
        var plan = r.plan(slots);
        h.assertTrue(plan != null && plan.restoreSlot() == 1 && Arrays.equals(plan.consume(), new int[]{1, 1}),
                "修復対象にできる金を残して鉄の材料が不足した");
        h.assertTrue(r.plan(slots.subList(0, 1)) == null, "修復対象そのものを材料にも使えた");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void threeOverlappingInputsMatchAllPermutations(GameTestHelper h) {
        Item[] items = {Items.IRON_INGOT, Items.GOLD_INGOT, Items.COPPER_INGOT};
        var slots = List.of(new ItemStack(items[0]), new ItemStack(items[1]), new ItemStack(items[2]));
        ItemInput[] inputs = new ItemInput[8];
        for (int mask = 1; mask < 8; mask++) {
            var matches = new java.util.ArrayList<Item>();
            for (int i = 0; i < 3; i++) if ((mask & (1 << i)) != 0) matches.add(items[i]);
            inputs[mask] = count(1, matches.toArray(Item[]::new));
        }
        int[][] orders = {{1, 2, 4}, {1, 4, 2}, {2, 1, 4}, {2, 4, 1}, {4, 1, 2}, {4, 2, 1}};
        for (int a = 1; a < 8; a++) for (int b = 1; b < 8; b++) for (int c = 1; c < 8; c++) {
            boolean possible = false;
            for (int[] order : orders) {
                if ((a & order[0]) != 0 && (b & order[1]) != 0 && (c & order[2]) != 0) possible = true;
            }
            var plan = recipe(inputs[a], inputs[b], inputs[c]).plan(slots);
            h.assertTrue((plan != null) == possible && (plan == null || Arrays.equals(plan.consume(), new int[]{1, 1, 1})),
                    "全順列との不一致 " + a + "/" + b + "/" + c);
        }
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void splitStacksRespectAllSubsetCapacities(GameTestHelper h) {
        Item[] items = {Items.IRON_INGOT, Items.GOLD_INGOT, Items.COPPER_INGOT};
        int[] counts = {3, 1, 2};
        var slots = List.of(new ItemStack(items[0], counts[0]), new ItemStack(items[1], counts[1]),
                new ItemStack(items[2], counts[2]));
        ItemInput[] inputs = new ItemInput[8];
        for (int mask = 1; mask < 8; mask++) {
            var matches = new java.util.ArrayList<Item>();
            for (int i = 0; i < 3; i++) if ((mask & (1 << i)) != 0) matches.add(items[i]);
            inputs[mask] = count(2, matches.toArray(Item[]::new));
        }
        for (int a = 1; a < 8; a++) for (int b = 1; b < 8; b++) for (int c = 1; c < 8; c++) {
            // Hallの条件。どの材料の集合についても、その候補の総数が要求量に足りる必要がある。
            boolean possible = true;
            for (int subset = 1; subset < 8; subset++) {
                int mask = ((subset & 1) != 0 ? a : 0) | ((subset & 2) != 0 ? b : 0) | ((subset & 4) != 0 ? c : 0);
                int capacity = 0;
                for (int i = 0; i < 3; i++) if ((mask & (1 << i)) != 0) capacity += counts[i];
                if (capacity < 2 * Integer.bitCount(subset)) possible = false;
            }
            var plan = recipe(inputs[a], inputs[b], inputs[c]).plan(slots);
            h.assertTrue((plan != null) == possible && (plan == null || Arrays.equals(plan.consume(), counts)),
                    "個数制約との不一致 " + a + "/" + b + "/" + c);
        }
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void reallocatedIngredientsStillPreferTheLowestCatalyst(GameTestHelper h) {
        var low = BuiltInRegistries.ITEM.get(Singulo.id("muon_catalyst"));
        var high = BuiltInRegistries.ITEM.get(Singulo.id("bose_condensate_catalyst"));
        var tool = new ItemInput(Ingredient.of(low), 1, 10, 2);
        var r = recipe(tool, count(1, Items.IRON_INGOT, Items.GOLD_INGOT), count(1, Items.IRON_INGOT));
        var slots = List.of(new ItemStack(high), new ItemStack(low), new ItemStack(Items.IRON_INGOT), new ItemStack(Items.GOLD_INGOT));
        var plan = r.plan(slots);
        h.assertTrue(plan != null && plan.speed() == 1 && plan.uses()[0] == 0 && plan.uses()[1] == 10,
                "再配分で使える下位触媒があるのに上位を消費した");
        var upgraded = r.plan(List.of(slots.get(0), slots.get(2), slots.get(3)));
        h.assertTrue(upgraded != null && upgraded.speed() == 1.25 && upgraded.uses()[0] == 8,
                "再配分で上位触媒の速度・消費が変わった");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void toolCannotAlsoPayItsOwnMaterialCost(GameTestHelper h) {
        var whole = count(1, Items.ECHO_SHARD);
        var use = new ItemInput(Ingredient.of(Items.ECHO_SHARD), 1, 1);
        var one = List.of(new ItemStack(Items.ECHO_SHARD));
        var two = List.of(one.get(0), one.get(0).copy());
        for (var r : List.of(recipe(whole, use), recipe(use, whole))) {
            h.assertTrue(r.plan(one) == null && r.unorderedAssemblyPlan(one) == null, "同じ1個で材料と使用回数を両方払えた");
            var plan = r.plan(two);
            h.assertTrue(plan != null && Arrays.stream(plan.consume()).sum() == 1 && Arrays.stream(plan.uses()).sum() == 1
                    && plan.consume()[0] != plan.uses()[0], "2個に分けた支払いにならない");
        }
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void broadMaterialLeavesTheOnlyWorkingToolFree(GameTestHelper h) {
        var either = count(1, Items.ECHO_SHARD, Items.IRON_INGOT);
        var use = new ItemInput(Ingredient.of(Items.ECHO_SHARD), 1, 1);
        var plan = recipe(either, use).plan(List.of(new ItemStack(Items.ECHO_SHARD), new ItemStack(Items.IRON_INGOT)));
        h.assertTrue(plan != null && plan.consume()[1] == 1 && plan.consume()[0] == 0 && plan.uses()[0] == 1,
                "使用回数を払うエコーの欠片を鉄の代わりに消費した");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void overlappingMaterialsCanMoveAcrossMultipleSlots(GameTestHelper h) {
        var r = recipe(count(3, Items.IRON_INGOT, Items.GOLD_INGOT), count(2, Items.GOLD_INGOT, Items.COPPER_INGOT),
                count(2, Items.IRON_INGOT));
        var slots = List.of(new ItemStack(Items.IRON_INGOT, 3), new ItemStack(Items.GOLD_INGOT, 3), new ItemStack(Items.COPPER_INGOT, 1));
        var plan = r.plan(slots);
        h.assertTrue(plan != null && Arrays.equals(plan.consume(), new int[]{3, 3, 1}), "複数の候補がある材料を再配分できない");
        h.assertTrue(r.plan(slots.subList(0, 2)) == null, "総量が不足しても作れた");
        h.assertTrue(r.unorderedAssemblyPlan(slots) == null, "組立の1マスを複数個分に使えた");
        h.assertTrue(slots.get(0).getCount() == 3 && io.github.genichimaruo.singulo.compat.Legacy.last(slots).getCount() == 1, "見積もりが入力を書き換えた");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void recipePlanningKeepsSlotOrderAndLargeCounts(GameTestHelper h) {
        var r = recipe(count(2, Items.IRON_INGOT, Items.GOLD_INGOT), count(1, Items.COPPER_INGOT));
        var slots = List.of(new ItemStack(Items.IRON_INGOT, 2), new ItemStack(Items.GOLD_INGOT, 4),
                new ItemStack(Items.COPPER_INGOT), ItemStack.EMPTY);
        var miss = recipe(count(1, Items.DIAMOND));
        var huge = recipe(count(Integer.MAX_VALUE, Items.IRON_INGOT));
        h.assertTrue(Arrays.equals(r.plan(slots).consume(), new int[]{2, 0, 1, 0}), "従来の優先スロットが変わった");
        h.assertTrue(huge.plan(slots) == null && miss.plan(slots) == null, "足りない材料がそろった扱いになった");
        if (Boolean.getBoolean("singulo.testBenchmarks")) {
            var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            for (int round = -3; round < 5; round++) {
                long before = threads.getCurrentThreadAllocatedBytes();
                long start = System.nanoTime();
                for (int i = 0; i < 32768; i++) {
                    if (r.plan(slots).consume()[2] != 1 || miss.plan(slots) != null) h.fail("計測中に材料の判定が変わった");
                }
                long nanos = System.nanoTime() - start;
                long bytes = threads.getCurrentThreadAllocatedBytes() - before;
                if (round >= 0) LogUtils.getLogger().info("SINGULO_BENCH ingredient_plan hit + miss x 32768, {} us, {} bytes",
                        nanos / 1000, bytes);
            }
        }
        h.succeed();
    }
}
