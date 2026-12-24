package io.github.genichimaruo.singulo.fabric;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.android.program.Program;
import io.github.genichimaruo.singulo.android.program.ProgramCardItem;
import io.github.genichimaruo.singulo.ruin.OrbitalDropPodPiece;
import io.github.genichimaruo.singulo.ruin.OrbitalDropPodStructure;
import io.github.genichimaruo.singulo.ruin.RuinCacheBlockEntity;
import io.github.genichimaruo.singulo.ruin.RuinDiscovery;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Opt-in normal generator probe. Only the archive terminal and its FE are supplied. */
final class OrbitalWorldgenProbe {
    private static final String ID = OrbitalDropPodPiece.RUIN_ID;

    static void inspect(MinecraftServer server, String phase) {
        var root = server.getWorldPath(LevelResource.ROOT).normalize();
        check(root.getFileName().toString().equals("orbital-probe"), "Use a disposable orbital-probe world");
        Path marker = root.resolve("singulo-orbital-probe.txt");
        boolean reopen = phase.equals("reopen");
        check(Files.exists(marker) == reopen, "Wrong orbital probe phase");
        var level = server.overworld();
        var key = ResourceKey.create(Registries.STRUCTURE, SinguloFabric.id(ID));
        var holder = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(key);
        check(holder.value() instanceof OrbitalDropPodStructure, "Wrong structure type");
        var found = level.getChunkSource().getGenerator().findNearestMapStructure(
                level, HolderSet.direct(holder), new BlockPos(0, 80, 0), 64, false);
        check(found != null && found.getSecond().is(key), "Original spread did not locate a crash");
        var chunk = new ChunkPos(found.getFirst());
        var start = level.getChunk(chunk.x, chunk.z).getStartForStructure(holder.value());
        check(start != null && start.isValid() && start.getPieces().size() == 1, "Missing natural piece");
        var piece = (OrbitalDropPodPiece) start.getPieces().getFirst();
        var pos = piece.center();
        var cache = (RuinCacheBlockEntity) level.getBlockEntity(pos);
        check(cache != null && cache.ruin().equals(ID) && !cache.placedByPlayer() && !cache.isSealed(),
                "Missing or misidentified crash cache");
        check(level.getBlockState(pos.above(piece.variant() == 0 ? 3 : 2)).is(OrbitalRuins.block("ruin_lamp_amber")),
                "Wrong pod/satellite geometry");
        var station = new BlockPos(chunk.getMinBlockX() + 8, level.getMaxBuildHeight() - 20, chunk.getMinBlockZ() + 8);
        String site = "variant=" + piece.variant() + " center=" + pos.toShortString();
        if (reopen) {
            try {
                check(Files.readString(marker).equals(site + "\n" + cache.saveWithoutMetadata(level.registryAccess())),
                        "Cache changed after restart");
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            check(level.getBlockEntity(station) instanceof ProcessingMachine machine
                    && machine.inventory().getItem(machine.outputSlot()).is(item("decoded_record"))
                    && machine.inventory().getItem(machine.outputSlot()).getCount() == 1,
                    "Restart lost decoded record");
            verifyProgram(server, cache);
            finish(server, phase, site);
            return;
        }

        check(cache.isEmpty(), "Natural cache was filled ahead of opening");
        var memory = collect(server, cache, piece.variant());
        check(level.getBlockState(station).isAir(), "Archive fixture position occupied");
        level.setChunkForced(chunk.x, chunk.z, true);
        level.setBlockAndUpdate(station, SinguloFabric.ARCHIVE_TERMINAL.defaultBlockState());
        var machine = (ProcessingMachine) level.getBlockEntity(station);
        machine.inventory().setItem(0, memory);
        int[] elapsed = {0}, paid = {0};
        ServerTickEvents.END_SERVER_TICK.register(ticking -> {
            if (server != ticking) return;
            check(++elapsed[0] <= 400, "Timed out decoding recovered memory");
            var output = machine.inventory().getItem(machine.outputSlot());
            if (output.isEmpty()) {
                if (machine.energy().getAmount() == 0 && paid[0] < 300) {
                    try (var tx = Transaction.openOuter()) {
                        check(machine.energy().insert(60, tx) == 60, "Wrong archive charge");
                        tx.commit();
                    }
                    paid[0]++;
                }
                return;
            }
            check(output.is(item("decoded_record")) && output.getCount() == 1 && machine.inventory().getItem(0).isEmpty()
                    && paid[0] == 300 && machine.energy().getAmount() == 0, "Wrong archive result or FE cost");
            level.setChunkForced(chunk.x, chunk.z, false);
            try {
                Files.writeString(marker, site + "\n" + cache.saveWithoutMetadata(level.registryAccess()));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            finish(server, phase, site);
        });
    }

    private static ItemStack collect(MinecraftServer server, RuinCacheBlockEntity cache, int variant) {
        var level = server.overworld();
        var pos = cache.getBlockPos();
        var profile = new GameProfile(UUID.randomUUID(), "orbitaltest");
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(server, level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        try {
            player.setGameMode(GameType.SURVIVAL);
            var face = variant == 0 ? Direction.NORTH
                    : level.getBlockState(pos.south()).is(OrbitalRuins.block("lab_frame")) ? Direction.EAST : Direction.SOUTH;
            var entry = Vec3.atBottomCenterOf(pos.relative(face));
            player.teleportTo(entry.x, entry.y, entry.z);
            check(player.getInventory().isEmpty() && !player.isCreative(), "Expected empty Survival inventory");
            player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(pos), face, pos, false));
            var menu = player.containerMenu;
            check(menu != player.inventoryMenu && cache.stillValid(player)
                    && RuinDiscovery.discovered(player).equals(List.of(new RuinDiscovery.Discovered(ID, pos))),
                    "Normal cache interaction or site discovery failed");
            verifyProgram(server, cache);
            var memory = item("crystal_memory");
            int before = cache.countItem(memory);
            int parts = 0;
            for (String id : List.of("particle_focus_lens", "gravity_well_core", "regenerative_plating",
                    "jamming_signal_core", "tactical_composite")) parts += cache.countItem(item(id));
            check(before >= 1 && before <= 2 && parts >= 1 && parts <= 2, "Wrong crystal or prototype pools");
            int slot = 0;
            while (!cache.getItem(slot).is(memory)) slot++;
            int destination = cache.getContainerSize();
            menu.clicked(slot, 0, ClickType.PICKUP, player);
            menu.clicked(destination, 1, ClickType.PICKUP, player);
            if (!menu.getCarried().isEmpty()) menu.clicked(slot, 0, ClickType.PICKUP, player);
            check(menu.getCarried().isEmpty() && player.getInventory().countItem(memory) == 1
                    && cache.countItem(memory) == before - 1, "Failed to transfer a single crystal");
            var claimed = player.getInventory().removeItem(menu.getSlot(destination).getContainerSlot(), 1);
            check(claimed.is(memory) && claimed.getCount() == 1, "Missing recovered crystal");
            return claimed;
        } finally {
            player.closeContainer();
            server.getPlayerList().remove(player);
            channel.finishAndReleaseAll();
        }
    }

    private static void verifyProgram(MinecraftServer server, RuinCacheBlockEntity cache) {
        int written = 0;
        for (int i = 0; i < cache.getContainerSize(); i++) {
            var card = cache.getItem(i);
            String source = ProgramCardItem.source(card);
            if (source.isBlank()) continue;
            written++;
            check(source.startsWith("# Archive-0") && Program.check(source) == null, "Invalid archived source");
            // Read-only recipe check. Never insert the blank or the preview result into the world.
            var grid = CraftingInput.of(2, 1, List.of(card.copy(), new ItemStack(card.getItem())));
            var recipe = server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, server.overworld()).orElseThrow();
            var remaining = recipe.value().getRemainingItems(grid);
            check(recipe.id().equals(SinguloFabric.id("crafting/program_card_copy"))
                    && ItemStack.matches(recipe.value().assemble(grid, server.registryAccess()), card)
                    && ItemStack.matches(remaining.get(0), card) && remaining.get(1).isEmpty(), "Wrong card copy/remainder");
        }
        check(written == 1, "Expected exactly one written sample");
    }

    private static net.minecraft.world.item.Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(SinguloFabric.id(id)).orElseThrow();
    }

    private static void finish(MinecraftServer server, String phase, String site) {
        System.out.println("SINGULO_ORBITAL_WORLDGEN_OK " + phase + " " + site);
        server.halt(false);
    }

    private static void check(boolean condition, String detail) {
        if (!condition) throw new IllegalStateException(detail);
    }
}
