package io.github.genichimaruo.singulo.compat.jei;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.work.FluidSamples;
import io.github.genichimaruo.singulo.android.work.WorkConsoleMenu;
import io.github.genichimaruo.singulo.machine.MachineMenu;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.platform.fluids.FluidStack;
import io.github.genichimaruo.singulo.tailor.TailoringTableMenu;
import java.util.ArrayList;
import mezz.jei.api.fabric.ingredients.fluids.IJeiFluidIngredient;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;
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
        return verifySecret(unlocked);
    }

    static int verifySecret(boolean unlocked) {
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

    /** Exercise the registered handlers with JEI's real slots, then wait for the authoritative server update. */
    @SuppressWarnings("removal")
    public static void transfer(AbstractContainerMenu menu) {
        if (menu instanceof TailoringTableMenu table) {
            Rc2JeiAttire.transfer(table);
            return;
        }
        var runtime = JeiSearch.runtime;
        boolean console = menu instanceof WorkConsoleMenu;
        var type = console ? MachineType.KILN : ((MachineMenu) menu).type();
        var id = Singulo.id(console ? "kiln/steel_ingot_from_oxygen" : "compressor/gravel_from_cobblestone");
        var manager = runtime.getRecipeManager();
        var recipes = SinguloJeiPlugin.TYPES.get(type);
        var category = manager.getRecipeCategory(recipes);
        var recipe = manager.createRecipeLookup(recipes).get()
                .filter(r -> id.equals(SinguloJeiPlugin.RECIPE_IDS.get(r))).findFirst().orElseThrow();
        var layout = manager.createRecipeLayoutDrawable(category, recipe,
                runtime.getJeiHelpers().getFocusFactory().getEmptyFocusGroup()).orElseThrow();
        var slots = layout.getRecipeSlotsView();
        if (console && slots.getSlotViews(RecipeIngredientRole.INPUT).stream()
                .flatMap(slot -> slot.getDisplayedIngredient().stream())
                .noneMatch(value -> value.getIngredient() instanceof IJeiFluidIngredient fluid
                        && fluid.getAmount() == 250 * FluidStack.MB
                        && Singulo.id("oxygen").equals(BuiltInRegistries.FLUID.getKey(fluid.getFluidVariant().getFluid())))) {
            throw new IllegalStateException("JEI did not display the 250 mB oxygen ingredient");
        }
        var handler = runtime.getRecipeTransferManager().getRecipeTransferHandler(menu, category).orElseThrow();
        for (boolean apply : new boolean[] {false, true}) {
            var error = handler.transferRecipe(menu, recipe, slots, Minecraft.getInstance().player, false, apply);
            if (error != null) throw new IllegalStateException("JEI transfer of " + id + " failed: " + error.getType());
        }
    }

    public static boolean transferred(AbstractContainerMenu menu) {
        if (menu instanceof MachineMenu machine) {
            var stack = machine.transferStack(0);
            return stack.is(Items.COBBLESTONE) && stack.getCount() == 1
                    && Minecraft.getInstance().player.getInventory().countItem(Items.COBBLESTONE) == 0;
        }
        if (menu instanceof TailoringTableMenu table) return Rc2JeiAttire.transferred(table);
        var console = (WorkConsoleMenu) menu;
        var result = console.getSlot(WorkConsoleMenu.SLOT_RESULT);
        if (!console.processing() || !result.isActive() || result.getItem().getCount() != 2
                || !Singulo.id("steel_ingot").equals(BuiltInRegistries.ITEM.getKey(result.getItem().getItem()))) return false;
        for (int index = WorkConsoleMenu.SLOT_GRID; index < WorkConsoleMenu.SLOT_RESULT; ++index) {
            var slot = console.getSlot(index);
            var sample = FluidSamples.fluid(slot.getItem());
            if (slot.isActive() && sample.getAmount() == 250
                    && Singulo.id("oxygen").equals(BuiltInRegistries.FLUID.getKey(sample.getFluid()))) return true;
        }
        return false;
    }
}
