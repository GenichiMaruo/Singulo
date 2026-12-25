package io.github.genichimaruo.singulo.genesis;

import static io.github.genichimaruo.singulo.genesis.GenesisCoreBlockEntity.*;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;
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
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import team.reborn.energy.api.EnergyStorage;

public final class GenesisKindlingGameTests implements ModInitializer, FabricGameTest {
    private static final String PHASE = System.getProperty("singulo.fabric.persistencePhase", "standard");
    private static final BlockPos CENTER = new BlockPos(5, 2, 5);
    private static final long MAINTENANCE = 100_000_000L;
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
        }).thenWaitUntil(() -> h.assertTrue(saved(h, pos).getInt("stage") == STABILIZING, "No handoff"))
        .thenExecute(() -> {
            var tag = saved(h, pos);
            h.assertTrue(tag.getInt("stage") == STABILIZING && tag.getDouble("charge") == TARGET
                    && tag.getLong("buffer") == 0 && tag.getFloat("instability") == 0
                    && tag.getInt("next_surge") == 600 && tag.getInt("next_event") == 500,
                    "Incorrect stabilization handoff");
            h.assertTrue(pay(h, pos, MAINTENANCE - 1) == MAINTENANCE - 1, "Partial upkeep rejected");
        }).thenIdle(1).thenExecute(() -> {
            var tag = saved(h, pos);
            h.assertTrue(tag.getDouble("progress") == 0 && tag.getLong("buffer") == 0
                    && tag.getInt("next_surge") == 599 && tag.getInt("next_event") == 499,
                    "An underfunded tick must spend its partial deposit without progress");
            h.assertTrue(pay(h, pos, RATE + 1) == RATE && pay(h, pos, 1) == 0, "Maintenance bypassed the input cap");
        }).thenIdle(1).thenExecute(() -> {
            var tag = saved(h, pos);
            h.assertTrue(tag.getDouble("progress") == 1 && tag.getLong("buffer") == 9 * MAINTENANCE,
                    "The next paid tick must advance exactly once");
            at(h, pos).toggleFeed();
        }).thenIdle(1).thenExecute(() -> {
            var tag = saved(h, pos);
            h.assertTrue(tag.getDouble("progress") == 1 && tag.getLong("buffer") == 8 * MAINTENANCE
                    && tag.getFloat("instability") == 0 && pay(h, pos, RATE) == 0,
                    "Manual stop must spend stored upkeep without crediting progress");
            h.getLevel().setBlockAndUpdate(pos.below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            at(h, pos).toggleFeed();
        }).thenIdle(1).thenExecute(() -> {
            var tag = saved(h, pos);
            h.assertTrue(!tag.getBoolean("manual_stop") && !tag.getBoolean("feeding") && pay(h, pos, RATE) == 0
                    && tag.getDouble("progress") == 1 && tag.getLong("buffer") == 7 * MAINTENANCE,
                    "Redstone failed to hold the feed off");
            h.getLevel().setBlockAndUpdate(pos.below(), Blocks.AIR.defaultBlockState());
        }).thenIdle(1).thenExecute(() -> {
            var tag = saved(h, pos);
            h.assertTrue(tag.getDouble("progress") == 2 && tag.getLong("buffer") == 6 * MAINTENANCE
                    && pay(h, pos, 1) == 1, "Clearing redstone failed to resume paid work");
        }).thenSucceed();
    }

    @GameTest(template = "singulo:huge", timeoutTicks = 250)
    public void genesisStoppedChargeSurvivesRestartAndRepair(GameTestHelper h) {
        var world = h.getLevel();
        boolean persistent = PHASE.equals("seed") || PHASE.equals("reopen");
        // A separate chunk survives GameTest structure removal between dedicated servers.
        var pos = persistent ? new BlockPos(98_312, world.getMinBuildHeight() + 12, -98_312) : h.absolutePos(CENTER);
        int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
        if (persistent) world.setChunkForced(cx, cz, true);
        var initial = persistent ? world.getChunk(cx, cz).getFullStatus() : null;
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
        } else {
            // Seed waits for a live CRADLE tick. On reopen the saved flags already look ready,
            // even when getChunk returned a readable chunk whose block entities cannot tick yet.
            long key = ChunkPos.asLong(pos);
            long requested = h.getTick();
            boolean entities = world.areEntitiesLoaded(key);
            boolean inRange = world.shouldTickBlocksAt(key);
            sequence.thenWaitUntil(() -> {
                var chunk = world.getChunkSource().getChunkNow(cx, cz);
                h.assertTrue(chunk != null && chunk.getFullStatus().isOrAfter(FullChunkStatus.BLOCK_TICKING)
                        && world.areEntitiesLoaded(key) && world.shouldTickBlocksAt(key),
                        "Genesis chunk not ticking: status=" + (chunk == null ? "absent" : chunk.getFullStatus())
                                + " entities=" + world.areEntitiesLoaded(key) + " inRange=" + world.shouldTickBlocksAt(key));
            }).thenExecute(() -> System.out.println("SINGULO_GENESIS_CHUNK reopen initial=" + initial
                    + " entities=" + entities + " inRange=" + inRange + " readyAfter=" + (h.getTick() - requested)));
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
                h.assertTrue(world.setBlockAndUpdate(pos.north(3), Blocks.AIR.defaultBlockState()), "Frame not removed");
            }).thenIdle(42).thenExecute(() -> {
                var blocked = saved(h, pos);
                System.out.println("SINGULO_GENESIS_BEFORE_RELEASE formed=" + blocked.getBoolean("formed")
                        + " feeding=" + blocked.getBoolean("feeding") + " charge=" + blocked.getDouble("charge")
                        + " buffer=" + blocked.getLong("buffer"));
                world.setBlockAndUpdate(pos.below(), Blocks.AIR.defaultBlockState());
            }).thenIdle(3).thenExecute(() -> {
                var tag = saved(h, pos);
                long accepted = pay(h, pos, 1);
                String state = "formed=" + tag.getBoolean("formed") + " stage=" + tag.getInt("stage")
                        + " feeding=" + tag.getBoolean("feeding") + " accepted=" + accepted
                        + " charge=" + tag.getDouble("charge") + " buffer=" + tag.getLong("buffer");
                System.out.println("SINGULO_GENESIS_BROKEN " + state);
                h.assertTrue(!tag.getBoolean("formed"), "Broken frame still formed: " + state);
                h.assertTrue(tag.getInt("stage") == KINDLING, "Broken frame changed stage: " + state);
                h.assertTrue(tag.getBoolean("feeding"), "Redstone still masks the broken frame: " + state);
                h.assertTrue(accepted == 0, "Broken frame accepted FE: " + state);
                h.assertTrue(tag.getDouble("charge") == RATE, "Broken frame changed charge: " + state);
                h.assertTrue(tag.getLong("buffer") == pending, "Broken frame changed buffer: " + state);
                world.setBlockAndUpdate(pos.north(3), frame.defaultBlockState());
            }).thenIdle(42).thenExecute(() -> {
                var tag = saved(h, pos);
                h.assertTrue(tag.getBoolean("formed") && tag.getDouble("charge") == RATE + pending && tag.getLong("buffer") == 0
                        && tag.getBoolean("feeding") && pay(h, pos, 1) == 1, "Repair failed to resume exactly once");
                System.out.println("SINGULO_GENESIS_REPAIRED charge=" + tag.getDouble("charge")
                        + " buffer=" + tag.getLong("buffer") + " accepted=1");
            });
        }
        sequence.thenExecute(() -> {
            if (persistent) world.setChunkForced(cx, cz, false);
        }).thenSucceed();
    }

    @GameTest(template = "singulo:huge", timeoutTicks = 10500)
    public void genesisSurgeCollapseAndPaidStabilizationReachBirth(GameTestHelper h) {
        var pos = h.absolutePos(CENTER);
        build(h, pos);
        boolean[] replayed = {!PHASE.equals("reopen")};
        if (PHASE.equals("reopen")) checkSavedBirths(h, () -> replayed[0] = true);
        // First ignore warnings to cause one real collapse, then stop feeding during each warning.
        class Run {
            int paid, warnings;
            boolean started, collapsed;
            float beforeSurge;
            int elapsed;
            long galaxy;
            CompoundTag beforeSky, afterSky;

            void checkBirth(CompoundTag tag) {
                var galaxies = GenesisGalaxies.get(h.getLevel().getServer());
                int expected = Math.min(elapsed, 600);
                h.assertTrue(tag.getInt("birth") == expected && tag.getInt("stage") == (elapsed < 600 ? BIRTH : COMPLETE)
                        && tag.getLong("galaxy") == galaxy && tag.getDouble("progress") == 4800
                        && tag.getLong("buffer") == 0 && pay(h, pos, RATE) == 0, "Incorrect birth tick " + elapsed);
                int index = galaxies.seeds().indexOf(galaxy);
                h.assertTrue(elapsed < 420 ? index == -1 : index >= 0 && index == galaxies.seeds().lastIndexOf(galaxy)
                        && galaxies.traits().get(index) == tag.getInt("galaxy_traits"), "Wrong registration at " + elapsed);
                if (elapsed == 419) beforeSky = tag;
                if (elapsed == 420) afterSky = tag;
                if (elapsed == 605) {
                    h.assertTrue(replayed[0], "Saved birth replay never completed");
                    if (PHASE.equals("seed")) saveBirthCopies(h, beforeSky, afterSky, tag);
                    System.out.println("SINGULO_BIRTH " + PHASE + " galaxy=" + galaxy + " registered=420 complete=600");
                    h.succeed();
                }
                elapsed++;
            }

            void tick() {
                if (!started) return;
                var tag = saved(h, pos);
                int stage = tag.getInt("stage");
                if (stage == KINDLING) {
                    h.assertTrue(pay(h, pos, RATE) == RATE, "Kindling failed");
                    return;
                }
                int surge = tag.getInt("surge");
                double progress = tag.getDouble("progress");
                if (elapsed > 0) {
                    checkBirth(tag);
                    return;
                }
                if (stage == BIRTH) {
                    h.assertTrue(collapsed && paid == 6001 && progress == 4800 && tag.getInt("birth") == 0
                            && surge == 0 && tag.getLong("buffer") == 0 && pay(h, pos, RATE) == 0
                            && tag.getLong("galaxy") == pos.asLong() * 31 + h.getLevel().getGameTime(),
                            "Wrong birth handoff or maintenance total");
                    System.out.println("SINGULO_STABILIZED paid=" + paid + " progress=" + progress + " warnings=" + warnings);
                    galaxy = tag.getLong("galaxy");
                    checkBirth(tag);
                    return;
                }
                h.assertTrue(stage == STABILIZING && tag.getLong("buffer") == 0, "Unexpected phase or residual charge");
                if (surge == 280) {
                    warnings++;
                    if (warnings == 1) {
                        h.assertTrue(paid == 600, "First warning must follow 600 ticks");
                        beforeSurge = tag.getFloat("instability");
                    }
                    h.assertTrue(tag.getInt("next_surge") >= 600 && tag.getInt("next_surge") < 900, "Bad surge interval");
                }
                if (warnings == 1 && surge == 201)
                    h.assertTrue(paid == 679 && tag.getFloat("instability") == beforeSurge, "Warning raised instability");
                if (warnings == 1 && surge == 200)
                    h.assertTrue(paid == 680 && tag.getFloat("instability") == beforeSurge + 0.3F, "Wrong surge start");
                if (!collapsed && progress < paid) {
                    h.assertTrue(warnings == 2 && progress == paid - 1201 && tag.getFloat("instability") == 40
                            && surge == 0 && tag.getInt("next_surge") == 500, "Incorrect collapse penalty");
                    collapsed = true;
                }
                h.assertTrue(progress == paid - (collapsed ? 1201 : 0), "Unexpected progress per paid tick");
                boolean stop = collapsed && surge > 0;
                if (tag.getBoolean("manual_stop") != stop) at(h, pos).toggleFeed();
                if (stop) {
                    h.assertTrue(pay(h, pos, MAINTENANCE) == 0, "Surge stop accepted payment");
                } else {
                    h.assertTrue(pay(h, pos, MAINTENANCE) == MAINTENANCE, "Maintenance refused");
                    paid++;
                }
            }
        }
        var run = new Run();
        h.onEachTick(run::tick);
        h.runAfterDelay(5, () -> {
            start(h, pos);
            run.started = true;
        });
    }

    // Compare the live world on reopen. The side file is never loaded into the machine.
    private static void checkPausedCore(GameTestHelper h, CompoundTag snapshot) {
        var file = h.getLevel().getServer().getWorldPath(LevelResource.ROOT).resolve("singulo-stabilization.nbt");
        snapshot.remove("intake"); // The moving average keeps decaying while the structure is broken.
        try {
            if (PHASE.equals("seed")) {
                try (var out = new DataOutputStream(Files.newOutputStream(file))) {
                    NbtIo.write(snapshot, out);
                }
            } else if (PHASE.equals("reopen")) {
                try (var in = new DataInputStream(Files.newInputStream(file))) {
                    h.assertTrue(snapshot.equals(NbtIo.read(in, NbtAccounter.create(1L << 20))),
                            "Restart changed charge, buffer, stop or stabilization state");
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @GameTest(template = "singulo:huge", timeoutTicks = 2400)
    public void genesisBrokenStabilizerRetainsWarningAcrossRestart(GameTestHelper h) {
        var world = h.getLevel();
        boolean persistent = PHASE.equals("seed") || PHASE.equals("reopen");
        var pos = persistent ? new BlockPos(98_568, world.getMinBuildHeight() + 12, -98_312) : h.absolutePos(CENTER);
        int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
        if (persistent) {
            world.setChunkForced(cx, cz, true);
            world.getChunk(cx, cz);
        }
        var top = pos.offset(2, 3, -2);
        var sequence = h.startSequence();
        if (!PHASE.equals("reopen")) {
            build(h, pos);
            sequence.thenWaitUntil(() -> h.assertTrue(saved(h, pos).getInt("stage") == CRADLE, "No cradle"))
                    .thenExecute(() -> start(h, pos));
            h.onEachTick(() -> {
                var tag = saved(h, pos);
                if (tag.getInt("stage") == KINDLING) pay(h, pos, RATE);
                if (tag.getInt("stage") != STABILIZING || !tag.getBoolean("formed") || tag.getBoolean("manual_stop")) return;
                if (tag.getInt("surge") == 0) {
                    h.assertTrue(pay(h, pos, MAINTENANCE) == MAINTENANCE, "Maintenance failed before warning");
                } else if (tag.getInt("surge") == 280 || world.isEmptyBlock(top)) {
                    // Keep a reserve until the next 40-tick structure scan discovers the missing pylon.
                    pay(h, pos, RATE);
                }
            });
            sequence.thenWaitUntil(() -> h.assertTrue(saved(h, pos).getInt("surge") == 280, "No first warning"))
                    .thenExecute(() -> world.setBlockAndUpdate(top, Blocks.AIR.defaultBlockState()));
            sequence.thenWaitUntil(() -> h.assertTrue(!saved(h, pos).getBoolean("formed"), "Missing pylon undetected"))
                    .thenExecute(() -> at(h, pos).toggleFeed());
        }
        CompoundTag[] stopped = {null};
        sequence.thenIdle(5).thenExecute(() -> {
            var tag = saved(h, pos);
            h.assertTrue(tag.getInt("stage") == STABILIZING && !tag.getBoolean("formed") && tag.getBoolean("manual_stop")
                    && !tag.getBoolean("feeding") && tag.getLong("buffer") >= MAINTENANCE && tag.getLong("buffer") <= 4 * RATE
                    && tag.getDouble("charge") == TARGET && tag.getDouble("progress") >= 600
                    && tag.getInt("surge") >= 240 && tag.getInt("surge") <= 280 && pay(h, pos, 1) == 0,
                    "Missing paused stabilization state");
            checkPausedCore(h, tag);
            stopped[0] = tag;
            System.out.println("SINGULO_STABILIZATION " + PHASE + " progress=" + tag.getDouble("progress")
                    + " buffer=" + tag.getLong("buffer") + " surge=" + tag.getInt("surge"));
        });
        if (!PHASE.equals("seed")) {
            sequence.thenExecute(() -> at(h, pos).toggleFeed()).thenIdle(4).thenExecute(() -> {
                var tag = saved(h, pos);
                h.assertTrue(pay(h, pos, RATE) == 0 && tag.getLong("buffer") == stopped[0].getLong("buffer")
                        && tag.getDouble("progress") == stopped[0].getDouble("progress")
                        && tag.getInt("surge") == stopped[0].getInt("surge"), "Unformed core advanced");
                world.setBlockAndUpdate(top, pylon.defaultBlockState());
            }).thenWaitUntil(() -> h.assertTrue(saved(h, pos).getBoolean("formed"), "Repair undetected"))
            .thenExecute(() -> {
                var tag = saved(h, pos);
                h.assertTrue(tag.getDouble("progress") == stopped[0].getDouble("progress") + 1
                        && tag.getInt("surge") == stopped[0].getInt("surge") - 1
                        && tag.getLong("buffer") == stopped[0].getLong("buffer") - MAINTENANCE
                        && pay(h, pos, MAINTENANCE) == MAINTENANCE, "Repair did not resume exactly once");
            });
        }
        sequence.thenExecute(() -> {
            if (persistent) world.setChunkForced(cx, cz, false);
        }).thenSucceed();
    }

    // Keep snapshots in a distant, non-ticking world chunk. The paid run above is the source
    // of the first three copies. The last two isolate a pending distinct seed and a retired one.
    private static BlockPos copies(GameTestHelper h) {
        var pos = new BlockPos(99_076, h.getLevel().getMinBuildHeight() + 12, -98_312);
        h.getLevel().getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        return pos;
    }

    private static void saveBirthCopies(GameTestHelper h, CompoundTag before, CompoundTag after, CompoundTag done) {
        var pos = copies(h);
        long galaxy = done.getLong("galaxy");
        var pending = before.copy();
        pending.putLong("galaxy", ~galaxy);
        pending.putInt("galaxy_traits", 17);
        pending.putBoolean("manual_stop", true);
        var retired = after.copy();
        retired.putLong("galaxy", galaxy ^ 1L);
        int i = 0;
        for (var tag : List.of(before, after, done, pending, retired)) {
            var target = pos.east(i++);
            h.getLevel().setBlockAndUpdate(target, core.defaultBlockState());
            var be = at(h, target);
            be.loadCustomOnly(tag, h.getLevel().registryAccess());
            be.setChanged();
            h.assertTrue(saved(h, target).equals(tag), "Birth snapshot failed to round-trip");
        }
    }

    private static void checkSavedBirths(GameTestHelper h, Runnable verified) {
        var world = h.getLevel();
        var pos = copies(h);
        var data = GenesisGalaxies.get(world.getServer());
        long galaxy = saved(h, pos).getLong("galaxy");
        h.assertTrue(data.seeds().equals(List.of(galaxy)) && data.traits().equals(List.of(0))
                && saved(h, pos).getInt("birth") == 419 && saved(h, pos.east()).getInt("birth") == 420
                && saved(h, pos.east(2)).getInt("stage") == COMPLETE
                && saved(h, pos.east(3)).getInt("birth") == 419 && saved(h, pos.east(4)).getInt("birth") == 420,
                "Reopen lost the registered galaxy or the persisted birth checkpoints");
        int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
        world.setChunkForced(cx, cz, true);
        // Forcing the chunk requests ticking asynchronously. Count from its first actual
        // block-entity tick, not from the time the server received the ticket.
        h.startSequence().thenWaitUntil(() -> h.assertTrue(saved(h, pos).getInt("birth") != 419,
                "Birth chunk did not begin ticking")).thenExecute(() -> {
            h.assertTrue(saved(h, pos).getInt("birth") == 420 && saved(h, pos.east()).getInt("birth") == 421
                    && data.seeds().equals(List.of(galaxy, ~galaxy)) && data.traits().equals(List.of(0, 17)),
                    "First restored tick did not register the pending seed exactly once");
        }).thenIdle(179).thenExecute(() -> {
            h.assertTrue(saved(h, pos).getInt("birth") == 599 && saved(h, pos).getInt("stage") == BIRTH
                    && saved(h, pos.east()).getInt("stage") == COMPLETE, "Restored birth completed early or late");
        }).thenIdle(1).thenExecute(() -> {
            try {
                for (int i = 0; i < 5; ++i) {
                    var tag = saved(h, pos.east(i));
                    h.assertTrue(tag.getInt("stage") == COMPLETE && tag.getInt("birth") == 600
                            && !tag.getBoolean("formed"), "Unassembled birth copy did not finish " + i);
                }
                h.assertTrue(data.seeds().equals(List.of(galaxy, ~galaxy)) && data.traits().equals(List.of(0, 17)),
                        "Duplicated an existing seed, missed the pending one or restored a retired seed");
                verified.run();
                System.out.println("SINGULO_BIRTH_REOPEN galaxy=" + galaxy + " checkpoints=419,420,600 entries=2");
            } finally {
                world.setChunkForced(cx, cz, false);
            }
        });
    }

    @GameTest(template = "singulo:cold_chain")
    public void genesisGalaxiesPreserveLegacyOrderAndEvictPairs(GameTestHelper h) {
        var registries = h.getLevel().registryAccess();
        var legacy = new CompoundTag();
        legacy.putLongArray("seeds", new long[]{11L, 22L});
        var data = GenesisGalaxies.load(legacy, registries);
        h.assertTrue(data.traits().equals(List.of(0, 0)), "Missing legacy traits must default to zero");
        data.add(11L, 99);
        h.assertTrue(!data.isDirty() && data.seeds().equals(List.of(11L, 22L)) && data.traits().equals(List.of(0, 0)),
                "A duplicate changed the galaxy list");
        for (int i = 3; i <= 9; i++) data.add(11L * i, i);
        var tag = data.save(new CompoundTag(), registries);
        var copy = GenesisGalaxies.load(tag, registries);
        h.assertTrue(data.isDirty() && tag.getLongArray("seeds").length == 8 && tag.getIntArray("traits").length == 8
                && copy.seeds().equals(List.of(22L, 33L, 44L, 55L, 66L, 77L, 88L, 99L))
                && copy.traits().equals(List.of(0, 3, 4, 5, 6, 7, 8, 9)), "Oldest seed and trait were not evicted together");
        h.succeed();
    }
}
