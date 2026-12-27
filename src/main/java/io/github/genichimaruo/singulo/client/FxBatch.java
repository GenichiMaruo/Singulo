package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.genichimaruo.singulo.Singulo;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

/**
 * 白い絵の光をまとめて描く入れ物。輪・丸い光・棒・箱・筒は、位置と大きさと色を1件（{@link #STRIDE} バイト）だけ書き、
 * 面の頂点は GPU（{@code fx_batch.vsh}）が作る。{@link FxDraw} の部品は受け口がこれなら自動でこちらを使う。
 * <p>
 * 決まった部品でない形は、ふつうの {@link VertexConsumer} として4頂点ずつ受け取り、面1枚を1件にする。
 * 半透明の光は、件ごとに遠い順に並べる（輪は8つの面ごとに分けるので、輪の手前半分と奥半分は別々に並ぶ）。
 * 続く件が同じ大きさなら1回の描画にまとめる。
 * <p>
 * 26.1.2 では、装置の形を世界の値を読むとき（extract）に記録し、あとで位置を決めて描く。記録中の件は {@link Parts} に移し、
 * {@link #add(Parts, PoseStack.Pose)} で描く位置へ動かす。件の値は、頂点の属性ではなくテクセルバッファーで GPU へ渡す。
 */
final class FxBatch implements VertexConsumer {
    /** 光の色の決め方（シェーダーの Look）。 */
    enum Look {
        /** 面の向きで明るさが変わる（entityTranslucentEmissive と同じ）。遠い順に並べる。 */
        LIT,
        /** 色そのまま（夜空の銀河）。遠い順に並べる。 */
        PLAIN,
        /** 足し合わせ（RenderType.lightning と同じ）。順によらないので並べない。 */
        ADDITIVE,
        /** ジェットの模様を付けた筒（足し合わせ）。 */
        TUBE
    }

    /** 光を件で受け取れる受け口（FxBatch そのもの、またはそれを包んだもの）。 */
    interface Target {
        /** カメラ相対の位置 (x, y, z) の部品を書く先。件で受け取れなければ null。 */
        @Nullable FxBatch batch(float x, float y, float z);
    }

    /** 光を件で受け取る入れ物を持つ、描き込み先（{@link GlowDepth} が、記録した件をここへ移す）。 */
    interface Source extends MultiBufferSource {
        /** 件で受け取る入れ物。この描き方を頂点で受け取るなら null。 */
        @Nullable FxBatch batch(RenderType type);

        @Override
        default VertexConsumer getBuffer(RenderType type) {
            return batch(type);
        }
    }

    // fx_batch.vsh の定数と同じ
    private static final int QUAD = 0, RING = 1, DISC = 2, BEAM = 3, CABLE = 4, SHEATH = 5, BOX = 6, PULSE = 7, TUBE = 8;
    /** 1件: 位置と向き（vec4 が3つ）、大きさ（vec4）、色4つ、法線4つ。 */
    static final int STRIDE = 96;
    private static final int PARAM = 48, COLOR = 64, NORMAL = 80;
    /** 輪を何枚ずつ1件にするか。 */
    private static final int ARC = 8;
    /** これより少ない件の並びは、前後の件と同じ描画にまとめる（使わない面はシェーダーがつぶす）。 */
    private static final int SHORT_RUN = 24;

    private static final RenderPipeline[] PIPELINES = new RenderPipeline[Look.values().length];
    /** 明るい所の深度だけを書く（{@link GlowDepth#of} の光）。 */
    private static final RenderPipeline DEPTH_PIPELINE = pipeline("fx_depth", "core/fx_batch").withShaderDefine("DEPTH_ONLY")
            .withUniform("Parts", UniformType.TEXEL_BUFFER, TextureFormat.RGBA8)
            .withVertexShader(Singulo.id("core/fx_batch"))
            .withColorTargetState(new ColorTargetState(Optional.empty(), ColorTargetState.WRITE_NONE))
            .withDepthStencilState(DepthStencilState.DEFAULT).build();

    static {
        for (Look look : Look.values()) {
            var builder = look(look, "fx_" + name(look), look == Look.TUBE ? "core/jet_beam" : "core/fx_batch")
                    .withVertexShader(Singulo.id("core/fx_batch"))
                    .withUniform("Parts", UniformType.TEXEL_BUFFER, TextureFormat.RGBA8);
            if (look == Look.TUBE) builder.withUniform("Globals", UniformType.UNIFORM_BUFFER);      // 模様を流す時刻
            PIPELINES[look.ordinal()] = builder.build();
        }
    }

