package io.github.genichimaruo.singulo.recipe;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.genichimaruo.singulo.android.AndroidAccessoryItem;
import io.github.genichimaruo.singulo.registry.SinguloRecipes;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.level.Level;

/**
 * アンドロイド仕立て台のレシピ（1.0.0。アンドロイドの装飾と服）。並べ方は作業台の形のあるレシピと同じだが、種類が別なので
 * 作業台では作れず、ほかの mod の作業台のレシピとも重ならない。
 */
public record AttireRecipe(ShapedRecipePattern pattern, ItemStack result) implements Recipe<CraftingInput> {
    /** 枠の1辺。 */
    public static final int GRID = 3;
    /** 一覧に並べる順（頭・顔・首や背中・腰・手・服）。 */
    public static final int[] PART_ORDER = {AndroidAccessoryItem.HEAD, AndroidAccessoryItem.FACE, AndroidAccessoryItem.BACK,
            AndroidAccessoryItem.WAIST, AndroidAccessoryItem.HAND, AndroidAccessoryItem.OUTFIT};

    /** 着ける所（装飾でない物をデータパックで足したときは -1）。 */
    public int part() {
        return result.getItem() instanceof AndroidAccessoryItem a ? a.part() : -1;
    }

    private int order() {
        for (int i = 0; i < PART_ORDER.length; i++) {
            if (PART_ORDER[i] == part()) return i;
        }
        return PART_ORDER.length;
    }

    /** 画面に出す順のレシピ。順番はサーバーとクライアントで同じになる（一覧で選んだ番号をそのまま送るため）。 */
    public static List<RecipeHolder<AttireRecipe>> all(Level level) {
        return level.getRecipeManager().getAllRecipesFor(SinguloRecipes.ATTIRE.get()).stream()
                .sorted(Comparator.<RecipeHolder<AttireRecipe>>comparingInt(h -> h.value().order())
                        .thenComparingInt(h -> BuiltInRegistries.ITEM.getId(h.value().result().getItem()))
                        .thenComparing(RecipeHolder::id)).toList();
    }

    /** 枠 cell（0〜8）に置く材料。小さい形は、枠の真ん中に寄せる。何も置かない所は {@link Ingredient#EMPTY}。 */
    public Ingredient at(int cell) {
        int x = cell % GRID - (GRID - pattern.width()) / 2, y = cell / GRID - (GRID - pattern.height()) / 2;
        return x < 0 || y < 0 || x >= pattern.width() || y >= pattern.height() ? Ingredient.EMPTY
                : pattern.ingredients().get(y * pattern.width() + x);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return pattern.matches(input);
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        return result.copy();
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width >= pattern.width() && height >= pattern.height();
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return result;
    }

    @Override
    public NonNullList<Ingredient> getIngredients() {
        return pattern.ingredients();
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
        private static final MapCodec<AttireRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ShapedRecipePattern.MAP_CODEC.forGetter(AttireRecipe::pattern),
                ItemStack.STRICT_CODEC.fieldOf("result").forGetter(AttireRecipe::result)).apply(i, AttireRecipe::new));
        private static final StreamCodec<RegistryFriendlyByteBuf, AttireRecipe> STREAM = StreamCodec.composite(
                ShapedRecipePattern.STREAM_CODEC, AttireRecipe::pattern, ItemStack.STREAM_CODEC, AttireRecipe::result, AttireRecipe::new);

        @Override public MapCodec<AttireRecipe> codec() { return CODEC; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, AttireRecipe> streamCodec() { return STREAM; }
    }
}
