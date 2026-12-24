package io.github.genichimaruo.singulo.genesis;

import static io.github.genichimaruo.singulo.genesis.GenesisCoreBlockEntity.*;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import team.reborn.energy.api.EnergyStorage;

public final class GenesisKindlingGameTests implements ModInitializer, FabricGameTest {
    private static final String PHASE = System.getProperty("singulo.fabric.persistencePhase", "standard");
    private static final BlockPos CENTER = new BlockPos(5, 2, 5);
    private static final long RATE = 1_000_000_000L, TARGET = 1_500_000_000_000L;

    @Override public void onInitialize() { registerIsolated(); }

    private static void build(GameTestHelper h, BlockPos pos) {
        var world = h.getLevel();
        for (var dir : Direction.Plane.HORIZONTAL) world.setBlockAndUpdate(pos.relative(dir, 3), frame.defaultBlockState());
        for (int x : new int[]{-2, 2}) for (int z : new int[]{-2, 2}) {
            world.setBlockAndUpdate(pos.offset(x, 0, z), frame.defaultBlockState());
            for (int y = 1; y <= 3; y++) world.setBlockAndUpdate(pos.offset(x, y, z), pylon.defaultBlockState());
        }
        world.setBlockAndUpdate(pos, core.defaultBlockState());
    }

    private static GenesisCoreBlockEntity at(GameTestHelper h, BlockPos pos) {
        var be = h.getLevel().getBlockEntity(pos);
        h.assertTrue(be instanceof GenesisCoreBlockEntity, "Missing Genesis core at " + pos);
        return (GenesisCoreBlockEntity) be;
    }

    private static CompoundTag saved(GameTestHelper h, BlockPos pos) {
        return at(h, pos).saveWithoutMetadata(h.getLevel().registryAccess());
    }

