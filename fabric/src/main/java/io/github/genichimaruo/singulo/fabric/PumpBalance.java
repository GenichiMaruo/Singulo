package io.github.genichimaruo.singulo.fabric;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Collections;
import java.util.Map;
import java.util.Properties;
import java.util.WeakHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/** Per-world transport settings. Read once on server start, never on the transfer path. */
record PumpBalance(int start, int highFlow, long milliFePerMb) {
    static final PumpBalance DEFAULT = new PumpBalance(100, 10_000_000, 0);
    private static final Map<MinecraftServer, PumpBalance> WORLDS = Collections.synchronizedMap(new WeakHashMap<>());
    static final String FILE = "singulo-transport.properties";

    static void start(MinecraftServer server) {
        Path path = server.getWorldPath(LevelResource.ROOT).resolve("serverconfig").resolve(FILE);
        PumpBalance balance = DEFAULT;
        try {
            Files.createDirectories(path.getParent());
            if (!Files.exists(path)) {
                Files.writeString(path, """
                        # Singulo fluid pump. Changes take effect on world/server restart.
                        # Linear price: first 1 mB, then the total at 2,100,000,000 mB in a tick.
                        # A high-flow price no higher than start means a flat activation charge.
                        pumpStartFe=100
                        pumpFeAtHighFlow=10000000
                        # Positive values replace both linear settings with a fixed price in FE/mB.
                        pumpFePerMb=0.0
                        """, StandardOpenOption.CREATE_NEW);
            }
            balance = read(path);
        } catch (IOException | IllegalArgumentException ex) {
            SinguloFabric.LOGGER.warn("Cannot read Singulo transport configuration {}; using original defaults", path, ex);
        }
        WORLDS.put(server, balance);
    }

    static PumpBalance read(Path file) throws IOException {
        Properties p = new Properties();
        try (var reader = Files.newBufferedReader(file)) { p.load(reader); }
        return parse(p);
    }

    static PumpBalance parse(Properties p) {
        int first = Integer.parseInt(p.getProperty("pumpStartFe", "100").trim());
        int high = Integer.parseInt(p.getProperty("pumpFeAtHighFlow", "10000000").trim());
        double fixed = Double.parseDouble(p.getProperty("pumpFePerMb", "0.0").trim());
        if (first < 1 || high < 1 || !Double.isFinite(fixed) || fixed < 0 || fixed > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Pump prices are outside their supported range");
        }
        return new PumpBalance(first, high, fixed == 0 ? 0 : Math.max(1, Math.round(fixed * 1_000)));
    }

    static PumpBalance current(MinecraftServer server) { return WORLDS.getOrDefault(server, DEFAULT); }
    static void stop(MinecraftServer server) { WORLDS.remove(server); }

    PumpTariff quote(long tickCredit, long prepaid) {
        if (milliFePerMb > 0) {
            return new PumpTariff(0, 0, prepaid, milliFePerMb, PumpTariff.FIXED_DENOMINATOR);
        }
        long rise = Math.max(0L, (long) highFlow - start);
        if (tickCredit >= 0) return new PumpTariff(0, 0, tickCredit, rise, PumpTariff.FLOW_DENOMINATOR);
        long converted = prepaid * PumpTariff.FLOW_DENOMINATOR / PumpTariff.FIXED_DENOMINATOR;
        return new PumpTariff(start, PumpTariff.DROPLETS_PER_MB, converted, rise, PumpTariff.FLOW_DENOMINATOR);
    }
}