    static String name(Look look) {
        return look.name().toLowerCase(java.util.Locale.ROOT);
    }

    /** 頂点を GPU が番号から作る描き方。 */
    static RenderPipeline.Builder pipeline(String name, String fragment) {
        return RenderPipeline.builder(RenderPipelines.MATRICES_FOG_LIGHT_DIR_SNIPPET)
                .withLocation(Singulo.id("pipeline/" + name)).withFragmentShader(Singulo.id(fragment))
                .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.QUADS).withCull(false);
    }

    /** 光の色の決め方と重ね方。深度は比べるだけで書かない。 */
    static RenderPipeline.Builder look(Look look, String name, String fragment) {
        return pipeline(name, fragment).withShaderDefine("LOOK_" + look.name())
                .withColorTargetState(new ColorTargetState(look == Look.ADDITIVE || look == Look.TUBE ? BlendFunction.LIGHTNING : BlendFunction.TRANSLUCENT))
                .withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, false));
    }

    /** 件を送るバッファ。テクセルバッファーの大きさには上限があるので、{@link #WINDOW} 件ずつ使い回す。 */
    private static @Nullable GpuBuffer instanceBuffer;
    /** OpenGL がどの環境でも認める大きさ（65536 テクセル）に入る件の数。 */
    private static final int WINDOW = 65536 * 4 / STRIDE;
    /** 検査だけが切り替える（false なら、面の頂点を CPU で作る描き方）。 */
    static boolean enabled = true;

    private final Look look;
    private long data;
    private int capacity, count;
    /** 件ごとの、並べ替えに使う中心（xyz）と面の数（0 なら {@link #bodies} の番号が data の先頭にある）。 */
    private float[] center = new float[64 * 3];
    private byte[] quads = new byte[64];
    private final List<Body> bodies = new ArrayList<>();

    /** 自分のバッファを持つ形（銀河）。ほかの光と一緒に遠い順に並ぶ。 */
    interface Body {
        void draw(Look look);

        /** transform だけ動かした形。 */
        Body moved(Matrix4f transform);
    }

    FxBatch(Look look) {
        this.look = look;
    }

    static void registerShaders(RegisterRenderPipelinesEvent event) {
        for (RenderPipeline pipeline : PIPELINES) event.registerPipeline(pipeline);
        event.registerPipeline(DEPTH_PIPELINE);
    }

    /**
     * GPU で形を作れるか。シェーダーパックは独自の描き方で置き換えるので、使っている間はふつうの描き方にする。監視カメラの撮影中も、
     * その場で描くふつうの描き方にする。
     */
    static boolean available() {
        return enabled && !GravitationalLensing.shaderPackInUse() && !CameraCapture.capturing();
    }

    /** 受け口が光を件で受け取れるなら、その入れ物。 */
    static @Nullable FxBatch of(VertexConsumer consumer, float x, float y, float z) {
        if (consumer instanceof FxBatch batch) return batch;
        return consumer instanceof Target target ? target.batch(x, y, z) : null;
    }

    Look look() {
        return look;
    }

    boolean isEmpty() {
        closeQuad();
        return count == 0;
    }

    /** まとめた件を捨てて、メモリーを返す。 */
    void close() {
        reset();
        if (data != 0) MemoryUtil.nmemFree(data);
        data = 0;
        capacity = 0;
    }

    /** 共有の入れ物を返す。 */
    static void clear() {
        if (instanceBuffer != null) instanceBuffer.close();
        instanceBuffer = null;
        RECORDERS.forEach(FxBatch::close);
        RECORDERS.clear();
    }

    // ------------------------------------------------------------------ 記録して、あとで動かす

    /** 記録した件。描かれずに捨てられることもあるので、ネイティブのメモリーは持たない。 */
    record Parts(Look look, int[] data, float[] center, byte[] quads, List<Body> bodies) {}

    /** 記録用の入れ物の使い回し。 */
    private static final ArrayDeque<FxBatch> RECORDERS = new ArrayDeque<>();

    /** 記録を始める（{@link #finish} で返す）。 */
    static FxBatch recorder(Look look) {
        for (var it = RECORDERS.iterator(); it.hasNext(); ) {
            FxBatch idle = it.next();
            if (idle.look != look) continue;
            it.remove();
            return idle;
        }
        return new FxBatch(look);
    }

    /** 記録を終える。件がなければ null。 */
    @Nullable Parts finish() {
        Parts parts = null;
        if (!isEmpty()) {
            int[] words = new int[count * WORDS];
            MemoryUtil.memIntBuffer(data, words.length).get(words);
            parts = new Parts(look, words, Arrays.copyOf(center, count * 3), Arrays.copyOf(quads, count), List.copyOf(bodies));
        }
        reset();
        RECORDERS.push(this);
        return parts;
    }

    private static final int WORDS = STRIDE / 4;

    /** 記録した件を、pose の位置へ動かして加える。 */
    void add(Parts parts, PoseStack.Pose pose) {
        closeQuad();
        Matrix4f m = pose.pose();
        Vector3f p = new Vector3f();
        for (int i = 0; i < parts.quads.length; i++) {
            m.transformPosition(parts.center[i * 3], parts.center[i * 3 + 1], parts.center[i * 3 + 2], p);
            int from = i * WORDS, faces = parts.quads[i];
            if (faces == 0) {
                body(p.x, p.y, p.z, parts.bodies.get(parts.data[from]).moved(m));
                continue;
            }
            long at = add(0, faces, p.x, p.y, p.z);
            for (int w = 0; w < WORDS; w++) MemoryUtil.memPutInt(at + w * 4L, parts.data[from + w]);
            move(at, MemoryUtil.memGetByte(at + NORMAL + 3), pose, p);
        }
    }

    private static void move(long at, int kind, PoseStack.Pose pose, Vector3f p) {
        Matrix4f m = pose.pose();
        switch (kind) {
            case QUAD -> {
                for (int i = 0; i < 4; i++) point(at + i * 12L, 4, m, p);
            }
            case BEAM -> {
                point(at, 4, m, p);
                point(at + 16, 4, m, p);
                direction(at + 12, 16, m, p);
                direction(at + 32, 4, m, p);
            }
            case TUBE -> {
                point(at, 4, m, p);
                point(at + 16, 4, m, p);
                direction(at + 32, 4, m, p);
                direction(at + PARAM, 4, m, p);
            }
            default -> {
                for (int column = 0; column < 3; column++) direction(at + column * 4L, 16, m, p);
                point(at + 12, 16, m, p);
            }
        }
        if ((m.properties() & Matrix4f.PROPERTY_TRANSLATION) != 0) return;
        for (int i = 0; i < 4; i++) {
            long n = at + NORMAL + i * 4L;
            pose.transformNormal(MemoryUtil.memGetByte(n) / 127F, MemoryUtil.memGetByte(n + 1) / 127F, MemoryUtil.memGetByte(n + 2) / 127F, p);
            normal(at, i, p.x, p.y, p.z);
        }
    }

    /** step バイトおきに並ぶ xyz を、位置として動かす。 */
    private static void point(long at, long step, Matrix4f m, Vector3f p) {
        m.transformPosition(MemoryUtil.memGetFloat(at), MemoryUtil.memGetFloat(at + step), MemoryUtil.memGetFloat(at + step * 2), p);
        store(at, step, p);
    }

    /** 同じく、向きとして動かす。 */
    private static void direction(long at, long step, Matrix4f m, Vector3f p) {
        if ((m.properties() & Matrix4f.PROPERTY_TRANSLATION) != 0) return;
        m.transformDirection(MemoryUtil.memGetFloat(at), MemoryUtil.memGetFloat(at + step), MemoryUtil.memGetFloat(at + step * 2), p);
        store(at, step, p);
    }

    private static void store(long at, long step, Vector3f p) {
        MemoryUtil.memPutFloat(at, p.x);
        MemoryUtil.memPutFloat(at + step, p.y);
        MemoryUtil.memPutFloat(at + step * 2, p.z);
    }

    private void reset() {
        count = 0;
        corner = -1;
        bodies.clear();
    }

    // ------------------------------------------------------------------ 件を書く

    /** 新しい件の番地。x・y・z は並べ替えに使う中心（カメラ相対）。 */
    private long next(int kind, int faces, float x, float y, float z) {
        closeQuad();
        return add(kind, faces, x, y, z);
    }

    private long add(int kind, int faces, float x, float y, float z) {
        if (count == capacity) {
            capacity = Math.max(64, capacity * 2);
            data = MemoryUtil.nmemReallocChecked(data, (long) capacity * STRIDE);
            center = Arrays.copyOf(center, capacity * 3);
            quads = Arrays.copyOf(quads, capacity);
        }
        center[count * 3] = x;
        center[count * 3 + 1] = y;
        center[count * 3 + 2] = z;
        quads[count] = (byte) faces;
        long at = data + (long) count++ * STRIDE;
        MemoryUtil.memSet(at + PARAM, 0, STRIDE - PARAM);
        MemoryUtil.memPutByte(at + NORMAL + 3, (byte) kind);
        return at;
    }

    private static void put(long at, float a, float b, float c, float d) {
        MemoryUtil.memPutFloat(at, a);
        MemoryUtil.memPutFloat(at + 4, b);
        MemoryUtil.memPutFloat(at + 8, c);
        MemoryUtil.memPutFloat(at + 12, d);
    }

    private static void color(long at, int slot, int rgb, int alpha) {
        MemoryUtil.memPutInt(at + COLOR + slot * 4L,
                rgb >> 16 & 255 | rgb & 0xFF00 | (rgb & 255) << 16 | Mth.clamp(alpha, 0, 255) << 24);
    }

    private static byte unit(float n) {
        return (byte) (int) (Mth.clamp(n, -1, 1) * 127);
    }

    /** 法線。4つ目の値（種類・枚数）はそのまま残す。 */
    private static void normal(long at, int slot, float x, float y, float z) {
        long to = at + NORMAL + slot * 4L;
        MemoryUtil.memPutByte(to, unit(x));
        MemoryUtil.memPutByte(to + 1, unit(y));
        MemoryUtil.memPutByte(to + 2, unit(z));
    }

    private static void layers(long at, int layers) {
        MemoryUtil.memPutByte(at + NORMAL + 7, (byte) layers);
    }

    private final Vector3f scratch = new Vector3f();

    private void poseNormal(long at, int slot, PoseStack.Pose pose, float x, float y, float z) {
        Vector3f n = pose.transformNormal(x, y, z, scratch);
        normal(at, slot, n.x, n.y, n.z);
    }

    private static void matrix(long at, Matrix4f m) {
        put(at, m.m00(), m.m10(), m.m20(), m.m30());
        put(at + 16, m.m01(), m.m11(), m.m21(), m.m31());
        put(at + 32, m.m02(), m.m12(), m.m22(), m.m32());
    }

    private final Vector3f axisX = new Vector3f(), axisY = new Vector3f(), axisZ = new Vector3f();

    /** pose の座標での中心 c と、軸ごとの向き（長さが大きさ）。 */
    private void axes(long at, Matrix4f pose, float cx, float cy, float cz, Vec3 x, Vec3 y, Vec3 z) {
        pose.transformDirection((float) x.x, (float) x.y, (float) x.z, axisX);
        pose.transformDirection((float) y.x, (float) y.y, (float) y.z, axisY);
        pose.transformDirection((float) z.x, (float) z.y, (float) z.z, axisZ);
        put(at, axisX.x, axisY.x, axisZ.x, cx);
        put(at + 16, axisX.y, axisY.y, axisZ.y, cy);
        put(at + 32, axisX.z, axisY.z, axisZ.z, cz);
    }

    /** 両面の部品を重ねる枚数。足し合わせの光は2枚ぶんを1枚にまとめると白で頭打ちになるので、2件にする。 */
    private int copies() {
        return look == Look.ADDITIVE ? 2 : 1;
    }

    /** XZ 平面の輪の from〜to（ラジアン。+X から +Z へ）を segments 枚で。両面。 */
    void ring(PoseStack.Pose pose, float inner, float outer, float from, float to, int segments, int rgb, int alphaIn, int alphaOut) {
        if (alphaIn <= 0 && alphaOut <= 0) return;
        Matrix4f m = pose.pose();
        int arcs = arcs(segments);
        float middle = (inner + outer) / 2;
        for (int i = 0; i < arcs; i++) {
            float a = from + (to - from) * i / arcs, b = from + (to - from) * (i + 1) / arcs;
            float x = Mth.cos((a + b) / 2) * middle, z = Mth.sin((a + b) / 2) * middle;
            for (int copy = copies(); copy > 0; copy--) {
                long at = next(RING, ARC, m.m00() * x + m.m20() * z + m.m30(), m.m01() * x + m.m21() * z + m.m31(),
                        m.m02() * x + m.m22() * z + m.m32());
                matrix(at, m);
                put(at + PARAM, inner, outer, a, b);
                color(at, 0, rgb, alphaIn);
                color(at, 1, rgb, alphaOut);
                poseNormal(at, 0, pose, 0, 1, 0);
                layers(at, look == Look.ADDITIVE ? 1 : 2);
            }
        }
    }

    /** 中心 c・直交する向き u と v の面の上の、輪の from〜to（片面）。 */
    void ring(Matrix4f pose, Vec3 c, Vec3 u, Vec3 v, float inner, float outer, float from, float to, int rgb, int alphaIn, int alphaOut) {
        if (alphaIn <= 0 && alphaOut <= 0) return;
        Vector3f center = pose.transformPosition((float) c.x, (float) c.y, (float) c.z, scratch);
        long at = next(RING, ARC, center.x, center.y, center.z);
        axes(at, pose, center.x, center.y, center.z, u, Vec3.ZERO, v);
        put(at + PARAM, inner, outer, from, to);
        normal(at, 0, 0, 1, 0);                                 // 上向き: 発光の陰影で暗くならない
        color(at, 0, rgb, alphaIn);
        color(at, 1, rgb, alphaOut);
        layers(at, 1);
    }

    /** 1周を segments 枚以上で作るときの、輪の件の数。 */
    static int arcs(int segments) {
        return Mth.positiveCeilDiv(segments, ARC);
    }

    /** 幅の真ん中が明るく、bands 個の明るい所が巡る輪（片面）。from〜to は輪の角度。 */
    void pulse(Matrix4f pose, Vec3 c, Vec3 u, Vec3 v, float r0, float r1, float from, float to, int rgb, int alpha, float phase, int bands) {
        if (alpha <= 0) return;
        Vector3f center = pose.transformPosition((float) c.x, (float) c.y, (float) c.z, scratch);
        long at = next(PULSE, ARC * 2, center.x, center.y, center.z);
        axes(at, pose, center.x, center.y, center.z, u, Vec3.ZERO, v);
        put(at + PARAM, r0, r1, from, to);
        color(at, 0, rgb, alpha);
        int turn = (int) (Mth.positiveModulo(phase, Mth.TWO_PI) / Mth.TWO_PI * 65536) & 0xFFFF;
        MemoryUtil.memPutInt(at + COLOR + 8, turn >> 8 | (turn & 255) << 8 | bands << 16);
        layers(at, 1);
    }

    /** pose の XY 平面の、丸い光。middle は半径の 0.32 の所の明るさ（中心が 1）。 */
    void disc(PoseStack.Pose pose, float radius, float middle, int rgb, int alpha) {
        if (alpha <= 0) return;
        Matrix4f m = pose.pose();
        long at = next(DISC, 1, m.m30(), m.m31(), m.m32());
        matrix(at, m);
        put(at + PARAM, radius, middle, 0, 0);
        color(at, 0, rgb, alpha);
        poseNormal(at, 0, pose, 0, 0, 1);
        layers(at, 1);
    }

    /** 中心 c・向き u と v の、丸い光。 */
    void disc(Matrix4f pose, Vec3 c, Vec3 u, Vec3 v, float radius, float middle, int rgb, int alpha) {
        if (alpha <= 0) return;
        Vector3f center = pose.transformPosition((float) c.x, (float) c.y, (float) c.z, scratch);
        long at = next(DISC, 1, center.x, center.y, center.z);
        axes(at, pose, center.x, center.y, center.z, u, v, Vec3.ZERO);
        put(at + PARAM, radius, middle, 0, 0);
        color(at, 0, rgb, alpha);
        layers(at, 1);
    }

    /** from から to への光の帯（4枚の板。両面）。side・side2 は軸に直交する向きで、長さは太さの半分。normals は板ごとの法線（xyz が4つ）。 */
    void beam(PoseStack.Pose pose, Vec3 from, Vec3 to, Vec3 side, Vec3 side2, float[] normals, int rgb, int alpha) {
        if (alpha <= 0) return;
        Matrix4f m = pose.pose();
        Vector3f p = m.transformPosition((float) from.x, (float) from.y, (float) from.z, scratch);
        float ax = p.x, ay = p.y, az = p.z;
        m.transformPosition((float) to.x, (float) to.y, (float) to.z, p);
        float bx = p.x, by = p.y, bz = p.z;
        m.transformDirection((float) side.x, (float) side.y, (float) side.z, p);
        float sx = p.x, sy = p.y, sz = p.z;
        m.transformDirection((float) side2.x, (float) side2.y, (float) side2.z, p);
        float tx = p.x, ty = p.y, tz = p.z;
        for (int copy = copies(); copy > 0; copy--) {
            long at = next(BEAM, 4, (ax + bx) / 2, (ay + by) / 2, (az + bz) / 2);
            put(at, ax, ay, az, sx);
            put(at + 16, bx, by, bz, sy);
            put(at + 32, tx, ty, tz, sz);
            color(at, 0, rgb, alpha);
            for (int k = 0; k < 4; k++) poseNormal(at, k, pose, normals[k * 3], normals[k * 3 + 1], normals[k * 3 + 2]);
            layers(at, look == Look.ADDITIVE ? 1 : 2);
        }
    }

    /** 箱。面は外向きの片面で、カメラから見て奥の面を先に重ねる。 */
    void box(PoseStack.Pose pose, float x0, float y0, float z0, float x1, float y1, float z1, int rgb, int alpha) {
        if (alpha <= 0) return;
        Matrix4f m = pose.pose();
        float cx = (x0 + x1) / 2, cy = (y0 + y1) / 2, cz = (z0 + z1) / 2, sx = x1 - x0, sy = y1 - y0, sz = z1 - z0;
        long at = next(BOX, 6, m.m00() * cx + m.m10() * cy + m.m20() * cz + m.m30(), m.m01() * cx + m.m11() * cy + m.m21() * cz + m.m31(),
                m.m02() * cx + m.m12() * cy + m.m22() * cz + m.m32());
        put(at, m.m00() * sx, m.m10() * sy, m.m20() * sz, m.m00() * x0 + m.m10() * y0 + m.m20() * z0 + m.m30());
        put(at + 16, m.m01() * sx, m.m11() * sy, m.m21() * sz, m.m01() * x0 + m.m11() * y0 + m.m21() * z0 + m.m31());
        put(at + 32, m.m02() * sx, m.m12() * sy, m.m22() * sz, m.m02() * x0 + m.m12() * y0 + m.m22() * z0 + m.m32());
        color(at, 0, rgb, alpha);
        poseNormal(at, 0, pose, 1, 0, 0);
        poseNormal(at, 1, pose, 0, 1, 0);
        poseNormal(at, 2, pose, 0, 0, 1);
        layers(at, 1);
    }

    /**
     * ケーブルの腕1本の、芯の光の帯（half は断面の半分）か被膜（sheath。芯より太い half の四角い筒）。d はブロックの中心から腕の向き。
     * 明るさの波の位相は phase + slope × 中心からの距離、depth は芯の波の幅。
     */
    void cable(PoseStack.Pose pose, net.minecraft.core.Direction d, boolean sheath, float half, float phase, float slope, float depth,
               int rgb, int alpha) {
        // 腕の向きを z、残りの2軸を x・y に入れ替える
        var axis = d.getAxis();
        float dx = d.getStepX(), dy = d.getStepY(), dz = d.getStepZ();
        float ux = axis == net.minecraft.core.Direction.Axis.X ? 0 : 1, uy = 1 - ux;
        float vz = axis == net.minecraft.core.Direction.Axis.Z ? 0 : 1, vy = 1 - vz;
        Matrix4f m = pose.pose();
        float ox = (m.m00() + m.m10() + m.m20()) / 2 + m.m30(), oy = (m.m01() + m.m11() + m.m21()) / 2 + m.m31(),
                oz = (m.m02() + m.m12() + m.m22()) / 2 + m.m32();
        float ax = m.m00() * dx + m.m10() * dy + m.m20() * dz, ay = m.m01() * dx + m.m11() * dy + m.m21() * dz,
                az = m.m02() * dx + m.m12() * dy + m.m22() * dz;
        long at = next(sheath ? SHEATH : CABLE, 4, ox + ax / 4, oy + ay / 4, oz + az / 4);
        put(at, m.m00() * ux + m.m10() * uy, m.m10() * vy + m.m20() * vz, ax, ox);
        put(at + 16, m.m01() * ux + m.m11() * uy, m.m11() * vy + m.m21() * vz, ay, oy);
        put(at + 32, m.m02() * ux + m.m12() * uy, m.m12() * vy + m.m22() * vz, az, oz);
        put(at + PARAM, half, Mth.positiveModulo(phase, Mth.TWO_PI), slope, depth);
        color(at, 0, rgb, alpha);
        poseNormal(at, 0, pose, ux, uy, 0);
        poseNormal(at, 1, pose, 0, vy, vz);
        layers(at, sheath ? 1 : 2);
    }

    /**
     * ジェットの筒の1区間（{@link Look#TUBE}）。p・q は両端の中心、t0・t1 は両端での軸の向き、e0・e1 は断面の始まりの向き、
     * w は太さ、u は模様の位置。style は {@code jet_beam.fsh} の種類。
     */
    void tube(Matrix4f pose, Vec3 p, Vec3 q, Vec3 t0, Vec3 t1, Vec3 e0, Vec3 e1, float w0, float w1, float u0, float u1,
              int c0, int c1, int a0, int a1, int style, int sides) {
        Vector3f a = pose.transformPosition((float) p.x, (float) p.y, (float) p.z, scratch);
        float ax = a.x, ay = a.y, az = a.z;
        pose.transformPosition((float) q.x, (float) q.y, (float) q.z, a);
        long at = next(TUBE, sides, ax, ay, az);
        put(at, ax, ay, az, w0);
        put(at + 16, a.x, a.y, a.z, w1);
        pose.transformDirection((float) e0.x, (float) e0.y, (float) e0.z, a);
        put(at + 32, a.x, a.y, a.z, u0);
        pose.transformDirection((float) e1.x, (float) e1.y, (float) e1.z, a);
        put(at + PARAM, a.x, a.y, a.z, u1);
        color(at, 0, c0, a0);
        color(at, 1, c1, a1);
        pose.transformDirection((float) t0.x, (float) t0.y, (float) t0.z, a);
        normal(at, 0, a.x, a.y, a.z);
        pose.transformDirection((float) t1.x, (float) t1.y, (float) t1.z, a);
        normal(at, 1, a.x, a.y, a.z);
        layers(at, style + 1);
        MemoryUtil.memPutByte(at + NORMAL + 11, (byte) sides);
    }

    /** 自分のバッファで描く形。中心は (x, y, z)。 */
    void body(float x, float y, float z, Body body) {
        long at = next(QUAD, 0, x, y, z);
        MemoryUtil.memPutInt(at, bodies.size());
        bodies.add(body);
    }

    // ------------------------------------------------------------------ 頂点で受け取る（決まった部品でない形）

    private int corner = -1;
    private final float[] corners = new float[12];
    private final int[] cornerColors = new int[4], cornerNormals = new int[4];

    /** 4頂点そろった面を1件にする。 */
    private void closeQuad() {
        if (corner < 3) return;
        corner = -1;
        float[] p = corners;
        float x = (p[0] + p[6]) / 2, y = (p[1] + p[7]) / 2, z = (p[2] + p[8]) / 2;
        long at = add(QUAD, 1, x, y, z);
        for (int i = 0; i < 12; i++) MemoryUtil.memPutFloat(at + i * 4L, p[i]);
        for (int i = 0; i < 4; i++) {
            MemoryUtil.memPutInt(at + COLOR + i * 4L, cornerColors[i]);
            MemoryUtil.memPutInt(at + NORMAL + i * 4L, cornerNormals[i]);       // 4つ目の値は 0（QUAD）
        }
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        if (corner == 3) closeQuad();
        corner++;
        corners[corner * 3] = x;
        corners[corner * 3 + 1] = y;
        corners[corner * 3 + 2] = z;
        cornerColors[corner] = -1;
        cornerNormals[corner] = 0;
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        cornerColors[corner] = red & 255 | (green & 255) << 8 | (blue & 255) << 16 | (alpha & 255) << 24;
        return this;
    }

    @Override
    public VertexConsumer setColor(int argb) {
        return setColor(argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24);
    }

    @Override
    public VertexConsumer setLineWidth(float width) {
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        cornerNormals[corner] = unit(x) & 255 | (unit(y) & 255) << 8 | (unit(z) & 255) << 16;
        return this;
    }

    // ------------------------------------------------------------------ 描く

    /** 描く順（件の番号）。半透明の光は遠い順、同じ距離なら書いた順。 */
    static int[] order(float[] distance, byte[] quads, int count, boolean sorted) {
        long[] keys = new long[count];
        for (int i = 0; i < count; i++) {
            // 正の float はビット列のまま大小を比べられる。並べない光は、面の数でまとめる
            int key = sorted ? Integer.MAX_VALUE - Float.floatToRawIntBits(Math.max(0, distance[i])) : quads[i];
            keys[i] = (long) key << 32 | i;
        }
        Arrays.sort(keys);
        int[] order = new int[count];
        for (int i = 0; i < count; i++) order[i] = (int) keys[i];
        return order;
    }

    /** 1回で描く件の範囲（from から to の手前まで）と、1件の面の数。faces が 0 なら {@link Body}。 */
    record Run(int from, int to, int faces) {}

    /** 並べた順のまま、面の数が近い件をまとめる。 */
    static List<Run> runs(int[] order, byte[] quads) {
        List<Run> runs = new ArrayList<>();
        for (int i = 0; i < order.length; ) {
            int faces = quads[order[i]], end = i + 1;
            while (end < order.length && quads[order[end]] == faces) end++;
            if (faces == 0) {
                for (; i < end; i++) runs.add(new Run(i, i + 1, 0));
                continue;
            }
            Run last = runs.isEmpty() ? null : runs.getLast();
            if (last != null && last.faces != 0 && (end - i < SHORT_RUN || last.to - last.from < SHORT_RUN)) {
                runs.set(runs.size() - 1, new Run(last.from, end, Math.max(last.faces, faces)));
            } else {
                runs.add(new Run(i, end, faces));
            }
            i = end;
        }
        return runs;
    }

    /** 描き方を決めた1回の描画（描き込み先は RenderType.draw と同じ決め方）。 */
    static RenderPass pass(String name) {
        var main = Minecraft.getInstance().getMainRenderTarget();
        var color = RenderSystem.outputColorTextureOverride != null ? RenderSystem.outputColorTextureOverride : main.getColorTextureView();
        var depth = RenderSystem.outputDepthTextureOverride != null ? RenderSystem.outputDepthTextureOverride : main.getDepthTextureView();
        RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> name, color, OptionalInt.empty(), depth, OptionalDouble.empty());
        RenderSystem.bindDefaultUniforms(pass);
        return pass;
    }

    /** 今の行列と、シェーダーへ渡す1つの数（{@code ModelOffset.x}）。 */
    static GpuBufferSlice transform(float value) {
        return RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrix(), new Vector4f(1), new Vector3f(value, 0, 0), new Matrix4f());
    }

    /** 四角形 faces 枚を、頂点の番号だけで描く。 */
    static void quads(RenderPass pass, int faces, int instances) {
        var indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
        pass.setIndexBuffer(indices.getBuffer(faces * 6), indices.type());
        pass.drawIndexed(0, 0, faces * 6, instances);
    }

    /** まとめた光を描き、depth なら同じ形の明るい所だけ深度も書いて、空にする。 */
    void draw(boolean depth) {
        if (isEmpty()) return;
        long sorted = 0;
        try {
            float[] distance = new float[count];
            for (int i = 0; i < count; i++) {
                float x = center[i * 3], y = center[i * 3 + 1], z = center[i * 3 + 2];
                distance[i] = x * x + y * y + z * z;
            }
            int[] order = order(distance, quads, count, look == Look.LIT || look == Look.PLAIN);
            sorted = MemoryUtil.nmemAllocChecked((long) count * STRIDE);
            for (int i = 0; i < count; i++) {
                MemoryUtil.memCopy(data + (long) order[i] * STRIDE, sorted + (long) i * STRIDE, STRIDE);
            }
            draw(order, sorted, false);
            if (depth) draw(order, sorted, true);
        } finally {
            if (sorted != 0) MemoryUtil.nmemFree(sorted);
            reset();
        }
    }

    private void draw(int[] order, long sorted, boolean depthOnly) {
        for (int from = 0; from < count; from += WINDOW) {
            int size = Math.min(WINDOW, count - from);
            var device = RenderSystem.getDevice();
            if (instanceBuffer == null) {
                instanceBuffer = device.createBuffer(() -> "Singulo glow parts", GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER,
                        (long) WINDOW * STRIDE);
            }
            device.createCommandEncoder().writeToBuffer(instanceBuffer.slice(0, (long) size * STRIDE),
                    MemoryUtil.memByteBuffer(sorted + (long) from * STRIDE, size * STRIDE));
            List<Run> runs = runs(Arrays.copyOfRange(order, from, from + size), quads);
            var transforms = new GpuBufferSlice[runs.size()];
            for (int i = 0; i < transforms.length; i++) if (runs.get(i).faces != 0) transforms[i] = transform(runs.get(i).from);
            RenderPass pass = null;
            try {
                for (int i = 0; i < transforms.length; i++) {
                    Run run = runs.get(i);
                    if (run.faces == 0) {
                        if (depthOnly) continue;                    // 銀河は深度を書かない
                        if (pass != null) pass.close();
                        pass = null;
                        bodies.get(MemoryUtil.memGetInt(sorted + (long) (from + run.from) * STRIDE)).draw(look);
                        continue;
                    }
                    if (pass == null) {
                        pass = pass("Singulo glow parts");
                        pass.setPipeline(depthOnly ? DEPTH_PIPELINE : PIPELINES[look.ordinal()]);
                        pass.setUniform("Parts", instanceBuffer);
                    }
                    pass.setUniform("DynamicTransforms", transforms[i]);
                    quads(pass, run.faces, run.to - run.from);
                }
            } finally {
                if (pass != null) pass.close();
            }
        }
    }
}
