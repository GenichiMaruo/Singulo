package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import net.minecraft.world.attribute.EnvironmentAttributes;
import org.lwjgl.system.MemoryStack;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraMonitorBlockEntity;
import io.github.genichimaruo.singulo.camera.SplitMonitorBlockEntity;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.OutlineBufferSource;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** メインカメラ・プレイヤー・チャンクの可視判定を動かさず、小さな専用描画先に撮影する。 */
final class CameraCapture implements AutoCloseable {
    private static boolean capturing;
    /** 撮影中の面の向き。撮影していなければ null。 */
    private static Quaternionf filming;
    private static Vec3 filmingFrom;
    /** The parameter of GpuFence.awaitCompletion is called timeoutMs, but it reaches glClientWaitSync as nanoseconds. */
    private static final long READBACK_NANOS = 250_000_000;
    private final Minecraft mc = Minecraft.getInstance();
    private final int width, height;
    // resize の途中で失敗しても、確保済みのテクスチャと描画先を close で解放できるようにする。
    private final CameraCaptureTargets targets;
    private final ByteBufferBuilder memory = new ByteBufferBuilder(256 * 1024);
    private final LinkedHashMap<RenderType, ByteBufferBuilder> glints = new LinkedHashMap<>();
    private final MultiBufferSource.BufferSource buffers;
    private final ByteBufferBuilder crumblingMemory = new ByteBufferBuilder(16 * 1024);
    private final SubmitNodeStorage cameraSubmissions = new SubmitNodeStorage();
    private final FeatureRenderDispatcher cameraFeatures;
    private final NativeImage[] faces;
    private final Matrix4f projection;
    private CameraAtlas atlas;
    private record ObjectView(BlockEntity block, int light) {}
    private record EntityView(Entity entity, Vec3 position, int light) {}
    private final List<ObjectView> objects = new ArrayList<>();
    private final List<EntityView> entities = new ArrayList<>();
    private final Map<CameraDisplays, Identifier> screens = new IdentityHashMap<>();
    private final Set<BlockPos> controllers = new HashSet<>();
    private final Matrix4f clip = new Matrix4f();
    private final Matrix4f terrainView = new Matrix4f();

    static boolean capturing() { return capturing; }

    /** 光の板を向ける向き。頂点は submit より前の抽出で作るので、撮影中はここから撮影面の向きを渡す（ふだんはプレイヤーの視点）。 */
    static Quaternionf facing() {
        return filming != null ? filming : Minecraft.getInstance().gameRenderer.getMainCamera().rotation();
    }

    /** 目の位置（ワールド）。{@link #facing} と同じく、撮影中は撮影している場所（ふだんはプレイヤーの視点）。 */
    static Vec3 eye() {
        return filmingFrom != null ? filmingFrom : Minecraft.getInstance().gameRenderer.getMainCamera().position();
    }

    CameraCapture(boolean panoramic, int size) {
        width = panoramic ? size : CameraFeeds.WIDTH;
        height = panoramic ? size : CameraFeeds.HEIGHT;
        targets = new CameraCaptureTargets(width, height, panoramic);
        projection = new Matrix4f().perspective((panoramic ? 90 : 60) * Mth.DEG_TO_RAD, (float) width / height,
                0.04F, CameraTerrain.RADIUS + 2);
        faces = new NativeImage[panoramic ? CameraProjection.FACES.length : 0];
        // バニラは本体と光沢の両方に同じ頂点を送る。共有バッファだけだと本体の取得時に光沢が閉じてしまう。
        for (var type : List.of(RenderTypes.armorEntityGlint(), RenderTypes.glint(), RenderTypes.glintTranslucent(),
                RenderTypes.entityGlint())) {
            glints.put(type, new ByteBufferBuilder(type.bufferSize()));
        }
        buffers = MultiBufferSource.immediateWithBuffers(glints, memory);
        cameraFeatures = new FeatureRenderDispatcher(cameraSubmissions, mc.getModelManager(), buffers,
                mc.getAtlasManager(), new OutlineBufferSource(), MultiBufferSource.immediate(crumblingMemory),
                mc.font, new GameRenderState());
    }

