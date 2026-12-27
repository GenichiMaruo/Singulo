package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.generated.ClientConfig;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/**
 * 重力レンズの画面効果。ブラックホール（リアクターの炉心）とワームホールの口の描画がフレームごとに「レンズ」を登録し、
 * ワールドを描き終えたあとで画面をコピーして、シュバルツシルト時空の光の曲がり方で背景をずらして描き直す。
 * 中心は地平線の約2.6倍の影で黒く、その縁に光子リングが光り、外側では背景がアインシュタインリング状に引き伸ばされる。
 * 歪みの範囲はミップマップから読むので、低い解像度でもブロック状のノイズにならない。
 * レンズの数に上限はない: 1つずつ、影響が及ぶ画面の範囲だけを奥のものから描くので、重さは画面に占める面積で決まる。
 * 画面で重なるレンズは手前のものが奥のものを歪めた絵を読めるよう、画面をコピーし直して次のパスで描く（{@link #MAX_PASSES}）。
 * クライアント設定 gravitationalLensing で切れる。
 * <p>
 * Iris 系のシェーダーパックを使っているとき（専用の処理）: シェーダーパックは自分の画面と深度で描き、最後に画面へ合成するので、
 * ワールドを描き終えた時点ではまだ絵ができていない。そこで、レンズの位置だけをその時点で覚えておき、合成が終わったあと
 * （GUI を描く直前）に掛ける。シェーダーパックの深度は読めないので、手前のものを除く処理は使わず、球の範囲の中だけを歪める。
 * lensingWithShaderPacks が false なら、シェーダーパック使用時は掛けない。
 */
public final class GravitationalLensing {
    private enum LensType { BLACK_HOLE, DISTORTION, REMNANT }

    /** region は歪みが及ぶ半径。REMNANT の radius はワールドに描いた黒い核の半径。 */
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
     * 1回の描画に渡すレンズ。minX〜maxY は描く画面の範囲（UV）、depth は中心の深度バッファの値。lens・sphere・disk はシェーダーの
     * Lens・Sphere・Disk 系にそのまま渡す。
     */
    private record Draw(float[] lens, float[] sphere, float[] disk, float minX, float minY, float maxX, float maxY, float depth) {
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
    /** 影（黒く見える円）の半径 ÷ 地平線の半径（3√3 / 2。lensing.fsh の SHADOW_PER_HORIZON と同じ）。 */
    static final float SHADOW_PER_HORIZON = 2.598F;

    /**
     * ブラックホールの影の半径（ブロック）。地平線の 3√3/2 倍（光子球の臨界衝突パラメータ）で、歪みが球の縁で消えていく前に
     * 収まるよう、歪みが及ぶ球の半径の半分までにする。影をワールドに描くときもこの大きさに合わせる。
     */
    static float shadowRadius(float horizon, float region) {
        return Math.min(horizon * SHADOW_PER_HORIZON, region * 0.5F);
    }
    private static ShaderInstance shader;
    private static TextureTarget copy;

    private GravitationalLensing() {}

    static void clear() {
        SOURCES.clear();
        drawn.clear();
        previous.clear();
        pending = null;
        deferLensUntilTranslucent = translucentTerrainCaptured = false;
        terrainCells = null;
        weaponArea = List.of();
        if (copy != null) copy.destroyBuffers();
        copy = null;
    }

    /** このフレームに、もうレンズが足されているか（固体だけの奥行きを写すかを決める）。 */
    static boolean hasSources() {
        return !SOURCES.isEmpty();
    }

    static boolean needsWorldDepth() {
        return hasSources() && shader != null && !shaderPackInUse() && enabled();
    }

    /**
     * 前のフレームに掛けたレンズ（previous）と、このフレームに掛けたレンズ（drawn）。ブロックの描画の順は決まっていないので、
     * 像を描く時点では、奥のレンズがまだ足されていないことがある。
     */
    private static List<Source> drawn = new ArrayList<>(), previous = new ArrayList<>();

    /** フレームの初め。 */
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
        for (var jet : GlowDepth.jetGroups()) {
            for (var source : SOURCES) if (jet.lensGroup.owns(source.group())) return true;
        }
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
        boolean detailed = !(shader == null || !enabled() || shaderPackInUse());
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
        // 外部シェーダーの合成後は深度がない。手前の機体にも掛かる画面効果は避け、ワールドの核と降着環を使う。
        if (!shaderPackInUse()) {
            SOURCES.add(new Source(pos, core, strength, region, LensType.REMNANT, null));
        }
    }

