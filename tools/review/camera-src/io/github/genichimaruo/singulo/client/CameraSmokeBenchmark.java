package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.IntConsumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/** Optional render-thread measurements in the same flat world, before changing the test wall. */
final class CameraSmokeBenchmark {
    private static final int SIZE = CameraProjection.SIZE;

    static void run(ClientLevel level, BlockPos security, BlockPos sphere) {
        try (var state = new WeaponTransparency.LensLayerState(3);
             var terrain = new CameraTerrain(level, security); var around = new CameraTerrain(level, sphere)) {
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            CameraBlockEntity camera = (CameraBlockEntity) level.getBlockEntity(security);
            CameraBlockEntity dome = (CameraBlockEntity) level.getBlockEntity(sphere);
            measure("terrain", 2, i -> {
                try (var fresh = new CameraTerrain(level, security)) { fresh.update(1, Long.MAX_VALUE); }
            });
            terrain.update(1, Long.MAX_VALUE);
            try (var capture = new CameraCapture(false, SIZE);
                 var output = new DynamicTexture(CameraFeeds.WIDTH, CameraFeeds.HEIGHT, false)) {
                measure("monitor", 10, i -> capture.capture(camera, terrain, i % 45, 0, null, output, 0));
            }
            around.update(1, Long.MAX_VALUE);
            try (var capture = new CameraCapture(true, SIZE);
                 var output = new DynamicTexture(2 * SIZE, SIZE, false)) {
                for (boolean preview : new boolean[]{true, false}) {
                    measure(preview ? "preview" : "panel", 5, i -> {
                        int yaw = i % 90;
                        capture.capture(dome, around, yaw, 0,
                                new CameraProjection(dome.facing(), yaw, 0, 0, preview), output, 0);
                    });
                }
                try (var panel = new DynamicTexture(2 * SIZE, SIZE, false)) {
                    measure("preview+panel", 5, i -> {
                        int yaw = i % 90;
                        capture.capture(dome, around, yaw, 0,
                                new CameraProjection(dome.facing(), yaw, 0, 0, true), output, 0);
                        if (!capture.projectAgain(new CameraProjection(dome.facing(), yaw, 0, 0, false), panel)) {
                            throw new AssertionError("missing shared projection");
                        }
                    });
                }
            }
        }
    }

    // Include GPU completion once per batch. No forced synchronization in normal play.
    private static void measure(String name, int count, IntConsumer draw) {
        long[] samples = new long[9];
        int index = 0;
        for (int round = -3; round < samples.length; round++) {
            GL11.glFinish();
            long start = System.nanoTime();
            for (int i = 0; i < count; i++) draw.accept(index++);
            GL11.glFinish();
            if (round >= 0) samples[round] = (System.nanoTime() - start) / count;
        }
        Arrays.sort(samples);
        Singulo.LOGGER.info(String.format(Locale.ROOT, "CAMERA_BENCH %s median=%.3f ms (9 x %d, min=%.3f max=%.3f)",
                name, samples[4] / 1e6, count, samples[0] / 1e6, samples[8] / 1e6));
    }
}