    Set<BlockPos> capture(CameraBlockEntity camera, CameraTerrain terrain, int yaw, int pitch,
                 CameraProjection panorama, DynamicTexture texture, float partial) {
        ClientLevel level = mc.level;
        Quaternionf mount = CameraProjection.mount(camera.facing());
        Quaternionf look = new Quaternionf(mount).mul(CameraProjection.turn(yaw, pitch, 0));
        Vector3f lens = mount.transform(new Vector3f(0, 0, panorama == null ? -1F / 16 : -6F / 16));
        if (panorama == null) lens.add(look.transform(new Vector3f(0, 0, -6F / 16)));
        Vec3 eye = camera.getBlockPos().getCenter().add(lens.x, lens.y, lens.z);
        int sky = 0xFF000000 | level.environmentAttributes().getValue(EnvironmentAttributes.SKY_COLOR, BlockPos.containing(eye));
        var oldProjection = RenderSystem.getProjectionMatrixBuffer();
        var oldProjectionType = RenderSystem.getProjectionType();
        boolean gpu = false;
        targets.begin();
        RenderSystem.getModelViewStack().pushMatrix();
        try (MemoryStack stack = MemoryStack.stackPush();
             GpuBuffer projectionUniform = RenderSystem.getDevice().createBuffer(() -> "Singulo camera objects projection",
                     GpuBuffer.USAGE_UNIFORM, Std140Builder.onStack(stack, 64).putMat4f(projection).get())) {
            RenderSystem.setProjectionMatrix(projectionUniform.slice(), ProjectionType.PERSPECTIVE);
            if (CameraAtlas.available()) {
                if (atlas == null) atlas = new CameraAtlas();
                gpu = atlas.begin(texture);
            }
            collectObjects(level, terrain, camera, eye, partial);
            if (panorama == null) {
                var face = draw(terrain, eye, lens, look, partial, sky);
                if (gpu) atlas.project(targets.projectionSource(), null);
                else {
                    read(face, texture.getPixels(), true);
                    texture.upload();
                }
            } else {
                for (int i = 0; i < faces.length; i++) {
                    var side = CameraProjection.FACES[i];
                    Quaternionf rotation = new Quaternionf(mount).mul(CameraProjection.mount(side));
                    var face = draw(terrain, eye, lens, rotation, partial, sky);
                    if (gpu) targets.copyFace(atlas, i);
                    else {
                        if (faces[i] == null) faces[i] = new NativeImage(width, height, false);
                        read(face, faces[i], false);
                    }
                }
                if (gpu) atlas.project(targets.projectionSource(), panorama);
                else {
                    panorama.project(faces, texture.getPixels());
                    texture.upload();
                }
            }
            return Set.copyOf(controllers);
        } finally {
            controllers.clear();
            screens.clear();
            objects.clear();
            entities.clear();
            if (gpu) atlas.detach();
            RenderSystem.getModelViewStack().popMatrix();
            RenderSystem.setProjectionMatrix(oldProjection, oldProjectionType);
        }
    }

    /** GPUで投影できたときだけ撮影面が横3枚のアトラスに残る。 */
    boolean hasAtlasFrame() {
        return atlas != null && targets.hasPanorama();
    }

    /** 同じフレーム・同じ解像度の別の投影先では5方向の撮影結果をそのまま使える。 */
    boolean projectAgain(CameraProjection map, DynamicTexture texture) {
        if (!hasAtlasFrame() || !atlas.begin(texture)) return false;
        try {
            atlas.project(targets.projectionSource(), map);
            return true;
        } finally {
            atlas.detach();
        }
    }

