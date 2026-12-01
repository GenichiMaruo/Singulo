package io.github.genichimaruo.singulo.drone;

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
