package io.github.genichimaruo.singulo.machine;

import io.github.genichimaruo.singulo.recipe.MachineRecipe;
import io.github.genichimaruo.singulo.recipe.RecipeTweaks;
import io.github.genichimaruo.singulo.registry.SinguloRecipes;
import java.util.*;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;

/** Immutable station lists shared by machines and menus, rebuilt after recipe/configuration changes. */
public final class MachineRecipeIndex {
    private MachineRecipeIndex() {}
    private static final Map<RecipeManager, Snapshot> CACHE = new WeakHashMap<>();
    record Lists(List<MachineRecipe> station, List<MachineRecipe> mass,
                 List<MachineRecipe> selectable, boolean hasFree) {}
    // Values contain recipes only: never keep the weak key (or a Level) alive through the value.
    private record Snapshot(Object recipes, long revision, Map<MachineType, Lists> lists,
                            Map<String, List<MachineRecipe>> byStation) {}
    private static final Comparator<MachineRecipe> ID_ORDER = Comparator.comparing(h -> h.id().toString());
    private static final Comparator<MachineRecipe> STATION_ORDER = Comparator
            .comparingInt((MachineRecipe h) -> h.value().priority()).reversed()
            .thenComparingInt(h -> -(h.value().ingredients().size() + h.value().fluidIngredients().size()
                    + (h.value().restore().isPresent() ? 1 : 0))).thenComparing(ID_ORDER);

    static synchronized Object snapshot(Level level) { return cached(level); }

    private static Snapshot cached(Level level) {
        RecipeManager manager = level.getRecipeManager();
        Object recipes = ((io.github.genichimaruo.singulo.mixin.RecipeManagerAccess) manager).singulo$recipes();
        long revision = RecipeTweaks.revision();
        Snapshot known = CACHE.get(manager);
        if (known != null && known.recipes == recipes && known.revision == revision) return known;
        Map<String, List<MachineRecipe>> byStation = new HashMap<>();
        for (var h : RecipeTweaks.adjustAll(manager.getAllRecipesFor(SinguloRecipes.MACHINE.get())))
            byStation.computeIfAbsent(h.value().station(), k -> new ArrayList<>()).add(h);
        byStation.replaceAll((station, entries) -> List.copyOf(entries));
        Map<MachineType, Lists> lists = new EnumMap<>(MachineType.class);
        for (MachineType type : MachineType.values()) {
            var station = new ArrayList<>(byStation.getOrDefault(type.id(), List.of()));
            station.sort(STATION_ORDER);
            List<MachineRecipe> mass = new ArrayList<>(), selectable = new ArrayList<>();
            boolean hasFree = false;
            for (var h : station) {
                if (h.value().isMassRecipe()) mass.add(h);
                else if (MachineBlockEntity.isFree(h.value())) hasFree = true;
                else selectable.add(h);
            }
            mass.sort(ID_ORDER);
            selectable.sort(ID_ORDER);
            lists.put(type, new Lists(List.copyOf(station), List.copyOf(mass), List.copyOf(selectable), hasFree));
        }
        known = new Snapshot(recipes, revision, lists, byStation);
        CACHE.put(manager, known);
        return known;
    }

    static synchronized Lists lists(Level level, MachineType type) {
        return cached(level).lists.get(type);
    }

    public static List<MachineRecipe> station(Level level, MachineType type) {
        return lists(level, type).station;
    }
    public static synchronized List<MachineRecipe> mass(Level level, MachineType type) {
        return cached(level).lists.get(type).mass;
    }
    public static synchronized List<MachineRecipe> selectable(Level level, MachineType type) {
        return cached(level).lists.get(type).selectable;
    }
    public static synchronized List<MachineRecipe> rawStation(Level level, String id) {
        return cached(level).byStation.getOrDefault(id, List.of());
    }

    public static synchronized void clear() { CACHE.clear(); }
}
