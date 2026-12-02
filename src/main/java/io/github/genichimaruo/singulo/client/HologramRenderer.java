package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;

/**
 * ホロ投影機の投影（クライアントだけ）。足りない位置には半分の大きさの見本ブロックと水色の枠、
 * 違うブロックがある位置と空けるべき位置には赤い枠を描く。離れるか、コントローラが壊れると消える。
 * <p>
 * 全部そろうと、コラプサー内張りを置ける設備（縮退圧縮炉・C空洞・極低温冷却塔）では、内張りの案内に切り替わる:
 * 内張りに替えられる外装板は脈打つ金色の枠、内張り済みの位置はうすい金色の枠で示し、枚数と加工の速さを画面の下に出す。
 * 内張りを置けない設備は、これまでどおり消える。
 */
public final class HologramRenderer {
    private static final MultiBufferSource.BufferSource BUFFERS = projectionBuffers();

    private static MultiBufferSource.BufferSource projectionBuffers() {
        var layers = new LinkedHashMap<RenderType, ByteBufferBuilder>();
        for (var type : List.of(Sheets.cutoutBlockSheet(), Sheets.translucentItemSheet(),
                Sheets.translucentCullBlockSheet(), RenderType.lines())) {
            layers.put(type, new ByteBufferBuilder(1 << 13));
        }
        return MultiBufferSource.immediateWithBuffers(layers, new ByteBufferBuilder(1 << 13));
    }

    private static final AABB BLOCKED_OUTLINE = new AABB(0.02, 0.02, 0.02, 0.98, 0.98, 0.98);
    private static final AABB MISSING_OUTLINE = new AABB(0.05, 0.05, 0.05, 0.95, 0.95, 0.95);
    private static final AABB PANEL_OUTLINE = new AABB(-0.09, -0.09, -0.09, 1.09, 1.09, 1.09);
    @Nullable
    private static BlockPos controller;
    @Nullable
    private static Blueprints.Kind kind;
    @Nullable
    private static Level world;
    private static final Long2ObjectLinkedOpenHashMap<ProjectedChunk> chunks = new Long2ObjectLinkedOpenHashMap<>();
    /** 替えられる外装板の位置（搬入出ポートに。内張りを受け付ける設備なら内張りにも）。形の決まっていない設備なら空。 */
    private static Set<BlockPos> panelSet = Set.of();
    /** 内張りを受け付ける設備か（金色で示す。そうでなければ搬入出ポートの位置として水色で示す）。 */
    private static boolean liningKind;
    private static long lastMessage;

    private HologramRenderer() {}

    /** 投影を切り替える。同じコントローラなら消し、resize なら大きさを変えて出し直す。 */
    public static void toggle(BlockPos pos, Blueprints.Kind k, Direction back, int size, boolean resize) {
        Level level = Minecraft.getInstance().level;
        if (level == world && pos.equals(controller) && !resize) {
            clear();
            return;
        }
        clear();
        if (level == null) return;
        world = level;
        controller = pos.immutable();
        kind = k;
        var spec = io.github.genichimaruo.singulo.multiblock.Shapes.spec(k, size);
        panelSet = spec == null ? Set.of() : new HashSet<>(spec.panelSlots(controller, back));
        liningKind = spec != null && spec.acceptsLining();
        Blueprints.layout(k, pos, back, size).forEach((cell, want) -> {
            long key = ChunkPos.asLong(cell.getX() >> 4, cell.getZ() >> 4);
            ProjectedChunk chunk = chunks.get(key);
            if (chunk == null) {
                chunk = new ProjectedChunk(cell);
                chunks.put(key, chunk);
            }
            chunk.add(cell, want);
        });
    }

    public static void clear() {
        controller = null;
        kind = null;
        world = null;
        chunks.clear();
        panelSet = Set.of();
    }

