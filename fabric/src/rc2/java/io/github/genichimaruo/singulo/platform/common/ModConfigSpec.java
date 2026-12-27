package io.github.genichimaruo.singulo.platform.common;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import com.electronwill.nightconfig.toml.TomlWriter;
import io.github.genichimaruo.singulo.Singulo;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** The loader boundary used by the generated RC2 settings. Only values declared by the
 * generated schema may be sent to a client. Unrecognized TOML keys stay on disk. */
public final class ModConfigSpec {
    private final Map<String, ConfigValue<?>> values;
    private CommentedConfig config;
    private Path file;
    private volatile boolean loaded;

    private ModConfigSpec(Map<String, ConfigValue<?>> values) {
        this.values = values;
        values.values().forEach(value -> value.owner = this);
    }

    public boolean isLoaded() { return loaded; }

    public synchronized void reset() {
        loaded = false;
        config = null;
        file = null;
        values.values().forEach(ConfigValue::reset);
    }

    public synchronized boolean load(Path path, Properties legacy) {
        boolean exists = Files.exists(path);
        try {
            var parsed = new TomlParser().parse(exists ? Files.readString(path) : "");
            var validated = new LinkedHashMap<ConfigValue<?>, Object>();
            for (var entry : values.entrySet()) {
                String key = entry.getKey();
                Object raw = parsed.get(key);
                if (raw == null && !exists) raw = legacy.getProperty(key);
                try {
                    validated.put(entry.getValue(), entry.getValue().parse(raw));
                } catch (IllegalArgumentException | ArithmeticException invalid) {
                    if (exists) throw invalid;
                    // The prototype kept transport, cables and ruins in separate
                    // files. A bad entry in one must not discard tuning in another.
                    Singulo.LOGGER.warn("Invalid legacy value for {}. Using its default", key);
                    validated.put(entry.getValue(), entry.getValue().getDefault());
                }
            }
            // Invalid files cannot partially change a running world.
            validated.forEach(ConfigValue::restore);
            config = parsed;
            file = path;
            loaded = true;
            if (!exists) save();
            return true;
        } catch (IOException | RuntimeException invalid) {
            file = null;
            Singulo.LOGGER.warn("Cannot read {}. Retaining the previous settings", path, invalid);
            return false;
        }
    }

    public synchronized void save() {
        if (file == null) return;
        values.forEach((key, value) -> {
            config.set(key, value.get());
            if (!config.containsComment(key)) config.setComment(key, value.comment);
        });
        try {
            Files.createDirectories(file.getParent());
            Path temp = Files.createTempFile(file.getParent(), file.getFileName().toString(), ".tmp");
            try {
                Files.writeString(temp, new TomlWriter().writeToString(config));
                try {
                    Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException ex) {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException ex) {
            Singulo.LOGGER.error("Failed to save {}", file, ex);
        }
    }

    public synchronized String snapshot() {
        var data = CommentedConfig.inMemory();
        values.forEach((key, value) -> data.set(key, value.get()));
        return new TomlWriter().writeToString(data);
    }

    public synchronized void receive(String text) {
        if (file != null) return; // Integrated servers own the same fields.
        var data = new TomlParser().parse(text);
        var validated = new LinkedHashMap<ConfigValue<?>, Object>();
        values.forEach((key, value) -> validated.put(value, value.parse(data.get(key))));
        validated.forEach(ConfigValue::restore);
        loaded = true;
    }

    public static class ConfigValue<T> implements Supplier<T> {
        private final T initial;
        private final Function<String, T> decoder;
        private final Predicate<T> allowed;
        private volatile T current;
        String comment;
        private ModConfigSpec owner;

        private ConfigValue(T initial, Function<String, T> decoder, Predicate<T> allowed) {
            this.initial = initial;
            this.current = initial;
            this.decoder = decoder;
            this.allowed = allowed;
        }

        @Override public T get() { return current; }
        public T getDefault() { return initial; }
        public void set(T value) {
            if (!allowed.test(value)) throw new IllegalArgumentException("Invalid Singulo setting: " + value);
            current = value;
        }
        public void save() { owner.save(); }
        private void reset() { current = initial; }
        @SuppressWarnings("unchecked")
        private void restore(Object value) { current = (T) value; }
        private T parse(Object input) {
            if (input == null) return initial;
            T value = decoder.apply(input.toString());
            if (!allowed.test(value)) throw new IllegalArgumentException("Out of range: " + input);
            return value;
        }
    }

    public static final class BooleanValue extends ConfigValue<Boolean> {
        private BooleanValue(boolean initial) {
            super(initial, text -> switch (text) {
                case "true" -> true;
                case "false" -> false;
                default -> throw new IllegalArgumentException("Invalid boolean: " + text);
            }, value -> true);
        }
        public boolean getAsBoolean() { return get(); }
    }

    public static final class IntValue extends ConfigValue<Integer> {
        private IntValue(int initial, int min, int max) {
            super(initial, text -> new BigDecimal(text).intValueExact(), v -> min <= v && v <= max);
        }
        public int getAsInt() { return get(); }
    }

    public static final class LongValue extends ConfigValue<Long> {
        private LongValue(long initial, long min, long max) {
            super(initial, text -> new BigDecimal(text).longValueExact(), v -> min <= v && v <= max);
        }
        public long getAsLong() { return get(); }
    }

    public static final class DoubleValue extends ConfigValue<Double> {
        private DoubleValue(double initial, double min, double max) {
            super(initial, Double::valueOf, v -> Double.isFinite(v) && min <= v && v <= max);
        }
        public double getAsDouble() { return get(); }
    }

    public static final class Builder {
        private final Deque<String> path = new ArrayDeque<>();
        private final Map<String, ConfigValue<?>> values = new LinkedHashMap<>();
        private String comment = "";
        public void push(String name) { path.addLast(name); }
        public void pop() { path.removeLast(); }
        public void comment(String... lines) { comment = " " + String.join("\n ", lines); }

        private <V extends ConfigValue<?>> V add(String name, V option) {
            String key = (path.isEmpty() ? "" : String.join(".", path) + ".") + name;
            if (values.putIfAbsent(key, option) != null) throw new IllegalStateException("Duplicate setting " + key);
            option.comment = comment;
            comment = "";
            return option;
        }

        public BooleanValue define(String name, boolean value) { return add(name, new BooleanValue(value)); }
        public ConfigValue<String> defineInList(String name, String value, Collection<String> allowed) {
            return add(name, new ConfigValue<>(value, Function.identity(), allowed::contains));
        }
        public IntValue defineInRange(String name, int value, int min, int max) {
            return add(name, new IntValue(value, min, max));
        }
        public LongValue defineInRange(String name, long value, long min, long max) {
            return add(name, new LongValue(value, min, max));
        }
        public DoubleValue defineInRange(String name, double value, double min, double max) {
            return add(name, new DoubleValue(value, min, max));
        }
        public ModConfigSpec build() { return new ModConfigSpec(values); }
    }
}