    private static ItemInteractionResult use(GameTestHelper h, BlockPos pos, ItemStack held, GameType mode) {
        var world = h.getLevel();
        // GameTestHelper's mock always reports isSpectator() == false, even after a mode change.
        var profile = new GameProfile(UUID.randomUUID(), "genesis-test");
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(world.getServer(), world, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        var players = world.getServer().getPlayerList();
        players.placeNewPlayer(connection, player, cookie);
        try {
            player.setGameMode(mode);
            h.assertTrue(player.gameMode.getGameModeForPlayer() == mode
                    && player.isSpectator() == (mode == GameType.SPECTATOR), "Wrong test player mode");
            player.setPos(Vec3.atBottomCenterOf(pos.south()));
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            var hit = new BlockHitResult(pos.getCenter(), Direction.UP, pos, false);
            return core.useItemOn(held, world.getBlockState(pos), world, pos, player, InteractionHand.MAIN_HAND, hit);
        } finally {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            players.remove(player);
            channel.finishAndReleaseAll();
        }
    }

    private static void start(GameTestHelper h, BlockPos pos) {
        var seeds = new ItemStack(seed, 2);
        h.assertTrue(use(h, pos, seeds, GameType.SURVIVAL) == ItemInteractionResult.CONSUME
                && seeds.getCount() == 1 && saved(h, pos).getInt("stage") == KINDLING, "Expected one seed");
        h.assertTrue(use(h, pos, seeds, GameType.SURVIVAL) == ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION
                && seeds.getCount() == 1, "Consumed a second seed");
    }

    private static long pay(GameTestHelper h, BlockPos pos, long amount) {
        var input = EnergyStorage.SIDED.find(h.getLevel(), pos, Direction.DOWN);
        try (var tx = Transaction.openOuter()) {
            long accepted = input.insert(amount, tx);
            tx.commit();
            return accepted;
        }
    }

    @GameTest(template = "singulo:huge", timeoutTicks = 250)
    public void genesisRequiresWholeCradleAndPrimordialSeed(GameTestHelper h) {
        var world = h.getLevel();
        var pos = h.absolutePos(CENTER);
        var top = pos.offset(-2, 3, 2);
        build(h, pos);
        world.setBlockAndUpdate(top, Blocks.AIR.defaultBlockState());
        var held = new ItemStack(seed);
        h.startSequence().thenIdle(45).thenExecute(() -> {
            h.assertTrue(saved(h, pos).getInt("stage") == UNFORMED && pay(h, pos, RATE) == 0
                    && use(h, pos, held, GameType.SURVIVAL) == ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION
                    && held.getCount() == 1, "An incomplete pylon accepted a seed or power");
            world.setBlockAndUpdate(top, pylon.defaultBlockState());
        }).thenIdle(42).thenExecute(() -> {
            var vessel = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("micro_black_hole_vessel")));
            h.assertTrue(!vessel.isEmpty() && use(h, pos, vessel, GameType.SURVIVAL)
                    == ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION && vessel.getCount() == 1
                    && saved(h, pos).getInt("stage") == CRADLE && pay(h, pos, RATE) == 0,
                    "A vessel or energy bypassed the primordial seed");
            use(h, pos, held, GameType.SPECTATOR);
            h.assertTrue(held.getCount() == 1 && saved(h, pos).getInt("stage") == CRADLE, "Spectator ignited the core");
            world.setBlockAndUpdate(pos.east(3), Blocks.AIR.defaultBlockState());
        }).thenIdle(42).thenExecute(() -> {
            use(h, pos, held, GameType.SURVIVAL);
            var tag = saved(h, pos);
            h.assertTrue(!tag.getBoolean("formed") && tag.getInt("stage") == CRADLE
                    && held.getCount() == 1, "Broken cradle consumed seed");
            world.setBlockAndUpdate(pos.east(3), frame.defaultBlockState());
        }).thenIdle(42).thenExecute(() -> {
            use(h, pos, held, GameType.CREATIVE);
            h.assertTrue(held.getCount() == 1 && saved(h, pos).getInt("stage") == KINDLING, "Creative seed consumed");
        }).thenSucceed();
    }

    @GameTest(template = "singulo:huge", timeoutTicks = 1650)
    public void genesisChargesAtSharedTickRateThroughLastFE(GameTestHelper h) {
        var pos = h.absolutePos(CENTER);
        build(h, pos);
        long[] paid = {0};
        h.onEachTick(() -> {
            if (paid[0] > 0 && paid[0] < TARGET - 1) {
                paid[0] += pay(h, pos, Math.min(RATE, TARGET - 1 - paid[0]));
            }
        });
        h.startSequence().thenIdle(5).thenExecute(() -> {
            start(h, pos);
            var input = EnergyStorage.SIDED.find(h.getLevel(), pos, Direction.UP);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(input.getCapacity() == 4 * RATE && input.insert(Long.MAX_VALUE, tx) == RATE
                        && input.extract(1, tx) == 0, "Original capacity, input or extraction gate changed");
            }
            h.assertTrue(input.getAmount() == 0, "An aborted transfer charged the core");
            try (var tx = Transaction.openOuter()) {
                long first = input.insert(123, tx);
                tx.commit();
                paid[0] = first;
            }
            h.assertTrue(paid[0] == 123 && pay(h, pos, RATE * 3) == RATE - 123 && pay(h, pos, 1) == 0,
                    "Rollback or another face bypassed the shared budget");
            paid[0] = RATE;
        }).thenWaitUntil(() -> h.assertTrue(paid[0] == TARGET - 1, "Failed to transfer the kindling budget"))
        .thenIdle(3).thenExecute(() -> {
            var tag = saved(h, pos);
            h.assertTrue(tag.getInt("stage") == KINDLING && tag.getDouble("charge") == TARGET - 1
                    && tag.getLong("buffer") == 0 && tag.getInt("next_surge") == 700, "Ignited one FE early");
            h.assertTrue(pay(h, pos, 1) == 1, "Last FE refused");
        }).thenIdle(2).thenExecute(() -> {
            var tag = saved(h, pos);
            h.assertTrue(tag.getInt("stage") == STABILIZING && tag.getDouble("charge") == TARGET
                    && tag.getLong("buffer") == 0 && tag.getFloat("instability") == 0
                    && tag.getInt("next_surge") == 600 && tag.getInt("next_event") == 500,
                    "Incorrect stabilization handoff");
        }).thenSucceed();
    }

    @GameTest(template = "singulo:huge", timeoutTicks = 250)
    public void genesisStoppedChargeSurvivesRestartAndRepair(GameTestHelper h) {
        var world = h.getLevel();
        boolean persistent = PHASE.equals("seed") || PHASE.equals("reopen");
        // A separate chunk survives GameTest structure removal between dedicated servers.
        var pos = persistent ? new BlockPos(98_312, world.getMinBuildHeight() + 12, -98_312) : h.absolutePos(CENTER);
        int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
        if (persistent) {
            world.setChunkForced(cx, cz, true);
            world.getChunk(cx, cz);
        }
        long pending = 123_456_789L;
        var sequence = h.startSequence();
        if (!PHASE.equals("reopen")) {
            build(h, pos);
            sequence.thenWaitUntil(() -> h.assertTrue(saved(h, pos).getInt("stage") == CRADLE, "No cradle"))
            .thenExecute(() -> {
                start(h, pos);
                h.assertTrue(pay(h, pos, RATE) == RATE, "First deposit failed");
            }).thenIdle(2).thenExecute(() -> {
                h.assertTrue(pay(h, pos, pending) == pending, "Pending deposit failed");
                at(h, pos).toggleFeed();
            });
        }
        sequence.thenIdle(5).thenExecute(() -> {
            var tag = saved(h, pos);
            h.assertTrue(tag.getBoolean("formed") && tag.getInt("stage") == KINDLING && tag.getBoolean("manual_stop")
                    && !tag.getBoolean("feeding") && tag.getDouble("charge") == RATE && tag.getLong("buffer") == pending
                    && pay(h, pos, 1) == 0, "Lost a paused deposit, stop flag or charge");
            System.out.println("SINGULO_GENESIS " + PHASE + " charge=" + tag.getDouble("charge")
                    + " buffer=" + tag.getLong("buffer") + " manual_stop=" + tag.getBoolean("manual_stop"));
        });
        if (!PHASE.equals("seed")) {
            sequence.thenExecute(() -> {
                world.setBlockAndUpdate(pos.below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
                at(h, pos).toggleFeed();
            }).thenIdle(3).thenExecute(() -> {
                var tag = saved(h, pos);
                h.assertTrue(!tag.getBoolean("manual_stop") && !tag.getBoolean("feeding") && pay(h, pos, RATE) == 0
                        && tag.getLong("buffer") == pending, "Manual resume bypassed redstone");
                world.setBlockAndUpdate(pos.north(3), Blocks.AIR.defaultBlockState());
            }).thenIdle(42).thenExecute(() -> {
                world.setBlockAndUpdate(pos.below(), Blocks.AIR.defaultBlockState());
            }).thenIdle(3).thenExecute(() -> {
                var tag = saved(h, pos);
                h.assertTrue(!tag.getBoolean("formed") && tag.getInt("stage") == KINDLING && pay(h, pos, 1) == 0
                        && tag.getDouble("charge") == RATE && tag.getLong("buffer") == pending, "Broken frame lost FE");
                world.setBlockAndUpdate(pos.north(3), frame.defaultBlockState());
            }).thenIdle(42).thenExecute(() -> {
                var tag = saved(h, pos);
                h.assertTrue(tag.getDouble("charge") == RATE + pending && tag.getLong("buffer") == 0
                        && tag.getBoolean("feeding") && pay(h, pos, 1) == 1, "Repair failed to resume exactly once");
            });
        }
        sequence.thenExecute(() -> {
            if (persistent) world.setChunkForced(cx, cz, false);
        }).thenSucceed();
    }
}
