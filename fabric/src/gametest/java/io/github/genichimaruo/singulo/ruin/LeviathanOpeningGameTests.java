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
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class LeviathanOpeningGameTests implements FabricGameTest, ModInitializer {
    @Override public void onInitialize() { LeviathanEncounter.registerIsolated(); }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 475)
    public void leviathanOpeningRequiresAuthoredGateAndVault(GameTestHelper h) {
        var level = h.getLevel();
        // Anchor the private chamber near the active test grid, not millions of blocks from its tickets.
        var origin = h.absolutePos(BlockPos.ZERO);
        var home = new BlockPos((origin.getX() & ~15) + 248, level.getMinBuildHeight() + 12, (origin.getZ() & ~15) + 248);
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
        var profile = new GameProfile(UUID.randomUUID(), "leviathan-entry");
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(home.getX()+0.5,home.getY()+1,home.getZ()+3.5);
        var core = (GuardianCoreBlockEntity) level.getBlockEntity(home);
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
            player.setPos(relayPos.getX()+1.5,relayPos.getY(),relayPos.getZ()+0.5);
            RuinRelayBlockEntity.RELAY.useWithoutItem(relayState,level,relayPos,player,
                    new BlockHitResult(Vec3.atCenterOf(relayPos),Direction.UP,relayPos,false));
            h.assertTrue(relay.active(),"The actual wired relay did not activate");
            player.setPos(home.getX()+0.5,home.getY()+1,home.getZ()+3.5);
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
            level.getServer().getPlayerList().remove(player);
        }).thenSucceed();
    }
    private static ListTag coord(int x,int y,int z) {
        var t=new ListTag(); t.add(IntTag.valueOf(x)); t.add(IntTag.valueOf(y)); t.add(IntTag.valueOf(z)); return t;
    }
}
