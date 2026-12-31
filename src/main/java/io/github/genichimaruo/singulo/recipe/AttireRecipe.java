package io.github.genichimaruo.singulo.recipe;

import com.google.gson.JsonObject;
import io.github.genichimaruo.singulo.android.AndroidAccessoryItem;
import io.github.genichimaruo.singulo.registry.SinguloRecipes;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;

/**
 * アンドロイド仕立て台のレシピ（1.0.0。アンドロイドの装飾と服）。並べ方は作業台の形のあるレシピと同じだが、種類が別なので
 * 作業台では作れず、ほかの mod の作業台のレシピとも重ならない。
 */
public record AttireRecipe(ShapedRecipe pattern) implements Recipe<CraftingContainer> {
    /** 枠の1辺。 */
    public static final int GRID = 3;
    /** 一覧に並べる順（頭・顔・首や背中・腰・手・服）。 */
    public static final int[] PART_ORDER = {AndroidAccessoryItem.HEAD, AndroidAccessoryItem.FACE, AndroidAccessoryItem.BACK,
            AndroidAccessoryItem.WAIST, AndroidAccessoryItem.HAND, AndroidAccessoryItem.OUTFIT};

    /** 完成品（読むだけ。使うときは写しを取る）。 */
    public ItemStack result() {
        return pattern.getResultItem(null);
    }

    /** 着ける所（装飾でない物をデータパックで足したときは -1）。 */
    public int part() {
        return result().getItem() instanceof AndroidAccessoryItem a ? a.part() : -1;
    }

    private int order() {
        for (int i = 0; i < PART_ORDER.length; i++) {
            if (PART_ORDER[i] == part()) return i;
        }
        return PART_ORDER.length;
    }

    /** 画面に出す順のレシピ。順番はサーバーとクライアントで同じになる（一覧で選んだ番号をそのまま送るため）。 */
    public static List<AttireRecipe> all(Level level) {
        return level.getRecipeManager().getAllRecipesFor(SinguloRecipes.ATTIRE.get()).stream()
                .sorted(Comparator.<AttireRecipe>comparingInt(AttireRecipe::order)
                        .thenComparingInt(r -> BuiltInRegistries.ITEM.getId(r.result().getItem()))
                        .thenComparing(AttireRecipe::getId)).toList();
    }

    /** 枠 cell（0〜8）に置く材料。小さい形は、枠の真ん中に寄せる。何も置かない所は {@link Ingredient#EMPTY}。 */
    public Ingredient at(int cell) {
        int x = cell % GRID - (GRID - pattern.getWidth()) / 2, y = cell / GRID - (GRID - pattern.getHeight()) / 2;
        return x < 0 || y < 0 || x >= pattern.getWidth() || y >= pattern.getHeight() ? Ingredient.EMPTY
                : pattern.getIngredients().get(y * pattern.getWidth() + x);
    }

    @Override
    public ResourceLocation getId() {
        return pattern.getId();
    }

    @Override
    public boolean matches(CraftingContainer input, Level level) {
        return pattern.matches(input, level);
    }

    @Override
    public ItemStack assemble(CraftingContainer input, RegistryAccess registries) {
        return result().copy();
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width >= pattern.getWidth() && height >= pattern.getHeight();
    }

    @Override
    public ItemStack getResultItem(RegistryAccess registries) {
        return result();
    }

    @Override
    public NonNullList<Ingredient> getIngredients() {
        return pattern.getIngredients();
    }

    /** レシピ本には出さない（仕立て台の画面に自前の一覧がある）。 */
    @Override
    public boolean isSpecial() {
        return true;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SinguloRecipes.ATTIRE_SERIALIZER.get();
    }

    @Override
    public RecipeType<?> getType() {
        return SinguloRecipes.ATTIRE.get();
    }

    public static final class Serializer implements RecipeSerializer<AttireRecipe> {
        private final ShapedRecipe.Serializer shaped = new ShapedRecipe.Serializer();

        @Override public AttireRecipe fromJson(ResourceLocation id, JsonObject json) { return new AttireRecipe(shaped.fromJson(id, json)); }
        @Override public AttireRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buf) { return new AttireRecipe(shaped.fromNetwork(id, buf)); }
        @Override public void toNetwork(FriendlyByteBuf buf, AttireRecipe recipe) { shaped.toNetwork(buf, recipe.pattern()); }
    }
}
