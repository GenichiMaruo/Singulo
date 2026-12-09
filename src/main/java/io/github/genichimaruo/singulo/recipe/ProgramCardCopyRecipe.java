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
    private final net.minecraft.world.item.ItemStackTemplate result;

    private ProgramCardCopyRecipe(net.minecraft.world.item.crafting.Recipe.CommonInfo common,
            net.minecraft.world.item.crafting.CraftingRecipe.CraftingBookInfo book,
            net.minecraft.world.item.crafting.ShapedRecipePattern pattern, net.minecraft.world.item.ItemStackTemplate result) {
        super(common, book, pattern, result);
        this.result = result;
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
    public ItemStack assemble(CraftingInput input) {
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
    public RecipeSerializer<ShapedRecipe> getSerializer() {
        return SinguloRecipes.PROGRAM_CARD_COPY.get();
    }


    public static final RecipeSerializer<ShapedRecipe> SERIALIZER = serializer();

    private static RecipeSerializer<ShapedRecipe> serializer() {
        MapCodec<ProgramCardCopyRecipe> codec = com.mojang.serialization.codecs.RecordCodecBuilder.mapCodec(i -> i.group(
                net.minecraft.world.item.crafting.Recipe.CommonInfo.MAP_CODEC.forGetter(r -> r.commonInfo),
                net.minecraft.world.item.crafting.CraftingRecipe.CraftingBookInfo.MAP_CODEC.forGetter(r -> r.bookInfo),
                net.minecraft.world.item.crafting.ShapedRecipePattern.MAP_CODEC.forGetter(r -> r.pattern),
                net.minecraft.world.item.ItemStackTemplate.CODEC.fieldOf("result").forGetter(r -> r.result)
        ).apply(i, ProgramCardCopyRecipe::new));
        StreamCodec<RegistryFriendlyByteBuf, ProgramCardCopyRecipe> stream = StreamCodec.composite(
                net.minecraft.world.item.crafting.Recipe.CommonInfo.STREAM_CODEC, r -> r.commonInfo,
                net.minecraft.world.item.crafting.CraftingRecipe.CraftingBookInfo.STREAM_CODEC, r -> r.bookInfo,
                net.minecraft.world.item.crafting.ShapedRecipePattern.STREAM_CODEC, r -> r.pattern,
                net.minecraft.world.item.ItemStackTemplate.STREAM_CODEC, r -> r.result, ProgramCardCopyRecipe::new);
        return new RecipeSerializer<>(codec.xmap(r -> r, r -> (ProgramCardCopyRecipe) r),
                stream.map(r -> r, r -> (ProgramCardCopyRecipe) r));
    }
}
