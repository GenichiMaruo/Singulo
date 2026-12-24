package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraControllerBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraPreviewPayload;
import io.github.genichimaruo.singulo.camera.CameraNetwork;
import io.github.genichimaruo.singulo.camera.SplitMonitorBlockEntity;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;

/** 表示中のカメラだけを次のフレームの冒頭で更新する。画面の描画中には撮影しない。 */
public final class CameraFeeds {
    static final int WIDTH = 320, HEIGHT = 180;
    static final float ASPECT = (float) WIDTH / HEIGHT;
    // RenderType がテクスチャ名を記憶するため、撤去や再訪のたびに新しい名前を増やさない。
    private static final int MAX_VIEWS = 12;
    private static final BitSet SLOTS = new BitSet();
    private static final Map<Key, Feed> FEEDS = new HashMap<>();
    // 同じ座標に置き直したカメラには、撤去前の地形や描画対象を引き継がない。
    private static final Map<CameraBlockEntity, CameraTerrain> TERRAIN = new IdentityHashMap<>();
    // 通常カメラと全天球の各解像度で描画先を共有する。
    private static final CameraCapture[] CAPTURES = new CameraCapture[2 + CameraControllerBlockEntity.MAX_QUALITY];
    private static final long[] LAST_CAPTURE = new long[CAPTURES.length];
    /** 地形の組み直しに1コマで使う時間。まだ何も映せない画面があるときだけ長くする。 */
    private static final long BUILD_NANOS = 1_000_000, FIRST_BUILD_NANOS = 3_000_000;
    /** 撮影に掛かった時間のこの倍だけ次の撮影を待つ。重い環境でも、撮影が描画時間の約1割を超えて続かない。 */
    private static final int CAPTURE_REST = 8;
    private static long captureAfter;
    private static ClientLevel world;
    private static Identifier black, locked;
    private static int frame;

    static int frame() { return frame; }

    private record Key(BlockPos camera, boolean panoramic, @Nullable BlockPos projection, boolean preview) {}
    private enum Use { DISPLAY, PREVIEW, RELAY }

    /** 映像を直接描き込める DynamicTexture。バニラの物は描画先の用途を持たず、描画パスを作ると例外になる。 */
    private static final class FeedTexture extends DynamicTexture {
        FeedTexture(java.util.function.Supplier<String> label, int width, int height) {
            super(label, width, height, false);
            textureView.close();
            texture.close();
            var device = RenderSystem.getDevice();
            texture = device.createTexture(label, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING
                    | GpuTexture.USAGE_RENDER_ATTACHMENT, TextureFormat.RGBA8, width, height, 1, 1);
            textureView = device.createTextureView(texture);
        }
    }

    private static final class Feed {
        final Key key;
        final CameraBlockEntity source;
        final int slot, quality;
        final DynamicTexture texture;
        final Identifier image;
        int yaw, pitch, roll, requested = frame - 1, direct = frame - 2;
        Set<BlockPos> monitors = Set.of();
        Direction face;
        CameraProjection map;
        long updated, retryAfter;
        boolean ready, angleChanged, cpuProjection;

        Feed(Key key, CameraBlockEntity source, int slot, int quality) {
            this.key = key;
            this.source = source;
            this.slot = slot;
            this.quality = quality;
            int size = CameraProjection.SIZE << quality;
            image = Singulo.id("dynamic/camera_" + slot);
            texture = new FeedTexture(image::toString, key.panoramic ? 2 * size : WIDTH,
                    key.panoramic ? size : HEIGHT);
            Minecraft.getInstance().getTextureManager().register(image, texture);
            SLOTS.set(slot);
        }

        boolean due(long now) {
            if (now < retryAfter) return false;
            if (angleChanged) {
                if (!key.panoramic || !cpuProjection && CameraAtlas.available()) return true;
                // CPU投影では画質を保ち、角度変更中の高解像度の対応表は通常の撮影頻度で作り直す。
                return now - updated >= (quality == 0 ? 125 : 250);
            }
            return now - updated >= (key.panoramic ? 250 : 125);
        }

