package io.github.genichimaruo.singulo.fabric;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/** Stable station IDs and legacy slot order for supported processing stations. */
enum ProcessingStation implements StringRepresentable {
    KILN("kiln", 1, 2),
    COMPRESSOR("compressor", 1, 1),
    PELTIER_COOLER("peltier_cooler", 1, 0), ELECTROLYZER("electrolyzer", 1, 0),
    ARCHIVE_TERMINAL("archive_terminal", 1, 4),
    PRECISION_ASSEMBLER("precision_assembler", 2, 21),
    COOLING_TOWER("cryogenic_cooling_tower", 2, 5);

    static final Codec<ProcessingStation> CODEC = StringRepresentable.fromEnum(ProcessingStation::values);

    private final String id;
    private final int stage;
    private final int inputs;

    ProcessingStation(String id, int stage, int inputs) {
        this.id = id;
        this.stage = stage;
        this.inputs = inputs;
    }

    static ProcessingStation fromId(String id) {
        for (var station : values()) if (station.id.equals(id)) return station;
        throw new IllegalArgumentException("Unknown dry machine station: " + id);
    }

    @Override public String getSerializedName() { return id; }
    boolean coolingTower() { return this == COOLING_TOWER; }
    boolean assembly() { return this == PRECISION_ASSEMBLER; }
    int capacity() { return assembly() ? 100_000 : ProcessingMachine.CAPACITY; }
    int receiveRate() { return assembly() ? 4_000_000 : ProcessingMachine.RECEIVE_RATE; }
    static int assemblySquare(int cell) { return cell + (cell < 3 ? 1 : cell < 18 ? 2 : 3); }
    int stage() { return stage; }
    int outputSlot() { return inputs; }
    boolean hasWaterTank() { return this == PELTIER_COOLER || this == ELECTROLYZER; }
    boolean hasItemOutput() { return this != ELECTROLYZER; }
    int upgradeSlot() { return inputs + (hasItemOutput() ? 1 : 0); }
    int slots() { return upgradeSlot() + 1; }
}
