package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidSearchBoundaryGameTests {
    /** 遠方のチャンクの端で、ワールドに追加せずに探索だけを行わせる。 */
    private static void search(GameTestHelper h, boolean chair) throws ReflectiveOperationException {
        var level = h.getLevel();
        var far = h.absolutePos(new BlockPos(3, 2, 3)).offset(chair ? 52_000 : 53_000, 0, 52_000);
        var edge = new BlockPos((far.getX() & ~15) + 15, far.getY(), (far.getZ() & ~15) + 8);
        level.getChunkAt(edge);
        var worker = SinguloEntities.BLADE_ANDROID.get().create(level);
        worker.setPos(edge.getCenter());
        worker.getRandom().setSeed(831);
        var life = new AndroidLife(worker);
        h.assertFalse(level.isLoaded(edge.east()), "探索前から隣が読み込まれている");
        if (chair) {
            var find = AndroidLife.class.getDeclaredMethod("findSeat", ServerLevel.class);
            find.setAccessible(true);
            find.invoke(life, level);
        } else {
            var find = AndroidLife.class.getDeclaredMethod("findSpot", ServerLevel.class, Predicate.class);
            find.setAccessible(true);
            find.invoke(life, level, (Predicate<BlockPos>) p -> false);
        }
        h.assertFalse(level.isLoaded(edge.east()), "生活行動の候補を探すために隣のチャンクを読み込んだ");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void chairSearchStaysInLoadedChunks(GameTestHelper h) throws ReflectiveOperationException {
        search(h, true);
    }

    @GameTest(template = "empty")
    public static void idleSpotSearchStaysInLoadedChunks(GameTestHelper h) throws ReflectiveOperationException {
        search(h, false);
    }
}