        int captureIndex() { return key.panoramic ? 1 + quality : 0; }

        private CameraProjection projection() {
            if (map == null) map = new CameraProjection(face, yaw, pitch, roll, key.preview || key.projection == null,
                    CameraProjection.SIZE << quality);
            return map;
        }

        void capture(long now, float partial) {
            var terrain = TERRAIN.get(source);
            int index = captureIndex();
            int size = CameraProjection.SIZE << quality;
            if (CAPTURES[index] == null) CAPTURES[index] = new CameraCapture(key.panoramic, size);
            LAST_CAPTURE[index] = now;
            var capture = CAPTURES[index];
            monitors = capture.capture(source, terrain, yaw, pitch, key.panoramic ? projection() : null, texture, partial);
            // シェーダーがあってもテクスチャ上限やフレームバッファの状態でCPU投影になることがある。
            cpuProjection = key.panoramic && !capture.hasAtlasFrame();
            ready = true;
            if (!key.panoramic || quality != 0) return;
            // 制御盤の小窓と標準画質のパネルが同時に更新される場合、撮影は1回で足りる。
            for (Feed other : FEEDS.values()) {
                if (other.source != source || other.key.preview == key.preview || other.quality != quality
                        || other.face != face || other.requested != requested || !other.due(now)) continue;
                if (capture.projectAgain(other.projection(), other.texture)) {
                    other.monitors = monitors;
                    other.updated = now;
                    other.angleChanged = false;
                    other.cpuProjection = false;
                    other.ready = true;
                }
                break;
            }
        }
    }

    static Identifier black() {
        if (black == null) {
            var pixel = new NativeImage(1, 1, false);
            pixel.setPixel(0, 0, 0xFF000000);
            black = Singulo.id("dynamic/no_signal");
            Minecraft.getInstance().getTextureManager().register(black, new DynamicTexture(black::toString, pixel));
        }
        return black;
    }

    static Identifier locked() {
        if (locked == null) {
            var image = new NativeImage(32, 18, false);
            image.fillRect(0, 0, 32, 18, 0xFF000000);
            image.fillRect(14, 5, 4, 4, 0xFFD4C5AB);
            image.fillRect(15, 6, 2, 3, 0xFF000000);
            image.fillRect(13, 8, 6, 5, 0xFFD4C5AB);
            image.fillRect(15, 9, 2, 2, 0xFF000000);
            locked = Singulo.id("dynamic/screen_locked");
            Minecraft.getInstance().getTextureManager().register(locked, new DynamicTexture(locked::toString, image));
        }
        return locked;
    }

    @Nullable
    private static CameraBlockEntity camera(@Nullable BlockPos pos) {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && pos != null && level.isLoaded(pos)
                && level.getBlockEntity(pos) instanceof CameraBlockEntity be && !be.isRemoved() ? be : null;
    }

    static Identifier image(CameraControllerBlockEntity control) {
        return image(control, Use.DISPLAY);
    }

    /** 撮影中のモニターは前回の完成画像を読むだけ。撮影先のテクスチャは5面の描画終了後に更新される。 */
    static Identifier snapshot(CameraControllerBlockEntity control) {
        var draft = CameraControlScreen.projection(control);
        var source = source(control, draft);
        if (source == null || source.panoramic()) return black();
        if (!control.canView(Minecraft.getInstance().player)) return locked();
        return snapshot(source);
    }

    private static Identifier snapshot(CameraBlockEntity source) {
        if (!source.canView(Minecraft.getInstance().player)) return locked();
        Feed feed = FEEDS.get(new Key(source.getBlockPos(), source.panoramic(), null, false));
        return feed != null && feed.source == source && feed.ready ? feed.image : black();
    }

    static Identifier remote(BlockPos receiver, BlockPos target) {
        return remote(receiver, target, Use.DISPLAY);
    }

    static Identifier remoteSnapshot(BlockPos receiver, BlockPos target) {
        var source = camera(target);
        return source != null && CameraNetwork.inRange(source.getLevel(), receiver, source) ? snapshot(source) : black();
    }

