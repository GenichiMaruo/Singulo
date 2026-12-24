package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.data.RuntimeLifecycle;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.machine.*;
import io.github.genichimaruo.singulo.recipe.*;
import io.github.genichimaruo.singulo.registry.SinguloRecipes;
import java.util.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RecipeIndexGameTests {
    private static final List<String> DEDICATED = List.of("tidal_spindle", "accretion_jet_forge");

    private static List<RecipeHolder<MachineRecipe>> legacyStationOrder(GameTestHelper h, String station) {
        return RecipeTweaks.adjustAll(h.getLevel().getRecipeManager().getAllRecipesFor(SinguloRecipes.MACHINE.get()))
                .stream().filter(holder -> station.equals(holder.value().station())).toList();
    }

    private static List<RecipeHolder<MachineRecipe>> legacy(GameTestHelper h, MachineType type) {
        var raw = h.getLevel().getRecipeManager().getAllRecipesFor(SinguloRecipes.MACHINE.get()).stream()
                .filter(r -> r.value().station().equals(type.id())).toList();
        var out = RecipeTweaks.adjustAll(raw);
        out.sort(Comparator.comparingInt((RecipeHolder<MachineRecipe> r) -> r.value().priority()).reversed()
                .thenComparingInt(r -> -(r.value().ingredients().size() + r.value().fluidIngredients().size()
                        + (r.value().restore().isPresent() ? 1 : 0))).thenComparing(r -> r.id().toString()));
        return out;
    }

    @GameTest(template = "empty")
    public static void indexedOrderAndValuesMatchExistingSelection(GameTestHelper h) {
        for (MachineType type : MachineType.values()) {
            var actual = MachineBlockEntity.stationRecipes(h.getLevel(), type);
            var expected = legacy(h, type);
            h.assertTrue(actual.equals(expected), "Recipe priority, values or order changed for " + type);
            h.assertTrue(MachineBlockEntity.massRecipes(h.getLevel(), type).equals(expected.stream()
                    .filter(r -> r.value().isMassRecipe()).sorted(Comparator.comparing(r -> r.id().toString())).toList()),
                    "Mass recipe order changed for " + type);
        }
        for (String station : DEDICATED) {
            var recipes = MachineRecipeIndex.inManagerOrder(h.getLevel(), station);
            h.assertTrue(!recipes.isEmpty() && recipes.equals(legacyStationOrder(h, station)), "Dedicated recipe values or order changed for " + station);
            h.assertTrue(recipes == MachineRecipeIndex.inManagerOrder(h.getLevel(), station), "Dedicated lookup rebuilt " + station);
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
        var manager = h.getLevel().getRecipeManager();
        var original = List.copyOf(manager.getRecipes());
        var kiln = MachineType.KILN;
        var template = MachineRecipeIndex.station(h.getLevel(), kiln).getFirst().value();
        int[] priorities = {Integer.MIN_VALUE, -1, 0, 1, Integer.MAX_VALUE};
        List<RecipeHolder<?>> replacements = new ArrayList<>();
        for (int p : priorities) {
            var recipe = new MachineRecipe(kiln.id(), template.stage(), template.time(), template.energy(),
                    template.ingredients(), template.fluidIngredients(), template.mass(), template.restore(),
                    template.result(), template.fluidResults(), template.minSize(), p, template.byproduct(), template.shape());
            replacements.add(new RecipeHolder<>(Singulo.id("test_priority_" + p), recipe));
        }
        try {
            manager.replaceRecipes(replacements);
            var ordered = MachineRecipeIndex.station(h.getLevel(), kiln);
            h.assertTrue(ordered.size() == priorities.length, "優先度を比較するレシピが欠けた");
            for (int i = 0; i < ordered.size(); i++) {
                int p = ordered.get(i).value().priority();
                h.assertTrue(p == priorities[priorities.length - 1 - i], "優先度が逆転した " + i + "番目が " + p);
            }
        } finally {
            manager.replaceRecipes(original);
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "recipe_reload")
    public static void indexedListsFollowReplacementAndRestoration(GameTestHelper h) {
        var manager = h.getLevel().getRecipeManager();
        var original = List.copyOf(manager.getRecipes());
        var before = MachineBlockEntity.stationRecipes(h.getLevel(), MachineType.KILN);
        h.assertTrue(!before.isEmpty(), "Missing kiln recipes");
        try {
            manager.replaceRecipes(List.of());
            h.assertTrue(MachineBlockEntity.stationRecipes(h.getLevel(), MachineType.KILN).isEmpty(), "Reload kept removed recipes");
            for (String station : DEDICATED) {
                h.assertTrue(MachineRecipeIndex.inManagerOrder(h.getLevel(), station).isEmpty(), "Reload kept removed recipes for " + station);
            }
            manager.replaceRecipes(original.reversed());
            for (String station : DEDICATED) {
                h.assertTrue(MachineRecipeIndex.inManagerOrder(h.getLevel(), station).equals(legacyStationOrder(h, station)),
                        "Dedicated controller lost the replacement manager's candidate order for " + station);
            }
        } finally { manager.replaceRecipes(original); }
        h.assertTrue(MachineBlockEntity.stationRecipes(h.getLevel(), MachineType.KILN).equals(before), "Recipes not restored");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "recipe_index_config")
    public static void indexedValuesFollowConfigurationChanges(GameTestHelper h) {
        int old = ServerConfig.TIME_CRYSTAL_GROWTH_TICKS.get();
        double oldStageTime = ServerConfig.STAGE5_TIME_MULTIPLIER.get();
        try {
            var before = MachineBlockEntity.stationRecipes(h.getLevel(), MachineType.TIME_CRYSTAL_INCUBATOR);
            var previousSpindle = MachineRecipeIndex.inManagerOrder(h.getLevel(), "tidal_spindle");
            ServerConfig.TIME_CRYSTAL_GROWTH_TICKS.set(1234);
            ServerConfig.STAGE5_TIME_MULTIPLIER.set(oldStageTime == 2.0 ? 3.0 : 2.0);
            RecipeTweaks.invalidate();
            var changed = MachineBlockEntity.stationRecipes(h.getLevel(), MachineType.TIME_CRYSTAL_INCUBATOR);
            h.assertTrue(changed != before && changed.equals(legacy(h, MachineType.TIME_CRYSTAL_INCUBATOR)), "Changed config kept old recipe values");
            h.assertTrue(changed.stream().anyMatch(r -> r.value().time() == 1234), "New growth time absent");
            var spindle = MachineRecipeIndex.inManagerOrder(h.getLevel(), "tidal_spindle");
            h.assertTrue(spindle.getFirst().value().time() != previousSpindle.getFirst().value().time(), "Cached spindle kept its previous duration");
            for (String station : DEDICATED) {
                h.assertTrue(MachineRecipeIndex.inManagerOrder(h.getLevel(), station).equals(legacyStationOrder(h, station)),
                        "Dedicated controller kept stale config values for " + station);
            }
            RuntimeLifecycle.tagsUpdated(new TagsUpdatedEvent(h.getLevel().registryAccess(), false, false));
            h.assertTrue(MachineRecipeIndex.inManagerOrder(h.getLevel(), "tidal_spindle") != spindle, "Tag rebinding kept the old recipe snapshot");
        } finally {
            ServerConfig.TIME_CRYSTAL_GROWTH_TICKS.set(old);
            ServerConfig.STAGE5_TIME_MULTIPLIER.set(oldStageTime);
            RecipeTweaks.invalidate();
        }
        h.succeed();
    }
}
