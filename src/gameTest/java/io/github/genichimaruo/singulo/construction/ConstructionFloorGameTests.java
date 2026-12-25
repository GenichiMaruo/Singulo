package io.github.genichimaruo.singulo.construction;

import com.mojang.logging.LogUtils;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.lang.management.ManagementFactory;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.function.ToDoubleFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ConstructionFloorGameTests {
    private static ConstructionPlan plan(BlockPos station, Direction back, int side) {
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        ConstructionBlueprintItem.design(card, Blueprints.Kind.PARTICLE_ACCELERATOR, side);
        return new ConstructionPlan(station, back, card);
    }

    /** 通し番号を使わず、全ての隣接座標と段差を調べる参照実装。 */
    private static Set<BlockPos> reference(ConstructionPlan plan, BlockPos landing, ToDoubleFunction<BlockPos> height,
                                           LivingEntity worker) {
        var seen = new HashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        if (!Double.isFinite(height.applyAsDouble(landing))) return seen;
        seen.add(landing);
        queue.add(landing);
        while (!queue.isEmpty()) {
            BlockPos here = queue.removeFirst();
            double y = height.applyAsDouble(here);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos next = here.relative(side);
                if (!plan.onFloor(next, 0) || seen.contains(next)) continue;
                double other = height.applyAsDouble(next);
                if (!Double.isFinite(other) || Math.abs(other - y) > worker.maxUpStep()) continue;
                if (Math.max(y, other) + worker.getBbHeight() > here.getY() + 2 && Math.min(y, other) <= here.getY()
                        && !worker.level().isEmptyBlock((y < other ? here : next).above(2))) continue;
                seen.add(next);
                queue.addLast(next);
            }
        }
        return seen;
    }

    @GameTest(template = "accelerator")
    public static void builderReachabilityMatchesStepsCeilingsAndReservations(GameTestHelper h) {
        var level = h.getLevel();
        var worker = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        var center = h.absolutePos(new BlockPos(20, 1, 20));
        for (Direction back : Direction.Plane.HORIZONTAL) {
            var plan = plan(center, back, 8);
            var floor = new ConstructionFloor(plan, 0);
            var landing = plan.shaft.relative(back);
            int y = landing.getY();
            var initial = floor.connected(landing, floor.heights(p -> y), worker);
            var roof = landing.relative(back).above(2);
            level.setBlockAndUpdate(roof, Blocks.STONE.defaultBlockState());
            for (int n = 0; n < 24; n++) {
                int pattern = n;
                ToDoubleFunction<BlockPos> sample = p -> {
                    if (p.equals(landing)) return pattern == 0 ? Double.NaN : y;
                    int k = Math.floorMod((p.getX() - center.getX()) * (pattern + 3)
                            + (p.getZ() - center.getZ()) * (2 * pattern - 7) + pattern, 11);
                    return k < 2 ? Double.NaN : y + (k % 4 - 1) * 0.5;
                };
                var expected = reference(plan, landing, sample, worker);
                var reached = floor.connected(landing, floor.heights(sample), worker);
                for (BlockPos pos : BlockPos.betweenClosed(plan.low.offset(-1, 0, -1), plan.high.offset(1, 0, 1))) {
                    h.assertTrue(reached.test(pos) == expected.contains(pos), "段差・天井・予約を含む帰路が変化した");
                    h.assertTrue(initial.test(pos) == plan.onFloor(pos, 0), "設置後を調べると設置前の帰路も変わった");
                }
            }
            level.setBlockAndUpdate(roof, Blocks.AIR.defaultBlockState());
        }
        h.succeed();
    }

    /** -PtestBenchmarks=true で同じ床を同じサーバースレッドから交互に探索する。 */
    @GameTest(template = "accelerator")
    public static void builderReachabilityOfLargeFloor(GameTestHelper h) {
        var plan = plan(h.absolutePos(new BlockPos(20, 1, 3)), Direction.SOUTH, 32);
        var floor = new ConstructionFloor(plan, 0);
        var worker = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        var landing = plan.shaft.south();
        var height = floor.heights(BlockPos::getY);
        var open = floor.connected(landing, height, worker);
        h.assertTrue(open.test(plan.low) && open.test(plan.high) && !open.test(plan.high.east()), "外周の判定が違う");
        var blocked = floor.connected(landing, p -> p.equals(landing) ? Double.NaN : height.applyAsDouble(p), worker);
        h.assertTrue(!blocked.test(landing) && open.test(landing), "踊り場の仮予約が別の探索にも残った");
        if (Boolean.getBoolean("singulo.testBenchmarks")) {
            var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            for (int round = -3; round < 5; round++) {
                for (boolean indexed : new boolean[]{false, true}) {
                    long before = threads.getCurrentThreadAllocatedBytes();
                    long start = System.nanoTime();
                    for (int i = 0; i < 64; i++) {
                        boolean ok;
                        if (indexed) {
                            ok = floor.connected(landing, floor.heights(BlockPos::getY), worker).test(plan.high);
                        } else {
                            var heights = new HashMap<BlockPos, Double>();
                            ok = reference(plan, landing, p -> heights.computeIfAbsent(p, k -> (double) k.getY()), worker)
                                    .contains(plan.high);
                        }
                        if (!ok) h.fail("計測中に外周が分断された");
                    }
                    long nanos = System.nanoTime() - start;
                    long bytes = threads.getCurrentThreadAllocatedBytes() - before;
                    if (round >= 0) LogUtils.getLogger().info("SINGULO_BENCH builder_floor {} x 64, {} us, {} bytes",
                            indexed ? "indexed" : "reference", nanos / 1000, bytes);
                }
            }
        }
        h.succeed();
    }
}
