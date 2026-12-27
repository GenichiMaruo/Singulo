package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.genesis.GalaxySkyLayout;
import io.github.genichimaruo.singulo.genesis.GalaxyTraits;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * 創世炉が生んだ銀河を、オーバーワールドの夜空に描く。星と同じ回り方で描くので、
 * 夜とともに昇って沈む。通常は雲と地形の奥に、シェーダーパックでは最遠の深度に描く。昼と雨のあいだは見えない。並び（月と重ならない・銀河どうしが離れる）は
 * {@link io.github.genichimaruo.singulo.genesis.GalaxySkyLayout} が決める。
 */
final class SkyGalaxyRenderer {
    /** 1.20.1 の AFTER_LEVEL は投影側の行列しか渡さないので、同じコマの AFTER_SKY で受けた視点の行列を使う。 */
    private static final Matrix4f modelView = new Matrix4f();
    private static final FxBatch BATCH = new FxBatch(FxBatch.Look.PLAIN);

    private SkyGalaxyRenderer() {}

    static void onRenderStage(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        var stage = event.getStage();
        if (stage != RenderLevelStageEvent.Stage.AFTER_SKY && stage != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (level == null || level.dimension() != Level.OVERWORLD) {
            return;
        }
        if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) modelView.set(event.getPoseStack().last().pose());
        List<Long> seeds = ClientGalaxies.seeds();
        if (seeds.isEmpty()) {
            return;
        }
        // シェーダーパックが空全体を後から合成すると通常の AFTER_SKY の描画は消える。
        // そのときだけ、合成後かつ手前のアイテムを描くために深度を消す前に回す。
        boolean shaderPack = GravitationalLensing.shaderPackInUse();
        if (stage != (shaderPack ? RenderLevelStageEvent.Stage.AFTER_LEVEL : RenderLevelStageEvent.Stage.AFTER_SKY)) return;
        float pt = event.getPartialTick();
        float night = Mth.clamp(level.getStarBrightness(pt) * 2.2F, 0, 1) * (1 - level.getRainLevel(pt));
        if (night <= 0.01F || !ClientGalaxies.clearView(event.getCamera())) return;
        // 視野判定の範囲内に収める。距離と半径を同じ比率で縮め、見かけの大きさを保つ。
        float dist = Math.min(12F, mc.gameRenderer.getRenderDistance() * 0.1F);
        Quaternionf sky = new Quaternionf().rotationY(-Mth.HALF_PI).rotateX(level.getTimeOfDay(pt) * Mth.TWO_PI);
        Quaternionf toLocal = new Quaternionf(sky).conjugate();
        Quaternionf camRot = event.getCamera().rotation();
        Quaternionf localCam = new Quaternionf(toLocal).mul(camRot);
        Vector3f right = localCam.transform(new Vector3f(1, 0, 0));
        Vector3f up = localCam.transform(new Vector3f(0, 1, 0));
        Vec3 eye = event.getCamera().getPosition();
        double time = AnimationTime.at(level.getGameTime(), pt);
        float spin = GalaxyDraw.rotation(level.getGameTime(), pt, 0.0004);
        float bright = night * (shaderPack ? 1.08F : 1);

        PoseStack pose = new PoseStack();
        pose.mulPoseMatrix(modelView);
        // 歩行の揺れで、遠くの星や月と別々に動いて見えないようにする
        Vector3f follow = GalaxySkyLayout.followStars(event.getProjectionMatrix(), modelView, dist);
        pose.translate(follow.x, follow.y, follow.z);
        pose.mulPose(sky);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        // 半透明・深度テストあり・深度書き込みなし。
        RenderType type = GlowDepth.SKY_COLOR;
        boolean batched = GalaxyMesh.available();
        VertexConsumer vc = batched ? BATCH : buffers.getBuffer(type);
        int[] slots = GalaxySkyLayout.slots(seeds);
        for (int i = 0; i < seeds.size(); i++) {
            long seed = seeds.get(i);
            int traits = ClientGalaxies.traits(i);
            // 星の球の上の席（月のまわりの2重の輪。真夜中に頭の上のあたり）
            Vec3 dir = GalaxySkyLayout.direction(seed, slots[i]);
            float appear = ClientGalaxies.appear(seed, pt);
            if (appear <= 0) continue;
            float radius = dist * (float) GalaxySkyLayout.size(seed)
                    * (GalaxyTraits.grand(traits) ? (float) GalaxySkyLayout.GRAND_SCALE : 1F);   // ネザースターの大きな銀河
            // 視野外の銀河は誕生の波や光芒まで含めて判定し、頂点の生成と半透明面の並べ替えを省く。
            Vector3f offset = sky.transform(dir.toVector3f()).mul(dist).add(follow);
            Vec3 center = eye.add(offset.x, offset.y, offset.z);
            float side = 2.6F * radius;
            if (!event.getFrustum().isVisible(AABB.ofSize(center, side, side, side))) continue;
            GalaxyDraw.Shape shape = GalaxyDraw.shape(seed, traits);
            Random rnd = new Random(seed ^ 0x51D3A1L);
            // 円盤はこちらを向き、種ごとに傾く
            Quaternionf tilt = new Quaternionf().rotationTo(0, 1, 0, (float) -dir.x, (float) -dir.y, (float) -dir.z)
                    .rotateX(shape.tilt() * Mth.DEG_TO_RAD).rotateY(rnd.nextFloat() * Mth.TWO_PI);
            pose.pushPose();
            pose.translate(dir.x * dist, dir.y * dist, dir.z * dist);
            GalaxyDraw.render(pose.last(), vc, right, up, tilt, shape, radius, spin, bright, time, 0, 1, appear, GalaxyView.Target.SKY);
            pose.popPose();
        }
        if (batched) {
            BATCH.draw(type, null);
            return;
        }
        if (!shaderPack) {
            buffers.endBatch(type);
            return;
        }
        // 変換後の深度を最遠面にそろえ、地形や装置で深度が書かれた画素は必ず手前に残す。
        // ほかのレンダラーが設定していた深度範囲はそのまま返す。
        double[] previous = new double[2];
        GL11.glGetDoublev(GL11.GL_DEPTH_RANGE, previous);
        try {
            GL11.glDepthRange(1.0, 1.0);
            buffers.endBatch(type);
        } finally {
            GL11.glDepthRange(previous[0], previous[1]);
        }
    }
}
