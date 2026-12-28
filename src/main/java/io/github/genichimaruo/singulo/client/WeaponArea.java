package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * このフレームのアンドロイドの武器の光が、画面のどこにあるか。光の届かないレンズに、武器の層のコピーと描画をさせないために使う
 * （画面全体のコピーなので、レンズの組が多いと重い）。
 */
final class WeaponArea {
    /** 画面の範囲（UV）。 */
    record Rect(float minX, float minY, float maxX, float maxY) {
        boolean overlaps(float x0, float y0, float x1, float y1) {
            return minX < x1 && maxX > x0 && minY < y1 && maxY > y0;
        }
    }

    /** アンドロイド1体ぶんの光を囲む箱（カメラからの相対位置。minX, minY, minZ, maxX, maxY, maxZ）。 */
    private static final List<float[]> BOXES = new ArrayList<>();

    private WeaponArea() {}

    static void clear() {
        BOXES.clear();
    }

    static float[] box() {
        float inf = Float.POSITIVE_INFINITY;
        float[] box = {inf, inf, inf, -inf, -inf, -inf};
        BOXES.add(box);
        return box;
    }

    /** 光の箱を画面の範囲に直す。カメラの後ろにかかるものは画面全体。 */
    static List<Rect> onScreen(Matrix4f projection, Matrix4f view) {
        List<Rect> rects = new ArrayList<>();
        Matrix4f clip = new Matrix4f(projection).mul(view);
        Vector4f corner = new Vector4f();
        for (float[] box : BOXES) {
            if (box[0] > box[3]) continue;
            float minX = 1, minY = 1, maxX = 0, maxY = 0;
            for (int i = 0; i < 8; i++) {
                clip.transform(corner.set(box[(i & 1) * 3], box[1 + (i >> 1 & 1) * 3], box[2 + (i >> 2 & 1) * 3], 1));
                if (corner.w <= 0.05F) {
                    minX = minY = 0;
                    maxX = maxY = 1;
                    break;
                }
                float x = corner.x / corner.w * 0.5F + 0.5F, y = corner.y / corner.w * 0.5F + 0.5F;
                minX = Math.min(minX, x);
                minY = Math.min(minY, y);
                maxX = Math.max(maxX, x);
                maxY = Math.max(maxY, y);
            }
            if (minX < 1 && maxX > 0 && minY < 1 && maxY > 0) rects.add(new Rect(minX, minY, maxX, maxY));
        }
        return rects;
    }

    /** 頂点をそのまま target へ渡しながら、box を広げる。 */
    record Tracker(VertexConsumer target, float[] box) implements VertexConsumer {
        private void include(float x, float y, float z) {
            box[0] = Math.min(box[0], x);
            box[1] = Math.min(box[1], y);
            box[2] = Math.min(box[2], z);
            box[3] = Math.max(box[3], x);
            box[4] = Math.max(box[4], y);
            box[5] = Math.max(box[5], z);
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            include(x, y, z);
            target.addVertex(x, y, z);
            return this;
        }

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light,
                              float normalX, float normalY, float normalZ) {
            include(x, y, z);
            target.addVertex(x, y, z, color, u, v, overlay, light, normalX, normalY, normalZ);
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            target.setColor(red, green, blue, alpha);
            return this;
        }

        @Override
        public VertexConsumer setColor(int color) {
            target.setColor(color);
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            target.setLineWidth(width);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            target.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            target.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            target.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            target.setNormal(x, y, z);
            return this;
        }
    }
}
