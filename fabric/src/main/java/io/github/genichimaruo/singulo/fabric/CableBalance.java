package io.github.genichimaruo.singulo.fabric;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.WeakHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;

/** RC1 server settings, snapshotted before the first cable graph in a world is built. */
record CableBalance(Map<CableBlock, Limits> tiers, double minimumEfficiency) {
    record Limits(long capacity, double lossPerBlock) {}

    private static final Map<MinecraftServer, CableBalance> WORLDS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final CableBalance DEFAULT = new CableBalance(Map.of(), 0.5);

    static CableBalance of(Level level) {
        return level == null || level.isClientSide ? DEFAULT : WORLDS.getOrDefault(level.getServer(), DEFAULT);
    }

    Limits limits(CableBlock cable) {
        Limits value = tiers.get(cable);
        return value != null ? value : new Limits(cable.capacity(), cable.lossPerBlock());
    }

    static void start(MinecraftServer server) {
        var file = server.getWorldPath(LevelResource.ROOT).resolve("serverconfig/singulo-cables.properties");
        try {
            Files.createDirectories(file.getParent());
            if (Files.notExists(file)) {
                Files.writeString(file, """
                        # Restart the world after editing. Rate: FE/t (1 to 9223372036854775807).
                        # Loss per block after ingress and minimum route efficiency: fractions from 0 to 1.
                        copperCableRate=2000
                        copperCableLoss=0.001
                        superconductingCableRate=1000000
                        superconductingCableLoss=0.0
                        topologicalCableRate=100000000
                        topologicalCableLoss=0.0
                        horizonCableRate=9223372036854775807
                        horizonCableLoss=0.0
                        minimumCableEfficiency=0.5
                        """, StandardOpenOption.CREATE_NEW);
            }
            var properties = new Properties();
            try (var reader = Files.newBufferedReader(file)) { properties.load(reader); }
            WORLDS.put(server, parse(properties));
        } catch (IOException | IllegalArgumentException ex) {
            SinguloFabric.LOGGER.warn("Cannot read {}; using default cable settings", file, ex);
        }
    }

    static void stop(MinecraftServer server) {
        WORLDS.remove(server);
    }

    static CableBalance parse(Properties properties) {
        var tiers = new HashMap<CableBlock, Limits>();
        add(tiers, properties, "copperCable", SinguloFabric.COPPER_WIRE);
        add(tiers, properties, "superconductingCable", SinguloFabric.SUPERCONDUCTING_CABLE);
        add(tiers, properties, "topologicalCable", SinguloFabric.TOPOLOGICAL_WIRE);
        add(tiers, properties, "horizonCable", SinguloFabric.HORIZON_BUS);
        return new CableBalance(Map.copyOf(tiers), fraction(properties, "minimumCableEfficiency", 0.5));
    }

    private static void add(Map<CableBlock, Limits> tiers, Properties p, String prefix, CableBlock cable) {
        String key = prefix + "Rate";
        long rate = Long.parseLong(p.getProperty(key, Long.toString(cable.capacity())).trim());
        if (rate < 1) throw new IllegalArgumentException(key);
        tiers.put(cable, new Limits(rate, fraction(p, prefix + "Loss", cable.lossPerBlock())));
    }

    private static double fraction(Properties p, String key, double fallback) {
        double value = Double.parseDouble(p.getProperty(key, Double.toString(fallback)).trim());
        if (!Double.isFinite(value) || value < 0 || value > 1) throw new IllegalArgumentException(key);
        return value;
    }
}
