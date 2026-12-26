package io.github.genichimaruo.singulo.compat;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.BiFunction;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;

/** Adapts the mod's sided factories to Forge's attachment lifecycle. */
public final class RegisterCapabilitiesEvent {
    private static final Map<Object, Map<Capability<?>, BiFunction<Object, Direction, Object>>> FACTORIES = new IdentityHashMap<>();
    // Weak keys and weak values avoid retaining unloaded block entities through
    // providers (whose factories reference their owner). Dispatcher owns provider.
    private static final Map<BlockEntity, java.lang.ref.WeakReference<Runnable>> INVALIDATORS =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    public static void invalidate(BlockEntity owner) {
        var reference = INVALIDATORS.get(owner);
        Runnable invalidate = reference == null ? null : reference.get();
        if (invalidate != null) invalidate.run();
    }

    @SuppressWarnings("unchecked")
    public <T, B extends BlockEntity> void registerBlockEntity(Capability<T> cap, BlockEntityType<B> type,
            BiFunction<B, Direction, T> factory) {
        FACTORIES.computeIfAbsent(type, k -> new IdentityHashMap<>()).merge(cap, (b, d) -> factory.apply((B)b, d), RegisterCapabilitiesEvent::either);
    }
    public <T> void registerItem(Capability<T> cap, BiFunction<ItemStack, Void, T> factory, Item... items) {
        for (Item item : items) FACTORIES.computeIfAbsent(item, k -> new IdentityHashMap<>()).merge(cap, (s, d) -> factory.apply((ItemStack)s, null), RegisterCapabilitiesEvent::either);
    }
    /** 同じ種類への登録は新しい順に試し、窓口がなければ前の登録に渡す。 */
    private static BiFunction<Object, Direction, Object> either(BiFunction<Object, Direction, Object> old, BiFunction<Object, Direction, Object> next) {
        return (o, d) -> {
            var value = next.apply(o, d);
            return value != null ? value : old.apply(o, d);
        };
    }
    public static <O> void attach(AttachCapabilitiesEvent<O> event) {
        Object object = event.getObject();
        Object key = object instanceof BlockEntity be ? be.getType() : object instanceof ItemStack s ? s.getItem() : null;
        var factories = FACTORIES.get(key);
        if (factories == null) return;
        class Provider implements ICapabilityProvider, Runnable {
            private record Entry(Object value, LazyOptional<?> optional) {}
            private final Map<Capability<?>, Map<Direction, Entry>> sides = new IdentityHashMap<>();
            private final Map<Capability<?>, Entry> unsided = new IdentityHashMap<>();
            @SuppressWarnings("unchecked")
            public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
                var factory = factories.get(cap);
                if (factory == null) return LazyOptional.empty();
                Object value = factory.apply(object, side);
                Entry old = side == null ? unsided.get(cap) : sides.computeIfAbsent(cap, c -> new java.util.EnumMap<>(Direction.class)).get(side);
                if (old == null || old.value() != value) {
                    if (old != null) old.optional().invalidate();
                    old = new Entry(value, optional(value));
                    if (side == null) unsided.put(cap, old); else sides.get(cap).put(side, old);
                }
                return (LazyOptional<T>)old.optional();
            }
            private LazyOptional<?> optional(Object value) { return value == null ? LazyOptional.empty() : LazyOptional.of(() -> value); }
            public void run() {
                // Clear before notifying: listeners may immediately re-query.
                var previous = new java.util.ArrayList<LazyOptional<?>>();
                unsided.values().forEach(e -> previous.add(e.optional()));
                sides.values().forEach(m -> m.values().forEach(e -> previous.add(e.optional())));
                unsided.clear();
                sides.clear();
                previous.forEach(LazyOptional::invalidate);
            }
        }
        Provider provider = new Provider();
        event.addCapability(io.github.genichimaruo.singulo.Singulo.id("capabilities"), provider);
        event.addListener(provider::run);
        if (object instanceof BlockEntity be) INVALIDATORS.put(be, new java.lang.ref.WeakReference<>(provider));
    }
}
