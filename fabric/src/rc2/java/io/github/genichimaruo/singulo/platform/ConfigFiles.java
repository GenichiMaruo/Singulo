package io.github.genichimaruo.singulo.platform;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.data.ConfigMigration;
import io.github.genichimaruo.singulo.data.RuntimeLifecycle;
import io.github.genichimaruo.singulo.generated.ClientConfig;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.platform.network.PacketDistributor;
import io.github.genichimaruo.singulo.platform.network.Payloads;
import io.github.genichimaruo.singulo.recipe.RecipeTweaks;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.Properties;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/** Instance settings, optional world overrides and synchronized balance. */
public final class ConfigFiles {
    private static final String SERVER_FILE = "singulo-server.toml";
    private static final Changes SERVER_CHANGES = new Changes();
    /**
     * Joining requires this channel on the client. Raise the number whenever entity data, menu slots or a
     * payload change shape: registry sync accepts such a client and the connection then breaks in play.
     */
    public static final String CHANNEL = "balance_v3";

    private ConfigFiles() {}

    private record Balance(String text) implements CustomPacketPayload {
        private static final Type<Balance> TYPE = new Type<>(Singulo.id(CHANNEL));
        private static final StreamCodec<FriendlyByteBuf, Balance> CODEC =
                StreamCodec.composite(ByteBufCodecs.stringUtf8(65536), Balance::text, Balance::new);
        @Override public Type<Balance> type() { return TYPE; }
    }

