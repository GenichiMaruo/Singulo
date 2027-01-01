package io.github.genichimaruo.singulo.platform.registries;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** Collect declarations in their original order. Bind once during Fabric common initialization. */
public class DeferredRegister<R> {
    private final Registry<R> registry;
    private final String namespace;
    private final Map<ResourceLocation, DeferredHolder<R, ? extends R>> entries = new LinkedHashMap<>();
    private boolean frozen;

    private DeferredRegister(Registry<R> registry, String namespace) {
        this.registry = Objects.requireNonNull(registry);
        this.namespace = namespace;
    }

    @SuppressWarnings("unchecked")
    public static <R> DeferredRegister<R> create(ResourceKey<? extends Registry<R>> key, String namespace) {
        return new DeferredRegister<>((Registry<R>) BuiltInRegistries.REGISTRY.get(key.location()), namespace);
    }

    public static Blocks createBlocks(String namespace) { return new Blocks(namespace); }
    public static Items createItems(String namespace) { return new Items(namespace); }
    public static DataComponents createDataComponents(String namespace) { return new DataComponents(namespace); }

    final ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(namespace, path); }

    final <H extends DeferredHolder<R, ? extends R>> H add(H entry) {
        if (frozen || entries.putIfAbsent(entry.getId(), entry) != null) {
            throw new IllegalStateException("Late or duplicate registration: " + entry.getId());
        }
        return entry;
    }

    public <T extends R> DeferredHolder<R, T> register(String path, Supplier<? extends T> supplier) {
        return add(new DeferredHolder<>(id(path), supplier));
    }

    public void bind() {
        frozen = true;
        entries.values().forEach(entry -> entry.bind(registry));
    }

    public void addAlias(ResourceLocation oldId, ResourceLocation id) { registry.addAlias(oldId, id); }

    public Collection<DeferredHolder<R, ? extends R>> getEntries() {
        return Collections.unmodifiableCollection(entries.values());
    }

    public static final class Blocks extends DeferredRegister<Block> {
        private Blocks(String namespace) { super(BuiltInRegistries.BLOCK, namespace); }

        @Override public <T extends Block> DeferredBlock<T> register(String path, Supplier<? extends T> supplier) {
            return add(new DeferredBlock<>(id(path), supplier));
        }

        public DeferredBlock<Block> registerSimpleBlock(String path, BlockBehaviour.Properties properties) {
            return register(path, () -> new Block(properties));
        }
    }

    public static final class Items extends DeferredRegister<Item> {
        private Items(String namespace) { super(BuiltInRegistries.ITEM, namespace); }

        @Override public <T extends Item> DeferredItem<T> register(String path, Supplier<? extends T> supplier) {
            return add(new DeferredItem<>(id(path), supplier));
        }
    }

    public static final class DataComponents extends DeferredRegister<DataComponentType<?>> {
        private DataComponents(String namespace) { super(BuiltInRegistries.DATA_COMPONENT_TYPE, namespace); }

        public <T> Supplier<DataComponentType<T>> registerComponentType(String path,
                UnaryOperator<DataComponentType.Builder<T>> settings) {
            return register(path, () -> settings.apply(DataComponentType.builder()).build());
        }
    }
}
