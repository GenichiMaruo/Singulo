package io.github.genichimaruo.singulo.ruin;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

public final class EchoEncounterGameTests implements FabricGameTest, ModInitializer {
    @Override public void onInitialize() { EchoEncounter.registerIsolated(); GuardianCoreBlockEntity.registerIsolated(); }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 480)
    public void originalEchoEmergesFightsAndLosesProjection(GameTestHelper h) {
        var level = h.getLevel();
        // Parallel fixtures must not raise this encounter's real player count.
        // Stay near the running test grid but outside it, opposite the Leviathan fixture.
        var origin = h.absolutePos(BlockPos.ZERO);
        var home = new BlockPos((origin.getX() & ~15) - 248, origin.getY() + 2, (origin.getZ() & ~15) - 248);
        for (int x = (home.getX()-12)>>4; x <= (home.getX()+12)>>4; x++) {
            for (int z = (home.getZ()-12)>>4; z <= (home.getZ()+12)>>4; z++) {
                level.setChunkForced(x,z,true);
                level.getChunk(x,z);
            }
        }
        h.startSequence().thenWaitUntil(() -> h.assertTrue(
                level.shouldTickBlocksAt(net.minecraft.world.level.ChunkPos.asLong(home))
                        && level.isPositionEntityTicking(home),
                "Echo arena ticket has not reached both block and entity ticking")).thenExecute(() -> {
            for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
                level.setBlockAndUpdate(home.offset(x, 0, z), Blocks.STONE.defaultBlockState());
            }
            var first = home.offset(-2, 1, 1);
            var second = home.offset(2, 1, 1);
            level.setBlockAndUpdate(first, EchoEncounter.PROJECTOR.defaultBlockState());
            level.setBlockAndUpdate(second, EchoEncounter.PROJECTOR.defaultBlockState());
            var profile = new GameProfile(UUID.randomUUID(), "echo-arena-player");
            var cookie = CommonListenerCookie.createInitial(profile, false);
            var challenger = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            level.getServer().getPlayerList().placeNewPlayer(connection, challenger, cookie);
            challenger.setPos(home.getX() + 0.5, home.getY() + 1, home.getZ() + 3.5);
            challenger.setGameMode(GameType.CREATIVE);
            h.assertTrue(EchoEncounter.begin(level, home, List.of(first, second), challenger) == null,
                    "An ineligible visitor triggered the real encounter");
            challenger.setGameMode(GameType.SURVIVAL);
            challenger.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.NETHERITE_SWORD));
            challenger.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
            challenger.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
            challenger.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.NETHERITE_LEGGINGS));
            challenger.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.NETHERITE_BOOTS));
            var actual = EchoEncounter.begin(level, home, List.of(first, second), challenger);
            h.assertTrue(actual != null && actual.getType() == EchoEncounter.TYPE && actual.home().equals(home)
                    && actual.getRestrictCenter().equals(home) && actual.getRestrictRadius() == RuinBoss.ARENA_RADIUS
                    && actual.emergeTicks() == EchoSentinel.EMERGE_TICKS && actual.isNoAi() && !actual.bossBar.isVisible()
                    && actual.projectorCount() == 2 && actual.getMaxHealth() == EchoSentinel.HEALTH_NORMAL,
                    "Original arena home, projectors, health, and emergence restrictions were not installed");
            h.assertTrue(!actual.hurt(level.damageSources().playerAttack(challenger), 8),
                    "Emerging actual Echo accepted a normal hit");
            h.assertTrue(!challenger.gameMode.destroyBlock(first) && level.getBlockState(first).is(EchoEncounter.PROJECTOR),
                    "Emerging actual Echo did not protect its projector");
            h.assertTrue(EchoEncounter.begin(level, home, List.of(first, second), challenger) == null,
                    "A second actual Echo could start at the same home");

            var boss = new AtomicReference<>(actual);
            var initialPosition = actual.position();
            boolean[] sawBolt = {false};
            float[] protectedDamage = {0};
            h.onEachTick(() -> {
                var live = boss.get();
                if (!live.isAlive()) return;
                sawBolt[0] |= !level.getEntitiesOfClass(HorizonBolt.class, live.getBoundingBox().inflate(14),
                        bolt -> bolt.getOwner() == live).isEmpty();
            });

            h.startSequence().thenIdle(34).thenExecute(() -> {
                var previous = boss.get();
                int remaining = previous.emergeTicks();
                h.assertTrue(remaining > 0 && remaining < EchoSentinel.EMERGE_TICKS && previous.position().distanceToSqr(initialPosition) < 0.001,
                        "Boss drifted or skipped its genuine emergence");
                CompoundTag saved = previous.saveWithoutId(new CompoundTag());
                previous.discard();
                var replica = EchoEncounter.TYPE.create(level);
                if (replica == null) throw new IllegalStateException("Echo entity could not recreate");
                replica.load(saved);
                h.assertTrue(replica.getUUID().equals(previous.getUUID()) && level.addFreshEntity(replica)
                        && replica.home().equals(home) && replica.emergeTicks() == remaining
                        && replica.isNoAi() && replica.intactProjectors().equals(List.of(first, second)) && !replica.bossBar.isVisible(),
                        "Saved encounter lost its real home, countdown or original projector state");
                boss.set(replica);
            }).thenWaitUntil(() -> h.assertTrue(boss.get().emergeTicks() == 0 && !boss.get().isNoAi() && boss.get().bossBar.isVisible(),
                    "Genuine emergence never transitioned to combat")).thenExecute(() -> {
                var fighter = boss.get();
                var arenaPlayers = level.getEntitiesOfClass(net.minecraft.world.entity.player.Player.class,
                        new net.minecraft.world.phys.AABB(home).inflate(fighter.arenaRadius() + 4), RuinBoss::challenger);
                h.assertTrue(arenaPlayers.size() == 1 && arenaPlayers.getFirst() == challenger,
                        "Single-player fixture has another nearby eligible actor, or lost its real challenger");
                h.assertTrue(fighter.rewardParticipants() == 1 && fighter.getMaxHealth() == EchoSentinel.HEALTH_NORMAL,
                        "Ordinary single-player participant stats changed at the fight start");
                float before = fighter.getHealth();
                h.assertTrue(fighter.hurt(level.damageSources().playerAttack(challenger), 8), "Ordinary protected attack did not reach the boss");
                protectedDamage[0] = before - fighter.getHealth();
                h.assertTrue(protectedDamage[0] > 0 && protectedDamage[0] < 4.0F,
                        "Two working original projectors did not mitigate normal player damage: count="
                                + fighter.projectorCount() + " lost=" + protectedDamage[0]);
            }).thenWaitUntil(() -> h.assertTrue(sawBolt[0] && boss.get().position().distanceToSqr(initialPosition) > 1.0,
                    "Active boss did not actually move and fire original projectiles"))
              .thenExecute(() -> {
                h.assertTrue(challenger.isAlive() && challenger.gameMode.destroyBlock(first) && challenger.gameMode.destroyBlock(second)
                        && level.getBlockState(first).isAir() && level.getBlockState(second).isAir(),
                        "A survival challenger could not remove real projectors after emergence");
            }).thenWaitUntil(() -> h.assertTrue(boss.get().projectorCount() == 0, "Broken projectors continued shielding the fight")).thenExecute(() -> {
                var fighter = boss.get();
                float before = fighter.getHealth();
                h.assertTrue(fighter.hurt(level.damageSources().playerAttack(challenger), 8)
                        && before - fighter.getHealth() > protectedDamage[0], "Unshielded ordinary attacks did not do more damage");
                var table = level.getServer().reloadableRegistries().getLootTable(net.minecraft.resources.ResourceKey.create(
                        net.minecraft.core.registries.Registries.LOOT_TABLE, io.github.genichimaruo.singulo.fabric.SinguloFabric.id("entities/echo_sentinel")));
                h.assertTrue(table != net.minecraft.world.level.storage.loot.LootTable.EMPTY,
                        "The exact original ordinary loot table did not load in the isolated encounter profile");
                // This checkpoint is an actual exposed combat state, not a scripted kill or invented reward.
            }).thenSucceed();
        });
    }
}
