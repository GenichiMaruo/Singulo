package io.github.genichimaruo.singulo.test;

import com.mojang.logging.LogUtils;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.ruin.lab.LabLayout;
import io.github.genichimaruo.singulo.ruin.lab.LabPieces;
import java.lang.management.ManagementFactory;
import java.util.function.Function;
import net.minecraft.core.Vec3i;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class LabLayoutCostGameTests {
    private static LabLayout layout(Function<String, Vec3i> sizes, long seed, int dx, int dz) {
        return LabLayout.create(seed, sizes, dx, dz, -30);
    }

    /** 位置を移しても、同じ種から選ばれる部屋・向き・廊下の折れ点・扉・接続順が変わらないこと。 */
    @GameTest(template = "empty", batch = "lab_layout_translation")
    public static void labLayoutPreservesOrderedDoorsAndBends(GameTestHelper h) {
        var templates = h.getLevel().getStructureManager();
        Function<String, Vec3i> sizes = name -> templates.getOrCreate(LabPieces.Room.id(name)).getSize();
        for (long seed : new long[]{0, 4, 43, 73, -19, Long.MAX_VALUE}) {
            var a = layout(sizes, seed, 1000, 2000);
            var b = layout(sizes, seed, -1000, -2000);
            h.assertTrue(a.rooms.size() == b.rooms.size() && a.doors.size() == b.doors.size()
                    && a.corridors.size() == b.corridors.size() && a.links.size() == b.links.size(), "研究所の構成が違う " + seed);
            for (int i = 0; i < a.rooms.size(); i++) {
                var p = a.rooms.get(i);
                var q = b.rooms.get(i);
                h.assertTrue(p.name().equals(q.name()) && p.rotation() == q.rotation()
                        && p.box().moved(-2000, 0, -4000).equals(q.box()), "部屋の種類・位置・向きが違う " + seed);
            }
            for (int i = 0; i < a.doors.size(); i++) {
                var p = a.doors.get(i);
                var q = b.doors.get(i);
                h.assertTrue(p.wall().offset(-2000, 0, -4000).equals(q.wall()) && p.out() == q.out() && p.bulkhead() == q.bulkhead()
                        && p.hullWall() == q.hullWall(), "出入口が違う " + seed);
            }
            for (int i = 0; i < a.corridors.size(); i++) {
                var moved = a.corridors.get(i).points().stream().map(p -> p.offset(-2000, 0, -4000)).toList();
                h.assertTrue(moved.equals(b.corridors.get(i).points()), "廊下の折れ点が違う " + seed);
            }
            for (int i = 0; i < a.links.size(); i++) {
                h.assertTrue(java.util.Arrays.equals(a.links.get(i), b.links.get(i)), "接続順が違う " + seed);
            }
        }
        if (Boolean.getBoolean("singulo.testBenchmarks")) measure(sizes);
        h.succeed();
    }

    private static void measure(Function<String, Vec3i> sizes) {
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        for (int round = -3; round < 5; round++) {
            long before = threads.getCurrentThreadAllocatedBytes();
            long start = System.nanoTime();
            int rooms = 0;
            for (int seed = 0; seed < 64; seed++) rooms += layout(sizes, seed, 1000, 2000).rooms.size();
            long nanos = System.nanoTime() - start;
            long bytes = threads.getCurrentThreadAllocatedBytes() - before;
            if (round >= 0) LogUtils.getLogger().info("SINGULO_BENCH lab_layout 64 seeds, {} rooms, {} us, {} bytes",
                    rooms, nanos / 1000, bytes);
        }
    }
}
