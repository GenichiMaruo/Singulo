package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import io.github.genichimaruo.singulo.camera.CameraBlock;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraMonitorBlock;
import io.github.genichimaruo.singulo.camera.CameraMonitorBlockEntity;
import io.github.genichimaruo.singulo.camera.SplitMonitorBlock;
import io.github.genichimaruo.singulo.camera.SplitMonitorBlockEntity;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BedBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;

/**
 * プレイヤーの視錐台から外れた場所も映すため、撮影位置の周りだけ専用の地形バッファを組む。
 * 球をチャンクのセクションで区切り、変化のあった区画だけを、描画を止めないように何コマかに分けて組み直す。
 */
final class CameraTerrain implements AutoCloseable {
    static final int RADIUS = 20;
    private static final Direction[] SIDES = Direction.values();
    /** 状態が変わり続ける機械の区画を組み直す間隔と、通知されない変化に備えて組み直す間隔。 */
    static final long REFRESH_MS = 750, SAFETY_MS = 30_000;
    private final ClientLevel level;
    private final BlockPos origin;
    /** 奥から手前の順。半透明の面をこの順に重ねる。 */
    private final List<Piece> pieces = new ArrayList<>();
    private final Long2ObjectOpenHashMap<Piece> sections = new Long2ObjectOpenHashMap<>();
    private final List<BlockEntity> objects = new ArrayList<>();
    private final FrustumIntersection frustum = new FrustumIntersection();
    private final Matrix4f clip = new Matrix4f();
    private Build active;
    private int missing;
    long lastUse, served;
    int referencedFrame;

    /** 球と1つのセクションが重なる部分。 */
    private final class Piece {
        final int x0, y0, z0, x1, y1, z1;
        final double distance;
        List<BlockEntity> objects = List.of();
        VertexBuffer opaque, transparent;
        boolean ready, dirty = true;
        long built;

        Piece(int sx, int sy, int sz) {
            x0 = Math.max(sx << 4, origin.getX() - RADIUS);
            y0 = Math.max(sy << 4, origin.getY() - RADIUS);
            z0 = Math.max(sz << 4, origin.getZ() - RADIUS);
            x1 = Math.min(sx << 4 | 15, origin.getX() + RADIUS);
            y1 = Math.min(sy << 4 | 15, origin.getY() + RADIUS);
            z1 = Math.min(sz << 4 | 15, origin.getZ() + RADIUS);
            double dx = (x0 + x1) / 2.0 - origin.getX(), dy = (y0 + y1) / 2.0 - origin.getY(), dz = (z0 + z1) / 2.0 - origin.getZ();
            distance = dx * dx + dy * dy + dz * dz;
        }

        /** 最も近い角でも球に届かない区画は作らない。 */
        boolean empty() {
            int dx = Math.max(0, Math.max(x0 - origin.getX(), origin.getX() - x1));
            int dy = Math.max(0, Math.max(y0 - origin.getY(), origin.getY() - y1));
            int dz = Math.max(0, Math.max(z0 - origin.getZ(), origin.getZ() - z1));
            return dx * dx + dy * dy + dz * dz > RADIUS * RADIUS;
        }

        /** 隣の区画へ少しはみ出すモデルと液体の分だけ広げて判定する。 */
        boolean visible() {
            return frustum.testAab(x0 - origin.getX() - 1.5F, y0 - origin.getY() - 1.5F, z0 - origin.getZ() - 1.5F,
                    x1 - origin.getX() + 1.5F, y1 - origin.getY() + 1.5F, z1 - origin.getZ() + 1.5F);
        }

        void close() {
            if (opaque != null) opaque.close();
            if (transparent != null) transparent.close();
            opaque = transparent = null;
        }
    }

