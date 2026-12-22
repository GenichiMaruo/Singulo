package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.food.FoodItems;
import io.github.genichimaruo.singulo.food.FoodPaste;
import io.github.genichimaruo.singulo.food.PrintedFood;
import io.github.genichimaruo.singulo.food.PrintedFoodItem;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;

public final class FoodItemsGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void originalFoodCartridgeCraftsAndPreservesPaste(GameTestHelper h) {
        var level = h.getLevel();
        var plate = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("steel_plate")));
        var pane = new ItemStack(Items.GLASS_PANE);
        var grid = CraftingInput.of(3, 3, List.of(ItemStack.EMPTY, plate, ItemStack.EMPTY, pane,
                new ItemStack(Items.GLASS_BOTTLE), pane.copy(), ItemStack.EMPTY,
                new ItemStack(Items.COPPER_INGOT), ItemStack.EMPTY));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow();
        var empty = recipe.value().assemble(grid, level.registryAccess());
        h.assertTrue(recipe.id().equals(SinguloFabric.id("crafting/food_cartridge"))
                && empty.is(FoodItems.CARTRIDGE) && empty.getCount() == 1 && empty.getMaxStackSize() == 16,
                "The original cartridge recipe or empty item changed");
        var cartridge = empty.copy();
        FoodPaste.set(cartridge, FoodPaste.PROTEIN, 61);
        var restored = ItemStack.parseOptional(level.registryAccess(),
                (CompoundTag) cartridge.save(level.registryAccess()));
        h.assertTrue(FoodPaste.kind(restored) == FoodPaste.PROTEIN && FoodPaste.amount(restored) == 61
                && FoodPaste.fitsSlot(restored, FoodPaste.PROTEIN) && !FoodPaste.fitsSlot(restored, FoodPaste.CARB)
                && restored.isBarVisible() && restored.getBarWidth() == 12,
                "Cartridge identity or stored paste changed after NBT round trip");
        restored.set(FoodItems.PASTE, new FoodPaste.Content(99, 100));
        h.assertTrue(FoodPaste.kind(restored) == -1 && FoodPaste.amount(restored) == 0 && !restored.isBarVisible(),
                "Invalid paste data entered color/slot selection");
        FoodPaste.set(restored, FoodPaste.PROTEIN, 0);
        h.assertTrue(ItemStack.isSameItemSameComponents(empty, restored), "Emptied cartridge no longer stacks");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void originalFoodsKeepNutritionAndRejectReprocessing(GameTestHelper h) {
        int[] nutrition = {6, 9, 8, 7, 3};
        for (var food : PrintedFood.values()) {
            var stack = new ItemStack(food.item());
            var properties = stack.get(DataComponents.FOOD);
            h.assertTrue(stack.getItem() instanceof PrintedFoodItem item && item.printedFood() == food
                    && properties != null && properties.nutrition() == nutrition[food.ordinal()]
                    && FoodPaste.kindOf(stack) == -1 && food.energy() == food.ticks() * 20 && food.voxels().length > 0,
                    "Original printed food or paste exclusion changed: " + food.id());
        }
        var protein = new ItemStack(Items.EGG);
        var carbs = new ItemStack(Items.WHEAT);
        var sweet = new ItemStack(Items.HONEYCOMB);
        h.assertTrue(FoodPaste.kindOf(protein) == FoodPaste.PROTEIN && FoodPaste.unitsOf(protein) == 2
                && FoodPaste.kindOf(carbs) == FoodPaste.CARB && FoodPaste.unitsOf(carbs) == 2
                && FoodPaste.kindOf(sweet) == FoodPaste.SWEET && FoodPaste.unitsOf(sweet) == 3
                && FoodPaste.kindOf(new ItemStack(Items.HONEY_BOTTLE)) == -1
                && FoodPaste.kindOf(new ItemStack(Items.MUSHROOM_STEW)) == -1,
                "Original ingredient tags, paste yields or container exclusion changed");
        h.succeed();
    }
}
