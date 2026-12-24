package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/**
 * The first-person hand must stay visible whatever android is on screen. Each android type stands to the left of the view while
 * the empty hand is drawn at the lower right; the hand area of every finished frame is compared with a frame without androids.
 */
@EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
public final class HandReviewHarness {
    private static final String OUTPUT = System.getProperty("singulo.handReviewOutput");
    private static final List<GraphicsPreset> MODES = Arrays.stream(System.getProperty("singulo.handReviewGraphics", "fancy,fabulous").split(","))
            .map(s -> GraphicsPreset.valueOf(s.trim().toUpperCase(Locale.ROOT))).distinct().toList();
    private static final AABB SCENE = new AABB(-8, 178, -8, 9, 187, 9);
    private static final List<Supplier<? extends EntityType<? extends RuinAndroid>>> KINDS = new ArrayList<>();
    /** 腕が見えているとみなす、色のある画素の数の割合（アンドロイドなしのときと比べて）。 */
    private static final double MIN_HAND = 0.8;

    static {
        KINDS.add(null);   // 比べるもと（アンドロイドなし）
        KINDS.add(SinguloEntities.BLADE_ANDROID);
        KINDS.add(SinguloEntities.WHIP_ANDROID);
        KINDS.add(SinguloEntities.SABER_ANDROID);
        KINDS.add(SinguloEntities.AXE_ANDROID);
        KINDS.add(SinguloEntities.BIT_ANDROID);
        KINDS.add(SinguloEntities.GUNNER_ANDROID);
        KINDS.add(SinguloEntities.KATANA_ANDROID);
        KINDS.add(SinguloEntities.SPARK_ANDROID);
        KINDS.add(SinguloEntities.SHIFT_ANDROID);
        KINDS.add(SinguloEntities.MEDIC_ANDROID);
        KINDS.add(SinguloEntities.SCYTHE_ANDROID);
        KINDS.add(null);   // 最後にもう一度なし（状態が後に残らないか）
    }

    private static int step, settled, elapsed;
    private static boolean requested, captured, capturing;
    private static volatile boolean ready;
    private static int baseline = -1;
    private static final List<String> failures = new ArrayList<>();

    private static GraphicsPreset mode() { return MODES.get(step / KINDS.size()); }
    private static int kindIndex() { return step % KINDS.size(); }

    private static String kindName() {
        var k = KINDS.get(kindIndex());
        return k == null ? (kindIndex() == 0 ? "none" : "none-after") : EntityType.getKey(k.get()).getPath();
    }

