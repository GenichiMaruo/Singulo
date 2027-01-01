package io.github.genichimaruo.singulo.fabric;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.util.Map;
import java.util.Properties;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;

/** Test profiles only. Read existing per-world overrides without creating or rewriting files. */
record AcceleratorRates(double energy, double buffer, double chipSpeed, double chipPower,
                        boolean strangeletEnabled, int maxBlocks, int maxRadius) {
    AcceleratorRates(double energy, double buffer, double chipSpeed, double chipPower) {
        this(energy, buffer, chipSpeed, chipPower, true, 512, 8);
    }

    static final AcceleratorRates DEFAULT = new AcceleratorRates(1, 1, 3, 4);
    private static final Map<MinecraftServer, AcceleratorRates> WORLDS = new WeakHashMap<>();

    static void register() {
        ServerLifecycleEvents.SERVER_STARTING.register(AcceleratorRates::load);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            if (success) load(server);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(WORLDS::remove);
    }

    private static void load(MinecraftServer server) {
        var path = server.getWorldPath(LevelResource.ROOT).resolve("serverconfig/singulo-accelerator.properties");
        var p = new Properties();
        try {
            if (Files.exists(path)) {
                try (var reader = Files.newBufferedReader(path)) { p.load(reader); }
            }
            WORLDS.put(server, parse(p));
        } catch (IOException | IllegalArgumentException invalid) {
            SinguloFabric.LOGGER.warn("Invalid accelerator test settings, keeping previous rates");
        }
    }

    static AcceleratorRates current(MinecraftServer server) {
        return server == null ? DEFAULT : WORLDS.getOrDefault(server, DEFAULT);
    }

    static AcceleratorRates parse(Properties p) {
        return new AcceleratorRates(value(p, "machineEnergyMultiplier", 1, 0),
                value(p, "machineBufferMultiplier", 1, 1),
                value(p, "overclockSpeedMultiplier", 3, 1e-6),
                value(p, "overclockPowerMultiplier", 4, 0), switch (p.getProperty("strangeletEnabled", "true").trim()) {
                    case "true" -> true;
                    case "false" -> false;
                    default -> throw new IllegalArgumentException("strangeletEnabled");
                }, limit(p, "strangeletMaxBlocks", 512, 4096), limit(p, "strangeletMaxRadius", 8, 32));
    }

    private static int limit(Properties p, String key, int fallback, int max) {
        int value = Integer.parseInt(p.getProperty(key, Integer.toString(fallback)).trim());
        if (value < 0 || value > max) throw new IllegalArgumentException(key);
        return value;
    }

    private static double value(Properties p, String key, double fallback, double min) {
        double v = Double.parseDouble(p.getProperty(key, Double.toString(fallback)).trim());
        if (!Double.isFinite(v) || v < min || v > 1e9) throw new IllegalArgumentException(key);
        return v;
    }

    int capacity(boolean mk1) { return (int) ((mk1 ? ProcessingStation.MK1_CAPACITY : 100_000) * buffer); }
    int receive() { return (int) (10_000 * buffer); }

    int duration(int time, int side, ItemStack upgrade) {
        return duration(time, side / (double) Accelerator.MIN, upgrade);
    }

    int duration(int time, double speed, ItemStack upgrade) {
        if (upgrade.is(Accelerator.upgrade)) speed *= 2;
        if (upgrade.is(SinguloFabric.OVERCLOCK_CHIP)) speed *= chipSpeed;
        return Math.clamp(Math.round(time / speed), 1, Integer.MAX_VALUE);
    }

    // Keep paid proportions exact until a new debit. Only then discard a sub-FE remainder.
    static long convert(long credit, int duration, int workRate, int ticks, int rate) {
        if (credit == 0 || duration == ticks && workRate == rate) return credit;
        long before = (long) duration * Math.max(1, workRate);
        long after = (long) ticks * Math.max(1, rate);
        return BigInteger.valueOf(credit).multiply(BigInteger.valueOf(after))
                .divide(BigInteger.valueOf(before)).longValueExact();
    }

    int usage(int cost, ItemStack upgrade) {
        double fe = cost * energy / (upgrade.is(Accelerator.upgrade) ? 1.5 : 1.0);
        if (upgrade.is(SinguloFabric.OVERCLOCK_CHIP)) fe *= chipPower;
        // Positive settings cannot become a zero price through floating-point underflow.
        if (energy == 0 || upgrade.is(SinguloFabric.OVERCLOCK_CHIP) && chipPower == 0) return 0;
        return Math.max(1, (int) Math.ceil(fe));
    }
}
