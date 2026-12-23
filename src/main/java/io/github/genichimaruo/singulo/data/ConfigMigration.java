package io.github.genichimaruo.singulo.data;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.common.ForgeConfigSpec;

/** 既存のサーバー設定を一度だけ移行する。前の既定値と異なる設定は維持する。 */
public final class ConfigMigration {
    private ConfigMigration() {}

    /** 今の設定ファイルの版。 */
    public static final int CURRENT = 5;

    private static volatile long revision;

    public static long revision() { return revision; }

    public static void onConfig(ModConfigEvent event) {
        if (event.getConfig().getSpec() != ServerConfig.SPEC) return;
        revision++;
        if (!apply()) return;
        try {
            ServerConfig.SPEC.save();
        } catch (RuntimeException e) {
            // サーバーから受け取った設定（マルチプレイのクライアント側）は保存できない。値の書き換えだけで十分
            Singulo.LOGGER.debug("Singulo: server config not saved after migration", e);
        }
    }

    /** 読み込んである設定の値を今の版に直す（ファイルには書かない）。直す物がない、今の版の設定なら false。 */
    public static boolean apply() {
        int version = ServerConfig.SETTINGS_VERSION.get();
        if (version >= CURRENT) {
            return false;
        }
        if (version < 1) {
            migrate(ServerConfig.DEGENERATE_FURNACE_OUTPUT, 20_000_000, "degenerateFurnaceOutput");
            migrate(ServerConfig.SHELL_METAL_CORES, 2, "shellMetalCores");
            migrate(ServerConfig.REACTOR_PLATES_PER_SHELL, 12, "reactorPlatesPerShell");
        }
        double pumpCost = ServerConfig.PUMP_FE_PER_MB.get();
        if ((version < 2 && pumpCost == 1.0) || (version == 2 && pumpCost == 0.75)
                || (version == 3 && pumpCost == 0.1)) {
            ServerConfig.PUMP_FE_PER_MB.set(ServerConfig.PUMP_FE_PER_MB.getDefault());
        }
        if (version < 5) migrateGenesis();
        ServerConfig.SETTINGS_VERSION.set(CURRENT);
        return true;
    }

    /**
     * 創世炉の電力を1.0.0の既定値にする。4つは互いに釣り合わせた値なので、
     * 1つでも前の既定値（0.4.0〜0.30.1）から変えてあれば、すべてそのまま残す。
     */
    private static void migrateGenesis() {
        if (ServerConfig.GENESIS_SEED_ENERGY.get() != 1_500_000_000_000L || ServerConfig.GENESIS_MAX_INPUT.get() != 1_000_000_000L
                || ServerConfig.GENESIS_UPKEEP.get() != 100_000_000L || ServerConfig.GENESIS_BASE_COST.get() != 1_000_000_000L) {
            return;
        }
        for (ForgeConfigSpec.LongValue value : new ForgeConfigSpec.LongValue[] {ServerConfig.GENESIS_SEED_ENERGY,
                ServerConfig.GENESIS_MAX_INPUT, ServerConfig.GENESIS_UPKEEP, ServerConfig.GENESIS_BASE_COST}) {
            value.set(value.getDefault());
        }
        Singulo.LOGGER.info("Singulo: migrated the Genesis Engine power settings from the 0.30.1 defaults");
    }

    /** 値が 0.3.0 の既定値と同じなら、今の既定値に書き換える。 */
    private static void migrate(ForgeConfigSpec.IntValue value, int legacyDefault, String key) {
        int now = value.getDefault();
        if (value.get() == legacyDefault && now != legacyDefault) {
            value.set(now);
            Singulo.LOGGER.info("Singulo: migrated {} from the 0.3.0 default {} to {}", key, legacyDefault, now);
        }
    }
}
