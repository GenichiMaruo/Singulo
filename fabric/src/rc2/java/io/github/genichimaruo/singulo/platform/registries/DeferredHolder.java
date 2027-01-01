package io.github.genichimaruo.singulo.platform.registries;

import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;

/** Lazy reference so generated declarations can refer to a later registry. */
public class DeferredHolder<R, T extends R> implements Supplier<T> {
    private final ResourceLocation id;
    private Supplier<? extends T> factory;
    private T value;

    DeferredHolder(ResourceLocation id, Supplier<? extends T> factory) {
        this.id = id;
        this.factory = factory;
    }

    void bind(Registry<R> registry) {
        if (value != null) throw new IllegalStateException("Already registered " + id);
        value = Registry.register(registry, id, factory.get());
        factory = null;
    }

    @Override public T get() {
        return Objects.requireNonNull(value, () -> "Read before registration: " + id);
    }

    public ResourceLocation getId() { return id; }
}
