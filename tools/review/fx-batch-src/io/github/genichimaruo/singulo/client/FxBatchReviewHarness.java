package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.Singulo;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.TickEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryUtil;

/** 同じ部品を、頂点を CPU で作る描き方と GPU で作る描き方で描き、絵が一致することを確かめる。 */
@EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
public final class FxBatchReviewHarness {
    private static final int SIZE = 384;
    private static final List<String> failures = new ArrayList<>();
    private static int ticks;
    private static boolean done;
    private static TextureTarget target;
    private static final MultiBufferSource.BufferSource CPU = MultiBufferSource.immediate(new BufferBuilder(4096));

    private FxBatchReviewHarness() {}

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) throws Exception {
        if (event.phase != TickEvent.Phase.END) return;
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
        int light = LightTexture.pack(7, 13), overlay = OverlayTexture.pack(9, 3);
        int shade = (int) FxBatch.shade(light, overlay);
        check("shade keeps all bits", (shade & 255) == (light & 0xFFFF) && (shade >> 8 & 255) == light >> 16 && (shade >> 16 & 15) == 9
                && shade >> 20 == 3);
        for (float rate : new float[]{0.013F, 0.21F, 1.7F}) {
            double turns = GalaxyMesh.twinkle(rate) * GalaxyMesh.TIME_WRAP / (2 * Math.PI);
            check("twinkle wraps", Math.abs(turns - Math.rint(turns)) < 0.01 && Math.abs(GalaxyMesh.twinkle(rate) - rate) < 1.0E-4F);
        }
        check("render type name", EntityBatches.name(RenderType.eyes(FxDraw.WHITE).toString()).equals("eyes")
                && EntityBatches.name(FxBatch.SOLID_TYPE.toString()).equals("entity_cutout_no_cull"));
    }

    // ------------------------------------------------------------------ 絵

    private static void pictures() throws Exception {
        target = new TextureTarget(SIZE, SIZE, true, Minecraft.ON_OSX);
        fillLightmap();
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f().perspective(1, 1, 0.05F, 100), VertexSorting.DISTANCE_TO_ORIGIN);
        RenderSystem.setShaderFogStart(2);
        RenderSystem.setShaderFogEnd(14);
        RenderSystem.setShaderFogColor(0.2F, 0.3F, 0.4F, 1);
        var modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        modelView.last().pose().rotationX(0.3F).rotateY(-0.2F);
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setShaderLights(new Vector3f(0.2F, 1, -0.7F).normalize(), new Vector3f(-0.2F, 1, 0.7F).normalize());
        try {
            glow();
            solid();
            drops();
        } finally {
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            target.destroyBuffers();
            Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
        }
    }

    /** タイトル画面の明るさの絵は真っ白なので、場所ごとに違う色を入れて、引く場所の誤りも見つける。 */
    private static void fillLightmap() {
        var light = Minecraft.getInstance().gameRenderer.lightTexture();
        light.turnOnLightLayer();
        RenderSystem.bindTexture(RenderSystem.getShaderTexture(2));
        ByteBuffer pixels = MemoryUtil.memAlloc(16 * 16 * 4);
        for (int i = 0; i < 256; i++) pixels.put((byte) (40 + i % 16 * 14)).put((byte) (40 + i / 16 * 14)).put((byte) 200).put((byte) -1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 16, 16, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels.flip());
        MemoryUtil.memFree(pixels);
        light.turnOffLightLayer();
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
        BiConsumer<PoseStack, VertexConsumer> box = (p, vc) -> FxDraw.box(p, vc, -0.7F, -0.5F, -0.4F, 0.6F, 0.5F, 0.5F, LightTexture.FULL_BRIGHT, 0xC060FF, 110);
        BiConsumer<PoseStack, VertexConsumer> shape = (p, vc) -> FxDraw.octahedron(p.last(), vc, 0.6F, 0.9F, 0x80D0FF, 140);
        for (var kind : List.of(FxBatch.Look.ADDITIVE, FxBatch.Look.LIT)) {
            RenderType type = kind == FxBatch.Look.LIT ? GlowDepth.LATE_COLOR : JetForgeRenderTypes.GLOW;
            String name = kind.name().toLowerCase(java.util.Locale.ROOT);
            // 半透明の水平な輪は、旧い描き方では同じ位置の表と裏の順が決まらないので、足し合わせだけ比べる
            if (kind == FxBatch.Look.ADDITIVE) {
                compare(name + "-ring", kind, type, type, ring);
                compare(name + "-sector", kind, type, type, sector);
            }
            compare(name + "-billboard", kind, type, type, light);
            if (kind == FxBatch.Look.ADDITIVE) compare(name + "-beam", kind, type, type, beam);
            compare(name + "-box", kind, type, type, box);
            compare(name + "-quads", kind, type, type, shape);
        }
    }

    private static void solid() throws Exception {
        int light = LightTexture.pack(4, 11);
        RenderType solid = RenderType.entitySolid(FxDraw.WHITE);
        compare("solid-box", FxBatch.Look.SOLID, FxBatch.SOLID_TYPE, FxBatch.SOLID_TYPE,
                (p, vc) -> FxDraw.box(p, vc, -0.7F, -0.5F, -0.4F, 0.6F, 0.5F, 0.5F, light, 0xC08040));
        compare("solid-rod", FxBatch.Look.SOLID, solid, FxBatch.SOLID_TYPE,
                (p, vc) -> FxDraw.rod(p.last(), vc, new Vec3(-1, -0.4, 0.2), new Vec3(1, 0.3, 0), 0.3F, 0x90C0FF, light));
        // 裏の面を描かない描き方: 箱の6面の向きと、カメラを包む球の中から外が見えること。面は左が表向き、右が裏向き
        RenderType culled = FxBatch.SOLID_CULLED_TYPE;
        compare("solid-sphere", FxBatch.Look.SOLID, culled, culled, (p, vc) -> FxDraw.sphere(p.last(), vc, 0.8F, 0x70A0E0, light));
        for (int turn = 0; turn < 2; turn++) {
            float angle = turn * 180;
            compare("solid-culled-box-" + turn, FxBatch.Look.SOLID, culled, culled, (p, vc) -> {
                p.mulPose(Axis.YP.rotationDegrees(angle));
                p.mulPose(Axis.XP.rotationDegrees(angle * 0.7F));
                FxDraw.box(p, vc, -0.7F, -0.5F, -0.4F, 0.6F, 0.5F, 0.5F, light, 0xC08040);
            });
        }
        compare("solid-inside-sphere", FxBatch.Look.SOLID, culled, culled, (p, vc) -> {
            FxDraw.sphere(p.last(), vc, 6, 0x000000, light);
            FxDraw.box(p, vc, -0.7F, -0.5F, -0.4F, 0.6F, 0.5F, 0.5F, light, 0xC08040);
        });
        compare("solid-culled-quads", FxBatch.Look.SOLID, culled, culled, (p, vc) -> {
            for (int side = 0; side < 2; side++) {
                for (int k = 0; k < 4; k++) {
                    int i = side == 0 ? k : 3 - k;
                    float x = side - 1 + (i == 1 || i == 2 ? 0.9F : 0), y = i >= 2 ? 0.6F : -0.6F;
                    FxDraw.vertex(vc, p.last(), x, y, 0, side == 0 ? 0x90C0FF : 0xFF6040, 255, light, 0, 0, 1);
                }
            }
        });
        // 頂点ごとに明るさが違う面と、被弾の赤
        compare("solid-quad", FxBatch.Look.SOLID, FxBatch.SOLID_TYPE, FxBatch.SOLID_TYPE, (p, vc) -> {
            for (int i = 0; i < 4; i++) {
                float x = i == 1 || i == 2 ? 0.9F : -0.9F, y = i >= 2 ? 0.8F : -0.8F;
                vc.vertex(p.last().pose(), x, y, 0).color(255, 200, 160, 255).uv(0, 0).overlayCoords(OverlayTexture.pack(0, i < 2))
                        .uv2(LightTexture.pack(i * 5, 15 - i * 4)).normal(p.last().normal(), 0, 0, 1).endVertex();
            }
        });
    }

    private static void drops() throws Exception {
        var atlas = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
        var sprite = atlas.apply(new ResourceLocation("block/water_still"));
        int light = LightTexture.pack(11, 6);
        for (boolean near : new boolean[]{true, false}) {
            for (float height : new float[]{-5, -9}) {           // 見上げる・見下ろす
                PoseStack p = new PoseStack();
                p.translate(-1.5F, height, -11);
                p.mulPose(Axis.YP.rotationDegrees(25));
                float time = 137.3F, length = 5, radius = 1.8F, wobble = 0.07F;
                String name = "drop-" + (near ? "near" : "far") + (height < -6 ? "-above" : "-below");
                RenderType type = RenderType.entityTranslucentCull(TextureAtlas.LOCATION_BLOCKS);
                NativeImage old = draw(() -> cpu(type, vc -> CosmicChamberRenderer.pendant(p, vc, sprite, length, radius, time, 0x40A0FF, 225,
                        light, wobble, 0.03F, -0.02F, near ? 24 : 12, near ? 18 : 8)));
                NativeImage now = draw(() -> {
                    HangingDrop.add(p.last(), sprite, 8, 3, length, radius, time, 0x40A0FF, 225, light, wobble, 0.03F, -0.02F, near);
                    HangingDrop.drawAll();
                });
                judge(name, old, now, null);
            }
        }
    }

    private static void cpu(RenderType type, java.util.function.Consumer<VertexConsumer> paint) {
        paint.accept(CPU.getBuffer(type));
        CPU.endBatch();
    }

    private static void compare(String name, FxBatch.Look look, RenderType oldType, RenderType newType,
                                BiConsumer<PoseStack, VertexConsumer> paint) throws Exception {
        NativeImage old = draw(() -> cpu(oldType, vc -> paint.accept(pose(0), vc)));
        NativeImage[] made = new NativeImage[2];
        for (int i = 0; i < 2; i++) {
            float turn = i * 3;
            made[i] = draw(() -> {
                FxBatch batch = new FxBatch(look);
                paint.accept(pose(turn), batch);
                batch.draw(newType, null);
                batch.close();
            });
        }
        judge(name, old, made[0], made[1]);
    }

    private static NativeImage draw(Runnable paint) {
        target.setClearColor(0.10F, 0.12F, 0.15F, 1);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        paint.run();
        check("no GL error", GL11.glGetError() == GL11.GL_NO_ERROR);
        return Screenshot.takeScreenshot(target);
    }

    /** moved は少し回した絵。この検査がずれを見分けられることも、同じ物差しで確かめる。 */
    private static void judge(String name, NativeImage old, NativeImage now, NativeImage moved) throws Exception {
        Path out = Path.of(System.getProperty("singulo.fxBatchOutput"));
        Files.createDirectories(out);
        old.writeToFile(out.resolve(name + "-cpu.png"));
        now.writeToFile(out.resolve(name + "-gpu.png"));
        double[] same = difference(old, now);
        Singulo.LOGGER.info("SINGULO_FX_BATCH {} covered={} mean={} off={}", name, (int) same[0], String.format("%.3f", same[1]), String.format("%.4f", same[2]));
        check(name + " drew nothing", same[0] > 2000);
        check(name + " differs", same[1] < 1.5 && same[2] < 0.01);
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
        int ground = a.getPixelRGBA(0, 0), covered = 0, off = 0;
        double sum = 0;
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                int p = a.getPixelRGBA(x, y), q = b.getPixelRGBA(x, y);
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
