package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.generated.ClientConfig;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.textures.FilterMode;
import org.lwjgl.system.MemoryStack;
import java.util.OptionalInt;
import java.util.OptionalDouble;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.platform.CompareOp;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/**
 * 重力レンズの画面効果。ブラックホール（リアクターの炉心）とワームホールの口の描画がフレームごとに「レンズ」を登録し、
 * ワールドを描き終えたあとで画面をコピーして、シュバルツシルト時空の光の曲がり方で背景をずらして描き直す。
 * 中心は地平線の約2.6倍の影で黒く、その縁に光子リングが光り、外側では背景がアインシュタインリング状に引き伸ばされる。
 * 歪みの範囲はミップマップから読むので、低い解像度でもブロック状のノイズにならない。
 * レンズの数に上限はない: 1つずつ、影響が及ぶ画面の範囲だけを奥のものから描くので、重さは画面に占める面積で決まる。
 * 画面で重なるレンズは手前のものが奥のものを歪めた絵を読めるよう、画面をコピーし直して次のパスで描く（{@link #MAX_PASSES}）。
 * クライアント設定 gravitationalLensing で切れる。
 * <p>
 * Iris 系のシェーダーパックを使っているとき: シェーダーパックは色を自分の画面に描き、LevelRenderer.renderLevel の終わりに合成する。
 * AFTER_LEVEL はそのあとなので、できあがった絵にここでまとめて掛ける。奥行きは Iris も main の深度テクスチャに書くので、
 * シェーダーパックなしと同じように読める（{@link #beforePackTranslucents}）。ガラスなどは先に描かれているので、手前にあっても
 * 景色と一緒に歪み、影と円盤の所では隠れる。lensingWithShaderPacks が false なら、シェーダーパック使用時は掛けない。
 */
public final class GravitationalLensing {
    private enum LensType { BLACK_HOLE, DISTORTION, HELD, REMNANT }

    /** region は歪みが及ぶ半径。HELD は手に持った物の DISTORTION で、画面の上の円のまま歪める。REMNANT の radius はワールドに描いた黒い核の半径。 */
    private record Source(Vec3 pos, float radius, float strength, float region, LensType type, Disk disk, LensGroup group) {
        Source(Vec3 pos, float radius, float strength, float region, LensType type, Disk disk) {
            this(pos, radius, strength, region, type, disk, null);
        }
    }

    /**
     * シェーダーで光の経路をたどって描く降着円盤。normal はワールドでの面の向き、beaming はドップラーで明るさが変わる幅。
     * brightness は明るさの倍率（1 で従来どおり。大きいほど白く熱い）、swirl は渦の筋の時計（0 なら筋を描かない）。
     */
    private record Disk(Vec3 normal, float inner, float outer, float beaming, float brightness, float swirl) {}

    /**
     * 1回の描画に渡すレンズ。minX〜maxY は描く画面の範囲（UV）、depth は中心の深度バッファの値。frame は歪みを計算する平面、
     * lens・sphere・disk はシェーダーの Lens・Sphere・Disk 系にそのまま渡す。
     */
    private record Draw(LensFrame frame, float[] lens, float[] sphere, float[] disk, float minX, float minY, float maxX, float maxY, float depth) {
        LensTerrainCells.Lens terrain() {
            return new LensTerrainCells.Lens(minX, minY, maxX, maxY, depth);
        }

        /**
         * 武器の光がこのレンズに写りうるか。曲がった光は遠くの景色も写すが、離れるほど小さく押しつぶされるので、描く範囲を
         * 上下左右に1つぶん広げた所までを見る。
         */
        boolean near(List<WeaponArea.Rect> weapons) {
            float w = maxX - minX, h = maxY - minY;
            for (var rect : weapons) if (rect.overlaps(minX - w, minY - h, maxX + w, maxY + h)) return true;
            return false;
        }

        boolean overlaps(Draw o) {
            return minX < o.maxX && o.minX < maxX && minY < o.maxY && o.minY < maxY;
        }
    }

    private static final List<Source> SOURCES = new ArrayList<>();
    private static final List<Source> HELD_SOURCES = new ArrayList<>();
    /** 一人称で手に持った物の、画面上の位置と大きさ（{@link StaffTipTracker#recent}）。 */
    private static final List<float[]> HELD_ON_SCREEN = new ArrayList<>();
    /**
     * 画面をコピーし直す回数の上限。1回ごとに画面全体のミップマップを作り直すので、視線に沿って並んだレンズで重くなりすぎないよう抑える。
     * 超えた分も描くが、同じコピーを読むので、重なった所だけは手前のレンズが奥のレンズを歪めず上に重なる。
     */
    private static final int MAX_PASSES = 16;
    private static final float[] NO_DISK = {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0};
    /**
     * add に渡す大きさ ÷ 事象の地平線の半径。ブラックホールのレンズは、渡された大きさをこれで割ったものを地平線の半径とし、
     * そこからシュバルツシルト時空の曲がり方で影・光子リング・アインシュタインリングを出す。
     */
    public static final float EINSTEIN_PER_HORIZON = 2.2F;
    /** 影（黒く見える円）の半径 ÷ 地平線の半径（3√3 / 2）。 */
    static final float SHADOW_PER_HORIZON = 2.598F;

