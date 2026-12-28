package io.github.genichimaruo.singulo.client;

import com.google.common.collect.ImmutableMap;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.genichimaruo.singulo.Singulo;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.ARBBaseInstance;
import org.lwjgl.opengl.ARBInstancedArrays;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL33;
import org.lwjgl.system.MemoryUtil;

/**
 * 白い絵の光をまとめて描く入れ物。輪・丸い光・棒・箱・筒は、位置と大きさと色を1件（{@link #STRIDE} バイト）だけ書き、
 * 面の頂点は GPU（{@code fx_batch.vsh}）が作る。{@link FxDraw} の部品は受け口がこれなら自動でこちらを使う。
 * <p>
 * 決まった部品でない形は、ふつうの {@link VertexConsumer} として4頂点ずつ受け取り、面1枚を1件にする。
 * 半透明の光は、件ごとに遠い順に並べる（輪は8つの面ごとに分けるので、輪の手前半分と奥半分は別々に並ぶ）。
 * 続く件が同じ大きさなら1回の描画にまとめる。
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
        TUBE,
        /** 不透明の白い部品（entityCutoutNoCull と同じ）。箱・棒・球だけ形を GPU で作る。順によらないので並べない。 */
        SOLID
    }

    /** 光を件で受け取れる受け口（FxBatch そのもの、またはそれを包んだもの）。 */
    interface Target {
        /** カメラ相対の位置 (x, y, z) の部品を書く先。件で受け取れなければ null。 */
        @Nullable
        FxBatch batch(float x, float y, float z);
    }

    // fx_batch.vsh の定数と同じ
    private static final int QUAD = 0, RING = 1, DISC = 2, BEAM = 3, CABLE = 4, SHEATH = 5, BOX = 6, PULSE = 7, TUBE = 8, SPHERE = 9;
    /** 1件: 位置と向き（vec4 が3つ）、大きさ（vec4）、色4つ、法線4つ。 */
    static final int STRIDE = 96;
    private static final int PARAM = 48, COLOR = 64, NORMAL = 80;
    /** 輪を何枚ずつ1件にするか。 */
    private static final int ARC = 8;
    /** これより少ない件の並びは、前後の件と同じ描画にまとめる（使わない面はシェーダーがつぶす）。 */
    private static final int SHORT_RUN = 24;

    @Nullable
    private static ShaderInstance shader, tubeShader, solidShader;
    /** 頂点の属性の名前（番号の割り当てに使う。並びと型は {@link #attributes} が決める）。 */
    private static final VertexFormat FORMAT = format("M0", "M1", "M2", "Param", "C0", "C1", "C2", "C3", "N0", "N1", "N2", "N3");

    static VertexFormat format(String... names) {
        var elements = ImmutableMap.<String, com.mojang.blaze3d.vertex.VertexFormatElement>builder();
        for (String name : names) elements.put(name, DefaultVertexFormat.ELEMENT_POSITION);
        return new VertexFormat(elements.build());
    }

    private static int vertexArray, instanceBuffer;
    /** 検査だけが切り替える（false なら、面の頂点を CPU で作る描き方）。 */
    static boolean enabled = true;

    private final Look look;
    private long data;
    private int capacity, count;
    /** 件ごとの、カメラからの距離の2乗と面の数（0 なら {@link #bodies} の番号が data の先頭にある）。 */
    private float[] distance = new float[64];
    private byte[] quads = new byte[64];
    private final List<Body> bodies = new ArrayList<>();

    /** 自分のバッファを持つ形（銀河）。ほかの光と一緒に遠い順に並ぶ。 */
    interface Body {
        void draw(Look look);
    }

    FxBatch(Look look) {
        this.look = look;
    }

    static void registerShaders(RegisterShadersEvent event) {
        shader = tubeShader = solidShader = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Singulo.id("fx_batch"), FORMAT), s -> shader = s);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Singulo.id("fx_tube"), FORMAT), s -> tubeShader = s);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Singulo.id("fx_solid"), FORMAT), s -> solidShader = s);
        } catch (IOException e) {
            // 読めなければ、面の頂点を CPU で作る描き方で続ける
            Singulo.LOGGER.error("光をまとめて描くシェーダーを読めなかった", e);
        }
    }

    /** GPU で形を作れるか（シェーダーパックは独自の描き方で置き換えるので、使っている間はふつうの描き方にする）。 */
    static boolean available() {
        return enabled && shader != null && tubeShader != null && solidShader != null && divisor() && !GravitationalLensing.shaderPackInUse();
    }

    /** 件ごとに値を進める命令があるか。OpenGL 3.3 の機能だが、Minecraft が求める 3.2 では拡張として入っていることがある。 */
    private static boolean divisor() {
        var gl = GL.getCapabilities();
        return gl.glVertexAttribDivisor != 0 || gl.glVertexAttribDivisorARB != 0;
    }

    /** 不透明の白い部品の描き方。 */
    static final RenderType SOLID_TYPE = RenderType.entityCutoutNoCull(FxDraw.WHITE);
    /** 裏の面を描かない不透明の白い部品（カメラが大きな球の中に入っても、外が見える）。 */
    static final RenderType SOLID_CULLED_TYPE = RenderType.entitySolid(FxDraw.WHITE);

    /** 受け口が不透明の部品を件で受け取れるなら、その入れ物（箱・棒・球だけ。ほかの形は4頂点ずつ書く）。 */
    @Nullable
    static FxBatch solid(VertexConsumer consumer) {
        return consumer instanceof FxBatch batch && batch.look == Look.SOLID ? batch : null;
    }

    /** 受け口が光を件で受け取れるなら、その入れ物。 */
    @Nullable
    static FxBatch of(VertexConsumer consumer, float x, float y, float z) {
        if (consumer instanceof FxBatch batch) return batch.look == Look.SOLID ? null : batch;
        return consumer instanceof Target target ? target.batch(x, y, z) : null;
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

    /** 共有の GL の入れ物を返す。 */
    static void clear() {
        if (instanceBuffer != 0) GlStateManager._glDeleteBuffers(instanceBuffer);
        if (vertexArray != 0) GlStateManager._glDeleteVertexArrays(vertexArray);
        instanceBuffer = vertexArray = 0;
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
        return add(kind, faces, x * x + y * y + z * z);
    }

    private long add(int kind, int faces, float squared) {
        if (count == capacity) {
            capacity = Math.max(64, capacity * 2);
            data = MemoryUtil.nmemReallocChecked(data, (long) capacity * STRIDE);
            distance = Arrays.copyOf(distance, capacity);
            quads = Arrays.copyOf(quads, capacity);
        }
        distance[count] = squared;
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
        Vector3f n = pose.normal().transform(x, y, z, scratch);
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

    /** 不透明の箱。light は明るさ（重ねる色はなし）。 */
    void solidBox(PoseStack.Pose pose, float x0, float y0, float z0, float x1, float y1, float z1, int light, int rgb, int alpha) {
        if (alpha <= 0) return;
        box(pose, x0, y0, z0, x1, y1, z1, rgb, alpha);
        shade(data + (count - 1L) * STRIDE, light);
    }

    /** 不透明の四角い棒（向きを変えた箱）。a・b は軸に直交する向きで、長さは太さの半分。 */
    void solidRod(PoseStack.Pose pose, Vec3 from, Vec3 to, Vec3 a, Vec3 b, int light, int rgb) {
        Vec3 axis = to.subtract(from), start = from.subtract(a).subtract(b), w = axis.normalize();
        // 側面の法線は内向き: 頂点で書く FxDraw.rod で見えている面と、明るさをそろえる
        Vec3 u = a.normalize().scale(-1), v = b.normalize().scale(-1);
        Vector3f corner = pose.pose().transformPosition((float) start.x, (float) start.y, (float) start.z, scratch);
        long at = next(BOX, 6, corner.x, corner.y, corner.z);
        axes(at, pose.pose(), corner.x, corner.y, corner.z, a.scale(2), b.scale(2), axis);
        color(at, 0, rgb, 255);
        poseNormal(at, 0, pose, (float) u.x, (float) u.y, (float) u.z);
        poseNormal(at, 1, pose, (float) v.x, (float) v.y, (float) v.z);
        poseNormal(at, 2, pose, (float) w.x, (float) w.y, (float) w.z);
        shade(at, light);
    }

    /** 不透明の球。中心は pose の原点。緯度の帯ごとに1件。 */
    void solidSphere(PoseStack.Pose pose, float r, int light, int rgb) {
        Matrix4f m = pose.pose();
        for (int band = 0; band < FxDraw.SPHERE_LAT; band++) {
            long at = next(SPHERE, FxDraw.SPHERE_LON, m.m30(), m.m31(), m.m32());
            put(at, m.m00() * r, m.m10() * r, m.m20() * r, m.m30());
            put(at + 16, m.m01() * r, m.m11() * r, m.m21() * r, m.m31());
            put(at + 32, m.m02() * r, m.m12() * r, m.m22() * r, m.m32());
            color(at, 0, rgb, 255);
            MemoryUtil.memPutInt(at + COLOR + 4, band);
            poseNormal(at, 0, pose, 1, 0, 0);
            poseNormal(at, 1, pose, 0, 1, 0);
            poseNormal(at, 2, pose, 0, 0, 1);
            shade(at, light);
        }
    }

    private static void shade(long at, int light) {
        float shade = shade(light, OverlayTexture.NO_OVERLAY);
        put(at + PARAM, shade, shade, shade, shade);
    }

    /** 明るさ（8ビット2つ）と重ねる色の位置（4ビット2つ）を、float で正確に表せる24ビットの整数に詰める。 */
    static float shade(int light, int overlay) {
        return light & 255 | (light >> 16 & 255) << 8 | (overlay & 15) << 16 | (overlay >> 16 & 15) << 20;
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
    private final int[] cornerLights = new int[4], cornerOverlays = new int[4];

    /** 4頂点そろった面を1件にする。 */
    private void closeQuad() {
        if (corner < 3) return;
        corner = -1;
        float[] p = corners;
        float x = (p[0] + p[6]) / 2, y = (p[1] + p[7]) / 2, z = (p[2] + p[8]) / 2;
        long at = add(QUAD, 1, x * x + y * y + z * z);
        for (int i = 0; i < 12; i++) MemoryUtil.memPutFloat(at + i * 4L, p[i]);
        for (int i = 0; i < 4; i++) {
            MemoryUtil.memPutInt(at + COLOR + i * 4L, cornerColors[i]);
            MemoryUtil.memPutInt(at + NORMAL + i * 4L, cornerNormals[i]);       // 4つ目の値は 0（QUAD）
        }
        if (look == Look.SOLID) {
            for (int i = 0; i < 4; i++) MemoryUtil.memPutFloat(at + PARAM + i * 4L, shade(cornerLights[i], cornerOverlays[i]));
        }
    }

    @Override
    public VertexConsumer vertex(double x, double y, double z) {
        if (corner == 3) closeQuad();
        corner++;
        corners[corner * 3] = (float) x;
        corners[corner * 3 + 1] = (float) y;
        corners[corner * 3 + 2] = (float) z;
        cornerColors[corner] = -1;
        cornerNormals[corner] = 0;
        cornerLights[corner] = 0;
        cornerOverlays[corner] = OverlayTexture.NO_OVERLAY;
        return this;
    }

    @Override
    public VertexConsumer color(int red, int green, int blue, int alpha) {
        cornerColors[corner] = red & 255 | (green & 255) << 8 | (blue & 255) << 16 | (alpha & 255) << 24;
        return this;
    }

    @Override
    public VertexConsumer uv(float u, float v) {
        return this;
    }

    @Override
    public VertexConsumer overlayCoords(int u, int v) {
        cornerOverlays[corner] = u & 0xFFFF | v << 16;
        return this;
    }

    @Override
    public VertexConsumer uv2(int u, int v) {
        cornerLights[corner] = u & 0xFFFF | v << 16;
        return this;
    }

    @Override
    public VertexConsumer normal(float x, float y, float z) {
        cornerNormals[corner] = unit(x) & 255 | (unit(y) & 255) << 8 | (unit(z) & 255) << 16;
        return this;
    }

    /** 面は次の頂点を書くときか、描くときに閉じる。 */
    @Override
    public void endVertex() {}

    @Override
    public void defaultColor(int red, int green, int blue, int alpha) {}

    @Override
    public void unsetDefaultColor() {}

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
            Run last = runs.isEmpty() ? null : runs.get(runs.size() - 1);
            if (last != null && last.faces != 0 && (end - i < SHORT_RUN || last.to - last.from < SHORT_RUN)) {
                runs.set(runs.size() - 1, new Run(last.from, end, Math.max(last.faces, faces)));
            } else {
                runs.add(new Run(i, end, faces));
            }
            i = end;
        }
        return runs;
    }

    /** まとめた光を type の描き方で描き、depth があれば同じ形の明るい所だけ深度も書いて、空にする。 */
    void draw(RenderType type, @Nullable RenderType depth) {
        if (isEmpty()) return;
        long sorted = 0;
        try {
            int[] order = order(distance, quads, count, look == Look.LIT || look == Look.PLAIN);
            List<Run> runs = runs(order, quads);
            sorted = MemoryUtil.nmemAllocChecked((long) count * STRIDE);
            for (int i = 0; i < count; i++) {
                MemoryUtil.memCopy(data + (long) order[i] * STRIDE, sorted + (long) i * STRIDE, STRIDE);
            }
            upload(sorted, count);
            draw(type, order, runs, false);
            if (depth != null) draw(depth, order, runs, true);
        } finally {
            if (sorted != 0) MemoryUtil.nmemFree(sorted);
            reset();
        }
    }

    private static void upload(long sorted, int count) {
        if (vertexArray == 0) {
            vertexArray = GlStateManager._glGenVertexArrays();
            instanceBuffer = GlStateManager._glGenBuffers();
        }
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, instanceBuffer);
        GL15.nglBufferData(GL15.GL_ARRAY_BUFFER, (long) count * STRIDE, sorted, GL15.GL_STREAM_DRAW);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
    }

    private void draw(RenderType type, int[] order, List<Run> runs, boolean depthOnly) {
        ShaderInstance program = switch (look) {
            case TUBE -> tubeShader;
            case SOLID -> solidShader;
            default -> shader;
        };
        type.setupRenderState();
        try {
            int most = 0;
            for (Run run : runs) most = Math.max(most, run.faces);
            boolean bound = false;
            for (Run run : runs) {
                if (run.faces == 0) {
                    if (depthOnly) continue;                    // 銀河は深度を書かない
                    if (bound) unbind(program);
                    bound = false;
                    bodies.get(MemoryUtil.memGetInt(data + (long) order[run.from] * STRIDE)).draw(look);
                    continue;
                }
                if (!bound) bind(program, most, depthOnly);
                bound = true;
                drawRun(run);
            }
            if (bound) unbind(program);
        } finally {
            type.clearRenderState();
        }
    }

    private void bind(ShaderInstance program, int faces, boolean depthOnly) {
        program.safeGetUniform("Look").set((float) look.ordinal());
        program.safeGetUniform("DepthOnly").set(depthOnly ? 1F : 0F);
        apply(program, look);
        VertexBuffer.unbind();                                  // バニラが覚えている結び付けも忘れさせる
        GlStateManager._glBindVertexArray(vertexArray);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, instanceBuffer);
        RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS).bind(faces * 6);
        attributes(0);
    }

    /** いまの行列・霧・光の向き・絵を渡して、シェーダーを掛ける（{@code VertexBuffer.drawWithShader} と同じ値）。 */
    static void apply(ShaderInstance program, Look look) {
        for (int i = 0; i < 3; i++) program.setSampler("Sampler" + i, RenderSystem.getShaderTexture(i));
        if (program.MODEL_VIEW_MATRIX != null) program.MODEL_VIEW_MATRIX.set(RenderSystem.getModelViewMatrix());
        if (program.PROJECTION_MATRIX != null) program.PROJECTION_MATRIX.set(RenderSystem.getProjectionMatrix());
        if (program.INVERSE_VIEW_ROTATION_MATRIX != null) program.INVERSE_VIEW_ROTATION_MATRIX.set(RenderSystem.getInverseViewRotationMatrix());
        if (program.COLOR_MODULATOR != null) program.COLOR_MODULATOR.set(RenderSystem.getShaderColor());
        if (program.FOG_START != null) program.FOG_START.set(RenderSystem.getShaderFogStart());
        if (program.FOG_END != null) program.FOG_END.set(RenderSystem.getShaderFogEnd());
        if (program.FOG_COLOR != null) program.FOG_COLOR.set(RenderSystem.getShaderFogColor());
        if (program.FOG_SHAPE != null) program.FOG_SHAPE.set(RenderSystem.getShaderFogShape().getIndex());
        if (program.GAME_TIME != null) program.GAME_TIME.set(RenderSystem.getShaderGameTime());
        RenderSystem.setupShaderLights(program);
        program.apply();
        // apply は JSON の混ぜ方へ戻すことがあるので、描き方が決めた混ぜ方を掛け直す
        switch (look) {
            case SOLID -> RenderSystem.disableBlend();
            case ADDITIVE, TUBE -> {
                RenderSystem.enableBlend();
                RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            }
            default -> {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
            }
        }
    }

    private static void unbind(ShaderInstance program) {
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        VertexBuffer.unbind();
        program.clear();
    }

    private static void attributes(long offset) {
        boolean core = GL.getCapabilities().glVertexAttribDivisor != 0;
        for (int i = 0; i < 12; i++) {
            GL20.glEnableVertexAttribArray(i);
            if (i < 4) {
                GL20.glVertexAttribPointer(i, 4, GL11.GL_FLOAT, false, STRIDE, offset + i * 16L);
            } else if (i < 8) {
                GL20.glVertexAttribPointer(i, 4, GL11.GL_UNSIGNED_BYTE, true, STRIDE, offset + COLOR + (i - 4) * 4L);
            } else {
                GL20.glVertexAttribPointer(i, 4, GL11.GL_BYTE, true, STRIDE, offset + NORMAL + (i - 8) * 4L);
            }
            if (core) {
                GL33.glVertexAttribDivisor(i, 1);
            } else {
                ARBInstancedArrays.glVertexAttribDivisorARB(i, 1);
            }
        }
    }

    private static void drawRun(Run run) {
        int type = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS).type().asGLType;
        int size = run.to - run.from;
        if (run.from == 0) {
            GL31.glDrawElementsInstanced(GL11.GL_TRIANGLES, run.faces * 6, type, 0, size);
        } else if (GL.getCapabilities().glDrawElementsInstancedBaseInstance != 0) {
            ARBBaseInstance.glDrawElementsInstancedBaseInstance(GL11.GL_TRIANGLES, run.faces * 6, type, 0, size, run.from);
        } else {
            attributes((long) run.from * STRIDE);
            GL31.glDrawElementsInstanced(GL11.GL_TRIANGLES, run.faces * 6, type, 0, size);
            attributes(0);
        }
    }
}
