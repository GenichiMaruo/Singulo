package io.github.genichimaruo.singulo.multiblock;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class StructureBoundaryGameTests {
    @GameTest(template = "empty")
    public static void layoutAndMenuWaitForTheController(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 186_000, p -> h.assertTrue(Shapes.find(Blueprints.Kind.COOLING_TOWER, level, p) == null
                && Blueprints.formedSize(level, p, Blueprints.Kind.COOLING_TOWER) == 0 && Blueprints.menuReach(level, p) == 8
                && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                "設計図が準備中のコントローラーを読み込んだ"));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void ringAndPortsSkipUnreadyChunks(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 180_000, p -> {
            h.assertTrue(Structures.inspectRing(level, p, true) == null && Structures.trackControllers(level, p) == null
                    && Structures.acceleratorPorts(level, p, Direction.NORTH).isEmpty()
                    && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                    "加速器の軌道を探すためにチャンクを読み込んだ");
        });
        h.succeed();
    }
}
