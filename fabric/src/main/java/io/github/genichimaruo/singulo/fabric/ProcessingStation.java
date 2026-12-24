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
    boolean catalyticReactor() { return this == CATALYTIC_REACTOR; }
    boolean coolingTower() { return this == COOLING_TOWER; }
    boolean assembly() { return this == PRECISION_ASSEMBLER; }
    boolean entanglement() { return this == ENTANGLEMENT; }
    boolean laserCooler() { return this == LASER_COOLER; }
    boolean isolatedMenu() { return laserCooler() || this == ENCAPSULATOR; }
    int capacity() { return this == ENCAPSULATOR ? 40_000_000 : stage == 3 ? 400_000 : assembly() ? 100_000 : ProcessingMachine.CAPACITY; }
    int receiveRate() { return this == ENCAPSULATOR ? 4_000_000 : stage == 3 ? 40_000 : assembly() ? 4_000_000 : ProcessingMachine.RECEIVE_RATE; }
    static int assemblySquare(int cell) { return cell + (cell < 3 ? 1 : cell < 18 ? 2 : 3); }
    // Upstream stage describes recipe balance, not an upgrade or a station ownership gate.
    // Keep an audited ceiling for this incomplete port; its existing kiln can run the ported stage-two recipes.
    int recipeStageCeiling() { if (entanglement()) return 4; if (this == KILN && HawkingAssembly.INGOT != null) return 3; if (assembly() && HawkingAssembly.COLLECTOR != null) return 5; if (assembly() && (VoidCollector.DUST != null || VesselAssembly.CONFINEMENT_RING != null)) return 5; if (coolingTower() && VesselAssembly.CONFINEMENT_RING != null) return 4; return this == ARCHIVE_TERMINAL || this == COMPRESSOR || coolingTower() || assembly() ? 3 : this == KILN ? 2 : stage; }
    int outputSlot() { return inputs; }
    boolean hasWaterTank() { return this == PELTIER_COOLER || this == ELECTROLYZER || catalyticReactor(); }
    boolean hasItemOutput() { return this != ELECTROLYZER; }
    int outputCount() { return catalyticReactor() ? 2 : hasItemOutput() ? 1 : 0; }
    int catalystSlot() { return laserCooler() ? outputSlot() + 1 : assembly() ? capacitySlot() + 1 : -1; }
    int spentSlot() { return assembly() ? catalystSlot() + 1 : -1; }
    int upgradeSlot() { return inputs + outputCount() + (laserCooler() ? 1 : 0); }
    int capacitySlot() { return assembly() ? upgradeSlot() + 1 : -1; }
    int slots() { return assembly() ? spentSlot() + 1 : upgradeSlot() + (isolatedMenu() || entanglement() ? 2 : 1); }
    boolean acceptsCapacity(net.minecraft.world.item.ItemStack stack) {
        return capacitySlot() >= 0 && stack.is(SinguloFabric.CAPACITY_UPGRADE_1);
    }
}