    private RenderTarget draw(CameraTerrain terrain, Vec3 eye, Vector3f lens, Quaternionf rotation,
                              float partial, int sky) {
        var target = targets.clearFace(sky);
        var oldColor = RenderSystem.outputColorTextureOverride;
        var oldDepth = RenderSystem.outputDepthTextureOverride;
        RenderSystem.outputColorTextureOverride = target.getColorTextureView();
        RenderSystem.outputDepthTextureOverride = target.getDepthTextureView();
        try {
            var view = new Matrix4f().rotation(new Quaternionf(rotation).conjugate());
            RenderSystem.getModelViewStack().set(view);
            clip.set(projection).mul(view);
            view.translate(-lens.x, -lens.y, -lens.z, terrainView);
            terrain.draw(target, terrainView, projection, false);
            renderObjects(eye, rotation, view, partial);
            terrain.draw(target, terrainView, projection, true);
            return target;
        } finally {
            RenderSystem.outputColorTextureOverride = oldColor;
            RenderSystem.outputDepthTextureOverride = oldDepth;
        }
    }

    private void read(RenderTarget face, NativeImage image, boolean opaque) {
        var device = RenderSystem.getDevice();
        var encoder = device.createCommandEncoder();
        int bytes = Math.multiplyExact(Math.multiplyExact(width, height), 4);
        try (GpuBuffer readback = device.createBuffer(() -> "Singulo camera readback",
                GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ, bytes)) {
            encoder.copyTextureToBuffer(face.getColorTexture(), readback, 0, () -> {}, 0);
            // The fallback already needs the pixels synchronously; bound the wait instead of freezing the client.
            try (var fence = device.createCommandEncoder().createFence()) {
                if (!fence.awaitCompletion(READBACK_NANOS)) throw new IllegalStateException("Camera readback timed out");
            }
            try (var view = encoder.mapBuffer(readback, true, false)) {
                var rgba = view.data();
                for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                    int red = rgba.get() & 255, green = rgba.get() & 255, blue = rgba.get() & 255, alpha = rgba.get() & 255;
                    image.setPixel(x, opaque ? height - 1 - y : y, ((opaque ? 255 : alpha) << 24) | (red << 16) | (green << 8) | blue);
                }
            }
        }
    }

    /** 5方向とも撮影位置と時刻が同じなので、候補の探索と照明の取得は1回でよい。 */
    private void collectObjects(ClientLevel level, CameraTerrain terrain, CameraBlockEntity camera, Vec3 eye, float partial) {
        for (var be : terrain.objects()) {
            if (be.isRemoved()) continue;
            if (be instanceof CameraMonitorBlockEntity || be instanceof SplitMonitorBlockEntity) {
                if (camera.panoramic()) {
                    // 5面の端に映っても、220°の視野からブロック全体が外れる場合は更新しない。
                    Vec3 delta = be.getBlockPos().getCenter().subtract(eye);
                    double depth = delta.dot(Vec3.atLowerCornerOf(camera.facing().getUnitVec3i()));
                    if (depth < CameraProjection.LIMIT * delta.length() - MONITOR_RADIUS) continue;
                }
                objects.add(new ObjectView(be, 0));
            } else objects.add(new ObjectView(be, LevelRenderer.getLightCoords(level, be.getBlockPos())));
        }
        var dispatcher = mc.getEntityRenderDispatcher();
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity || entity instanceof ItemEntity || entity instanceof VehicleEntity)
                    || entity.isRemoved() || entity.isSpectator() || entity.isInvisibleTo(mc.player)
                    || entity.distanceToSqr(eye) > CameraTerrain.RADIUS * CameraTerrain.RADIUS) continue;
            entities.add(new EntityView(entity, entity.getPosition(partial).subtract(eye),
                    dispatcher.getPackedLightCoords(entity, partial)));
        }
    }

    // 枠よりわずかに手前にある画面の隅まで含む、ブロック中心からの距離。
    private static final float MONITOR_RADIUS = 0.88F;

    /** 撮影中は直近の完成画像だけを参照する。タイルや撮影方向が変わっても同じ画面には1回だけ問い合わせる。 */
    Identifier monitorImage(CameraDisplays screen) {
        return screens.computeIfAbsent(screen, group -> {
            var control = group.controller(mc.level);
            if (control == null) return CameraFeeds.black();
            controllers.add(control.getBlockPos());
            return CameraFeeds.snapshot(control);
        });
    }

    Identifier remoteSnapshot(BlockPos receiver, BlockPos target) {
        controllers.add(receiver);
        return CameraFeeds.remoteSnapshot(receiver, target);
    }

    private void renderObjects(Vec3 eye, Quaternionf orientation, Matrix4f rotation, float partial) {
        if (objects.isEmpty() && entities.isEmpty()) return;
        capturing = true;
        filming = orientation;
        filmingFrom = eye;
        cameraSubmissions.clear();
        var camera = new CameraRenderState();
        camera.pos = eye;
        camera.blockPos = BlockPos.containing(eye);
        camera.orientation = new Quaternionf(orientation);
        camera.initialized = true;
        var frustum = new Frustum(rotation, projection);
        frustum.prepare(eye.x, eye.y, eye.z);
        try {
            var dispatcher = mc.getEntityRenderDispatcher();
            var blockDispatcher = mc.getBlockEntityRenderDispatcher();
            PoseStack pose = new PoseStack();
            for (var view : objects) {
                var be = view.block;
                var pos = be.getBlockPos();
                boolean monitor = be instanceof CameraMonitorBlockEntity || be instanceof SplitMonitorBlockEntity;
                float radius = monitor ? MONITOR_RADIUS : 1.5F;
                if (!clip.testSphere((float) (pos.getX() + 0.5 - eye.x),
                        (float) (pos.getY() + 0.5 - eye.y), (float) (pos.getZ() + 0.5 - eye.z), radius)) continue;
                pose.pushPose();
                pose.translate(pos.getX() - eye.x, pos.getY() - eye.y, pos.getZ() - eye.z);
                int light = view.light;
                if (be instanceof CameraBlockEntity cameraBlock) {
                    CameraHeadRenderer.renderHead(cameraBlock, pose, buffers, light, OverlayTexture.NO_OVERLAY);
                } else if (be instanceof CameraMonitorBlockEntity screen) {
                    CameraMonitorRenderer.draw(screen, pose, buffers, eye, this);
                } else if (be instanceof SplitMonitorBlockEntity split) {
                    SplitMonitorRenderer.draw(split, pose, buffers, eye, this);
                } else {
                    var state = blockDispatcher.tryExtractRenderState(be, partial, null, frustum);
                    if (state != null) blockDispatcher.submit(state, pose, cameraSubmissions, camera);
                }
                pose.popPose();
            }
            if (!entities.isEmpty()) {
                // 本体が画角外でもビームやビットが映る。撮影面ごとの視錐台で各レンダラーに判定を任せる。
                for (var view : entities) {
                    if (!dispatcher.shouldRender(view.entity, frustum, eye.x, eye.y, eye.z)) continue;
                    Vec3 p = view.position;
                    var state = dispatcher.extractEntity(view.entity, partial);
                    dispatcher.submit(state, camera, p.x, p.y, p.z, pose, cameraSubmissions);
                }
            }
            cameraFeatures.renderAllFeatures();
            buffers.endBatch();
        } finally {
            cameraSubmissions.clear();
            cameraFeatures.endFrame();
            capturing = false;
            filming = null;
            filmingFrom = null;
        }
    }

    @Override
    public void close() {
        targets.close();
        if (atlas != null) atlas.close();
        for (var face : faces) if (face != null) face.close();
        cameraFeatures.close();
        crumblingMemory.close();
        glints.values().forEach(ByteBufferBuilder::close);
        memory.close();
    }
}