    CameraTerrain(ClientLevel level, BlockPos origin) {
        this.level = level;
        this.origin = origin.immutable();
        int bottom = Math.max(origin.getY() - RADIUS, level.getMinBuildHeight()) >> 4;
        int top = Math.min(origin.getY() + RADIUS, level.getMaxBuildHeight() - 1) >> 4;
        for (int sx = (origin.getX() - RADIUS) >> 4; sx <= (origin.getX() + RADIUS) >> 4; sx++) {
            for (int sz = (origin.getZ() - RADIUS) >> 4; sz <= (origin.getZ() + RADIUS) >> 4; sz++) {
                for (int sy = bottom; sy <= top; sy++) {
                    var piece = new Piece(sx, sy, sz);
                    if (piece.empty()) continue;
                    pieces.add(piece);
                    sections.put(SectionPos.asLong(sx, sy, sz), piece);
                }
            }
        }
        pieces.sort(Comparator.comparingDouble((Piece piece) -> piece.distance).reversed());
        missing = pieces.size();
    }

    List<BlockEntity> objects() { return objects; }

    /** すべての区画を一度は組み終えたか。それまでは穴の開いた景色を映さない。 */
    boolean ready() { return missing == 0; }

    void invalidate(int sx, int sy, int sz) {
        Piece piece = sections.get(SectionPos.asLong(sx, sy, sz));
        if (piece != null) piece.dirty = true;
    }

    /** 高さを問わず、読み込まれた・外れたチャンクに触れる区画を組み直す。 */
    void invalidateColumn(int cx, int cz) {
        for (Piece piece : pieces) {
            if (Math.abs((piece.x0 >> 4) - cx) <= 1 && Math.abs((piece.z0 >> 4) - cz) <= 1) piece.dirty = true;
        }
    }

    boolean pending(long now) { return active != null || next(now) != null; }

    /** 初回は手前から。その後は変化した区画を、待たせている順に選ぶ。 */
    @Nullable
    private Piece next(long now) {
        Piece best = null;
        if (missing > 0) {
            for (int i = pieces.size() - 1; i >= 0; i--) if (!pieces.get(i).ready) return pieces.get(i);
        }
        for (Piece piece : pieces) {
            if (now - piece.built < (piece.dirty ? REFRESH_MS : SAFETY_MS)) continue;
            if (best == null || piece.dirty && !best.dirty || piece.dirty == best.dirty && piece.built < best.built) best = piece;
        }
        return best;
    }

    /** 期限まで組み立てを進める。1列（最大16×16）が最小の単位で、呼べば少なくとも1列は進む。 */
    void update(long now, long deadline) {
        // 同じ更新中は隣の列でも明るさを使い回す。次のフレームへは持ち越さない。
        ModelBlockRenderer.enableCaching();
        try {
            do {
                if (active == null) {
                    Piece piece = next(now);
                    if (piece == null) return;
                    active = new Build(piece);
                }
                if (active.step()) {
                    Build done = active;
                    active = null;
                    try (done) {
                        done.finish(now);
                    }
                }
            } while (System.nanoTime() < deadline);
        } finally {
            ModelBlockRenderer.clearCache();
        }
    }

    /**
     * 頂点の置き場所。1.20.1 の BufferBuilder が確保したネイティブメモリは解放できないので、捨てずに使い回す。
     * 数は同時に組んでいるカメラの数までしか増えない。
     */
    private static final class Memory {
        final BufferBuilder solid = new BufferBuilder(16 * 1024), glass = new BufferBuilder(4 * 1024);

        /** 途中でやめた頂点を捨て、次の区画が書き始められる状態に戻す。 */
        void recycle() {
            for (BufferBuilder builder : List.of(solid, glass)) {
                if (!builder.building()) continue;
                var left = builder.endOrDiscardIfEmpty();
                if (left != null) left.release();
            }
            SPARE.push(this);
        }
    }

    private static final ArrayDeque<Memory> SPARE = new ArrayDeque<>();

    /** 1区画の組み立て。途中の頂点はコマをまたいで持ち越し、完成するまで前の地形を映す。 */
    private final class Build implements AutoCloseable {
        private final Piece piece;
        private final Memory memory = SPARE.isEmpty() ? new Memory() : SPARE.pop();
        private final Layer solid = new Layer(memory.solid, false), glass = new Layer(memory.glass, true);
        private FluidVertices fluid;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        private final BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
        private final RandomSource random = RandomSource.create();
        private final PoseStack pose = new PoseStack();
        private final List<BlockEntity> found = new ArrayList<>();
        private int z;

        Build(Piece piece) {
            this.piece = piece;
            z = piece.z0;
            // 組んでいる間の変化は、次の組み直しで拾う。
            piece.dirty = false;
        }

