package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.android.work.SurveyGlassesItem;
import io.github.genichimaruo.singulo.drone.CargoDrone;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity;
import io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * 測量メガネの診断の表示（0.26.0）。掛けているメガネの表示ごとに、クライアントが知っていることだけで描く（サーバーへ頼まない）。
 * <ul>
 * <li>ドローン: 近くの飛んでいるドローンから今の区間の目的地へ線（道が見つからず待っているものは赤）、ステーションへ薄い線</li>
 * <li>防衛: 誘引ビーコンのまわりの過密を数える範囲（{@link LureBeaconBlockEntity#DEVICE_RANGE}）の輪と、その中の設備の枠（種類の色。
 *     電力のないものは暗い）。画面の左上に、いちばん近いビーコンの種類ごとの台数と割増なしの数</li>
 * <li>シールド: 動いているシールドの守りの球が、足もとの高さで切れる輪。画面の左上に、守りの中か外かと境目までの距離</li>
 * </ul>
 * 調べた物は1秒ごとに見直し、ワールドを出る・次元を移るときに手放す（{@link #clear}）。読み込まれているチャンクの中だけを見る。
 */
final class DiagnosticsRenderer {
    private static final int REFRESH = 20, DRONE_RANGE = 48, SEGMENTS = 96;
    private static final int[] KIND_RGB = {0x78E6FF, 0xBE78FF, 0xFF6048};

    private record Beacon(BlockPos pos, boolean active, int stage) {}

    private record Device(BlockPos pos, DefenseDeviceBlockEntity.Kind kind, boolean lit) {}

    private record Shield(Vec3 center, int radius) {}

    private static Object world;
    private static long refreshed = Long.MIN_VALUE;
    private static int refreshedMode = -1;
    private static List<CargoDrone> drones = List.of();
    private static List<Beacon> beacons = List.of();
    private static List<Device> devices = List.of();
    private static List<Shield> shields = List.of();

    private DiagnosticsRenderer() {}

    /** ワールドを出る・次元を移るとき（{@link SinguloClient#clearWorldState}）。 */
    static void clear() {
        world = null;
        refreshed = Long.MIN_VALUE;
        refreshedMode = -1;
        drones = List.of();
        beacons = List.of();
        devices = List.of();
        shields = List.of();
    }

    private static int mode(Minecraft mc) {
        return mc.player == null || mc.level == null ? -1 : SurveyGlassesItem.wornMode(mc.player);
    }

    private static void refresh(Minecraft mc, int mode) {
        ClientLevel level = mc.level;
        long now = level.getGameTime();
        if (world == level && refreshedMode == mode && refreshed != Long.MIN_VALUE && now - refreshed < REFRESH && now >= refreshed) return;
        if (world != level) clear();
        world = level;
        refreshed = now;
        refreshedMode = mode;
        Vec3 at = mc.player.position();
        drones = List.of();
        beacons = List.of();
        devices = List.of();
        shields = List.of();
        switch (mode) {
            case SurveyGlassesItem.MODE_DRONES -> drones = level.getEntitiesOfClass(CargoDrone.class, new AABB(at, at).inflate(DRONE_RANGE),
                    d -> d.isAlive() && !d.docked());
            case SurveyGlassesItem.MODE_DEFENSE -> {
                List<Beacon> b = new ArrayList<>();
                List<Device> d = new ArrayList<>();
                int r = (int) LureBeaconBlockEntity.DEVICE_RANGE + 32;
                for (BlockEntity be : blockEntities(level, at, r)) {
                    if (be instanceof LureBeaconBlockEntity beacon) {
                        var s = beacon.getBlockState();
                        b.add(new Beacon(be.getBlockPos(), s.hasProperty(AbstractMachineBlock.LIT) && s.getValue(AbstractMachineBlock.LIT),
                                beacon.clientCoreStage()));
                    } else if (be instanceof DefenseDeviceBlockEntity device) {
                        var s = device.getBlockState();
                        d.add(new Device(be.getBlockPos(), device.kind(), s.hasProperty(AbstractMachineBlock.LIT) && s.getValue(AbstractMachineBlock.LIT)));
                    }
                }
                b.sort(Comparator.comparingDouble(x -> x.pos().distToCenterSqr(at)));
                beacons = List.copyOf(b);
                devices = List.copyOf(d);
            }
            case SurveyGlassesItem.MODE_SHIELD -> {
                List<Shield> s = new ArrayList<>();
                for (BlockEntity be : blockEntities(level, at, 96)) {
                    if (be instanceof ShieldTowerBlockEntity shield && shield.shownProtection() > 0 && shield.shownRadius() > 0) {
                        s.add(new Shield(Vec3.atCenterOf(shield.axis()), shield.shownRadius()));
                    }
                }
                shields = List.copyOf(s);
            }
            default -> { }
        }
    }

    /** まわり（水平に r ブロック）の、読み込まれているチャンクのブロックエンティティ。 */
    private static List<BlockEntity> blockEntities(ClientLevel level, Vec3 at, int r) {
        List<BlockEntity> out = new ArrayList<>();
        int x0 = Mth.floor(at.x - r) >> 4, x1 = Mth.floor(at.x + r) >> 4, z0 = Mth.floor(at.z - r) >> 4, z1 = Mth.floor(at.z + r) >> 4;
        for (int cx = x0; cx <= x1; cx++) {
            for (int cz = z0; cz <= z1; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, false);
                if (chunk != null) out.addAll(chunk.getBlockEntities().values());
            }
        }
        return out;
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        int mode = mode(mc);
        if (mode != SurveyGlassesItem.MODE_DRONES && mode != SurveyGlassesItem.MODE_DEFENSE && mode != SurveyGlassesItem.MODE_SHIELD) return;
        refresh(mc, mode);
        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double feet = mc.player.getPosition(partial).y + 0.06;
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        switch (mode) {
            case SurveyGlassesItem.MODE_DRONES -> {
                for (CargoDrone d : drones) {
                    if (d.isRemoved()) continue;
                    Vec3 from = d.getPosition(partial).add(0, d.getBbHeight() / 2, 0);
                    d.diagnosticStation().ifPresent(s -> line(pose, lines, from, Vec3.atCenterOf(s), 0x8090A0, 0.45F));
                    d.diagnosticGoal().ifPresent(g -> {
                        int rgb = d.diagnosticStuck() ? 0xFF5A48 : 0x78E6FF;
                        line(pose, lines, from, Vec3.atCenterOf(g), rgb, 0.95F);
                        LevelRenderer.renderLineBox(pose, lines, new AABB(g).inflate(0.02), r(rgb), gC(rgb), b(rgb), 0.9F);
                    });
                }
            }
            case SurveyGlassesItem.MODE_DEFENSE -> {
                double range = LureBeaconBlockEntity.DEVICE_RANGE;
                for (Beacon b : beacons) {
                    circle(pose, lines, b.pos().getX() + 0.5, feet, b.pos().getZ() + 0.5, range, b.active() ? 0xFFB450 : 0x9A8060,
                            b.active() ? 0.95F : 0.5F);
                }
                Beacon near = beacons.isEmpty() ? null : beacons.getFirst();
                for (Device d : devices) {
                    boolean inside = near != null && horizontal(d.pos(), near.pos()) <= range * range;
                    int rgb = KIND_RGB[d.kind().ordinal() % KIND_RGB.length];
                    float alpha = !inside ? 0.25F : d.lit() ? 1.0F : 0.45F;
                    LevelRenderer.renderLineBox(pose, lines, new AABB(d.pos()).inflate(0.03), r(rgb), gC(rgb), b(rgb), alpha);
                }
            }
            case SurveyGlassesItem.MODE_SHIELD -> {
                for (Shield s : shields) {
                    double dy = feet - s.center().y;
                    double rr = (double) s.radius() * s.radius() - dy * dy;
                    if (rr <= 0) continue;
                    circle(pose, lines, s.center().x, feet, s.center().z, Math.sqrt(rr), 0x7ED8FF, 0.95F);
                    // 頭の高さの輪（球の形が分かるように、薄く）
                    double head = feet + 1.6 - s.center().y;
                    double rh = (double) s.radius() * s.radius() - head * head;
                    if (rh > 0) circle(pose, lines, s.center().x, feet + 1.6, s.center().z, Math.sqrt(rh), 0x7ED8FF, 0.35F);
                }
            }
            default -> { }
        }
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }

    private static double horizontal(BlockPos a, BlockPos b) {
        double dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }

    /** 左上の小さな札: 表示の名前と、その表示のまとめ。 */
    static void hud(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        int mode = mode(mc);
        if (mode < 0 || mode == SurveyGlassesItem.MODE_STANDARD || mc.screen != null || mc.options.hideGui) return;
        refresh(mc, mode);
        List<Component> lines = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        lines.add(Component.translatable("gui.singulo.glasses.mode.now", Component.translatable("gui.singulo.glasses.mode." + mode)));
        colors.add(0xFFE6E8EE);
        switch (mode) {
            case SurveyGlassesItem.MODE_DRONES -> {
                long stuck = drones.stream().filter(CargoDrone::diagnosticStuck).count();
                lines.add(Component.translatable("gui.singulo.glasses.drones", drones.size(), stuck));
                colors.add(stuck > 0 ? GuiSkin.WARN : GuiSkin.IDLE);
            }
            case SurveyGlassesItem.MODE_DEFENSE -> {
                if (beacons.isEmpty()) {
                    lines.add(Component.translatable("gui.singulo.glasses.defense.none"));
                    colors.add(GuiSkin.IDLE);
                } else {
                    Beacon near = beacons.getFirst();
                    double range = LureBeaconBlockEntity.DEVICE_RANGE;
                    lines.add(Component.translatable(near.active() ? "gui.singulo.glasses.defense.active" : "gui.singulo.glasses.defense.idle",
                            (int) range, near.stage()));
                    colors.add(near.active() ? 0xFFFFB450 : GuiSkin.IDLE);
                    Map<DefenseDeviceBlockEntity.Kind, int[]> count = new EnumMap<>(DefenseDeviceBlockEntity.Kind.class);
                    for (Device d : devices) {
                        if (horizontal(d.pos(), near.pos()) > range * range) continue;
                        int[] c = count.computeIfAbsent(d.kind(), k -> new int[2]);
                        c[0]++;
                        if (d.lit()) c[1]++;
                    }
                    for (var kind : DefenseDeviceBlockEntity.Kind.values()) {
                        int[] c = count.getOrDefault(kind, new int[2]);
                        int allowance = kind.allowance(Math.max(1, near.stage()));
                        lines.add(Component.translatable("gui.singulo.glasses.defense.kind",
                                Component.translatable("gui.singulo.glasses.defense.kind." + kind.name().toLowerCase(java.util.Locale.ROOT)),
                                c[1], c[0], allowance));
                        colors.add(c[1] > allowance ? GuiSkin.WARN : 0xFF000000 | KIND_RGB[kind.ordinal() % KIND_RGB.length]);
                    }
                }
            }
            case SurveyGlassesItem.MODE_SHIELD -> {
                Vec3 eye = mc.player.position();
                // 中にいるシールドがあればいちばん深いもの、なければいちばん近いもの（境目までの残りが最大のもの）
                Shield best = null;
                double edge = -Double.MAX_VALUE;
                for (Shield s : shields) {
                    double d = s.radius() - s.center().distanceTo(eye);
                    if (d > edge) {
                        best = s;
                        edge = d;
                    }
                }
                if (best == null) {
                    lines.add(Component.translatable("gui.singulo.glasses.shield.none"));
                    colors.add(GuiSkin.IDLE);
                } else {
                    lines.add(Component.translatable(edge >= 0 ? "gui.singulo.glasses.shield.inside" : "gui.singulo.glasses.shield.outside",
                            String.format(java.util.Locale.ROOT, "%.1f", Math.abs(edge)), best.radius()));
                    colors.add(edge >= 0 ? GuiSkin.OK : GuiSkin.IDLE);
                }
            }
            default -> { }
        }
        var g = event.getGuiGraphics();
        var font = mc.font;
        int w = 0;
        for (Component c : lines) w = Math.max(w, font.width(c));
        int x = 6, y = 6, h = lines.size() * (font.lineHeight + 1);
        GuiSkin skin = GuiSkin.COSMIC;
        Panel.sheet(g, skin, x - 3, y - 3, w + 10, h + 5);
        g.fill(x - 3, y - 3, x - 1, y + h + 2, skin.glow());
        for (int i = 0; i < lines.size(); i++) {
            g.drawString(font, lines.get(i), x + 2, y + i * (font.lineHeight + 1), colors.get(i), false);
        }
    }

    private static float r(int rgb) {
        return (rgb >> 16 & 255) / 255F;
    }

    private static float gC(int rgb) {
        return (rgb >> 8 & 255) / 255F;
    }

    private static float b(int rgb) {
        return (rgb & 255) / 255F;
    }

    private static void line(PoseStack pose, VertexConsumer vc, Vec3 a, Vec3 b, int rgb, float alpha) {
        Vec3 n = b.subtract(a);
        double len = n.length();
        if (len < 1e-4) return;
        n = n.scale(1 / len);
        var last = pose.last();
        vc.addVertex(last, (float) a.x, (float) a.y, (float) a.z).setColor(r(rgb), gC(rgb), b(rgb), alpha)
                .setNormal(last, (float) n.x, (float) n.y, (float) n.z);
        vc.addVertex(last, (float) b.x, (float) b.y, (float) b.z).setColor(r(rgb), gC(rgb), b(rgb), alpha)
                .setNormal(last, (float) n.x, (float) n.y, (float) n.z);
    }

    /** 水平の輪（radius が大きいほど細かく分ける）。 */
    private static void circle(PoseStack pose, VertexConsumer vc, double cx, double y, double cz, double radius, int rgb, float alpha) {
        int segments = Math.max(24, Math.min(SEGMENTS * 2, (int) (radius * 1.5)));
        Vec3 prev = new Vec3(cx + radius, y, cz);
        for (int i = 1; i <= segments; i++) {
            double t = Math.PI * 2 * i / segments;
            Vec3 next = new Vec3(cx + Math.cos(t) * radius, y, cz + Math.sin(t) * radius);
            line(pose, vc, prev, next, rgb, alpha);
            prev = next;
        }
    }
}
