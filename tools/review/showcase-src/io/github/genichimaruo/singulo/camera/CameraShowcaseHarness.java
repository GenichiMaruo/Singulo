package io.github.genichimaruo.singulo.camera;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.CameraScenery;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** 0.30.0 の展示。showcase.gradle が新しく用意した平坦なセーブだけに一度建設する。 */
@EventBusSubscriber(modid = Singulo.MODID)
public final class CameraShowcaseHarness {
    private static final String WORLD = System.getProperty("singulo.cameraShowcase.world");
    private static final boolean BUILD_ONLY = Boolean.getBoolean("singulo.cameraShowcase.build");
    private static final BlockPos SPAWN = new BlockPos(0, -59, 6);
    private static final float NORTH = 180.0F;
    private static final ChunkPos CENTER = new ChunkPos(0, 0);
    private static final TicketType<ChunkPos> EXHIBITS = TicketType.create("singulo_camera_showcase",
            Comparator.comparingLong(ChunkPos::toLong), 240);
    private static ServerPlayer pending;
    private static int verifyIn;

    private CameraShowcaseHarness() {}

    private static boolean showcase(MinecraftServer server) {
        Path root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        return WORLD != null && root.getFileName().toString().equals("Singulo-0.30.0-Showcase")
                && root.equals(Path.of(WORLD).toAbsolutePath().normalize());
    }

    private static Path marker(MinecraftServer server, String exhibit) {
        return server.getWorldPath(LevelResource.ROOT).resolve("singulo_showcase_0_30_0_" + exhibit + ".txt");
    }

    private static void mark(MinecraftServer server, String exhibit) {
        try {
            Files.writeString(marker(server, exhibit), "done\n", StandardOpenOption.CREATE_NEW);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not record showcase exhibit " + exhibit, e);
        }
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        pending = null;
        verifyIn = 0;
        if (!BUILD_ONLY) return;
        MinecraftServer server = event.getServer();
        if (!showcase(server)) throw new IllegalStateException("Unexpected camera showcase directory");
        if (!build(server)) {
            Singulo.LOGGER.info("CAMERA_SHOWCASE_ALREADY_BUILT");
            server.halt(false);
        }
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!BUILD_ONLY && event.getEntity() instanceof ServerPlayer player && showcase(player.server)
                && player.server.isSingleplayerOwner(player.getGameProfile())) pending = player;
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (pending == null && verifyIn == 0) return;
        var server = event.getServer();
        if (!showcase(server)) return;
        if (pending != null && pending.server == server && pending.isAlive()) {
            ServerPlayer player = pending;
            pending = null;
            boolean fresh = build(server);
            // 通常起動で入室済みなら、そのときに保存された位置・ゲームモードを優先する。
            if ((fresh || Files.exists(marker(server, "ready"))) && !Files.exists(marker(server, "player"))
                    && server.getWorldData().getLoadedPlayerTag() == null) {
                player.setGameMode(GameType.CREATIVE);
                player.teleportTo(server.overworld(), 0.5, SPAWN.getY(), 6.5, NORTH, 0);
                mark(server, "player");
            }
        }
        if (verifyIn > 0 && --verifyIn == 0) {
            ServerLevel level = server.overworld();
            CameraShowcase.verify(level);
            level.getChunkSource().removeRegionTicket(EXHIBITS, CENTER, 4, CENTER, true);
            if (BUILD_ONLY) prepareDevPlayer(server);
            server.saveEverything(false, true, true);
            mark(server, "ready");
            Singulo.LOGGER.info("CAMERA_SHOWCASE_READY");
            if (BUILD_ONLY) server.halt(false);
        }
    }

    private static boolean build(MinecraftServer server) {
        if (Files.exists(marker(server, "ready"))) return false;
        if (!Files.isRegularFile(marker(server, "seed")) || Files.exists(marker(server, "started"))) {
            throw new IllegalStateException("Camera showcase requires a fresh seed. Existing or partial exhibits are preserved.");
        }
        ServerLevel level = server.overworld();
        // 展示全体を先に検査して、地面を含めてプレイヤーの編集箇所を上書きしない。
        for (BlockPos pos : BlockPos.betweenClosed(-24, -61, -31, 24, -61, 20)) {
            if (!level.getBlockState(pos).is(Blocks.GRASS_BLOCK) || !level.getBlockState(pos.below()).is(Blocks.DIRT)
                    || level.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ()) != -60) {
                throw new IllegalStateException("Camera showcase requires untouched superflat terrain at " + pos);
            }
        }
        mark(server, "started");
        var rules = level.getGameRules();
        rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0, server);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        server.setDefaultGameType(GameType.CREATIVE);
        server.setDifficulty(Difficulty.PEACEFUL, true);
        level.setWeatherParameters(120000, 0, false, false);
        level.setDayTime(6000);
        level.setDefaultSpawnPos(SPAWN, NORTH);
        level.getChunkSource().addRegionTicket(EXHIBITS, CENTER, 4, CENTER, true);
        CameraShowcase.platform(level);
        mark(server, "platform");
        CameraShowcase.cameras(level);
        mark(server, "cameras");
        CameraShowcase.monitors(level);
        mark(server, "monitors");
        CameraShowcase.projection(level);
        mark(server, "projection");
        CameraShowcase.panels(level);
        mark(server, "panels");
        CameraShowcase.acoustic(level);
        mark(server, "acoustic");
        CameraScenery.build(level);
        mark(server, "scenery");
        verifyIn = 80; // 受電器が接続を調べ、人工空パネルが点灯するのを待つ。
        return true;
    }

    /** 通常の runClient でも初回に北を向くよう、初期角度を 0 にするバニラの新規参加処理に備える。 */
    private static void prepareDevPlayer(MinecraftServer server) {
        var profile = new GameProfile(UUIDUtil.createOfflinePlayerUUID("Dev"), "Dev");
        Path path = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(profile.getId() + ".dat");
        if (Files.exists(path)) return;
        var player = new ServerPlayer(server, server.overworld(), profile, ClientInformation.createDefault());
        player.loadGameTypes(null);
        player.moveTo(0.5, SPAWN.getY(), 6.5, NORTH, 0);
        try (var out = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW)) {
            NbtIo.writeCompressed(player.saveWithoutId(new CompoundTag()), out);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not prepare camera showcase spawn", e);
        }
    }
}