        boolean step() {
            row(z);
            return ++z > piece.z1;
        }

        /** 球内だけを走査する。 */
        private void row(int z) {
            var chunk = level.getChunkSource().getChunkNow(piece.x0 >> 4, z >> 4);
            if (chunk == null) return;
            var section = chunk.getSection(level.getSectionIndex(piece.y0));
            // デバッグワールドでは空のセクションにも仮想のブロックがある。
            if (!level.isDebug() && section.hasOnlyAir()) return;
            int ox = origin.getX(), oy = origin.getY(), oz = origin.getZ();
            int radiusSq = RADIUS * RADIUS - (z - oz) * (z - oz);
            for (int y = piece.y0; y <= piece.y1; y++) {
                int widthSq = radiusSq - (y - oy) * (y - oy);
                if (widthSq < 0) continue;
                int dx = (int) Math.sqrt(widthSq);
                int end = Math.min(piece.x1, ox + dx);
                for (int x = Math.max(piece.x0, ox - dx); x <= end; x++) {
                    if (x == ox && y == oy && z == oz) continue;
                    pos.set(x, y, z);
                    BlockState state = level.isDebug() ? chunk.getBlockState(pos)
                            : section.getBlockState(x & 15, y & 15, z & 15);
                    if (state.isAir() || state.isSolidRender(level, pos) && enclosed(level, section, pos, neighbor)) continue;
                    block(pos, state);
                }
            }
        }

        private void block(BlockPos pos, BlockState state) {
            var blocks = Minecraft.getInstance().getBlockRenderer();
            if (!state.getFluidState().isEmpty()) {
                if (fluid == null) fluid = new FluidVertices(glass.vertices());
                fluid.offset(pos, origin);
                blocks.renderLiquid(pos, level, fluid, state, state.getFluidState());
            }
            if (state.getRenderShape() == RenderShape.MODEL) {
                var model = blocks.getBlockModel(state);
                var data = model.getModelData(level, pos, state, level.getBlockEntity(pos) == null ? ModelData.EMPTY : level.getBlockEntity(pos).getModelData());
                random.setSeed(state.getSeed(pos));
                for (RenderType type : model.getRenderTypes(state, random, data)) {
                    pose.pushPose();
                    pose.translate(pos.getX() - origin.getX() - 0.5, pos.getY() - origin.getY() - 0.5, pos.getZ() - origin.getZ() - 0.5);
                    var layer = type == RenderType.translucent() ? glass : solid;
                    blocks.renderBatched(state, pos, level, pose, layer.vertices(), true, random, data, type);
                    pose.popPose();
                }
                // 台座とモニターの枠は地形に残し、レンズと画面だけ撮影のたびに描く。
                if (state.getBlock() instanceof CameraBlock camera && !camera.panoramic()
                        && level.getBlockEntity(pos) instanceof CameraBlockEntity head) found.add(head);
                if (state.getBlock() instanceof CameraMonitorBlock
                        && level.getBlockEntity(pos) instanceof CameraMonitorBlockEntity monitor) found.add(monitor);
                if (state.getBlock() instanceof SplitMonitorBlock
                        && level.getBlockEntity(pos) instanceof SplitMonitorBlockEntity split) found.add(split);
            } else if (state.hasBlockEntity()) {
                // 静止モデルを持たない家具。
                BlockEntity be = level.getBlockEntity(pos);
                if (be instanceof ChestBlockEntity || be instanceof BedBlockEntity || be instanceof ShulkerBoxBlockEntity) found.add(be);
            }
        }

        void finish(long now) {
            VertexBuffer a = solid.upload(), b;
            try {
                b = glass.upload();
            } catch (RuntimeException ex) {
                if (a != null) a.close();
                throw ex;
            }
            piece.close();
            piece.opaque = a;
            piece.transparent = b;
            piece.built = now;
            if (!piece.objects.isEmpty() || !found.isEmpty()) {
                piece.objects = List.copyOf(found);
                objects.clear();
                for (Piece each : pieces) objects.addAll(each.objects);
            }
            if (!piece.ready) {
                piece.ready = true;
                missing--;
            }
        }

        @Override
        public void close() {
            memory.recycle();
        }
    }

