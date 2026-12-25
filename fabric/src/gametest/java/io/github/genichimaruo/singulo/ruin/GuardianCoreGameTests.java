package io.github.genichimaruo.singulo.ruin;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.fabric.RecoveredColdChain;
import io.github.genichimaruo.singulo.fabric.RuinCaches;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class GuardianCoreGameTests implements FabricGameTest {
    private record Arena(BlockPos home, BlockPos vault, BlockPos spare, BlockPos first, BlockPos second, ServerPlayer player) {}

    private static Arena place(GameTestHelper h, String name) {
        var level = h.getLevel();
        // This is an isolated arena, not neighboring GameTest rooms inside the original 24-block boss-scaling radius.
        int offset = switch (name) {
            case "core-link-player" -> 0;
            case "core-receipt-player" -> 256;
            default -> 512;
        };
        var home = new BlockPos(12_300_008 + offset, level.getMinBuildHeight() + 8, 12_300_008);
        int cx = home.getX() >> 4, cz = home.getZ() >> 4;
        level.setChunkForced(cx, cz, true);
        level.getChunk(cx, cz);
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
            level.setBlockAndUpdate(home.offset(x, 0, z), Blocks.STONE.defaultBlockState());
        }
        level.setBlockAndUpdate(home, GuardianCoreBlockEntity.BLOCK.defaultBlockState());
        var first = home.offset(-2, 1, 1);
        var second = home.offset(2, 1, 1);
        level.setBlockAndUpdate(first, EchoEncounter.PROJECTOR.defaultBlockState());
        level.setBlockAndUpdate(second, EchoEncounter.PROJECTOR.defaultBlockState());
        var vault = home.offset(3, 1, 0);
        var spare = home.offset(-4, 1, 4);
        newVault(h, vault);
        newVault(h, spare);
        var profile = new GameProfile(UUID.randomUUID(), name);
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.CREATIVE);
        player.setPos(home.getX() + 0.5, home.getY() + 1, home.getZ() + 3.5);
        return new Arena(home, vault, spare, first, second, player);
    }

    private static RuinCacheBlockEntity newVault(GameTestHelper h, BlockPos at) {
        var level = h.getLevel();
        level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(at, RuinCaches.CACHE.defaultBlockState().setValue(RuinCacheBlock.SEALED, true));
        var cache = (RuinCacheBlockEntity) level.getBlockEntity(at);
        cache.setRuin("research_building");
        return cache;
    }

    private static GuardianCoreBlockEntity core(GameTestHelper h, Arena arena) {
        return (GuardianCoreBlockEntity) h.getLevel().getBlockEntity(arena.home());
    }

    private static RuinCacheBlockEntity cache(GameTestHelper h, BlockPos at) {
        return (RuinCacheBlockEntity) h.getLevel().getBlockEntity(at);
    }

    private static void replaceCore(GameTestHelper h, Arena arena, CompoundTag saved) {
        var level = h.getLevel();
        level.removeBlockEntity(arena.home());
        var replacement = GuardianCoreBlockEntity.BLOCK.newBlockEntity(arena.home(), level.getBlockState(arena.home()));
        level.setBlockEntity(replacement);
        replacement.loadWithComponents(saved, level.registryAccess());
    }

    private static BlockHitResult hit(BlockPos at) { return new BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false); }

    private static int countQuantumFragments(RuinCacheBlockEntity cache) {
        int count = 0;
        for (int i = 0; i < cache.getContainerSize(); i++) {
            var item = cache.getItem(i);
            if (BuiltInRegistries.ITEM.getKey(item.getItem()).equals(SinguloFabric.id("quantum_data_fragment"))) count += item.getCount();
        }
        return count;
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 200)
    public void guardianCorePersistsSealedEchoLinkWithoutDuplicate(GameTestHelper h) {
        var level = h.getLevel();
        var arena = place(h, "core-link-player");
        var secondCore = arena.home().offset(2, 0, -2);
        var bossNbt = new java.util.concurrent.atomic.AtomicReference<CompoundTag>();
        h.startSequence().thenIdle(15).thenExecute(() -> {
            h.assertTrue(core(h, arena).encounterId() == null && cache(h, arena.vault()).isSealed(),
                    "A creative player woke the active guard");
            arena.player().setGameMode(GameType.SURVIVAL);
        }).thenWaitUntil(() -> h.assertTrue(core(h, arena).activeBoss(level) != null, "No real core-driven Echo entered the arena")).thenExecute(() -> {
            var core = core(h, arena);
            var boss = core.activeBoss(level);
            var cache = cache(h, arena.vault());
            h.assertTrue(arena.vault().equals(core.linkedVault()) && arena.home().equals(boss.home()) && boss.emergeTicks() > 0
                    && boss.intactProjectors().size() == 2
                    && cache.isSealed() && countQuantumFragments(cache) >= 3 && countQuantumFragments(cache) <= 5,
                    "The genuine core did not choose the exact nearest original sealed loot cache and actual boss: linked="
                            + core.linkedVault() + " expected=" + arena.vault() + " props=" + boss.intactProjectors().size()
                            + " sealed=" + cache.isSealed() + " fragments=" + countQuantumFragments(cache));
            ((RuinCacheBlock) RuinCaches.CACHE).useWithoutItem(cache.getBlockState(), level, arena.vault(), arena.player(), hit(arena.vault()));
            h.assertTrue(arena.player().containerMenu == arena.player().inventoryMenu && !cache.stillValid(arena.player()),
                    "Sealed research rewards opened to a real Survival player");
            core.onBossDefeated(level, boss);
            h.assertTrue(cache.isSealed() && core.encounterId().equals(boss.getUUID()), "A live boss produced a victory receipt");

            level.setBlockAndUpdate(secondCore, GuardianCoreBlockEntity.BLOCK.defaultBlockState());
            var savedCore = core.saveWithoutMetadata(level.registryAccess());
            var savedCache = cache.saveWithoutMetadata(level.registryAccess());
            bossNbt.set(boss.saveWithoutId(new CompoundTag()));
            boss.discard();  // Simulate a temporarily missing actor, not a defeat.
            replaceCore(h, arena, savedCore);
            newVault(h, arena.vault()).loadWithComponents(savedCache, level.registryAccess());
        }).thenIdle(26).thenExecute(() -> {
            var reload = core(h, arena);
            var other = (GuardianCoreBlockEntity) level.getBlockEntity(secondCore);
            h.assertTrue(reload.encounterId() != null && reload.activeBoss(level) == null && other.encounterId() == null
                    && cache(h, arena.vault()).isSealed() && cache(h, arena.spare()).isSealed(),
                    "An unloaded actor or competing core duplicated the fight or opened either vault");
            var actor = EchoEncounter.TYPE.create(level);
            if (actor == null) throw new IllegalStateException("Original Echo registry failed to recreate actor");
            actor.load(bossNbt.get());
            h.assertTrue(actor.getUUID().equals(reload.encounterId()) && level.addFreshEntity(actor)
                    && reload.activeBoss(level) == actor && actor.isAlive(), "The same saved actor did not reattach to the exact core");
            h.assertTrue(cache(h, arena.vault()).isSealed(), "Reloading the active fight unlocked loot");
            actor.discard();
            level.setChunkForced(arena.home().getX() >> 4, arena.home().getZ() >> 4, false);
        }).thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 280)
    public void guardianCompletionReceiptFixtureNeverUnsealsReplacement(GameTestHelper h) {
        var level = h.getLevel();
        var arena = place(h, "core-receipt-player");
        arena.player().setGameMode(GameType.SURVIVAL);
        var savedVault = new java.util.concurrent.atomic.AtomicReference<CompoundTag>();
        int[] originals = {0};
        h.startSequence().thenWaitUntil(() -> {
            var boss = core(h, arena).activeBoss(level);
            h.assertTrue(boss != null && boss.emergeTicks() == 0, "Original core/actor has not completed genuine emergence");
        }).thenExecute(() -> {
            var core = core(h, arena);
            var actor = core.activeBoss(level);
            var vault = cache(h, arena.vault());
            originals[0] = countQuantumFragments(vault);
            savedVault.set(vault.saveWithoutMetadata(level.registryAccess()));

            // Callback state fixture only: never call die(), roll a reward, or claim a genuine player kill.
            // A different fresh sealed vault at the same coordinates must never inherit this receipt.
            var replacement = newVault(h, arena.vault());
            actor.setHealth(0);
            core.onBossDefeated(level, actor);
            actor.discard();
            h.assertTrue(replacement.isSealed() && cache(h, arena.spare()).isSealed() && core.encounterId() != null
                    && level.getEntitiesOfClass(ItemEntity.class, new AABB(arena.home()).inflate(5)).isEmpty(),
                    "Receipt unlocked a replacement or awarded a fabricated death payout");
            replaceCore(h, arena, core.saveWithoutMetadata(level.registryAccess()));
        }).thenIdle(5).thenExecute(() -> {
            h.assertTrue(cache(h, arena.vault()).isSealed() && core(h, arena).encounterId() != null,
                    "Saved pending receipt unlocked the wrong cache");
            newVault(h, arena.vault()).loadWithComponents(savedVault.get(), level.registryAccess());
        }).thenWaitUntil(() -> h.assertTrue(!cache(h, arena.vault()).isSealed(), "Exact restored vault did not receive the saved callback receipt"))
          .thenExecute(() -> {
            var vault = cache(h, arena.vault());
            h.assertTrue(cache(h, arena.spare()).isSealed() && core(h, arena).encounterId() == null
                    && countQuantumFragments(vault) == originals[0] && originals[0] >= 3,
                    "Receipt modified existing loot, unlocked a bystander vault, or was not consumed");
            level.setChunkForced(arena.home().getX() >> 4, arena.home().getZ() >> 4, false);
        }).thenSucceed();
    }

    private static RuinCacheBlockEntity reloadVault(GameTestHelper h, BlockPos pos) {
        var level = h.getLevel();
        var saved = cache(h, pos).saveWithoutMetadata(level.registryAccess());
        level.removeBlockEntity(pos);
        var restored = new RuinCacheBlockEntity(pos, level.getBlockState(pos));
        level.setBlockEntity(restored);
        restored.loadWithComponents(saved, level.registryAccess());
        return restored;
    }

    private static ItemStack takeOne(ServerPlayer player, Item item) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (inventory.getItem(i).is(item)) return inventory.removeItem(i, 1);
        }
        throw new AssertionError("Missing earned component " + item);
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 1700)
    public void guardianRealDeathOpensOriginalQuantumVault(GameTestHelper h) {
        var level = h.getLevel();
        var arena = place(h, "core-quantum-player");
        arena.player().setGameMode(GameType.SURVIVAL);
        var chain = new RecoveredColdChain(h);
        var player = arena.player();
        var inventory = player.getInventory();
        var drop = BuiltInRegistries.ITEM.getOptional(SinguloFabric.id("sentinel_core")).orElseThrow();
        var trap = BuiltInRegistries.ITEM.getOptional(SinguloFabric.id("degraded_cold_atom_trap")).orElseThrow();
        var fragment = BuiltInRegistries.ITEM.getOptional(SinguloFabric.id("quantum_data_fragment")).orElseThrow();
        h.assertTrue(inventory.countItem(drop) + inventory.countItem(trap) + inventory.countItem(fragment) == 0,
                "Challenger brought a reward");
        int[] initial = {0}, traps = {0};
        var sequence = h.startSequence().thenWaitUntil(() -> {
            var boss = core(h, arena).activeBoss(level);
            h.assertTrue(boss != null && boss.emergeTicks() == 0, "Core did not spawn the fully emerged original Echo");
        }).thenExecute(() -> {
            var core = core(h, arena);
            var boss = core.activeBoss(level);
            var vault = cache(h, arena.vault());
            initial[0] = countQuantumFragments(vault);
            h.assertTrue(vault.isSealed() && initial[0] >= 3 && initial[0] <= 5
                    && arena.vault().equals(core.linkedVault()), "Expected original sealed quantum loot");
            h.assertTrue(arena.player().gameMode.getGameModeForPlayer() == GameType.SURVIVAL,
                    "Challenger was not in Survival");
            traps[0] = vault.countItem(trap);
            var restored = reloadVault(h, arena.vault());
            h.assertTrue(traps[0] >= 2 && traps[0] <= 3 && restored.isSealed()
                    && restored.countItem(trap) == traps[0] && countQuantumFragments(restored) == initial[0],
                    "Original sealed loot changed on load");
            // Fixture accelerates damage; invoke the real damage pipeline, not the completion callback.
            h.assertTrue(boss.hurt(level.damageSources().playerAttack(arena.player()), 100_000),
                    "Real player attack was rejected by the emerged boss");
        }).thenWaitUntil(() -> h.assertTrue(!cache(h, arena.vault()).isSealed(),
                "Real damage/death did not release the linked vault")).thenIdle(12).thenExecute(() -> {
            var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(arena.home()).inflate(5),
                    entity -> entity.getItem().is(drop));
            h.assertTrue(inventory.countItem(drop) + drops.stream().mapToInt(e -> e.getItem().getCount()).sum() == 2,
                    "Expected exactly one solo death roll");
            for (var entity : drops) {
                player.setPos(entity.getX(), entity.getY(), entity.getZ());
                entity.playerTouch(player);
            }
            h.assertTrue(inventory.countItem(drop) == 2, "Could not collect both original drops");
            var vault = cache(h, arena.vault());
            h.assertTrue(cache(h, arena.spare()).isSealed() && core(h, arena).encounterId() == null,
                    "Victory opened the wrong vault or left an active encounter");
            arena.player().setPos(arena.vault().getX() + 0.5, arena.vault().getY(), arena.vault().getZ() + 2.5);
            ((RuinCacheBlock) RuinCaches.CACHE).useWithoutItem(vault.getBlockState(), level,
                    arena.vault(), arena.player(), hit(arena.vault()));
            h.assertTrue(arena.player().containerMenu != arena.player().inventoryMenu && vault.stillValid(arena.player()),
                    "Survival challenger could not open the released vault");
            for (int i = 0; i < vault.getContainerSize(); i++) {
                if (!vault.getItem(i).is(fragment) && !vault.getItem(i).is(trap)) continue;
                arena.player().containerMenu.quickMoveStack(arena.player(), i);
            }
            h.assertTrue(countQuantumFragments(vault) == 0 && arena.player().getInventory().countItem(fragment) == initial[0],
                    "Released fragments failed to transfer exactly once to the Survival inventory");
            player.closeContainer();
            var restored = reloadVault(h, arena.vault());
            ((RuinCacheBlock) RuinCaches.CACHE).useWithoutItem(restored.getBlockState(), level,
                    arena.vault(), player, hit(arena.vault()));
            h.assertTrue(h.getTick() < 350 && player.containerMenu != player.inventoryMenu && restored.stillValid(player)
                    && !restored.isSealed() && restored.countItem(trap) == 0 && countQuantumFragments(restored) == 0
                    && inventory.countItem(trap) == traps[0] && inventory.countItem(fragment) == initial[0]
                    && cache(h, arena.spare()).isSealed(), "Rewards rolled again or changed when reopened");
            player.closeContainer();
            chain.load(takeOne(player, drop), takeOne(player, trap), takeOne(player, fragment));
            h.assertTrue(inventory.countItem(drop) == 1 && inventory.countItem(fragment) == initial[0] - 1
                    && inventory.countItem(trap) == traps[0] - 1, "Wrong share taken from earned inventory");
            level.setChunkForced(arena.home().getX() >> 4, arena.home().getZ() >> 4, false);
        });
        chain.finish(sequence);
    }

}
