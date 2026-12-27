package io.github.genichimaruo.singulo.client;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Straight jet tubes share the same circular cross-section and viewing angle along their axis.
 * <p>
 * Positions are written in one pass into a reused {@code float[]} (layer, ring, side; xyz per vertex). The radial
 * directions and the ring centers and radii are computed once per build, and the cosine/sine table once per side count,
 * so a build allocates nothing after the first frame. Offsets handed to the renderer are byte offsets of that layout.
 */
final class JetTubeMesh {
    static final int VERTEX_BYTES = 3 * Float.BYTES;
    private float[] positions = new float[0];
    private float[] shade = new float[0];
    private double[] radialX = new double[0], radialY = new double[0], radialZ = new double[0];
    private double[] centerX = new double[0], centerY = new double[0], centerZ = new double[0];
    private double[] widths = new double[0]; // three layer radii per ring
    private float[] cos = new float[0], sin = new float[0];
    private int tableSides = -1;
    private int columns, rings, firstLayer;

    void build(Vec3 origin, Vec3 tangent, Vec3 camera, float[] distance, float[] radius, float[] focus,
               int sides, int firstLayer) {
        this.firstLayer = firstLayer;
        rings = distance.length;
        columns = sides + 1; // Preserve both seam vertices, including Minecraft's trig table rounding.
        int floats = (3 - firstLayer) * rings * columns * 3;
        if (positions.length < floats) positions = new float[floats];
        if (shade.length < columns) {
            shade = new float[columns];
            radialX = new double[columns];
            radialY = new double[columns];
            radialZ = new double[columns];
        }
        if (centerX.length < rings) {
            centerX = new double[rings];
            centerY = new double[rings];
            centerZ = new double[rings];
            widths = new double[rings * 3];
        }
        if (sides != tableSides) {
            if (cos.length < columns) {
                cos = new float[columns];
                sin = new float[columns];
            }
            for (int j = 0; j < columns; j++) {
                float angle = j * Mth.TWO_PI / sides;
                cos[j] = Mth.cos(angle);
                sin[j] = Mth.sin(angle);
            }
            tableSides = sides;
        }
        // JetForgeLayout.axis is a horizontal unit vector. These are the two axes of the old transported frame.
        double acrossX = -tangent.z, acrossZ = tangent.x;
        Vec3 viewSide = tangent.cross(origin.subtract(camera));
        viewSide = viewSide.lengthSqr() < 1e-8 ? new Vec3(acrossX, 0, acrossZ) : viewSide.normalize();
        for (int j = 0; j < columns; j++) {
            double x = acrossX * cos[j], y = -sin[j], z = acrossZ * cos[j];
            radialX[j] = x;
            radialY[j] = y;
            radialZ[j] = z;
            shade[j] = (float) (x * viewSide.x + y * viewSide.y + z * viewSide.z);
        }
        for (int i = 0; i < rings; i++) {
            centerX[i] = origin.x + tangent.x * distance[i];
            centerY[i] = origin.y + tangent.y * distance[i];
            centerZ[i] = origin.z + tangent.z * distance[i];
            float r = radius[i], e = focus[i];
            for (int layer = 0; layer < 3; layer++) widths[i * 3 + layer] = width(layer, r, e);
        }
        float[] out = positions;
        int k = 0;
        for (int layer = firstLayer; layer < 3; layer++) {
            for (int i = 0; i < rings; i++) {
                double x = centerX[i], y = centerY[i], z = centerZ[i], width = widths[i * 3 + layer];
                for (int j = 0; j < columns; j++) {
                    out[k] = (float) (x + radialX[j] * width);
                    out[k + 1] = (float) (y + radialY[j] * width);
                    out[k + 2] = (float) (z + radialZ[j] * width);
                    k += 3;
                }
            }
        }
    }

    /** 層（0 光暈・1 プラズマ・2 芯）の太さ。r は筒の太さ、e は絞られ具合。 */
    static float width(int layer, float r, float e) {
        return switch (layer) {
            case 0 -> r * (2.4F - 0.6F * e);
            case 1 -> r * (1.05F - 0.25F * e);
            default -> r * (0.28F + 0.22F * e);
        };
    }

    int ringOffset(int layer, int ring) {
        return ((layer - firstLayer) * rings + ring) * columns * VERTEX_BYTES;
    }

    float coordinate(int offset) { return positions[offset >> 2]; }
    float shade(int side) { return shade[side]; }
}
