package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.construction.ConstructionBlueprintItem;
import io.github.genichimaruo.singulo.construction.ConstructionPlan;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity;
import io.github.genichimaruo.singulo.construction.RecordedStructure;
import io.github.genichimaruo.singulo.item.HoloProjectorItem;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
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
    private static final AABB OBSTACLE_OUTLINE = new AABB(-0.01, -0.01, -0.01, 1.01, 1.01, 1.01);
    private static final AABB MISSING_OUTLINE = new AABB(0.05, 0.05, 0.05, 0.95, 0.95, 0.95);
    private static final AABB PANEL_OUTLINE = new AABB(-0.09, -0.09, -0.09, 1.09, 1.09, 1.09);
    @Nullable
    private static BlockPos controller;
    @Nullable
    private static BlockPos constructionStation;
    @Nullable private static ConstructionPlan projection;
    @Nullable private static AABB excavationBounds;
    @Nullable private static AABB shaftBounds;
    @Nullable private static AABB approachBounds;
    private static boolean clearing;
    @Nullable private static Set<BlockPos> salvage;
    private static int constructionOffset;
    private static ItemStack automaticCard = ItemStack.EMPTY;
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
        Blueprints.layout(k, pos, back, size).forEach(HologramRenderer::project);
    }

    private static void project(BlockPos cell, BlockState want) {
        long key = ChunkPos.asLong(cell.getX() >> 4, cell.getZ() >> 4);
        var chunk = chunks.get(key);
        if (chunk == null) {
            chunk = new ProjectedChunk(cell);
            chunks.put(key, chunk);
        }
        chunk.add(cell, want);
    }

    /** 着工前にはコントローラーがない。代わりに設計図を使った建設ステーションに投影を結びつける。 */
    public static void preview(BlockPos station, ItemStack card, int offset, boolean automatic) {
        preview(station, card, offset, automatic, false, false, false);
    }

    static void preview(BlockPos station, ItemStack card, int offset, boolean automatic, boolean clearSite, boolean excavate,
                        boolean approach) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.getBlockState(station).is(SinguloBlocks.CONSTRUCTION_STATION.get())
                || ConstructionBlueprintItem.isBlank(card)) return;
        var plan = new ConstructionPlan(station, HoloProjectorItem.backOf(level.getBlockState(station)), card, offset);
        if (!automatic && level == world && station.equals(constructionStation) && projection != null
                && plan.drawing().equals(projection.drawing())) {
            clear();
            return;
        }
        clear();
        world = level;
        controller = plan.controller;
        projection = plan;
        clearing = clearSite;
        if (automatic && clearSite && level.getBlockEntity(station) instanceof ConstructionStationBlockEntity be) {
            salvage = be.salvagePreview();
        }
        if (salvage == null) plan.drawing().forEach(HologramRenderer::project);
        else for (var pos : salvage) project(pos, Blocks.AIR.defaultBlockState());
        if (clearSite && salvage == null) {
            var volume = excavate ? plan.excavationVolume() : plan.volume();
            if (excavate) {
                excavationBounds = AABB.of(BoundingBox.encapsulatingPositions(volume).orElseThrow());
                // ステーション横の昇降路は1列だけ。建物を囲む掘削範囲とは別の枠で示す。
                var shaft = plan.shaftVolume();
                shaftBounds = BoundingBox.encapsulatingPositions(shaft).map(AABB::of).orElse(null);
                for (var pos : shaft) project(pos.immutable(), Blocks.AIR.defaultBlockState());
                if (approach) {
                    approachBounds = AABB.encapsulatingFullBlocks(plan.approach, plan.approach.above());
                    project(plan.approach, Blocks.AIR.defaultBlockState());
                    project(plan.approach.above(), Blocks.AIR.defaultBlockState());
                }
            }
            for (var pos : volume) {
                if (plan.part(pos) == null) project(pos.immutable(), Blocks.AIR.defaultBlockState());
            }
        }
        constructionStation = station.immutable();
        constructionOffset = offset;
        automaticCard = automatic ? card.copy() : ItemStack.EMPTY;
    }

    static void clearPreview(BlockPos station) {
        if (!automaticCard.isEmpty() && station.equals(constructionStation)) clear();
    }

    public static void clear() {
        automaticCard = ItemStack.EMPTY;
        constructionStation = null;
        projection = null;
        excavationBounds = null;
        shaftBounds = null;
        approachBounds = null;
        clearing = false;
        salvage = null;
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
            boolean matched = projection != null && !want.isAir() ? projection.matches(level, cell)
                    : Blueprints.matches(want, have, panel, liningKind);
            if (matched
                    || constructionStation != null && want.isAir() && have.is(SinguloBlocks.CONSTRUCTION_SCAFFOLD.get())) {
                ghosts.remove(cell);
            } else {
                ghosts.put(cell, new Ghost(want, want.isAir() || !have.isAir()
                        && (projection == null || !projection.available(level, cell))));
            }
            if (panel) {
                open.remove(cell);
                lined.remove(cell);
                if (have.is(SinguloBlocks.COLLAPSAR_LINING.get())) lined.add(cell);
                else if (!have.is(SinguloBlocks.MULTIBLOCK_PORT.get())) open.add(cell);
            }
        }
    }

    /** 二点目を選ぶまでは照準に追従し、選んだ後はスキャナーに向き直っても枠を維持する。 */
    private static void selection(RenderLevelStageEvent event, Minecraft mc) {
        if (mc.player == null || mc.level == null) return;
        ItemStack card = mc.player.getMainHandItem();
        if (!card.is(SinguloItems.CONSTRUCTION_BLUEPRINT.get()) || !card.has(SinguloComponents.CONSTRUCTION_CORNER.get())) {
            card = mc.player.getOffhandItem();
        }
        if (!card.is(SinguloItems.CONSTRUCTION_BLUEPRINT.get())) return;
        var corner = card.get(SinguloComponents.CONSTRUCTION_CORNER.get());
        if (corner == null || !corner.dimension().equals(mc.level.dimension())) return;
        var from = corner.pos();
        var end = card.get(SinguloComponents.CONSTRUCTION_END.get());
        if (end != null && !end.dimension().equals(corner.dimension())) return;
        var to = end != null ? end.pos()
                : mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : from;
        var cam = event.getCamera().getPosition();
        if (cam.distanceToSqr(Vec3.atCenterOf(from)) > 96 * 96) return;
        var box = AABB.encapsulatingFullBlocks(from, to);
        boolean fits = Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())) <= RecordedStructure.MAX_SIDE;
        try (var bindings = new FramebufferBindings()) {
            var lines = BUFFERS.getBuffer(RenderType.lines());
            LevelRenderer.renderLineBox(event.getPoseStack(), lines, box.inflate(0.01).move(cam.reverse()),
                    fits ? 0.27F : 1, fits ? 0.95F : 0.28F, fits ? 1 : 0.16F, 1);
            LevelRenderer.renderLineBox(event.getPoseStack(), lines, new AABB(from).inflate(0.025).move(cam.reverse()),
                    1, 0.73F, 0.2F, 1);
            if (end != null && !to.equals(from)) {
                LevelRenderer.renderLineBox(event.getPoseStack(), lines, new AABB(to).inflate(0.025).move(cam.reverse()),
                        0.4F, 1F, 0.45F, 1);
            }
            BUFFERS.endBatch();
        }
    }

    static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        selection(event, mc);
        if (controller == null) return;
        Level level = mc.level;
        if (level == null || level != world || mc.player == null || mc.player.distanceToSqr(Vec3.atCenterOf(controller)) > 96 * 96
                || !(constructionStation == null ? kind != null && level.getBlockState(controller).is(Blueprints.controllerBlock(kind))
                        : level.getBlockState(constructionStation).is(SinguloBlocks.CONSTRUCTION_STATION.get()))) {
            clear();
            return;
        }
        if (!automaticCard.isEmpty() && level.getBlockEntity(constructionStation) instanceof ConstructionStationBlockEntity be) {
            if (be.active()) {
                clear();
                return;
            }
            // 移動や整地のボタンを押してすぐ閉じたときも、後から届くサーバー側の範囲に合わせる。
            if (salvage != be.salvagePreview() || !(mc.screen instanceof ConstructionScreen) && (constructionOffset != be.offset()
                    || clearing != be.clearanceEnabled() || (excavationBounds != null) != be.excavating()
                    || (approachBounds != null) != be.openingApproach())) {
                preview(constructionStation, automaticCard, be.offset(), true, be.clearanceEnabled(), be.excavating(), be.openingApproach());
            }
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
        if (complete && (panelSet.isEmpty() || constructionStation != null)) {
            if (salvage == null) mc.player.displayClientMessage(Component.translatable("holo.singulo.complete"), true);
            clear();
            return;
        }
        if (complete) showLiningCounts(level.getGameTime(), open, lined);
        if (!anyVisible) return;
        float pulse = 0.55F + 0.25F * (float) Math.sin((level.getGameTime() + (double) event.getPartialTick().getGameTimeDeltaPartialTick(false)) * 0.15);
        // Fabulous model and line layers may bind their own targets when submitted.
        try (var bindings = new FramebufferBindings()) {
            if (excavationBounds != null) {
                LevelRenderer.renderLineBox(pose, BUFFERS.getBuffer(RenderType.lines()),
                        excavationBounds.inflate(0.025).move(cam.reverse()), 1F, 0.68F, 0.1F, 1F);
            }
            if (shaftBounds != null) {
                LevelRenderer.renderLineBox(pose, BUFFERS.getBuffer(RenderType.lines()),
                        shaftBounds.inflate(0.025).move(cam.reverse()), 1F, 0.68F, 0.1F, 1F);
            }
            if (approachBounds != null) {
                LevelRenderer.renderLineBox(pose, BUFFERS.getBuffer(RenderType.lines()),
                        approachBounds.inflate(0.025).move(cam.reverse()), 1F, 0.68F, 0.1F, 1F);
            }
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
            boolean manual = projection != null && projection.manual(p);
            if (manual) {
                LevelRenderer.renderLineBox(pose, lines, MISSING_OUTLINE, 1.0F, 0.72F, 0.2F, pulse);
            } else if (e.getValue().blocked()) {
                LevelRenderer.renderLineBox(pose, lines, clearing ? OBSTACLE_OUTLINE : BLOCKED_OUTLINE, 1.0F, 0.3F, 0.3F, 1.0F);
            } else {
                LevelRenderer.renderLineBox(pose, lines, MISSING_OUTLINE, 0.47F, 0.82F, 0.94F, pulse);
            }
            if (!want.isAir() && (!manual || want.getRenderShape() == net.minecraft.world.level.block.RenderShape.MODEL)) {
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
