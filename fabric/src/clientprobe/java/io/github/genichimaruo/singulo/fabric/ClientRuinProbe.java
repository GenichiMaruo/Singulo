package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.android.AndroidFabricatorBlockEntity;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroidKind;
import io.github.genichimaruo.singulo.android.RuinAndroidRegistration;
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

/** Graphical proof using either an untouched natural site or the separate all-variant fixture. */
public final class ClientRuinProbe {
    private static final boolean NATURAL = Boolean.getBoolean("singulo.fabric.naturalRuin");
    private static final String WORLD = NATURAL ? "singulo-natural-ruin-client-probe" : "singulo-ruin-client-probe";
    private static final String IMAGE = NATURAL ? "singulo-natural-fabricator.png" : "singulo-ruin-fabricators.png";
    private static final BlockPos NATURAL_STATION = new BlockPos(243, 91, -436);
    private static final int EXPECTED = NATURAL ? 1 : RuinAndroidKind.values().length;
    private static final AABB AREA = new AABB(-7, 79, -4, 7, 85, 10);
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(ClientRuinProbe.class);
    private enum Stage { TITLE, JOIN, PRINTING, FRAME, LEAVING, REJOIN, VERIFY }
    private Stage stage = Stage.TITLE;
    private int age;
    private CompletableFuture<?> serverCheck;
    private RuinAndroidKind naturalKind;
    private final CompletableFuture<EnumMap<RuinAndroidKind, UUID>> spawned = new CompletableFuture<>();
    private final EnumMap<RuinAndroidKind, UUID> first = new EnumMap<>(RuinAndroidKind.class);
    private boolean equipped;

    public ClientRuinProbe() {
        ServerTickEvents.END_WORLD_TICK.register(level -> {
            if (!equipped || spawned.isDone() || !level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) return;
            if (NATURAL && naturalKind == null) naturalKind = fabricator(level, NATURAL_STATION).kind();
            var searchArea = NATURAL ? new AABB(NATURAL_STATION).inflate(16) : AREA;
            for (RuinAndroid android : level.getEntitiesOfClass(RuinAndroid.class, searchArea)) {
                if (NATURAL && (!android.facilitySpawned() || !NATURAL_STATION.equals(android.home())
                        || android.kind() != naturalKind)) continue;
                if (first.putIfAbsent(android.kind(), android.getUUID()) == null && !NATURAL) {
                    // Keep the first genuine printed mob in camera view; don't change printing.
                    android.setNoAi(true);
                    android.setYRot(0);
                    android.setYBodyRot(0);
                    android.setYHeadRot(0);
                }
            }
            if (first.size() != EXPECTED) return;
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
                        new WorldOptions(NATURAL ? 284092L : 231L, NATURAL, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(NATURAL ? WorldPresets.NORMAL : WorldPresets.FLAT)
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
                if (seen.size() != EXPECTED) return;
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
                if (!inWorld(client)) return;
                var server = client.getSingleplayerServer();
                serverCheck = server.submit(() -> readyToVerifyReopen(server.overworld()));
                advance(Stage.VERIFY);
            }
            case VERIFY -> {
                if (!serverCheck.isDone()) return;
                if (!Boolean.TRUE.equals(serverCheck.join())) {
                    var server = client.getSingleplayerServer();
                    serverCheck = server.submit(() -> readyToVerifyReopen(server.overworld()));
                    return;
                }
                leave(client);
                if (NATURAL) LOG.info("SINGULO_FABRIC_CLIENT_NATURAL_RUIN_OK station {} kind {} kept printed UUID {} across reopen",
                        NATURAL_STATION.toShortString(), naturalKind, spawned.join().get(naturalKind));
                else LOG.info("SINGULO_FABRIC_CLIENT_RUIN_OK three runtime fabricators printed original variants; screenshot and same-world reopen");
                client.stop();
            }
        }
    }

    private void setup(ServerLevel level) {
        require(level.getDifficulty() != Difficulty.PEACEFUL, "Hostile Androids require normal difficulty");
        var player = level.players().getFirst();
        require(!player.isCreative() && !player.isSpectator(), "Fabricator requires a Survival player");
        player.setInvulnerable(true);
        if (NATURAL) {
            var be = fabricator(level, NATURAL_STATION);
            require(level.getBlockState(NATURAL_STATION).is(RuinAndroidRegistration.registered().fabricator()),
                    "The natural block is not the original runtime fabricator");
            require(be.alive() == 0, "Expected the unopened natural fabricator");
            // Vanilla floor and collision only: do not clear blocks or assign a variant.
            var standing = findStandingPosition(level, player);
            var dx = NATURAL_STATION.getX() + .5 - standing.x;
            var dz = NATURAL_STATION.getZ() + .5 - standing.z;
            var dy = NATURAL_STATION.getY() + 2.0 - standing.y - player.getEyeHeight();
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
            player.connection.teleport(standing.x, standing.y, standing.z, yaw, pitch);
            equipped = true;
            return;
        }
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

    private static net.minecraft.world.phys.Vec3 findStandingPosition(ServerLevel level,
            net.minecraft.server.level.ServerPlayer player) {
        for (int distance = 4; distance <= 10; distance++) {
            for (var direction : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                for (int dy : new int[]{0, 1, -1, 2, -2, 3, -3, 4, -4}) {
                    var feet = NATURAL_STATION.relative(direction, distance).offset(0, dy, 0);
                    var point = net.minecraft.world.phys.Vec3.atBottomCenterOf(feet);
                    var eye = point.add(0, player.getEyeHeight(), 0);
                    var target = net.minecraft.world.phys.Vec3.atCenterOf(NATURAL_STATION.above());
                    if (level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), net.minecraft.core.Direction.UP)
                            && level.noCollision(player, player.getBoundingBox().move(point.subtract(player.position())))
                            && level.clip(new net.minecraft.world.level.ClipContext(eye, target,
                                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                                    net.minecraft.world.level.ClipContext.Fluid.NONE, player)).getType()
                                    == net.minecraft.world.phys.HitResult.Type.MISS) return point;
                }
            }
        }
        throw new IllegalStateException("No natural standing position with a view of the print area");
    }

    private boolean readyToVerifyReopen(ServerLevel level) {
        for (var entry : spawned.join().entrySet()) {
            var pos = NATURAL ? NATURAL_STATION : station(entry.getKey());
            var entity = level.getEntity(entry.getValue());
            if (entity == null || level.getBlockEntity(pos) == null) return false;
            require(fabricator(level, pos).kind() == entry.getKey(), "Fabricator type did not persist");
            require(entity instanceof RuinAndroid android && android.kind() == entry.getKey()
                    && android.printed() && android.facilitySpawned() && pos.equals(android.home()),
                    "Printed Android did not persist at its original station: " + entry.getKey());
        }
        return true;
    }

    private static AndroidFabricatorBlockEntity fabricator(ServerLevel level, RuinAndroidKind kind) {
        return fabricator(level, station(kind));
    }

    private static AndroidFabricatorBlockEntity fabricator(ServerLevel level, BlockPos pos) {
        level.getChunkAt(pos);
        if (level.getBlockEntity(pos) instanceof AndroidFabricatorBlockEntity fabricator) return fabricator;
        throw new IllegalStateException("Ordinary runtime did not generate fabricator at " + pos);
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
