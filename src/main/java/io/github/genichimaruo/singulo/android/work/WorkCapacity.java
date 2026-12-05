package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/** Equipment and cargo capacity, used both for a worker and for the minimum needed by one step. */
public record WorkCapacity(int skills, int slots, long fluid, long chemical) {
    private static final int MINING = 1, FELLING = 2, FISHING = 4, FARMING = 8;

    static WorkCapacity available(RuinAndroid worker) {
        return new WorkCapacity(skills(worker), worker.isWorking() ? worker.carryCapacity() : worker.freeCarry(),
                worker.fluidCapacity(), worker.chemCapacity());
    }

    static WorkCapacity required(RecipeData recipe) {
        TankLoad tanks = TankLoad.forRecipe(recipe);
        return new WorkCapacity(skills(recipe), WorkConsoleBlockEntity.peakStacks(recipe, 1), tanks.fluid(), tanks.chemical());
    }

    static WorkCapacity delivery(ItemStack target) {
        return new WorkCapacity(0, FluidSamples.liquid(target) ? 0 : 1, FluidSamples.is(target) ? 1 : 0, ChemicalSamples.is(target) ? 1 : 0);
    }

    public boolean covers(WorkCapacity needed) {
        return (skills & needed.skills) == needed.skills && slots >= needed.slots && fluid >= needed.fluid && chemical >= needed.chemical;
    }

    public static boolean coversSteps(List<WorkCapacity> workers, List<WorkCapacity> steps) {
        return !workers.isEmpty() && steps.stream().allMatch(step -> workers.stream().anyMatch(worker -> worker.covers(step)));
    }

    /** A specific upgrade hint only applies if every possible step needs that upgrade. */
    public String missingUpgradeHint(List<WorkCapacity> steps) {
        if (!steps.isEmpty()) {
            if (chemical == 0 && steps.stream().allMatch(s -> s.chemical > 0)) return "needs_chem_tank";
            if (fluid == 0 && steps.stream().allMatch(s -> s.fluid > 0)) return "needs_tank";
            int missing = ~skills;
            for (WorkCapacity step : steps) missing &= step.skills;
            if ((missing & MINING) != 0) return "needs_miner";
            if ((missing & FELLING) != 0) return "needs_feller";
            if ((missing & FISHING) != 0) return "needs_fisher";
            if ((missing & FARMING) != 0) return "needs_farmer";
        }
        return "no_suitable_step";
    }

    static boolean hasSkills(RuinAndroid worker, RecipeData recipe) {
        int needed = skills(recipe);
        return ((needed & MINING) == 0 || worker.canMine()) && ((needed & FELLING) == 0 || worker.canFell())
                && ((needed & FISHING) == 0 || worker.canFish()) && ((needed & FARMING) == 0 || worker.canFarm());
    }

    private static int skills(RuinAndroid worker) {
        return (worker.canMine() ? MINING : 0) | (worker.canFell() ? FELLING : 0)
                | (worker.canFish() ? FISHING : 0) | (worker.canFarm() ? FARMING : 0);
    }

    private static int skills(RecipeData recipe) {
        return (recipe.needsMining() ? MINING : 0) | (recipe.needsFelling() ? FELLING : 0)
                | (recipe.needsFishing() ? FISHING : 0) | (recipe.needsFarming() ? FARMING : 0);
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("skills", skills);
        tag.putInt("slots", slots);
        tag.putLong("fluid", fluid);
        tag.putLong("chemical", chemical);
        return tag;
    }

    public static WorkCapacity load(CompoundTag tag) {
        return new WorkCapacity(tag.getIntOr("skills", 0), tag.getIntOr("slots", 0), tag.getLongOr("fluid", 0L), tag.getLongOr("chemical", 0L));
    }

    /** Largest per-tank load on any leg of one craft. Each distinct liquid occupies its own tank. */
    record TankLoad(long fluid, long chemical) {
        static TankLoad forRecipe(RecipeData recipe) {
            List<ItemCount> fluids = new ArrayList<>(), chemicals = new ArrayList<>();
            for (ItemCount input : recipe.inputs()) {
                if (FluidSamples.liquid(input.item)) {
                    ItemCount.add(ChemicalSamples.is(input.item) ? chemicals : fluids, input.item, input.count);
                }
            }
            long inputFluid = 0, inputChemical = 0;
            if (recipe.processing()) {
                // Machine inputs have been unloaded before the worker collects the outputs.
                inputFluid = largest(fluids);
                inputChemical = largest(chemicals);
                fluids.clear();
                chemicals.clear();
            }
            for (ItemStack output : recipe.outputs()) {
                if (FluidSamples.liquid(output)) {
                    ItemCount.add(ChemicalSamples.is(output) ? chemicals : fluids, FluidSamples.key(output), FluidSamples.amount(output));
                }
            }
            return new TankLoad(Math.max(inputFluid, largest(fluids)), Math.max(inputChemical, largest(chemicals)));
        }

        private static long largest(List<ItemCount> loads) {
            if (loads.size() > RuinAndroid.TANKS) return Long.MAX_VALUE;
            long largest = 0;
            for (ItemCount load : loads) largest = Math.max(largest, Math.max(1, load.count));
            return largest;
        }

        long limit(RuinAndroid worker) {
            return Math.min(fluid == 0 ? Long.MAX_VALUE : worker.fluidCapacity() / fluid,
                    chemical == 0 ? Long.MAX_VALUE : worker.chemCapacity() / chemical);
        }
    }
}
