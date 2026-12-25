package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RaidBridgeBoundaryGameTests {
    @GameTest(template = "empty")
    public static void raidBreachWaitsForReadableChunks(GameTestHelper h) throws ReflectiveOperationException {
        PendingChunks.check(h, 76_000, p -> {
            var start = Vec3.atCenterOf(p);
            h.assertFalse(RaidBreach.rayLoaded(h.getLevel(), start, start.add(5, 0, 0)),
                    "襲撃者が準備中のチャンクを透視した");
        });
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void breachSightStaysInLoadedChunks(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var far = h.absolutePos(new BlockPos(3, 2, 3)).offset(57_000, 0, 52_000);
        var edge = new BlockPos(far.getX() & ~15, far.getY(), (far.getZ() & ~15) + 8);
        level.getChunkAt(edge);
        var android = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        android.setPos(edge.getCenter());
        var beacon = new LureBeaconBlockEntity(edge.west(6), SinguloBlocks.LURE_BEACON.get().defaultBlockState());
        var find = RaidBreachGoal.class.getDeclaredMethod("firstObstacle", ServerLevel.class, LureBeaconBlockEntity.class, Vec3.class);
        find.setAccessible(true);
        h.assertFalse(level.isLoaded(edge.west()), "探索前から隣が読み込まれている");
        find.invoke(new RaidBreachGoal(android), level, beacon, beacon.getBlockPos().getCenter());
        h.assertFalse(level.isLoaded(edge.west()), "破砕する壁の探索で西隣のチャンクを読み込んだ");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void bridgePlanningStopsAtUnloadedEdge(GameTestHelper h) {
        var level = h.getLevel();
        var far = h.absolutePos(new BlockPos(3, 2, 3)).offset(54_000, 0, 52_000);
        var edge = new BlockPos((far.getX() & ~15) + 15, far.getY(), (far.getZ() & ~15) + 8);
        level.getChunkAt(edge);
        var android = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        android.setPos(edge.getCenter());
        android.setOnGround(true);
        var beacon = new LureBeaconBlockEntity(edge.east(6), SinguloBlocks.LURE_BEACON.get().defaultBlockState());
        var goal = new RaidBridgeGoal(android);
        h.assertFalse(level.isLoaded(edge.east()), "探索前から隣が読み込まれている");
        var plan = goal.plan(level, beacon, edge);
        h.assertTrue(!level.isLoaded(edge.east()) && plan == null, "足場の計画が未読込のチャンクに踏み込んだ");
        level.getChunkAt(edge.east());
        h.assertTrue(goal.plan(level, beacon, edge) != null, "読み込まれた先の空間に足場を計画しない");
        h.succeed();
    }
}
