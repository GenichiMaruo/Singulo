package io.github.genichimaruo.singulo.item;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

public final class DimensionalPocketGameTests implements ModInitializer, FabricGameTest {
    private static final String PHASE = System.getProperty("singulo.fabric.persistencePhase", "standard");

    @Override public void onInitialize() {
        DimensionalPocket.register();
        DimensionalPocketItem.register();
    }

    private static void session(GameTestHelper h, UUID id, Consumer<ServerPlayer> action) {
        var level = h.getLevel();
        var profile = new GameProfile(id, "pocket-" + id.toString().substring(0, 8));
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        var players = level.getServer().getPlayerList();
        players.placeNewPlayer(connection, player, cookie);
        try {
            player.setGameMode(GameType.SURVIVAL);
            action.accept(player);
        } finally {
            // Respawn replaces the ServerPlayer. Logout must save the current instance.
            var current = players.getPlayer(id);
            if (current != null) players.remove(current);
            channel.finishAndReleaseAll();
        }
    }

    private static ItemStack tool() {
        var pick = new ItemStack(Items.DIAMOND_PICKAXE);
        pick.setDamageValue(97);
        return pick;
    }

    private static void checkSlots(GameTestHelper h, ServerPlayer player, int count) {
        var slots = player.saveWithoutId(new CompoundTag()).getCompound("fabric:attachments")
                .getList("singulo:dimensional_pocket", Tag.TAG_COMPOUND);
        h.assertTrue(slots.size() == 27, "Expected exactly 27 optional stacks in owner data");
        for (int i = 0; i < 27; i++) {
            var expected = switch (i) {
                case 0 -> count == 0 ? ItemStack.EMPTY : new ItemStack(Items.EMERALD, count);
                case 13 -> tool();
                case 26 -> new ItemStack(Items.REDSTONE, 11);
                default -> ItemStack.EMPTY;
            };
            h.assertTrue(ItemStack.matches(expected, ItemStack.parseOptional(player.registryAccess(), slots.getCompound(i))),
                    "Unexpected stack or component in saved pocket slot " + i);
        }
    }

