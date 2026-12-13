package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.CAPACITY;
import static io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.MAX_CREW;
import static io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.MIN_CREW;

import io.github.genichimaruo.singulo.data.PackBalance;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import net.minecraftforge.common.ForgeConfigSpec;

/** 設定の再読込をまたぐので、起動時の値を static フィールドに保存しない。 */
public final class ConstructionSettings {
    static final int MAX_RANGE = 32;

    private ConstructionSettings() {}

    private static int bounded(ForgeConfigSpec.IntValue option, int min, int max) {
        return io.github.genichimaruo.singulo.compat.Legacy.clamp(PackBalance.value(option), min, max);
    }

    public static int maxCrew() { return bounded(ServerConfig.CONSTRUCTION_MAX_CREW, MIN_CREW, MAX_CREW); }
    public static int defaultCrew() { return bounded(ServerConfig.CONSTRUCTION_DEFAULT_CREW, MIN_CREW, maxCrew()); }
    public static int recruitRange() { return bounded(ServerConfig.CONSTRUCTION_RECRUIT_RANGE, 12, MAX_RANGE); }
    public static boolean clearByDefault() { return PackBalance.value(ServerConfig.CONSTRUCTION_CLEAR_BY_DEFAULT); }

    static int placeFe() { return bounded(ServerConfig.CONSTRUCTION_PLACE_FE, 0, CAPACITY); }
    static int removeFe() { return bounded(ServerConfig.CONSTRUCTION_REMOVE_FE, 0, CAPACITY); }
    static int flightFe() { return bounded(ServerConfig.CONSTRUCTION_FLIGHT_FE, 0, CAPACITY); }
    static int scaffoldsPerTick() { return bounded(ServerConfig.CONSTRUCTION_SCAFFOLDS_PER_TICK, 1, 256); }

    public static int placeTicks(boolean repeat) {
        int normal = bounded(ServerConfig.CONSTRUCTION_PLACE_TICKS, 1, 200);
        return repeat ? bounded(ServerConfig.CONSTRUCTION_REPEAT_TICKS, 1, normal) : normal;
    }

    public static int removeTicks() { return bounded(ServerConfig.CONSTRUCTION_REMOVE_TICKS, 1, 200); }
}
