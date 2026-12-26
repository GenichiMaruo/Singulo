package io.github.genichimaruo.singulo.gravity;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class PanelBoundaryGameTests {
    private static boolean pending(GameTestHelper h, BlockPos p) {
        return h.getLevel().getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null;
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void receiverWaitsForLoadedPanels(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 160_000, p -> {
            var receiver = new GravityReceiverBlockEntity(p, SinguloBlocks.GRAVITY_PANEL_RECEIVER.get().defaultBlockState());
            receiver.setLevel(level);
            try {
                h.assertTrue(!receiver.scan(level) && pending(h, p), "重力パネルの探索で準備中のチャンクを使った");
            } finally {
                receiver.setRemoved();
            }
        });
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void zeroGravityGroupRequiresAReadableOrigin(GameTestHelper h) throws ReflectiveOperationException {
        PendingChunks.check(h, 162_000, p -> h.assertTrue(ZeroGravityControllerBlockEntity.groupControllers(h.getLevel(), p).isEmpty()
                && pending(h, p), "無重力の制御範囲を調べるためにチャンクを読み込んだ"));
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void skyPanelCornersStopAtPendingChunks(GameTestHelper h) throws ReflectiveOperationException {
        PendingChunks.check(h, 164_000, p -> h.assertTrue(ArtificialSkyPanelBlock.cornerNeighbor(h.getLevel(), p,
                Direction.UP, Direction.EAST) == null && pending(h, p), "人工空パネルの角の探索でチャンクを読み込んだ"));
        h.succeed();
    }
}
