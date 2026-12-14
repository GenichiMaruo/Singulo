package io.github.genichimaruo.singulo.fabric;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.genichimaruo.singulo.recipe.PortRecipeNumbers;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

/** The dry, consumed-item subset of the upstream singulo:machine format. */
record DryMachineRecipe(String station, int stage, int time, int energy, List<Part> ingredients,
                        ItemStack result, int priority) implements Recipe<DryMachineRecipe.Input> {
    private static final MapCodec<DryMachineRecipe> CODEC = onlyFields(RecordCodecBuilder.<DryMachineRecipe>mapCodec(i -> i.group(
            Codec.STRING.fieldOf("station").forGetter(DryMachineRecipe::station),
            PortRecipeNumbers.POSITIVE.optionalFieldOf("stage", 1).forGetter(DryMachineRecipe::stage),
            PortRecipeNumbers.POSITIVE.fieldOf("time").forGetter(DryMachineRecipe::time),
            PortRecipeNumbers.NONNEGATIVE.optionalFieldOf("energy", 0).forGetter(DryMachineRecipe::energy),
            Part.CODEC.codec().listOf().fieldOf("ingredients").forGetter(DryMachineRecipe::ingredients),
            PortRecipeNumbers.STACK.fieldOf("result").forGetter(DryMachineRecipe::result),
            Codec.INT.optionalFieldOf("priority", 0).forGetter(DryMachineRecipe::priority)
    ).apply(i, DryMachineRecipe::new)), Set.of("type", "station", "stage", "time", "energy", "ingredients", "result", "priority"))
            .validate(recipe -> recipe.ingredients.isEmpty()
                    ? DataResult.error(() -> "Dry machines require at least one consumed ingredient")
                    : DataResult.success(recipe));

    private static final StreamCodec<RegistryFriendlyByteBuf, DryMachineRecipe> STREAM =
            ByteBufCodecs.fromCodecWithRegistries(CODEC.codec());

    record Part(Ingredient ingredient, int count) {
        private static final MapCodec<Part> CODEC = onlyFields(RecordCodecBuilder.<Part>mapCodec(i -> i.group(
                Ingredient.CODEC_NONEMPTY.fieldOf("ingredient").forGetter(Part::ingredient),
                PortRecipeNumbers.POSITIVE.optionalFieldOf("count", 1).forGetter(Part::count)
        ).apply(i, Part::new)), Set.of("ingredient", "count"));
    }

    record Input(List<ItemStack> items) implements RecipeInput {
        @Override public ItemStack getItem(int index) { return items.get(index); }
        @Override public int size() { return items.size(); }
    }

    /** Reject unsupported recipe constraints, rather than making a fluid or catalyst recipe free. */
    private static <R> MapCodec<R> onlyFields(MapCodec<R> delegate, Set<String> fields) {
        return new MapCodec<>() {
            @Override public <T> DataResult<R> decode(DynamicOps<T> ops, MapLike<T> input) {
                var extra = input.entries().map(entry -> ops.getStringValue(entry.getFirst()).result().orElse(""))
                        .filter(key -> !fields.contains(key)).sorted().toList();
                return extra.isEmpty() ? delegate.decode(ops, input)
                        : DataResult.error(() -> "Unported Singulo machine recipe fields: " + extra);
            }

            @Override public <T> RecordBuilder<T> encode(R r, DynamicOps<T> ops, RecordBuilder<T> prefix) {
                return delegate.encode(r, ops, prefix);
            }

            @Override public <T> Stream<T> keys(DynamicOps<T> ops) { return delegate.keys(ops); }
        };
    }

    /** Match quantities across input slots, in the same ingredient and slot order as upstream. */
    int[] plan(Input input) {
        int[] consumed = new int[input.size()];
        for (Part part : ingredients) {
            int need = part.count();
            for (int slot = 0; slot < input.size() && need > 0; slot++) {
                ItemStack stack = input.getItem(slot);
                if (!part.ingredient().test(stack)) continue;
                int take = Math.min(need, stack.getCount() - consumed[slot]);
                consumed[slot] += take;
                need -= take;
            }
            if (need != 0) return null;
        }
        return consumed;
    }

    @Override public boolean matches(Input input, Level level) { return plan(input) != null; }
    @Override public ItemStack assemble(Input input, HolderLookup.Provider registries) { return result.copy(); }
    @Override public boolean canCraftInDimensions(int width, int height) { return true; }
    @Override public boolean isSpecial() { return true; }
    @Override public ItemStack getResultItem(HolderLookup.Provider registries) { return result.copy(); }
    @Override public NonNullList<Ingredient> getIngredients() {
        NonNullList<Ingredient> list = NonNullList.create();
        ingredients.forEach(part -> list.add(part.ingredient()));
        return list;
    }
    @Override public RecipeSerializer<?> getSerializer() { return SinguloFabric.MACHINE_SERIALIZER; }
    @Override public RecipeType<?> getType() { return SinguloFabric.MACHINE_RECIPE; }

    static final class Serializer implements RecipeSerializer<DryMachineRecipe> {
        @Override public MapCodec<DryMachineRecipe> codec() { return CODEC; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, DryMachineRecipe> streamCodec() { return STREAM; }
    }
}
