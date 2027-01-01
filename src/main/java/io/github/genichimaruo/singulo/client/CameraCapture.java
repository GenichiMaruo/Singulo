package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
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
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** メインカメラ・プレイヤー・チャンクの可視判定を動かさず、小さな専用描画先に撮影する。 */
final class CameraCapture implements AutoCloseable {
    private static boolean capturing;
    /**
     * 頂点の置き場所。1.20.1 の BufferBuilder が確保したネイティブメモリは解放できないので、カメラごとには持たない。
     * 撮影は描画スレッドで1台ずつなので、全部のカメラで1組を使い回せる。
     */
    private static BufferBuilder memory;
    private static final LinkedHashMap<RenderType, BufferBuilder> GLINTS = new LinkedHashMap<>();
    private static MultiBufferSource.BufferSource buffers;
    private final Minecraft mc = Minecraft.getInstance();
    private final int width, height;
    // resize の途中で失敗しても、確保済みのテクスチャと描画先を close で解放できるようにする。
    private final RenderTarget target = new RenderTarget(true) {};
    private final NativeImage[] faces;
    private final Matrix4f projection;
    private CameraAtlas atlas;
    private record ObjectView(BlockEntity block, int light) {}
    private record EntityView(Entity entity, Vec3 position, int light) {}
    private final List<ObjectView> objects = new ArrayList<>();
    private final List<EntityView> entities = new ArrayList<>();
    private final Map<CameraDisplays, ResourceLocation> screens = new IdentityHashMap<>();
    private final Set<BlockPos> controllers = new HashSet<>();
    private final Matrix4f clip = new Matrix4f();
    private final Matrix4f terrainView = new Matrix4f();

    static boolean capturing() { return capturing; }

    CameraCapture(boolean panoramic, int size) {
        width = panoramic ? size : CameraFeeds.WIDTH;
        height = panoramic ? size : CameraFeeds.HEIGHT;
        projection = new Matrix4f().perspective((panoramic ? 90 : 60) * Mth.DEG_TO_RAD, (float) width / height,
                0.04F, CameraTerrain.RADIUS + 2);
        faces = new NativeImage[panoramic ? CameraProjection.FACES.length : 0];
    }

    private static MultiBufferSource.BufferSource buffers() {
        if (buffers != null) return buffers;
        if (memory == null) {
            memory = new BufferBuilder(256 * 1024);
            // バニラは本体と光沢の両方に同じ頂点を送る。共有バッファだけだと本体の取得時に光沢が閉じてしまう。
            for (var type : List.of(RenderType.armorEntityGlint(), RenderType.glint(), RenderType.glintTranslucent(),
                    RenderType.entityGlint(), RenderType.entityGlintDirect())) {
                GLINTS.put(type, new BufferBuilder(type.bufferSize()));
            }
        }
        return buffers = MultiBufferSource.immediateWithBuffers(GLINTS, memory);
    }

    /** 途中で失敗した撮影の頂点を捨てる。メモリは次の撮影で使い回す。 */
    private static void discardVertices() {
        buffers = null;
        discard(memory);
        GLINTS.values().forEach(CameraCapture::discard);
    }

    /** 1頂点も完成しないまま中断した場合、endOrDiscardIfEmpty だけでは書き込み位置が残る。 */
    static void discard(BufferBuilder builder) {
        if (builder.building()) {
            var left = builder.endOrDiscardIfEmpty();
            if (left != null) left.release();
        }
        builder.unsetDefaultColor();
        builder.discard();
    }