    private static boolean enclosed(ClientLevel level, LevelChunkSection section, BlockPos pos, BlockPos.MutableBlockPos neighbor) {
        for (Direction side : SIDES) {
            neighbor.setWithOffset(pos, side);
            int x = (pos.getX() & 15) + side.getStepX();
            int y = (pos.getY() & 15) + side.getStepY();
            int z = (pos.getZ() & 15) + side.getStepZ();
            // セクションをまたぐときだけワールドから取り直す。
            BlockState state = level.isDebug() || ((x | y | z) & ~15) != 0
                    ? level.getBlockState(neighbor) : section.getBlockState(x, y, z);
            if (!state.isSolidRender(level, neighbor)) return false;
        }
        return true;
    }

    /** 液体の頂点だけはセクション内座標で渡される。 */
    private static final class FluidVertices implements VertexConsumer {
        private float dx, dy, dz;
        private final VertexConsumer parent;
        FluidVertices(VertexConsumer parent) { this.parent = parent; }

        void offset(BlockPos pos, BlockPos origin) {
            dx = (pos.getX() & ~15) - origin.getX() - 0.5F;
            dy = (pos.getY() & ~15) - origin.getY() - 0.5F;
            dz = (pos.getZ() & ~15) - origin.getZ() - 0.5F;
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            parent.vertex(x + dx, y + dy, z + dz);
            return this;
        }

        @Override public VertexConsumer color(int r, int g, int b, int a) { parent.color(r, g, b, a); return this; }
        @Override public VertexConsumer uv(float u, float v) { parent.uv(u, v); return this; }
        @Override public VertexConsumer overlayCoords(int u, int v) { parent.overlayCoords(u, v); return this; }
        @Override public VertexConsumer uv2(int u, int v) { parent.uv2(u, v); return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { parent.normal(x, y, z); return this; }
        @Override public void endVertex() { parent.endVertex(); }
        @Override public void defaultColor(int r, int g, int b, int a) { parent.defaultColor(r, g, b, a); }
        @Override public void unsetDefaultColor() { parent.unsetDefaultColor(); }
    }

    /** 実際に頂点を書く区画でだけ組み立てを始める。半透明の面のない区画では通常の面だけでよい。 */
    private static final class Layer {
        private final BufferBuilder builder;
        private final boolean translucent;

        Layer(BufferBuilder builder, boolean translucent) {
            this.builder = builder;
            this.translucent = translucent;
        }

        BufferBuilder vertices() {
            if (!builder.building()) builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            return builder;
        }

        @Nullable
        VertexBuffer upload() {
            if (!builder.building()) return null;
            if (translucent) builder.setQuadSorting(VertexSorting.DISTANCE_TO_ORIGIN);
            var mesh = builder.endOrDiscardIfEmpty();
            if (mesh == null) return null;
            var buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            buffer.bind();
            try {
                buffer.upload(mesh);
                return buffer;
            } catch (RuntimeException ex) {
                buffer.close();
                throw ex;
            } finally {
                VertexBuffer.unbind();
            }
        }
    }

    void draw(Matrix4f view, Matrix4f projection, boolean translucent) {
        // translucent() の描画先切り替えを避け、常にカメラの深度バッファを使う。
        RenderType type = RenderType.cutout();
        type.setupRenderState();
        try {
            if (translucent) {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.depthMask(false);
            }
            var shader = translucent ? GameRenderer.getRendertypeTranslucentShader() : RenderSystem.getShader();
            if (shader == null) return;
            if (shader.CHUNK_OFFSET != null) shader.CHUNK_OFFSET.set(0F, 0F, 0F);
            frustum.set(projection.mul(view, clip));
            for (Piece piece : pieces) {
                VertexBuffer buffer = translucent ? piece.transparent : piece.opaque;
                if (buffer == null || !piece.visible()) continue;
                buffer.bind();
                buffer.drawWithShader(view, projection, shader);
            }
        } finally {
            VertexBuffer.unbind();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            type.clearRenderState();
        }
    }

    @Override
    public void close() {
        if (active != null) active.close();
        active = null;
        pieces.forEach(Piece::close);
        pieces.clear();
        sections.clear();
        objects.clear();
    }
}
