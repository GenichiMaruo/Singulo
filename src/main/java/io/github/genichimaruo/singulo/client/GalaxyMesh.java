package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import io.github.genichimaruo.singulo.Singulo;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryUtil;

/**
 * 銀河1つの雲と星の形。種ごとに一度だけ GPU へ送り、回転・目への正対・またたき・誕生の広がりはシェーダー（{@code galaxy.vsh}）が計算する。
 * <p>
 * 1つの並びに「円盤の奥の星 → 雲 → 手前の星」の順で入れるので、面を並べ替えずに正しく重なる。星はどちらの側にもなりうるので両方に入れ、
 * シェーダーが見る向きに合う方だけを残す。
 */
final class GalaxyMesh {
    private static final int STRIDE = 52;
    /** またたきの速さをそろえる刻み。時刻を {@link #TIME_WRAP} で割った余りにしても、位相が飛ばない。 */
    static final int TIME_WRAP = 65536;
    /** 形を覚えておく数（{@link GalaxyDraw} の形と同じ）と、雲の粗さの段階。 */
    private static final int LIMIT = 24, STEPS = 3;

    @Nullable
    private static ShaderInstance shader;
    private static final VertexFormat FORMAT = VertexFormat.builder().add("Place", VertexFormatElement.POSITION)
            .add("Corner", VertexFormatElement.POSITION).add("Tint", VertexFormatElement.COLOR).add("Cell", VertexFormatElement.POSITION).build();
    private static final Map<GalaxyCloud, GalaxyMesh[]> CACHE = new LinkedHashMap<>(16, 0.75F, true);

    private int vertexArray, vertexBuffer;
    private final int quads;

