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
    COOLING_TOWER("cryogenic_cooling_tower", 2, 5), CATALYTIC_REACTOR("catalytic_reactor", 2, 5),
    ENTANGLEMENT("entanglement_synthesizer", 3, 5), LASER_COOLER("laser_cooler", 3, 4),
    ENCAPSULATOR("singularity_encapsulator", 5, 6);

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
    boolean supportsPowerSwitch() { return this == COMPRESSOR || this == KILN || this == ELECTROLYZER || coolingTower() || laserMenu(); }
    boolean catalyticReactor() { return this == CATALYTIC_REACTOR; }
    boolean coolingTower() { return this == COOLING_TOWER; }
    boolean assembly() { return this == PRECISION_ASSEMBLER; }
    boolean entanglement() { return this == ENTANGLEMENT; }
    boolean laserCooler() { return this == LASER_COOLER; }
    boolean laserMenu() { return laserCooler() && LaserCooler.menuEnabled; }
    boolean isolatedMenu() { return laserCooler() || this == ENCAPSULATOR; }
    // Machine stage sets the base buffer, even when higher-stage recipes are enabled.
    int capacity() {
        return switch (stage) {
            case 2 -> 100_000;
            case 3 -> 400_000;
            case 5 -> 40_000_000;
            default -> ProcessingMachine.CAPACITY;
        };
    }
    int receiveRate() { return assembly() ? 4_000_000 : capacity() / 10; }
    static int assemblySquare(int cell) { return cell + (cell < 3 ? 1 : cell < 18 ? 2 : 3); }
    // Upstream stage describes recipe balance, not an upgrade or a station ownership gate.
    // Keep an audited ceiling for this incomplete port; its existing kiln can run the ported stage-two recipes.
    int recipeStageCeiling() {
        return switch (this) {
            case PRECISION_ASSEMBLER -> 5;
            case COOLING_TOWER, ENTANGLEMENT -> 4;
            case ARCHIVE_TERMINAL, COMPRESSOR -> 3;
            case KILN -> HawkingAssembly.INGOT != null ? 3 : 2;
            default -> stage;
        };
    }
    int outputSlot() { return inputs; }
    boolean hasWaterTank() { return this == PELTIER_COOLER || this == ELECTROLYZER || catalyticReactor(); }
    boolean hasItemOutput() { return this != ELECTROLYZER; }
    int outputCount() { return catalyticReactor() ? 2 : hasItemOutput() ? 1 : 0; }
    int catalystSlot() { return laserCooler() ? outputSlot() + 1 : assembly() ? capacitySlot() + 1 : -1; }
    int spentSlot() { return assembly() ? catalystSlot() + 1 : -1; }
    int upgradeSlot() { return inputs + outputCount() + (laserCooler() ? 1 : 0); }
    static final int MK1_CAPACITY = 1_000_000;
    int capacitySlot() { return assembly() || this == COMPRESSOR || laserMenu() ? upgradeSlot() + 1 : -1; }
    int slots() {
        if (this == COMPRESSOR) return capacitySlot() + 1;
        return assembly() ? spentSlot() + 1 : upgradeSlot() + (isolatedMenu() || entanglement() ? 2 : 1);
    }
    boolean acceptsCapacity(net.minecraft.world.item.ItemStack stack) {
        return capacitySlot() >= 0 && stack.is(SinguloFabric.CAPACITY_UPGRADE_1);
    }
}
