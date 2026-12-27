package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.generated.ClientConfig;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.ruin.LastArchivist;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.function.Function;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 空を背にしたボスと雲の前後。同じ景色を、ボスの有無と雲の有無の組で撮る（調べるのは check_boss_clouds.py）。 */
@Mod.EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
public final class BossCloudsReview {
    private static final String OUT = System.getProperty("singulo.bossClouds");

    /** 見上げる先いちめんに雲が来る、雲の流れの位置。 */
    private static final int CLOUD_TICKS = 87800;
    private static final float PITCH = -40;

    /** 雲より手前（above が false）か、雲の上（true）に置くボス。 */
    private enum Subject {
        NONE(null, false),
        ARCHIVIST(level -> archivist(level, 1), false),
        TWILIGHT(level -> archivist(level, 2), false),
        FINALE(level -> archivist(level, 3), false),
        WARDEN(level -> SinguloEntities.HORIZON_WARDEN.get().create(level), false),
        ABOVE(level -> archivist(level, 3), true);

        final Function<Level, Entity> make;
        final boolean above;

        Subject(Function<Level, Entity> make, boolean above) {
            this.make = make;
            this.above = above;
        }
    }

    private record Shot(boolean night, GraphicsStatus mode, boolean lens, Subject subject, boolean clouds) {
        String file() {
            return String.format(Locale.ROOT, "%s-%s-%s-%s-%s.png", night ? "night" : "day", mode, lens ? "lens" : "plain", subject,
                    clouds ? "clouds" : "clear").toLowerCase(Locale.ROOT);
        }
    }

    private static final java.util.List<Shot> SHOTS = new java.util.ArrayList<>();
    static {
        for (boolean night : new boolean[] {false, true})
            for (GraphicsStatus mode : new GraphicsStatus[] {GraphicsStatus.FAST, GraphicsStatus.FANCY, GraphicsStatus.FABULOUS})
                for (boolean lens : new boolean[] {true, false})
                    for (Subject subject : night ? new Subject[] {Subject.NONE, Subject.ARCHIVIST} : Subject.values())   // 白い羽は夜の暗い雲で見る
                        for (boolean clouds : new boolean[] {true, false})
                            SHOTS.add(new Shot(night, mode, lens, subject, clouds));
    }

    private static int index, settle, elapsed;
    private static boolean placed, captured;
    private static Entity boss;

    private static LastArchivist archivist(Level level, int phase) {
        return new LastArchivist(SinguloEntities.LAST_ARCHIVIST.get(), level) {
            @Override public void tick() {}
            @Override public int phase() { return phase; }
        };
    }

    private static void place(Minecraft mc, Shot shot) {
        if (boss != null) boss.discard();
        boss = null;
        if (shot.subject.make != null) {
            boss = shot.subject.make.apply(mc.level);
            boss.setId(-59201);
            double y = shot.subject.above ? 200 : 164.5, z = shot.subject.above ? 45 : 8.5;
            boss.moveTo(0.5, y, z, 180, 0);
            boss.xOld = boss.xo = 0.5; boss.yOld = boss.yo = y; boss.zOld = boss.zo = z;
            if (boss instanceof net.minecraft.world.entity.LivingEntity living) living.yBodyRot = living.yBodyRotO = living.yHeadRot = living.yHeadRotO = 180;
            mc.level.putNonPlayerEntity(boss.getId(), boss);
            boss.tickCount = 80;
        }
        Shot before = index == 0 ? null : SHOTS.get(index - 1);
        ClientConfig.GRAVITATIONAL_LENSING.set(shot.lens);
        mc.options.cloudStatus().set(shot.clouds ? CloudStatus.FANCY : CloudStatus.OFF);
        if (before == null || before.mode != shot.mode) {
            mc.options.graphicsMode().set(shot.mode);
            mc.options.fov().set(70);
            mc.levelRenderer.allChanged();
        }
        boolean first = before == null, time = first || before.night != shot.night;
        settle = first ? -100 : time ? -50 : before.mode != shot.mode ? -20 : 0;
        if (!time) return;
        var server = mc.getSingleplayerServer();
        server.execute(() -> {
            var level = server.overworld();
            var player = server.getPlayerList().getPlayer(mc.player.getUUID());
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
            level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
            level.setDayTime(shot.night ? 18000 : 6000);
            level.setWeatherParameters(100000, 0, false, false);
            player.setGameMode(GameType.SPECTATOR);
            player.teleportTo(level, 0.5, 160 - player.getEyeHeight(), 0.5, 0, PITCH);
        });
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) throws Exception {
        if (OUT == null || event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (++elapsed > 6000) throw new AssertionError("Stalled at " + index);
        if (mc.player == null || mc.level == null || mc.getOverlay() != null || mc.getSingleplayerServer() == null) return;
        // 雲の流れとボスの動きを止める（同じ景色どうしを比べる）
        var ticks = LevelRenderer.class.getDeclaredField("ticks");
        ticks.setAccessible(true);
        ticks.setInt(mc.levelRenderer, CLOUD_TICKS);
        mc.level.setGameTime(1000);
        if (boss != null) {
            boss.setPos(boss.xo, boss.yo, boss.zo);
            boss.tickCount = 80;
        }
        if (captured) {
            captured = placed = false;
            if (++index == SHOTS.size()) {
                Singulo.LOGGER.info("SINGULO_BOSS_CLOUDS_COMPLETE {}", index);
                mc.stop();
                return;
            }
        }
        if (!placed) {
            placed = true;
            place(mc, SHOTS.get(index));
        }
        mc.setScreen(null);
        mc.options.hideGui = true;
        mc.player.setYRot(0);
        mc.player.setXRot(PITCH);
        if (++settle >= 4) capture(mc);
    }

    /** 1.20.1 には時間を止める機能がないので、tick の直後に、進み具合を 1 に固定した絵を自分で描く。 */
    private static void capture(Minecraft mc) throws Exception {
        Shot shot = SHOTS.get(index);
        if ((mc.levelRenderer.getTranslucentTarget() != null) != (shot.mode == GraphicsStatus.FABULOUS)) {
            throw new AssertionError("Inactive graphics pipeline " + shot);
        }
        mc.getMainRenderTarget().bindWrite(true);
        mc.gameRenderer.renderLevel(1, System.nanoTime(), new PoseStack());
        Path file = Path.of(OUT, shot.file());
        Files.createDirectories(file.getParent());
        try (var screenshot = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            screenshot.writeToFile(file);
        }
        captured = true;
    }
}
