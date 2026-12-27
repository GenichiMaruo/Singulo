package io.github.genichimaruo.singulo.platform.entity;

import io.github.genichimaruo.singulo.ruin.ErgosphereLeviathan;
import io.github.genichimaruo.singulo.ruin.LeviathanSegment;
import java.util.Arrays;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Parts move with their owner and have no tracking entry or independent save data. The index
 * belongs to the level, on both sides, and is replaced only on boss load/unload. A query may
 * remove a boss while testing its predicate, so it always walks an immutable snapshot.
 */
public final class LeviathanParts {
    public interface Holder {
        LeviathanParts singulo$leviathanParts();
    }

    private LeviathanSegment[] parts = new LeviathanSegment[0];

    public static void load(Entity entity, Level level) {
        if (entity instanceof ErgosphereLeviathan boss) {
            var index = ((Holder) level).singulo$leviathanParts();
            for (var part : index.parts) if (part.getParent() == boss) return;
            var added = boss.segments();
            var result = Arrays.copyOf(index.parts, index.parts.length + added.length);
            System.arraycopy(added, 0, result, index.parts.length, added.length);
            index.parts = result;
        }
    }

    public static void unload(Entity entity, Level level) {
        if (entity instanceof ErgosphereLeviathan boss) {
            var index = ((Holder) level).singulo$leviathanParts();
            index.parts = Arrays.stream(index.parts).filter(part -> part.getParent() != boss)
                    .toArray(LeviathanSegment[]::new);
        }
    }

    @Nullable
    public static Entity find(Level level, int id) {
        for (var part : ((Holder) level).singulo$leviathanParts().parts) {
            if (part.getId() == id && !part.getParent().isRemoved()) return part;
        }
        return null;
    }

    public LeviathanSegment[] all() {
        return parts;
    }
}
