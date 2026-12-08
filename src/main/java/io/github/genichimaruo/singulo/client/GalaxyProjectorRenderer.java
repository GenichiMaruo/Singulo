package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.genesis.GalaxyProjectorBlockEntity;
import io.github.genichimaruo.singulo.genesis.GalaxyTraits;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 銀河ホロ投影台の像（0.26.0）。台の上に、選んだ銀河の縮めた像（創世炉・夜空と同じ形と色）と、台から像へ広がる淡い光を描く。
 * <ul>
 * <li>光は {@link GlowDepth#of}（シェーダーパックを使っているときは、ふつうの半透明の光る面）で描くので、シェーダーパックでも崩れない</li>
 * <li>離れるほど星を間引いて描き（近くは760個、遠くは8つに1つ）、見える距離も卓上型64・大型128ブロックまでに抑える</li>
 * <li>像が台の外へはみ出すので、描く範囲は像の大きさまで広げ、台が画面の外でも像の見える間は描く</li>
 * </ul>
 */
public class GalaxyProjectorRenderer implements BlockEntityRenderer<GalaxyProjectorBlockEntity> {
    private static final int HOLO = 0x9FE8FF;

    public GalaxyProjectorRenderer(BlockEntityRendererProvider.Context context) {}

    /** 像の中心の高さ（台の下から）。 */
    static float centerY(boolean large) {
        return large ? 3.1F : 1.3F;
    }

    /** 像の半径（大きな銀河は少し大きい）。 */
    static float radius(boolean large, int traits) {
        return (large ? 2.2F : 0.55F) * (GalaxyTraits.grand(traits) ? 1.2F : 1F);
    }

    /** カメラからの距離で決める、星の間引き（1なら全部）。 */
    static int stride(double distance, boolean large) {
        double d = large ? distance / 2 : distance;
        return d < 12 ? 1 : d < 24 ? 2 : d < 40 ? 4 : 8;
    }

    @Override
    public void render(GalaxyProjectorBlockEntity be, float pt, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getLevel() == null || !be.on()) {
            return;
        }
        boolean large = be.large();
        float time = be.getLevel().getGameTime() + pt;
        Quaternionf camera = Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation();
        VertexConsumer vc = GlowDepth.of(buffers, FxDraw.WHITE);
        float top = large ? 9 / 16F : 7 / 16F;
        float flicker = 0.9F + 0.06F * Mth.sin(time * 0.31F) + 0.04F * Mth.sin(time * 1.7F);
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        // 台の光の口（銀河を覚えていなければ、これだけがかすかに光る）
        pose.pushPose();
        pose.translate(0, top + 0.01F, 0);
        float mouth = large ? 0.34F : 0.22F;
        FxDraw.ring(pose.last(), vc, mouth * 0.4F, mouth, HOLO, be.has() ? 150 : 50, 0);
        pose.popPose();
        if (!be.has()) {
            pose.popPose();
            return;
        }
        long seed = be.seed();
        int traits = be.traits();
        float cy = centerY(large);
        float radius = radius(large, traits);
        // 台から像へ広がる淡い光（4本の細い光と、像の下の輪）
        Vec3 from = new Vec3(0, top, 0);
        for (int i = 0; i < 4; i++) {
            float a = Mth.HALF_PI * i + time * 0.01F;
            Vec3 to = new Vec3(Mth.cos(a) * radius * 0.7F, cy - radius * 0.15F, Mth.sin(a) * radius * 0.7F);
            FxDraw.beam(pose.last(), vc, from, to, large ? 0.03F : 0.012F, HOLO, (int) (40 * flicker));
        }
        pose.pushPose();
        pose.translate(0, cy - radius * 0.15F, 0);
        FxDraw.ring(pose.last(), vc, radius * 0.66F, radius * 0.72F, HOLO, (int) (55 * flicker), (int) (55 * flicker));
        pose.popPose();
        // 銀河の像（種ごとの傾きを、見やすいように35度までにする）
        GalaxyDraw.Shape shape = GalaxyDraw.shape(seed, traits);
        Quaternionf tilt = new Quaternionf().rotationX(Math.min(35F, shape.tilt()) * Mth.DEG_TO_RAD).rotateY((seed & 0xFF) / 40F);
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double distance = eye.distanceTo(Vec3.atCenterOf(be.getBlockPos()).add(0, cy - 0.5, 0));
        Vector3f right = camera.transform(new Vector3f(1, 0, 0));
        Vector3f up = camera.transform(new Vector3f(0, 1, 0));
        pose.pushPose();
        pose.translate(0, cy, 0);
        GalaxyDraw.glow(pose, vc, camera, tilt, seed, traits, radius, 0.55F * flicker, 0, false);
        GalaxyDraw.draw(pose.last(), vc, right, up, tilt, seed, traits, radius, time * 0.004F, 0.9F * flicker, time, 0, false,
                stride(distance, large));
        pose.popPose();
        pose.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(GalaxyProjectorBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }

    @Override
    public boolean shouldRender(GalaxyProjectorBlockEntity be, Vec3 camera) {
        double reach = be.large() ? 128 : 64;
        return Vec3.atCenterOf(be.getBlockPos()).closerThan(camera, reach);
    }

    @Override
    public AABB getRenderBoundingBox(GalaxyProjectorBlockEntity be) {
        boolean large = be.large();
        float r = radius(large, be.traits()) + 0.5F;
        return new AABB(be.getBlockPos()).inflate(r, 0, r).expandTowards(0, centerY(large) + r, 0);
    }
}
