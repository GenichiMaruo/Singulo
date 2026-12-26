package io.github.genichimaruo.singulo.world;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.item.NeutrinoScannerItem;
import io.github.genichimaruo.singulo.multiblock.Structures;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class PendingChunkGameTests {
    @GameTest(setupTicks = 20, template = "accelerator", batch = "loaded_counts")
    public static void nearbyCountsIncludeAllFourChunkCornersAndStopAtTheLimit(GameTestHelper h) {
        var origin = h.absolutePos(BlockPos.ZERO);
        var center = new BlockPos(6 + ((-origin.getX() - 6) & 15), 3, 6 + ((-origin.getZ() - 6) & 15));
        var block = Blocks.EMERALD_BLOCK;
        for (int x : new int[]{-2, 2}) {
            for (int z : new int[]{-2, 2}) h.setBlock(center.offset(x, x, z), block);
        }
        h.setBlock(center.east(3), block);
        h.setBlock(center.below(3), block);
        var level = h.getLevel();
        var at = h.absolutePos(center);
        h.assertTrue(LoadedChunks.count(level, at, 2, block, 10) == 4
                && LoadedChunks.count(level, at, 2, block, 3) == 3
                && LoadedChunks.count(level, at, 1, block, 10) == 0, "区画の境界で範囲または上限がずれた");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty", batch = "pending_reactor")
    public static void reactorDefersValidationUntilChunksAreReady(GameTestHelper h) throws ReflectiveOperationException {
        PendingChunks.check(h, 62_000, pos -> h.assertFalse(Structures.reactorAreaLoaded(h.getLevel(), pos),
                "準備中の炉殻まで検査できると判定した"));
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty", batch = "pending_scanner")
    public static void scannerDoesNotWaitForChunkGeneration(GameTestHelper h) throws ReflectiveOperationException {
        PendingChunks.check(h, 64_000, pos -> {
            var level = h.getLevel();
            int x = pos.getX() >> 4, z = pos.getZ() >> 4;
            var section = NeutrinoScannerItem.chunkForScan(level, x, z, level.getSectionIndex(pos.getY()));
            h.assertTrue(section == null && level.getChunkSource().getChunkNow(x, z) == null, "走査でチャンクの生成を待ってしまった");
        });
        h.succeed();
    }
}
