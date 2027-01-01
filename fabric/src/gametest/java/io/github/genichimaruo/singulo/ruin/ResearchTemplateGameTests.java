package io.github.genichimaruo.singulo.ruin;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;

import io.github.genichimaruo.singulo.android.AndroidFabricatorBlockEntity;
import io.github.genichimaruo.singulo.fabric.ArchiveTerminalGameTests;
import io.github.genichimaruo.singulo.fabric.CosmicMuonGameTests;
import io.github.genichimaruo.singulo.fabric.RuinCaches;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.io.IOException;
import java.util.ArrayList;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.StructureUtils;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.StructureBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class ResearchTemplateGameTests implements FabricGameTest {
    private static final String NAME = "ruins/research_building";
    private static final BlockPos VAULT = new BlockPos(48, 3, 11);

    @GameTest(template = "singulo:" + NAME)
    public void originalResearchTemplatePlacesFullPaletteAndKeepsBootState(GameTestHelper h) throws IOException {
        var level = h.getLevel();
        var origin = origin(h);
        var source = level.getServer().getResourceManager().getResourceOrThrow(
                SinguloFabric.id("structure/" + NAME + ".nbt"));
        var template = level.getStructureManager().get(SinguloFabric.id(NAME)).orElseThrow();
        h.assertTrue(template.getSize().equals(new BlockPos(51, 15, 23)), "Wrong authored Research Building bounds");

        try (var input = source.open()) {
            var raw = NbtIo.readCompressed(input, NbtAccounter.create(8L << 20));
            var paletteTags = raw.getList("palette", Tag.TAG_COMPOUND);
            var authored = raw.getList("blocks", Tag.TAG_COMPOUND);
            h.assertTrue(paletteTags.size() == 41 && authored.size() == 14_602,
                    "Expected the complete authored palette and block list, not a substitute fixture");

            var palette = new ArrayList<BlockState>(paletteTags.size());
            for (int i = 0; i < paletteTags.size(); i++) {
                var original = paletteTags.getCompound(i);
                var id = ResourceLocation.parse(original.getString("Name"));
                h.assertTrue(BuiltInRegistries.BLOCK.containsKey(id), "Missing authored palette block " + id);
                var decoded = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), original);
                var props = original.getCompound("Properties");
                var actual = NbtUtils.writeBlockState(decoded).getCompound("Properties");
                for (var property : props.getAllKeys()) {
                    h.assertTrue(props.getString(property).equals(actual.getString(property)),
                            "Unsupported authored property " + id + "." + property);
                }
                palette.add(decoded);
            }

            int fabricators = 0;
            for (int i = 0; i < authored.size(); i++) {
                var point = authored.getCompound(i);
                var pos = point.getList("pos", Tag.TAG_INT);
                var relative = new BlockPos(pos.getInt(0), pos.getInt(1), pos.getInt(2));
                var expected = palette.get(point.getInt("state"));
                var placed = level.getBlockState(origin.offset(relative));
                h.assertTrue(placed.is(expected.getBlock()), "Authored block mismatch at " + relative + ": expected " + expected + ", placed " + placed);
                if (BuiltInRegistries.BLOCK.getKey(expected.getBlock()).equals(SinguloFabric.id("ruin_android_fabricator"))) {
                    h.assertTrue(level.getBlockEntity(origin.offset(relative)) instanceof AndroidFabricatorBlockEntity,
                            "Original fabricator did not create its real block entity at " + relative);
                    fabricators++;
                }
            }
            h.assertTrue(fabricators == 2, "Expected both original Research fabricators");
        }

        var seal = level.getBlockEntity(origin.offset(4, 8, 16));
        h.assertTrue(seal instanceof SealedContainerBlockEntity container && container.tier() == 2
                        && seal.saveWithoutMetadata(level.registryAccess()).getBoolean("Loot"),
                "The authored Quantum seal lost its tier or loot state");
        for (var relative : new BlockPos[] { new BlockPos(13, 1, 4), new BlockPos(22, 8, 14) }) {
            var dock = level.getBlockEntity(origin.offset(relative));
            h.assertTrue(dock instanceof GuardDockBlockEntity guardDock && guardDock.tier() == 2,
                    "The authored Research dock lost its tier at " + relative);
        }
        var cache = level.getBlockEntity(origin.offset(VAULT));
        h.assertTrue(cache instanceof RuinCacheBlockEntity vault && vault.isSealed()
                        && vault.ruin().equals("research_building")
                        && vault.saveWithoutMetadata(level.registryAccess()).getInt("reconstruction_revision") == 1,
                "The authored Research vault lost its seal, identity, or reconstruction revision");
        h.succeed();
    }

    @GameTest(template = "singulo:" + NAME, timeoutTicks = 3900)
    public void authoredResearchVaultFragmentMakesOriginalArchiveCard(GameTestHelper h) {
        var level = h.getLevel();
        var origin = origin(h);
        var home = origin.offset(41, 0, 11);
        var vaultPos = origin.offset(VAULT);
        var guardian = (GuardianCoreBlockEntity) level.getBlockEntity(home);
        var vault = (RuinCacheBlockEntity) level.getBlockEntity(vaultPos);
        var fragmentItem = BuiltInRegistries.ITEM.get(SinguloFabric.id("quantum_data_fragment"));
        h.assertTrue(guardian != null && vault != null && vault.isSealed() && vault.guarded() && !vault.placedByPlayer(),
                "Expected the untouched authored Guardian Core and sealed cache");
        var approach = origin.offset(39, 1, 11);
        h.assertTrue(level.getBlockState(approach).isAir() && level.getBlockState(approach.above()).isAir(),
                "The Survival entry point must be in the original open room");
        var profile = new GameProfile(UUID.randomUUID(), "research-route-player");
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.teleportTo(approach.getX() + 0.5, approach.getY(), approach.getZ() + 0.5);
        player.setGameMode(GameType.SURVIVAL);
        h.assertTrue(player.getInventory().countItem(fragmentItem) == 0, "Challenger must not bring a fragment");
        var coreItem = BuiltInRegistries.ITEM.get(SinguloFabric.id("sentinel_core"));
        h.assertTrue(player.getInventory().countItem(coreItem) == 0, "Challenger must not bring a core");
        var rooftop = origin.offset(39, 0, 11).atY(201);
        ItemStack[] muon = {ItemStack.EMPTY}, recoveredCore = {ItemStack.EMPTY};
        boolean[] archiveDone = {false};
        CosmicMuonGameTests.collectCatalyst(h, rooftop, stack -> muon[0] = stack);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(archiveDone[0] && !muon[0].isEmpty(),
                "Await the original Archive card and the collected muon catalyst"))
                .thenExecute(() -> {
                    h.assertTrue(player.getInventory().countItem(coreItem) == 1, "Second dropped core must remain with the challenger");
                    CosmicMuonGameTests.assembleFirstLaserCooler(h, rooftop.east(2), recoveredCore[0], muon[0]);
                });
        int[] won = {0};
        h.startSequence().thenWaitUntil(() -> {
            var boss = guardian.activeBoss(level);
            h.assertTrue(boss != null && boss.emergeTicks() == 0, "The untouched room did not awaken its original Echo"
                    + "; ticking=" + level.shouldTickBlocksAt(ChunkPos.asLong(home))
                    + "; entityTicking=" + level.isPositionEntityTicking(home)
                    + "; alive=" + player.isAlive() + "; player=" + player.blockPosition()
                    + "; near=" + level.getEntitiesOfClass(ServerPlayer.class, new AABB(home).inflate(9, 0, 9)
                            .expandTowards(0, 8, 0), RuinBoss::challenger).size() + "; difficulty=" + level.getDifficulty()
                    + "; route=" + PressureRoomSeal.wiredRoute(level, home)
                    + "; bound=" + guardian.linkedVault() + "; encounter=" + guardian.encounterId()
                    + "; emergeTicks=" + (boss == null ? -1 : boss.emergeTicks()));
        }).thenExecute(() -> {
            var boss = guardian.activeBoss(level);
            for (int i = 0; i < vault.getContainerSize(); i++) {
                var stack = vault.getItem(i);
                if (stack.is(fragmentItem)) won[0] += stack.getCount();
            }
            h.assertTrue(vault.isSealed() && vaultPos.equals(guardian.linkedVault())
                            && home.equals(boss.home()) && !boss.intactProjectors().isEmpty()
                            && won[0] >= 3 && won[0] <= 5,
                    "The authored core did not link the original projectors and sealed quantum rewards");
            // Use real DamageSource/death processing, not a fixture completion callback or a claim of normal combat.
            h.assertTrue(boss.hurt(level.damageSources().playerAttack(player), 100_000),
                    "The emerged boss rejected real player damage");
        }).thenWaitUntil(() -> h.assertTrue(!vault.isSealed() && guardian.encounterId() == null,
                "The linked authored vault did not open after actual boss death")).thenIdle(12).thenExecute(() -> {
            var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(home).inflate(4),
                    item -> item.getItem().is(coreItem));
            h.assertTrue(player.getInventory().countItem(coreItem)
                            + drops.stream().mapToInt(e -> e.getItem().getCount()).sum() == 2,
                    "The original Echo loot must yield exactly two cores outside the vault");
            for (var drop : drops) {
                player.setPos(drop.getX(), drop.getY(), drop.getZ());
                drop.playerTouch(player);
            }
            h.assertTrue(player.getInventory().countItem(coreItem) == 2, "Normal item pickup did not recover both cores");
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                if (!player.getInventory().getItem(i).is(coreItem)) continue;
                recoveredCore[0] = player.getInventory().removeItem(i, 1);
                break;
            }
            player.setPos(vaultPos.getX() + 0.5, vaultPos.getY(), vaultPos.getZ() + 1.5);
            ((RuinCacheBlock) RuinCaches.CACHE).useWithoutItem(vault.getBlockState(), level,
                    vaultPos, player, new BlockHitResult(Vec3.atCenterOf(vaultPos), Direction.SOUTH, vaultPos, false));
            h.assertTrue(player.containerMenu != player.inventoryMenu && vault.stillValid(player),
                    "The unlocked authored vault menu did not open for the challenger");
            for (int i = 0; i < vault.getContainerSize(); i++) {
                if (vault.getItem(i).is(fragmentItem)) player.containerMenu.quickMoveStack(player, i);
            }
            h.assertTrue(player.getInventory().countItem(fragmentItem) == won[0],
                    "The original vault did not deliver the exact loot once");
            player.closeContainer();
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                if (!player.getInventory().getItem(i).is(fragmentItem)) continue;
                // Use exactly one looted fragment; never replace it with a preconfigured stack.
                var recovered = player.getInventory().removeItem(i, 1);
                h.assertTrue(player.getInventory().countItem(fragmentItem) == won[0] - 1,
                        "Moving a fragment to the Archive changed the remaining loot");
                var bench = BlockPos.betweenClosedStream(origin.offset(37, 2, 8), origin.offset(44, 4, 15))
                        .filter(pos -> level.getBlockState(pos).isAir()).findFirst().orElseThrow().immutable();
                ArchiveTerminalGameTests.verifyRecoveredQuantumFragment(h, bench, recovered, () -> archiveDone[0] = true);
                return;
            }
            h.fail("No looted fragment reached the Archive");
        });
    }

    private static BlockPos origin(GameTestHelper h) {
        var fixture = h.getLevel().getBlockEntity(h.absolutePos(BlockPos.ZERO));
        h.assertTrue(fixture instanceof StructureBlockEntity structure && structure.getRotation() == Rotation.NONE,
                "Expected the unrotated vanilla GameTest placement");
        // Helper coordinates are relative to the structure block, not the stored template origin.
        return StructureUtils.getStructureOrigin((StructureBlockEntity) fixture);
    }
}