    /**
     * ブラックホールの影の半径（ブロック）。地平線の 3√3/2 倍（光子球の臨界衝突パラメータ）で、歪みが球の縁で消えていく前に
     * 収まるよう、歪みが及ぶ球の半径の半分までにする。影をワールドに描くときもこの大きさに合わせる。
     */
    static float shadowRadius(float horizon, float region) {
        return Math.min(horizon * SHADOW_PER_HORIZON, region * 0.5F);
    }
    private static final RenderPipeline shader = pipeline(false);
    private static final RenderPipeline depthWritingShader = pipeline(true);

    private static RenderPipeline pipeline(boolean writeDepth) {
        var builder = RenderPipeline.builder()
                .withLocation(Singulo.id(writeDepth ? "pipeline/lensing_depth" : "pipeline/lensing"))
                .withVertexShader(Singulo.id("core/lensing")).withFragmentShader(Singulo.id("core/lensing"))
                .withSampler("Sampler0").withSampler("Sampler1")
                .withUniform("LensData", UniformType.UNIFORM_BUFFER)
                .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES).withCull(false);
        if (writeDepth) builder.withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, true));
        return builder.build();
    }

    private static LensingCopyTarget copy;

    private GravitationalLensing() {}

    static void clear() {
        SOURCES.clear();
        drawn.clear();
        previous.clear();
        HELD_ON_SCREEN.clear();
        deferLensUntilTranslucent = translucentTerrainCapturing = translucentTerrainCaptured = false;
        terrainCells = null;
        weaponArea = List.of();
        if (copy != null) copy.destroyBuffers();
        copy = null;
    }

    /** このフレームに、もうレンズが足されているか（固体だけの奥行きを写すかを決める）。 */
    static boolean hasSources() {
        return !SOURCES.isEmpty();
    }

    /**
     * 前のフレームに掛けたレンズ（previous）と、このフレームに掛けたレンズ（drawn）。ブロックの描画の順は決まっていないので、
     * 像を描く時点では、奥のレンズがまだ足されていないことがある。
     */
    private static List<Source> drawn = new ArrayList<>(), previous = new ArrayList<>();

    /** ワールドを描き終えた時点で進める。像の描画データは次のフレームの描画より先に集めるので、そのとき previous が直前のフレームになる。 */
    static void nextFrame() {
        List<Source> old = previous;
        previous = drawn;
        drawn = old;
        drawn.clear();
    }

    /** 像（中心 image・半径 radius）の奥に、画面で重なるレンズがあるか。 */
    static boolean lensBehind(Vec3 eye, Vec3 image, double radius) {
        for (Source s : previous) {
            if (LensOrder.behind(eye, s.pos, s.region, image, radius)) return true;
        }
        return false;
    }

    static boolean needsJetClouds() {
        if (GlowDepth.skyGlowPending()) return true;     // 空を背にする体の光の上に、奥の雲を塗らない（レンズがなくても）
        if (!needsWorldDepth()) return false;
        // レンズと一緒に雲より先に描かれる光（展示の銀河など）に、奥の雲が上塗りしないように
        if (GlowDepth.lateGlowPending()) return true;
        // 雲の層の同じ側にあるレンズは、雲を背にする。あとで塗ると、曲がらない雲が影や柱の像の上に重なる
        if (behindClouds()) return true;
        for (var group : GlowDepth.jetGroups()) {
            for (var source : SOURCES) {
                if (group.lensGroup.owns(source.group())) return true;
            }
        }
        return false;
    }

    static boolean needsWorldDepth() {
        return hasSources() && shader != null && !shaderPackInUse() && enabled();
    }

    /** 雲を背にするレンズがあるか。 */
    private static boolean behindClouds() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return false;
        double eye = mc.gameRenderer.getMainCamera().position().y, clouds = mc.gameRenderer.getMainCamera().attributeProbe().getValue(net.minecraft.world.attribute.EnvironmentAttributes.CLOUD_HEIGHT, 1);
        for (Source s : SOURCES) if (LensOrder.cloudsBehind(eye, s.pos.y, clouds)) return true;
        return false;
    }

    /** このフレームのレンズを足す。radius はアインシュタイン半径（ブロック）、strength は 0〜1。 */
    public static void add(Vec3 pos, float radius, float strength) {
        add(pos, radius, strength, radius * 2.5F);
    }

    /** region: 歪みが及ぶ球の半径（ブロック）。リアクターなら内側の空洞に収める。 */
    public static void add(Vec3 pos, float radius, float strength, float region) {
        if (shadowPass()) return;
        SOURCES.add(new Source(pos, radius, strength, Math.max(region, radius * 1.2F), LensType.BLACK_HOLE, null));
    }

    /** Queue one lens; false tells the caller to draw its own fallback core and disk mesh. */
    static boolean addBlackHole(Vec3 pos, float radius, float simpleRadius, float strength, float region,
                                Vec3 diskNormal, float inner, float outer, float beaming, float brightness, float swirl) {
        return addBlackHole(null, pos, radius, simpleRadius, strength, region, diskNormal, inner, outer, beaming, brightness, swirl);
    }

    /** group があれば、その光（{@link GlowDepth.JetGroup}）ではさんで掛ける。 */
    static boolean addBlackHole(LensGroup group, Vec3 pos, float radius, float simpleRadius, float strength, float region,
                                Vec3 diskNormal, float inner, float outer, float beaming, float brightness, float swirl) {
        if (shadowPass()) return false;
        boolean detailed = shader != null && enabled();
        float lensRadius = detailed ? radius : simpleRadius;
        Disk disk = detailed ? new Disk(diskNormal.normalize(), inner, outer, beaming, brightness, swirl) : null;
        SOURCES.add(new Source(pos, lensRadius, strength, Math.max(region, lensRadius * 1.2F), LensType.BLACK_HOLE, disk, group));
        return detailed;
    }

    /** 景色を少し歪めるだけのレンズ（黒い中心・リングなし）。 */
    public static void addDistortion(Vec3 pos, float radius, float strength, float region) {
        addDistortion(null, pos, radius, strength, region);
    }

    static void addDistortion(LensGroup group, Vec3 pos, float radius, float strength, float region) {
        if (shadowPass()) return;
        SOURCES.add(new Source(pos, radius, strength, Math.max(region, radius * 1.2F), LensType.DISTORTION, null, group));
    }

    static void addRemnant(Vec3 pos, float core, float strength, float region) {
        if (shadowPass()) return;
        SOURCES.add(new Source(pos, core, strength, region, LensType.REMNANT, null));
    }

    /** 杖の先の球の見かけの半径に対する、歪みの大きさと範囲。 */
    private static final float STAFF_LENS_PER_ORB = 0.8F;
    private static final float STAFF_REGION_PER_ORB = 2.4F;
    /** 一人称の歪みを置く奥行き（ブロック）。これより奥の景色が歪む。 */
    private static final float STAFF_DEPTH = 1.0F;

    /** グラビトン・マニピュレーターを持っているプレイヤーの杖の先に、小さな歪みを置く。 */
    private static void addHeldStaffs(ExtractLevelRenderStateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        float pt = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        for (net.minecraft.world.entity.player.Player p : mc.level.players()) {
            for (net.minecraft.world.InteractionHand hand : net.minecraft.world.InteractionHand.values()) {
                if (!StaffTipTracker.distorts(p.getItemInHand(hand))) {
                    continue;
                }
                boolean right = (hand == net.minecraft.world.InteractionHand.MAIN_HAND)
                        == (p.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT);
                Vec3 tip;
                if (p == mc.player && mc.options.getCameraType().isFirstPerson()) {
                    // 手の揺れ・振り・持ち替えに合わせるため、直前のフレームで実際に杖の球が描かれた位置を使う。
                    // まだ描かれていない（持ち替えた直後など）なら歪みも出さない
                    float[] seen = StaffTipTracker.recent(right);
                    if (seen == null) {
                        continue;
                    }
                    HELD_ON_SCREEN.add(seen);
                    continue;
                } else {
                    float yaw = net.minecraft.util.Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot) * net.minecraft.util.Mth.DEG_TO_RAD;
                    Vec3 forward = new Vec3(-net.minecraft.util.Mth.sin(yaw), 0, net.minecraft.util.Mth.cos(yaw));
                    Vec3 side = new Vec3(-net.minecraft.util.Mth.cos(yaw), 0, -net.minecraft.util.Mth.sin(yaw));
                    tip = p.getPosition(pt).add(0, p.getBbHeight() * 0.62 + 0.55, 0)
                            .add(side.scale(right ? 0.38 : -0.38)).add(forward.scale(0.35));
                }
                HELD_SOURCES.add(new Source(tip, 0.1F, 0.8F, 0.32F, LensType.DISTORTION, null));
            }
        }
    }

    /** 画面上の位置 seen から、今の視野角と画面の揺れで同じ所に写るワールドの点を逆算して、歪みを置く。 */
    private static void addOnScreen(float[] seen, RenderLevelStageEvent event) {
        Matrix4f proj = LEVEL_PROJECTION;
        float d = STAFF_DEPTH;
        Vector3f at = new Matrix4f(proj).mul(event.getModelViewMatrix()).invert()
                .transformProject(new Vector3f(seen[0], seen[1], (proj.m32() - proj.m22() * d) / d));
        // 縦の UV での大きさ → ブロック（r_uv = m11 × 半径 ÷ 奥行き ÷ 2 の逆）
        float radius = seen[2] * STAFF_LENS_PER_ORB * 2 * d / proj.m11();
        float region = seen[2] * STAFF_REGION_PER_ORB * 2 * d / proj.m11();
        SOURCES.add(new Source(event.getLevelRenderState().cameraRenderState.pos.add(at.x, at.y, at.z), radius, 0.8F,
                Math.max(region, radius * 1.2F), LensType.HELD, null));
    }

    /** 手に持った物の歪みを、ワールドを描き終えてから足すか（固体だけの奥行きを写すかを決める）。 */
    static boolean holdsStaff() {
        return !HELD_SOURCES.isEmpty() || !HELD_ON_SCREEN.isEmpty();
    }

    /**
     * このフレームの景色を描いた投影行列。歩行や被弾の揺れは描画の直前にここへ掛かり、cameraRenderState には残らない
     * （Iris のシェーダーパック使用時は、視点の行列のほうに入る）。
     */
    private static final Matrix4f LEVEL_PROJECTION = new Matrix4f();

    /** GameRenderer がワールドを描く直前に呼ぶ（StaffHandProjectionMixin）。 */
    public static void beginLevel(Matrix4f projection) {
        LEVEL_PROJECTION.set(projection);
    }

    static Matrix4f projection() {
        return LEVEL_PROJECTION;
    }

    static void registerShaders(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(shader);
        event.registerPipeline(depthWritingShader);
    }

    static void extract(ExtractLevelRenderStateEvent event) {
        StaffTipTracker.nextFrame();
        HELD_SOURCES.clear();
        HELD_ON_SCREEN.clear();
        if (enabled()) addHeldStaffs(event);
    }

    static boolean enabled() {
        if (ClientConfig.SPEC.isLoaded() && !ClientConfig.GRAVITATIONAL_LENSING.get()) {
            return false;
        }
        return !shaderPackInUse() || !ClientConfig.SPEC.isLoaded() || ClientConfig.LENSING_WITH_SHADER_PACKS.get();
    }

    /** Iris 系のシェーダーパックを使っているか（Iris の公開 API をリフレクションで呼ぶ。入っていなければ false）。 */
    private static java.lang.reflect.Method shaderPackCheck;
    private static java.lang.reflect.Method shadowPassCheck;
    private static Object irisApi;
    private static boolean irisLooked;

    private static void findIris() {
        if (!irisLooked) {
            irisLooked = true;
            if (ModList.get().isLoaded("iris") || ModList.get().isLoaded("oculus")) {
                try {
                    Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                    irisApi = api.getMethod("getInstance").invoke(null);
                    shaderPackCheck = api.getMethod("isShaderPackInUse");
                    try {
                        shadowPassCheck = api.getMethod("isRenderingShadowPass");
                    } catch (NoSuchMethodException ignored) {
                        // Older APIs still provide shader-pack detection.
                    }
                } catch (ReflectiveOperationException | LinkageError e) {
                    Singulo.LOGGER.warn("Iris の API が見つからない（重力レンズはシェーダーパックなしの扱いにする）: {}", e.toString());
                }
            }
        }
    }

    static boolean shaderPackInUse() {
        findIris();
        return irisFlag(shaderPackCheck);
    }

    private static boolean shadowPass() {
        if (CameraCapture.capturing()) return true;
        findIris();
        return irisFlag(shadowPassCheck);
    }

    private static boolean irisFlag(java.lang.reflect.Method check) {
        if (check == null) {
            return false;
        }
        try {
            return (boolean) check.invoke(irisApi);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    /** シェーダーパックの合成のあとで、レンズを掛けるか。このときジェットの組も、レンズとはさんで合成のあとで足す。 */
    static boolean afterShaderPack() {
        return shader != null && shaderPackInUse() && enabled();
    }

    /**
     * シェーダーパック使用時、透ける地形を描く直前（固体と手に持った物は描き終えている）: 固体だけの奥行きを写す。
     * 写さないと、手前のガラスの所だけ歪みが切れて、奥の景色がまっすぐ見える。
     */
    public static void beforePackTranslucents() {
        if (afterShaderPack() && (hasSources() || holdsStaff() || GlowDepth.lateGlowPending())) GlowDepth.captureSolidDepth();
    }

    static void onRenderStage(RenderLevelStageEvent event) {
        if (!(event instanceof RenderLevelStageEvent.AfterLevel)) return;
        deferLensUntilTranslucent = translucentTerrainCapturing = translucentTerrainCaptured = false;
        try {
            SOURCES.addAll(HELD_SOURCES);
            for (float[] seen : HELD_ON_SCREEN) addOnScreen(seen, event);
            if (!SOURCES.isEmpty() && enabled()) {
                applyWithJets(event, false);
            }
        } finally {
            SOURCES.clear();
            HELD_SOURCES.clear();
            HELD_ON_SCREEN.clear();
            GlowDepth.finishJets(event);
            nextFrame();
        }
    }

    /**
     * このフレームのレンズを、鍛造炉のジェットとはさんで掛ける。writeDepth なら影と円盤の所に奥行きを書く（透ける物を描く前に掛けるとき）。
     */
    private static void applyWithJets(RenderLevelStageEvent event, boolean writeDepth) {
            // ジェットより奥のレンズ → ジェット → 手前のレンズ（奥のブラックホールがジェットの上に出ないように）。
            // 鍛造炉の炉心のレンズは、遠い炉から順に「その炉の奥側の光 → 炉心のレンズ → 手前側の光」とはさむ
            // （カメラと炉心のあいだのジェットの上に、炉心のブラックホールが出ないように）
            var camera = event.getLevelRenderState().cameraRenderState;
            Vec3 cam = camera.pos;
            drawn.addAll(SOURCES);
            weaponArea = writeDepth && AndroidWeaponLight.lensTarget() != null
                    ? WeaponArea.onScreen(LEVEL_PROJECTION, new Matrix4f(event.getModelViewMatrix())) : List.of();
            var groups = new ArrayList<>(GlowDepth.jetGroups());
            groups.sort(Comparator.comparingDouble((GlowDepth.JetGroup g) -> -g.core.distanceToSqr(cam)));
            java.util.Map<GlowDepth.JetGroup, List<Source>> own = new java.util.IdentityHashMap<>();
            List<Source> behind = new ArrayList<>();
            List<Source> front = new ArrayList<>();
            for (Source s : SOURCES) {
                GlowDepth.JetGroup owner = null;
                for (GlowDepth.JetGroup g : groups) {
                    if (g.lensGroup.owns(s.group())) {
                        owner = g;
                        break;
                    }
                }
                if (owner != null) {
                    own.computeIfAbsent(owner, g -> new ArrayList<>()).add(s);
                } else if (GlowDepth.behindJet(cam, s.pos, s.region)) {
                    behind.add(s);
                } else {
                    front.add(s);
                }
            }
            applyOnly(behind, cam, event, writeDepth);
            if (terrainCells != null && GlowDepth.sharedJetsPending()) {
                // 組のない光は、レンズの範囲の外ではどのガラスより後に足す（レンズがないフレームと同じ）
                List<Source> pending = new ArrayList<>(front);
                own.values().forEach(pending::addAll);
                resolveTerrain(0, pending, event);
            }
            GlowDepth.drawJets(event);
            // 炉心より奥にあるほかのレンズ（紡糸機・リアクターなど）は、その炉心のレンズと同じ回に掛ける。
            // 1回の中では奥から描くので、手前の炉心のレンズが奥のブラックホールもまわりの景色と一緒に歪める
            // （炉心のレンズより後に掛けると、奥のブラックホールだけが歪まない位置に出て、景色とずれる）。
            // ジェットが手前にかかるレンズは behind に入っているので、炉の奥側の光のあとに掛けてもよい
            front.sort(Comparator.comparingDouble((Source s) -> -s.pos.distanceToSqr(cam)));
            int next = 0;
            for (GlowDepth.JetGroup g : groups) {
                double reach = g.core.distanceToSqr(cam);
                List<Source> batch = new ArrayList<>(own.getOrDefault(g, List.of()));
                while (next < front.size() && front.get(next).pos.distanceToSqr(cam) > reach) {
                    batch.add(front.get(next++));
                }
                if (terrainCells != null && g.pending(false)) resolveTerrain(depthOf(g.core, event), batch, event);
                GlowDepth.drawJets(event, g, false);
                applyOnly(batch, cam, event, writeDepth);
                if (terrainCells != null && g.pending(true)) resolveTerrain(depthOf(g.core, event), List.of(), event);
                GlowDepth.drawJets(event, g, true);
            }
            applyOnly(front.subList(next, front.size()), cam, event, writeDepth);
    }

    /** 奥行き outside より奥の透ける地形を画面に重ねる。まだ掛けていないレンズ pending の範囲では、そのレンズより奥の物だけ。 */
    private static void resolveTerrain(float outside, List<Source> pending, RenderLevelStageEvent event) {
        drawTerrain(terrainCells.behind(outside, terrainLenses(pending, event)));
    }

    private static void drawTerrain(List<LensTerrainCells.Cell> cells) {
        List<LensTerrainCells.Cell> behindWeapons = new ArrayList<>();
        for (var cell : cells) {
            for (var rect : weaponArea) {
                if (!rect.overlaps(cell.minX(), cell.minY(), cell.maxX(), cell.maxY())) continue;
                behindWeapons.add(cell);
                break;
            }
        }
        WeaponTransparency.resolveTerrain(Minecraft.getInstance().getMainRenderTarget(), cells, AndroidWeaponLight.lensTarget(), behindWeapons);
    }

    private static List<LensTerrainCells.Lens> terrainLenses(List<Source> sources, RenderLevelStageEvent event) {
        if (sources.isEmpty()) return List.of();
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        return project(sources, event.getLevelRenderState().cameraRenderState.pos, LEVEL_PROJECTION, new Matrix4f(event.getModelViewMatrix()),
                main.width, main.height).stream().map(Draw::terrain).toList();
    }

    /** ワールドの点の深度バッファの値（カメラの後ろなら 0）。 */
    private static float depthOf(Vec3 at, RenderLevelStageEvent event) {
        var camera = event.getLevelRenderState().cameraRenderState;
        Vec3 d = at.subtract(camera.pos);
        var clip = new Vector4f((float) d.x, (float) d.y, (float) d.z, 1);
        event.getModelViewMatrix().transform(clip);
        LEVEL_PROJECTION.transform(clip);
        return clip.w <= 0.05F ? 0 : Math.clamp(clip.z / clip.w * 0.5F + 0.5F, 0F, 1F);
    }

    /** sources のレンズだけを掛ける（空なら何もしない）。 */
    private static void applyOnly(List<Source> sources, Vec3 cam, RenderLevelStageEvent event, boolean writeDepth) {
        if (sources.isEmpty()) {
            return;
        }
        SOURCES.clear();
        SOURCES.addAll(sources);
        apply(cam, LEVEL_PROJECTION, new Matrix4f(event.getModelViewMatrix()), writeDepth);
    }

    private static boolean deferLensUntilTranslucent;
    private static boolean translucentTerrainCapturing;
    private static boolean translucentTerrainCaptured;
    /** レンズを掛けながら、別の画面の透ける地形を重ねている最中なら、どこまで重ねたか。 */
    @Nullable
    private static LensTerrainCells terrainCells;
    /** レンズに写りうる武器の光の、画面の範囲。レンズが光を曲げて写した範囲も足していく。 */
    private static List<WeaponArea.Rect> weaponArea = List.of();

    public static boolean beginTranslucentTerrain() {
        if (!deferLensUntilTranslucent) return false;
        WeaponTransparency.beginLensTerrain(Minecraft.getInstance().getMainRenderTarget());
        translucentTerrainCapturing = true;
        return true;
    }

    public static void endTranslucentTerrain() {
        translucentTerrainCapturing = false;
        translucentTerrainCaptured = true;
    }

    /** 透ける地形を描かせる別の画面（レンズのために分けている間だけ）。 */
    @Nullable
    public static RenderTarget lensTerrainTarget() {
        return translucentTerrainCapturing ? WeaponTransparency.terrainTarget() : null;
    }

    static void afterTranslucentTerrain(RenderLevelStageEvent event) {
        if (!deferLensUntilTranslucent) return;
        deferLensUntilTranslucent = false;
        var main = Minecraft.getInstance().getMainRenderTarget();
        // If a replacement renderer skipped the wrapped draw, composite an empty layer so the lenses and weapons still appear.
        if (!translucentTerrainCaptured) WeaponTransparency.beginLensTerrain(main);
        translucentTerrainCaptured = false;
        if (AndroidWeaponLight.canPrepareLensing()) AndroidWeaponLight.prepareLensing(main, event.getModelViewMatrix());
        var cells = new LensTerrainCells(terrainLenses(SOURCES, event));
        terrainCells = cells;
        try {
            applyWithJets(event, true);
        } finally {
            terrainCells = null;
            SOURCES.clear();
            // 残りの（どのレンズよりも手前か、レンズの範囲の外の）透ける地形と、武器の光を重ねる
            AndroidWeaponLight.finishLensedTerrain(main, cells.rest());
        }
    }

    /**
     * 透ける物（ガラス・水など）を描く前に、このフレームのレンズを掛ける（0.23.0。GlowDepth が固体だけの奥行きを写した直後に呼ぶ）。
     * 奥の景色を歪めてから、手前のガラスがその上に描かれる。影と降着円盤の所はレンズが奥行きを書くので、ブラックホールより
     * 奥のガラスは影や円盤の上に出ない。
     * 鍛造炉のジェットも、レンズとの前後の重ね方（奥のレンズ → ジェット → 手前のレンズ）のまま、ここで一緒に描く。
     * シェーダーパック使用時は、合成のあとで掛ける（{@link #afterShaderPack}）。手に持った杖のレンズは、ワールドを描き終えてから足すので、
     * そのとき掛ける。
     * <p>
     * 1.0.0-rc3: 処理優先・描画優先（Fast・Fancy）では、透ける地形を別の画面に描かせておき（{@link #beginTranslucentTerrain}）、
     * レンズを1つ掛けるたびに、その範囲の、そのレンズより奥の地形だけを先に重ねる。奥のガラスは景色と一緒に歪み、手前のガラスは
     * 歪まない。レンズがいくつあっても、アンドロイドの武器の光（{@link AndroidWeaponLight}）があっても同じ。1画素に残る透ける
     * 地形は1枚ぶん（色は重ねた結果、奥行きはいちばん手前）なので、レンズの手前と奥でガラスが重なる画素は、手前の物として扱う。
     */
    static void beforeTranslucent(RenderLevelStageEvent event) {
        if (!needsWorldDepth()) {
            return;
        }
        // Fabulous uses a separate translucent target. Keep the existing path there.
        deferLensUntilTranslucent = !Minecraft.useShaderTransparency() && WeaponTerrainHook.active();
        if (deferLensUntilTranslucent) return;
        try {
            if (AndroidWeaponLight.canPrepareLensing()) {
                AndroidWeaponLight.prepareLensing(Minecraft.getInstance().getMainRenderTarget(), event.getModelViewMatrix());
            }
            applyWithJets(event, true);
        } finally {
            SOURCES.clear();
            AndroidWeaponLight.finishLensing();
        }
    }

    /**
     * レンズを掛ける。writeDepth なら、影と降着円盤の所にブラックホールの奥行きを書く（透ける物を描く前に掛けるとき。
     * あとで描く奥のガラスを、影や円盤の上に出さない）。
     */
    private static void apply(Vec3 cam, Matrix4f proj, Matrix4f view, boolean writeDepth) {
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        // Fabulous composites color back into main and clears its depth first. The
        // translucent target retains opaque terrain plus the translucent depth.
        // 0.23.0: ガラスなどの透ける物は、手前にあってもレンズを隠さない（向こうのブラックホールが見える）。透ける物を描く前に
        // 写した固体だけの奥行きを読む。写していない（このフレームの途中で足したレンズだけの）ときは、これまでどおり
        RenderTarget solid = GlowDepth.solidDepthThisFrame();
        RenderTarget depthSource = solid != null ? solid : main;
        if (writeDepth) {
            // 透ける物を描く前（writeDepth）は、画面の奥行きがそのまま固体だけの奥行き。先に掛けたレンズが書いた影の奥行きも
            // 次の回で読めるよう、画面から写す
            depthSource = main;
        }
        // 奥のレンズから描く。同じ場所に重ねた歪みと影では、影と円盤を手前（あと）にする
        SOURCES.sort(Comparator.comparingDouble((Source s) -> -s.pos.distanceToSqr(cam)).thenComparing(s -> s.disk != null));
        List<Draw> draws = project(SOURCES, cam, proj, view, main.width, main.height);
        if (draws.isEmpty()) {
            return;
        }
        int w = main.width, h = main.height;
        if (copy == null || copy.width != w || copy.height != h || copy.useStencil != depthSource.useStencil || copy.getColorTexture().getFormat() != main.getColorTexture().getFormat()) {
            if (copy != null) copy.destroyBuffers();
            copy = new LensingCopyTarget(w, h, depthSource.useStencil, main.getColorTexture().getFormat());
        }
        drawLayer(main, depthSource, proj, draws, writeDepth, false);
        // The translucent weapon layer is composited with glass later. Refract its color and depth
        // now, while the same ordered lenses and camera projection are still available.
        RenderTarget weapons = writeDepth ? AndroidWeaponLight.lensTarget() : null;
        if (weapons == null) return;
        // 武器の光が写らないレンズは、何も変えない
        List<Draw> near = new ArrayList<>();
        for (Draw d : draws) {
            if (!d.near(weaponArea)) continue;
            near.add(d);
            weaponArea.add(new WeaponArea.Rect(d.minX, d.minY, d.maxX, d.maxY));
        }
        if (!near.isEmpty()) drawLayer(weapons, weapons, proj, near, true, true);
    }

    /**
     * 画面に写るレンズを、sources の順のまま描画の値に直す（カメラの後ろ・画面の外・1画素に満たないものは除く）。
     * view は景色を描いたのと同じ視点の行列。歩くときの画面の揺れは、ふつうは proj に、Iris のシェーダーパック使用時は view に入る
     * （カメラの向きだけから作ると、歩いている間レンズが景色からずれて揺れる）。
     */
    private static List<Draw> project(List<Source> sources, Vec3 cam, Matrix4f proj, Matrix4f view, int w, int h) {
        List<Draw> draws = new ArrayList<>();
        for (Source s : sources) {
            Vector4f v = new Vector4f((float) (s.pos.x - cam.x), (float) (s.pos.y - cam.y), (float) (s.pos.z - cam.z), 1);
            view.transform(v);
            Vector3f inView = new Vector3f(v.x, v.y, v.z);
            proj.transform(v);
            if (v.w <= 0.05F) {
                continue;                                    // カメラの後ろ
            }
            float depth = Math.clamp(v.z / v.w * 0.5F + 0.5F, 0F, 1F);
            // ここからの長さは、レンズを正面に見る平面でのもの。画面の端でも、遠近どおりに写る円盤や景色と影が合う
            LensFrame frame = s.type == LensType.HELD ? LensFrame.flat(proj, inView) : LensFrame.of(proj, inView);
            float r = frame.length(s.radius);
            // 歪みは球（region）の中だけ
            float reach = r * s.region / s.radius;
            if (reach * h < 1) {
                continue;                                    // 1画素に満たない
            }
            float uvPerBlock = r / s.radius;
            float distance = frame.distance();
            float[] lens;
            float[] sphere;
            float[] disk = NO_DISK;
            if (s.type == LensType.BLACK_HOLE) {
                float horizon = s.radius / EINSTEIN_PER_HORIZON;
                float shadow = shadowRadius(horizon, s.region);
                // 背景までの距離の比 D_ls / D_s。背景はカメラからブラックホールまでと同じくらい（球の中から見るなら
                // 球の半径くらい）奥にあるとみなす。近くで見るほど影が大きく、遠くから見るほどアインシュタインリングが広がる
                float behind = Math.max(distance, s.region);
                float k = behind / (distance + behind);
                sphere = new float[]{distance, horizon, reach, k};
                if (s.disk != null) {
                    // 光の経路をたどるときの地平線の半径は、影の大きさから逆算する（影を球の範囲に収めて小さくしたときも
                    // 影と円盤の回り込みが合うように）。中心と面の向きはカメラから見た座標で渡す
                    Vector3f nv = view.transformDirection(new Vector3f((float) s.disk.normal.x, (float) s.disk.normal.y,
                            (float) s.disk.normal.z));
                    disk = new float[]{inView.x, inView.y, inView.z, shadow / SHADOW_PER_HORIZON,
                            nv.x, nv.y, nv.z, s.disk.inner, s.disk.outer, s.disk.beaming * s.strength, s.disk.brightness, s.disk.swirl};
                }
                lens = new float[]{Math.min(shadow * uvPerBlock, 0.5F), s.strength};
            } else if (s.type == LensType.REMNANT) {
                sphere = new float[]{distance, s.radius, reach, -1};
                lens = new float[]{r, s.strength};
            } else {
                // 歪みだけ: 手前の面はアインシュタイン半径の 0.45 倍（従来どおり）
                sphere = new float[]{distance, s.radius * 0.4545F, reach, 0};
                lens = new float[]{Math.min(r, 0.5F), s.strength};
            }
            // 描く範囲: 歪みの球と円盤を覆う長方形（はみ出した分は切る。画面にかからないレンズはここで落ちる）
            float[] rect = frame.bounds(reach);
            if (s.disk != null) {
                includeDisk(rect, inView, s.disk.outer, proj);
            }
            float minX = Math.max(rect[0] - 2F / w, 0);
            float minY = Math.max(rect[1] - 2F / h, 0);
            float maxX = Math.min(rect[2] + 2F / w, 1);
            float maxY = Math.min(rect[3] + 2F / h, 1);
            if (minX < maxX && minY < maxY) {
                draws.add(new Draw(frame, lens, sphere, disk, minX, minY, maxX, maxY, depth));
            }
        }
        return draws;
    }

    /** パスを割り当てる: 画面で重なる奥のレンズより後のパスにする（重ならないレンズは同じコピーを読んで同じパスで描ける）。 */
    private static int[] passes(List<Draw> draws) {
        int[] passes = new int[draws.size()];
        for (int i = 0; i < passes.length; i++) {
            for (int j = 0; j < i; j++) {
                if (draws.get(i).overlaps(draws.get(j))) {
                    passes[i] = Math.max(passes[i], passes[j] + 1);
                }
            }
            passes[i] = Math.min(passes[i], MAX_PASSES - 1);
        }
        return passes;
    }

    private static void drawLayer(RenderTarget target, RenderTarget depthSource, Matrix4f proj, List<Draw> draws,
                                  boolean writeDepth, boolean weaponLayer) {
        int w = target.width, h = target.height;
        int[] passes = passes(draws);
        int passCount = java.util.Arrays.stream(passes).max().orElse(-1) + 1;
        boolean terrain = terrainCells != null && !weaponLayer;
        for (int pass = 0; pass < passCount; pass++) {
            if (terrain) {
                // 同じパスのレンズは画面で重ならないので、それぞれの範囲に、そのレンズより奥の透ける地形を重ねてから写す
                List<LensTerrainCells.Lens> lenses = new ArrayList<>();
                for (int i = 0; i < passes.length; i++) if (passes[i] == pass) lenses.add(draws.get(i).terrain());
                drawTerrain(terrainCells.behindEach(lenses));
            }
            copyScreen(target, depthSource, w, h, pass == 0 || writeDepth);
            for (int i = 0; i < passes.length; i++) {
                if (passes[i] == pass) drawLens(draws.get(i), target, proj, writeDepth, weaponLayer);
            }
        }
    }

    /** 円盤の光をたどる範囲（シェーダーでは外側の半径の 1.25 倍の球）が画面に写る範囲を rect に足す。カメラがそばにあれば画面全体。 */
    private static void includeDisk(float[] rect, Vector3f inView, float outer, Matrix4f proj) {
        includeBox(rect, inView, outer * 1.25F + 0.1F, proj);
    }

    /** 中心 inView（カメラから見た座標）から各軸へ e ずつの箱が画面に写る範囲（UV）を rect に足す。カメラがそばにあれば画面全体。 */
    static void includeBox(float[] rect, Vector3f inView, float e, Matrix4f proj) {
        for (int i = 0; i < 8; i++) {
            Vector4f c = new Vector4f(inView.x + ((i & 1) == 0 ? -e : e), inView.y + ((i & 2) == 0 ? -e : e),
                    inView.z + ((i & 4) == 0 ? -e : e), 1);
            proj.transform(c);
            if (c.w <= 0.05F) {
                rect[0] = 0;
                rect[1] = 0;
                rect[2] = 1;
                rect[3] = 1;
                return;
            }
            float x = c.x / c.w * 0.5F + 0.5F;
            float y = c.y / c.w * 0.5F + 0.5F;
            rect[0] = Math.min(rect[0], x);
            rect[1] = Math.min(rect[1], y);
            rect[2] = Math.max(rect[2], x);
            rect[3] = Math.max(rect[3], y);
        }
    }

    /** 今の画面をコピーに写す（これを歪めて元の画面に描き直す）。 */
    private static void copyScreen(RenderTarget main, RenderTarget depthSource, int w, int h, boolean depth) {
        RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(
                main.getColorTexture(), copy.getColorTexture(), 0, 0, 0, 0, 0, w, h);
        if (depth) copy.copyDepthFrom(depthSource);
        copy.generateMipmaps();
    }

    private static void drawLens(Draw d, RenderTarget main, Matrix4f proj, boolean writeDepth, boolean weaponLayer) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            Std140Builder data = Std140Builder.onStack(stack, 320);
            data.putMat4f(new Matrix4f(proj).invert());
            data.putVec4(proj.m22(), proj.m32(), 0F, proj.m11() * 0.5F);
            data.putVec4(weaponLayer ? 1F : 0F, 0F, 0F, 0F);
            data.putVec4(d.lens[0], d.lens[1], 0F, 0F);
            data.putVec4(d.sphere[0], d.sphere[1], d.sphere[2], d.sphere[3]);
            data.putVec4(d.disk[0], d.disk[1], d.disk[2], d.disk[3]);
            data.putVec4(d.disk[4], d.disk[5], d.disk[6], d.disk[7]);
            data.putVec4(d.disk[8], d.disk[9], d.disk[10], d.disk[11]);
            data.putVec4(d.minX, d.minY, d.maxX, d.maxY);
            data.putMat4f(new Matrix4f(d.frame.toLens()));
            data.putMat4f(new Matrix4f(d.frame.toScreen()));
            try (GpuBuffer uniforms = RenderSystem.getDevice().createBuffer(() -> "Singulo lens uniforms", GpuBuffer.USAGE_UNIFORM, data.get());
                 var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                         () -> "Singulo gravitational lens", main.getColorTextureView(), OptionalInt.empty(),
                         writeDepth ? main.getDepthTextureView() : null, OptionalDouble.empty())) {
                pass.setPipeline(writeDepth ? depthWritingShader : shader);
                pass.setUniform("LensData", uniforms);
                pass.bindTexture("Sampler0", copy.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR, true));
                pass.bindTexture("Sampler1", copy.getDepthTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                pass.draw(0, 3);
            }
        }
    }
}
