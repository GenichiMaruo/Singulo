package io.github.genichimaruo.singulo.platform.client.model.data;

import java.util.IdentityHashMap;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/** Short-lived neighbor data shared by the seven quad queries of one mesh build. */
public final class ModelData {
    public static final ModelData EMPTY = new ModelData(Map.of());
    private final Map<ModelProperty<?>, Object> values;

    private ModelData(Map<ModelProperty<?>, Object> values) {
        this.values = values;
    }

    @SuppressWarnings("unchecked")
    @Nullable
    public <T> T get(ModelProperty<T> property) {
        return (T) values.get(property);
    }

    public boolean has(ModelProperty<?> property) {
        return values.containsKey(property);
    }

    public Builder derive() {
        return new Builder(values);
    }

    public static final class Builder {
        private final Map<ModelProperty<?>, Object> values;

        private Builder(Map<ModelProperty<?>, Object> source) {
            values = new IdentityHashMap<>(source);
        }

        public <T> Builder with(ModelProperty<T> property, T value) {
            values.put(property, value);
            return this;
        }

        public ModelData build() {
            return new ModelData(Map.copyOf(values));
        }
    }
}
