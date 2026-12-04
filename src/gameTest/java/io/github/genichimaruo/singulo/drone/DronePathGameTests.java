package io.github.genichimaruo.singulo.drone;

import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.AbstractList;
import java.util.Collections;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.nativeaccel.NativeAcceleration;
import java.util.List;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class DronePathGameTests {
    @GameTest(template = "empty")
    public static void distantCruiseWaypointContinuesTheFlight(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var at = h.absolutePos(new BlockPos(3, 1, 3));
        var start = new Vec3(at.getX() + 0.5, (level.getMaxY() + 1) - 12, at.getZ() + 0.5);
        var goal = start.add(32_768, 0, 0);
        var drone = SinguloEntities.CARGO_DRONE.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        drone.setPos(start.x, start.y, start.z);
        var fly = CargoDrone.class.getDeclaredMethod("flyTo", ServerLevel.class, Vec3.class);
        fly.setAccessible(true);
        var routeField = CargoDrone.class.getDeclaredField("route");
        routeField.setAccessible(true);
        fly.invoke(drone, level, goal);
        var route = (DroneRoute) routeField.get(drone);
        h.assertTrue(route != null && route.partial && route.points.size() <= DroneRoute.CRUISE_LEG / 4 + 3,
                "Distant destination was not split into bounded cruise legs");
        while (!route.last()) route.advance();
        Vec3 waypoint = route.current();
        h.assertTrue(Math.abs(waypoint.x - start.x - DroneRoute.CRUISE_LEG) < 1, "Cruise leg did not progress toward destination");
        drone.setPos(waypoint.x, waypoint.y, waypoint.z);
        h.assertFalse((Boolean) fly.invoke(drone, level, goal), "Intermediate waypoint reported as delivered");
        h.assertTrue(drone.position().equals(waypoint) && routeField.get(drone) == null, "Flight skipped remaining legs");
        h.assertFalse(level.hasChunkAt(BlockPos.containing(goal)), "Planning loaded the destination");
        drone.discard();
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void droneCruiseSpeedStopsAtTheCapAndBrakesBeforeTightSegments(GameTestHelper h) {
        List<Vec3> longCruise = new AbstractList<>() {
            @Override public Vec3 get(int index) {
                h.assertTrue(index <= 2, "Scanned beyond the two cruise segments needed for full speed");
                return new Vec3(4 * index, 0, 0);
            }
            @Override public int size() {
                return 65;
            }
        };
        var longRoute = new DroneRoute(longCruise, Collections.nCopies(longCruise.size(), false));
        var approach = new DroneRoute(List.of(Vec3.ZERO, new Vec3(1, 0, 0), new Vec3(100, 0, 0)),
                List.of(false, false, true));
        for (DroneKind kind : DroneKind.values()) {
            double cap = DroneNetwork.SPEED * kind.speed;
            h.assertTrue(longRoute.cruiseSpeed(0, cap) == cap, "Did not reach full cruise speed for " + kind);
            h.assertTrue(approach.cruiseSpeed(1, cap) == 2 * 0.15, "Counted the tight segment for " + kind);
        }
        approach.advance();
        for (DroneKind kind : DroneKind.values()) {
            double cap = DroneNetwork.SPEED * kind.speed;
            double threshold = cap / 0.15;
            for (double remaining : new double[]{0, 0.25, Math.nextDown(threshold), threshold, Math.nextUp(threshold)}) {
                double expected = Math.min(cap, Math.max(0.05, remaining * 0.15));
                h.assertTrue(approach.cruiseSpeed(remaining, cap) == expected, "Wrong braking speed for " + kind);
            }
        }
        h.succeed();
    }


    @GameTest(template = "huge", skyAccess = true)
    public static void droneRouteRespectsClosedRoomsAndReopenedDoors(GameTestHelper h) {
        if (Boolean.getBoolean("singulo.testRequireNative")) {
            h.assertTrue(NativeAcceleration.available(), "Native route engine did not load");
        }
        var center = new BlockPos(4, 4, 4);
        for (int x = -2; x <= 2; x++) {
            for (int y = -2; y <= 2; y++) {
                for (int z = -2; z <= 2; z++) {
                    if (Math.abs(x) == 2 || Math.abs(y) == 2 || Math.abs(z) == 2) {
                        h.setBlock(center.offset(x, y, z), Blocks.STONE);
                    }
                }
            }
        }
        var level = h.getLevel();
        var goal = h.absolutePos(center);
        var outside = h.absolutePos(center.east(5));
        h.assertTrue(DroneRoute.search(level, outside, goal) == null, "Entered a sealed room");
        checkEngines(h, goal, null, false);
        checkEngines(h, goal, goal.above(), true);

        var door = center.east(2);
        h.setBlock(door, Blocks.LAVA);
        h.assertTrue(DroneRoute.search(level, outside, goal) == null, "Lava opened a flight path");
        h.setBlock(door, Blocks.AIR);
        checkEngines(h, outside, goal, true);
        checkEngines(h, goal, null, true);
        h.setBlock(door, Blocks.STONE);
        h.assertTrue(DroneRoute.search(level, outside, goal) == null, "Search reused an obsolete doorway");
        h.succeed();
    }

    private static void checkEngines(GameTestHelper h, BlockPos start, @Nullable BlockPos target, boolean reachable) {
        var level = h.getLevel();
        List<BlockPos> reference = DroneRoute.javaSearch(level, start, target);
        h.assertTrue((reference != null) == reachable, "Invalid reference path for test room");
        h.assertTrue(Objects.equals(reference, DroneRoute.search(level, start, target)), "Wrong grid path");
        if (NativeAcceleration.available()) {
            var nativePath = new NativeDroneSearch(level).search(start, target);
            h.assertTrue(Objects.equals(reference, nativePath), "Native and Java routes differ");
        }
    }
}
