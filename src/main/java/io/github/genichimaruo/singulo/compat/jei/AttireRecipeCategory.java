package io.github.genichimaruo.singulo.compat.jei;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.recipe.AttireRecipe;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;

/** アンドロイド仕立て台のレシピの分類（アンドロイドの装飾と服）。3×3 の枠 → 矢印 → 完成品。 */
final class AttireRecipeCategory implements IRecipeCategory<RecipeHolder<AttireRecipe>> {
    @SuppressWarnings({"unchecked", "rawtypes"})
    static final RecipeType<RecipeHolder<AttireRecipe>> TYPE =
            new RecipeType<>(Singulo.id("android_attire"), (Class) RecipeHolder.class);
    private static final int ARROW_X = 60, RESULT_X = 88, MIDDLE = 19;

    private final IDrawable icon, slot;

    AttireRecipeCategory(IGuiHelper helper) {
        icon = helper.createDrawableItemStack(new ItemStack(SinguloBlocks.ANDROID_TAILORING_TABLE.get()));
        slot = helper.getSlotDrawable();
    }

    @Override public RecipeType<RecipeHolder<AttireRecipe>> getRecipeType() { return TYPE; }
    @Override public Component getTitle() { return Component.translatable("block.singulo.android_tailoring_table"); }
    @Override public IDrawable getIcon() { return icon; }
    @Override public int getWidth() { return RESULT_X + 18; }
    @Override public int getHeight() { return 54; }

    @Override
    public Identifier getRegistryName(RecipeHolder<AttireRecipe> recipe) {
        return recipe.id().identifier();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, RecipeHolder<AttireRecipe> recipe, IFocusGroup focuses) {
        for (int i = 0; i < AttireRecipe.GRID * AttireRecipe.GRID; i++) {
            var cell = builder.addSlot(RecipeIngredientRole.INPUT, 1 + i % AttireRecipe.GRID * 18, 1 + i / AttireRecipe.GRID * 18)
                    .setBackground(slot, -1, -1);
            recipe.value().at(i).ifPresent(cell::add);
        }
        builder.addSlot(RecipeIngredientRole.OUTPUT, RESULT_X, MIDDLE).setBackground(slot, -1, -1).addItemStack(recipe.value().result());
    }

    @Override
    public void draw(RecipeHolder<AttireRecipe> recipe, IRecipeSlotsView view, GuiGraphicsExtractor g, double mouseX, double mouseY) {
        // 装置の分類と同じ形の矢印（22×16、先がとがる）
        g.fill(ARROW_X, MIDDLE + 6, ARROW_X + 16, MIDDLE + 10, 0xFF8B95A0);
        for (int k = 0; k < 8; k++) {
            g.fill(ARROW_X + 14 + k, MIDDLE + k, ARROW_X + 15 + k, MIDDLE + 16 - k, 0xFF8B95A0);
        }
    }
}
