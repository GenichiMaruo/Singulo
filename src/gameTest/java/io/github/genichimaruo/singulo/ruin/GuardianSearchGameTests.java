package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class GuardianSearchGameTests {
    private static RuinCacheBlockEntity cache(GameTestHelper h, BlockPos p, String ruin) {
        h.setBlock(p, SinguloBlocks.RUIN_CACHE.get());
        RuinCacheBlockEntity cache = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, p);
        cache.setRuin(ruin);
        return cache;
    }

    @GameTest(template = "empty", batch = "guardian_vault_deferred")
    public static void guardianKeepsRewardsWhileRoomIsBeingLoaded(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 68_000, pos -> {
            var core = new GuardianCoreBlockEntity(pos, SinguloBlocks.GUARDIAN_CORE.get().defaultBlockState());
            core.setLevel(level);
            core.onBossDefeated(level);
            var saved = core.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(saved.getBooleanOr("pending_unseal", false)
                    && level.getChunkSource().getChunkNow((pos.getX() >> 4) + 1, pos.getZ() >> 4) == null,
                    "チャンクの準備が終わる前に保管庫を開けた扱いになった");
            core.onBossReset(level, false);
            h.assertTrue(core.saveWithoutMetadata(level.registryAccess()).getBooleanOr("pending_restore", false),
                    "チャンクの準備が終わる前に仕掛けを復元した扱いになった");
        });
        h.succeed();
    }

    @GameTest(template = "empty", batch = "guardian_vault_deferred")
    public static void guardianUnsealsOnceAfterReload(GameTestHelper h) {
        var level = h.getLevel();
        var partial = core(h, 58_000);
        partial.onBossDefeated(level);
        h.assertFalse(level.isLoaded(partial.getBlockPos().east()), "撃破時に未読込の部屋を読み込んだ");
        // 保留した封鎖解除を、全体が読めるテスト用の部屋で再開する。
        var pos = new BlockPos(4, 1, 4);
        var vault = cache(h, pos.west(), "culture_facility");
        vault.setSealed(true);
        h.setBlock(pos, SinguloBlocks.GUARDIAN_CORE.get());
        GuardianCoreBlockEntity restored = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, pos);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(restored, partial.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        loadRoom(h, restored);
        GuardianCoreBlockEntity.serverTick(level, restored.getBlockPos(), restored.getBlockState(), restored);
        h.assertFalse(vault.isSealed(), "読み込み後に撃破済みの保管庫が開かない");
        vault.setSealed(true);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(restored, restored.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        GuardianCoreBlockEntity.serverTick(level, restored.getBlockPos(), restored.getBlockState(), restored);
        h.assertTrue(vault.isSealed(), "解除済みの記録で次の保管庫まで開いた");
        h.succeed();
    }

    private static void loadRoom(GameTestHelper h, GuardianCoreBlockEntity core) {
        for (int x = -16; x <= 16; x += 16) {
            for (int z = -16; z <= 16; z += 16) h.getLevel().getChunkAt(core.getBlockPos().offset(x, 0, z));
        }
    }

    @GameTest(template = "empty", batch = "guardian_vault_order")
    public static void guardianKeepsNearestVaultAndTieOrder(GameTestHelper h) {
        var p = new BlockPos(4, 3, 4);
        var core = new GuardianCoreBlockEntity(h.absolutePos(p), SinguloBlocks.GUARDIAN_CORE.get().defaultBlockState());
        var east = cache(h, p.east(2), "research_building");
        var west = cache(h, p.west(2), "culture_facility");
        var near = cache(h, p.north(), "final_lab");
        h.assertTrue(core.vault(h.getLevel()) == west, "等距離では x 座標の小さい保管庫を選ぶ");
        west.setRuin("final_lab");
        h.assertTrue(core.vault(h.getLevel()) == east, "この封印核が担当しない遺構を選んだ");
        near.setRuin("research_building");
        h.assertTrue(core.vault(h.getLevel()) == near, "最も近い保管庫を選び直さない");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "seal_vault_order")
    public static void sealConsolePreservesOriginalVaultOrder(GameTestHelper h) {
        var pos = new BlockPos(4, 3, 4);
        var console = new SealConsoleBlockEntity(h.absolutePos(pos), SinguloBlocks.SEAL_CONSOLE.get().defaultBlockState());
        var west = cache(h, pos.west(3), "final_lab");
        var near = cache(h, pos.east(), "final_lab");
        var lower = cache(h, pos.west(3).below(), "final_lab");
        var north = cache(h, pos.west(3).below().north(), "final_lab");
        h.assertTrue(console.vault(h.getLevel()) == north, "同じx・yでzの昇順を保っていない");
        north.setRuin("research_building");
        h.assertTrue(console.vault(h.getLevel()) == lower, "別の遺構の保管庫を選んだ");
        lower.setRuin("culture_facility");
        h.assertTrue(console.vault(h.getLevel()) == west, "距離に関係なくxの小さい保管庫から選ぶ");
        west.setRuin("research_building");
        h.assertTrue(console.vault(h.getLevel()) == near, "残りの保管庫を選べない");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "seal_vault_loading")
    public static void sealConsoleSearchNeverLoadsPendingChunks(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 272_000, pos -> {
            var console = new SealConsoleBlockEntity(pos, SinguloBlocks.SEAL_CONSOLE.get().defaultBlockState());
            console.setLevel(level);
            h.assertTrue(console.vault(level) == null && level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null,
                    "封印コンソールの探索が準備中のチャンクを読み込んだ");
        });
        h.succeed();
    }

    @GameTest(template = "empty", batch = "seal_vault_loading")
    public static void sealConsoleUnsealsOnceAfterRoomReload(GameTestHelper h) {
        var level = h.getLevel();
        var edge = PendingChunks.loadedEdge(h, 274_000);
        var partial = new SealConsoleBlockEntity(edge, SinguloBlocks.SEAL_CONSOLE.get().defaultBlockState());
        partial.setLevel(level);
        partial.onWardenDefeated(level);
        h.assertFalse(level.isLoaded(edge.east()), "撃破時にコンソールが隣のチャンクを読み込んだ");
        var at = new BlockPos(4, 1, 4);
        var cache = cache(h, at.west(), "final_lab");
        cache.setSealed(true);
        h.setBlock(at, SinguloBlocks.SEAL_CONSOLE.get());
        SealConsoleBlockEntity console = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, at);
        var registries = level.registryAccess();
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(console, partial.saveWithoutMetadata(registries), registries);
        for (int x = -16; x <= 16; x += 16) {
            for (int z = -16; z <= 16; z += 16) level.getChunkAt(console.getBlockPos().offset(x, 0, z));
        }
        console.serverTick(level);
        h.assertFalse(cache.isSealed(), "撃破記録が再読込後に消えた");
        cache.setSealed(true);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(console, console.saveWithoutMetadata(registries), registries);
        console.serverTick(level);
        h.assertTrue(cache.isSealed(), "前回の撃破で再生後の保管庫も開いた");
        h.succeed();
    }

    private static GuardianCoreBlockEntity core(GameTestHelper h, int distance) {
        var far = h.absolutePos(new BlockPos(3, 5, 3)).offset(distance, 0, 52_000);
        var pos = new BlockPos((far.getX() & ~15) + 15, far.getY(), (far.getZ() & ~15) + 8);
        h.getLevel().getChunkAt(pos);
        h.assertFalse(h.getLevel().isLoaded(pos.east()), "探索前から隣が読み込まれている");
        var core = new GuardianCoreBlockEntity(pos, SinguloBlocks.GUARDIAN_CORE.get().defaultBlockState());
        core.setLevel(h.getLevel());
        return core;
    }

    @GameTest(template = "empty")
    public static void guardianVaultSearchDoesNotLoadTheRoom(GameTestHelper h) {
        var core = core(h, 55_000);
        h.assertTrue(core.vault(h.getLevel()) == null && !h.getLevel().isLoaded(core.getBlockPos().east()),
                "保管庫の探索で隣のチャンクを読み込んだ");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void guardianDefersPartialPropScan(GameTestHelper h) {
        var core = core(h, 56_000);
        var level = h.getLevel();
        core.scan(level);
        h.assertTrue(!level.isLoaded(core.getBlockPos().east()) && !core.saveWithoutMetadata(level.registryAccess()).getBooleanOr("scanned", false),
                "仕掛けの探索で未読込のチャンクを読み込んだか、不完全な記録を確定した");
        loadRoom(h, core);
        core.scan(level);
        h.assertTrue(core.saveWithoutMetadata(level.registryAccess()).getBooleanOr("scanned", false), "部屋全体の読み込み後も仕掛けを記録しない");
        h.succeed();
    }
}
