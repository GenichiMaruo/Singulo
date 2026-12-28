package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.generated.ClientConfig;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.ruin.LastArchivist;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.function.Function;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** 空を背にしたボスと雲の前後。同じ景色を、ボスの有無と雲の有無の組で撮る（調べるのは check_boss_clouds.py）。 */
@EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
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
        WARDEN(level -> SinguloEntities.HORIZON_WARDEN.get().create(level, EntitySpawnReason.COMMAND), false),
        ABOVE(level -> archivist(level, 3), true);

        final Function<Level, Entity> make;
        final boolean above;

        Subject(Function<Level, Entity> make, boolean above) {
            this.make = make;
            this.above = above;
        }
    }

    private record Shot(boolean night, GraphicsPreset mode, boolean lens, Subject subject, boolean clouds) {
        String file() {
            return String.format(Locale.ROOT, "%s-%s-%s-%s-%s.png", night ? "night" : "day", mode.name(), lens ? "lens" : "plain", subject,
                    clouds ? "clouds" : "clear").toLowerCase(Locale.ROOT);
        }
    }

    private static final java.util.List<Shot> SHOTS = new java.util.ArrayList<>();
    static {
        for (boolean night : new boolean[] {false, true})
            for (GraphicsPreset mode : new GraphicsPreset[] {GraphicsPreset.FAST, GraphicsPreset.FANCY, GraphicsPreset.FABULOUS})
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
            boss.snapTo(0.5, y, z, 180, 0);
            boss.xOld = boss.xo = 0.5; boss.yOld = boss.yo = y; boss.zOld = boss.zo = z;
            if (boss instanceof net.minecraft.world.entity.LivingEntity living) living.yBodyRot = living.yBodyRotO = living.yHeadRot = living.yHeadRotO = 180;
            mc.level.addEntity(boss);
            boss.tickCount = 80;
        }
        Shot before = index == 0 ? null : SHOTS.get(index - 1);
        ClientConfig.GRAVITATIONAL_LENSING.set(shot.lens);
        if (before == null || before.mode != shot.mode) {
            mc.options.graphicsPreset().set(shot.mode);
            mc.options.improvedTransparency().set(shot.mode == GraphicsPreset.FABULOUS);
            mc.options.fov().set(70);
            mc.levelRenderer.allChanged();
        }
        mc.options.cloudStatus().set(shot.clouds ? CloudStatus.FANCY : CloudStatus.OFF);     // 画質の設定が雲も変えるので、あとで
        boolean first = before == null, time = first || before.night != shot.night;
        settle = first ? -100 : time ? -50 : before.mode != shot.mode ? -20 : 0;
        if (!time) return;
        var server = mc.getSingleplayerServer();
        server.execute(() -> {
            var level = server.overworld();
            var player = server.getPlayerList().getPlayer(mc.player.getUUID());
            level.getGameRules().set(GameRules.ADVANCE_TIME, false, server);
            level.getGameRules().set(GameRules.ADVANCE_WEATHER, false, server);
            level.getGameRules().set(GameRules.SPAWN_MOBS, false, server);
            server.clockManager().setTotalTicks(level.dimensionType().defaultClock().orElseThrow(), shot.night ? 18000 : 6000);
            server.setWeatherParameters(100000, 0, false, false);
            player.setGameMode(GameType.SPECTATOR);
            player.teleportTo(level, 0.5, 160 - player.getEyeHeight(), 0.5, java.util.Set.of(), 0, PITCH, false);
        });
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) throws Exception {
        if (OUT == null) return;
        var mc = Minecraft.getInstance();
        if (++elapsed > 6000) throw new AssertionError("Stalled at " + index);
        if (mc.player == null || mc.level == null || mc.getOverlay() != null || mc.getSingleplayerServer() == null) return;
        // ボスの動きを止める（同じ景色どうしを比べる。雲の流れは freezeClouds で止める）
        mc.level.tickRateManager().setFrozen(true);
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
        settle++;
    }

    /** 26.1.2 の雲は、ワールドの時刻で流れる。 */
    @SubscribeEvent
    public static void freezeClouds(RenderFrameEvent.Pre event) {
        var level = Minecraft.getInstance().level;
        if (OUT != null && level != null) level.getLevelData().setGameTime(CLOUD_TICKS);
    }

    private static boolean separateTargets;

    /** 半透明の描き先は、描いている間だけある。 */
    @SubscribeEvent
    public static void pipeline(RenderLevelStageEvent.AfterOpaqueFeatures event) {
        separateTargets = Minecraft.getInstance().levelRenderer.getTranslucentTarget() != null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(RenderLevelStageEvent.AfterLevel event) throws Exception {
        if (OUT == null || !placed || captured || settle < 4) return;
        var mc = Minecraft.getInstance();
        Shot shot = SHOTS.get(index);
        if (separateTargets != (shot.mode == GraphicsPreset.FABULOUS)) {
            throw new AssertionError("Inactive graphics pipeline " + shot);
        }
        Path file = Path.of(OUT, shot.file());
        Files.createDirectories(file.getParent());
        try (var screenshot = ReviewScreenshot.take(mc.getMainRenderTarget())) {
            screenshot.writeToFile(file);
        }
        captured = true;
    }
}
