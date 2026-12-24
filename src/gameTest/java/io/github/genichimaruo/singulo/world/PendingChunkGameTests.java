package io.github.genichimaruo.singulo.world;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.item.NeutrinoScannerItem;
import io.github.genichimaruo.singulo.multiblock.Structures;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class PendingChunkGameTests {
    @GameTest(template = "empty", batch = "pending_reactor")
    public static void reactorDefersValidationUntilChunksAreReady(GameTestHelper h) throws ReflectiveOperationException {
        PendingChunks.check(h, 62_000, pos -> h.assertFalse(Structures.reactorAreaLoaded(h.getLevel(), pos),
                "準備中の炉殻まで検査できると判定した"));
        h.succeed();
    }

    @GameTest(template = "empty", batch = "pending_scanner")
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
