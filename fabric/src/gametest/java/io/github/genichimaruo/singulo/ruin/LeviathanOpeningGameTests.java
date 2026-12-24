package io.github.genichimaruo.singulo.ruin;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.fabric.RuinCaches;
import io.github.genichimaruo.singulo.ruin.lab.BulkheadBlock;
import io.github.genichimaruo.singulo.ruin.lab.PressureHullBlock;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class LeviathanOpeningGameTests implements FabricGameTest, ModInitializer {
    @Override public void onInitialize() { LeviathanEncounter.registerIsolated(); }

    private record Chamber(BlockPos home, BlockPos gate, BlockState closed, BlockPos vault, BlockPos spare,
                           ServerPlayer player, GuardianCoreBlockEntity core, EmbeddedChannel channel) {
        void enter() {
            player.setPos(home.getX() + 0.5, home.getY() + 1, home.getZ() + 3.5);
            player.setDeltaMovement(Vec3.ZERO);
        }

        void openRelay(GameTestHelper h) {
            var level = h.getLevel();
            var relayPos = gate.south(5);
            player.setPos(relayPos.getX() + 1.5, relayPos.getY(), relayPos.getZ() + 0.5);
            RuinRelayBlockEntity.RELAY.useWithoutItem(level.getBlockState(relayPos), level, relayPos, player,
                    new BlockHitResult(Vec3.atCenterOf(relayPos), Direction.UP, relayPos, false));
            h.assertTrue(((RuinRelayBlockEntity) level.getBlockEntity(relayPos)).active(), "Wired relay did not activate");
            enter();
        }

        void close(GameTestHelper h) {
            var level = h.getLevel();
            level.getServer().getPlayerList().remove(player);
            channel.finishAndReleaseAll();
            var actor = core.activeLeviathan(level);
            if (actor != null) actor.discard();
            for (int x = -2; x <= 2; x++) for (int z = -1; z <= 1; z++) {
                level.setChunkForced((home.getX() >> 4) + x, (home.getZ() >> 4) + z, false);
            }
        }
    }

    private static Chamber chamber(GameTestHelper h, int offset, String name) {
        var level = h.getLevel();
        // Anchor the private chamber near the active test grid, not millions of blocks from its tickets.
        var origin = h.absolutePos(BlockPos.ZERO);
        var home = new BlockPos((origin.getX() & ~15) + offset, level.getMinBuildHeight() + 12, (origin.getZ() & ~15) + 248);
        for (int x=-2; x<=2; x++) for (int z=-1; z<=1; z++) { level.setChunkForced((home.getX() >> 4)+x, (home.getZ() >> 4)+z, true); level.getChunk((home.getX() >> 4)+x, (home.getZ() >> 4)+z); }
        for (int x=-6; x<=6; x++) for (int z=-6; z<=6; z++)
            level.setBlockAndUpdate(home.offset(x, 0, z), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(home, GuardianCoreBlockEntity.BLOCK.defaultBlockState());
        level.setBlockAndUpdate(home.below(7), PressurePalette.HULL.defaultBlockState().setValue(PressureHullBlock.SEALED, true));
        var gate = home.east(23).above();
        var closed = RuinRelayBlockEntity.BULKHEAD.defaultBlockState().setValue(BulkheadBlock.WIRED, true);
        for(int x=-1;x<=1;x++) for(int y=0;y<4;y++) level.setBlockAndUpdate(gate.south(x).above(y),closed);
        var relayPos = gate.south(5);
        var relayState = RuinRelayBlockEntity.RELAY.defaultBlockState().setValue(RuinRelayBlock.FORWARD, Direction.EAST);
        level.setBlockAndUpdate(relayPos, relayState);
        var relay = (RuinRelayBlockEntity) level.getBlockEntity(relayPos);
        var wired = new CompoundTag(); wired.putString("mode","plain"); wired.put("door",coord(5,0,0));
        var stations = new ListTag(); stations.add(coord(0,0,0)); wired.put("stations",stations);
        relay.loadWithComponents(wired, level.registryAccess());
        var at = home.west(14).above(2);
        var wrong = home.west(3).above(2);
        for(var p : new BlockPos[]{at,wrong}) {
            level.setBlockAndUpdate(p, RuinCaches.CACHE.defaultBlockState().setValue(RuinCacheBlock.SEALED,true));
            ((RuinCacheBlockEntity)level.getBlockEntity(p)).setRuin("sunken_reactor");
        }
        var profile = new GameProfile(UUID.randomUUID(), name);
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        var room = new Chamber(home, gate, closed, at, wrong, player,
                (GuardianCoreBlockEntity) level.getBlockEntity(home), channel);
        room.enter();
        return room;
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 475)
    public void leviathanOpeningRequiresAuthoredGateAndVault(GameTestHelper h) {
        var room = chamber(h, 248, "leviathan-entry");
        var level = h.getLevel();
        var home = room.home();
        var at = room.vault();
        var wrong = room.spare();
        var gate = room.gate();
        var closed = room.closed();
        var player = room.player();
        var core = room.core();
        var actorNbt = new java.util.concurrent.atomic.AtomicReference<CompoundTag>();
        var before = new java.util.concurrent.atomic.AtomicReference<Vec3>();
        h.startSequence().thenIdle(15).thenExecute(() -> {
            h.assertTrue(level.shouldTickBlocksAt(net.minecraft.world.level.ChunkPos.asLong(home))
                    && level.isPositionEntityTicking(home) && level.isLoaded(at) && level.isLoaded(gate),
                    "The chamber, actor spawn, and both ends must be live, not simply allocated");
            h.assertTrue(core.encounterId() == null && PressureRoomSeal.wiredRoute(level, home)==PressureRoomSeal.Route.CLOSED,
                    "Closed pressure door must block the ordinary Survival entry: " + PressureRoomSeal.wiredRoute(level,home) + ", core " + core.encounterId() + ", " + player.position());
            for(int x=-1;x<=1;x++) for(int y=0;y<4;y++) level.setBlockAndUpdate(gate.south(x).above(y),closed.setValue(BulkheadBlock.OPEN,true));
        }).thenIdle(15).thenExecute(() -> {
            h.assertTrue(core.encounterId() == null,"Manually open panels are not the original relay receipt");
            for(int x=-1;x<=1;x++) for(int y=0;y<4;y++) level.setBlockAndUpdate(gate.south(x).above(y),closed);
            room.openRelay(h);
        }).thenIdle(15).thenExecute(() -> {
            var actor = core.activeLeviathan(level);
            h.assertTrue(actor!=null && actor.emergeTicks()>0 && at.equals(core.linkedVault()),
                    "Expected the original actor and authored primary vault, not the nearer duplicate");
            actorNbt.set(actor.saveWithoutId(new CompoundTag()));
            var replica = LeviathanEncounter.TYPE.create(level);
            replica.load(actorNbt.get());
            h.assertTrue(replica.home().equals(home) && replica.emergeTicks()==actor.emergeTicks(),"Lost persisted origin/appearance");
        }).thenIdle(235).thenExecute(() -> {
            var actor=core.activeLeviathan(level);
            h.assertTrue(actor!=null && actor.emergeTicks()==0,"Original emergence did not finish");
            before.set(actor.position());
        }).thenIdle(15).thenExecute(() -> {
            h.assertTrue(core.activeLeviathan(level).position().distanceTo(before.get())>1
                    && ((RuinCacheBlockEntity)level.getBlockEntity(at)).isSealed()
                    && ((RuinCacheBlockEntity)level.getBlockEntity(wrong)).isSealed(),"Expected first-form orbit with sealed caches");
        }).thenWaitUntil(() -> {
            h.assertTrue(core.activeLeviathan(level).state() == ErgosphereLeviathan.DIVE_WINDUP,
                    "Original autonomous windup never began for a Survival player");
        }).thenExecute(() -> {
            var ledge=home.south(3).above();
            level.setBlockAndUpdate(ledge,Blocks.STONE.defaultBlockState());
            player.setPos(ledge.getX()+0.5,ledge.getY()+1,ledge.getZ()+0.5);
            player.setDeltaMovement(Vec3.ZERO);
        }).thenWaitUntil(() -> {
            h.assertTrue(core.activeLeviathan(level).state() == ErgosphereLeviathan.DIVE,
                    "Expected the synchronized original dive state");
        }).thenWaitUntil(() -> {
            h.assertTrue(player.getHealth()<player.getMaxHealth()
                    && player.getLastDamageSource()!=null && player.getLastDamageSource().getEntity()==core.activeLeviathan(level),
                    "A real head dive must hit its Survival target through vanilla damage");
        }).thenExecute(() -> {
            room.close(h);
        }).thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 390)
    public void sunkenAbandonmentKeepsBothVaultsSealedAndAllowsRetry(GameTestHelper h) {
        var room = chamber(h, -248, "leviathan-reset");
        var level = h.getLevel();
        var core = room.core();
        var player = room.player();
        var vault = (RuinCacheBlockEntity) level.getBlockEntity(room.vault());
        var spare = (RuinCacheBlockEntity) level.getBlockEntity(room.spare());
        var first = new java.util.concurrent.atomic.AtomicReference<ErgosphereLeviathan>();
        var before = new java.util.concurrent.atomic.AtomicReference<CompoundTag>();
        var spareBefore = spare.saveWithoutMetadata(level.registryAccess());
        h.startSequence().thenIdle(15).thenExecute(() -> room.openRelay(h)).thenWaitUntil(() -> {
            var actor = core.activeLeviathan(level);
            h.assertTrue(actor != null && actor.emergeTicks() == 0, "Waiting for the real emergence");
        }).thenExecute(() -> {
            var actor = core.activeLeviathan(level);
            first.set(actor);
            before.set(vault.saveWithoutMetadata(level.registryAccess()));
            h.assertTrue(actor.resetChecks() == 180 && room.vault().equals(core.linkedVault()),
                    "Expected the original three-minute grace and primary cache");
            // A detached NBT replica models an actor ticking across an unloaded core boundary.
            // Never register its duplicate UUID or move the actual arena or player.
            var replica = LeviathanEncounter.TYPE.create(level);
            replica.load(actor.saveWithoutId(new CompoundTag()));
            var unloaded = room.home().east(4096);
            h.assertTrue(!level.isLoaded(unloaded), "Need an unloaded home for the boundary check");
            replica.awaken(unloaded);
            replica.tickCount = 20;
            replica.skipResetGrace();
            replica.customServerAiStep();
            h.assertTrue(!replica.isRemoved() && !level.isLoaded(unloaded),
                    "An unavailable core lost its actor or forced a chunk load");

            // A returning Survival player must cancel an almost-expired grace period.
            actor.skipResetGrace();
            room.enter();
        }).thenIdle(22).thenExecute(() -> {
            h.assertTrue(core.activeLeviathan(level) == first.get(), "Reset despite a challenger");
            player.setGameMode(GameType.CREATIVE);
        }).thenIdle(22).thenExecute(() -> {
            h.assertTrue(core.activeLeviathan(level) == first.get(), "Grace did not restart on return");
            player.setGameMode(GameType.SPECTATOR);
            first.get().skipResetGrace();
        }).thenIdle(22).thenExecute(() -> {
            if (RuinResetPolicy.enabled(level.getServer())) {
                h.assertTrue(first.get().isRemoved() && core.encounterId() == null,
                        "An abandoned Leviathan must release the exact core without a victory");
            } else {
                h.assertTrue(core.activeLeviathan(level) == first.get(), "Disabled reset discarded the actor");
            }
            System.out.println("SINGULO_SUNKEN_RESET wardenResetOnLeave=" + RuinResetPolicy.enabled(level.getServer()));
            var area = new AABB(room.home()).inflate(28);
            h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, area).isEmpty()
                    && level.getEntitiesOfClass(ExperienceOrb.class, area).isEmpty(), "Abandonment paid a reward");
            player.setGameMode(GameType.SURVIVAL);
            room.enter();
        }).thenIdle(15).thenExecute(() -> {
            var current = core.activeLeviathan(level);
            if (RuinResetPolicy.enabled(level.getServer())) {
                h.assertTrue(current != null && !current.getUUID().equals(first.get().getUUID())
                        && current.emergeTicks() > 0 && current.getHealth() == current.getMaxHealth(),
                        "The same wired chamber should start a fresh encounter");
                core.onBossReset(level, first.get());
                h.assertTrue(core.activeLeviathan(level) == current, "Stale reset cleared a later fight");
            } else {
                h.assertTrue(current == first.get(), "Reentry duplicated the existing fight");
            }
            h.assertTrue(room.vault().equals(core.linkedVault()) && vault.isSealed() && spare.isSealed()
                    && before.get().equals(vault.saveWithoutMetadata(level.registryAccess()))
                    && spareBefore.equals(spare.saveWithoutMetadata(level.registryAccess())),
                    "A reset or retry changed a cache or its binding");
            room.close(h);
        }).thenSucceed();
    }

    private static ListTag coord(int x,int y,int z) {
        var t=new ListTag(); t.add(IntTag.valueOf(x)); t.add(IntTag.valueOf(y)); t.add(IntTag.valueOf(z)); return t;
    }
}
