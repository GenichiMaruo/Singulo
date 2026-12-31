package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/** Extracts custom mesh data while world access is safe; submission retains no live block entity. */
abstract class SnapshotBlockRenderer<T extends BlockEntity> implements BlockEntityRenderer<T, SnapshotBlockRenderer.State> {
    static final class State extends BlockEntityRenderState {
        List<Batch> geometry = List.of();
        List<ModelSubmissions.Draw> models = List.of();
    }
    /** 描き方ごとの、記録した頂点と、GPU で形を作る光の部品（なければ null）。 */
    record Batch(RenderType type, Mesh mesh, FxBatch.@Nullable Parts parts) {}

    /**
     * 記録した頂点。毎フレーム何万個にもなるため、1頂点ごとの物は作らず配列に詰める。
     * 足りなくなったら次の配列を足すだけで、書いた頂点はコピーしない。
     */
    static final class Mesh {
        /** x, y, z, 色, u, v, オーバーレイ, 光, 法線 x, y, z, 線の太さ。小数はビット列のまま入れる。 */
        private static final int STRIDE = 12;
        private int[][] chunks = new int[4][];
        private int last = -1;
        private int[] current = {};
        private int end;

        private void add(float x, float y, float z, int color, float u, float v, int overlay, int light,
                float nx, float ny, float nz, float width) {
            if (end == current.length) grow();
            int[] d = current;
            int i = end;
            d[i] = Float.floatToRawIntBits(x);
            d[i + 1] = Float.floatToRawIntBits(y);
            d[i + 2] = Float.floatToRawIntBits(z);
            d[i + 3] = color;
            d[i + 4] = Float.floatToRawIntBits(u);
            d[i + 5] = Float.floatToRawIntBits(v);
            d[i + 6] = overlay;
            d[i + 7] = light;
            d[i + 8] = Float.floatToRawIntBits(nx);
            d[i + 9] = Float.floatToRawIntBits(ny);
            d[i + 10] = Float.floatToRawIntBits(nz);
            d[i + 11] = Float.floatToRawIntBits(width);
            end = i + STRIDE;
        }

        /** 32頂点から始め、512頂点まで倍にする。小さな部品で余らせず、大きな形で配列の数を増やしすぎない。 */
        private void grow() {
            if (++last == chunks.length) chunks = Arrays.copyOf(chunks, last * 2);
            current = chunks[last] = new int[STRIDE * (32 << Math.min(last, 4))];
            end = 0;
        }

        boolean isEmpty() { return last < 0; }

        void emit(PoseStack.Pose transform, VertexConsumer output) {
            for (int c = 0; c <= last; c++) {
                int[] d = chunks[c];
                int size = c == last ? end : d.length;
                for (int i = 0; i < size; i += STRIDE) {
                    output.addVertex(transform, Float.intBitsToFloat(d[i]), Float.intBitsToFloat(d[i + 1]), Float.intBitsToFloat(d[i + 2]))
                            .setColor(d[i + 3]).setUv(Float.intBitsToFloat(d[i + 4]), Float.intBitsToFloat(d[i + 5]))
                            .setOverlay(d[i + 6]).setLight(d[i + 7])
                            .setNormal(transform, Float.intBitsToFloat(d[i + 8]), Float.intBitsToFloat(d[i + 9]), Float.intBitsToFloat(d[i + 10]))
                            .setLineWidth(Float.intBitsToFloat(d[i + 11]));
                }
            }
        }
    }

