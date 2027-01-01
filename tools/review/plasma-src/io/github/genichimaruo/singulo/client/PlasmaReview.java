package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.camera.CameraBlock;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.generated.ClientConfig;
import io.github.genichimaruo.singulo.mixin.GameRendererAccessor;
import io.github.genichimaruo.singulo.reactor.BlackHoleBomb;
import io.github.genichimaruo.singulo.reactor.MicroBlackHole;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.ruin.EchoSentinel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * ブラックホール爆弾の立体のプラズマが、爆弾のある所に出るか。同じ景色を爆弾の有無の組で撮り、増えた光の位置を、
 * 本体の投影で求めた爆弾の位置（positions.tsv）と比べる（調べるのは check_plasma.py）。
 * カメラの向きを使うほかの描画（昼寝の Z・エコーセンチネルの斬撃・人工の空の歩行の揺れ）も、同じ取り違えがないかを見る。
 * 体と名札は、カメラブロックの映像（monitor-*.png）でも撮る。撮影は向きを自分で渡すので、画面とは別に取り違えうる。
 */
@Mod.EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
public final class PlasmaReview {
    private static final String OUT = System.getProperty("singulo.plasmaReview");
    private static final Vec3 AT = new Vec3(0.5, 160, 10.5);

    private enum Subject {
        NONE, BOMB, OPENING, OPEN, COLLAPSE, BURST, AWAKE, NAP, SLASH;
        int age() {
            return switch (this) { case OPENING -> 5; case OPEN -> 60; case COLLAPSE -> 110; case BURST -> MicroBlackHole.LIFE; default -> 40; };
        }
        boolean body() { return ordinal() >= AWAKE.ordinal(); }
    }

    /** 爆弾を正面・画面の端・真後ろに見る向き。 */
    private enum View {
        FRONT(0, 0), CORNER(24, 14), BEHIND(180, 0), BEHIND_CORNER(204, 14);
        final float yaw, pitch;
        View(float yaw, float pitch) { this.yaw = yaw; this.pitch = pitch; }
    }

    private record Shot(View view, Subject subject) {
        String file() { return (view + "-" + subject + ".png").toLowerCase(Locale.ROOT); }
    }

    private static final List<Shot> SHOTS = new ArrayList<>();
    static {
        for (View view : View.values())
            for (Subject subject : Subject.values()) if (view == View.FRONT || !subject.body()) SHOTS.add(new Shot(view, subject));
    }

    private static final StringBuilder POSITIONS = new StringBuilder("file\tx\ty\tw\tsway\n");
    private static int index, settle = -120, elapsed;
    private static boolean placed, ready;
    private static Entity entity;

    private static Entity body(Minecraft mc, Subject subject) {
        LivingEntity body = subject == Subject.SLASH
                ? new EchoSentinel(SinguloEntities.ECHO_SENTINEL.get(), mc.level) {
                    @Override public void tick() {}
                    @Override public float emergeProgress(float pt) { return 1; }
                    @Override public float deathProgress(float pt) { return (ROUGE_SLASH_TICK + 5F) / DEATH_TICKS; }
                    @Override public boolean rougeMemoryAwarded() { return true; }
                }
                : new BladeAndroid(SinguloEntities.BLADE_ANDROID.get(), mc.level) {
                    @Override public void tick() {}
                    @Override public boolean printed() { return true; }
                    @Override public boolean dozing() { return subject == Subject.NAP; }
                };
        body.yBodyRot = body.yBodyRotO = body.yHeadRot = body.yHeadRotO = 180;
        body.setCustomName(Component.literal("Name tag"));
        body.setCustomNameVisible(true);
        return body;
    }

    /** 歩行の揺れを打ち消す回転が、実際の視点の行列から求めたもの（V⁻¹ B V）とどれだけ違うか。 */
    private static double swayError(Minecraft mc) throws Exception {
        var player = mc.player;
        float bob = player.bob, oBob = player.oBob, walk = player.walkDist, walkO = player.walkDistO;
        boolean wanted = mc.options.bobView().get();
        try {
            mc.options.bobView().set(true);
            player.bob = player.oBob = 0.1F;
            player.walkDist = player.walkDistO = 3.3F;
            var panel = new SkyPanelView();
            panel.eye();
            var field = SkyPanelView.class.getDeclaredField("rotation");
            field.setAccessible(true);
            var pose = new PoseStack();
            ((GameRendererAccessor) mc.gameRenderer).singulo$bobView(pose, mc.getFrameTime());
            var view = GravitationalLensing.view();
            var want = new Matrix4f(view).invert().mul(pose.last().pose()).mul(view);
            var got = (Matrix4f) field.get(panel);
            return got.sub(want, new Matrix4f()).getTranslation(new Vector3f()).length() + got.getUnnormalizedRotation(new Quaternionf())
                    .difference(want.getUnnormalizedRotation(new Quaternionf())).angle();
        } finally {
            mc.options.bobView().set(wanted);
            player.bob = bob; player.oBob = oBob; player.walkDist = walk; player.walkDistO = walkO;
        }
    }

