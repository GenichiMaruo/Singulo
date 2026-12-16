package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.genichimaruo.singulo.Singulo;
import java.io.IOException;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * 立体のプラズマ（{@code plasma_volume} のシェーダー）。球の範囲を画素ごとに光線で進み、厚みのある渦・殻・放電を描く。
 * <p>
 * {@link GlowDepth.JetGroup#volume} に渡すと、その組のレンズを掛けたあと、固体と雲の奥行きと比べて描かれる。影の縁で光が曲がる
 * 分はシェーダーが計算するので、レンズのあとに描いても影と食い違わない。シェーダーパックを使っているときは描けない
 * （{@link #available} が false。呼び出し側で面の形に切り替える）。
 */
final class PlasmaVolume {
    /** コロナの長さの単位は影の半径。新星と弾は描く球の半径を 1 とする。 */
    enum Kind { CORONA, NOVA, ORB }

    /**
     * 1つのプラズマ。unit は長さの単位（ブロック）、reach は描く球の半径（単位）、clock は流れの時計（秒）、heat は熱さ（0〜1）。
     * a・b・c の意味は種類による（シェーダーの Extra）。
     */
    record Cloud(Kind kind, Vec3 center, Vec3 axis, float unit, float reach, float clock, float seed, float strength, float heat,
                 float a, float b, float c) {
        /** ブラックホールを包むプラズマ。shadow は影の半径、jet はジェットの長さ（影の半径の何倍か）、disk は降着円盤が奥を隠す強さ。 */
        static Cloud corona(Vec3 center, Vec3 axis, float shadow, float clock, float seed, float strength, float heat, float jet, float jetPower,
                            float disk) {
            return new Cloud(Kind.CORONA, center, axis, shadow, 4.8F, clock, seed, strength, heat, jet, jetPower, disk);
        }

        /** 広がる殻。radius は描く球の半径（ブロック）、front は殻の位置（0〜1）、thick は殻の厚み、white は白さ（0〜1）。 */
        static Cloud nova(Vec3 center, float radius, float clock, float seed, float strength, float front, float thick, float white) {
            return new Cloud(Kind.NOVA, center, new Vec3(0, 1, 0), radius, 1, clock, seed, strength, 0, front, thick, white);
        }

        /** 放電の球。 */
        static Cloud orb(Vec3 center, float radius, float clock, float seed, float strength) {
            return new Cloud(Kind.ORB, center, new Vec3(0, 1, 0), radius, 1, clock, seed, strength, 0, 0, 0, 0);
        }
    }

    private static final int NOISE_SIZE = 256;
    /** これより小さく写るもの（画素）は粗く進む。 */
    private static final float COARSE_PIXELS = 160;

    @Nullable
    private static ShaderInstance shader;
    @Nullable
    private static DynamicTexture noise;

    private PlasmaVolume() {}

    static boolean available() {
        return shader != null && !GravitationalLensing.shaderPackInUse();
    }

    static void registerShaders(RegisterShadersEvent event) {
        shader = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Singulo.id("plasma_volume"), DefaultVertexFormat.POSITION_TEX),
                    s -> shader = s);
        } catch (IOException e) {
            // 読めなければ、面の形のプラズマで続ける
            Singulo.LOGGER.error("立体のプラズマのシェーダーを読めなかった", e);
        }
    }

    /** ワールドを離れたとき。 */
    static void clear() {
        if (noise != null) noise.close();
        noise = null;
    }

    /** 乱数の絵。G と A に、R と B を (37, 17) ずらしたものを入れる（シェーダーが1回の読み取りで2段ぶんを混ぜる）。 */
    private static DynamicTexture noise() {
        if (noise == null) {
            var random = new java.util.Random(0x5EEDL);
            byte[] first = new byte[NOISE_SIZE * NOISE_SIZE], second = new byte[NOISE_SIZE * NOISE_SIZE];
            random.nextBytes(first);
            random.nextBytes(second);
            var image = new NativeImage(NOISE_SIZE, NOISE_SIZE, false);
            for (int y = 0; y < NOISE_SIZE; y++) {
                for (int x = 0; x < NOISE_SIZE; x++) {
                    int here = y * NOISE_SIZE + x;
                    int shifted = (y + 17) % NOISE_SIZE * NOISE_SIZE + (x + 37) % NOISE_SIZE;
                    image.setPixelRGBA(x, y, (first[here] & 0xFF) | (first[shifted] & 0xFF) << 8
                            | (second[here] & 0xFF) << 16 | (second[shifted] & 0xFF) << 24);
                }
            }
            noise = new DynamicTexture(image);
            noise.setFilter(true, false);
        }
        return noise;
    }

    /** 今の描き込み先に重ねる。depthTexture は固体と雲の奥行き。呼び出し側が GL の状態を取っておき、あとで戻す。 */
    static void draw(List<Cloud> clouds, RenderLevelStageEvent event, int depthTexture) {
        if (clouds.isEmpty() || !available()) {
            return;
        }
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        var main = Minecraft.getInstance().getMainRenderTarget();
        Matrix4f proj = event.getProjectionMatrix();
        Matrix4f inverse = new Matrix4f(proj).invert();
        Vec3 camera = event.getCamera().getPosition();
        Matrix4f view = new Matrix4f().rotation(event.getCamera().rotation().conjugate(new Quaternionf()));
        int noiseTexture = noise().getId();
        try {
            for (Cloud cloud : clouds) {
                float radius = cloud.unit * cloud.reach;
                Vector3f center = view.transformPosition(new Vector3f((float) (cloud.center.x - camera.x), (float) (cloud.center.y - camera.y),
                        (float) (cloud.center.z - camera.z)));
                if (cloud.strength <= 0.004F || radius <= 0.01F || center.z > radius) {
                    continue;                                       // 見えない・カメラの後ろ
                }
                float[] rect = {1, 1, 0, 0};
                GravitationalLensing.includeBox(rect, center, radius, proj);
                for (int i = 0; i < 4; i++) rect[i] = Mth.clamp(rect[i], 0, 1);
                if (rect[0] >= rect[2] || rect[1] >= rect[3]) {
                    continue;
                }
                Vec3 up = cloud.axis.normalize();
                Vec3 side = up.cross(Math.abs(up.z) < 0.9 ? new Vec3(0, 0, 1) : new Vec3(1, 0, 0)).normalize();
                Vector3f ay = view.transformDirection(up.toVector3f()), ax = view.transformDirection(side.toVector3f());
                boolean small = Math.max((rect[2] - rect[0]) * main.width, (rect[3] - rect[1]) * main.height) < COARSE_PIXELS;
                shader.safeGetUniform("InvProj").set(inverse);
                shader.safeGetUniform("DepthParams").set(proj.m22(), proj.m32());
                shader.safeGetUniform("Center").set(center.x, center.y, center.z, cloud.unit);
                shader.safeGetUniform("AxisX").set(ax.x, ax.y, ax.z, cloud.seed);
                shader.safeGetUniform("AxisY").set(ay.x, ay.y, ay.z, (float) cloud.kind.ordinal());
                shader.safeGetUniform("Shape").set(cloud.reach, cloud.clock, cloud.strength, cloud.heat);
                shader.safeGetUniform("Extra").set(cloud.a, cloud.b, cloud.c, small ? 1.8F : 1);
                shader.setSampler("Noise", noiseTexture);
                shader.setSampler("SceneDepth", depthTexture);
                shader.apply();
                RenderSystem.disableDepthTest();                    // 前後はシェーダーが奥行きを読んで決める
                RenderSystem.depthMask(false);
                RenderSystem.disableCull();
                RenderSystem.enableBlend();
                RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                var quad = Tesselator.getInstance().getBuilder();
                quad.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
                quad.vertex(rect[0] * 2 - 1, rect[1] * 2 - 1, 0).uv(rect[0], rect[1]).endVertex();
                quad.vertex(rect[2] * 2 - 1, rect[1] * 2 - 1, 0).uv(rect[2], rect[1]).endVertex();
                quad.vertex(rect[2] * 2 - 1, rect[3] * 2 - 1, 0).uv(rect[2], rect[3]).endVertex();
                quad.vertex(rect[0] * 2 - 1, rect[3] * 2 - 1, 0).uv(rect[0], rect[3]).endVertex();
                BufferUploader.draw(quad.end());
                shader.clear();
            }
        } finally {
            VertexBuffer.unbind();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.bindTexture(previousTexture);
        }
    }
}
