package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.MedicAndroid;
import io.github.genichimaruo.singulo.gravity.GravityLiftBlock;
import io.github.genichimaruo.singulo.gravity.GravityLiftBlockEntity;
import io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity;
import io.github.genichimaruo.singulo.reactor.BlackHoleChargeBlockEntity;
import io.github.genichimaruo.singulo.reactor.MicroBlackHole;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * 立体の光（FxVolume）の縁の明るさ。装置とエンティティを、ふだんどおり記録した頂点の濃さと、カメラを原点にして直接描いた頂点の濃さとで比べる。
 * 監視カメラの撮影中（目がプレイヤーから離れている）も同じように比べる。見比べるための絵も残す。
 */
@EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
public final class FxVolumeReview {
    private static final String OUT = System.getProperty("singulo.fxVolume");
    private static final int TIME = 87800;
    private static final Vec3 EYE = new Vec3(0.5, 160, 0.5);

    private enum Subject { JAMMER, CHARGE, LIFT, BARRIER, COLLAPSE }

    private static final List<String> failures = new ArrayList<>();
    private static int index, settle, elapsed;
    private static boolean started, placed, captured;
    private static BlockEntity block;
    private static Entity entity;

    private static void set(Object target, String field, Object value) throws Exception {
        var f = target.getClass().getDeclaredField(field);
        f.setAccessible(true);
        f.set(target, value);
    }

    private static void start(Minecraft mc) {
        mc.options.cloudStatus().set(CloudStatus.OFF);
        mc.options.fov().set(70);
        var server = mc.getSingleplayerServer();
        server.execute(() -> {
            var level = server.overworld();
            var player = server.getPlayerList().getPlayer(mc.player.getUUID());
            level.getGameRules().set(GameRules.ADVANCE_TIME, false, server);
            level.getGameRules().set(GameRules.SPAWN_MOBS, false, server);
            server.clockManager().setTotalTicks(level.dimensionType().defaultClock().orElseThrow(), 18000);
            player.setGameMode(GameType.SPECTATOR);
            player.teleportTo(level, EYE.x, EYE.y - player.getEyeHeight(), EYE.z, java.util.Set.of(), 0, 0, false);
        });
    }

