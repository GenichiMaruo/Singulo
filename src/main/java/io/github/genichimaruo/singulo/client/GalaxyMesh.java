package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.TextureFormat;
import io.github.genichimaruo.singulo.Singulo;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL31;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * 銀河1つの雲と星の形。種ごとに一度だけ GPU へ送り、回転・目への正対・またたき・誕生の広がりはシェーダー（{@code galaxy.vsh}）が計算する。
 * <p>
 * 1つの並びに「円盤の奥の星 → 雲 → 手前の星」の順で入れるので、面を並べ替えずに正しく重なる。星はどちらの側にもなりうるので両方に入れ、
 * シェーダーが見る向きに合う方だけを残す。四角形1枚を {@link #WORDS} 個の値にして、テクセルバッファーで渡す。
 */
final class GalaxyMesh {
    private static final int WORDS = 10;
    /** またたきの速さをそろえる刻み。時刻を {@link #TIME_WRAP} で割った余りにしても、位相が飛ばない。 */
    static final int TIME_WRAP = 65536;
    /** 形を覚えておく数（{@link GalaxyDraw} の形と同じ）と、雲の粗さの段階。 */
    private static final int LIMIT = 24, STEPS = 3;
    /** 形1つに要るテクセルの数の上限より大きい、環境が持つべき大きさ。 */
    private static final int TEXELS = 1 << 18;

    private static final RenderPipeline[] PIPELINES = new RenderPipeline[FxBatch.Look.TUBE.ordinal()];

    static {
        for (int i = 0; i < PIPELINES.length; i++) {
            var look = FxBatch.Look.values()[i];
            PIPELINES[i] = FxBatch.look(look, "galaxy_" + FxBatch.name(look), "core/fx_batch").withVertexShader(Singulo.id("core/galaxy"))
                    .withUniform("Quads", UniformType.TEXEL_BUFFER, TextureFormat.RGBA8).withUniform("GalaxyView", UniformType.UNIFORM_BUFFER).build();
        }
    }

    private static final Map<GalaxyCloud, GalaxyMesh[]> CACHE = new LinkedHashMap<>(16, 0.75F, true);
    private static int limit;

    private final GpuBuffer buffer;
    private final int quads;

    static void registerShaders(RegisterRenderPipelinesEvent event) {
        for (RenderPipeline pipeline : PIPELINES) event.registerPipeline(pipeline);
    }

    static boolean available() {
        if (!FxBatch.available()) return false;
        if (limit == 0) limit = GL11.glGetInteger(GL31.GL_MAX_TEXTURE_BUFFER_SIZE);
        return limit >= TEXELS;
    }

    /** ワールドを出るとき。 */
    static void clear() {
        CACHE.values().forEach(GalaxyMesh::close);
        CACHE.clear();
    }

    private static void close(GalaxyMesh[] meshes) {
        for (GalaxyMesh mesh : meshes) {
            if (mesh != null) mesh.buffer.close();
        }
    }

    /** 雲を step 升ごとに粗くした形（step は 1・2・4）。 */
    static GalaxyMesh of(GalaxyDraw.Shape shape, int step) {
        GalaxyMesh[] meshes = CACHE.get(shape.cloud());
        if (meshes == null) {
            if (CACHE.size() >= LIMIT) {
                var oldest = CACHE.entrySet().iterator();
                close(oldest.next().getValue());
                oldest.remove();
            }
            CACHE.put(shape.cloud(), meshes = new GalaxyMesh[STEPS]);
        }
        int level = Integer.numberOfTrailingZeros(step);
        if (meshes[level] == null) meshes[level] = new GalaxyMesh(shape, step);
        return meshes[level];
    }

    private GalaxyMesh(GalaxyDraw.Shape shape, int step) {
        int side = GalaxyCloud.CELLS / step;
        var out = new Writer(side * side + shape.stars().length * 6);
        try {
            stars(shape, out, -1);
            cloud(shape, out, step);
            stars(shape, out, 1);
            quads = out.quads;
            buffer = RenderSystem.getDevice().createBuffer(() -> "Singulo galaxy", GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER, out.buffer.flip());
        } finally {
            MemoryUtil.memFree(out.buffer);
        }
    }

    private static final class Writer {
        private final ByteBuffer buffer;
        private int quads;

        Writer(int most) {
            buffer = MemoryUtil.memAlloc(most * WORDS * 4);
        }

        Writer put(float... values) {
            for (float value : values) buffer.putFloat(value);
            return this;
        }

        Writer color(int argb) {
            buffer.put((byte) (argb >> 16)).put((byte) (argb >> 8)).put((byte) argb).put((byte) (argb >>> 24));
            return this;
        }
    }

    private static void cloud(GalaxyDraw.Shape shape, Writer out, int step) {
        GalaxyCloud map = shape.cloud();
        for (int j = 0; j < GalaxyCloud.CELLS; j += step) {
            float z0 = GalaxyCloud.coordinate(j), z1 = GalaxyCloud.coordinate(j + step);
            for (int i = 0; i < GalaxyCloud.CELLS; i += step) {
                int a, b, c, d;
                if (shape.mosaic()) {
                    a = b = c = d = map.at(i + step / 2, j + step / 2);
                } else {
                    a = map.at(i, j);
                    b = map.at(i + step, j);
                    c = map.at(i + step, j + step);
                    d = map.at(i, j + step);
                }
                if (((a | b | c | d) >>> 24) < 7) continue;
                out.put(GalaxyCloud.coordinate(i), z0, GalaxyCloud.coordinate(i + step), z1).color(a).color(b).color(c).color(d).put(0, 0);
                out.quads++;
            }
        }
    }

    private static void stars(GalaxyDraw.Shape shape, Writer out, int order) {
        GalaxyDraw.Star[] stars = shape.stars();
        for (int i = 0; i < stars.length; i++) {
            sprite(out, stars[i], i, order);
            if (stars[i].size() > 0.036F && !shape.mosaic()) {
                // ひときわ明るい星の光芒
                sprite(out, stars[i], i, order * 2);
                sprite(out, stars[i], i, order * 3);
            }
        }
    }

    /** order の絶対値: 1 は星、2 は横の光芒、3 は縦の光芒。 */
    private static void sprite(Writer out, GalaxyDraw.Star star, int index, int order) {
        out.put(star.r() * Mth.cos(star.angle()), star.y(), star.r() * Mth.sin(star.angle()), star.r(), star.size(), star.phase(),
                twinkle(star.twinkle())).color(0xFF000000 | star.rgb()).put(order, index);
        out.quads++;
    }

    /** {@link #TIME_WRAP} tick でちょうど整数回またたく、いちばん近い速さ。 */
    static float twinkle(float rate) {
        return (float) (Math.round(rate * TIME_WRAP / Math.TAU) * Math.TAU / TIME_WRAP);
    }

    /**
     * 1回の描画の値。pose は銀河の座標（半径が 1）からカメラ相対の座標へ。cloud・stars・mode・extra の意味は {@code galaxy.vsh}。
     */
    record View(Matrix4f pose, Vector3f axisX, Vector3f axisZ, Vector3f normal, Vector3f right, Vector3f up, Vector3f toward,
                Vector4f cloud, Vector4f stars, Vector4f mode, Vector4f extra) {}

    /** view の見え方で描く形。 */
    FxBatch.Body placed(View view) {
        return new Placed(this, view);
    }

    private record Placed(GalaxyMesh mesh, View view) implements FxBatch.Body {
        @Override
        public void draw(FxBatch.Look look) {
            mesh.draw(view, look);
        }

        @Override
        public FxBatch.Body moved(Matrix4f transform) {
            var v = view;
            return new Placed(mesh, new View(new Matrix4f(transform).mul(v.pose), v.axisX, v.axisZ, v.normal, v.right, v.up, v.toward,
                    v.cloud, v.stars, v.mode, v.extra));
        }
    }

    private void draw(View view, FxBatch.Look look) {
        if (buffer.isClosed()) return;
        var transform = FxBatch.transform(0);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var uniform = Std140Builder.onStack(stack, 224).putMat4f(view.pose);
            for (Vector3f v : new Vector3f[]{view.axisX, view.axisZ, view.normal, view.right, view.up, view.toward}) uniform.putVec4(v.x, v.y, v.z, 0);
            uniform.putVec4(view.cloud).putVec4(view.stars).putVec4(view.mode).putVec4(view.extra);
            try (GpuBuffer data = RenderSystem.getDevice().createBuffer(() -> "Singulo galaxy view", GpuBuffer.USAGE_UNIFORM, uniform.get());
                 var pass = FxBatch.pass("Singulo galaxy")) {
                pass.setPipeline(PIPELINES[look.ordinal()]);
                pass.setUniform("DynamicTransforms", transform);
                pass.setUniform("GalaxyView", data);
                pass.setUniform("Quads", buffer);
                FxBatch.quads(pass, quads, 1);
            }
        }
    }
}
