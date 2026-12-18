package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.genichimaruo.singulo.camera.CameraOptics;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** カメラのローカル正面は北 (-Z)。頭部、撮影方向と投影先で同じ座標系を使う。 */
final class CameraProjection {
    static final int SIZE = 256;
    static final Direction[] FACES = {Direction.NORTH, Direction.EAST, Direction.WEST, Direction.UP, Direction.DOWN};
    static final float LIMIT = (float) Math.cos(Math.toRadians(110));
    final Quaternionf inverse;
    final boolean preview;
    private final int size, area;
    private int[] pixels;

    static Quaternionf mount(Direction face) {
        return CameraOptics.mount(face);
    }

    static Quaternionf turn(int yaw, int pitch, int roll) {
        return CameraOptics.turn(yaw, pitch, roll);
    }

    CameraProjection(Direction face, int yaw, int pitch, int roll, boolean preview) {
        this(face, yaw, pitch, roll, preview, SIZE);
    }

    CameraProjection(Direction face, int yaw, int pitch, int roll, boolean preview, int size) {
        this.size = size;
        area = size * size;
        this.preview = preview;
        inverse = turn(yaw, pitch, roll).conjugate();
        if (!preview) inverse.mul(mount(face).conjugate());
    }

    /** シェーダーが使えない場合だけ、投影角と画質に応じた画素の対応表を作る。 */
    private void buildMap() {
        pixels = new int[area * 2];
        Quaternionf[] transforms = new Quaternionf[FACES.length];
        for (int i = 0; i < FACES.length; i++) transforms[i] = mount(FACES[i]).conjugate();
        Vector3f ray = new Vector3f();
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < 2 * size; x++) {
                if (preview) {
                    // 制御盤は中央を設置面の正面にした正距円筒図。黒い範囲も含めて全天を確認できる。
                    float longitude = (x + 0.5F - size) * Mth.PI / size;
                    float latitude = (y + 0.5F) * Mth.PI / size;
                    ray.set(Mth.sin(longitude) * Mth.sin(latitude), Mth.cos(latitude), -Mth.cos(longitude) * Mth.sin(latitude));
                } else {
                    // 人工空パネルが参照する上下2枚のステレオ投影を逆にたどる。
                    double radius = size * ArtificialSkyTexture.RADIUS;
                    double u = (x % size + 0.5 - size / 2) / radius;
                    double v = (y + 0.5 - size / 2) / radius;
                    double squared = u * u + v * v;
                    ray.set((float) (2 * u), (float) ((x < size ? 1 : -1) * Math.max(0, 1 - squared)), (float) (2 * v)).normalize();
                }
                inverse.transform(ray);
                pixels[y * size * 2 + x] = sample(ray, transforms);
            }
        }
    }

    /** 背面は撮らない。前後の深度ではなく光軸からの角度で、円形の視野を切り出す。 */
    private int sample(Vector3f ray, Quaternionf[] transforms) {
        if (-ray.z < LIMIT) return -1;
        float ax = Math.abs(ray.x), ay = Math.abs(ray.y);
        int face = -ray.z >= Math.max(ax, ay) ? 0 : ax >= ay ? (ray.x > 0 ? 1 : 2) : (ray.y > 0 ? 3 : 4);
        transforms[face].transform(ray);
        // 読み戻したフレームバッファの原点は左下。
        int x = Mth.clamp((int) ((1 - ray.x / ray.z) * size / 2), 0, size - 1);
        int y = Mth.clamp((int) ((1 - ray.y / ray.z) * size / 2), 0, size - 1);
        return face * area + y * size + x;
    }

    void project(NativeImage[] faces, NativeImage image) {
        if (pixels == null) buildMap();
        for (int i = 0; i < pixels.length; i++) {
            int src = pixels[i];
            int rgb = src < 0 ? 0 : faces[src / area].getPixelRGBA(src % size, src % area / size);
            image.setPixelRGBA(i % (size * 2), i / (size * 2), 0xFF000000 | rgb);
        }
    }
}
