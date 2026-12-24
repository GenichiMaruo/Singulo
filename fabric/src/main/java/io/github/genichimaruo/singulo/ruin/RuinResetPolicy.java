package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.Properties;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/** Fabric's per-world properties adapter for the original ruins.wardenResetOnLeave setting. */
final class RuinResetPolicy {
    private static final Map<MinecraftServer, Boolean> ENABLED = Collections.synchronizedMap(new WeakHashMap<>());

    private RuinResetPolicy() {}

    static void register() {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            Path file = server.getWorldPath(LevelResource.ROOT).resolve("serverconfig/singulo-ruins.properties");
            ENABLED.put(server, read(file));
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(ENABLED::remove);
    }

    static boolean enabled(MinecraftServer server) {
        return ENABLED.getOrDefault(server, true);
    }

    private static boolean read(Path file) {
        try (var reader = Files.newBufferedReader(file)) {
            Properties settings = new Properties();
            settings.load(reader);
            String value = settings.getProperty("wardenResetOnLeave", "true").trim();
            if (value.equalsIgnoreCase("false")) return false;
            if (value.equalsIgnoreCase("true")) return true;
            throw new IllegalArgumentException("Expected true or false for wardenResetOnLeave");
        } catch (NoSuchFileException ignored) {
            return true;
        } catch (IOException | IllegalArgumentException ex) {
            SinguloFabric.LOGGER.warn("Cannot read {}. Using wardenResetOnLeave=true", file, ex);
            return true;
        }
    }
}
