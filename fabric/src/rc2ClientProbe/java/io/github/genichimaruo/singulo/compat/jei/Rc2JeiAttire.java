package io.github.genichimaruo.singulo.compat.jei;

import io.github.genichimaruo.singulo.recipe.AttireRecipe;
import io.github.genichimaruo.singulo.tailor.TailoringTableMenu;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import org.slf4j.LoggerFactory;

/** The tailoring table in JEI: every outfit is listed, and one transfer fills the grid on the server. */
public final class Rc2JeiAttire {
    private Rc2JeiAttire() {}

    /** The last recipe is an outfit, so its position in the list also has to agree on both sides. */
    private static RecipeHolder<AttireRecipe> sample(Level level) {
        return AttireRecipe.all(level).getLast();
    }

    public static List<ItemStack> materials(Level level) {
        var items = new ArrayList<ItemStack>();
        for (int cell = 0; cell < AttireRecipe.GRID * AttireRecipe.GRID; cell++) {
            var material = sample(level).value().at(cell);
            if (!material.isEmpty()) items.add(material.getItems()[0].copyWithCount(1));
        }
        return items;
    }

    @SuppressWarnings("removal")
    static void transfer(TailoringTableMenu menu) {
        var runtime = JeiSearch.runtime;
        var player = Minecraft.getInstance().player;
        var all = AttireRecipe.all(player.level());
        var manager = runtime.getRecipeManager();
        var listed = manager.createRecipeLookup(AttireRecipeCategory.TYPE).get().map(RecipeHolder::id).toList();
        if (all.isEmpty() || listed.size() != all.size() || !all.stream().map(RecipeHolder::id).allMatch(listed::contains)) {
            throw new IllegalStateException("JEI lists " + listed.size() + " of " + all.size() + " outfits");
        }
        var category = manager.getRecipeCategory(AttireRecipeCategory.TYPE);
        var handler = runtime.getRecipeTransferManager().getRecipeTransferHandler(menu, category).orElseThrow();
        var focus = runtime.getJeiHelpers().getFocusFactory().getEmptyFocusGroup();
        // Lay out every recipe, then transfer only the one whose materials the player carries.
        for (var recipe : all) {
            var slots = manager.createRecipeLayoutDrawable(category, recipe, focus).orElseThrow().getRecipeSlotsView();
            if (!recipe.equals(sample(player.level()))) continue;
            for (boolean apply : new boolean[] {false, true}) {
                var error = handler.transferRecipe(menu, recipe, slots, player, false, apply);
                if (error != null) throw new IllegalStateException("JEI transfer of " + recipe.id() + " failed: " + error.getType());
            }
        }
        LoggerFactory.getLogger(Rc2JeiAttire.class).info("SINGULO_RC2_JEI_ATTIRE_OK listed={}", listed.size());
    }

    static boolean transferred(TailoringTableMenu menu) {
        var recipe = sample(Minecraft.getInstance().player.level()).value();
        for (int cell = 0; cell < AttireRecipe.GRID * AttireRecipe.GRID; cell++) {
            var stack = menu.getSlot(cell).getItem();
            var material = recipe.at(cell);
            if (material.isEmpty() ? !stack.isEmpty() : !material.test(stack) || stack.getCount() != 1) return false;
        }
        return ItemStack.matches(menu.getSlot(TailoringTableMenu.RESULT).getItem(), recipe.result());
    }
}
