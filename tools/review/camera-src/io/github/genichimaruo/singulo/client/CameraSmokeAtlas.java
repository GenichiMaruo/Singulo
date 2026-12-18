package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraControllerBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.Direction;
import org.lwjgl.opengl.GL13;

/** Exercise the projection shader with known face colors, independently of world lighting and geometry. */
final class CameraSmokeAtlas {
    private static final int N = 64;

    /** Losing the shader must not replace an existing Ultra texture with a blank Standard feed. */
    static void checkFallback(CameraControllerBlockEntity controller) throws ReflectiveOperationException {
        var field = CameraAtlas.class.getDeclaredField("shader");
        field.setAccessible(true);
        var shader = field.get(null);
        try {
            field.set(null, null);
            var image = CameraSmoke.image(Minecraft.getInstance(), controller);
            if (image == null || image.getWidth() != 2048 || image.getHeight() != 1024) {
                throw new AssertionError("lost Ultra resolution on CPU fallback");
            }
        } finally {
            field.set(null, shader);
        }
    }

    static void check() {
        if (!CameraAtlas.available()) throw new AssertionError("camera projection shader unavailable");
        try (var state = new WeaponTransparency.LensLayerState(3); var atlas = new CameraAtlas()) {
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            var faces = new NativeImage[CameraProjection.FACES.length];
            var source = new TextureTarget(3 * N, 2 * N, false, Minecraft.ON_OSX);
            try (var monitor = new DynamicTexture(3 * N, 2 * N, false);
                 var panorama = new DynamicTexture(2 * N, N, false)) {
                source.bindRead();
                for (int i = 0; i < faces.length; i++) {
                    // Face index in blue, local axes in red and green, deliberately non-opaque.
                    var face = faces[i] = new NativeImage(N, N, false);
                    for (int y = 0; y < N; y++) {
                        for (int x = 0; x < N; x++) {
                            face.setPixelRGBA(x, y, 0x40000000 | ((i + 1) << 21)
                                    | (x < N / 2 ? 0x10 : 0x80) | (y < N / 2 ? 0x2000 : 0xc000));
                        }
                    }
                    face.upload(0, i % 3 * N, i / 3 * N, false);
                }
                source.unbindRead();
                NativeImage flipped = project(atlas, source, monitor, null);
                for (int i = 0; i < faces.length; i++) {
                    for (int y = 0; y < N; y++) {
                        for (int x = 0; x < N; x++) {
                            int pixel = flipped.getPixelRGBA(i % 3 * N + x, 2 * N - 1 - (i / 3 * N + y));
                            if (pixel != (0xff000000 | faces[i].getPixelRGBA(x, y))) {
                                throw new AssertionError("monitor flip/alpha at tile " + i + " pixel " + x + "," + y);
                            }
                        }
                    }
                }
                compare(faces, atlas, source, panorama, new CameraProjection(Direction.NORTH, 0, 0, 0, true, N));
                compare(faces, atlas, source, panorama, new CameraProjection(Direction.DOWN, 37, -21, 13, false, N));
                Singulo.LOGGER.info("CAMERA_SMOKE GPU monitor flip/alpha, five preview faces, mask and rotated panel");
            } finally {
                for (var face : faces) if (face != null) face.close();
                source.destroyBuffers();
            }
        }
    }

    private static NativeImage project(CameraAtlas atlas, TextureTarget source, DynamicTexture output, CameraProjection map) {
        if (!atlas.begin(output)) throw new AssertionError("camera framebuffer incomplete");
        try {
            atlas.project(source, map);
        } finally {
            atlas.detach();
        }
        output.bind();
        output.getPixels().downloadTexture(0, false);
        return output.getPixels();
    }

    private static void compare(NativeImage[] faces, CameraAtlas atlas, TextureTarget source,
                                DynamicTexture output, CameraProjection map) {
        NativeImage actual = project(atlas, source, output, map);
        try (var expected = new NativeImage(2 * N, N, false)) {
            map.project(faces, expected);
            int seams = 0;
            for (int y = 0; y < N; y++) {
                for (int x = 0; x < 2 * N; x++) {
                    int pixel = actual.getPixelRGBA(x, y);
                    if (pixel == expected.getPixelRGBA(x, y)) continue;
                    // GPU trigonometry and the CPU sine table can fall on opposite sides of an edge.
                    if (!neighbor(expected, x, y, pixel) || ++seams > N / 2) {
                        throw new AssertionError((map.preview ? "preview" : "panel") + " mismatch at " + x + "," + y);
                    }
                }
            }
        }
    }

    private static boolean neighbor(NativeImage expected, int x, int y, int pixel) {
        for (int j = Math.max(0, y - 1); j <= Math.min(N - 1, y + 1); j++) {
            for (int i = Math.max(0, x - 1); i <= Math.min(2 * N - 1, x + 1); i++) {
                if (expected.getPixelRGBA(i, j) == pixel) return true;
            }
        }
        return false;
    }
}
