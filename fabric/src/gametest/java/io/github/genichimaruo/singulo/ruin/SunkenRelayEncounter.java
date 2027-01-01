package io.github.genichimaruo.singulo.ruin;

import static io.github.genichimaruo.singulo.ruin.SunkenAntechamberGameTests.at;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Add -PsunkenEncounter=true to the isolated reopen command. Never edit the source save. */
final class SunkenRelayEncounter {
    private static final BlockPos CORE = at(31, 8, 30), VAULT = at(31, 10, 16), GATE = at(31, 9, 53);
    private static final BlockPos PLAIN = at(40, 9, 52), DRAIN = at(7, 1, 106);
    private static final BlockPos GUARD = at(31, 9, 98), PIT = at(57, 2, 70);
    private SunkenRelayEncounter() {}

    private static void stand(ServerPlayer player, BlockPos pos) {
        player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
        player.setDeltaMovement(Vec3.ZERO);
    }

    private static void use(ServerLevel level, ServerPlayer player, BlockPos pos) {
        stand(player, pos.west(pos.equals(GUARD) ? 3 : 1));
        RuinRelayBlockEntity.RELAY.useWithoutItem(level.getBlockState(pos), level, pos, player,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.WEST, pos, false));
    }

    private static RuinRelayBlockEntity relay(ServerLevel level, BlockPos pos) {
        return (RuinRelayBlockEntity) level.getBlockEntity(pos);
    }

    private static void feed(GameTestHelper h) {
        var level = h.getLevel();
        var stack = new ItemEntity(level, PIT.getX() + .5, PIT.getY() + 1.25, PIT.getZ() + .5,
                new ItemStack(Items.STONE, 64));
        stack.setDeltaMovement(Vec3.ZERO);
        h.assertTrue(level.addFreshEntity(stack), "Failed to drop stone into the extraction pit");
    }

    private static void locked(GameTestHelper h, int on) {
        var level = h.getLevel();
        var core = (GuardianCoreBlockEntity) level.getBlockEntity(CORE);
        var vault = (RuinCacheBlockEntity) level.getBlockEntity(VAULT);
        var count = relay(level, PLAIN).count(level);
        h.assertTrue(count[0] == on && count[1] == 4 && !RuinRelayBlockEntity.completedForGate(level, CORE, GATE)
                && PressureRoomSeal.wiredRoute(level, CORE) == PressureRoomSeal.Route.CLOSED
                && core.encounterId() == null && core.linkedVault() == null && vault.isSealed() && vault.isEmpty()
                && !vault.saveWithoutMetadata(level.registryAccess()).getBoolean("filled"),
                "Wrong progress or premature wakeup at " + on + "/4, actual " + count[0] + "/" + count[1]);
    }

    static void start(GameTestHelper h, Set<BlockPos> stations) {
        var level = h.getLevel();
        var forced = Set.copyOf(level.getForcedChunks());
        var chunks = new HashSet<ChunkPos>();
        Runnable release = () -> {
            for (var chunk : chunks) level.setChunkForced(chunk.x, chunk.z, false);
            chunks.clear();
        };
        // This profile runs exactly once per JVM. Also release on startup failure or test timeout.
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (server == level.getServer()) release.run();
        });
        for (var pos : Set.of(CORE, VAULT, GATE, PLAIN, GUARD, PIT, DRAIN)) {
            var chunk = new ChunkPos(pos);
            if (!forced.contains(chunk.toLong()) && chunks.add(chunk)) {
                level.setChunkForced(chunk.x, chunk.z, true);
                level.getChunk(chunk.x, chunk.z);
            }
        }
        var profile = new GameProfile(UUID.randomUUID(), "sunken-entry");
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        var players = level.getServer().getPlayerList();
        players.placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        stand(player, CORE.west(3).above());
        var wrong = new HashSet<>(stations);
        wrong.remove(PIT);
        wrong.add(PIT.east());
        // The actor chunks must have completed their asynchronous entity promotion, not just block loading.
        h.startSequence().thenWaitUntil(() -> h.assertTrue(level.isPositionEntityTicking(GUARD)
                && level.isPositionEntityTicking(CORE) && level.isPositionEntityTicking(PIT),
                "Waiting for entity ticking in the three live chambers")).thenIdle(16).thenExecute(() -> {
            for (var pos : stations) {
                var relay = relay(level, pos);
                h.assertTrue(level.shouldTickBlocksAt(ChunkPos.asLong(pos)) && relay.wiredTo(GATE, stations)
                        && !relay.wiredTo(GATE.north(), stations) && !relay.wiredTo(GATE, wrong),
                        "Missing or ambiguous station wiring at " + pos);
            }
            locked(h, 0);
            use(level, player, PLAIN);
            use(level, player, DRAIN);
            use(level, player, GUARD);
            var guard = relay(level, GUARD);
            h.assertTrue(guard.activeRepairer(level) != null && !guard.guardDefeated(), "Missing bound Hull Repairer");
            locked(h, 2);
            feed(h);
        }).thenIdle(10).thenExecute(() -> {
            h.assertTrue(relay(level, PIT).charge() == 256, "First stack must charge exactly half");
            locked(h, 2);
            feed(h);
        }).thenIdle(10).thenExecute(() -> {
            h.assertTrue(relay(level, PIT).charge() == 512 && relay(level, PIT).active(), "Extraction did not complete");
            locked(h, 3);
        }).thenWaitUntil(() -> {
            var actor = relay(level, GUARD).activeRepairer(level);
            h.assertTrue(actor != null && actor.emergeTicks() == 0, "Repairer not ready, ticks left "
                    + (actor == null ? "missing" : actor.emergeTicks()) + ", ticking=" + level.isPositionEntityTicking(GUARD));
        }).thenExecute(() -> {
            var guard = relay(level, GUARD);
            var actor = guard.activeRepairer(level);
            // Controlled damage exercises the actual death callback, not a client combat test.
            stand(player, GUARD.west(2));
            h.assertTrue(player.canInteractWithEntity(actor, 0) && actor.hurt(actor.damageSources().playerAttack(player), 1000)
                    && actor.isDeadOrDying() && guard.guardDefeated() && !guard.active(), "Repairer did not release its relay");
            locked(h, 3);
            use(level, player, GUARD);
            h.assertTrue(guard.active() && RuinRelayBlockEntity.completedForGate(level, CORE, GATE)
                    && !RuinRelayBlockEntity.completedForGate(level, CORE, GATE.south())
                    && !RuinRelayBlockEntity.completedForGate(level, CORE.south(), GATE.south())
                    && GATE.equals(PressureRoomSeal.openWiredGate(level, CORE)), "Wrong gate or incomplete network");
            stand(player, CORE.west(3).above());
        }).thenIdle(16).thenExecute(() -> {
            try {
                var core = (GuardianCoreBlockEntity) level.getBlockEntity(CORE);
                var actor = core.activeLeviathan(level);
                var vault = (RuinCacheBlockEntity) level.getBlockEntity(VAULT);
                h.assertTrue(actor != null && CORE.equals(actor.home()) && actor.emergeTicks() > 0
                        && VAULT.equals(core.linkedVault()) && vault.isSealed()
                        && vault.saveWithoutMetadata(level.registryAccess()).getBoolean("filled"),
                        "Missing real Leviathan or first bound vault roll");
                for (var pos : Set.of(at(29, 10, 16), at(43, 9, 109))) {
                    var box = (SealedContainerBlockEntity) level.getBlockEntity(pos);
                    h.assertTrue(box.phase() == SealedContainerBlockEntity.Phase.SEALED && box.isEmpty()
                            && box.saveWithoutMetadata(level.registryAccess()).getBoolean("Loot"), "Spent unrelated seal");
                }
                System.out.println("SINGULO_SUNKEN_ENCOUNTER relays=4/4 gate=" + GATE + " home=" + actor.home()
                        + " emerge=" + actor.emergeTicks() + " vault=" + core.linkedVault() + " sealed=true");
            } finally {
                players.remove(player);
                channel.finishAndReleaseAll();
                release.run();
            }
            h.assertTrue(forced.equals(level.getForcedChunks()), "Unexpected forced chunks");
        }).thenSucceed();
    }
}
