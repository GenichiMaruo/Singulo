package io.github.genichimaruo.singulo.client;

import com.mojang.logging.LogUtils;
import io.github.genichimaruo.singulo.Singulo;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class JetTubeMeshGameTests {
    /** Every coordinate and shade must have the same float bits as the expansion used before 0.26.0. */
    @GameTest(template = "empty")
    public static void jetTubeMeshMatchesTheBufferExpansionBitForBit(GameTestHelper h) {
        var random = new Random(0x1E7_7E5L);
        var mesh = new JetTubeMesh();
        var reference = new Reference();
        int checked = 0;
        for (int round = 0; round < 400; round++) {
            Input in = Input.random(random);
            mesh.build(in.origin, in.tangent, in.camera, in.distance, in.radius, in.focus, in.sides, in.firstLayer);
            reference.build(in.origin, in.tangent, in.camera, in.distance, in.radius, in.focus, in.sides, in.firstLayer);
            for (int layer = in.firstLayer; layer < 3; layer++) {
                for (int i = 0; i < in.distance.length; i++) {
                    int p = mesh.ringOffset(layer, i), q = reference.ringOffset(layer, i);
                    for (int j = 0; j <= in.sides; j++) {
                        for (int axis = 0; axis < 3; axis++) {
                            int actual = Float.floatToRawIntBits(mesh.coordinate(p + axis * 4));
                            int expected = Float.floatToRawIntBits(reference.coordinate(q + axis * 4));
                            if (actual != expected) {
                                throw new AssertionError("Jet tube vertex differs in round " + round + ", layer " + layer
                                        + ", ring " + i + ", side " + j + ", axis " + axis);
                            }
                            checked++;
                        }
                        p += JetTubeMesh.VERTEX_BYTES;
                        q += JetTubeMesh.VERTEX_BYTES;
                    }
                }
            }
            for (int j = 0; j <= in.sides; j++) {
                h.assertTrue(Float.floatToRawIntBits(mesh.shade(j)) == Float.floatToRawIntBits(reference.shade(j)),
                        "Jet tube shade differs in round " + round + ", side " + j);
            }
        }
        h.assertTrue(checked > 100_000, "Too few jet tube coordinates compared: " + checked);
        h.succeed();
    }

    /** With -PtestBenchmarks=true: time and allocation of the buffer expansion and the array expansion. */
    @GameTest(template = "empty", timeoutTicks = 2400)
    public static void jetTubeMeshBenchmark(GameTestHelper h) {
        if (!Boolean.getBoolean("singulo.testBenchmarks")) {
            h.succeed();
            return;
        }
        var random = new Random(7);
        Input[] inputs = new Input[64];
        for (int i = 0; i < inputs.length; i++) inputs[i] = Input.random(random, 41, 12, 0);
        var mesh = new JetTubeMesh();
        var reference = new Reference();
        for (int warm = 0; warm < 5; warm++) {
            run(inputs, mesh, null);
            run(inputs, null, reference);
        }
        long[] before = run(inputs, null, reference), after = run(inputs, mesh, null);
        LogUtils.getLogger().info("SINGULO_BENCH jet_tube_mesh 64000 builds (41 rings, 12 sides, 3 layers) "
                + "buffer {} us {} KiB, arrays {} us {} KiB", before[0] / 1000, before[1] / 1024, after[0] / 1000, after[1] / 1024);
        h.succeed();
    }

    private static long[] run(Input[] inputs, JetTubeMesh mesh, Reference reference) {
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long bytes = threads.getCurrentThreadAllocatedBytes(), started = System.nanoTime();
        float sink = 0;
        for (int repeat = 0; repeat < 1000; repeat++) {
            for (Input in : inputs) {
                if (mesh != null) {
                    mesh.build(in.origin, in.tangent, in.camera, in.distance, in.radius, in.focus, in.sides, in.firstLayer);
                    sink += mesh.coordinate(mesh.ringOffset(2, in.distance.length - 1));
                } else {
                    reference.build(in.origin, in.tangent, in.camera, in.distance, in.radius, in.focus, in.sides, in.firstLayer);
                    sink += reference.coordinate(reference.ringOffset(2, in.distance.length - 1));
                }
            }
        }
        if (sink == Float.MIN_VALUE) LogUtils.getLogger().debug("unreachable {}", sink);
        return new long[]{System.nanoTime() - started, threads.getCurrentThreadAllocatedBytes() - bytes};
    }

    private record Input(Vec3 origin, Vec3 tangent, Vec3 camera, float[] distance, float[] radius, float[] focus,
                         int sides, int firstLayer) {
        static Input random(Random random) {
            return random(random, 2 + random.nextInt(60), random.nextBoolean() ? 8 : 12, random.nextInt(2));
        }

        static Input random(Random random, int rings, int sides, int firstLayer) {
            Vec3[] axes = {new Vec3(1, 0, 0), new Vec3(-1, 0, 0), new Vec3(0, 0, 1), new Vec3(0, 0, -1)};
            Vec3 axis = axes[random.nextInt(4)].scale(random.nextBoolean() ? 1 : -1);
            Vec3 origin = new Vec3(random.nextGaussian() * 3000, random.nextDouble() * 300 - 64, random.nextGaussian() * 3000);
            // Include a camera on the axis, where the view side falls back to the across vector.
            Vec3 camera = random.nextInt(8) == 0 ? origin.add(axis.scale(20))
                    : origin.add(random.nextGaussian() * 30, random.nextGaussian() * 10, random.nextGaussian() * 30);
            float[] distance = new float[rings], radius = new float[rings], focus = new float[rings];
            for (int i = 0; i < rings; i++) {
                distance[i] = -4 + 30F * i / rings + random.nextFloat() * 0.1F;
                radius[i] = random.nextFloat() * 3.1F;
                focus[i] = random.nextInt(5) == 0 ? 0 : random.nextFloat();
            }
            return new Input(origin, axis, camera, distance, radius, focus, sides, firstLayer);
        }
    }

    /** The direct-buffer expansion used before 0.26.0 (its layout was shared with the removed native kernel). */
    private static final class Reference {
        private static final int RADIAL_BYTES = 3 * Double.BYTES;
        private static final int RING_BYTES = 6 * Double.BYTES;
        private ByteBuffer data;
        private float[] shade = new float[0];
        private int output, columns, rings, firstLayer;

        void build(Vec3 origin, Vec3 tangent, Vec3 camera, float[] distance, float[] radius, float[] focus,
                   int sides, int firstLayer) {
            this.firstLayer = firstLayer;
            rings = distance.length;
            columns = sides + 1;
            int ringStart = columns * RADIAL_BYTES;
            output = ringStart + rings * RING_BYTES;
            int bytes = output + (3 - firstLayer) * rings * columns * JetTubeMesh.VERTEX_BYTES;
            if (data == null || data.capacity() < bytes) {
                data = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
            }
            if (shade.length < columns) shade = new float[columns];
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
                        out += JetTubeMesh.VERTEX_BYTES;
                    }
                }
            }
        }

        int ringOffset(int layer, int ring) {
            return output + ((layer - firstLayer) * rings + ring) * columns * JetTubeMesh.VERTEX_BYTES;
        }

        float coordinate(int offset) { return data.getFloat(offset); }
        float shade(int side) { return shade[side]; }
    }
}
