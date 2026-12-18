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
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BedBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Matrix4f;

/** プレイヤーの視錐台から外れた場所も映すため、撮影位置の周りだけ専用の地形バッファを組む。 */
final class CameraTerrain implements AutoCloseable {
    static final int RADIUS = 20;
    private static final Direction[] SIDES = Direction.values();
    private static final long REFRESH_MS = 750, BUILD_GAP_MS = 150;
    private static long lastGlobalBuild;
    private final List<BlockEntity> objects = new ArrayList<>();
    private VertexBuffer opaque, transparent;
    private long built;
    long lastUse;
    int referencedFrame;

    List<BlockEntity> objects() { return objects; }

    void update(ClientLevel level, BlockPos origin, long now) {
        lastUse = now;
        // 撮影周期がそろうと同じカメラが毎回後回しになる。2周期待ったら次の撮影で必ず更新する。
        long age = now - built;
        if (built != 0 && (age < REFRESH_MS || age < 2 * REFRESH_MS && now - lastGlobalBuild < BUILD_GAP_MS)) return;
        close();
        {
            var a = new BufferBuilder(512 * 1024);
            var b = new BufferBuilder(128 * 1024);
            a.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            ModelBlockRenderer.enableCaching();
            try {
                build(level, origin, a, b);
            } finally {
                ModelBlockRenderer.clearCache();
            }
            opaque = upload(a, false);
            transparent = upload(b, true);
            built = lastGlobalBuild = now;
        }
    }

    private void build(ClientLevel level, BlockPos origin, BufferBuilder solid, BufferBuilder glass) {
        var blocks = Minecraft.getInstance().getBlockRenderer();
        var random = RandomSource.create();
        var pose = new PoseStack();
        var fluid = new FluidVertices(glass);
        forEachVisible(level, origin, (pos, state) -> {
            if (!state.getFluidState().isEmpty()) {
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
                    blocks.renderBatched(state, pos, level, pose, type == RenderType.translucent() ? glass : solid,
                            true, random, data, type);
                    pose.popPose();
                }
                // 台座とモニターの枠は地形に残し、レンズと画面だけ撮影のたびに描く。
                if (state.getBlock() instanceof CameraBlock camera && !camera.panoramic()
                        && level.getBlockEntity(pos) instanceof CameraBlockEntity head) objects.add(head);
                if (state.getBlock() instanceof CameraMonitorBlock
                        && level.getBlockEntity(pos) instanceof CameraMonitorBlockEntity monitor) objects.add(monitor);
                if (state.getBlock() instanceof SplitMonitorBlock
                        && level.getBlockEntity(pos) instanceof SplitMonitorBlockEntity split) objects.add(split);
            } else if (state.hasBlockEntity()) {
                // 静止モデルを持たない家具。
                BlockEntity be = level.getBlockEntity(pos);
                if (be instanceof ChestBlockEntity || be instanceof BedBlockEntity || be instanceof ShulkerBoxBlockEntity) objects.add(be);
            }
        });
    }

    /** betweenClosed と同じ順で球内だけを走査し、X方向の連続区間ごとにセクションを引く。 */
    private static void forEachVisible(ClientLevel level, BlockPos origin, BiConsumer<BlockPos, BlockState> render) {
        var pos = new BlockPos.MutableBlockPos();
        var neighbor = new BlockPos.MutableBlockPos();
        var chunks = level.getChunkSource();
        int ox = origin.getX(), oy = origin.getY(), oz = origin.getZ();
        int minY = Math.max(oy - RADIUS, level.getMinBuildHeight());
        int maxY = Math.min(oy + RADIUS, level.getMaxBuildHeight() - 1);
        for (int z = oz - RADIUS; z <= oz + RADIUS; z++) {
            int radiusSq = RADIUS * RADIUS - (z - oz) * (z - oz);
            for (int y = minY; y <= maxY; y++) {
                int widthSq = radiusSq - (y - oy) * (y - oy);
                if (widthSq < 0) continue;
                int dx = (int) Math.sqrt(widthSq);
                int sectionIndex = level.getSectionIndex(y);
                for (int start = ox - dx; start <= ox + dx; start = (start | 15) + 1) {
                    var chunk = chunks.getChunkNow(start >> 4, z >> 4);
                    if (chunk == null) continue;
                    var section = chunk.getSection(sectionIndex);
                    // デバッグワールドでは空のセクションにも仮想のブロックがある。
                    if (!level.isDebug() && section.hasOnlyAir()) continue;
                    int end = Math.min(start | 15, ox + dx);
                    for (int x = start; x <= end; x++) {
                        if (x == ox && y == oy && z == oz) continue;
                        pos.set(x, y, z);
                        BlockState state = level.isDebug() ? chunk.getBlockState(pos)
                                : section.getBlockState(x & 15, y & 15, z & 15);
                        if (state.isAir() || state.isSolidRender(level, pos) && enclosed(level, section, pos, neighbor)) continue;
                        render.accept(pos, state);
                    }
                }
            }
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

    private static VertexBuffer upload(BufferBuilder builder, boolean translucent) {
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

    void draw(Matrix4f view, Matrix4f projection, boolean translucent) {
        VertexBuffer buffer = translucent ? transparent : opaque;
        if (buffer == null) return;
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
            buffer.bind();
            buffer.drawWithShader(view, projection, shader);
        } finally {
            VertexBuffer.unbind();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            type.clearRenderState();
        }
    }

    @Override
    public void close() {
        if (opaque != null) opaque.close();
        if (transparent != null) transparent.close();
        opaque = transparent = null;
        built = 0;
        objects.clear();
    }
}