    private static ChestMenu openPocket(GameTestHelper h, ServerPlayer player, InteractionHand hand) {
        var held = player.getItemInHand(hand);
        var before = held.copy();
        h.assertTrue(held.getItem() instanceof DimensionalPocketItem item && item.stage() == 5
                && held.getMaxStackSize() == 1 && held.getRarity() == Rarity.EPIC, "Incorrect pocket item");
        var result = player.gameMode.useItem(player, player.serverLevel(), held, hand);
        h.assertTrue(result == InteractionResult.CONSUME && ItemStack.matches(before, player.getItemInHand(hand))
                && player.containerMenu instanceof ChestMenu menu && menu.getRowCount() == 3
                && menu.getContainer() instanceof DimensionalPocket && menu.stillValid(player),
                "Use must open the original three rows without consuming the pocket");
        return (ChestMenu) player.containerMenu;
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pocketItemSharesOneMenuInventoryAcrossRestart(GameTestHelper h) {
        var item = BuiltInRegistries.ITEM.getOptional(SinguloFabric.id("dimensional_pocket")).orElseThrow();
        UUID id = PHASE.equals("standard") ? UUID.randomUUID() : UUID.fromString("cd0b3fa2-012c-4574-9b6a-4853bc01f449");
        if (!PHASE.equals("reopen")) {
            session(h, id, p -> {
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
                p.getInventory().setItem(9, new ItemStack(Items.COPPER_INGOT, 11));
                var menu = openPocket(h, p, InteractionHand.MAIN_HAND);
                h.assertTrue(menu.getContainer().isEmpty() && menu.quickMoveStack(p, 27).getCount() == 11
                        && p.getInventory().countItem(Items.COPPER_INGOT) == 0, "Deposit must transfer the stack");
                p.closeContainer();
                h.assertTrue(!menu.stillValid(p) && new DimensionalPocket(p).countItem(Items.COPPER_INGOT) == 11,
                        "Closing must retain exactly one stack on the owner");
            });
        }
        if (!PHASE.equals("seed")) {
            session(h, id, p -> {
                h.assertTrue(p.getMainHandItem().is(item) && p.getInventory().countItem(Items.COPPER_INGOT) == 0,
                        "Pocket or inventory did not persist");
                p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(item));
                var menu = openPocket(h, p, InteractionHand.OFF_HAND);
                h.assertTrue(menu.getContainer().countItem(Items.COPPER_INGOT) == 11
                        && menu.quickMoveStack(p, 0).getCount() == 11 && menu.getContainer().isEmpty(),
                        "A second pocket must access the original inventory");
                p.closeContainer();
                var again = openPocket(h, p, InteractionHand.MAIN_HAND);
                h.assertTrue(again.getContainer().isEmpty() && p.getInventory().countItem(Items.COPPER_INGOT) == 11,
                        "Reopening duplicated a withdrawn stack");
                p.closeContainer();
            });
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pocketKeepsSparseOwnerSlotsAcrossRestart(GameTestHelper h) {
        UUID id = PHASE.equals("standard") ? UUID.randomUUID() : UUID.fromString("ce8a90af-bb0a-4327-8702-cc4a9cb03479");
        if (!PHASE.equals("reopen")) {
            session(h, id, p -> {
                var pocket = new DimensionalPocket(p);
                h.assertTrue(pocket.getContainerSize() == 27 && pocket.isEmpty(), "Expected fresh owner");
                pocket.setItem(0, new ItemStack(Items.EMERALD, 7));
                pocket.setItem(13, tool());
                pocket.setItem(26, new ItemStack(Items.REDSTONE, 11));
                pocket.getItem(0).shrink(2);
                checkSlots(h, p, 7); // No alias between the view and the last saved snapshot.
                pocket.stopOpen(p);
                checkSlots(h, p, 5);
            });
        }
        session(h, UUID.randomUUID(), other ->
                h.assertTrue(new DimensionalPocket(other).isEmpty(), "Pocket leaked to another owner"));
        if (!PHASE.equals("seed")) {
            session(h, id, p -> {
                checkSlots(h, p, 5);
                var stale = new DimensionalPocket(p);
                var pocket = new DimensionalPocket(p);
                h.assertTrue(ItemStack.matches(pocket.getItem(13), tool()) && pocket.getItem(26).getCount() == 11,
                        "Opening must restore the component and last slot");
                h.assertTrue(pocket.removeItem(0, 5).getCount() == 5 && !stale.stillValid(p), "Withdrawal must invalidate stale view");
                stale.stopOpen(p);
                pocket.stopOpen(p);
                checkSlots(h, p, 0);
            });
            session(h, id, p -> checkSlots(h, p, 0));
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pocketFollowsOwnerAcrossDeathAndDimensions(GameTestHelper h) {
        UUID id = UUID.randomUUID();
        session(h, id, p -> {
            var server = h.getLevel().getServer();
            var pocket = new DimensionalPocket(p);
            pocket.setItem(26, new ItemStack(Items.EMERALD, 9));
            pocket.stopOpen(p);
            var nether = server.getLevel(Level.NETHER);
            h.assertTrue(nether != null, "Test server needs the Nether");
            var home = p.position();
            p.teleportTo(nether, 0.5, 90, 0.5, 0, 0);
            p.hasChangedDimension(); // Embedded client does not acknowledge teleports.
            var away = new DimensionalPocket(p);
            h.assertTrue(p.level() == nether && away.removeItem(26, 2).getCount() == 2, "Nether withdrawal failed");
            away.stopOpen(p);
            p.teleportTo(h.getLevel(), home.x, home.y, home.z, 0, 0);
            p.hasChangedDimension();
            var before = new DimensionalPocket(p);
            h.assertTrue(p.level() == h.getLevel() && before.countItem(Items.EMERALD) == 7, "Return lost the withdrawal");
            p.kill();
            h.assertTrue(!p.isAlive(), "Expected survival death");
            var next = server.getPlayerList().respawn(p, false, Entity.RemovalReason.KILLED);
            var after = new DimensionalPocket(next);
            h.assertTrue(next != p && next.getUUID().equals(id) && !before.stillValid(next)
                    && next.getInventory().countItem(Items.EMERALD) == 0 && after.countItem(Items.EMERALD) == 7,
                    "Respawn must keep exactly one owner pocket outside ordinary inventory");
            before.getItem(26).grow(1);
            before.stopOpen(p);
            h.assertTrue(new DimensionalPocket(next).countItem(Items.EMERALD) == 7, "Old view changed respawn data");
            h.assertTrue(after.removeItem(26, 7).getCount() == 7, "Wrong respawn slot");
            after.stopOpen(next);
        });
        session(h, id, p -> h.assertTrue(new DimensionalPocket(p).isEmpty(), "Withdrawn items reappeared on login"));
        h.succeed();
    }
}