    /** Section writes include local prediction, its correction and server block updates. */
    public static void blockChanged(Level level, BlockPos pos) {
        if (level != world) return;
        ProjectedChunk chunk = chunks.get(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
        if (chunk != null && !chunk.refreshAll && chunk.cells.containsKey(pos)) chunk.changed.add(pos.immutable());
    }

    /** The client also replaces section palettes in-place when a whole chunk is resent. */
    static void chunkLoaded(ChunkEvent.Load event) {
        if (event.getLevel() != world) return;
        ProjectedChunk chunk = chunks.get(event.getChunk().getPos().toLong());
        if (chunk != null) chunk.refreshAll = true;
    }

    private record Ghost(BlockState want, boolean blocked) {}

    private static final class ProjectedChunk {
        final ChunkPos pos;
        final Map<BlockPos, BlockState> cells = new LinkedHashMap<>();
        final Set<BlockPos> changed = new HashSet<>();
        final Map<BlockPos, Ghost> ghosts = new LinkedHashMap<>();
        final Set<BlockPos> open = new LinkedHashSet<>(), lined = new LinkedHashSet<>();
        AABB bounds;
        @Nullable LevelChunk loaded;
        boolean refreshAll = true;
        boolean visible;

        ProjectedChunk(BlockPos cell) {
            pos = new ChunkPos(cell);
            bounds = new AABB(cell);
        }

        void add(BlockPos cell, BlockState want) {
            cells.put(cell, want);
            // Allow for the outlines outside the block and half-scale models extending past a block face.
            bounds = bounds.minmax(new AABB(cell).inflate(1));
        }

        void refresh(Level level) {
            LevelChunk current = level.getChunkSource().getChunk(pos.x, pos.z, false);
            if (refreshAll || current != loaded) {
                loaded = current;
                for (var entry : cells.entrySet()) check(level, entry.getKey(), entry.getValue());
                refreshAll = false;
            } else if (!changed.isEmpty()) {
                for (BlockPos cell : changed) check(level, cell, cells.get(cell));
            }
            changed.clear();
        }

        private void check(Level level, BlockPos cell, BlockState want) {
            BlockState have = level.getBlockState(cell);
            boolean panel = panelSet.contains(cell);
            if (Blueprints.matches(want, have, panel, liningKind)) {
                ghosts.remove(cell);
            } else {
                ghosts.put(cell, new Ghost(want, want.isAir() || !have.isAir()));
            }
            if (panel) {
                open.remove(cell);
                lined.remove(cell);
                if (have.is(SinguloBlocks.COLLAPSAR_LINING.get())) lined.add(cell);
                else if (!have.is(SinguloBlocks.MULTIBLOCK_PORT.get())) open.add(cell);
            }
        }
    }

    static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || controller == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null || level != world || mc.player == null || mc.player.distanceToSqr(Vec3.atCenterOf(controller)) > 96 * 96
                || kind == null || !level.getBlockState(controller).is(Blueprints.controllerBlock(kind))) {
            clear();
            return;
        }
        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        boolean complete = true, anyVisible = false;
        int open = 0, lined = 0;
        for (ProjectedChunk chunk : chunks.values()) {
            chunk.refresh(level);
            complete &= chunk.loaded != null && chunk.ghosts.isEmpty();
            chunk.visible = event.getFrustum().isVisible(chunk.bounds);
            anyVisible |= chunk.visible;
            open += chunk.open.size();
            lined += chunk.lined.size();
        }
        if (complete && panelSet.isEmpty()) {
            mc.player.displayClientMessage(Component.translatable("holo.singulo.complete"), true);
            clear();
            return;
        }
        if (complete) showLiningCounts(level.getGameTime(), open, lined);
        if (!anyVisible) return;
        float pulse = 0.55F + 0.25F * (float) Math.sin((level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false)) * 0.15);
        // Fabulous model and line layers may bind their own targets when submitted.
        try (var bindings = new FramebufferBindings()) {
            if (complete) {
                drawLinings(pose, cam, BUFFERS, pulse);
            } else {
                for (ProjectedChunk chunk : chunks.values()) {
                    if (chunk.visible) drawGhosts(chunk, pose, cam, BUFFERS, pulse);
                }
            }
            BUFFERS.endBatch();
        }
    }

    private static void drawGhosts(ProjectedChunk chunk, PoseStack pose, Vec3 cam, MultiBufferSource.BufferSource buffers, float pulse) {
        var renderer = Minecraft.getInstance().getBlockRenderer();
        for (var e : chunk.ghosts.entrySet()) {
            BlockPos p = e.getKey();
            BlockState want = e.getValue().want();
            pose.pushPose();
            pose.translate(p.getX() - cam.x, p.getY() - cam.y, p.getZ() - cam.z);
            VertexConsumer lines = buffers.getBuffer(RenderType.lines());
            if (e.getValue().blocked()) {
                LevelRenderer.renderLineBox(pose, lines, BLOCKED_OUTLINE, 1.0F, 0.3F, 0.3F, 1.0F);
            } else {
                LevelRenderer.renderLineBox(pose, lines, MISSING_OUTLINE, 0.47F, 0.82F, 0.94F, pulse);
            }
            if (!want.isAir()) {
                pose.translate(0.25, 0.25, 0.25);
                pose.scale(0.5F, 0.5F, 0.5F);
                renderer.renderSingleBlock(want, pose, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            }
            pose.popPose();
        }
    }

    /** 内張りの案内: 替えられる外装板は脈打つ金色の枠、内張り済みはうすい金色の枠。枚数と速さは1秒ごとに画面の下へ。 */
    private static void drawLinings(PoseStack pose, Vec3 cam, MultiBufferSource.BufferSource buffers, float pulse) {
        int rgb = liningKind ? 0xFFC850 : 0x70D8F0;
        // 光る箱（その場で描く半透明の発光。光をまとめて描く GlowDepth はブロックエンティティの段階で描き終わるので使わない）。
        // 替えられる外装板はブロックより一回り大きい箱が脈打ち、内張り済みはうすい金の箱。描き方ごとにまとめて描く
        VertexConsumer fill = buffers.getBuffer(RenderType.entityTranslucentEmissive(FxDraw.WHITE));
        for (ProjectedChunk chunk : chunks.values()) {
            if (!chunk.visible) continue;
            for (BlockPos p : chunk.open) {
                pose.pushPose();
                pose.translate(p.getX() - cam.x, p.getY() - cam.y, p.getZ() - cam.z);
                FxDraw.box(pose, fill, -0.06F, -0.06F, -0.06F, 1.06F, 1.06F, 1.06F, LightTexture.FULL_BRIGHT, rgb, (int) (70 + 90 * pulse));
                pose.popPose();
            }
            for (BlockPos p : chunk.lined) {
                pose.pushPose();
                pose.translate(p.getX() - cam.x, p.getY() - cam.y, p.getZ() - cam.z);
                FxDraw.box(pose, fill, -0.03F, -0.03F, -0.03F, 1.03F, 1.03F, 1.03F, LightTexture.FULL_BRIGHT, 0xC8A050, 45);
                pose.popPose();
            }
        }
        buffers.endBatch(RenderType.entityTranslucentEmissive(FxDraw.WHITE));
        // 外側の脈打つ枠
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        float r = (rgb >> 16 & 255) / 255F, g = (rgb >> 8 & 255) / 255F, b = (rgb & 255) / 255F;
        for (ProjectedChunk chunk : chunks.values()) {
            if (!chunk.visible) continue;
            for (BlockPos p : chunk.open) {
                pose.pushPose();
                pose.translate(p.getX() - cam.x, p.getY() - cam.y, p.getZ() - cam.z);
                LevelRenderer.renderLineBox(pose, lines, PANEL_OUTLINE, r, g, b, Math.min(1F, pulse + 0.3F));
                pose.popPose();
            }
        }
    }

    private static void showLiningCounts(long now, int open, int lined) {
        if (!liningKind) {
            if (now - lastMessage >= 20 || now < lastMessage) {
                lastMessage = now;
                Minecraft.getInstance().player.displayClientMessage(Component.translatable("holo.singulo.ports", open), true);
            }
            return;
        }
        if (now - lastMessage >= 20 || now < lastMessage) {
            lastMessage = now;
            int max = io.github.genichimaruo.singulo.multiblock.CollapsarLining.MAX;
            Minecraft.getInstance().player.displayClientMessage(Component.translatable("holo.singulo.lining", lined, max,
                    String.format("%.2f", io.github.genichimaruo.singulo.multiblock.CollapsarLining.factor(lined)), open), true);
        }
    }
}