    private static Identifier remote(BlockPos receiver, BlockPos target, Use use) {
        var source = camera(target);
        if (source == null || !CameraNetwork.inRange(source.getLevel(), receiver, source)) return black();
        var steering = CameraControlScreen.steering(source);
        return request(source, null, use, steering == null ? source.yaw() : steering.yaw(),
                steering == null ? source.pitch() : steering.pitch(), 0, 0);
    }

    @Nullable
    private static CameraBlockEntity source(CameraControllerBlockEntity control, @Nullable CameraPreviewPayload draft) {
        var source = camera(draft == null ? control.cameraPos() : draft.camera());
        return source != null && source.panoramic() == control.panoramic()
                && CameraNetwork.inRange(source.getLevel(), control.getBlockPos(), source) ? source : null;
    }

    private static Identifier image(CameraControllerBlockEntity control, Use use) {
        if (!control.canView(Minecraft.getInstance().player)) return locked();
        var draft = CameraControlScreen.projection(control);
        CameraBlockEntity source = source(control, draft);
        if (source == null) return black();
        if (source.panoramic()) {
            return request(source, control.getBlockPos(), use, draft == null ? control.yaw() : draft.yaw(),
                    draft == null ? control.pitch() : draft.pitch(), draft == null ? control.roll() : draft.roll(), control.quality());
        }
        var steering = CameraControlScreen.steering(source);
        return request(source, null, use, steering == null ? source.yaw() : steering.yaw(),
                steering == null ? source.pitch() : steering.pitch(), 0, 0);
    }

    public static void preview(GuiGraphicsExtractor g, BlockPos pos, int x, int y, int width, int height, int yaw, int pitch, int roll) {
        CameraBlockEntity source = camera(pos);
        // 監視カメラの小窓とモニターは同じ向きなら同じ撮影結果を使える。
        boolean share = source != null && !source.panoramic()
                && (CameraControlScreen.steering(source) != null || source.yaw() == yaw && source.pitch() == pitch)
                && FEEDS.containsKey(new Key(pos, false, null, false));
        Identifier id = source == null ? black() : request(source, null, share ? Use.DISPLAY : Use.PREVIEW, yaw, pitch, roll, 0);
        g.blit(id, x, y, x + width, y + height, 0F, 1F, 0F, 1F);
    }

    private static Identifier request(CameraBlockEntity camera, BlockPos control, Use use, int yaw, int pitch, int roll, int quality) {
        if (!camera.canView(Minecraft.getInstance().player)) return locked();
        boolean preview = use == Use.PREVIEW;
        Key key = new Key(camera.getBlockPos(), camera.panoramic(), control, preview);
        Feed feed = FEEDS.get(key);
        if (feed == null || feed.quality != quality || feed.source != camera) {
            // 制御盤のプレビュー用に枠を別に取る。
            int slot = feed == null ? SLOTS.nextClearBit(preview ? MAX_VIEWS : 0) : feed.slot;
            if (!preview && slot >= MAX_VIEWS) {
                // 直前まで表示した画面を追い出すと、上限付近で毎フレーム表示が入れ替わる。
                Feed oldest = null;
                for (Feed cached : FEEDS.values()) {
                    // 映り込みだけの映像より、プレイヤーが直接見ている画面を優先する。
                    if (!cached.key.preview && (frame - cached.requested > 1 || use == Use.DISPLAY && frame - cached.direct > 1)
                            && (oldest == null || cached.requested < oldest.requested)) oldest = cached;
                }
                if (oldest == null) return black();
                FEEDS.remove(oldest.key);
                slot = oldest.slot;
            }
            // 同じスロットの古いテクスチャは TextureManager.register が解放する。
            feed = new Feed(key, camera, slot, quality);
            FEEDS.put(key, feed);
        }
        if (feed.face != camera.facing() || feed.yaw != yaw || feed.pitch != pitch || feed.roll != roll) {
            feed.face = camera.facing();
            feed.yaw = yaw;
            feed.pitch = pitch;
            feed.roll = roll;
            feed.map = null;
            feed.angleChanged = true;
        }
        if (use != Use.RELAY) feed.direct = frame;
        if (feed.requested != frame) {
            // 直接の表示要求を起点に、直近の撮影で見えたモニターをたどる。
            // 先に訪問済みにするので、自分自身や互いの画面を映しても1フレームに1度で止まる。
            feed.requested = frame;
            for (BlockPos pos : feed.monitors) {
                if (world == null || !world.isLoaded(pos)) continue;
                var display = world.getBlockEntity(pos);
                if (display instanceof CameraControllerBlockEntity controller && !controller.panoramic()) {
                    image(controller, Use.RELAY);
                } else if (display instanceof SplitMonitorBlockEntity split && split.canView(Minecraft.getInstance().player)) {
                    for (int slot = 0; slot < split.grid() * split.grid(); slot++) {
                        BlockPos target = split.source(slot);
                        if (target != null) remote(pos, target, Use.RELAY);
                    }
                }
            }
        }
        return feed.ready ? feed.image : black();
    }

