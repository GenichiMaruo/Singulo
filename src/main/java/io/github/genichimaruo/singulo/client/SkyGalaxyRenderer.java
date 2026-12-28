package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.genesis.GalaxySkyLayout;
import io.github.genichimaruo.singulo.genesis.GalaxyTraits;
import io.github.genichimaruo.singulo.mixin.GameRendererAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * 創世炉が生んだ銀河を、オーバーワールドの夜空に描く。星と同じ回り方で描くので、
 * 夜とともに昇って沈む。通常は雲と地形の奥に、シェーダーパックでは最遠の深度に描く。昼と雨のあいだは見えない。並び（月と重ならない・銀河どうしが離れる）は
 * {@link io.github.genichimaruo.singulo.genesis.GalaxySkyLayout} が決める。
 */
final class SkyGalaxyRenderer {
    private static final FxBatch BATCH = new FxBatch(FxBatch.Look.PLAIN);

    private SkyGalaxyRenderer() {}

    private record Galaxy(long seed, int traits, int slot, float appear) {}

    /** 描画に要る値だけを取り出す。頂点は、描くときに視野内の銀河の分だけ作る。 */
    private record Sky(List<Galaxy> galaxies, Quaternionf rotation, float distance, float night, double time, float spin) {}

    private static final ContextKey<Sky> KEY = new ContextKey<>(Singulo.id("sky_galaxies"));

    static void extract(ExtractLevelRenderStateEvent event) {
        event.getRenderState().setRenderData(KEY, sky(event));
    }

    @Nullable
    private static Sky sky(ExtractLevelRenderStateEvent event) {
        ClientLevel level = event.getLevel();
        if (level.dimension() != Level.OVERWORLD) return null;
        List<Long> seeds = ClientGalaxies.seeds();
        if (seeds.isEmpty()) return null;
        var state = event.getRenderState().skyRenderState;
        float pt = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float night = Mth.clamp(state.starBrightness * 2.2F, 0, 1) * (1 - level.getRainLevel(pt));
        if (night <= 0.01F || !ClientGalaxies.clearView(event.getCamera())) return null;
        int[] slots = GalaxySkyLayout.slots(seeds);
        List<Galaxy> galaxies = new ArrayList<>(seeds.size());
        for (int i = 0; i < seeds.size(); i++) {
            float appear = ClientGalaxies.appear(seeds.get(i), pt);
            if (appear > 0) galaxies.add(new Galaxy(seeds.get(i), ClientGalaxies.traits(i), slots[i], appear));
        }
        if (galaxies.isEmpty()) return null;
        // 視野判定の範囲内に収める。距離と半径を同じ比率で縮め、見かけの大きさを保つ。
        float dist = Math.min(12F, Minecraft.getInstance().options.getEffectiveRenderDistance() * 16F * 0.1F);
        return new Sky(galaxies, new Quaternionf().rotationY(-Mth.HALF_PI).rotateX(state.starAngle), dist, night,
                AnimationTime.at(level.getGameTime(), pt), GalaxyDraw.rotation(level.getGameTime(), pt, 0.0004));
    }

    static void onRenderStage(RenderLevelStageEvent event) {
        if (!(event instanceof RenderLevelStageEvent.AfterSky) && !(event instanceof RenderLevelStageEvent.AfterLevel)) return;
        Sky state = event.getLevelRenderState().getRenderData(KEY);
        if (state == null) return;
        // シェーダーパックが空全体を後から合成すると通常の AfterSky の描画は消える。
        // そのときだけ、合成後かつ手前のアイテムを描くために深度を消す前に回す。
        boolean shaderPack = GravitationalLensing.shaderPackInUse();
        if (shaderPack != event instanceof RenderLevelStageEvent.AfterLevel) return;
        CameraRenderState camera = event.getLevelRenderState().cameraRenderState;
        Quaternionf sky = state.rotation();
        float dist = state.distance();
        Quaternionf localCam = new Quaternionf(sky).conjugate().mul(camera.orientation);
        Vector3f right = localCam.transform(new Vector3f(1, 0, 0));
        Vector3f up = localCam.transform(new Vector3f(0, 1, 0));
        float bright = state.night() * (shaderPack ? 1.08F : 1);

        PoseStack pose = new PoseStack();
        pose.mulPose(event.getModelViewMatrix());
        // 歩行の揺れで、遠くの星や月と別々に動いて見えないようにする
        Vector3f follow = GalaxySkyLayout.followStars(projection(camera, shaderPack), new Matrix4f(event.getModelViewMatrix()), dist);
        pose.translate(follow.x, follow.y, follow.z);
        pose.mulPose(sky);
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        // 半透明・深度テストあり・深度書き込みなし。シェーダーパックでは変換後の深度を最遠面にそろえ、地形や装置を必ず手前に残す。
        RenderType type = shaderPack ? GlowDepth.SKY_COLOR_FAR : GlowDepth.SKY_COLOR;
        boolean batched = GalaxyMesh.available();
        VertexConsumer vc = batched ? BATCH : buffers.getBuffer(type);
        for (Galaxy galaxy : state.galaxies()) {
            long seed = galaxy.seed();
            int traits = galaxy.traits();
            // 星の球の上の席（月のまわりの2重の輪。真夜中に頭の上のあたり）
            Vec3 dir = GalaxySkyLayout.direction(seed, galaxy.slot());
            float radius = dist * (float) GalaxySkyLayout.size(seed)
                    * (GalaxyTraits.grand(traits) ? (float) GalaxySkyLayout.GRAND_SCALE : 1F);   // ネザースターの大きな銀河
            // 視野外の銀河は誕生の波や光芒まで含めて判定し、頂点の生成と半透明面の並べ替えを省く。
            Vector3f offset = sky.transform(dir.toVector3f()).mul(dist).add(follow);
            Vec3 center = camera.pos.add(offset.x, offset.y, offset.z);
            float side = 2.6F * radius;
            if (!camera.cullFrustum.isVisible(AABB.ofSize(center, side, side, side))) continue;
            GalaxyDraw.Shape shape = GalaxyDraw.shape(seed, traits);
            Random rnd = new Random(seed ^ 0x51D3A1L);
            // 円盤はこちらを向き、種ごとに傾く
            Quaternionf tilt = new Quaternionf().rotationTo(0, 1, 0, (float) -dir.x, (float) -dir.y, (float) -dir.z)
                    .rotateX(shape.tilt() * Mth.DEG_TO_RAD).rotateY(rnd.nextFloat() * Mth.TWO_PI);
            pose.pushPose();
            pose.translate(dir.x * dist, dir.y * dist, dir.z * dist);
            GalaxyDraw.render(pose.last(), new Vector3f(), vc, right, up, tilt, shape, radius, state.spin(), bright, state.time(), 0, 1,
                    galaxy.appear(), GalaxyView.Target.SKY);
            pose.popPose();
        }
        if (batched) {
            BATCH.draw(false);
        } else {
            buffers.endBatch(type);
        }
    }

    /** 26.1.2 の歩行の揺れは、描画の直前に投影へ掛かり、カメラの状態には残らない。シェーダーパックは視点変換の側に入れる。 */
    private static Matrix4f projection(CameraRenderState camera, boolean shaderPack) {
        Matrix4f projection = new Matrix4f(camera.projectionMatrix);
        var mc = Minecraft.getInstance();
        if (!shaderPack && mc.options.bobView().get() && camera.entityRenderState.isPlayer) {
            PoseStack bob = new PoseStack();
            ((GameRendererAccessor) mc.gameRenderer).singulo$bobView(camera, bob);
            projection.mul(bob.last().pose());
        }
        return projection;
    }
}