    Set<BlockPos> capture(CameraBlockEntity camera, CameraTerrain terrain, int yaw, int pitch,
                 CameraProjection panorama, DynamicTexture texture, float partial) {
        ClientLevel level = mc.level;
        Quaternionf mount = CameraProjection.mount(camera.facing());
        Quaternionf look = new Quaternionf(mount).mul(CameraProjection.turn(yaw, pitch, 0));
        Vector3f lens = mount.transform(new Vector3f(0, 0, panorama == null ? -1F / 16 : -6F / 16));
        if (panorama == null) lens.add(look.transform(new Vector3f(0, 0, -6F / 16)));
        Vec3 eye = camera.getBlockPos().getCenter().add(lens.x, lens.y, lens.z);
        Vec3 sky = level.getSkyColor(eye, partial);
        float[] oldFog = RenderSystem.getShaderFogColor().clone();
        float start = RenderSystem.getShaderFogStart(), end = RenderSystem.getShaderFogEnd();
        var oldOrientation = mc.getEntityRenderDispatcher().cameraOrientation();
        var oldProjection = RenderSystem.getProjectionMatrix();
        var sorting = RenderSystem.getVertexSorting();
        boolean gpu = false;
        RenderSystem.getModelViewStack().pushPose();
        try {
            RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
            RenderSystem.setShaderFogStart(CameraTerrain.RADIUS * 0.72F);
            RenderSystem.setShaderFogEnd(CameraTerrain.RADIUS - 1);
            RenderSystem.setShaderFogColor((float) sky.x, (float) sky.y, (float) sky.z);
            if (CameraAtlas.available() && (panorama == null || 3 * width <= RenderSystem.maxSupportedTextureSize())) {
                if (atlas == null) atlas = new CameraAtlas();
                gpu = atlas.begin(texture);
            }
            // GPU では正面・右・左／上・下の順に並べて一度だけ投影。CPU 経路は従来の1面ずつ。
            boolean packed = gpu && panorama != null;
            int w = packed ? 3 * width : width, h = packed ? 2 * height : height;
            if (target.width != w || target.height != h) target.resize(w, h, Minecraft.ON_OSX);
            target.setClearColor((float) sky.x, (float) sky.y, (float) sky.z, 1);
            collectObjects(level, terrain, camera, eye, partial);
            if (panorama == null) {
                draw(terrain, eye, lens, look, partial, 0);
                if (gpu) atlas.project(target, null);
                else {
                    read(texture.getPixels(), true);
                    texture.getPixels().flipY();
                    texture.upload();
                }
            } else {
                for (int i = 0; i < faces.length; i++) {
                    var side = CameraProjection.FACES[i];
                    Quaternionf rotation = new Quaternionf(mount).mul(CameraProjection.mount(side));
                    draw(terrain, eye, lens, rotation, partial, gpu ? i : 0);
                    if (!gpu) {
                        if (faces[i] == null) faces[i] = new NativeImage(target.width, target.height, false);
                        read(faces[i], false);
                    }
                }
                if (gpu) atlas.project(target, panorama);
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
            mc.getEntityRenderDispatcher().overrideCameraOrientation(oldOrientation);
            RenderSystem.getModelViewStack().popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(oldProjection, sorting);
            RenderSystem.setShaderFogColor(oldFog[0], oldFog[1], oldFog[2], oldFog[3]);
            RenderSystem.setShaderFogStart(start);
            RenderSystem.setShaderFogEnd(end);
        }
    }

    /** GPUで投影できたときだけ撮影面が横3枚のアトラスに残る。 */
    boolean hasAtlasFrame() {
        return atlas != null && target.width == 3 * width;
    }

    /** 同じフレーム・同じ解像度の別の投影先では5方向の撮影結果をそのまま使える。 */
    boolean projectAgain(CameraProjection map, DynamicTexture texture) {
        if (!hasAtlasFrame() || !atlas.begin(texture)) return false;
        try {
            atlas.project(target, map);
            return true;
        } finally {
            atlas.detach();
        }
    }

    private void draw(CameraTerrain terrain, Vec3 eye, Vector3f lens, Quaternionf rotation,
                      float partial, int tile) {
        RenderSystem.disableScissor();
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthMask(true);
        if (tile == 0) target.clear(Minecraft.ON_OSX);
        bindTile(tile);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        // rotation は +X が右、+Z が手前。描画側が受け取るのは、本体のカメラと同じ +X が左、+Z が奥の向き（名札・昼寝の Z など）
        mc.getEntityRenderDispatcher().overrideCameraOrientation(FxDraw.screen(rotation));
        var view = new Matrix4f().rotation(new Quaternionf(rotation).conjugate());
        RenderSystem.getModelViewStack().last().pose().set(view);
        RenderSystem.applyModelViewMatrix();
        if (!objects.isEmpty()) clip.set(projection).mul(view);
        view.translate(-lens.x, -lens.y, -lens.z, terrainView);
        terrain.draw(terrainView, projection, false);
        // Fabulous でも半透明アイテムの描画先をプレイヤー側のバッファに切り替えない。
        boolean panoramic = mc.gameRenderer.isPanoramicMode();
        try {
            mc.gameRenderer.setPanoramicMode(true);
            renderObjects(eye, view, partial);
        } finally {
            mc.gameRenderer.setPanoramicMode(panoramic);
        }
        bindTile(tile);
        terrain.draw(terrainView, projection, true);
    }

    private void bindTile(int tile) {
        target.bindWrite(false);
        RenderSystem.viewport(tile % 3 * width, tile / 3 * height, width, height);
    }

    private void read(NativeImage image, boolean opaque) {
        target.bindRead();
        image.downloadTexture(0, opaque);
        target.unbindRead();
    }

    /** 5方向とも撮影位置と時刻が同じなので、候補の探索と照明の取得は1回でよい。 */
    private void collectObjects(ClientLevel level, CameraTerrain terrain, CameraBlockEntity camera, Vec3 eye, float partial) {
        for (var be : terrain.objects()) {
            if (be.isRemoved()) continue;
            if (be instanceof CameraMonitorBlockEntity || be instanceof SplitMonitorBlockEntity) {
                if (camera.panoramic()) {
                    // 5面の端に映っても、220°の視野からブロック全体が外れる場合は更新しない。
                    Vec3 delta = be.getBlockPos().getCenter().subtract(eye);
                    double depth = delta.dot(Vec3.atLowerCornerOf(camera.facing().getNormal()));
                    if (depth < CameraProjection.LIMIT * delta.length() - MONITOR_RADIUS) continue;
                }
                objects.add(new ObjectView(be, 0));
            } else objects.add(new ObjectView(be, LevelRenderer.getLightColor(level, be.getBlockPos())));
        }
        var dispatcher = mc.getEntityRenderDispatcher();
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity || entity instanceof ItemEntity || entity instanceof Boat || entity instanceof AbstractMinecart)
                    || entity.isRemoved() || entity.isSpectator() || entity.isInvisibleTo(mc.player)
                    || entity.distanceToSqr(eye) > CameraTerrain.RADIUS * CameraTerrain.RADIUS) continue;
            entities.add(new EntityView(entity, entity.getPosition(partial).subtract(eye),
                    dispatcher.getPackedLightCoords(entity, partial)));
        }
    }

    // 枠よりわずかに手前にある画面の隅まで含む、ブロック中心からの距離。
    private static final float MONITOR_RADIUS = 0.88F;

    /** 撮影中は直近の完成画像だけを参照する。タイルや撮影方向が変わっても同じ画面には1回だけ問い合わせる。 */
    ResourceLocation monitorImage(CameraDisplays screen) {
        return screens.computeIfAbsent(screen, group -> {
            var control = group.controller(mc.level);
            if (control == null) return CameraFeeds.black();
            controllers.add(control.getBlockPos());
            return CameraFeeds.snapshot(control);
        });
    }

    ResourceLocation remoteSnapshot(BlockPos receiver, BlockPos target) {
        controllers.add(receiver);
        return CameraFeeds.remoteSnapshot(receiver, target);
    }

    private void renderObjects(Vec3 eye, Matrix4f rotation, float partial) {
        if (objects.isEmpty() && entities.isEmpty()) return;
        capturing = true;
        var buffers = buffers();
        boolean finished = false;
        try {
            var dispatcher = mc.getEntityRenderDispatcher();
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
                if (be instanceof CameraBlockEntity camera) {
                    CameraHeadRenderer.renderHead(camera, pose, buffers, light, OverlayTexture.NO_OVERLAY);
                } else if (be instanceof CameraMonitorBlockEntity screen) {
                    CameraMonitorRenderer.draw(screen, pose, buffers, eye, this);
                } else if (be instanceof SplitMonitorBlockEntity split) {
                    SplitMonitorRenderer.draw(split, pose, buffers, eye, this);
                } else {
                    mc.getBlockEntityRenderDispatcher().renderItem(be, pose, buffers, light, OverlayTexture.NO_OVERLAY);
                }
                pose.popPose();
            }
            if (!entities.isEmpty()) {
                // 本体が画角外でもビームやビットが映る。撮影面ごとの視錐台で各レンダラーに判定を任せる。
                var frustum = new Frustum(rotation, projection);
                frustum.prepare(eye.x, eye.y, eye.z);
                for (var view : entities) {
                    if (!dispatcher.shouldRender(view.entity, frustum, eye.x, eye.y, eye.z)) continue;
                    Vec3 p = view.position;
                    dispatcher.render(view.entity, p.x, p.y, p.z, view.entity.getYRot(), partial, pose, buffers, view.light);
                }
            }
            buffers.endBatch();
            finished = true;
        } finally {
            capturing = false;
            if (!finished) discardVertices();
        }
    }

    @Override
    public void close() {
        target.destroyBuffers();
        if (atlas != null) atlas.close();
        for (var face : faces) if (face != null) face.close();
    }
}
