package io.github.genichimaruo.singulo.multiblock;

import java.util.ArrayDeque;
import java.util.HashSet;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Validated ring bounds and the continuous center line of its textured beam track. */
public record AcceleratorRing(BlockPos minimum, int side) {
    public record Point(double x, double z, double tangentX, double tangentZ) {}

    public double perimeter() {
        return 4 * (side - 2) + Math.PI;
    }

    /** Distance in blocks, wrapping seamlessly over all four half-block-radius bends. */
    public Point point(double distance) {
        double length = perimeter();
        double wrapped = distance - Math.floor(distance / length) * length;
        double straight = side - 2;
        double leg = straight + Math.PI / 4;
        int edge = Math.min(3, (int) (wrapped / leg));
        double along = wrapped - edge * leg;
        double x, z, tx, tz;
        if (along < straight) {
            x = 1 + along;
            z = .5;
            tx = 1;
            tz = 0;
        } else {
            double angle = -Math.PI / 2 + (along - straight) * 2;
            x = side - 1 + .5 * Math.cos(angle);
            z = 1 + .5 * Math.sin(angle);
            tx = -Math.sin(angle);
            tz = Math.cos(angle);
        }
        for (int i = 0; i < edge; i++) {
            double previousX = x, previousTX = tx;
            x = side - z;
            z = previousX;
            tx = -tz;
            tz = previousTX;
        }
        return new Point(x, z, tx, tz);
    }

    @Nullable
    public static AcceleratorRing find(Level level, BlockPos controller) {
        var ring = Structures.inspectRing(level, controller, false);
        if (ring == null) return null;
        var box = ring.bounds();
        return new AcceleratorRing(new BlockPos(box.minX(), box.minY(), box.minZ()), ring.side());
    }
}