    /** ブロックか明るさが変わったセクション。隣の区画の面と陰影も変わるため、呼ぶ側が周りを含めて渡す。 */
    public static void sectionChanged(Level level, int sx, int sy, int sz) {
        if (level != world) return;
        for (CameraTerrain terrain : TERRAIN.values()) terrain.invalidate(sx, sy, sz);
    }

    public static void blockChanged(Level level, BlockPos pos) {
        if (level != world || TERRAIN.isEmpty()) return;
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        for (int sx = (x - 1) >> 4; sx <= (x + 1) >> 4; sx++) {
            for (int sy = (y - 1) >> 4; sy <= (y + 1) >> 4; sy++) {
                for (int sz = (z - 1) >> 4; sz <= (z + 1) >> 4; sz++) sectionChanged(level, sx, sy, sz);
            }
        }
    }

    /** 光が届いたチャンクなど、まとめて変わったセクションの範囲（端を含む）。 */
    public static void sectionsChanged(Level level, int x0, int y0, int z0, int x1, int y1, int z1) {
        if (level != world) return;
        for (CameraTerrain terrain : TERRAIN.values()) terrain.invalidate(x0, y0, z0, x1, y1, z1);
    }

    static void chunkChanged(ChunkEvent event) {
        if (event.getLevel() != world) return;
        var pos = event.getChunk().getPos();
        for (CameraTerrain terrain : TERRAIN.values()) terrain.invalidateColumn(pos.x(), pos.z());
    }

    /** リソースの読み直しでテクスチャの位置が変わると、組み終えた頂点は使えない。 */
    static void modelsChanged(ModelEvent.BakingCompleted event) {
        TERRAIN.values().forEach(CameraTerrain::close);
        TERRAIN.clear();
    }

    /** 表示中のカメラの地形を、何も映せないものから順に、決めた時間だけ組み進める。 */
    private static void buildTerrain(long now) {
        List<CameraTerrain> waiting = null;
        for (Feed feed : FEEDS.values()) {
            if (feed.requested != frame || now < feed.retryAfter || camera(feed.key.camera) != feed.source) continue;
            var terrain = TERRAIN.computeIfAbsent(feed.source, camera -> new CameraTerrain(world, camera.getBlockPos()));
            terrain.referencedFrame = frame;
            terrain.lastUse = now;
            if (!terrain.pending(now) || waiting != null && waiting.contains(terrain)) continue;
            if (waiting == null) waiting = new ArrayList<>();
            waiting.add(terrain);
        }
        if (waiting == null) return;
        waiting.sort(Comparator.comparing(CameraTerrain::ready).thenComparingLong(terrain -> terrain.served));
        long deadline = System.nanoTime() + (waiting.getFirst().ready() ? BUILD_NANOS : FIRST_BUILD_NANOS);
        for (CameraTerrain terrain : waiting) {
            terrain.served = frame;
            try {
                terrain.update(now, deadline);
            } catch (RuntimeException ex) {
                fail(terrain, ex);
            }
            if (System.nanoTime() >= deadline) return;
        }
    }

