package io.github.genichimaruo.singulo.hazard;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.nature.DeepSeaCollectorBlockEntity;
import io.github.genichimaruo.singulo.nature.MeteorCores;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class NatureBoundaryGameTests {
    @GameTest(setupTicks = 20, template = "empty")
    public static void meteorCompassKeepsUnconfirmedCores(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 218_000, p -> h.assertTrue(!MeteorCores.mined(level, p)
                && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null, "未確認の隕石核を採掘済みと判定した"));
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void waterDepthDoesNotRequestAColumn(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 220_000, p -> h.assertTrue(DeepSeaCollectorBlockEntity.depth(level, p) == 0
                && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null, "水深の測定で海を読み込んだ"));
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void strangeMatterDoesNotSpreadIntoPendingCells(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 222_000, p -> h.assertTrue(!StrangeletBlockEntity.canConvert(level, p)
                && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null, "変換の判定で地形を読み込んだ"));
        h.succeed();
    }
}
