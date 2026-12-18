package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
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
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureAtlas;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.textures.FilterMode;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BedBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.neoforged.neoforge.client.model.pipeline.VertexConsumerWrapper;
import org.joml.Matrix4f;

/** プレイヤーの視錐台から外れた場所も映すため、撮影位置の周りだけ専用の地形バッファを組む。 */
final class CameraTerrain implements AutoCloseable {
    static final int RADIUS = 20;
    private static final Direction[] SIDES = Direction.values();
    private static final long REFRESH_MS = 750, BUILD_GAP_MS = 150;
    private static long lastGlobalBuild;
    private final List<BlockEntity> objects = new ArrayList<>();
    private CameraTerrainMesh opaque, transparent;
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
        try (var solid = new ByteBufferBuilder(512 * 1024); var glass = new ByteBufferBuilder(128 * 1024)) {
            var a = new BufferBuilder(solid, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            var b = new BufferBuilder(glass, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            build(level, origin, a, b);
            opaque = CameraTerrainMesh.upload(a, solid, false);
            transparent = CameraTerrainMesh.upload(b, glass, true);
            built = lastGlobalBuild = now;
        }
    }

    private void build(ClientLevel level, BlockPos origin, BufferBuilder solid, BufferBuilder glass) {
        var mc = Minecraft.getInstance();
        var models = mc.getModelManager().getBlockStateModelSet();
        var blocks = new ModelBlockRenderer(mc.options.ambientOcclusion().get(), true, mc.getBlockColors());
        var fluids = new FluidRenderer(mc.getModelManager().getFluidStateModelSet());
        var glassFluid = new FluidVertices(glass);
        var solidFluid = new FluidVertices(solid);
        FluidRenderer.Output fluidOutput = layer -> layer == ChunkSectionLayer.TRANSLUCENT ? glassFluid : solidFluid;
        BlockQuadOutput output = (x, y, z, quad, instance) ->
                (quad.materialInfo().layer() == ChunkSectionLayer.TRANSLUCENT ? glass : solid)
                        .putBlockBakedQuad(x, y, z, quad, instance);
        forEachVisible(level, origin, (pos, state) -> {
            if (!state.getFluidState().isEmpty()) {
                glassFluid.offset(pos, origin);
                solidFluid.offset(pos, origin);
                fluids.tesselate(level, pos, fluidOutput, state, state.getFluidState());
            }
            if (state.getRenderShape() == RenderShape.MODEL) {
                blocks.tesselateBlock(output, pos.getX() - origin.getX() - 0.5F,
                        pos.getY() - origin.getY() - 0.5F, pos.getZ() - origin.getZ() - 0.5F,
                        level, pos, state, models.get(state), state.getSeed(pos));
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
        int minY = Math.max(oy - RADIUS, level.getMinY());
        int maxY = Math.min(oy + RADIUS, level.getMaxY() + 1 - 1);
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
                        if (state.isAir() || state.isSolidRender() && enclosed(level, section, pos, neighbor)) continue;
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
            if (!state.isSolidRender()) return false;
        }
        return true;
    }

    /** 液体の頂点だけはセクション内座標で渡される。 */
    private static final class FluidVertices extends VertexConsumerWrapper {
        private float dx, dy, dz;
        FluidVertices(VertexConsumer parent) { super(parent); }

        void offset(BlockPos pos, BlockPos origin) {
            dx = (pos.getX() & ~15) - origin.getX() - 0.5F;
            dy = (pos.getY() & ~15) - origin.getY() - 0.5F;
            dz = (pos.getZ() & ~15) - origin.getZ() - 0.5F;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return super.addVertex(x + dx, y + dy, z + dz);
        }
    }

    void draw(RenderTarget target, Matrix4f view, Matrix4f projection, boolean translucent) {
        var mesh = translucent ? transparent : opaque;
        if (mesh == null) return;
        var mc = Minecraft.getInstance();
        var atlas = mc.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS);
        var transforms = RenderSystem.getDynamicUniforms().writeTransform(
                view, new Vector4f(1), new Vector3f(), new Matrix4f());
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var matrix = Std140Builder.onStack(stack, 64).putMat4f(projection).get();
            try (GpuBuffer proj = RenderSystem.getDevice().createBuffer(() -> "Singulo camera projection",
                         GpuBuffer.USAGE_UNIFORM, matrix);
                 var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                         () -> "Singulo camera terrain", target.getColorTextureView(), OptionalInt.empty(),
                         target.getDepthTextureView(), OptionalDouble.empty())) {
                pass.setPipeline(translucent ? RenderPipelines.TRANSLUCENT_BLOCK : RenderPipelines.CUTOUT_BLOCK);
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("Projection", proj);
                pass.setUniform("DynamicTransforms", transforms);
                pass.bindTexture("Sampler0", atlas.getTextureView(), atlas.getSampler());
                pass.bindTexture("Sampler2", mc.gameRenderer.levelLightmap(),
                        RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                mesh.draw(pass);
            }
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
