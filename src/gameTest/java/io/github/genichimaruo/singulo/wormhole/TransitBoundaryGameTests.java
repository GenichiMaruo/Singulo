package io.github.genichimaruo.singulo.wormhole;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.drone.DroneWormhole;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class TransitBoundaryGameTests {
    @GameTest(setupTicks = 20, template = "empty")
    public static void wormholeOutputsWaitForReadableNeighbors(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 166_000, p -> {
            var targets = new PortTargets();
            targets.collect(level, p);
            h.assertTrue(targets.energy.isEmpty() && targets.items.isEmpty() && targets.fluids.isEmpty()
                    && !DroneWormhole.isMouth(level, p)
                    && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                    "ワームホールの送出先を探すためにチャンクを読み込んだ");
        });
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void wormholeExitWaitsForLoadedFooting(GameTestHelper h) throws ReflectiveOperationException {
        var player = TestScope.player(h);
        var level = h.getLevel();
        PendingChunks.check(h, 168_000, p -> {
            var mouth = new WormholeMouthBlockEntity(p, SinguloBlocks.WORMHOLE_MOUTH.get().defaultBlockState());
            h.assertTrue(WormholeTransit.findSafeExit(mouth, level, player) == null
                    && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                    "ワームホール出口の足元確認でチャンクを読み込んだ");
        });
        h.succeed();
    }
}
