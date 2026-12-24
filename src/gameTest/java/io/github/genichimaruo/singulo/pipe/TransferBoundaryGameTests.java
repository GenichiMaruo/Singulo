package io.github.genichimaruo.singulo.pipe;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.energy.NeighborEnergyOutput;
import io.github.genichimaruo.singulo.machine.CreativeEnergyBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class TransferBoundaryGameTests {
    @GameTest(template = "empty")
    public static void generatorIgnoresPendingReceivers(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 98_000, p -> {
            var output = new NeighborEnergyOutput(level, () -> 1, spent -> h.fail("未読込の相手に送電した"));
            output.pushFrom(p, pos -> true);
            h.assertTrue(level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                    "発電機の出力先を探してチャンクを生成した");
        });
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void creativeSourceIgnoresPendingReceivers(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 100_000, p -> {
            var state = SinguloBlocks.CREATIVE_ENERGY_SOURCE.get().defaultBlockState();
            var source = new CreativeEnergyBlockEntity(p, state);
            source.setLevel(level);
            CreativeEnergyBlockEntity.serverTick(level, p, state, source);
            h.assertTrue(level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                    "クリエイティブ電源が出力先を探してチャンクを生成した");
        });
        h.succeed();
    }
}