    /** 失敗した描画の書きかけの頂点を別のカメラで使わない。操作中も再試行の間隔を守る。 */
    private static void fail(CameraTerrain terrain, RuntimeException ex) {
        for (var it = TERRAIN.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            if (entry.getValue() != terrain) continue;
            CameraBlockEntity source = entry.getKey();   // 消したあとの entry は読めない（IdentityHashMap）
            it.remove();
            terrain.close();
            for (Feed feed : FEEDS.values()) {
                if (feed.source != source) continue;
                feed.monitors = Set.of();
                feed.ready = false;
                feed.retryAfter = Util.getMillis() + 5000;
            }
            Singulo.LOGGER.warn("Could not capture camera at {}", source.getBlockPos(), ex);
            return;
        }
    }

    private static void releaseCapture(int index) {
        CameraCapture capture = CAPTURES[index];
        if (capture == null) return;
        CAPTURES[index] = null;
        // destroyBuffers は読み書き両方の描画先を 0 にする。本画面の描画先を復元する。
        capture.close();
    }

    static void beforeFrame(RenderFrameEvent.Pre event) {
        ArtificialSkyPanelRenderer.resetView();
        Minecraft mc = Minecraft.getInstance();
        long now = Util.getMillis();
        boolean changed = world != mc.level;
        if (changed) {
            CameraDisplays.clear();
            world = mc.level;
        }
        FEEDS.values().removeIf(feed -> {
            // 視線を戻した瞬間から前回の映像を使えるようにする。見えていない間は撮影しない。
            if (!changed && feed.source.canView(mc.player) && (!feed.key.preview || feed.requested == frame)) {
                if (frame - feed.requested > 4) feed.map = null;
                var terrain = TERRAIN.get(feed.source);
                if (terrain != null) terrain.referencedFrame = frame;
                return false;
            }
            mc.getTextureManager().release(feed.image);
            SLOTS.clear(feed.slot);
            return true;
        });
        // 同じ撮影元の表示枠がすべてなくなったら、2.5秒の待機をせずに地形のGPUメモリを返す。
        TERRAIN.values().removeIf(terrain -> {
            if (terrain.referencedFrame == frame && now - terrain.lastUse <= 2500) return false;
            terrain.close();
            return true;
        });
        // 画質を下げた後に、使わなくなった高解像度の撮影バッファだけが残らないようにする。
        for (int i = 0; i < CAPTURES.length; i++) {
            if (CAPTURES[i] == null || !changed && !FEEDS.isEmpty() && now - LAST_CAPTURE[i] <= 2500) continue;
            releaseCapture(i);
        }
        boolean paused = world == null || mc.player == null || mc.getOverlay() != null;
        if (!paused) buildTerrain(now);
        // 連結枚数に関係なく1フレームにつき最大1台。古い映像から順番に更新する。
        Feed next = null;
        for (Feed feed : FEEDS.values()) {
            if (feed.requested != frame || !feed.due(now) || !feed.angleChanged && System.nanoTime() < captureAfter) continue;
            var terrain = TERRAIN.get(feed.source);
            if (terrain == null || !terrain.ready()) continue;
            if (next == null || feed.updated < next.updated) next = feed;
        }
        frame++;
        if (next == null || paused) return;
        CameraBlockEntity source = camera(next.key.camera);
        if (source != next.source || source.facing() != next.face) return;
        next.updated = now;
        next.angleChanged = false;
        long begin = System.nanoTime();
        try {
            next.capture(now, event.getPartialTick().getGameTimeDeltaPartialTick(false));
        } catch (RuntimeException ex) {
            releaseCapture(next.captureIndex());
            fail(TERRAIN.get(next.source), ex);
        }
        long end = System.nanoTime();
        captureAfter = end + CAPTURE_REST * (end - begin);
    }
}
