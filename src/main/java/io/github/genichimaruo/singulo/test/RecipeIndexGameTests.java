package io.github.genichimaruo.singulo.test;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.GameTest;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.machine.*;
import io.github.genichimaruo.singulo.recipe.*;
import io.github.genichimaruo.singulo.registry.SinguloRecipes;
import java.util.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RecipeIndexGameTests {
    private static List<RecipeHolder<MachineRecipe>> legacy(GameTestHelper h, MachineType type) {
        var raw = h.getLevel().recipeAccess().recipeMap().byType(SinguloRecipes.MACHINE.get()).stream()
                .filter(r -> r.value().station().equals(type.id())).toList();
        var out = RecipeTweaks.adjustAll(raw);
        out.sort(Comparator.comparingInt((RecipeHolder<MachineRecipe> r) -> r.value().priority()).reversed()
                .thenComparingInt(r -> -(r.value().ingredients().size() + r.value().fluidIngredients().size()
                        + (r.value().restore().isPresent() ? 1 : 0))).thenComparing(r -> r.id().identifier().toString()));
        return out;
    }

    @GameTest(template = "empty")
    public static void indexedOrderAndValuesMatchExistingSelection(GameTestHelper h) {
        for (MachineType type : MachineType.values()) {
            var actual = MachineBlockEntity.stationRecipes(h.getLevel(), type);
            var expected = legacy(h, type);
            h.assertTrue(actual.equals(expected), "Recipe priority, values or order changed for " + type);
            h.assertTrue(MachineBlockEntity.massRecipes(h.getLevel(), type).equals(expected.stream()
                    .filter(r -> r.value().isMassRecipe()).sorted(Comparator.comparing(r -> r.id().identifier().toString())).toList()),
                    "Mass recipe order changed for " + type);
        }
        // Reuse is a correctness invariant; expensive timing comparisons are opt-in.
        var stable = MachineBlockEntity.stationRecipes(h.getLevel(), MachineType.PRECISION_ASSEMBLER);
        for (int i = 0; i < 3; i++) h.assertTrue(MachineBlockEntity.stationRecipes(h.getLevel(), MachineType.PRECISION_ASSEMBLER) == stable,
                "Repeated queries rebuild lists");
        if (Boolean.getBoolean("singulo.testBenchmarks")) {
            var type = MachineType.PRECISION_ASSEMBLER;
            var cached = MachineBlockEntity.stationRecipes(h.getLevel(), type);
            long start = System.nanoTime();
            for (int i = 0; i < 10_000; i++)
                h.assertTrue(MachineBlockEntity.stationRecipes(h.getLevel(), type) == cached, "Repeated queries rebuild lists");
            long indexed = System.nanoTime() - start;
            start = System.nanoTime();
            for (int i = 0; i < 10_000; i++) legacy(h, type);
            Singulo.LOGGER.info("SINGULO_RECIPE_INDEX_BENCH queries=10000 indexedNs={} previousNs={}", indexed, System.nanoTime() - start);
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "recipe_reload")
    public static void extremePrioritiesKeepTheirSignedOrder(GameTestHelper h) {
        var manager = h.getLevel().recipeAccess();
        var original = List.copyOf(manager.getRecipes());
        var kiln = MachineType.KILN;
        var template = MachineRecipeIndex.station(h.getLevel(), kiln).getFirst().value();
        int[] priorities = {Integer.MIN_VALUE, -1, 0, 1, Integer.MAX_VALUE};
        List<RecipeHolder<?>> replacements = new ArrayList<>();
        for (int p : priorities) {
            var recipe = new MachineRecipe(kiln.id(), template.stage(), template.time(), template.energy(),
                    template.ingredients(), template.fluidIngredients(), template.mass(), template.restore(),
                    template.result(), template.fluidResults(), template.minSize(), p, template.byproduct(), template.shape());
            replacements.add(new RecipeHolder<>(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, Singulo.id("test_priority_" + p)), recipe));
        }
        try {
            io.github.genichimaruo.singulo.test.harness.RecipeReload.replace(manager, replacements);
            var ordered = MachineRecipeIndex.station(h.getLevel(), kiln);
            h.assertTrue(ordered.size() == priorities.length, "優先度を比較するレシピが欠けた");
            for (int i = 0; i < ordered.size(); i++) {
                int p = ordered.get(i).value().priority();
                h.assertTrue(p == priorities[priorities.length - 1 - i], "優先度が逆転した " + i + "番目が " + p);
            }
        } finally {
            io.github.genichimaruo.singulo.test.harness.RecipeReload.replace(manager, original);
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "recipe_reload")
    public static void indexedListsFollowReplacementAndRestoration(GameTestHelper h) {
        var manager = h.getLevel().recipeAccess();
        var original = List.copyOf(manager.getRecipes());
        var before = MachineBlockEntity.stationRecipes(h.getLevel(), MachineType.KILN);
        h.assertTrue(!before.isEmpty(), "Missing kiln recipes");
        try {
            io.github.genichimaruo.singulo.test.harness.RecipeReload.replace(manager, List.of());
            h.assertTrue(MachineBlockEntity.stationRecipes(h.getLevel(), MachineType.KILN).isEmpty(), "Reload kept removed recipes");
        } finally { io.github.genichimaruo.singulo.test.harness.RecipeReload.replace(manager, original); }
        h.assertTrue(MachineBlockEntity.stationRecipes(h.getLevel(), MachineType.KILN).equals(before), "Recipes not restored");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "recipe_index_config")
    public static void indexedValuesFollowConfigurationChanges(GameTestHelper h) {
        int old = ServerConfig.TIME_CRYSTAL_GROWTH_TICKS.get();
        try {
            var before = MachineBlockEntity.stationRecipes(h.getLevel(), MachineType.TIME_CRYSTAL_INCUBATOR);
            ServerConfig.TIME_CRYSTAL_GROWTH_TICKS.set(1234);
            RecipeTweaks.invalidate();
            var changed = MachineBlockEntity.stationRecipes(h.getLevel(), MachineType.TIME_CRYSTAL_INCUBATOR);
            h.assertTrue(changed != before && changed.equals(legacy(h, MachineType.TIME_CRYSTAL_INCUBATOR)), "Changed config kept old recipe values");
            h.assertTrue(changed.stream().anyMatch(r -> r.value().time() == 1234), "New growth time absent");
        } finally {
            ServerConfig.TIME_CRYSTAL_GROWTH_TICKS.set(old);
            RecipeTweaks.invalidate();
        }
        h.succeed();
    }
}