    static void registerShaders(RegisterShadersEvent event) {
        shader = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Singulo.id("galaxy"), FORMAT), s -> shader = s);
        } catch (IOException e) {
            // 読めなければ、頂点を CPU で作る描き方で続ける
            Singulo.LOGGER.error("銀河のシェーダーを読めなかった", e);
        }
    }

    static boolean available() {
        return shader != null && FxBatch.available();
    }

    /** ワールドを出るとき。 */
    static void clear() {
        CACHE.values().forEach(GalaxyMesh::close);
        CACHE.clear();
    }

    private static void close(GalaxyMesh[] meshes) {
        for (GalaxyMesh mesh : meshes) {
            if (mesh == null) continue;
            GlStateManager._glDeleteBuffers(mesh.vertexBuffer);
            GlStateManager._glDeleteVertexArrays(mesh.vertexArray);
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
            vertexArray = GlStateManager._glGenVertexArrays();
            vertexBuffer = GlStateManager._glGenBuffers();
            VertexBuffer.unbind();
            GlStateManager._glBindVertexArray(vertexArray);
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, vertexBuffer);
            RenderSystem.glBufferData(GL15.GL_ARRAY_BUFFER, out.buffer.flip(), GL15.GL_STATIC_DRAW);
            int offset = 0;
            for (int i = 0; i < 4; i++) {
                boolean tint = i == 2;
                GL20.glEnableVertexAttribArray(i);
                GL20.glVertexAttribPointer(i, 4, tint ? GL11.GL_UNSIGNED_BYTE : GL11.GL_FLOAT, tint, STRIDE, offset);
                offset += tint ? 4 : 16;
            }
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            VertexBuffer.unbind();
        } finally {
            MemoryUtil.memFree(out.buffer);
        }
    }

    private static final class Writer {
        private final ByteBuffer buffer;
        private int quads;

        Writer(int most) {
            buffer = MemoryUtil.memAlloc(most * 4 * STRIDE);
        }

        void vertex(float x, float y, float z, float r, float dx, float dy, float size, float phase, int argb, float a, float b, float order, float index) {
            buffer.putFloat(x).putFloat(y).putFloat(z).putFloat(r).putFloat(dx).putFloat(dy).putFloat(size).putFloat(phase)
                    .put((byte) (argb >> 16)).put((byte) (argb >> 8)).put((byte) argb).put((byte) (argb >>> 24))
                    .putFloat(a).putFloat(b).putFloat(order).putFloat(index);
        }
    }

    private static void cloud(GalaxyDraw.Shape shape, Writer out, int step) {
        GalaxyCloud map = shape.cloud();
        for (int j = 0; j < GalaxyCloud.CELLS; j += step) {
            float z0 = GalaxyCloud.coordinate(j), z1 = GalaxyCloud.coordinate(j + step), cz = (z0 + z1) / 2;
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
                float x0 = GalaxyCloud.coordinate(i), x1 = GalaxyCloud.coordinate(i + step), cx = (x0 + x1) / 2;
                out.vertex(x0, 0, z0, 0, 0, 0, 0, 0, a, cx, cz, 0, 0);
                out.vertex(x1, 0, z0, 0, 0, 0, 0, 0, b, cx, cz, 0, 0);
                out.vertex(x1, 0, z1, 0, 0, 0, 0, 0, c, cx, cz, 0, 0);
                out.vertex(x0, 0, z1, 0, 0, 0, 0, 0, d, cx, cz, 0, 0);
                out.quads++;
            }
        }
    }

    private static void stars(GalaxyDraw.Shape shape, Writer out, int order) {
        GalaxyDraw.Star[] stars = shape.stars();
        for (int i = 0; i < stars.length; i++) {
            sprite(out, stars[i], i, 1, 1, order);
            if (stars[i].size() > 0.036F && !shape.mosaic()) {
                // ひときわ明るい星の光芒
                sprite(out, stars[i], i, 2.6F, 0.22F, order * 2);
                sprite(out, stars[i], i, 0.22F, 2.6F, order * 2);
            }
        }
    }

    private static void sprite(Writer out, GalaxyDraw.Star star, int index, float w, float h, int order) {
        float x = star.r() * Mth.cos(star.angle()), z = star.r() * Mth.sin(star.angle());
        int argb = 0xFF000000 | star.rgb();
        for (int k = 0; k < 4; k++) {
            float dx = k == 1 || k == 2 ? w : -w, dy = k >= 2 ? h : -h;
            out.vertex(x, star.y(), z, star.r(), dx, dy, star.size(), star.phase(), argb, twinkle(star.twinkle()), 0, order, index);
        }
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

    /** 今の描き方（合成・深度）で重ねる。look は {@link FxBatch.Look} の番号。 */
    void draw(View view, float look) {
        ShaderInstance program = shader;
        if (program == null) return;
        program.safeGetUniform("Look").set(look);
        program.safeGetUniform("DepthOnly").set(0F);
        program.safeGetUniform("Pose").set(view.pose);
        set(program, "AxisX", view.axisX);
        set(program, "AxisZ", view.axisZ);
        set(program, "Normal", view.normal);
        set(program, "Right", view.right);
        set(program, "Up", view.up);
        set(program, "Toward", view.toward);
        set(program, "Cloud", view.cloud);
        set(program, "Stars", view.stars);
        set(program, "Mode", view.mode);
        set(program, "Extra", view.extra);
        program.setDefaultUniforms(VertexFormat.Mode.QUADS, RenderSystem.getModelViewMatrix(), RenderSystem.getProjectionMatrix(),
                Minecraft.getInstance().getWindow());
        program.apply();
        VertexBuffer.unbind();
        GlStateManager._glBindVertexArray(vertexArray);
        var indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
        indices.bind(quads * 6);
        RenderSystem.drawElements(GL11.GL_TRIANGLES, quads * 6, indices.type().asGLType);
        VertexBuffer.unbind();
        program.clear();
    }

    private static void set(ShaderInstance program, String name, Vector3f v) {
        program.safeGetUniform(name).set(v.x, v.y, v.z);
    }

    private static void set(ShaderInstance program, String name, Vector4f v) {
        program.safeGetUniform(name).set(v.x, v.y, v.z, v.w);
    }
}
