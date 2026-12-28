package io.github.genichimaruo.singulo.platform;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.genichimaruo.singulo.Singulo;
import java.util.List;
import net.fabricmc.fabric.api.recipe.v1.ingredient.CustomIngredient;
import net.fabricmc.fabric.api.recipe.v1.ingredient.CustomIngredientSerializer;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponentPredicate;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Keep the RC2 field names so a patch can change the item set or toggle strict matching. */
public record ComponentIngredient(HolderSet<Item> items, DataComponentPredicate components, boolean strict)
        implements CustomIngredient {
    static final ResourceLocation ID = Singulo.id("components");
    private static final MapCodec<ComponentIngredient> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            ComponentItemSet.CODEC.fieldOf("items").forGetter(ComponentIngredient::items),
            DataComponentPredicate.CODEC.fieldOf("components").forGetter(ComponentIngredient::components),
            Codec.BOOL.optionalFieldOf("strict", false).forGetter(ComponentIngredient::strict)
    ).apply(instance, ComponentIngredient::new));
    private static final StreamCodec<RegistryFriendlyByteBuf, ComponentIngredient> STREAM = StreamCodec.composite(
            // Configuration tags can be stale after a reload during login. Keep the name
            // in saved recipes, but don't require a client to resolve it on the Netty thread.
            ByteBufCodecs.holderSet(Registries.ITEM), value -> HolderSet.direct(value.items.stream().toList()),
            DataComponentPredicate.STREAM_CODEC, ComponentIngredient::components,
            ByteBufCodecs.BOOL, ComponentIngredient::strict,
            ComponentIngredient::new);
    private static final CustomIngredientSerializer<ComponentIngredient> SERIALIZER = new CustomIngredientSerializer<>() {
        @Override public ResourceLocation getIdentifier() { return ID; }
        @Override public MapCodec<ComponentIngredient> getCodec(boolean allowEmpty) { return CODEC; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, ComponentIngredient> getPacketCodec() { return STREAM; }
    };

    public static void register() {
        CustomIngredientSerializer.register(SERIALIZER);
    }

    @Override
    public boolean test(ItemStack stack) {
        if (stack.isEmpty() || !items.contains(stack.getItemHolder())) return false;
        if (!strict) return components.test(stack);
        // Compare against an actual stack so that item defaults are considered in strict mode.
        var expected = new ItemStack(stack.getItemHolder(), 1, components.asPatch());
        return ItemStack.isSameItemSameComponents(expected, stack);
    }

    @Override
    public List<ItemStack> getMatchingStacks() {
        var patch = components.asPatch();
        return items.stream().map(item -> new ItemStack(item, 1, patch)).toList();
    }

    @Override public boolean requiresTesting() { return true; }
    @Override public CustomIngredientSerializer<?> getSerializer() { return SERIALIZER; }
}
