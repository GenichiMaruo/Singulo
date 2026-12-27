package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.Singulo;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/** 同じ部品を、頂点を CPU で作る描き方と GPU で作る描き方で描き、絵が一致することを確かめる。 */
@EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
public final class FxBatchReviewHarness {
    private static final int SIZE = 384;
    private static final List<String> failures = new ArrayList<>();
    private static int ticks;
    private static boolean done;
    private static TextureTarget target;

    private FxBatchReviewHarness() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) throws Exception {
        Minecraft mc = Minecraft.getInstance();
        if (done || mc.getOverlay() != null || ++ticks < 20) return;
        done = true;
        check("available", FxBatch.available());
        rules();
        pictures();
        if (!failures.isEmpty()) throw new IllegalStateException("fx-batch: " + failures);
        Singulo.LOGGER.info("SINGULO_FX_BATCH_REVIEW_COMPLETE");
        mc.stop();
    }

    private static void check(String label, boolean ok) {
        if (!ok) failures.add(label);
    }

    // ------------------------------------------------------------------ 並べ方と詰め方

    private static void rules() {
        float[] distance = {4, 9, 1, 9, 0};
        byte[] quads = {1, 6, 1, 1, 8};
        check("sorted far to near, ties in order", java.util.Arrays.equals(FxBatch.order(distance, quads, 5, true), new int[]{1, 3, 0, 2, 4}));
        check("unsorted groups equal sizes", java.util.Arrays.equals(FxBatch.order(distance, quads, 5, false), new int[]{0, 2, 3, 1, 4}));
        // 自分のバッファを持つ形（0）は、ほかの件とまとめず、順も変えない
        byte[] mixed = {1, 1, 0, 6, 6};
        List<FxBatch.Run> runs = FxBatch.runs(new int[]{0, 1, 2, 3, 4}, mixed);
        check("bodies split runs", runs.equals(List.of(new FxBatch.Run(0, 2, 1), new FxBatch.Run(2, 3, 0), new FxBatch.Run(3, 5, 6))));
        byte[] many = new byte[1000];
        int[] order = new int[1000];
        var random = new java.util.Random(7);
        for (int i = 0; i < many.length; i++) {
            many[i] = (byte) new int[]{0, 1, 4, 6, 8}[random.nextInt(20) == 0 ? random.nextInt(5) : i / 100 % 5];
            order[i] = i;
        }
        int next = 0;
        boolean covered = true;
        for (FxBatch.Run run : FxBatch.runs(order, many)) {
            covered &= run.from() == next;
            next = run.to();
            for (int i = run.from(); i < run.to(); i++) covered &= run.faces() == 0 ? many[i] == 0 : many[i] > 0 && many[i] <= run.faces();
        }
        check("runs cover every item once", covered && next == many.length);
        for (float rate : new float[]{0.013F, 0.21F, 1.7F}) {
            double turns = GalaxyMesh.twinkle(rate) * GalaxyMesh.TIME_WRAP / (2 * Math.PI);
            check("twinkle wraps", Math.abs(turns - Math.rint(turns)) < 0.01 && Math.abs(GalaxyMesh.twinkle(rate) - rate) < 1.0E-4F);
        }
    }

    // ------------------------------------------------------------------ 絵

    private static void pictures() throws Exception {
        target = new TextureTarget("fx batch review", SIZE, SIZE, true, false);
        fillLightmap();
        var fogBefore = RenderSystem.getShaderFog();
        RenderSystem.backupProjectionMatrix();
        var modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix().identity().rotateX(0.3F).rotateY(-0.2F);
        try (var projection = new ProjectionMatrixBuffer("fx batch review"); GpuBuffer fog = fog()) {
            RenderSystem.setProjectionMatrix(projection.getBuffer(new Matrix4f().perspective(1, 1, 0.05F, 100)), ProjectionType.PERSPECTIVE);
            RenderSystem.setShaderFog(fog.slice(0, FogRenderer.FOG_UBO_SIZE));
            Minecraft.getInstance().gameRenderer.getLighting().setupFor(Lighting.Entry.LEVEL);
            glow();
            drops();
        } finally {
            RenderSystem.outputColorTextureOverride = RenderSystem.outputDepthTextureOverride = null;
            RenderSystem.setShaderFog(fogBefore);
            modelView.popMatrix();
            RenderSystem.restoreProjectionMatrix();
            target.destroyBuffers();
        }
    }

    /** 部品の途中までかかる霧（球の距離と、描画距離の両方）。 */
    private static GpuBuffer fog() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var data = Std140Builder.onStack(stack, FogRenderer.FOG_UBO_SIZE).putVec4(new Vector4f(0.2F, 0.3F, 0.4F, 1))
                    .putFloat(2).putFloat(14).putFloat(40).putFloat(60).putFloat(100).putFloat(100);
            return RenderSystem.getDevice().createBuffer(() -> "fx batch review fog", GpuBuffer.USAGE_UNIFORM, data.get());
        }
    }

    /** タイトル画面の明るさの絵は真っ白なので、場所ごとに違う色を入れて、引く場所の誤りも見つける。 */
    private static void fillLightmap() {
        GlStateManager._bindTexture(((GlTexture) Minecraft.getInstance().gameRenderer.lightmap().texture()).glId());
        ByteBuffer pixels = MemoryUtil.memAlloc(16 * 16 * 4);
        for (int i = 0; i < 256; i++) pixels.put((byte) (40 + i % 16 * 14)).put((byte) (40 + i / 16 * 14)).put((byte) 200).put((byte) -1);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 16, 16, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels.flip());
        MemoryUtil.memFree(pixels);
        GlStateManager._bindTexture(0);
    }

    private static PoseStack pose(float turn) {
        PoseStack pose = new PoseStack();
        pose.translate(-0.6F, -1.0F, -3.2F);
        pose.mulPose(Axis.YP.rotationDegrees(35 + turn));
        pose.mulPose(Axis.XP.rotationDegrees(28));
        return pose;
    }

    private static void glow() throws Exception {
        Quaternionf camera = new Quaternionf().rotateY(0.2F).rotateX(-0.3F);
        BiConsumer<PoseStack, VertexConsumer> ring = (p, vc) -> FxDraw.ring(p.last(), vc, 0.6F, 1.2F, 0x40A0FF, 200, 30);
        BiConsumer<PoseStack, VertexConsumer> sector = (p, vc) -> FxDraw.sector(p.last(), vc, 0.4F, 1.1F, 20, 250, 0xFF9040, 180, 60);
        BiConsumer<PoseStack, VertexConsumer> light = (p, vc) -> FxDraw.billboard(p, vc, FxDraw.cameraWithin(Axis.YP.rotationDegrees(0), camera), 1.6F, 0xFFD080, 220);
        BiConsumer<PoseStack, VertexConsumer> beam = (p, vc) -> FxDraw.beam(p.last(), vc, new Vec3(-1, -0.3, 0), new Vec3(1, 0.5, 0.4), 0.2F, 0x60FF90, 120);
        BiConsumer<PoseStack, VertexConsumer> box = (p, vc) -> FxDraw.box(p, vc, -0.7F, -0.5F, -0.4F, 0.6F, 0.5F, 0.5F, LightCoordsUtil.FULL_BRIGHT, 0xC060FF, 110);
        BiConsumer<PoseStack, VertexConsumer> shape = (p, vc) -> FxDraw.octahedron(p.last(), vc, 0.6F, 0.9F, 0x80D0FF, 140);
        for (var kind : List.of(FxBatch.Look.ADDITIVE, FxBatch.Look.LIT)) {
            RenderType type = kind == FxBatch.Look.LIT ? GlowDepth.LATE_COLOR : JetForgeRenderTypes.GLOW;
            String name = kind.name().toLowerCase(java.util.Locale.ROOT);
            // 半透明の両面の輪と帯は、旧い描き方では同じ位置の表と裏の順が決まらないので、大きな違いだけを見る
            double most = kind == FxBatch.Look.ADDITIVE ? 1.5 : 8;
            compare(name + "-ring", kind, type, most, ring);
            compare(name + "-sector", kind, type, most, sector);
            compare(name + "-billboard", kind, type, 2, light);          // 旧い描き方の丸は二十角形なので、少し暗い
            compare(name + "-beam", kind, type, most, beam);
            compare(name + "-box", kind, type, 1.5, box);
            compare(name + "-quads", kind, type, 1.5, shape);
        }
    }

    private static void drops() throws Exception {
        var sprite = Minecraft.getInstance().getAtlasManager().get(new SpriteId(TextureAtlas.LOCATION_BLOCKS,
                Identifier.withDefaultNamespace("block/water_still")));
        int light = LightCoordsUtil.pack(11, 6);
        for (boolean near : new boolean[]{true, false}) {
            for (float height : new float[]{-5, -9}) {           // 見上げる・見下ろす
                PoseStack p = new PoseStack();
                p.translate(-1.5F, height, -11);
                p.mulPose(Axis.YP.rotationDegrees(25));
                float time = 137.3F, length = 5, radius = 1.8F, wobble = 0.07F;
                String name = "drop-" + (near ? "near" : "far") + (height < -6 ? "-above" : "-below");
                RenderType type = RenderTypes.entityTranslucentCullItemTarget(TextureAtlas.LOCATION_BLOCKS);
                NativeImage old = draw(() -> cpu(type, vc -> CosmicChamberRenderer.pendant(p, vc, sprite, length, radius, time, 0x40A0FF, 225,
                        light, wobble, 0.03F, -0.02F, near ? 24 : 12, near ? 18 : 8)));
                NativeImage now = draw(() -> {
                    FxBatch batch = new FxBatch(FxBatch.Look.LIT);
                    HangingDrop.add(batch, p.last(), sprite, 8, 3, length, radius, time, 0x40A0FF, 225, light, wobble, 0.03F, -0.02F, near);
                    batch.draw(false);
                    batch.close();
                });
                judge(name, old, now, null, 1.5);
            }
        }
    }

    private static void cpu(RenderType type, java.util.function.Consumer<VertexConsumer> paint) {
        try (var memory = new ByteBufferBuilder(4096)) {
            var buffers = MultiBufferSource.immediate(memory);
            paint.accept(buffers.getBuffer(type));
            buffers.endBatch();
        }
    }

    private static void compare(String name, FxBatch.Look look, RenderType type, double most, BiConsumer<PoseStack, VertexConsumer> paint) throws Exception {
        java.util.function.IntFunction<NativeImage> old = i -> draw(() -> cpu(type, vc -> paint.accept(pose(0), vc)));
        java.util.function.Function<java.util.function.Consumer<FxBatch>, NativeImage> gpu = fill -> draw(() -> {
            FxBatch batch = new FxBatch(look);
            fill.accept(batch);
            batch.draw(false);
            batch.close();
        });
        judge(name, old.apply(0), gpu.apply(batch -> paint.accept(pose(0), batch)), gpu.apply(batch -> paint.accept(pose(10), batch)), most);
        // 26.1.2 の装置と同じに、記録してから位置（と向き）を決める
        judge(name + "-moved", old.apply(1), gpu.apply(batch -> {
            PoseStack place = new PoseStack();
            place.translate(3.4F, -1.0F, -4.2F);
            PoseStack local = new PoseStack();
            local.translate(-4, 0, 1);
            local.mulPose(Axis.YP.rotationDegrees(35));
            local.mulPose(Axis.XP.rotationDegrees(28));
            batch.add(record(look, local, paint), place.last());
        }), null, most);
        judge(name + "-turned", old.apply(2), gpu.apply(batch -> batch.add(record(look, new PoseStack(), paint), pose(0).last())), null, most);
    }

    private static FxBatch.Parts record(FxBatch.Look look, PoseStack pose, BiConsumer<PoseStack, VertexConsumer> paint) {
        FxBatch recorder = FxBatch.recorder(look);
        paint.accept(pose, recorder);
        return recorder.finish();
    }

    private static NativeImage draw(Runnable paint) {
        RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(target.getColorTexture(), 0xFF1A1F26, target.getDepthTexture(), 1);
        RenderSystem.outputColorTextureOverride = target.getColorTextureView();
        RenderSystem.outputDepthTextureOverride = target.getDepthTextureView();
        try {
            paint.run();
        } finally {
            RenderSystem.outputColorTextureOverride = RenderSystem.outputDepthTextureOverride = null;
        }
        check("no GL error", GL11.glGetError() == GL11.GL_NO_ERROR);
        return ReviewScreenshot.take(target);
    }

    /** moved は少し回した絵。この検査がずれを見分けられることも、同じ物差しで確かめる。 */
    private static void judge(String name, NativeImage old, NativeImage now, NativeImage moved, double most) throws Exception {
        Path out = Path.of(System.getProperty("singulo.fxBatchOutput"));
        Files.createDirectories(out);
        old.writeToFile(out.resolve(name + "-cpu.png"));
        now.writeToFile(out.resolve(name + "-gpu.png"));
        double[] same = difference(old, now);
        Singulo.LOGGER.info("SINGULO_FX_BATCH {} covered={} mean={} off={}", name, (int) same[0], String.format("%.3f", same[1]), String.format("%.4f", same[2]));
        check(name + " drew nothing", same[0] > 2000);
        check(name + " differs", same[1] < most && (most > 2 || same[2] < 0.01));
        if (moved != null) {
            double[] other = difference(old, moved);
            check(name + " cannot tell a turn", other[1] > 1 || other[2] > 0.01);
            moved.close();
        }
        old.close();
        now.close();
    }

    /** 部品が写る画素の数と、その中での平均の差・大きく違う画素の割合。 */
    private static double[] difference(NativeImage a, NativeImage b) {
        int ground = a.getPixel(0, 0), covered = 0, off = 0;
        double sum = 0;
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                int p = a.getPixel(x, y), q = b.getPixel(x, y);
                if (p == ground && q == ground) continue;
                int most = 0;
                for (int s = 0; s < 24; s += 8) most = Math.max(most, Mth.abs((p >> s & 255) - (q >> s & 255)));
                covered++;
                sum += most;
                if (most > 10) off++;
            }
        }
        return new double[]{covered, sum / Math.max(1, covered), off / (double) Math.max(1, covered)};
    }
}
