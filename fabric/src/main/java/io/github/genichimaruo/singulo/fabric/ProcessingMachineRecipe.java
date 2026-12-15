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
import java.util.Optional;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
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

/** The consumed-item and single-water-input and stage-one mass subset of the upstream singulo:machine format. */
record ProcessingMachineRecipe(String station, int stage, int time, int energy, List<Part> ingredients,
                        ItemStack result, int priority, List<WaterPart> fluidIngredients, Optional<MassPart> mass) implements Recipe<ProcessingMachineRecipe.Input> {
    private static final MapCodec<ProcessingMachineRecipe> CODEC = onlyFields(RecordCodecBuilder.<ProcessingMachineRecipe>mapCodec(i -> i.group(
            Codec.STRING.fieldOf("station").forGetter(ProcessingMachineRecipe::station),
            PortRecipeNumbers.POSITIVE.optionalFieldOf("stage", 1).forGetter(ProcessingMachineRecipe::stage),
            PortRecipeNumbers.POSITIVE.fieldOf("time").forGetter(ProcessingMachineRecipe::time),
            PortRecipeNumbers.NONNEGATIVE.optionalFieldOf("energy", 0).forGetter(ProcessingMachineRecipe::energy),
            Part.CODEC.codec().listOf().fieldOf("ingredients").forGetter(ProcessingMachineRecipe::ingredients),
            PortRecipeNumbers.STACK.fieldOf("result").forGetter(ProcessingMachineRecipe::result),
            Codec.INT.optionalFieldOf("priority", 0).forGetter(ProcessingMachineRecipe::priority),
            WaterPart.CODEC.codec().listOf().optionalFieldOf("fluid_ingredients", List.of()).forGetter(ProcessingMachineRecipe::fluidIngredients),
            MassPart.CODEC.codec().optionalFieldOf("mass").forGetter(ProcessingMachineRecipe::mass)
    ).apply(i, ProcessingMachineRecipe::new)), Set.of("type", "station", "stage", "time", "energy", "ingredients", "result", "priority",
            "fluid_ingredients", "mass")).validate(recipe -> {
        if (recipe.mass.isPresent()) {
            return recipe.station.equals("compressor") && recipe.stage == 1
                    && !recipe.mass.get().metalOnly && recipe.ingredients.isEmpty() && recipe.fluidIngredients.isEmpty()
                    ? DataResult.success(recipe)
                    : DataResult.error(() -> "Only stage-one compressor recipes with ordinary mass alone are supported");
        }
        if (recipe.station.equals(ProcessingStation.PELTIER_COOLER.getSerializedName())) {
            if (recipe.ingredients.isEmpty() && recipe.fluidIngredients.size() == 1) return DataResult.success(recipe);
            return DataResult.error(() -> "The Peltier cooler requires one water ingredient and no item input");
        }
        if (recipe.ingredients.isEmpty() || !recipe.fluidIngredients.isEmpty()) {
            return DataResult.error(() -> "This station requires consumed items and does not accept fluids");
        }
        return DataResult.success(recipe);
    });

    // NeoForge recipe amounts are mB; Fabric Transfer represents a bucket as 81,000 droplets.
    long waterRequired() { return fluidIngredients.isEmpty() ? 0 : fluidIngredients.getFirst().amount() * (FluidConstants.BUCKET / 1_000); }

    record MassPart(double amount, boolean metalOnly) {
        private static final MapCodec<MassPart> CODEC = onlyFields(RecordCodecBuilder.<MassPart>mapCodec(i -> i.group(
                Codec.DOUBLE.fieldOf("amount").forGetter(MassPart::amount),
                Codec.BOOL.optionalFieldOf("metal_only", false).forGetter(MassPart::metalOnly)
        ).apply(i, MassPart::new)), Set.of("amount", "metal_only")).validate(part ->
                Double.isFinite(part.amount) && part.amount > 0 && part.amount <= 1e9
                        ? DataResult.success(part) : DataResult.error(() -> "Invalid mass requirement"));
    }

    record WaterPart(String fluid, int amount) {
        private static final MapCodec<WaterPart> CODEC = onlyFields(RecordCodecBuilder.<WaterPart>mapCodec(i -> i.group(
                Codec.STRING.fieldOf("fluid").forGetter(WaterPart::fluid),
                Codec.intRange(1, ProcessingMachine.WATER_CAPACITY_MB).fieldOf("amount").forGetter(WaterPart::amount)
        ).apply(i, WaterPart::new)), Set.of("fluid", "amount")).validate(part -> part.fluid.equals("minecraft:water")
                ? DataResult.success(part) : DataResult.error(() -> "Only vanilla water is supported as a fluid ingredient"));
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, ProcessingMachineRecipe> STREAM =
            ByteBufCodecs.fromCodecWithRegistries(CODEC.codec());

    record Part(Ingredient ingredient, int count) {
        private static final MapCodec<Part> CODEC = onlyFields(RecordCodecBuilder.<Part>mapCodec(i -> i.group(
                Ingredient.CODEC_NONEMPTY.fieldOf("ingredient").forGetter(Part::ingredient),
                PortRecipeNumbers.POSITIVE.optionalFieldOf("count", 1).forGetter(Part::count)
        ).apply(i, Part::new)), Set.of("ingredient", "count"));
    }

    record Input(List<ItemStack> items, long water, double mass) implements RecipeInput {
        Input(List<ItemStack> items) { this(items, 0, 0); }
        Input(List<ItemStack> items, long water) { this(items, water, 0); }
        @Override public boolean isEmpty() { return water == 0 && mass == 0 && RecipeInput.super.isEmpty(); }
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
        if (input.water() < waterRequired() || mass.isPresent() && input.mass() + Math.min(1e-6, mass.get().amount() / 1e6) < mass.get().amount()) return null;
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

    static final class Serializer implements RecipeSerializer<ProcessingMachineRecipe> {
        @Override public MapCodec<ProcessingMachineRecipe> codec() { return CODEC; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, ProcessingMachineRecipe> streamCodec() { return STREAM; }
    }
}
