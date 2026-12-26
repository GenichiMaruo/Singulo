package io.github.genichimaruo.singulo.pipe;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.energy.NeighborEnergyOutput;
import io.github.genichimaruo.singulo.machine.CreativeEnergyBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class TransferBoundaryGameTests {
    @GameTest(setupTicks = 20, template = "empty")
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

    @GameTest(setupTicks = 20, template = "empty")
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

    @GameTest(setupTicks = 20, template = "empty")
    public static void fluidPipeSearchIgnoresPendingChunks(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 102_000, p -> {
            h.assertFalse(FluidPipeNetwork.mayBeEndpoint(level, p, null), "準備中のチャンクに搬出先があった");
            h.assertTrue(level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                    "パイプの接続を調べるためにチャンクを生成した");
        });
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void pumpIntakeSkipsPendingChunks(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 104_000, p -> {
            var state = SinguloBlocks.FLUID_PUMP.get().defaultBlockState();
            var pump = new FluidPumpBlockEntity(p, state);
            pump.setLevel(level);
            var outlet = pump.outlet(pump.intake().getOpposite());
            h.assertTrue(outlet != null && outlet.getTanks() == 0, "未読込のポンプが液体を公開した");
            h.assertTrue(level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                    "ポンプが取水口のチャンクを生成した");
        });
        h.succeed();
    }
}
