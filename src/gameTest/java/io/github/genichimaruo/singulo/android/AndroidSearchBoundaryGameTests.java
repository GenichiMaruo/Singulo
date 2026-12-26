package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidSearchBoundaryGameTests {
    /** 遠方のチャンクの端で、ワールドに追加せずに探索だけを行わせる。 */
    private static void search(GameTestHelper h, boolean chair) throws ReflectiveOperationException {
        var level = h.getLevel();
        var far = h.absolutePos(new BlockPos(3, 2, 3)).offset(chair ? 52_000 : 53_000, 0, 52_000);
        var edge = new BlockPos((far.getX() & ~15) + 15, far.getY(), (far.getZ() & ~15) + 8);
        level.getChunkAt(edge);
        var worker = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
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

    @GameTest(template = "empty")
    public static void printerNeverLoadsAPendingFloor(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 238_000, pos -> {
            boolean fits = PortableAndroidPrinterItem.fits(level, pos);
            h.assertTrue(!fits && level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null,
                    "携帯印刷機の設置候補を探すために地面を読み込んだ");
        });
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void sleepingSpotRequiresTheWholeBodyToBeLoaded(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var worker = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        var life = new AndroidLife(worker);
        var check = AndroidLife.class.getDeclaredMethod("seatClear", ServerLevel.class, net.minecraft.world.phys.Vec3.class);
        check.setAccessible(true);
        var edge = PendingChunks.loadedEdge(h, 240_000);
        var target = edge.getCenter().add(0.45, 0, 0);
        h.assertFalse((boolean) check.invoke(life, level, target), "体の一部が未読込の寝床を空き扱いした");
        h.assertFalse(level.isLoaded(edge.east()), "寝床の確認で隣を読み込んだ");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void stationWaitsForClearanceAtAnUnloadedEdge(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var edge = PendingChunks.loadedEdge(h, 242_000);
        var station = new AndroidStationBlockEntity(edge, SinguloBlocks.ANDROID_STATION.get().defaultBlockState());
        var check = AndroidStationBlockEntity.class.getDeclaredMethod("topClear", ServerLevel.class);
        check.setAccessible(true);
        h.assertFalse((boolean) check.invoke(station, level), "隣から張り出す可能性のある障害物を無視して印刷できた");
        h.assertFalse(level.isLoaded(edge.east()), "ステーション上の確認で隣を読み込んだ");
        h.succeed();
    }

    /** 足場のない空中で候補をすべて調べても、東隣の読み込みを要求しない。 */
    @GameTest(template = "empty")
    public static void minerReturnStaysInLoadedChunks(GameTestHelper h) {
        var level = h.getLevel();
        var edge = PendingChunks.loadedEdge(h, 282_000);
        var worker = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        worker.setPos(edge.getCenter());
        worker.homeward().depart();
        h.assertFalse(worker.homeward().bring(edge), "足場のない空中に帰還した");
        h.assertTrue(worker.homeward().away(), "帰還できないまま採掘から戻ったことにした");
        h.assertFalse(level.isLoaded(edge.east()), "採掘からの帰還場所を探すために隣を読み込んだ");
        h.succeed();
    }
}
