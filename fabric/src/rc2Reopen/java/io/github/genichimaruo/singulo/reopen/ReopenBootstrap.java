package io.github.genichimaruo.singulo.reopen;

import com.mojang.serialization.Dynamic;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;
import java.util.concurrent.locks.LockSupport;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.WorldLoader;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.minecraft.world.level.storage.WorldData;

/** Only used by the isolated, headless reopen test. No normal client or dedicated-server entry point. */
public final class ReopenBootstrap implements ModInitializer {
    static final String PHASE = System.getProperty("singulo.rc2.phase", "");
    static final boolean REOPEN = PHASE.equals("reopen");
    static final long SEED = 284092L;
    static final String NAME = "Singulo RC2 disposable reopen test";
    static final Properties PROOF = new Properties();
    private static final Path RUN = FabricLoader.getInstance().getGameDir().toAbsolutePath().normalize();
    private static final Path WORLD = RUN.resolve("world");
    private static final Path MARKER = WORLD.resolve("singulo-rc2-reopen.properties");
    private static Dynamic<?> saved;
    private long lastTickNanos;

    @Override
    public void onInitialize() {
        check(System.getProperty("fabric-api.gametest") != null && (PHASE.equals("seed") || REOPEN),
                "Use the seed or reopen GameTest run");
        check(RUN.endsWith(Path.of("build", "run-rc2-reopen")), "Unexpected test directory " + RUN);
        for (String argument : FabricLoader.getInstance().getLaunchArguments(false)) {
            check(!argument.matches("--?(world|universe)(=.*)?"), "World overrides are disabled for this test");
        }
        try {
            check(RUN.toRealPath().equals(RUN) && !Files.isSymbolicLink(WORLD), "Unsafe test directory");
            var settings = new Properties();
            try (var reader = Files.newBufferedReader(RUN.resolve("server.properties"))) {
                settings.load(reader);
            }
            check("world".equals(settings.getProperty("level-name")), "Use the disposable world only");
            if (REOPEN) {
                check(Files.isRegularFile(MARKER, LinkOption.NOFOLLOW_LINKS)
                        && Files.isRegularFile(WORLD.resolve("level.dat"), LinkOption.NOFOLLOW_LINKS),
                        "Missing seed world or marker");
                try (var reader = Files.newBufferedReader(MARKER)) {
                    PROOF.load(reader);
                }
                check(NAME.equals(PROOF.getProperty("probe")) && WORLD.toString().equals(PROOF.getProperty("path")),
                        "Marker belongs to another test directory");
                ServerTickEvents.END_WORLD_TICK.register(ReopenGameTest::observeRestoredAnchor);
            } else {
                check(Files.notExists(WORLD, LinkOption.NOFOLLOW_LINKS), "Seed requires a new test world");
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        ServerTickEvents.START_SERVER_TICK.register(this::pace);
    }

    // GameTestServer runs its next tick immediately, even when normal terrain is still
    // generating on a worker. Use the world's actual clock rate to avoid exhausting the
    // test tick budget while waiting for chunk promotion on a busy machine.
    private void pace(MinecraftServer server) {
        long now = System.nanoTime();
        if (lastTickNanos != 0) {
            long interval = server.tickRateManager().nanosecondsPerTick();
            while (now - lastTickNanos < interval && !Thread.currentThread().isInterrupted()) {
                LockSupport.parkNanos(interval - (now - lastTickNanos));
                now = System.nanoTime();
            }
        }
        lastTickNanos = now;
    }

    public static void open(LevelStorageSource.LevelStorageAccess session) {
        var actual = session.getLevelPath(LevelResource.ROOT).toAbsolutePath().normalize();
        check(actual.equals(WORLD) && !Files.isSymbolicLink(actual) && session.hasWorldData() == REOPEN,
                "Refusing to open " + actual + " for " + PHASE);
        try {
            if (REOPEN) {
                saved = session.getDataTag();
            } else {
                // Stage the older Fabric files before the regular SERVER_STARTING config callback.
                var config = Files.createDirectory(WORLD.resolve("serverconfig"));
                Files.writeString(config.resolve("singulo-cables.properties"), "copperCableRate=2731\n",
                        StandardOpenOption.CREATE_NEW);
                // This explicit Fabric choice is also a historical NeoForge default.
                Files.writeString(config.resolve("singulo-transport.properties"), "pumpFePerMb=1.0\n",
                        StandardOpenOption.CREATE_NEW);
                Files.writeString(config.resolve("singulo-ruins.properties"), "regenDaysMultiplier=1.75\n",
                        StandardOpenOption.CREATE_NEW);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static WorldLoader.DataLoadOutput<WorldData> load(WorldLoader.DataLoadContext context) {
        System.out.println("SINGULO_RC2_REOPEN_LEVEL " + PHASE + " seed=" + SEED);
        var registry = context.datapackDimensions().registryOrThrow(Registries.LEVEL_STEM);
        if (REOPEN) {
            var restored = LevelStorageSource.getLevelDataAndDimensions(saved, context.dataConfiguration(),
                    registry, context.datapackWorldgen());
            check(NAME.equals(restored.worldData().getLevelName()), "Unexpected saved level");
            return new WorldLoader.DataLoadOutput<>(restored.worldData(), restored.dimensions().dimensionsRegistryAccess());
        }
        var dimensions = WorldPresets.createNormalWorldDimensions(context.datapackWorldgen()).bake(registry);
        var lifecycle = dimensions.lifecycle().add(context.datapackWorldgen().allRegistriesLifecycle());
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_SPAWN_CHUNK_RADIUS).set(0, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_DOFIRETICK).set(false, null);
        var settings = new LevelSettings(NAME, GameType.SURVIVAL, false, Difficulty.NORMAL, false,
                rules, context.dataConfiguration());
        var data = new PrimaryLevelData(settings, new WorldOptions(SEED, true, false),
                dimensions.specialWorldProperty(), lifecycle);
        return new WorldLoader.DataLoadOutput<>(data, dimensions.dimensionsRegistryAccess());
    }

    static void writeMarker() {
        check(!REOPEN && Files.isRegularFile(WORLD.resolve("level.dat"))
                && Files.isRegularFile(WORLD.resolve("serverconfig/singulo-server.toml")), "Seed failed to save");
        PROOF.setProperty("probe", NAME);
        PROOF.setProperty("path", WORLD.toString());
        try (var writer = Files.newBufferedWriter(MARKER, StandardOpenOption.CREATE_NEW)) {
            PROOF.store(writer, "Written after the successful seed run");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void check(boolean passed, String reason) {
        if (!passed) throw new IllegalStateException(reason);
    }
}