    @Override public final State createRenderState() { return new State(); }
    @Override public final void extractRenderState(T entity, State state, float partialTick, Vec3 camera,
            ModelFeatureRenderer.@Nullable CrumblingOverlay breaking) {
        BlockEntityRenderer.super.extractRenderState(entity, state, partialTick, camera, breaking);
        Capture capture = new Capture();
        state.models = record(Vec3.atLowerCornerOf(entity.getBlockPos()),
                () -> render(entity, partialTick, new PoseStack(), capture, state.lightCoords, OverlayTexture.NO_OVERLAY));
        state.geometry = capture.finish();
    }
    /** 形を記録する。origin は、記録する座標の原点のワールドでの位置。 */
    static List<ModelSubmissions.Draw> record(Vec3 origin, Runnable draw) {
        GlowDepth.beginExtract();
        try { return ModelSubmissions.capture(() -> FxVolume.from(eye(origin), draw)); }
        finally { GlowDepth.endExtract(); }
    }
    /** 記録する形の座標（ブロックの角が原点）での、目の位置。記録中の PoseStack にはカメラの位置が入っていない。 */
    static Vector3f eye(BlockEntity be) { return eye(Vec3.atLowerCornerOf(be.getBlockPos())); }
    private static Vector3f eye(Vec3 origin) { return CameraCapture.eye().subtract(origin).toVector3f(); }
    protected abstract void render(T entity, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay);
    @Override public final void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        submitGeometry(state.geometry, pose, collector);
        ModelSubmissions.submit(state.models, pose, collector);
    }
    static void submitGeometry(List<Batch> geometry, PoseStack pose, SubmitNodeCollector collector) {
        submitGeometry(geometry, pose, collector, 0);
    }
    /** Custom mesh submits do not receive vanilla ModelFeatureRenderer's outline pass. */
    static void submitGeometry(List<Batch> geometry, PoseStack pose, SubmitNodeCollector collector, int outlineColor) {
        for (Batch batch : geometry) {
            if (GlowDepth.submitDeferred(batch,pose)) continue;
            // 飾りのガラスは、ほかの透ける物をすべて描いてから（同じ順番の中では、描き方ごとの前後が決まらない）
            OrderedSubmitNodeCollector target = batch.type() == AndroidDecorations.GLASS ? collector.order(1) : collector;
            target.submitCustomGeometry(pose, batch.type(), (transform, output) -> {
                if (!batch.type().isOutline()) batch.mesh().emit(transform, output);
                if (outlineColor != 0 && (batch.type().isOutline() || batch.type().outline().isPresent())) {
                    // Mirror ModelFeatureRenderer: use the dedicated outline source, flushed by
                    // LevelRenderer.endOutlineBatch before outline post-processing, not the normal source.
                    var outlines = Minecraft.getInstance().renderBuffers().outlineBufferSource();
                    outlines.setColor(outlineColor);
                    batch.mesh().emit(transform, outlines.getBuffer(batch.type()));
                }
            });
        }
    }
    static final class Capture implements MultiBufferSource {
        private final Map<RenderType, RecordingConsumer> buffers = new LinkedHashMap<>();
        @Override public VertexConsumer getBuffer(RenderType type) { return buffers.computeIfAbsent(type, key -> new RecordingConsumer(GlowDepth.look(key))); }
        List<Batch> finish() {
            List<Batch> result = new ArrayList<>();
            buffers.forEach((type, buffer) -> { buffer.finishVertex(); result.add(new Batch(type, buffer.mesh, buffer.finishParts())); });
            return List.copyOf(result);
        }
    }
    private static final class RecordingConsumer implements VertexConsumer, FxBatch.Target {
        private final Mesh mesh = new Mesh();
        /** 描き先が光を件で受け取れるときの、光の決め方（受け取れなければ null）。 */
        private final FxBatch.@Nullable Look look;
        private @Nullable FxBatch parts;
        RecordingConsumer(FxBatch.@Nullable Look look) { this.look = look; }
        @Override public @Nullable FxBatch batch(float x, float y, float z) {
            if (parts == null && look != null) parts = FxBatch.recorder(look);
            return parts;
        }
        FxBatch.@Nullable Parts finishParts() {
            FxBatch.Parts recorded = parts == null ? null : parts.finish();
            parts = null;
            return recorded;
        }
        private boolean pending;
        private float x,y,z,u,v,nx,ny,nz,width = 1;
        private int color = -1, overlay = OverlayTexture.NO_OVERLAY, light;
        void finishVertex() { if (pending) { mesh.add(x,y,z,color,u,v,overlay,light,nx,ny,nz,width); pending=false; } }
        @Override public VertexConsumer addVertex(float x,float y,float z) { finishVertex();this.x=x;this.y=y;this.z=z;pending=true;return this; }
        @Override public VertexConsumer setColor(int r,int g,int b,int a) { color=(a<<24)|(r<<16)|(g<<8)|b;return this; }
        @Override public VertexConsumer setColor(int value) { color=value;return this; }
        @Override public VertexConsumer setUv(float u,float v) { this.u=u;this.v=v;return this; }
        @Override public VertexConsumer setUv1(int u,int v) { overlay=(v<<16)|(u&65535);return this; }
        @Override public VertexConsumer setUv2(int u,int v) { light=(v<<16)|(u&65535);return this; }
        @Override public VertexConsumer setNormal(float x,float y,float z) { nx=x;ny=y;nz=z;return this; }
        @Override public VertexConsumer setLineWidth(float width) { this.width=width;return this; }
    }
}