    public static void register(Payloads payloads) {
        // NeoForge's versioned channels protect the assembler slots, monitor and recipe
        // format. Fabric advertises configuration receivers before the play phase. The
        // old experiment uses the same mod ID and version, so metadata alone is unsafe.
        PayloadTypeRegistry.configurationS2C().register(Balance.TYPE, Balance.CODEC);
        // Channel registration has finished, but Fabric's registry sync task has not
        // run yet. Give legacy clients the install instruction before remapping IDs.
        ServerConfigurationConnectionEvents.BEFORE_CONFIGURE.register((handler, server) -> {
            if (!ServerConfigurationNetworking.canSend(handler, Balance.TYPE)) {
                handler.disconnect(Component.translatableWithFallback("disconnect.singulo.fabric_protocol",
                        "Install the matching Singulo Fabric build for Minecraft 1.21.1."));
                return;
            }
            ServerConfigurationNetworking.send(handler, new Balance(ServerConfig.SPEC.snapshot()));
        });
        // A resource-pack prompt can keep a client in configuration during a reload.
        // That player isn't in the broadcast list yet. Refresh before play data arrives.
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (!server.isSingleplayerOwner(handler.player.getGameProfile())) {
                PacketDistributor.sendToPlayer(handler.player, new Balance(ServerConfig.SPEC.snapshot()));
            }
        });
        payloads.playToClient(Balance.TYPE, Balance.CODEC, (packet, context) -> {
            if (context.player().getServer() == null) {
                ServerConfig.SPEC.receive(packet.text);
                RuntimeLifecycle.tagsUpdated();
            }
        });
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            ServerConfig.SPEC.reset();
            loadServer(server);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            SERVER_CHANGES.watch(null, null);
            ServerConfig.SPEC.reset();
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (SERVER_CHANGES.changed()) reload(server);
        });
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            if (success) reload(server);
        });
        if (FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT) Client.register();
    }

    private static void reload(MinecraftServer server) {
        String previousRecipes = RecipeTweaks.registrationKey();
        if (!loadServer(server)) return;
        RuntimeLifecycle.tagsUpdated();
        var packet = new Balance(ServerConfig.SPEC.snapshot());
        for (var player : server.getPlayerList().getPlayers()) {
            if (!server.isSingleplayerOwner(player.getGameProfile())) PacketDistributor.sendToPlayer(player, packet);
        }
        // JEI builds entries once per vanilla recipe sync. A datapack reload may already
        // have sent recipes using the old settings. Send the replacement after Balance,
        // including to the integrated owner who shares the updated settings directly.
        if (server.getPlayerCount() > 0 && !previousRecipes.equals(RecipeTweaks.registrationKey())) {
            var recipes = new ClientboundUpdateRecipesPacket(server.getRecipeManager().getRecipes());
            for (var player : server.getPlayerList().getPlayers()) {
                player.connection.send(recipes);
                // New RecipeCollections start without any known recipes, just as on /reload.
                player.getRecipeBook().sendInitialRecipeBook(player);
            }
        }
    }

    @Environment(EnvType.CLIENT)
    private static final class Client {
        private static net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl joining;

        private static void register() {
            var file = FabricLoader.getInstance().getConfigDir().resolve("singulo-client.toml");
            ClientConfig.SPEC.load(file, new Properties());
            var changes = new Changes();
            changes.watch(file, null);
            ClientTickEvents.END_CLIENT_TICK.register(client -> {
                if (changes.changed()) ClientConfig.SPEC.load(file, new Properties());
            });
            // Fabric changes listeners before the login packet creates the player.
            // A cancelled join can therefore disconnect in either phase. Ignore a
            // delayed callback from an older connection once a new one has started.
            ClientConfigurationConnectionEvents.INIT.register((handler, client) -> client.execute(() -> joining = handler));
            ClientPlayConnectionEvents.INIT.register((handler, client) -> client.execute(() -> joining = handler));
            ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
                if (joining == handler) joining = null; // SinguloClient.disconnect handles a joined player.
            });
            ClientConfigurationNetworking.registerGlobalReceiver(Balance.TYPE, (packet, context) ->
                    context.client().execute(() -> {
                        if (joining != context.networkHandler() || context.client().hasSingleplayerServer()) return;
                        ServerConfig.SPEC.receive(packet.text);
                        RuntimeLifecycle.tagsUpdated();
                    }));
            ClientConfigurationConnectionEvents.DISCONNECT.register(Client::cancelled);
            ClientPlayConnectionEvents.DISCONNECT.register(Client::cancelled);
        }

        private static void cancelled(net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl handler,
                                      net.minecraft.client.Minecraft client) {
            client.execute(() -> {
                if (joining != handler) return;
                joining = null;
                if (!client.hasSingleplayerServer() && client.getConnection() == null) ServerConfig.SPEC.reset();
            });
        }
    }

    private static boolean loadServer(MinecraftServer server) {
        Path folder = server.getWorldPath(LevelResource.ROOT).resolve("serverconfig");
        Path override = folder.resolve(SERVER_FILE);
        Path global = FabricLoader.getInstance().getConfigDir().resolve(SERVER_FILE);
        Path file = override;
        Properties legacy = new Properties();
        if (!Files.exists(file)) {
            readLegacy(folder.resolve("singulo-cables.properties"), "transport.", legacy);
            readLegacy(folder.resolve("singulo-transport.properties"), "transport.", legacy);
            readLegacy(folder.resolve("singulo-ruins.properties"), "ruins.", legacy);
            // RC2 modpacks supply one config/singulo-server.toml. A pre-existing
            // world override or a migrated Fabric world always takes precedence.
            if (legacy.isEmpty()) file = global;
            // Unlike old NeoForge configs, an explicit pumpFePerMb=1.0 in a Fabric
            // properties file is user tuning. Only migrate versioned TOML defaults.
            legacy.setProperty("general.settingsVersion", Integer.toString(ConfigMigration.CURRENT));
        }
        boolean loaded = ServerConfig.SPEC.load(file, legacy);
        if (loaded) ConfigMigration.onConfig();
        // Switching to or from a world override is itself a configuration change.
        SERVER_CHANGES.watch(override, global);
        return loaded;
    }

    // An editor may truncate a file and then replace it. Wait for two equal
    // observations and apply the new values on the owning game thread only.
    private static final class Changes {
        private record Stamp(Path file, FileTime time, long size) {}
        private Path file;
        private Path fallback;
        private Stamp seen;
        private Stamp pending;
        private long next;

        private void watch(Path file, Path fallback) {
            this.file = file;
            this.fallback = fallback;
            seen = stamp();
            pending = null;
            next = System.nanoTime() + 1_000_000_000L;
        }

        private Stamp stamp() {
            if (file == null) return null;
            try {
                try {
                    return stamp(file);
                } catch (NoSuchFileException absent) {
                    // Don't fall back while an existing world file is empty or unreadable.
                    return fallback == null ? null : stamp(fallback);
                }
            } catch (IOException e) {
                return null;
            }
        }

        private static Stamp stamp(Path path) throws IOException {
            var attrs = Files.readAttributes(path, BasicFileAttributes.class);
            return attrs.isRegularFile() && attrs.size() > 0 ? new Stamp(path, attrs.lastModifiedTime(), attrs.size()) : null;
        }

        private boolean changed() {
            long now = System.nanoTime();
            if (file == null || now - next < 0) return false;
            next = now + 1_000_000_000L;
            Stamp current = stamp();
            if (current == null || current.equals(seen)) {
                pending = null;
            } else if (current.equals(pending)) {
                seen = current;
                pending = null;
                return true;
            } else {
                pending = current;
            }
            return false;
        }
    }

    static void readLegacy(Path file, String prefix, Properties values) {
        if (!Files.isRegularFile(file)) return;
        try (var reader = Files.newBufferedReader(file)) {
            var props = new Properties();
            props.load(reader);
            for (String name : props.stringPropertyNames()) {
                String key = name.contains(".") ? name : prefix + name;
                values.setProperty(key, legacyValue(key, props.getProperty(name).strip()));
            }
        } catch (IOException | IllegalArgumentException ex) {
            Singulo.LOGGER.warn("Cannot import {}", file, ex);
        }
    }

    private static String legacyValue(String key, String value) {
        // The prototype accepted mixed-case booleans and clamped finite ruin delays before use.
        if (key.equals("ruins.wardenResetOnLeave")) return value.toLowerCase(java.util.Locale.ROOT);
        if (key.equals("ruins.regenDaysMultiplier")) {
            try {
                double multiplier = Double.parseDouble(value);
                if (Double.isFinite(multiplier)) return Double.toString(Math.clamp(multiplier, 0.0, 10.0));
            } catch (NumberFormatException ignored) {
                // Leave malformed values for the per-key warning and default in ModConfigSpec.
            }
        }
        return value;
    }
}
