package io.github.genichimaruo.singulo.fabric;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/** Stable station IDs and legacy slot order for dry processing. */
enum DryStation implements StringRepresentable {
    KILN("kiln", 1, 2),
    COMPRESSOR("compressor", 1, 1);

    static final Codec<DryStation> CODEC = StringRepresentable.fromEnum(DryStation::values);

    private final String id;
    private final int stage;
    private final int inputs;

    DryStation(String id, int stage, int inputs) {
        this.id = id;
        this.stage = stage;
        this.inputs = inputs;
    }

    static DryStation fromId(String id) {
        for (var station : values()) if (station.id.equals(id)) return station;
        throw new IllegalArgumentException("Unknown dry machine station: " + id);
    }

    @Override public String getSerializedName() { return id; }
    int stage() { return stage; }
    int outputSlot() { return inputs; }
    int slots() { return inputs + 1; }
}
