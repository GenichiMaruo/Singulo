package io.github.genichimaruo.singulo.drone;

import io.github.genichimaruo.singulo.registry.SinguloEntities;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.lang.management.ManagementFactory;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.PriorityQueue;
import java.util.Random;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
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
        List<BlockPos> reference = Reference.search(level, start, target);
        h.assertTrue((reference != null) == reachable, "Wrong reference reachability: " + start + " -> " + target + " (expected " + reachable + ", actual " + reference + ")");
        h.assertTrue(Objects.equals(reference, DroneRoute.search(level, start, target)), "Wrong grid path");
    }
    @GameTest(template = "huge", timeoutTicks = 200)
    public static void tiledDroneSearchMatchesTheReferenceSearch(GameTestHelper h) {
        try {
            compareSearches(h);
        } finally {
            drain(h);
        }
        h.succeed();
    }

    private static void compareSearches(GameTestHelper h) {
        var level = h.getLevel();
        var cells = clutter(h, new Random(0x5160_2600L));
        var random = new Random(26);
        int compared = 0, found = 0;
        for (int i = 0; i < 160; i++) {
            BlockPos start = cells.get(random.nextInt(cells.size()));
            BlockPos target = i % 4 == 0 ? null : cells.get(random.nextInt(cells.size()));
            List<BlockPos> expected = Reference.search(level, start, target);
            List<BlockPos> actual = grid(level, start, target);
            h.assertTrue(Objects.equals(expected, actual), "Tiled search differs from " + start + " to " + target);
            compared++;
            if (expected != null) found++;
        }
        // An enclosed target exhausts the node limit: the whole budget must be spent the same way.
        BlockPos sealed = sealedCell(h);
        BlockPos start = cells.get(0);
        h.assertTrue(Reference.search(level, start, sealed) == null && grid(level, start, sealed) == null,
                "Reached an enclosed cell");
        h.assertTrue(found > compared / 4, "Clutter left too few reachable pairs to compare: " + found);
    }

    /** With -PtestBenchmarks=true: time and allocation of the reference and tiled searches on the same field. */
    @GameTest(template = "huge", timeoutTicks = 2400)
    public static void tiledDroneSearchBenchmark(GameTestHelper h) {
        if (!Boolean.getBoolean("singulo.testBenchmarks")) {
            h.succeed();
            return;
        }
        try {
            benchmarkSearches(h);
        } finally {
            drain(h);
        }
        h.succeed();
    }

    private static void benchmarkSearches(GameTestHelper h) {
        var level = h.getLevel();
        var cells = clutter(h, new Random(0x5160_2600L));
        BlockPos sealed = sealedCell(h);
        List<BlockPos[]> cases = new ArrayList<>();
        var random = new Random(27);
        for (int i = 0; i < 64; i++) {
            cases.add(new BlockPos[]{cells.get(random.nextInt(cells.size())),
                    i % 4 == 0 ? null : cells.get(random.nextInt(cells.size()))});
        }
        for (int warm = 0; warm < 3; warm++) {
            benchmark(level, cases, true);
            benchmark(level, cases, false);
            benchmarkSealed(level, cells.get(0), sealed, true);
            benchmarkSealed(level, cells.get(0), sealed, false);
        }
        long[] reference = benchmark(level, cases, true), tiled = benchmark(level, cases, false);
        long[] referenceSealed = benchmarkSealed(level, cells.get(0), sealed, true);
        long[] tiledSealed = benchmarkSealed(level, cells.get(0), sealed, false);
        LogUtils.getLogger().info("SINGULO_BENCH drone_search mixed64 reference {} us {} KiB, tiled {} us {} KiB; "
                        + "node_limit reference {} us {} KiB, tiled {} us {} KiB",
                reference[0] / 1000, reference[1] / 1024, tiled[0] / 1000, tiled[1] / 1024,
                referenceSealed[0] / 1000, referenceSealed[1] / 1024, tiledSealed[0] / 1000, tiledSealed[1] / 1024);
    }

    private static long[] benchmark(ServerLevel level, List<BlockPos[]> cases, boolean reference) {
        long bytes = allocated(), started = System.nanoTime();
        for (BlockPos[] c : cases) {
            if (reference) Reference.search(level, c[0], c[1]);
            else grid(level, c[0], c[1]);
        }
        return new long[]{System.nanoTime() - started, allocated() - bytes};
    }

    private static long[] benchmarkSealed(ServerLevel level, BlockPos start, BlockPos sealed, boolean reference) {
        long bytes = allocated(), started = System.nanoTime();
        if (reference) Reference.search(level, start, sealed);
        else grid(level, start, sealed);
        return new long[]{System.nanoTime() - started, allocated() - bytes};
    }

    private static long allocated() {
        return ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean()).getCurrentThreadAllocatedBytes();
    }

    @Nullable
    private static List<BlockPos> grid(ServerLevel level, BlockPos start, @Nullable BlockPos target) {
        return new DroneGridSearch(level, start, target, DroneRoute.SEARCH_RADIUS, DroneRoute.MAX_NODES,
                DroneRoute.FLOOR_GAP, DroneRoute.FLOOR_COST).find();
    }

    /** Leaves that never decay into item drops while neighbouring tests run. */
    private static final BlockState LEAVES = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);

    /**
     * Remove the water and lava before their first fluid tick, so they never flow into neighbouring tests.
     * The searches run in the same tick as the placement.
     */
    private static void drain(GameTestHelper h) {
        for (int x = 0; x < 15; x++) {
            for (int y = 0; y < 15; y++) {
                for (int z = 0; z < 15; z++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (!h.getBlockState(p).getFluidState().isEmpty()) h.setBlock(p, Blocks.AIR);
                }
            }
        }
    }

    /** Fill the template with obstacles and return the free cells in it (absolute positions). Call {@link #drain} after. */
    private static List<BlockPos> clutter(GameTestHelper h, Random random) {
        BlockState bottom = Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        BlockState upper = Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
        for (int x = 0; x < 15; x++) {
            for (int z = 0; z < 15; z++) {
                // Pillars of different heights give the to-sky search distinct column heights.
                if (random.nextInt(9) == 0) {
                    for (int y = 1; y < 4 + random.nextInt(11); y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
                    continue;
                }
                for (int y = 1; y < 14; y++) {
                    int roll = random.nextInt(100);
                    BlockState state = y == 10 && random.nextInt(5) != 0 ? Blocks.SMOOTH_STONE.defaultBlockState()
                            : roll < 18 ? Blocks.STONE.defaultBlockState() : roll < 21 ? bottom : roll < 24 ? upper
                            : roll < 26 ? Blocks.LAVA.defaultBlockState() : roll < 29 ? Blocks.WATER.defaultBlockState()
                            : roll < 31 ? LEAVES : Blocks.AIR.defaultBlockState();
                    h.setBlock(new BlockPos(x, y, z), state);
                }
            }
        }
        var level = h.getLevel();
        List<BlockPos> cells = new ArrayList<>();
        for (int x = 0; x < 15; x++) {
            for (int y = 1; y < 14; y++) {
                for (int z = 0; z < 15; z++) {
                    BlockPos p = h.absolutePos(new BlockPos(x, y, z));
                    if (DroneRoute.free(level, p)) cells.add(p);
                }
            }
        }
        return cells;
    }

    /** A free cell enclosed by stone in the template corner. */
    private static BlockPos sealedCell(GameTestHelper h) {
        var center = new BlockPos(2, 12, 2);
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                for (int z = -1; z <= 1; z++) {
                    h.setBlock(center.offset(x, y, z), x == 0 && y == 0 && z == 0 ? Blocks.AIR : Blocks.STONE);
                }
            }
        }
        return h.absolutePos(center);
    }

    /**
     * The search used before 0.26.0, kept as the specification of {@link DroneGridSearch}: boxed nodes in a
     * {@link PriorityQueue} and hash maps keyed by packed positions.
     */
    static final class Reference {
        private Reference() {}

        @Nullable
        static List<BlockPos> search(ServerLevel level, BlockPos start, @Nullable BlockPos target) {
            var passable = new Long2ByteOpenHashMap();
            Long2DoubleOpenHashMap best = new Long2DoubleOpenHashMap();
            Long2LongOpenHashMap parent = new Long2LongOpenHashMap();
            best.defaultReturnValue(Double.MAX_VALUE);
            PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.f, b.f));
            long s = start.asLong();
            best.put(s, 0);
            open.add(new Node(heuristic(level, start, target), 0, s));
            BlockPos.MutableBlockPos n = new BlockPos.MutableBlockPos();
            BlockPos.MutableBlockPos side = new BlockPos.MutableBlockPos();
            int visited = 0;
            while (!open.isEmpty() && visited < DroneRoute.MAX_NODES) {
                Node top = open.poll();
                long key = top.key;
                double g = top.g;
                if (g > best.get(key)) {
                    continue;
                }
                visited++;
                BlockPos p = BlockPos.of(key);
                if (target != null ? p.equals(target) : DroneRoute.sky(level, p)) {
                    List<BlockPos> path = new ArrayList<>();
                    for (long k = key; ; k = parent.get(k)) {
                        path.add(BlockPos.of(k));
                        if (k == s) {
                            break;
                        }
                    }
                    Collections.reverse(path);
                    return path;
                }
                for (int[] d : DroneRoute.STEPS) {
                    n.set(p.getX() + d[0], p.getY() + d[1], p.getZ() + d[2]);
                    if (outsideRadius(start, n) || !cachedFree(level, passable, n)) {
                        continue;
                    }
                    if (d[0] != 0 && d[2] != 0 && (!cachedFree(level, passable, side.set(p.getX() + d[0], p.getY(), p.getZ()))
                            || !cachedFree(level, passable, side.set(p.getX(), p.getY(), p.getZ() + d[2])))) {
                        continue;
                    }
                    double ng = g + (d[0] != 0 && d[2] != 0 ? 1.4142 : 1.0) + floorCost(level, passable, n, target);
                    long nk = n.asLong();
                    if (ng < best.get(nk)) {
                        best.put(nk, ng);
                        parent.put(nk, key);
                        open.add(new Node(ng + heuristic(level, n, target), ng, nk));
                    }
                }
            }
            return null;
        }

        private static boolean outsideRadius(BlockPos a, BlockPos b) {
            int r = DroneRoute.SEARCH_RADIUS;
            return Math.abs(a.getX() - b.getX()) > r || Math.abs(a.getY() - b.getY()) > r || Math.abs(a.getZ() - b.getZ()) > r;
        }

        private static double floorCost(ServerLevel level, Long2ByteOpenHashMap passable, BlockPos p, @Nullable BlockPos target) {
            if (p.equals(target)) {
                return 0;
            }
            BlockPos.MutableBlockPos below = p.mutable();
            int gap = 0;
            while (gap < DroneRoute.FLOOR_GAP && cachedFree(level, passable, below.move(0, -1, 0))) {
                gap++;
            }
            return (DroneRoute.FLOOR_GAP - gap) * DroneRoute.FLOOR_COST;
        }

        private static boolean cachedFree(ServerLevel level, Long2ByteOpenHashMap passable, BlockPos p) {
            long key = p.asLong();
            byte state = passable.get(key);
            if (state == 0) {
                state = (byte) (DroneRoute.free(level, p) ? 1 : 2);
                passable.put(key, state);
            }
            return state == 1;
        }

        private record Node(double f, double g, long key) {}

        private static double heuristic(ServerLevel level, BlockPos p, @Nullable BlockPos target) {
            if (target != null) {
                return Math.sqrt(p.distSqr(target));
            }
            if (!level.hasChunk(p.getX() >> 4, p.getZ() >> 4)) {
                return 0;
            }
            return Math.max(0, level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()) - p.getY()) * 0.5;
        }
    }
}