    private static void prepare(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        ServerLevel level = server.overworld();
        var player = server.getPlayerList().getPlayer(mc.player.getUUID());
        if (step == 0) {
            level.getGameRules().set(GameRules.ADVANCE_TIME, false, server);
            level.getGameRules().set(GameRules.ADVANCE_WEATHER, false, server);
            level.getGameRules().set(GameRules.SPAWN_MOBS, false, server);
            server.clockManager().setTotalTicks(level.dimensionType().defaultClock().orElseThrow(), 6000);
            level.resetWeatherCycle();
            for (var p : BlockPos.betweenClosed(-6, 179, -7, 6, 179, 8)) level.setBlockAndUpdate(p, Blocks.GRAY_CONCRETE.defaultBlockState());
            for (var p : BlockPos.betweenClosed(-6, 180, 8, 6, 186, 8)) level.setBlockAndUpdate(p, Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
        }
        for (var old : level.getEntitiesOfClass(RuinAndroid.class, SCENE)) old.discard();
        var kind = KINDS.get(kindIndex());
        if (kind != null) {
            RuinAndroid a = kind.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            a.snapTo(2.4, 180, 2.5, 160, 0);
            a.setNoAi(true);
            a.setPersistenceRequired();
            a.setSilent(true);
            level.addFreshEntity(a);
        }
        player.setGameMode(GameType.CREATIVE);
        player.getInventory().clearContent();
        player.teleportTo(level, 0.5, 180, -1.5, java.util.Set.of(), 0, 0, false);
        ready = true;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) throws Exception {
        if (OUTPUT == null) return;
        var mc = Minecraft.getInstance();
        if (++elapsed > 12000) throw new AssertionError("Hand review timed out at step " + step);
        if (mc.player == null || mc.level == null || mc.getOverlay() != null || mc.getSingleplayerServer() == null) return;
        if (captured) {
            captured = ready = requested = false;
            settled = 0;
            if (++step == KINDS.size() * MODES.size()) {
                if (!failures.isEmpty()) {
                    Singulo.LOGGER.error("SINGULO_HAND_REVIEW_FAILED {}", failures);
                } else {
                    Singulo.LOGGER.info("SINGULO_HAND_REVIEW_COMPLETE {}", step);
                }
                mc.stop();
                return;
            }
        }
        if (!requested) {
            requested = true;
            if (kindIndex() == 0) {
                mc.options.graphicsPreset().set(mode());
                mc.options.improvedTransparency().set(mode() == GraphicsPreset.FABULOUS);
                mc.options.fov().set(70);
                mc.levelRenderer.allChanged();
                baseline = -1;
            }
            mc.getSingleplayerServer().execute(() -> prepare(mc));
            return;
        }
        if (!ready) return;
        mc.setScreen(null);
        mc.options.hideGui = false;
        mc.player.setYRot(0);
        mc.player.setXRot(10);
        mc.player.setDeltaMovement(Vec3.ZERO);
        int want = KINDS.get(kindIndex()) == null ? 0 : 1;
        if (mc.level.getEntitiesOfClass(RuinAndroid.class, SCENE).size() == want) settled++;
    }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Post event) throws Exception {
        if (OUTPUT == null || !ready || captured || capturing || settled < (kindIndex() == 0 ? 80 : 30)) return;
        var mc = Minecraft.getInstance();
        Path dir = Path.of(OUTPUT);
        Files.createDirectories(dir);
        String name = mode().name().toLowerCase(Locale.ROOT) + "-" + String.format(Locale.ROOT, "%02d", kindIndex()) + "-" + kindName() + ".png";
        capturing = true;
        Screenshot.takeScreenshot(mc.getMainRenderTarget(), shot -> {
            try (shot) {
                int hand = handArea(shot);
                if (baseline < 0) {
                    if (hand < 2000) throw new AssertionError("No first-person arm in the reference frame: " + hand);
                    baseline = hand;
                } else {
                    double ratio = hand / (double) baseline;
                    Singulo.LOGGER.info("SINGULO_HAND_REVIEW {} {} hand={}", mode(), kindName(), String.format(Locale.ROOT, "%.2f", ratio));
                    if (ratio < MIN_HAND) failures.add(mode() + ":" + kindName() + ":" + String.format(Locale.ROOT, "%.2f", ratio));
                }
                shot.writeToFile(dir.resolve(name));
                mc.execute(() -> {
                    capturing = false;
                    captured = true;
                });
            } catch (java.io.IOException error) {
                mc.execute(() -> { throw new java.io.UncheckedIOException(error); });
            }
        });
    }

    /** 右下（腕が描かれるところ）の、色のある画素（肌と袖。床と壁は灰色）の数。ホットバーの下の段は入れない。 */
    private static int handArea(NativeImage shot) {
        int w = shot.getWidth(), h = shot.getHeight();
        int count = 0;
        for (int y = (int) (h * 0.55); y < (int) (h * 0.93); y++) {
            for (int x = (int) (w * 0.66); x < w; x++) {
                int c = shot.getPixel(x, y);
                int r = c & 0xFF, g = c >> 8 & 0xFF, b = c >> 16 & 0xFF;
                if (Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) > 40) count++;
            }
        }
        return count;
    }
}
