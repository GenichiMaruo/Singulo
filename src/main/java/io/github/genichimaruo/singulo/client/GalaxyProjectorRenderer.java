package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.genesis.GalaxyProjectorBlockEntity;
import io.github.genichimaruo.singulo.genesis.GalaxyTraits;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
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
 * <li>光は {@link GlowDepth#late}（シェーダーパックを使っているときは、ふつうの半透明の光る面）で描くので、シェーダーパックでも崩れない</li>
 * <li>離れるほど星を間引いて描き（近くは760個、遠くは8つに1つ）、見える距離も卓上型64・大型128ブロックまでに抑える</li>
 * <li>像が台の外へはみ出すので、描く範囲は像の大きさまで広げ、台が画面の外でも像の見える間は描く</li>
 * </ul>
 */
public class GalaxyProjectorRenderer implements BlockEntityRenderer<GalaxyProjectorBlockEntity> {
    private static final int HOLO = 0x9FE8FF;
    /** 像を支える光の芯。昼でも光って見えるよう、白に寄せる。 */
    private static final int BRIGHT = FxDraw.lerpRgb(HOLO, 0xFFFFFF, 0.6F);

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
        double time = AnimationTime.at(be.getLevel().getGameTime(), pt);
        Quaternionf camera = Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation();
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        // 奥の重力レンズ（創世炉やリアクター）に、手前の像まで歪められないよう、そのレンズのあとで描く
        MultiBufferSource late = GlowDepth.additive(buffers);
        if (be.has()) {
            Vec3 image = Vec3.atBottomCenterOf(be.getBlockPos()).add(0, centerY(large), 0);
            if (GravitationalLensing.lensBehind(eye, image, radius(large, be.traits()) * 1.5F)) {
                late = GlowDepth.additive(buffers, GlowDepth.group(image), true);
            }
        }
        VertexConsumer vc = late.getBuffer(GlowDepth.LATE_COLOR);
        float top = large ? 9 / 16F : 7 / 16F;
        float flicker = 0.9F + 0.06F * AnimationTime.sin(time * 0.31) + 0.04F * AnimationTime.sin(time * 1.7);
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        // 台の光の口（銀河を覚えていなければ、これだけがかすかに光る）
        pose.pushPose();
        pose.translate(0, top + 0.01F, 0);
        float mouth = large ? 0.34F : 0.22F;
        ring(pose.last(), vc, 0, mouth * 0.4F, BRIGHT, be.has() ? 235 : 60, be.has() ? 235 : 60);
        ring(pose.last(), vc, mouth * 0.4F, mouth, HOLO, be.has() ? 235 : 90, 0);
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
            float a = Mth.HALF_PI * i + AnimationTime.radians(time * 0.01);
            Vec3 to = new Vec3(Mth.cos(a) * radius * 0.7F, cy - radius * 0.15F, Mth.sin(a) * radius * 0.7F);
            beam(pose.last(), vc, from, to, large ? 0.03F : 0.012F, BRIGHT, (int) (190 * flicker));
        }
        pose.pushPose();
        pose.translate(0, cy - radius * 0.15F, 0);
        ring(pose.last(), vc, radius * 0.6F, radius * 0.68F, HOLO, 0, (int) (210 * flicker));
        ring(pose.last(), vc, radius * 0.68F, radius * 0.7F, BRIGHT, (int) (210 * flicker), (int) (210 * flicker));
        ring(pose.last(), vc, radius * 0.7F, radius * 0.78F, HOLO, (int) (210 * flicker), 0);
        pose.popPose();
        // 銀河の像（種ごとの傾きを、見やすいように35度までにする）
        GalaxyDraw.Shape shape = GalaxyDraw.shape(seed, traits);
        Quaternionf tilt = new Quaternionf().rotationX(Math.min(35F, shape.tilt()) * Mth.DEG_TO_RAD).rotateY((seed & 0xFF) / 40F);
        double distance = eye.distanceTo(Vec3.atCenterOf(be.getBlockPos()).add(0, cy - 0.5, 0));
        Vector3f right = camera.transform(new Vector3f(1, 0, 0));
        Vector3f up = camera.transform(new Vector3f(0, 1, 0));
        pose.pushPose();
        pose.translate(0, cy, 0);
        float spin = GalaxyDraw.rotation(be.getLevel().getGameTime(), pt, 0.004);
        float day = ambient(be, light, pt);
        GalaxyDraw.backdrop(pose.last(), vc, right, up, tilt, shape, radius, Mth.clamp((day - 0.2F) / 0.6F, 0, 1));
        GalaxyDraw.render(pose.last(), vc, right, up, tilt, shape, radius, spin, 1.1F * flicker, time, 0,
                stride(distance, large), 1, GalaxyView.Target.WORLD);
        // 足し合わせの光を重ねる。まわりが明るいほど強くして、昼でも光って見えるようにする
        float power = flicker * Mth.lerp(day, 0.6F, 1F);
        VertexConsumer glow = late.getBuffer(JetForgeRenderTypes.GLOW);
        GalaxyDraw.glow(pose.last(), glow, right, up, tilt, shape, radius, spin, power, stride(distance, large));
        pose.popPose();
        pose.popPose();
    }

    /** 水平な光の輪。法線はすべて上に向け、見る向きで明るさが変わらないようにする。 */
    private static void ring(PoseStack.Pose pose, VertexConsumer vc, float inner, float outer, int rgb, int alphaIn, int alphaOut) {
        int seg = 40;
        for (int i = 0; i < seg; i++) {
            float a = Mth.TWO_PI * i / seg, b = Mth.TWO_PI * (i + 1) / seg;
            point(pose, vc, Mth.cos(a) * inner, 0, Mth.sin(a) * inner, rgb, alphaIn);
            point(pose, vc, Mth.cos(a) * outer, 0, Mth.sin(a) * outer, rgb, alphaOut);
            point(pose, vc, Mth.cos(b) * outer, 0, Mth.sin(b) * outer, rgb, alphaOut);
            point(pose, vc, Mth.cos(b) * inner, 0, Mth.sin(b) * inner, rgb, alphaIn);
        }
    }

    /** 台から輪へ伸びる細い光。十字に組んだ2枚の面で描く。 */
    private static void beam(PoseStack.Pose pose, VertexConsumer vc, Vec3 from, Vec3 to, float width, int rgb, int alpha) {
        Vec3 dir = to.subtract(from).normalize();
        Vec3 side = dir.cross(new Vec3(0, 1, 0)).normalize().scale(width / 2);
        for (Vec3 o : new Vec3[] {side, dir.cross(side)}) {
            point(pose, vc, (float) (from.x - o.x), (float) (from.y - o.y), (float) (from.z - o.z), rgb, alpha);
            point(pose, vc, (float) (from.x + o.x), (float) (from.y + o.y), (float) (from.z + o.z), rgb, alpha);
            point(pose, vc, (float) (to.x + o.x), (float) (to.y + o.y), (float) (to.z + o.z), rgb, alpha);
            point(pose, vc, (float) (to.x - o.x), (float) (to.y - o.y), (float) (to.z - o.z), rgb, alpha);
        }
    }

    private static void point(PoseStack.Pose pose, VertexConsumer vc, float x, float y, float z, int rgb, int alpha) {
        FxDraw.vertex(vc, pose, x, y, z, rgb, alpha, FxDraw.FULL_BRIGHT, 0, 1, 0);
    }

    /** 台のまわりの明るさ（0: 真っ暗、1: 昼の屋外）。 */
    private static float ambient(GalaxyProjectorBlockEntity be, int light, float pt) {
        float sky = LightTexture.sky(light) / 15F * (be.getLevel() instanceof ClientLevel level ? level.getSkyDarken(pt) : 1);
        return Math.max(sky, LightTexture.block(light) / 15F * 0.8F);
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
