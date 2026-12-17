package io.github.genichimaruo.singulo.construction;

import java.util.BitSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/** Durable excavation progress. In-flight claims and survey cursors are rebuilt by the station. */
record OpenPitJob(BlockPos origin, UUID owner, boolean paused, int lift, int layer,
                  int top, int hill, BitSet done, BitSet left) {
    static final int UNSURVEYED = Integer.MIN_VALUE;

    OpenPitJob {
        origin = origin.immutable();
        done = (BitSet) done.clone();
        left = (BitSet) left.clone();
    }

    @Override public BitSet done() { return (BitSet) done.clone(); }

    @Override public BitSet left() { return (BitSet) left.clone(); }

    void write(CompoundTag tag) {
        tag.putLong("origin", origin.asLong());
        tag.putUUID("owner", owner);
        tag.putBoolean("running", true);
        tag.putBoolean("paused", paused);
        tag.putInt("lift", lift);
        tag.putInt("layer", layer);
        if (top != UNSURVEYED) {
            tag.putInt("top", top);
            tag.putInt("hill", hill);
        } else {
            tag.remove("top");
            tag.remove("hill");
        }
        tag.putLongArray("done", done.toLongArray());
        tag.putLongArray("left", left.toLongArray());
    }

    // Relocated or item-carried station storage must not resume excavation at a different location.
    static OpenPitJob read(CompoundTag tag, BlockPos station) {
        if (!tag.getBoolean("running") || !tag.hasUUID("owner") || !tag.contains("origin")
                || tag.getLong("origin") != station.asLong()) return null;
        int top = tag.contains("top") ? tag.getInt("top") : UNSURVEYED;
        return new OpenPitJob(station, tag.getUUID("owner"), tag.getBoolean("paused"),
                tag.getInt("lift"), tag.getInt("layer"), top,
                top == UNSURVEYED ? 0 : Math.max(0, tag.getInt("hill")),
                BitSet.valueOf(tag.getLongArray("done")), BitSet.valueOf(tag.getLongArray("left")));
    }
}
