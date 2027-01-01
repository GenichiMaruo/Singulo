package io.github.genichimaruo.singulo.platform.capabilities;

import java.util.function.BiFunction;
import java.util.function.Function;
import net.fabricmc.fabric.api.lookup.v1.item.ItemApiLookup;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

/** Item lookups use a mutable stack internally and a transactional context for external callers. */
public final class ItemCapability<T> {
    private final ItemApiLookup<T, Void> lookup;
    private final Function<ItemStack, T> fallback;
    private final BiFunction<ContainerItemContext, Function<ItemStack, T>, ?> export;
    private final ItemApiLookup<?, ContainerItemContext> fabric;

    <A> ItemCapability(String name, Class<T> type, ItemApiLookup<A, ContainerItemContext> fabric,
                       Function<ItemStack, T> fallback,
                       BiFunction<ContainerItemContext, Function<ItemStack, T>, A> export) {
        lookup = ItemApiLookup.get(ResourceLocation.fromNamespaceAndPath("singulo", name), type, Void.class);
        this.fabric = fabric;
        this.fallback = fallback;
        this.export = export;
    }

    T find(ItemStack stack) {
        if (stack.isEmpty()) return null;
        T internal = lookup.find(stack, null);
        return internal != null ? internal : fallback.apply(stack);
    }

    @SuppressWarnings("unchecked")
    void bind(BiFunction<ItemStack, Void, T> provider, ItemLike... items) {
        lookup.registerForItems(provider::apply, items);
        // The constructor ties this mapping's return type to the matching Fabric lookup.
        ((ItemApiLookup<Object, ContainerItemContext>) fabric).registerForItems((stack, context) ->
                export.apply(context, current -> lookup.find(current, null)), items);
    }
}
