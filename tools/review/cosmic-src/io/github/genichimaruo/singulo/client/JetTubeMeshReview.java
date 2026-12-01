package io.github.genichimaruo.singulo.client;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Compare the straight-jet kernel to the transported frames previously used for these tubes. */
final class JetTubeMeshReview {
    record Layer(Vec3[][] points, float[][] shades) {}

    static Layer[] reference(Vec3 origin, Vec3 tangent, Vec3 camera, float[] distance, float[] radius, float[] focus,
                             int sides, int firstLayer) {
        Vec3[] centers = new Vec3[distance.length];
        for (int i = 0; i < centers.length; i++) centers[i] = origin.add(tangent.scale(distance[i]));
        Layer[] layers = new Layer[3];
        for (int layer = firstLayer; layer < 3; layer++) {
            Vec3[][] points = new Vec3[centers.length][sides + 1];
            float[][] shades = new float[centers.length][sides + 1];
            Vec3 e1 = null;
            for (int i = 0; i < centers.length; i++) {
                Vec3 t = centers[Math.min(i + 1, centers.length - 1)].subtract(centers[Math.max(i - 1, 0)]).normalize();
                if (e1 != null) e1 = e1.subtract(t.scale(e1.dot(t)));
                e1 = e1 == null || e1.lengthSqr() < 1e-6 ? t.cross(new Vec3(0, 1, 0)).normalize() : e1.normalize();
                Vec3 e2 = t.cross(e1).normalize();
                Vec3 viewSide = t.cross(centers[i].subtract(camera));
                viewSide = viewSide.lengthSqr() < 1e-8 ? e1 : viewSide.normalize();
                float width = radius[i] * switch (layer) {
                    case 0 -> 2.4F - 0.6F * focus[i];
                    case 1 -> 1.05F - 0.25F * focus[i];
                    default -> 0.28F + 0.22F * focus[i];
                };
                for (int j = 0; j <= sides; j++) {
                    float angle = j * Mth.TWO_PI / sides;
                    Vec3 radial = e1.scale(Mth.cos(angle)).add(e2.scale(Mth.sin(angle)));
                    points[i][j] = centers[i].add(radial.scale(width));
                    shades[i][j] = (float) radial.dot(viewSide);
                }
            }
            layers[layer] = new Layer(points, shades);
        }
        return layers;
    }

    static void verify() {
        JetTubeMesh mesh = new JetTubeMesh();
        Vec3 origin = new Vec3(8.5, 5.75, -1.5);
        float[] distances = {0.9F, 3.16F, 11.2F};
        float[] radii = {0.6F, 2.7F, 0.05F};
        float[] focus = {0, 0.452F, 1};
        for (Vec3 axis : new Vec3[]{new Vec3(1, 0, 0), new Vec3(-1, 0, 0), new Vec3(0, 0, 1), new Vec3(0, 0, -1)}) {
            for (Vec3 camera : new Vec3[]{origin.add(axis.scale(20)), new Vec3(-8.5, 17, 2)}) {
                for (int sides : new int[]{8, 12}) {
                    for (int first = 0; first <= 1; first++) {
                        mesh.build(origin, axis, camera, distances, radii, focus, sides, first);
                        Layer[] expected = reference(origin, axis, camera, distances, radii, focus, sides, first);
                        for (int layer = first; layer < 3; layer++) {
                            for (int i = 0; i < distances.length; i++) {
                                for (int j = 0; j <= sides; j++) {
                                    Vec3 point = expected[layer].points()[i][j];
                                    int p = mesh.ringOffset(layer, i) + j * JetTubeMesh.VERTEX_BYTES;
                                    if (mesh.coordinate(p) != (float) point.x || mesh.coordinate(p + 4) != (float) point.y
                                            || mesh.coordinate(p + 8) != (float) point.z
                                            || Math.abs(mesh.shade(j) - expected[layer].shades()[i][j]) > 1e-6F) {
                                        throw new AssertionError("Straight jet geometry differs at layer " + layer + ", ring " + i + ", side " + j);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
