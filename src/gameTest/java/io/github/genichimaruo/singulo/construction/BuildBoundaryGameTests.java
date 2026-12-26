package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class BuildBoundaryGameTests {
    @GameTest(setupTicks = 20, template = "empty")
    public static void stockCountWaitsForReadableStorage(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 188_000, p -> {
            var storage = new ConstructionStorage(level, p, new UUID(17, 98));
            h.assertTrue(storage.counts().isEmpty() && storage.take(Blocks.STONE, 1) == null
                    && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null, "資材の照会で倉庫を読み込んだ");
        });
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void recordedPartsRequireReadableSupport(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 190_000, p -> {
            var torch = Blocks.TORCH.defaultBlockState();
            h.assertTrue(!RecordedPlacement.supported(level, p, torch) && !RecordedPlacement.matches(level, Map.of(p, torch), p)
                    && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null, "記録した松明の支えを読み込んだ");
        });
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void pendingMachinesCannotAuthorizeDemolition(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 192_000, p -> h.assertTrue(!ConstructionRemoval.towerSafe(level, p)
                && !ConstructionRemoval.eligible(level, p, Blocks.STONE.defaultBlockState())
                && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null, "準備中の制御装置で撤去可否を決めた"));
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void oreSurveyWaitsForItsNextSection(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 194_000, p -> {
            var plan = new OpenPitPlan(p, Direction.NORTH, new OpenPitPlan.Settings(8, 8, 2, 0, 0), level.getMinBuildHeight());
            var ores = new PitOres();
            h.assertTrue(!ores.scan(level, plan) && !ores.scan(level, plan) && ores.left() == 0
                    && level.getChunkSource().getChunkNow(p.getX() >> 4, (p.getZ() - 9) >> 4) == null, "鉱石調査でチャンクを読み込んだ");
        });
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void oreHostPrefersTheMajorityThenTheOriginalTieOrder(GameTestHelper h) {
        var level = h.getLevel();
        var center = new net.minecraft.core.BlockPos(3, 2, 3);
        var p = h.absolutePos(center);
        var unknown = Blocks.DIRT.defaultBlockState();
        h.setBlock(center.below(), Blocks.BASALT);
        h.setBlock(center.above(), Blocks.STONE);
        h.assertTrue(PitOres.host(level, p, unknown).is(Blocks.STONE), "同数の石の優先順が変わった");
        h.setBlock(center.north(), Blocks.BASALT);
        h.assertTrue(PitOres.host(level, p, unknown).is(Blocks.BASALT), "周囲で最も多い石を選ばなかった");
        h.assertTrue(PitOres.host(level, p, Blocks.IRON_ORE.defaultBlockState()).is(Blocks.STONE), "鉱石の地質より周囲を優先した");
        h.succeed();
    }
}
