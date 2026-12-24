package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RuinBoundaryGameTests {
    @GameTest(template = "empty")
    public static void pressureGateWaitsForAllCells(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 196_000, p -> h.assertTrue(PressureRoomSeal.setGate(level, p, true) == 0
                && PressureRoomSeal.locked(level, p, PressureRoomSeal.Room.DOME)
                && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null, "準備中の隔壁を開放した"));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void relayWaitsForItsSite(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 198_000, p -> {
            var relay = new RuinRelayBlockEntity(p, SinguloBlocks.RUIN_RELAY.get().defaultBlockState());
            h.assertTrue(relay.drainStep(level) == 0
                    && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null, "排水で遺構を読み込んだ");
        });
        h.succeed();
    }
    @GameTest(template = "empty")
    public static void reconstructionWaitsForItsAnchor(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 206_000, p -> h.assertTrue(RuinReconstruction.plan(level, p) == null
                && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null, "遺構の復元で制御装置を読み込んだ"));
        h.succeed();
    }
}