    private static void place(Minecraft mc, Shot shot) {
        BlackHoleBombFx.clear();
        if (entity != null) entity.discard();
        entity = null;
        if (shot.subject == Subject.NONE) return;
        entity = shot.subject.body() ? body(mc, shot.subject) : shot.subject == Subject.BOMB
                ? new BlackHoleBomb(SinguloEntities.BLACK_HOLE_BOMB.get(), mc.level) { @Override public void tick() {} }
                : new MicroBlackHole(SinguloEntities.MICRO_BLACK_HOLE.get(), mc.level) { @Override public void tick() {} };
        entity.setId(-59301);
        Vec3 at = shot.subject.body() ? new Vec3(0.5, 158.3, 5) : AT.subtract(0, shot.subject == Subject.BOMB ? entity.getBbHeight() / 2 : 0, 0);
        entity.moveTo(at.x, at.y, at.z, 0, 0);
        entity.xOld = entity.xo = at.x; entity.yOld = entity.yo = at.y; entity.zOld = entity.zo = at.z;
        entity.tickCount = shot.subject.age();
        mc.level.putNonPlayerEntity(entity.getId(), entity);
        // 寿命で閉じた所からの爆発は、消えたのを見て始まる
        if (shot.subject == Subject.BURST) entity.discard();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) throws Exception {
        if (OUT == null || event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (++elapsed > 4000) throw new AssertionError("Stalled at " + index);
        if (mc.player == null || mc.level == null || mc.getOverlay() != null || mc.getSingleplayerServer() == null) return;
        if (!ready) {
            ready = true;
            mc.options.fov().set(70);
            ClientConfig.SCREEN_SHAKE.set(0.0);             // 揺れると、空の星の位置が変わる
            mc.options.cloudStatus().set(CloudStatus.OFF);
            mc.options.hideGui = true;
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                var level = server.overworld();
                var player = server.getPlayerList().getPlayer(mc.player.getUUID());
                level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
                level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
                level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
                level.setDayTime(18000);
                level.setWeatherParameters(100000, 0, false, false);
                player.setGameMode(GameType.SPECTATOR);
                player.teleportTo(level, 0.5, 160 - player.getEyeHeight(), 0.5, 0, 0);
            });
        }
        mc.setScreen(null);
        Shot shot = SHOTS.get(index);
        mc.player.setYRot(shot.view.yaw);
        mc.player.setXRot(shot.view.pitch);
        mc.level.setGameTime(1000);
        if (++settle < 0) return;
        if (!placed) {
            placed = true;
            settle = 0;
            place(mc, shot);
        }
        if (entity != null) entity.tickCount = shot.subject.age();
        if (settle < 5) return;
        mc.particleEngine.setLevel(mc.level);              // 火花の粒は飛び散るので、写さない
        capture(mc, shot);
        placed = false;
        settle = 0;
        if (++index == SHOTS.size()) {
            Files.writeString(Path.of(OUT, "positions.tsv"), POSITIONS);
            Singulo.LOGGER.info("SINGULO_PLASMA_REVIEW_COMPLETE {}", index);
            mc.stop();
        }
    }

    private static void capture(Minecraft mc, Shot shot) throws Exception {
        mc.getMainRenderTarget().bindWrite(true);
        mc.gameRenderer.renderLevel(1, System.nanoTime(), new PoseStack());
        Path file = Path.of(OUT, shot.file());
        Files.createDirectories(file.getParent());
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(file);
        }
        if (shot.view == View.FRONT && shot.subject.body()) {
            monitor(mc, shot.subject.name());
            if (shot.subject == Subject.AWAKE) {
                mc.options.hideGui = false;                // 名札は、画面の表示を隠している間は出ない
                monitor(mc, "name");
                mc.options.hideGui = true;
            }
        }
        // 描画の行列は使わず、カメラの3つの向き（本体のもの）と視野角だけから位置を求める
        var camera = mc.gameRenderer.getMainCamera();
        Vec3 d = AT.subtract(camera.getPosition());
        double x = -d.dot(new Vec3(camera.getLeftVector())), y = d.dot(new Vec3(camera.getUpVector())), z = d.dot(new Vec3(camera.getLookVector()));
        double k = 1 / Math.tan(Math.toRadians(35)), aspect = mc.getWindow().getWidth() / (double) mc.getWindow().getHeight();
        POSITIONS.append(shot.file()).append(String.format(Locale.ROOT, "\t%.4f\t%.4f\t%.3f\t%.5f%n",
                0.5 + x * k / aspect / z / 2, 0.5 - y * k / z / 2, z, swayError(mc)));
    }

    /** 同じ体を、プレイヤーと同じ所から南を向いた監視カメラで撮る。 */
    private static void monitor(Minecraft mc, String name) throws Exception {
        var pos = new BlockPos(0, 160, 0);
        var camera = new CameraBlockEntity(pos, SinguloBlocks.SECURITY_CAMERA.get().defaultBlockState().setValue(CameraBlock.FACING, Direction.SOUTH));
        try (var terrain = new CameraTerrain(mc.level, pos); var capture = new CameraCapture(false, CameraProjection.SIZE);
             var output = new DynamicTexture(CameraFeeds.WIDTH, CameraFeeds.HEIGHT, false)) {
            terrain.update(1, Long.MAX_VALUE);
            capture.capture(camera, terrain, 0, 0, null, output, 0);
            output.bind();
            output.getPixels().downloadTexture(0, true);
            output.getPixels().writeToFile(Path.of(OUT, "monitor-" + name.toLowerCase(Locale.ROOT) + ".png"));
        }
        mc.getMainRenderTarget().bindWrite(true);
    }
}