    /** 杖の先の球の見かけの半径に対する、歪みの大きさと範囲。 */
    private static final float STAFF_LENS_PER_ORB = 0.8F;
    private static final float STAFF_REGION_PER_ORB = 2.4F;
    /** 一人称の歪みを置く奥行き（ブロック）。これより奥の景色が歪む。 */
    private static final float STAFF_DEPTH = 1.0F;

    /** グラビトン・マニピュレーターを持っているプレイヤーの杖の先に、小さな歪みを置く。 */
    private static void addHeldStaffs(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        float pt = event.getPartialTick();
        for (net.minecraft.world.entity.player.Player p : mc.level.players()) {
            for (net.minecraft.world.InteractionHand hand : net.minecraft.world.InteractionHand.values()) {
                if (!StaffTipTracker.distorts(p.getItemInHand(hand))) {
                    continue;
                }
                boolean right = (hand == net.minecraft.world.InteractionHand.MAIN_HAND)
                        == (p.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT);
                Vec3 tip;
                if (p == mc.player && mc.options.getCameraType().isFirstPerson()) {
                    // 画面上の位置から、今の視野角で同じ所に写るワールドの点を逆算する
                    var cam = event.getCamera();
                    Matrix4f proj = event.getProjectionMatrix();
                    Vec3 look = new Vec3(cam.getLookVector());
                    Vec3 up = new Vec3(cam.getUpVector());
                    Vec3 left = new Vec3(cam.getLeftVector());
                    // 手の揺れ・振り・持ち替えに合わせるため、直前のフレームで実際に杖の球が描かれた位置を使う。
                    // まだ描かれていない（持ち替えた直後など）なら歪みも出さない
                    float[] seen = StaffTipTracker.recent(right);
                    if (seen == null) {
                        continue;
                    }
                    float sx = seen[0];
                    float sy = seen[1];
                    float lensUv = seen[2] * STAFF_LENS_PER_ORB;
                    float regionUv = seen[2] * STAFF_REGION_PER_ORB;
                    float d = STAFF_DEPTH;
                    tip = cam.getPosition().add(look.scale(d))
                            .add(left.scale(-sx * d / proj.m00())).add(up.scale(sy * d / proj.m11()));
                    // 縦の UV での大きさ → ブロック（r_uv = m11 × 半径 ÷ 奥行き ÷ 2 の逆）
                    float radius = lensUv * 2 * d / proj.m11();
                    float region = regionUv * 2 * d / proj.m11();
                    addDistortion(tip, radius, 0.8F, region);
                    continue;
                } else {
                    float yaw = net.minecraft.util.Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot) * net.minecraft.util.Mth.DEG_TO_RAD;
                    Vec3 forward = new Vec3(-net.minecraft.util.Mth.sin(yaw), 0, net.minecraft.util.Mth.cos(yaw));
                    Vec3 side = new Vec3(-net.minecraft.util.Mth.cos(yaw), 0, -net.minecraft.util.Mth.sin(yaw));
                    tip = p.getPosition(pt).add(0, p.getBbHeight() * 0.62 + 0.55, 0)
                            .add(side.scale(right ? 0.38 : -0.38)).add(forward.scale(0.35));
                }
                addDistortion(tip, 0.1F, 0.8F, 0.32F);
            }
        }
    }

    static void registerShaders(RegisterShadersEvent event) {
        shader = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Singulo.id("lensing"),
                    DefaultVertexFormat.POSITION_TEX), s -> shader = s);
        } catch (IOException e) {
            // 読めなければレンズなし（歪みなしの表示）で続ける
            Singulo.LOGGER.error("重力レンズのシェーダーを読めなかった", e);
        }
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

    /** シェーダーパック使用時に、合成のあとで掛けるために覚えておくレンズ（ワールドを描き終えた時点のもの）。 */
    private record Pending(List<Source> sources, Vec3 cam, Matrix4f proj, Quaternionf rotation) {}

    private static Pending pending;

    /** GUI を描く直前（シェーダーパックの合成が終わったあと）に、覚えておいたレンズを掛ける。 */
    static void onRenderGui(net.minecraftforge.client.event.RenderGuiEvent.Pre event) {
        Pending p = pending;
        pending = null;
        if (p == null || shader == null) {
            return;
        }
        SOURCES.clear();
        SOURCES.addAll(p.sources());
        try {
            apply(p.cam(), p.proj(), p.rotation(), false, false);
        } finally {
            SOURCES.clear();
        }
    }

    static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        deferLensUntilTranslucent = false;
        try {
            StaffTipTracker.nextFrame();
            if (shader != null && enabled()) {
                addHeldStaffs(event);
            }
            if (!SOURCES.isEmpty() && shader != null && enabled()) {
                if (shaderPackInUse()) {
                    // シェーダーパックの合成のあとで掛ける
                    pending = new Pending(List.copyOf(SOURCES), event.getCamera().getPosition(), new Matrix4f(event.getProjectionMatrix()),
                            new Quaternionf(event.getCamera().rotation()));
                } else {
                    applyWithJets(event, false);
                }
            }
        } finally {
            SOURCES.clear();
            // レンズがないフレームや、レンズを切っているときのジェット（組もここで片付ける）
            GlowDepth.finishJets(event);
        }
    }


    /**
     * このフレームのレンズを、鍛造炉のジェットとはさんで掛ける。writeDepth なら影と円盤の所に奥行きを書く（透ける物を描く前に掛けるとき）。
     */
    private static void applyWithJets(RenderLevelStageEvent event, boolean writeDepth) {
            // ジェットより奥のレンズ → ジェット → 手前のレンズ（奥のブラックホールがジェットの上に出ないように）。
            // 鍛造炉の炉心のレンズは、遠い炉から順に「その炉の奥側の光 → 炉心のレンズ → 手前側の光」とはさむ
            // （カメラと炉心のあいだのジェットの上に、炉心のブラックホールが出ないように）
            Vec3 cam = event.getCamera().getPosition();
            drawn.addAll(SOURCES);
            weaponArea = writeDepth && AndroidWeaponLight.lensTarget() != null
                    ? WeaponArea.onScreen(event.getProjectionMatrix(), GlowDepth.entityModelView()) : List.of();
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
        return project(sources, event.getCamera().getPosition(), event.getProjectionMatrix(), event.getCamera().rotation(),
                main.width, main.height).stream().map(Draw::terrain).toList();
    }

    private static Matrix4f viewRotation(Quaternionf camera) {
        return new Matrix4f().rotationY((float) Math.PI).rotate(camera.conjugate(new Quaternionf()));
    }

    /** ワールドの点の深度バッファの値（カメラの後ろなら 0）。 */
    private static float depthOf(Vec3 at, RenderLevelStageEvent event) {
        Vec3 d = at.subtract(event.getCamera().getPosition());
        var clip = new Vector4f((float) d.x, (float) d.y, (float) d.z, 1);
        viewRotation(event.getCamera().rotation()).transform(clip);
        event.getProjectionMatrix().transform(clip);
        return clip.w <= 0.05F ? 0 : Mth.clamp(clip.z / clip.w * 0.5F + 0.5F, 0F, 1F);
    }

    /** sources のレンズだけを掛ける（空なら何もしない）。 */
    private static void applyOnly(List<Source> sources, Vec3 cam, RenderLevelStageEvent event, boolean writeDepth) {
        if (sources.isEmpty()) {
            return;
        }
        SOURCES.clear();
        SOURCES.addAll(sources);
        apply(cam, event.getProjectionMatrix(), event.getCamera().rotation(), true, writeDepth);
    }

    /**
     * 透ける物（ガラス・水など）を描く前に、このフレームのレンズを掛ける（0.23.0。GlowDepth が固体だけの奥行きを写した直後に呼ぶ）。
     * 奥の景色を歪めてから、手前のガラスがその上に描かれる。影と降着円盤の所はレンズが奥行きを書くので、ブラックホールより
     * 奥のガラスは影や円盤の上に出ない。
     * 鍛造炉のジェットも、レンズとの前後の重ね方（奥のレンズ → ジェット → 手前のレンズ）のまま、ここで一緒に描く。
     * シェーダーパック使用時は、これまでどおり合成のあとで掛ける。手に持った杖のレンズは、ワールドを描き終えてから足すので、
     * そのとき掛ける。
     * <p>
     * 1.0.0-rc3: 処理優先・描画優先（Fast・Fancy）では、透ける地形を別の画面に描かせておき（{@link #beginTranslucentTerrain}）、
     * レンズを1つ掛けるたびに、その範囲の、そのレンズより奥の地形だけを先に重ねる。奥のガラスは景色と一緒に歪み、手前のガラスは
     * 歪まない。レンズがいくつあっても、アンドロイドの武器の光（{@link AndroidWeaponLight}）があっても同じ。1画素に残る透ける
     * 地形は1枚ぶん（色は重ねた結果、奥行きはいちばん手前）なので、レンズの手前と奥でガラスが重なる画素は、手前の物として扱う。
     */
    private static boolean deferLensUntilTranslucent;
    private static boolean translucentTerrainCaptured;
    /** レンズを掛けながら、別の画面の透ける地形を重ねている最中なら、どこまで重ねたか。 */
    @Nullable
    private static LensTerrainCells terrainCells;
    /** レンズに写りうる武器の光の、画面の範囲。レンズが光を曲げて写した範囲も足していく。 */
    private static List<WeaponArea.Rect> weaponArea = List.of();

    public static boolean beginTranslucentTerrain() {
        if (!deferLensUntilTranslucent) return false;
        WeaponTransparency.beginLensTerrain(Minecraft.getInstance().getMainRenderTarget());
        translucentTerrainCaptured = true;
        return true;
    }

    /** Vanilla's legacy shader resets separate alpha blending on bind. */
    public static void preserveCapturedTerrainAlpha() {
        if (translucentTerrainCaptured) {
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                    GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        }
    }

    /** Fallback if a replacement renderer skips the after-terrain event. */
    public static void finishTranslucentTerrain(boolean rendered) {
        if (!translucentTerrainCaptured) return;
        translucentTerrainCaptured = false;
        if (rendered) finishTerrainLayers(LensTerrainCells.EVERYTHING);
        else Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
    }

    /** 残りの（どのレンズよりも手前か、レンズの範囲の外の）透ける地形と、武器の光を重ねる。 */
    private static void finishTerrainLayers(List<LensTerrainCells.Cell> rest) {
        AndroidWeaponLight.finishLensedTerrain(Minecraft.getInstance().getMainRenderTarget(), rest);
    }

    static void afterTranslucentTerrain(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || !translucentTerrainCaptured) return;
        translucentTerrainCaptured = false;
        deferLensUntilTranslucent = false;
        var cells = new LensTerrainCells(terrainLenses(SOURCES, event));
        terrainCells = cells;
        try {
            Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
            applyWithJets(event, true);
        } finally {
            terrainCells = null;
            SOURCES.clear();
            finishTerrainLayers(cells.rest());
        }
    }

    static void beforeTranslucent(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
        if (!needsWorldDepth()) {
            return;
        }
        // Fabulous uses a separate translucent target. Keep the existing path there.
        deferLensUntilTranslucent = !Minecraft.useShaderTransparency() && WeaponTerrainHook.active() && WeaponTransparency.available();
        if (deferLensUntilTranslucent) return;
        try {
            applyWithJets(event, true);
        } finally {
            SOURCES.clear();
            AndroidWeaponLight.finishLensing();
        }
    }

    /**
     * レンズを掛ける。useDepth が false なら深度を使わない（シェーダーパック使用時）。writeDepth なら、影と降着円盤の所に
     * ブラックホールの奥行きを書く（透ける物を描く前に掛けるとき。あとで描く奥のガラスを、影や円盤の上に出さない）。
     */
    private static void apply(Vec3 cam, Matrix4f proj, Quaternionf cameraRotation, boolean useDepth, boolean writeDepth) {
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        // Fabulous composites color back into main and clears its depth first. The
        // translucent target retains opaque terrain plus the translucent depth.
        // 0.23.0: ガラスなどの透ける物は、手前にあってもレンズを隠さない（向こうのブラックホールが見える）。透ける物を描く前に
        // 写した固体だけの奥行きを読む。写していない（このフレームの途中で足したレンズだけの）ときは、これまでどおり
        RenderTarget solid = useDepth ? GlowDepth.solidDepthThisFrame() : null;
        RenderTarget depthSource = solid != null ? solid : mc.levelRenderer.getTranslucentTarget();
        if (depthSource == null || !useDepth || writeDepth) {
            // 透ける物を描く前（writeDepth）は、画面の奥行きがそのまま固体だけの奥行き。先に掛けたレンズが書いた影の奥行きも
            // 次の回で読めるよう、画面から写す
            depthSource = main;
        }
        // 奥のレンズから描く。同じ場所に重ねた歪みと影では、影と円盤を手前（あと）にする
        SOURCES.sort(Comparator.comparingDouble((Source s) -> -s.pos.distanceToSqr(cam)).thenComparing(s -> s.disk != null));
        List<Draw> draws = project(SOURCES, cam, proj, cameraRotation, main.width, main.height);
        if (draws.isEmpty()) {
            return;
        }
        var glState = new LegacyGlState();
        var previousShader = RenderSystem.getShader();
        int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int activeTexture = GlStateManager._getActiveTexture();
        int sampler0 = RenderSystem.getShaderTexture(0), sampler1 = RenderSystem.getShaderTexture(1);
        RenderSystem.activeTexture(GL13.GL_TEXTURE1);
        int texture1 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        int texture0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try (var bindings = new FramebufferBindings()) {
            RenderSystem.disableScissor();
            drawPasses(main, depthSource, proj, draws, useDepth, writeDepth);
        } finally {
            RenderSystem.setShaderTexture(0, sampler0);
            RenderSystem.setShaderTexture(1, sampler1);
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            RenderSystem.bindTexture(texture0);
            RenderSystem.activeTexture(GL13.GL_TEXTURE1);
            RenderSystem.bindTexture(texture1);
            RenderSystem.activeTexture(activeTexture);
            RenderSystem.setShader(() -> previousShader);
            GlStateManager._glUseProgram(program);
            glState.restore();
        }
    }

    /** 画面に写るレンズを、sources の順のまま描画の値に直す（カメラの後ろ・画面の外・1画素に満たないものは除く）。 */
    private static List<Draw> project(List<Source> sources, Vec3 cam, Matrix4f proj, Quaternionf cameraRotation, int w, int h) {
        float aspect = (float) w / h;
        Matrix4f view = viewRotation(cameraRotation);
        List<Draw> draws = new ArrayList<>();
        for (Source s : sources) {
            Vector4f v = new Vector4f((float) (s.pos.x - cam.x), (float) (s.pos.y - cam.y), (float) (s.pos.z - cam.z), 1);
            view.transform(v);
            Vector3f inView = new Vector3f(v.x, v.y, v.z);
            proj.transform(v);
            if (v.w <= 0.05F) {
                continue;                                    // カメラの後ろ
            }
            float x = v.x / v.w * 0.5F + 0.5F;
            float y = v.y / v.w * 0.5F + 0.5F;
            float depth = Mth.clamp(v.z / v.w * 0.5F + 0.5F, 0F, 1F);
            float r = proj.m11() * s.radius / v.w * 0.5F;   // 縦方向の UV での半径
            // 歪みは球（region）の中だけ
            float reach = r * s.region / s.radius;
            if (reach * h < 1) {
                continue;                                    // 1画素に満たない
            }
            float uvPerBlock = r / s.radius;
            float[] lens;
            float[] sphere;
            float[] disk = NO_DISK;
            if (s.type == LensType.BLACK_HOLE) {
                float horizon = s.radius / EINSTEIN_PER_HORIZON;
                float shadow = shadowRadius(horizon, s.region);
                // 背景までの距離の比 D_ls / D_s。背景はカメラからブラックホールまでと同じくらい（球の中から見るなら
                // 球の半径くらい）奥にあるとみなす。近くで見るほど影が大きく、遠くから見るほどアインシュタインリングが広がる
                float behind = Math.max(v.w, s.region);
                float k = behind / (v.w + behind);
                sphere = new float[]{v.w, horizon, reach, k};
                if (s.disk != null) {
                    // 光の経路をたどるときの地平線の半径は、影の大きさから逆算する（影を球の範囲に収めて小さくしたときも
                    // 影と円盤の回り込みが合うように）。中心と面の向きはカメラから見た座標で渡す
                    Vector3f nv = view.transformDirection(new Vector3f((float) s.disk.normal.x, (float) s.disk.normal.y,
                            (float) s.disk.normal.z));
                    disk = new float[]{inView.x, inView.y, inView.z, shadow / SHADOW_PER_HORIZON,
                            nv.x, nv.y, nv.z, s.disk.inner, s.disk.outer, s.disk.beaming * s.strength, s.disk.brightness, s.disk.swirl};
                }
                lens = new float[]{x, y, Math.min(shadow * uvPerBlock, 0.5F), s.strength};
            } else if (s.type == LensType.REMNANT) {
                sphere = new float[]{v.w, s.radius, reach, -1};
                lens = new float[]{x, y, r, s.strength};
            } else {
                // 歪みだけ: 手前の面はアインシュタイン半径の 0.45 倍（従来どおり）
                sphere = new float[]{v.w, s.radius * 0.4545F, reach, 0};
                lens = new float[]{x, y, Math.min(r, 0.5F), s.strength};
            }
            // 描く範囲: 歪みの球と円盤を覆う長方形（はみ出した分は切る。画面にかからないレンズはここで落ちる）
            float[] rect = {x - reach / aspect, y - reach, x + reach / aspect, y + reach};
            if (s.disk != null) {
                includeDisk(rect, inView, s.disk.outer, proj);
            }
            float minX = Math.max(rect[0] - 2F / w, 0);
            float minY = Math.max(rect[1] - 2F / h, 0);
            float maxX = Math.min(rect[2] + 2F / w, 1);
            float maxY = Math.min(rect[3] + 2F / h, 1);
            if (minX < maxX && minY < maxY) {
                draws.add(new Draw(lens, sphere, disk, minX, minY, maxX, maxY, depth));
            }
        }
        return draws;
    }

    private static void drawPasses(RenderTarget main, RenderTarget depthSource, Matrix4f proj, List<Draw> draws,
                                   boolean useDepth, boolean writeDepth) {
        int w = main.width, h = main.height;
        if (copy == null || copy.width != w || copy.height != h || copy.isStencilEnabled() != depthSource.isStencilEnabled()) {
            if (copy != null) {
                copy.destroyBuffers();
            }
            // 深度もコピーする（描き込み先の深度をそのまま読むと、フレームによって読めたり読めなかったりして、
            // 手前のブロックの上にレンズが出たり消えたりする）。形式を合わせるため、ステンシルの有無も深度の読み元にそろえる
            copy = new TextureTarget(w, h, true, Minecraft.ON_OSX);
            if (depthSource.isStencilEnabled()) {
                copy.enableStencil();
            }
            // 歪めて拡大した所はなめらかに補間し、縮める所はミップマップで（1画素が写す範囲をならして）読む
            copy.setFilterMode(GL11.GL_LINEAR);
            GlStateManager._bindTexture(copy.getColorTextureId());
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
            GlStateManager._bindTexture(0);
        }

        shader.safeGetUniform("InvProj").set(new Matrix4f(proj).invert());
        shader.safeGetUniform("DepthParams").set(proj.m22(), proj.m32());
        shader.safeGetUniform("Aspect").set((float) w / h);
        shader.safeGetUniform("Focal").set(proj.m11() * 0.5F);
        shader.safeGetUniform("UseDepth").set(useDepth ? 1.0F : 0.0F);
        // drawWithShader は描く直前に SamplerN を RenderSystem のシェーダーテクスチャで上書きするので、
        // setSampler ではなくそちらに画面のコピーを渡す（でないと別のテクスチャを読んで画面が真っ黒になる）
        RenderSystem.setShaderTexture(0, copy.getColorTextureId());
        // 深度: 球より手前のものを歪めないのに使う（コピーしたもの。シェーダーパック使用時は読まない）
        RenderSystem.setShaderTexture(1, copy.getDepthTextureId());

        if (writeDepth) {
            // 深度の比べ方は「いつも通す」にして、シェーダーが決めた奥行き（影・円盤の所だけブラックホールの奥行き）を書く
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_ALWAYS);
            RenderSystem.depthMask(true);
        } else {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
        }
        RenderSystem.disableBlend();
        RenderSystem.setShader(() -> shader);
        drawLayer(main, depthSource, draws, useDepth, writeDepth, false);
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
        if (!near.isEmpty()) drawLayer(weapons, weapons, near, true, true, true);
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

    private static void drawLayer(RenderTarget target, RenderTarget depthSource, List<Draw> draws, boolean useDepth,
                                  boolean writeDepth, boolean weaponLayer) {
        shader.safeGetUniform("WeaponLayer").set(weaponLayer ? 1 : 0);
        int[] passes = passes(draws);
        int passCount = java.util.Arrays.stream(passes).max().orElse(-1) + 1;
        // 最初は全画面を写す。それ以降、前のパスで描いた長方形の外はコピーと同じ色・奥行きのまま。
        // 武器の層に移るときも、この範囲を全画面からやり直す。
        float minX = 0, minY = 0, maxX = 1, maxY = 1;
        boolean terrain = terrainCells != null && !weaponLayer;
        for (int pass = 0; pass < passCount; pass++) {
            if (terrain) {
                // 同じパスのレンズは画面で重ならないので、それぞれの範囲に、そのレンズより奥の透ける地形を重ねてから写す
                List<LensTerrainCells.Lens> lenses = new ArrayList<>();
                for (int i = 0; i < passes.length; i++) {
                    if (passes[i] != pass) continue;
                    Draw d = draws.get(i);
                    lenses.add(d.terrain());
                    minX = Math.min(minX, d.minX);
                    minY = Math.min(minY, d.minY);
                    maxX = Math.max(maxX, d.maxX);
                    maxY = Math.max(maxY, d.maxY);
                }
                drawTerrain(terrainCells.behindEach(lenses));
            }
            copyScreen(target, depthSource, minX, minY, maxX, maxY, useDepth && (pass == 0 || writeDepth));
            minX = minY = 1;
            maxX = maxY = 0;
            for (int i = 0; i < passes.length; i++) {
                if (passes[i] != pass) continue;
                Draw d = draws.get(i);
                drawLens(d);
                if (pass + 1 == passCount) continue;
                minX = Math.min(minX, d.minX);
                minY = Math.min(minY, d.minY);
                maxX = Math.max(maxX, d.maxX);
                maxY = Math.max(maxY, d.maxY);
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
    private static void copyScreen(RenderTarget main, RenderTarget depthSource, float minX, float minY,
                                   float maxX, float maxY, boolean depth) {
        // UV をピクセル境界へ外向きに丸め、頂点の座標変換で生じる誤差に1画素の余白を取る。
        int x0 = Math.max(0, (int) (minX * main.width) - 1);
        int y0 = Math.max(0, (int) (minY * main.height) - 1);
        int x1 = Math.min(main.width, (int) Math.ceil(maxX * main.width) + 1);
        int y1 = Math.min(main.height, (int) Math.ceil(maxY * main.height) + 1);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, copy.frameBufferId);
        GlStateManager._glBlitFrameBuffer(x0, y0, x1, y1, x0, y0, x1, y1,
                depth && depthSource == main ? GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT : GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        if (depth && depthSource != main) {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, depthSource.frameBufferId);
            GlStateManager._glBlitFrameBuffer(x0, y0, x1, y1, x0, y0, x1, y1, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
        }
        GlStateManager._bindTexture(copy.getColorTextureId());
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        GlStateManager._bindTexture(0);
        main.bindWrite(true);
    }

    private static void drawLens(Draw d) {
        shader.safeGetUniform("Lens").set(d.lens[0], d.lens[1], d.lens[2], d.lens[3]);
        shader.safeGetUniform("Sphere").set(d.sphere[0], d.sphere[1], d.sphere[2], d.sphere[3]);
        shader.safeGetUniform("Disk").set(d.disk[0], d.disk[1], d.disk[2], d.disk[3]);
        shader.safeGetUniform("DiskN").set(d.disk[4], d.disk[5], d.disk[6], d.disk[7]);
        shader.safeGetUniform("DiskP").set(d.disk[8], d.disk[9], d.disk[10], d.disk[11]);
        float x0 = d.minX * 2 - 1;
        float y0 = d.minY * 2 - 1;
        float x1 = d.maxX * 2 - 1;
        float y1 = d.maxY * 2 - 1;
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        b.vertex(x0, y0, 0).uv(d.minX, d.minY).endVertex();
        b.vertex(x1, y0, 0).uv(d.maxX, d.minY).endVertex();
        b.vertex(x1, y1, 0).uv(d.maxX, d.maxY).endVertex();
        b.vertex(x0, y1, 0).uv(d.minX, d.maxY).endVertex();
        BufferUploader.drawWithShader(b.end());
    }
}
