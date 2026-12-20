package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.android.AndroidFabricatorBlockEntity;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroidKind;
import io.github.genichimaruo.singulo.client.BladeRenderer;
import io.github.genichimaruo.singulo.client.RuinVariantRenderer;
import java.io.IOException;
import java.nio.file.Files;
import java.util.EnumMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import org.slf4j.LoggerFactory;

/** Client-only fixture: places genuine runtime fabricators, never registers or summons an Android. */
public final class ClientRuinProbe {
    private static final String WORLD = "singulo-ruin-client-probe";
    private static final String IMAGE = "singulo-ruin-fabricators.png";
    private static final AABB AREA = new AABB(-7, 79, -4, 7, 85, 10);
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(ClientRuinProbe.class);
    private enum Stage { TITLE, JOIN, PRINTING, FRAME, LEAVING, REJOIN, VERIFY }
    private Stage stage = Stage.TITLE;
    private int age;
    private CompletableFuture<Void> serverCheck;
    private final CompletableFuture<EnumMap<RuinAndroidKind, UUID>> spawned = new CompletableFuture<>();
    private final EnumMap<RuinAndroidKind, UUID> first = new EnumMap<>(RuinAndroidKind.class);
    private boolean equipped;

    public ClientRuinProbe() {
        ServerTickEvents.END_WORLD_TICK.register(level -> {
            if (!equipped || spawned.isDone() || !level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) return;
            for (RuinAndroid android : level.getEntitiesOfClass(RuinAndroid.class, AREA)) {
                if (first.putIfAbsent(android.kind(), android.getUUID()) == null) {
                    // Keep the first genuine printed mob in camera view; don't change printing.
                    android.setNoAi(true);
                    android.setYRot(0);
                    android.setYBodyRot(0);
                    android.setYHeadRot(0);
                }
            }
            if (first.size() != RuinAndroidKind.values().length) return;
            for (UUID id : first.values()) {
                if (!(level.getEntity(id) instanceof RuinAndroid android) || !android.printed()) return;
            }
            spawned.complete(new EnumMap<>(first));
        });
    }

    public void tick(Minecraft client) {
        if (stage != Stage.LEAVING && ++age > 1200) throw new IllegalStateException("Ruin client probe timed out at " + stage);
        switch (stage) {
            case TITLE -> {
                if (!(client.screen instanceof TitleScreen title) || client.getOverlay() != null || age < 60) return;
                require(!client.getLevelSource().levelExists(WORLD), "Ruin probe requires a new disposable world");
                try { Files.deleteIfExists(image(client)); }
                catch (IOException error) { throw new IllegalStateException("Cannot remove stale probe screenshot", error); }
                advance(Stage.JOIN);
                client.createWorldOpenFlows().createFreshLevel(WORLD,
                        new LevelSettings(WORLD, GameType.SURVIVAL, false, Difficulty.NORMAL,
                                true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(231L, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), title);
            }
            case JOIN -> {
                if (!inWorld(client)) return;
                var server = client.getSingleplayerServer();
                serverCheck = server.submit(() -> setup(server.overworld()));
                advance(Stage.PRINTING);
            }
            case PRINTING -> {
                if (!serverCheck.isDone()) return;
                serverCheck.join();
                if (!spawned.isDone()) return;
                var seen = new EnumMap<RuinAndroidKind, RuinAndroid>(RuinAndroidKind.class);
                for (var entity : client.level.entitiesForRendering()) {
                    if (entity instanceof RuinAndroid android && android.getUUID().equals(spawned.join().get(android.kind()))
                            && android.printed()) seen.put(android.kind(), android);
                }
                if (seen.size() != RuinAndroidKind.values().length) return;
                for (var entry : seen.entrySet()) {
                    var entity = entry.getValue();
                    require(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).equals(entry.getKey().entityId),
                            "Unexpected runtime entity ID");
                    Object renderer = client.getEntityRenderDispatcher().getRenderer(entity);
                    require(entry.getKey() == RuinAndroidKind.BLADE ? renderer instanceof BladeRenderer
                            : renderer instanceof RuinVariantRenderer<?>, "Unexpected runtime renderer for " + entry.getKey());
                }
                advance(Stage.FRAME);
            }
            case FRAME -> {
                if (age == 10) Screenshot.grab(client.gameDirectory, IMAGE, client.getMainRenderTarget(),
                        status -> LOG.info("Ruin probe screenshot: {}", status.getString()));
                if (!readable(client)) return;
                leave(client);
                advance(Stage.REJOIN);
            }
            case LEAVING -> { /* Vanilla can render additional frames during shutdown. */ }
            case REJOIN -> {
                if (client.level == null) {
                    if (age == 20) client.createWorldOpenFlows().openWorld(WORLD,
                            () -> { throw new IllegalStateException("Could not reopen ruin probe world"); });
                    return;
                }
                if (!inWorld(client) || client.player.getY() < 79.0) return;
                var server = client.getSingleplayerServer();
                serverCheck = server.submit(() -> verifyReopen(server.overworld()));
                advance(Stage.VERIFY);
            }
            case VERIFY -> {
                if (!serverCheck.isDone()) return;
                serverCheck.join();
                leave(client);
                LOG.info("SINGULO_FABRIC_CLIENT_RUIN_OK three runtime fabricators printed original variants; screenshot and same-world reopen");
                client.stop();
            }
        }
    }