    private static void place(Minecraft mc, Subject subject) throws Exception {
        if (block != null) mc.level.setBlock(block.getBlockPos(), Blocks.AIR.defaultBlockState(), 2);
        if (entity != null) entity.discard();
        block = null;
        entity = null;
        switch (subject) {
            case JAMMER -> {
                put(mc, new BlockPos(2, 158, 16), SinguloBlocks.JAMMER_TOWER.get().defaultBlockState());
                ((DefenseDeviceBlockEntity) block).clientPulseAt = TIME - 6;
            }
            case CHARGE -> {
                put(mc, new BlockPos(1, 160, 24), SinguloBlocks.BLACK_HOLE_CHARGE.get().defaultBlockState());
                var charge = (BlackHoleChargeBlockEntity) block;
                charge.items().setStackInSlot(0, new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id("mass_pellet"))));
                set(charge, "fuse", 90);
            }
            case LIFT -> {
                put(mc, new BlockPos(1, 157, 6), SinguloBlocks.GRAVITY_LIFT.get().defaultBlockState().setValue(GravityLiftBlock.LIT, true));
                set((GravityLiftBlockEntity) block, "length", 7);
            }
            case BARRIER -> add(mc, new MedicAndroid(SinguloEntities.MEDIC_ANDROID.get(), mc.level) {
                @Override public void tick() {}
                @Override public Entity barrierTarget() { return this; }
                @Override public int barrierLeft() { return 100; }
            }, new Vec3(1.2, 159, 4.5));
            case COLLAPSE -> {
                var hole = new MicroBlackHole(SinguloEntities.MICRO_BLACK_HOLE.get(), mc.level) {
                    @Override public void tick() {}
                };
                add(mc, hole, new Vec3(1.5, 160.5, 9));
                hole.tickCount = MicroBlackHole.LIFE - 8;
            }
        }
    }

    private static void put(Minecraft mc, BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        mc.level.setBlock(pos, state, 2);
        block = mc.level.getBlockEntity(pos);
        if (block == null) throw new AssertionError("No block entity " + state);
    }

    private static void add(Minecraft mc, Entity made, Vec3 at) {
        entity = made;
        made.setId(-59301);
        made.snapTo(at.x, at.y, at.z, 180, 0);
        made.xOld = made.xo = at.x; made.yOld = made.yo = at.y; made.zOld = made.zo = at.z;
        if (made instanceof net.minecraft.world.entity.LivingEntity living) living.yBodyRot = living.yBodyRotO = living.yHeadRot = living.yHeadRotO = 180;
        mc.level.addEntity(made);
        made.tickCount = 80;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) throws Exception {
        if (OUT == null) return;
        var mc = Minecraft.getInstance();
        if (++elapsed > 2400) throw new AssertionError("Stalled at " + index);
        if (mc.player == null || mc.level == null || mc.getOverlay() != null || mc.getSingleplayerServer() == null) return;
        mc.level.tickRateManager().setFrozen(true);
        if (!started) {
            started = true;
            start(mc);
            settle = -100;
        }
        if (captured) {
            captured = placed = false;
            if (++index == Subject.values().length) {
                if (!failures.isEmpty()) throw new AssertionError("fx-volume: " + failures);
                Singulo.LOGGER.info("SINGULO_FX_VOLUME_COMPLETE {}", index);
                mc.stop();
                return;
            }
            settle = 0;
        }
        mc.setScreen(null);
        mc.options.hideGui = true;
        mc.player.setYRot(0);
        mc.player.setXRot(0);
        if (++settle > 0 && !placed) {
            placed = true;
            place(mc, Subject.values()[index]);
        }
    }

    @SubscribeEvent
    public static void freeze(RenderFrameEvent.Pre event) {
        var level = Minecraft.getInstance().level;
        if (OUT != null && level != null) level.getLevelData().setGameTime(TIME);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(RenderLevelStageEvent.AfterLevel event) throws Exception {
        if (OUT == null || !placed || captured || settle < 10) return;
        var mc = Minecraft.getInstance();
        Subject subject = Subject.values()[index];
        Path file = Path.of(OUT, subject.name().toLowerCase(Locale.ROOT) + ".png");
        Files.createDirectories(file.getParent());
        try (var screenshot = ReviewScreenshot.take(mc.getMainRenderTarget())) {
            screenshot.writeToFile(file);
        }
        Vec3 eye = mc.gameRenderer.getMainCamera().position();
        if (eye.distanceTo(EYE) > 0.01) throw new AssertionError("Camera is at " + eye);
        compare(subject.name(), eye);
        // 監視カメラの撮影中は、プレイヤーの目ではなく撮影している場所から見る
        Vec3 camera = new Vec3(-6, 163, 2);
        var filming = CameraCapture.class.getDeclaredField("filmingFrom");
        filming.setAccessible(true);
        filming.set(null, camera);
        try {
            compare(subject.name() + "-FILMED", camera);
        } finally {
            filming.set(null, null);
        }
        captured = true;
    }

    /** 1頂点ずつの、色と濃さ。 */
    private static final class Colors implements VertexConsumer {
        private final List<Integer> list = new ArrayList<>();
        @Override public VertexConsumer addVertex(float x, float y, float z) { return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { list.add(a << 24 | r << 16 | g << 8 | b); return this; }
        @Override public VertexConsumer setColor(int color) { list.add(color); return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
        @Override public VertexConsumer setLineWidth(float width) { return this; }
    }

    private static List<Integer> colors(List<SnapshotBlockRenderer.Batch> geometry) {
        var colors = new Colors();
        for (var batch : geometry) batch.mesh().emit(new PoseStack().last(), colors);
        return colors.list;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void compare(String name, Vec3 eye) {
        var mc = Minecraft.getInstance();
        List<SnapshotBlockRenderer.Batch> recorded;
        PoseStack pose = new PoseStack();
        var direct = new SnapshotBlockRenderer.Capture();
        GlowDepth.beginExtract();
        try {
            if (block != null) {
                var renderer = (SnapshotBlockRenderer) mc.getBlockEntityRenderDispatcher().getRenderer(block);
                var state = renderer.createRenderState();
                renderer.extractRenderState(block, state, 0, mc.gameRenderer.getMainCamera().position(), null);
                recorded = ((SnapshotBlockRenderer.State) state).geometry;
                Vec3 at = Vec3.atLowerCornerOf(block.getBlockPos()).subtract(eye);
                pose.translate(at.x, at.y, at.z);
                ModelSubmissions.capture(() -> renderer.render(block, 0, pose, direct, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY));
            } else {
                var renderer = (SnapshotEntityRenderer) mc.getEntityRenderDispatcher().getRenderer(entity);
                var state = (SnapshotEntityRenderer.State) renderer.createRenderState();
                renderer.extractRenderState(entity, state, 0);
                recorded = state.geometry;
                Vec3 at = entity.position().subtract(eye);
                pose.translate(at.x, at.y, at.z);
                ModelSubmissions.capture(() -> renderer.render(entity, entity.getYRot(), 0, pose, direct, LightCoordsUtil.FULL_BRIGHT));
            }
        } finally {
            GlowDepth.endExtract();
        }
        List<Integer> now = colors(recorded), right = colors(direct.finish());
        int off = 0, most = 0;
        for (int i = 0; i < Math.min(now.size(), right.size()); i++) {
            int d = Math.abs((now.get(i) >>> 24) - (right.get(i) >>> 24));
            if (d > 2) off++;                                   // 位置の丸めで1ほどは変わる
            most = Math.max(most, d);
        }
        Singulo.LOGGER.info("SINGULO_FX_VOLUME {} vertices={}/{} off={} most={}", name, now.size(), right.size(), off, most);
        if (now.size() != right.size() || now.size() < 100) failures.add(name + " vertices " + now.size() + "/" + right.size());
        if (off > 0) failures.add(name + " differs at " + off + " (most " + most + ")");
    }
}
