package io.github.genichimaruo.singulo.platform.common;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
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
import java.util.Locale;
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
            String contents = exists ? Files.readString(path) : "";
            // /reload can land between an editor truncating and replacing the file,
            // bypassing the automatic watcher's size and stability checks.
            if (exists && loaded && contents.isBlank()) {
                file = null;
                return false;
            }
            var parsed = new TomlParser().parse(contents);
            var validated = new LinkedHashMap<ConfigValue<?>, Object>();
            boolean recovered = false;
            for (var entry : values.entrySet()) {
                String key = entry.getKey();
                Object raw = parsed.get(key);
                if (raw == null && !exists) raw = legacy.getProperty(key);
                try {
                    if (raw == null && exists) checkSection(parsed, key);
                    validated.put(entry.getValue(), entry.getValue().parse(raw, !exists));
                } catch (IllegalArgumentException | ArithmeticException invalid) {
                    if (exists) {
                        if (loaded) throw invalid;
                        // On startup there is no valid snapshot to fall back to. Match
                        // NeoForge's per-value correction without saving over the user's file.
                        var option = entry.getValue();
                        validated.put(option, option.correct(raw));
                        recovered = true;
                        Singulo.LOGGER.warn("Invalid setting {} in {}. Applying a corrected value in memory", key, path);
                        continue;
                    }
                    // The prototype kept transport, cables and ruins in separate
                    // files. A bad entry in one must not discard tuning in another.
                    Singulo.LOGGER.warn("Invalid legacy value for {}. Using its default", key);
                    validated.put(entry.getValue(), entry.getValue().getDefault());
                }
            }
            // Invalid files cannot partially change a running world.
            validated.forEach(ConfigValue::restore);
            config = recovered ? null : parsed;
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

    // NightConfig returns null for a missing child even if its parent is a scalar.
    // In that case config.set("section.key", ...) would throw during migration.
    private static void checkSection(UnmodifiableConfig data, String key) {
        for (int dot = key.indexOf('.'); dot >= 0; dot = key.indexOf('.', dot + 1)) {
            String section = key.substring(0, dot);
            Object parent = data.get(section);
            if (parent == null) return;
            if (!(parent instanceof UnmodifiableConfig)) throw new IllegalArgumentException("Invalid section: " + section);
        }
    }

    public synchronized void save() {
        if (file == null || config == null) return;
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
        values.forEach((key, value) -> validated.put(value, value.parse(data.get(key), false)));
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
        T correct(Object input) { return initial; }
        T decode(Object input) { return decoder.apply(input.toString()); }
        private T parse(Object input, boolean legacyProperty) {
            if (input == null) return initial;
            // Legacy .properties has only strings. NeoForge range validation requires TOML numbers.
            if (!legacyProperty && initial instanceof Number && !(input instanceof Number)) {
                throw new IllegalArgumentException("Expected a number: " + input);
            }
            T value = decode(input);
            if (!allowed.test(value)) throw new IllegalArgumentException("Out of range: " + input);
            return value;
        }
    }

    // NeoForge checks the original TOML number against the range, then asks
    // NightConfig for intValue/longValue. Do not round a large Long through Double.
    private static Number inRange(Number value, long min, long max) {
        double n = value.doubleValue();
        if (!(min <= n && n <= max)) throw new IllegalArgumentException("Out of range: " + value);
        return value;
    }

    public static final class BooleanValue extends ConfigValue<Boolean> {
        private BooleanValue(boolean initial) {
            super(initial, text -> switch (text.toLowerCase(Locale.ROOT)) {
                case "true" -> true;
                case "false" -> false;
                default -> throw new IllegalArgumentException("Invalid boolean: " + text);
            }, value -> true);
        }
        public boolean getAsBoolean() { return get(); }
    }

    public static final class IntValue extends ConfigValue<Integer> {
        private final int min, max;
        private IntValue(int initial, int min, int max) {
            super(initial, text -> new BigDecimal(text).intValueExact(), v -> min <= v && v <= max);
            this.min = min;
            this.max = max;
        }
        @Override Integer decode(Object input) {
            return input instanceof Number n ? inRange(n, min, max).intValue() : super.decode(input);
        }
        @Override Integer correct(Object input) {
            return input instanceof Number n && !Double.isNaN(n.doubleValue())
                    ? Math.clamp(n.longValue(), min, max) : getDefault();
        }
        public int getAsInt() { return get(); }
    }

    public static final class LongValue extends ConfigValue<Long> {
        private final long min, max;
        private LongValue(long initial, long min, long max) {
            super(initial, text -> new BigDecimal(text).longValueExact(), v -> min <= v && v <= max);
            this.min = min;
            this.max = max;
        }
        @Override Long decode(Object input) {
            return input instanceof Number n ? inRange(n, min, max).longValue() : super.decode(input);
        }
        @Override Long correct(Object input) {
            return input instanceof Number n && !Double.isNaN(n.doubleValue())
                    ? Math.clamp(n.longValue(), min, max) : getDefault();
        }
        public long getAsLong() { return get(); }
    }

    public static final class DoubleValue extends ConfigValue<Double> {
        private final double min, max;
        private DoubleValue(double initial, double min, double max) {
            super(initial, Double::valueOf, v -> Double.isFinite(v) && min <= v && v <= max);
            this.min = min;
            this.max = max;
        }
        @Override Double correct(Object input) {
            return input instanceof Number n && !Double.isNaN(n.doubleValue())
                    ? Math.clamp(n.doubleValue(), min, max) : getDefault();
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
