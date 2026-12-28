package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.OptionalInt;
import java.util.OptionalDouble;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import org.lwjgl.system.MemoryStack;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.genichimaruo.singulo.Singulo;
import java.util.List;
import org.jspecify.annotations.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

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

    private static final RenderPipeline PIPELINE = RenderPipeline.builder()
            .withLocation(Singulo.id("pipeline/plasma_volume"))
            .withVertexShader(Singulo.id("core/plasma_volume")).withFragmentShader(Singulo.id("core/plasma_volume"))
            .withSampler("Noise").withSampler("SceneDepth").withUniform("VolumeData", UniformType.UNIFORM_BUFFER)
            .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)).withCull(false).build();
    @Nullable
    private static DynamicTexture noise;

    private PlasmaVolume() {}

    static boolean available() {
        return !GravitationalLensing.shaderPackInUse();
    }

    static void registerShaders(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(PIPELINE);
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
            noise = new DynamicTexture("Singulo plasma noise", NOISE_SIZE, NOISE_SIZE, false);
            var image = noise.getPixels();
            for (int y = 0; y < NOISE_SIZE; y++) {
                for (int x = 0; x < NOISE_SIZE; x++) {
                    int here = y * NOISE_SIZE + x;
                    int shifted = (y + 17) % NOISE_SIZE * NOISE_SIZE + (x + 37) % NOISE_SIZE;
                    image.setPixel(x, y, (second[here] & 0xFF) | (first[shifted] & 0xFF) << 8
                            | (first[here] & 0xFF) << 16 | (second[shifted] & 0xFF) << 24);
                }
            }
            noise.upload();
        }
        return noise;
    }

    /** 今の描き込み先に重ねる。depthTexture は固体と雲の奥行き。呼び出し側が GL の状態を取っておき、あとで戻す。 */
    static void draw(List<Cloud> clouds, RenderLevelStageEvent event, GpuTextureView depthTexture) {
        if (clouds.isEmpty() || depthTexture == null || !available()) {
            return;
        }
        // 初めて使うときに絵を GPU へ送る。描画パスを開いたあとでは送れない
        var noise = noise().getTextureView();
        var main = Minecraft.getInstance().getMainRenderTarget();
        var state = event.getLevelRenderState().cameraRenderState;
        Matrix4f proj = state.projectionMatrix;
        Matrix4f inverse = new Matrix4f(proj).invert();
        Vec3 camera = state.pos;
        Matrix4f view = new Matrix4f().rotation(state.orientation.conjugate(new Quaternionf()));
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
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    var uniform = Std140Builder.onStack(stack, 176).putMat4f(inverse)
                            .putVec4(proj.m22(), proj.m32(), 0, 0)
                            .putVec4(center.x, center.y, center.z, cloud.unit)
                            .putVec4(ax.x, ax.y, ax.z, cloud.seed)
                            .putVec4(ay.x, ay.y, ay.z, cloud.kind.ordinal())
                            .putVec4(cloud.reach, cloud.clock, cloud.strength, cloud.heat)
                            .putVec4(cloud.a, cloud.b, cloud.c, small ? 1.8F : 1)
                            .putVec4(rect[0], rect[1], rect[2], rect[3]);
                    try (GpuBuffer data = RenderSystem.getDevice().createBuffer(() -> "Singulo plasma data", GpuBuffer.USAGE_UNIFORM, uniform.get());
                         var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                                 () -> "Singulo volumetric plasma", main.getColorTextureView(), OptionalInt.empty(), null, OptionalDouble.empty())) {
                        pass.setPipeline(PIPELINE);
                        pass.setUniform("VolumeData", data);
                        pass.bindTexture("Noise", noise, RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR));
                        pass.bindTexture("SceneDepth", depthTexture, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                        pass.draw(0, 3);
                    }
                }
            }
    }
}