    private void setup(ServerLevel level) {
        require(level.getDifficulty() != Difficulty.PEACEFUL, "Hostile Androids require normal difficulty");
        var player = level.players().getFirst();
        require(!player.isCreative() && !player.isSpectator(), "Fabricator requires a Survival player");
        player.setInvulnerable(true);
        for (int x = -7; x <= 7; ++x) {
            for (int z = -4; z <= 10; ++z) level.setBlockAndUpdate(new BlockPos(x, 79, z), Blocks.STONE.defaultBlockState());
        }
        var block = BuiltInRegistries.BLOCK.get(SinguloFabric.id("ruin_android_fabricator"));
        require(!block.defaultBlockState().isAir(), "Fabricator missing from normal runtime registry");
        for (RuinAndroidKind kind : RuinAndroidKind.values()) {
            var pos = station(kind);
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            fabricator(level, kind).setKind(kind);
        }
        player.connection.teleport(0.5, 80, 8.5, 180, 1);
        equipped = true;
    }

    private void verifyReopen(ServerLevel level) {
        for (var entry : spawned.join().entrySet()) {
            require(fabricator(level, entry.getKey()).kind() == entry.getKey(), "Fabricator type did not persist");
            require(level.getEntity(entry.getValue()) instanceof RuinAndroid android && android.kind() == entry.getKey()
                    && android.printed(), "Printed Android did not persist: " + entry.getKey());
        }
    }

    private static AndroidFabricatorBlockEntity fabricator(ServerLevel level, RuinAndroidKind kind) {
        if (level.getBlockEntity(station(kind)) instanceof AndroidFabricatorBlockEntity fabricator) return fabricator;
        throw new IllegalStateException("Ordinary runtime did not create fabricator for " + kind);
    }

    private static BlockPos station(RuinAndroidKind kind) { return new BlockPos((kind.ordinal() - 1) * 3, 80, 0); }

    private static boolean inWorld(Minecraft client) {
        return client.level != null && client.player != null && client.getSingleplayerServer() != null
                && client.screen == null && client.getOverlay() == null;
    }

    private void leave(Minecraft client) {
        advance(Stage.LEAVING);
        client.level.disconnect();
        client.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")));
        client.setScreen(new TitleScreen());
    }

    private void advance(Stage next) { stage = next; age = 0; }

    private static java.nio.file.Path image(Minecraft client) {
        return client.gameDirectory.toPath().resolve("screenshots").resolve(IMAGE);
    }

    private static boolean readable(Minecraft client) {
        try {
            var path = image(client);
            var frame = Files.isRegularFile(path) ? ImageIO.read(path.toFile()) : null;
            return frame != null && frame.getWidth() >= 640 && frame.getHeight() >= 360;
        } catch (IOException incomplete) {
            return false;
        }
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalStateException(message);
    }
}
