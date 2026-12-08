package io.github.genichimaruo.singulo.recipe;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.android.program.ProgramCardItem;
import io.github.genichimaruo.singulo.registry.SinguloRecipes;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;

/**
 * プログラムカードの写し（0.26.0）: 書いたカードと白紙のカードを並べると、白紙が同じプログラムの写しになり、もとのカードは作業台に残る
 * （カードは1枚ずつしか重ならないので、2枚を一度に出さない）。形はレシピの JSON（2枚を並べる）。書いたカードがちょうど1枚、
 * 白紙がちょうど1枚のときだけ合う（2枚とも書いた・白紙なら合わない）。
 */
public final class ProgramCardCopyRecipe extends ShapedRecipe {
    private ProgramCardCopyRecipe(ShapedRecipe recipe) {
        super(recipe.getGroup(), recipe.category(), recipe.pattern, recipe.getResultItem(null).copy(), recipe.showNotification());
    }

    /** 写すもとのカード（書いたカードが1枚と白紙が1枚でなければ空）。 */
    static ItemStack source(CraftingInput input) {
        ItemStack written = ItemStack.EMPTY;
        int blank = 0;
        for (ItemStack s : input.items()) {
            if (s.isEmpty()) continue;
            if (!ProgramCardItem.isCard(s)) return ItemStack.EMPTY;
            if (ProgramCardItem.source(s).isBlank()) {
                blank++;
            } else if (written.isEmpty()) {
                written = s;
            } else {
                return ItemStack.EMPTY;
            }
        }
        return blank == 1 ? written : ItemStack.EMPTY;
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return super.matches(input, level) && !source(input).isEmpty();
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack from = source(input);
        if (from.isEmpty()) return ItemStack.EMPTY;
        return from.copyWithCount(1);
    }

    /** もとの（書いた）カードは、その欄に残す。 */
    @Override
    public net.minecraft.core.NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        var remaining = super.getRemainingItems(input);
        for (int i = 0; i < input.size(); i++) {
            ItemStack s = input.getItem(i);
            if (ProgramCardItem.isCard(s) && !ProgramCardItem.source(s).isBlank()) {
                remaining.set(i, s.copyWithCount(1));
                break;
            }
        }
        return remaining;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SinguloRecipes.PROGRAM_CARD_COPY.get();
    }

    public static final class Serializer implements RecipeSerializer<ProgramCardCopyRecipe> {
        private static final MapCodec<ProgramCardCopyRecipe> CODEC = ShapedRecipe.Serializer.CODEC.xmap(ProgramCardCopyRecipe::new, r -> r);
        private static final StreamCodec<RegistryFriendlyByteBuf, ProgramCardCopyRecipe> STREAM =
                ShapedRecipe.Serializer.STREAM_CODEC.map(ProgramCardCopyRecipe::new, r -> r);

        @Override public MapCodec<ProgramCardCopyRecipe> codec() { return CODEC; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, ProgramCardCopyRecipe> streamCodec() { return STREAM; }
    }
}
