package io.github.genichimaruo.singulo.ruin;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.GameType;

public final class SealedRecordGameTests implements ModInitializer, FabricGameTest {
    private static final String PHASE = System.getProperty("singulo.fabric.persistencePhase", "standard");
    private static Item record;

    @Override public void onInitialize() {
        record = Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("sealed_record"),
                new SealedRecordItem(new Item.Properties().rarity(Rarity.EPIC)));
    }

    // Use vanilla login/logout so playerdata saves the real attachment and hand together.
    private static void session(GameTestHelper h, UUID id, GameType mode, Consumer<ServerPlayer> action) {
        var level = h.getLevel();
        var profile = new GameProfile(id, "seal-" + id.toString().substring(0, 8));
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        var players = level.getServer().getPlayerList();
        players.placeNewPlayer(connection, player, cookie);
        try {
            player.setGameMode(mode);
            h.assertTrue(player.gameMode.getGameModeForPlayer() == mode, "Wrong player mode");
            action.accept(player);
        } finally {
            players.remove(player);
            channel.finishAndReleaseAll();
        }
    }

    private static void read(GameTestHelper h, ServerPlayer player, int remaining, String... expected) {
        var hand = InteractionHand.OFF_HAND;
        var stack = player.getItemInHand(hand);
        h.assertTrue(stack.is(record) && stack.getCount() == remaining + 1, "Wrong sealed stack before use");
        var result = player.gameMode.useItem(player, h.getLevel(), stack, hand);
        h.assertTrue(result == InteractionResult.CONSUME && player.getItemInHand(hand).getCount() == remaining
                && AncientRecords.decoded(player).equals(List.of(expected)), "Expected one payment and one ordered entry");
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void archiveCompletionRequiresAllPublicRecords(GameTestHelper h) {
        var goal = h.getLevel().getServer().getAdvancements().get(SinguloFabric.id("records"));
        h.assertTrue(goal != null, "Missing archive challenge");
        var owner = UUID.randomUUID();
        session(h, owner, GameType.SURVIVAL, p -> {
            var progress = p.getAdvancements().getOrStartProgress(goal);
            p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(record));
            read(h, p, 0, "h01");
            var decoded = BuiltInRegistries.ITEM.get(SinguloFabric.id("decoded_record"));
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(decoded, 21));
            for (int i = 1; i <= 20; i++) {
                h.assertTrue(!progress.isDone(), "Premature award before public entry " + i);
                var result = p.gameMode.useItem(p, h.getLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
                var history = AncientRecords.decoded(p);
                h.assertTrue(result == InteractionResult.CONSUME && p.getMainHandItem().getCount() == 21 - i
                        && history.size() == i + 1 && history.get(i).equals(i < 10 ? "r0" + i : "r" + i),
                        "Expected exactly one paid public entry " + i);
            }
            h.assertTrue(progress.isDone(), "Final decoded record did not complete the challenge");
        });
        session(h, UUID.randomUUID(), GameType.SURVIVAL, other -> h.assertTrue(
                !other.getAdvancements().getOrStartProgress(goal).isDone(), "Another owner received credit"));
        session(h, owner, GameType.SURVIVAL, p -> {
            var progress = p.getAdvancements().getOrStartProgress(goal);
            var history = AncientRecords.decoded(p);
            h.assertTrue(progress.isDone() && history.size() == 21 && p.getMainHandItem().getCount() == 1,
                    "Challenge or history lost on login");
            h.assertTrue(p.getAdvancements().revoke(goal, "done"), "Expected completed challenge");
            var held = p.getMainHandItem().copy();
            var result = p.gameMode.useItem(p, h.getLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
            h.assertTrue(result == InteractionResult.FAIL && ItemStack.matches(held, p.getMainHandItem())
                    && history.equals(AncientRecords.decoded(p)) && !progress.isDone(),
                    "A redundant read consumed an item or replayed the milestone");
        });
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void sealedRecordResumesOwnerHistoryAndStack(GameTestHelper h) {
        var owner = PHASE.equals("standard") ? UUID.randomUUID() : UUID.fromString("2d0b8e22-87c9-4b87-8f64-ac1e3ad54405");
        if (!PHASE.equals("reopen")) {
            session(h, owner, GameType.SURVIVAL, p -> {
                h.assertTrue(AncientRecords.decoded(p).isEmpty(), "Expected a fresh test owner");
                p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(record, 4));
                read(h, p, 3, "h01");
                h.assertTrue("r01".equals(AncientRecords.learnNext(p)), "Hidden entries advanced the public order");
            });
        }
        if (!PHASE.equals("seed")) {
            session(h, owner, GameType.SURVIVAL, p -> {
                h.assertTrue(AncientRecords.decoded(p).equals(List.of("h01", "r01")), "Owner history lost on login");
                read(h, p, 2, "h01", "r01", "h02");
                read(h, p, 1, "h01", "r01", "h02", "h03");
                var held = p.getOffhandItem().copy();
                var result = p.gameMode.useItem(p, h.getLevel(), p.getOffhandItem(), InteractionHand.OFF_HAND);
                h.assertTrue(result == InteractionResult.FAIL && ItemStack.matches(held, p.getOffhandItem())
                        && AncientRecords.decoded(p).equals(List.of("h01", "r01", "h02", "h03")),
                        "Completion must keep the record and every learned ID");
                h.assertTrue("r02".equals(AncientRecords.learnNext(p)), "Public sequence did not resume");
            });
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void sealedRecordFillsFirstGapWithoutChargingCreative(GameTestHelper h) {
        session(h, UUID.randomUUID(), GameType.CREATIVE, p -> {
            h.assertTrue(AncientRecords.decoded(p).isEmpty(), "Another owner's progress leaked");
            // Pre-existing out-of-order history, including an ID outside both reading orders.
            for (String id : List.of("r04", "h02", "other")) AncientRecords.learnNext(p, List.of(id));
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(record));
            for (String next : List.of("h01", "h03")) {
                int size = AncientRecords.decoded(p).size();
                // Call item use directly so creative game-mode stack restoration cannot mask a charge.
                var result = p.getMainHandItem().use(h.getLevel(), p, InteractionHand.MAIN_HAND);
                var have = AncientRecords.decoded(p);
                h.assertTrue(result.getResult() == InteractionResult.CONSUME && have.size() == size + 1
                        && have.get(size).equals(next) && p.getMainHandItem().is(record)
                        && p.getMainHandItem().getCount() == 1, "Wrong first missing entry or creative payment");
            }
            h.assertTrue(AncientRecords.decoded(p).equals(List.of("r04", "h02", "other", "h01", "h03")),
                    "Existing history changed");
        });
        h.succeed();
    }
}
