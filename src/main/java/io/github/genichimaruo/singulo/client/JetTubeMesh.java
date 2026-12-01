package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.nativeaccel.NativeAcceleration;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Straight jet tubes share the same circular cross-section and viewing angle along their axis. */
final class JetTubeMesh {
    static final int VERTEX_BYTES = 3 * Float.BYTES;
    private static final int RADIAL_BYTES = 3 * Double.BYTES;
    private static final int RING_BYTES = 6 * Double.BYTES; // center xyz and three layer radii
    private ByteBuffer data;
    private float[] shade = new float[0];
    private int output, columns, rings, firstLayer;

    void build(Vec3 origin, Vec3 tangent, Vec3 camera, float[] distance, float[] radius, float[] focus,
               int sides, int firstLayer) {
        this.firstLayer = firstLayer;
        rings = distance.length;
        columns = sides + 1; // Preserve both seam vertices, including Minecraft's trig table rounding.
        int ringStart = columns * RADIAL_BYTES;
        output = ringStart + rings * RING_BYTES;
        int bytes = output + (3 - firstLayer) * rings * columns * VERTEX_BYTES;
        if (data == null || data.capacity() < bytes) {
            data = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
        }
        if (shade.length < columns) shade = new float[columns];
        // JetForgeLayout.axis is a horizontal unit vector. These are the two axes of the old transported frame.
        Vec3 across = new Vec3(-tangent.z, 0, tangent.x);
        Vec3 viewSide = tangent.cross(origin.subtract(camera));
        viewSide = viewSide.lengthSqr() < 1e-8 ? across : viewSide.normalize();
        for (int j = 0; j < columns; j++) {
            float angle = j * Mth.TWO_PI / sides;
            float cos = Mth.cos(angle);
            double x = across.x * cos, y = -Mth.sin(angle), z = across.z * cos;
            int offset = j * RADIAL_BYTES;
            data.putDouble(offset, x).putDouble(offset + 8, y).putDouble(offset + 16, z);
            shade[j] = (float) (x * viewSide.x + y * viewSide.y + z * viewSide.z);
        }
        for (int i = 0; i < rings; i++) {
            int offset = ringStart + i * RING_BYTES;
            data.putDouble(offset, origin.x + tangent.x * distance[i]);
            data.putDouble(offset + 8, origin.y + tangent.y * distance[i]);
            data.putDouble(offset + 16, origin.z + tangent.z * distance[i]);
            float r = radius[i], e = focus[i];
            data.putDouble(offset + 24, r * (2.4F - 0.6F * e));
            data.putDouble(offset + 32, r * (1.05F - 0.25F * e));
            data.putDouble(offset + 40, r * (0.28F + 0.22F * e));
        }
        if (NativeAcceleration.available() && expandNative(data, rings, sides, firstLayer)) return;
        expandJava(ringStart);
    }

    private static native boolean expandNative(ByteBuffer data, int rings, int sides, int firstLayer);

    private void expandJava(int ringStart) {
        int out = output;
        for (int layer = firstLayer; layer < 3; layer++) {
            for (int i = 0; i < rings; i++) {
                int ring = ringStart + i * RING_BYTES;
                double x = data.getDouble(ring), y = data.getDouble(ring + 8), z = data.getDouble(ring + 16);
                double width = data.getDouble(ring + (3 + layer) * Double.BYTES);
                for (int j = 0; j < columns; j++) {
                    int radial = j * RADIAL_BYTES;
                    data.putFloat(out, (float) (x + data.getDouble(radial) * width));
                    data.putFloat(out + 4, (float) (y + data.getDouble(radial + 8) * width));
                    data.putFloat(out + 8, (float) (z + data.getDouble(radial + 16) * width));
                    out += VERTEX_BYTES;
                }
            }
        }
    }

    int ringOffset(int layer, int ring) {
        return output + ((layer - firstLayer) * rings + ring) * columns * VERTEX_BYTES;
    }

    float coordinate(int offset) { return data.getFloat(offset); }
    float shade(int side) { return shade[side]; }
}
