package io.github.genichimaruo.singulo.drone;

import io.github.genichimaruo.singulo.nativeaccel.NativeAcceleration;
import java.util.List;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class DronePathGameTests {
    @GameTest(template = "large")
    public static void droneRouteRespectsClosedRoomsAndReopenedDoors(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(h, 4);
        if (Boolean.getBoolean("singulo.testRequireNative")) {
            h.assertTrue(NativeAcceleration.available(), "Native route engine did not load");
        } else if (Boolean.getBoolean("singulo.testRequireJavaFallback")) {
            h.assertTrue(!NativeAcceleration.available(), "Native route engine loaded in the Java-only build");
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
        // Legacy fixtures sit below the flat world's ground. Open one real sky column
        // just outside the door, without changing the room or neighbouring fixtures.
        var exit = h.absolutePos(center.east(3));
        int ceiling = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, exit.getX(), exit.getZ());
        var shaft = new java.util.ArrayList<net.minecraft.world.level.block.state.BlockState>();
        try {
            for (int y = exit.getY(); y < ceiling; y++) {
                var cell = exit.atY(y);
                shaft.add(level.getBlockState(cell));
                level.setBlock(cell, Blocks.AIR.defaultBlockState(), 2);
            }
            checkEngines(h, goal, null, true);
        } finally {
            for (int i = 0; i < shaft.size(); i++) level.setBlock(exit.above(i), shaft.get(i), 2);
        }
        h.setBlock(door, Blocks.STONE);
        h.assertTrue(DroneRoute.search(level, outside, goal) == null, "Search reused an obsolete doorway");
        h.succeed();
    }

    private static void checkEngines(GameTestHelper h, BlockPos start, @Nullable BlockPos target, boolean reachable) {
        var level = h.getLevel();
        List<BlockPos> reference = DroneRoute.javaSearch(level, start, target);
        h.assertTrue((reference != null) == reachable, "Wrong reference reachability: " + start + " -> " + target + " (expected " + reachable + ", actual " + reference + ")");
        h.assertTrue(Objects.equals(reference, DroneRoute.search(level, start, target)), "Wrong grid path");
        if (NativeAcceleration.available()) {
            var nativePath = new NativeDroneSearch(level).search(start, target);
            h.assertTrue(Objects.equals(reference, nativePath), "Native and Java routes differ");
        }
    }
}
