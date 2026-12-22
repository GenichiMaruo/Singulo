package io.github.genichimaruo.singulo.ruin;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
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
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class HullRepairerGameTests implements FabricGameTest, ModInitializer {
    @Override public void onInitialize() { HullRepairerEncounter.registerIsolated(); }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 220)
    public void authenticHullRepairerFliesAndFiresWithoutReleasingGuardedRelay(GameTestHelper h) {
        var level = h.getLevel();
        // This tests a fresh encounter, not a reload. The seed fixture leaves a
        // live actor behind, which the duplicate-guardian check correctly sees.
        boolean reopen = "reopen".equals(System.getProperty("singulo.fabric.persistencePhase", "standard"));
        var home = new BlockPos(reopen ? 12_305_128 : 12_305_000,
                level.getMinBuildHeight() + 10, 12_300_008);
        var relayBlock = RuinRelayBlockEntity.RELAY;
        // Private arena avoids influencing unrelated GameTest actors/scaling.
        for (int cx = (home.getX() - 12) >> 4; cx <= (home.getX() + 12) >> 4; cx++) {
            for (int cz = (home.getZ() - 12) >> 4; cz <= (home.getZ() + 12) >> 4; cz++) { level.setChunkForced(cx, cz, true); level.getChunk(cx, cz); }
        }
        h.startSequence().thenWaitUntil(() -> h.assertTrue(
                level.shouldTickBlocksAt(net.minecraft.world.level.ChunkPos.asLong(home))
                        && level.isPositionEntityTicking(home),
                "Repairer arena ticket has not reached block and entity ticking"))
                .thenExecute(() -> activateGuardedRelay(h, home, relayBlock));
    }

    private void activateGuardedRelay(GameTestHelper h, BlockPos home, RuinRelayBlock relayBlock) {
        var level = h.getLevel();
        for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) level.setBlockAndUpdate(home.offset(x, -1, z), Blocks.STONE.defaultBlockState());
        h.assertTrue(level.getEntitiesOfClass(HullRepairer.class, new AABB(home).inflate(HullRepairer.ARENA + 4),
                actor -> home.equals(actor.home())).isEmpty(), "Fresh repairer arena contains an actor from a prior test");
        level.setBlockAndUpdate(home, relayBlock.defaultBlockState());
        var relay = (RuinRelayBlockEntity) level.getBlockEntity(home);
        CompoundTag authored = new CompoundTag();
        authored.putString("mode", "guarded");
        authored.putString("guardian", "hull_repairer");
        ListTag door = new ListTag(); door.add(IntTag.valueOf(0)); door.add(IntTag.valueOf(0)); door.add(IntTag.valueOf(7));
        ListTag origin = new ListTag(); origin.add(IntTag.valueOf(0)); origin.add(IntTag.valueOf(0)); origin.add(IntTag.valueOf(0));
        ListTag stations = new ListTag(); stations.add(origin);
        authored.put("door", door);
        authored.put("stations", stations);
        relay.loadWithComponents(authored, level.registryAccess());
        var panel = RuinRelayBlockEntity.BULKHEAD;
        var gate = home.south(7);
        var wired = panel.defaultBlockState().setValue(io.github.genichimaruo.singulo.ruin.lab.BulkheadBlock.WIRED, true);
        for (int x = -1; x <= 1; x++) for (int y = 0; y < 4; y++) level.setBlockAndUpdate(gate.east(x).above(y), wired);
        var profile = new GameProfile(UUID.randomUUID(), "hull-challenger");
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setPos(home.getX() + 0.5, home.getY(), home.getZ() - 4.5);
        var hit = new BlockHitResult(Vec3.atCenterOf(home), Direction.NORTH, home, false);
        player.setGameMode(GameType.CREATIVE);
        relayBlock.useWithoutItem(level.getBlockState(home), level, home, player, hit);
        h.assertTrue(relay.guardId() == null, "Creative visitor must not start the guarded encounter");
        player.setGameMode(GameType.SURVIVAL);
        // Ordinary Survival loadout, not invulnerability or attack suppression.
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_HELMET));
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_CHESTPLATE));
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.LEGS, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_LEGGINGS));
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.FEET, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_BOOTS));
        relayBlock.useWithoutItem(level.getBlockState(home), level, home, player, hit);
        h.assertTrue(relay.guardId() != null, "Original guarded relay did not schedule the original actor");
        // Keep the same boss and bounded test deadline while waiting for entity registration.
        h.startSequence().thenWaitUntil(() -> h.assertTrue(relay.activeRepairer(level) != null,
                "Scheduled repairer did not enter the ticking arena"))
                .thenExecute(() -> verifyEncounter(h, home, gate, relay, player, hit));
    }

    private void verifyEncounter(GameTestHelper h, BlockPos home, BlockPos gate, RuinRelayBlockEntity relay,
                                 ServerPlayer player, BlockHitResult hit) {
        var level = h.getLevel();
        var relayBlock = RuinRelayBlockEntity.RELAY;
        var actor = relay.activeRepairer(level);
        h.assertTrue(actor != null && actor.getType() == HullRepairerEncounter.TYPE && actor.home().equals(home) && actor.emergeTicks() > 0,
                "Actual original guarded relay did not create the original repairer");
        assert actor != null;
        relayBlock.useWithoutItem(level.getBlockState(home), level, home, player, hit);
        h.assertTrue(relay.activeRepairer(level) == actor && !relay.active() && !relay.guardDefeated()
                && !level.getBlockState(gate).getValue(io.github.genichimaruo.singulo.ruin.lab.BulkheadBlock.OPEN),
                "Live repairer must keep its only relay and gate locked without duplication");
        float initialHealth = actor.getHealth();
        h.assertTrue(!actor.hurt(actor.damageSources().playerAttack(player), 6) && actor.getHealth() == initialHealth,
                "Original emergence must reject normal attacks");
        RuinRelayBlockEntity.notifyRepairer(level, actor, true);
        h.assertTrue(!relay.guardDefeated(), "A live repairer cannot send victory");
        var persisted = actor.saveWithoutId(new CompoundTag());
        var actorCopy = HullRepairerEncounter.TYPE.create(level);
        if (actorCopy == null) throw new IllegalStateException("Original entity missing");
        actorCopy.load(persisted);
        var receipt = relay.saveWithoutMetadata(level.registryAccess());
        relay.loadWithComponents(receipt, level.registryAccess());
        h.assertTrue(actorCopy.home().equals(home) && actorCopy.boundTo(receipt.getUUID("relay_identity"))
                && relay.activeRepairer(level) == actor, "Boss or relay NBT disconnected the exact authored binding");
        h.assertTrue(level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE,
                SinguloFabric.id("entities/hull_repairer"))) != net.minecraft.world.level.storage.loot.LootTable.EMPTY,
                "Exact original reward table must parse in the isolated entity registry");
        var from = actor.position();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(actor.emergeTicks() == 0 && actor.distanceToSqr(from) > 1.0
                && actor.getTarget() == player && actor.isNoGravity(), "Repairer did not autonomously fly towards the real Survival entrant"))
          .thenExecute(() -> {
            // Invoke the genuine attack method deterministically after autonomous target acquisition;
            // this isn't a fabricated kill or a claim that every AI move was observed.
            var before = level.getEntitiesOfClass(HorizonBolt.class, new AABB(home).inflate(28), b -> b.getOwner() == actor).size();
            actor.weld(player);
            var after = level.getEntitiesOfClass(HorizonBolt.class, new AABB(home).inflate(28), b -> b.getOwner() == actor);
            h.assertTrue(after.size() - before == 3, "Original three real welding projectile entities did not spawn");
            var bolt = after.getLast();
            var savedBolt = bolt.saveWithoutId(new CompoundTag());
            var copyBolt = io.github.genichimaruo.singulo.fabric.FacilityEntities.HORIZON_BOLT.create(level);
            if (copyBolt == null) throw new IllegalStateException("Welding projectile registry missing");
            copyBolt.load(savedBolt);
            h.assertTrue(copyBolt.getOwner() == actor && copyBolt.damage() == bolt.damage()
                    && copyBolt.color() == bolt.color() && copyBolt.size() == bolt.size(),
                    "A real in-flight welding bolt must save without an item and restore its owner, damage and appearance");
            int existing = actor.drones().size();
            actor.callDrones(level);
            h.assertTrue(actor.drones().size() == Math.min(HullRepairer.MAX_DRONES, existing + 2)
                    && actor.drones().stream().allMatch(id -> level.getEntity(id) instanceof SecurityDrone drone
                    && drone.tier() == 2), "Original repairer drones are missing or use the wrong real tier");
            actor.startSlam(player);
            h.assertTrue(actor.state() == HullRepairer.STATE_WINDUP, "Original attack did not enter the real windup phase");
          }).thenWaitUntil(() -> h.assertTrue(actor.state() == HullRepairer.STATE_GROUNDED, "Original slam did not reach its ground phase"))
          .thenExecute(() -> {
            h.assertTrue(!relay.active() && !relay.guardDefeated() && relay.activeRepairer(level) == actor,
                    "Combat phase transition bypassed the guarded route");
            player.setGameMode(GameType.CREATIVE);
          }).thenSucceed();
    }
}
