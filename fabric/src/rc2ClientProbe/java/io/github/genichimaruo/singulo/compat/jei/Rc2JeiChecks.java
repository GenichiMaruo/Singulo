package io.github.genichimaruo.singulo.compat.jei;

import io.github.genichimaruo.singulo.android.work.FluidSamples;
import io.github.genichimaruo.singulo.machine.MachineMenu;
import io.github.genichimaruo.singulo.platform.fluids.FluidStack;
import java.util.ArrayList;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import org.slf4j.LoggerFactory;

/** Loaded only in a run with JEI. Query the player's JEI index as well as Singulo's client state. */
public final class Rc2JeiChecks {
    private Rc2JeiChecks() {}

    public static boolean ready() {
        return JeiSearch.runtime != null;
    }

    public static int verifyRecipes(boolean unlocked) {
        if (!unlocked) verifyFluidSamples();
        var recipes = JeiSearch.runtime.getRecipeManager();
        int checked = 0;
        for (var entry : SinguloJeiPlugin.SECRET) {
            if (!entry.result().equals("android_memory_scythe")) continue;
            var recipe = entry.recipe();
            if (recipes.createRecipeLookup(entry.type()).includeHidden().get().noneMatch(recipe::equals)) {
                throw new IllegalStateException("JEI did not register " + entry.result());
            }
            boolean visible = recipes.createRecipeLookup(entry.type()).get().anyMatch(recipe::equals);
            if (visible != unlocked) {
                throw new IllegalStateException("JEI " + entry.result() + " visible=" + visible + " after unlock=" + unlocked);
            }
            checked++;
        }
        if (checked == 0) throw new IllegalStateException("JEI secret recipe list empty");
        return SinguloJeiPlugin.RECIPE_IDS.size();
    }

    /** Use JEI's actual Fabric ingredient type and a mixed recipe, not just a number conversion. */
    private static void verifyFluidSamples() {
        var fluids = JeiSearch.runtime.getJeiHelpers().getPlatformFluidHelper();
        var water = FluidVariant.of(Fluids.WATER).getRegistryEntry();
        long mb = FluidStack.MB;
        if (mb != 81 || fluids.bucketVolume() != 1000 * mb) {
            throw new IllegalStateException("JEI and Singulo use different fluid units");
        }
        var samples = new ArrayList<ItemStack>();
        if (!WorkConsoleTransferHandler.addSample(samples, new ItemStack(Items.IRON_INGOT)) || samples.size() != 1) {
            throw new IllegalStateException("JEI item sample missing");
        }
        for (long amount : new long[] {1, mb - 1, mb + 1, (Integer.MAX_VALUE + 1L) * mb}) {
            var ingredient = fluids.create(water, amount);
            if (WorkConsoleTransferHandler.addSample(samples, ingredient) || samples.size() != 1) {
                throw new IllegalStateException("JEI accepted an inexact fluid sample of " + amount + " droplets");
            }
        }
        for (int amount : new int[] {1, 1000, Integer.MAX_VALUE}) {
            var ingredient = fluids.create(water, amount * mb);
            if (!WorkConsoleTransferHandler.addSample(samples, ingredient) || samples.size() != 2) {
                throw new IllegalStateException("JEI rejected " + amount + " mB");
            }
            var sample = FluidSamples.fluid(samples.removeLast());
            if (!sample.is(Fluids.WATER) || sample.getAmount() != amount) {
                throw new IllegalStateException("Wrong JEI sample for " + amount + " mB of water");
            }
        }
        LoggerFactory.getLogger(Rc2JeiChecks.class).info("SINGULO_RC2_JEI_FLUID_OK exact=3 rejected=4");
    }

    public static void verifyTransfer(MachineMenu menu) {
        var runtime = JeiSearch.runtime;
        var category = runtime.getRecipeManager().getRecipeCategory(SinguloJeiPlugin.TYPES.get(menu.type()));
        if (category == null || runtime.getRecipeTransferManager().getRecipeTransferHandler(menu, category).isEmpty()) {
            throw new IllegalStateException("JEI transfer handler missing for " + menu.type());
        }
    }
}
