package io.github.genichimaruo.singulo.reopen;

import static io.github.genichimaruo.singulo.reopen.ReopenBootstrap.REOPEN;
import static io.github.genichimaruo.singulo.reopen.ReopenBootstrap.check;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.AndroidFabricatorBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.ruin.GuardDockBlockEntity;
import io.github.genichimaruo.singulo.ruin.RuinCacheBlockEntity;
import io.github.genichimaruo.singulo.ruin.RuinDiscovery;
import io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Locate the real random-spread structure and follow the same menu path as a survival player. */
record ObservationSite(ChunkPos center, RuinCacheBlockEntity cache) {
    static final UUID OWNER = UUID.fromString("e520fa85-d245-4b8b-9cf0-31547a67d896");
    private static final String SITE = "observation_post";

    static Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(Singulo.id(name)).orElseThrow();
    }

    static void prepare(GameTestHelper helper, Consumer<ObservationSite> ready) {
        NaturalSites.prepare(helper, SITE, (center, bounds) -> ready.accept(read(helper.getLevel(), center, bounds)));
    }

    // Separate from the natural structure. On reopen only the saved anchor should load it.
    static ChunkPos factoryChunk(ChunkPos center) {
        return new ChunkPos(center.x + 3, center.z);
    }

    private static ObservationSite read(ServerLevel level, ChunkPos center, BoundingBox bounds) {
        var found = new TreeMap<String, String>();
        RuinCacheBlockEntity source = null;
        for (int x = bounds.minX() >> 4; x <= bounds.maxX() >> 4; x++) {
            for (int z = bounds.minZ() >> 4; z <= bounds.maxZ() >> 4; z++) {
                var chunk = level.getChunk(x, z);
                for (var pos : List.copyOf(chunk.getBlockEntitiesPos())) {
                    if (!bounds.isInside(pos)) continue;
                    var be = level.getBlockEntity(pos);
                    if (be instanceof RuinCacheBlockEntity cache && SITE.equals(cache.ruin())) {
                        check(!cache.placedByPlayer() && !cache.isSealed(), "Expected a natural, open cache");
                        add(found, "cache", pos);
                        source = cache;
                    } else if (be instanceof GuardDockBlockEntity dock) {
                        check(dock.tier() == 1, "Unexpected dock tier");
                        add(found, "dock", pos);
                    } else if (be instanceof AndroidFabricatorBlockEntity) {
                        add(found, "fabricator", pos);
                    } else if (be instanceof SealedContainerBlockEntity container) {
                        check(container.phase() == SealedContainerBlockEntity.Phase.SEALED && container.tier() == 1,
                                "Unexpected natural sealed container");
                        add(found, "sealed", pos);
                    }
                }
            }
        }
        check(source != null && found.size() == 4, "Incomplete natural site " + found);
        ReopenGameTest.verify("site", found.toString());
        return new ObservationSite(center, source);
    }

    private static void add(TreeMap<String, String> found, String key, BlockPos pos) {
        check(found.put(key, pos.toShortString()) == null, "Duplicate " + key + " at " + pos);
    }

    ItemStack visit(ServerLevel level) {
        var server = level.getServer();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(OWNER, "RC2Visitor"), false);
        var player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        try {
            server.getPlayerList().placeNewPlayer(connection, player, cookie);
            var inventory = player.getInventory();
            check(player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "Expected survival login");
            check(inventory.countItem(SinguloItems.HANDBOOK.get()) == 1, "Missing or duplicate first-join Handbook");
            check(inventory.countItem(item("degraded_control_unit")) == 0, "Unexpected reward before visit");
            progress(player, REOPEN);
            var unit = REOPEN ? ItemStack.EMPTY : collect(level, player);
            progress(player, true);
            int remaining = cache.countItem(item("degraded_control_unit"));
            check(remaining >= 5 && remaining <= 9, "Unexpected remaining loot " + remaining);
            ReopenGameTest.verify("remaining", Integer.toString(remaining));
            return unit;
        } finally {
            if (server.getPlayerList().getPlayer(OWNER) == player) {
                player.closeContainer();
                server.getPlayerList().remove(player);
            }
            channel.finishAndReleaseAll();
        }
    }

    private void progress(ServerPlayer player, boolean visited) {
        var expected = List.of(new RuinDiscovery.Discovered(SITE, cache.getBlockPos()));
        check(RuinDiscovery.discovered(player).equals(visited ? expected : List.of()), "Wrong discovery attachment");
        var goal = player.getServer().getAdvancements().get(Singulo.id("ruin_observation"));
        check(goal != null && player.getAdvancements().getOrStartProgress(goal).isDone() == visited,
                "Wrong Observation Post advancement");
    }

    private ItemStack collect(ServerLevel level, ServerPlayer player) {
        BlockPos pos = cache.getBlockPos();
        player.teleportTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 1.5);
        var inventory = player.getInventory();
        if (!player.getMainHandItem().isEmpty()) inventory.selected = inventory.getFreeSlot();
        check(player.getMainHandItem().isEmpty(), "Cache interaction must be empty-handed");
        player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false));
        var menu = player.containerMenu;
        check(menu != player.inventoryMenu && cache.stillValid(player), "Survival cache did not open");
        var degraded = item("degraded_control_unit");
        int before = cache.countItem(degraded);
        check(before >= 6 && before <= 10, "Unexpected freshly rolled loot " + before);
        int source = 0;
        while (source < cache.getContainerSize() && !cache.getItem(source).is(degraded)) source++;
        int target = cache.getContainerSize();
        check(menu.getSlot(target).container == inventory && !menu.getSlot(target).hasItem(), "Unexpected menu layout");
        menu.clicked(source, 0, ClickType.PICKUP, player);
        menu.clicked(target, 1, ClickType.PICKUP, player);
        if (!menu.getCarried().isEmpty()) menu.clicked(source, 0, ClickType.PICKUP, player);
        check(menu.getCarried().isEmpty() && inventory.countItem(degraded) == 1
                && cache.countItem(degraded) == before - 1, "Cache transfer was not conservative");
        int slot = menu.getSlot(target).getContainerSlot();
        player.closeContainer();
        var unit = inventory.removeItem(slot, 1);
        check(unit.is(degraded) && unit.getCount() == 1, "Wrong archive input");
        return unit;
    }
}
