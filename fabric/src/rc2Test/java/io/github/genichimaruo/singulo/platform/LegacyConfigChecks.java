package io.github.genichimaruo.singulo.platform;

import io.github.genichimaruo.singulo.platform.common.ModConfigSpec;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import net.minecraft.gametest.framework.GameTestHelper;

/** Check initial import and the next load without touching the running server's settings. */
public final class LegacyConfigChecks {
    private LegacyConfigChecks() {}

    public static void ruins(GameTestHelper h, Path folder) throws IOException {
        var source = folder.resolve("singulo-ruins.properties");
        var target = folder.resolve("singulo-server.toml");
        var builder = new ModConfigSpec.Builder();
        builder.push("ruins");
        var regen = builder.defineInRange("regenDaysMultiplier", 1.0, 0.0, 10.0);
        var reset = builder.define("wardenResetOnLeave", true);
        builder.pop();
        var spec = builder.build();
        record Case(String multiplier, String flag, double expected, boolean enabled) {}
        for (var entry : List.of(new Case("-1", "FALSE", 0.0, false), new Case("11", "TrUe", 10.0, true),
                new Case("1.75", "FaLsE", 1.75, false))) {
            try {
                Files.writeString(source, "regenDaysMultiplier=" + entry.multiplier()
                        + "\nwardenResetOnLeave=" + entry.flag() + "\n");
                var old = new Properties();
                ConfigFiles.readLegacy(source, "ruins.", old);
                h.assertTrue(spec.load(target, old) && regen.get() == entry.expected() && reset.get() == entry.enabled(),
                        "Changed the legacy ruin policy on import " + entry);
                spec.reset();
                h.assertTrue(Files.isRegularFile(target) && spec.load(target, new Properties())
                                && regen.get() == entry.expected() && reset.get() == entry.enabled(),
                        "Lost the migrated ruin policy on TOML reload " + entry);
            } finally {
                spec.reset();
                Files.deleteIfExists(target);
                Files.deleteIfExists(source);
            }
        }
    }
}
