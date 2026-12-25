package io.github.genichimaruo.singulo.android;

import com.mojang.logging.LogUtils;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import java.lang.management.ManagementFactory;
import java.util.List;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ConstructionRouteGameTests {
    /** これまでの1/3ブロック刻みの判定を基準にする。 */
    private static boolean reference(RuinAndroid worker, Vec3 delta, boolean walking) {
        var level = worker.level();
        int count = Math.max(1, Mth.ceil(delta.length() * 3));
        for (int i = 1; i <= count; i++) {
            Vec3 offset = delta.scale((double) i / count);
            BlockPos feet = BlockPos.containing(worker.position().add(offset).add(0, 0.01, 0));
            if (!level.isLoaded(feet) || worker.forbidden(feet.getX(), feet.getY(), feet.getZ())
                    || walking && !AndroidPathing.blocks(level, feet.below(), worker) && !AndroidPathing.blocks(level, feet, worker)
                    || !level.noCollision(worker, worker.getBoundingBox().move(offset).deflate(0.001))) return false;
        }
        return true;
    }

    @GameTest(template = "empty")
    public static void constructionRouteMatchesIndividualSteps(GameTestHelper h) throws ReflectiveOperationException {
        var worker = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        var goal = new AndroidConstructionGoal(worker);
        var mining = new AndroidMiningGoal(worker);
        var clear = AndroidMiningGoal.class.getDeclaredMethod("clear", Vec3.class, double.class);
        clear.setAccessible(true);
        for (int x = 1; x <= 6; x++) {
            for (int z = 1; z <= 6; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        }
        var start = new BlockPos(1, 2, 2);
        var mid = new BlockPos(3, 2, 2);
        var corner = new BlockPos(2, 2, 4);
        var forbidden = RuinAndroid.class.getDeclaredField("avoidZones");
        forbidden.setAccessible(true);
        var origin = Vec3.atBottomCenterOf(h.absolutePos(start));
        worker.snapTo(origin.x, origin.y, origin.z, 0, 0);
        var straight = new Vec3(4, 0, 0);
        h.assertTrue(goal.clearRoute(straight, true), "平らな通路で立ち止まった");
        if (Boolean.getBoolean("singulo.testBenchmarks")) measure(h, worker, goal, straight);
        int passed = 0, blocked = 0;
        var obstacles = List.of(Blocks.AIR, Blocks.STONE, SinguloBlocks.ANDROID_GATE_GLASS.get(),
                SinguloBlocks.ANDROID_BARRIER_GLASS.get(), Blocks.STONE_SLAB, Blocks.OAK_FENCE);
        for (int flags = 0; flags < 16; flags++) {
            h.setBlock(mid.below(), (flags & 1) != 0 ? Blocks.AIR : Blocks.STONE);
            h.setBlock(mid.above(), (flags & 2) != 0 ? Blocks.STONE : Blocks.AIR);
            h.setBlock(corner, (flags & 4) != 0 ? Blocks.STONE : Blocks.AIR);
            forbidden.set(worker, (flags & 8) != 0 ? List.of(BoundingBox.fromCorners(h.absolutePos(mid), h.absolutePos(mid.above()))) : List.of());
            for (var obstacle : obstacles) {
                h.setBlock(mid, obstacle);
                for (var delta : List.of(straight, new Vec3(3.25, 0, 0.1), new Vec3(3, 0, 2),
                        new Vec3(1.5, 0, 2.75), new Vec3(3, 1, 0), new Vec3(0.1, 0, 0))) {
                    for (double distance : new double[]{0.35, 1.1, delta.length()}) {
                        boolean expected = miningReference(worker, delta, distance);
                        if ((boolean) clear.invoke(mining, delta, distance) != expected) {
                            h.fail("採掘時の経路が変化 " + flags + "/" + obstacle + "/" + delta + "/" + distance);
                        }
                    }
                    for (boolean walk : new boolean[]{true, false}) {
                        boolean expected = reference(worker, delta, walk);
                        if (expected) passed++; else blocked++;
                        if (goal.clearRoute(delta, walk) != expected) h.fail("経路が変化 " + flags + "/" + obstacle + "/" + delta + "/" + walk);
                    }
                }
            }
        }
        h.assertTrue(passed > 0 && blocked > 0, "通れる経路と止まる経路を比較できない");
        h.succeed();
    }

    private static void measure(GameTestHelper h, RuinAndroid worker, AndroidConstructionGoal goal, Vec3 delta) {
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        for (int round = -4; round < 7; round++) {
            for (int pass = 0; pass < 2; pass++) {
                boolean old = ((pass + round) & 1) == 0;
                long before = threads.getCurrentThreadAllocatedBytes(), cpu = threads.getCurrentThreadCpuTime();
                for (int i = 0; i < 512; i++) {
                    if (!(old ? reference(worker, delta, true) : goal.clearRoute(delta, true))) h.fail("計測中に通路が塞がった");
                }
                long time = threads.getCurrentThreadCpuTime() - cpu;
                long bytes = threads.getCurrentThreadAllocatedBytes() - before;
                if (round >= 0) LogUtils.getLogger().info("SINGULO_BENCH clear_route {} x 512, {} cpu_us, {} bytes",
                        old ? "before" : "after", time / 1000, bytes);
            }
        }
    }

    /** 採掘時は半ブロックずつ、最後の端数だけ短く進む。 */
    private static boolean miningReference(RuinAndroid worker, Vec3 direction, double distance) {
        double length = direction.length(), reach = Math.min(distance, length);
        int count = Math.max(1, Mth.ceil(reach / 0.5));
        for (int i = 1; i <= count; i++) {
            Vec3 offset = direction.scale(Math.min(reach, i * 0.5) / length);
            BlockPos feet = BlockPos.containing(worker.position().add(offset).add(0, 0.01, 0));
            if (worker.forbidden(feet.getX(), feet.getY(), feet.getZ())
                    || !worker.level().noCollision(worker, worker.getBoundingBox().move(offset).deflate(0.001))) return false;
        }
        return true;
    }

    private static RuinAndroid edge(GameTestHelper h, int offset) {
        var level = h.getLevel();
        var pos = PendingChunks.loadedEdge(h, offset);
        var worker = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        worker.setPos(pos.getCenter());
        return worker;
    }

    @GameTest(template = "empty")
    public static void constructionDoesNotCrossAnUnknownCorner(GameTestHelper h) {
        var worker = edge(h, 244_000);
        h.assertFalse(new AndroidConstructionGoal(worker).clearRoute(new Vec3(0.45, 0, 0), false),
                "足元は読み込み済みでも、体が未読込の区画にはみ出した");
        h.assertFalse(h.getLevel().isLoaded(worker.blockPosition().east()), "移動判定で隣の区画を読み込んだ");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void miningDoesNotCrossAnUnknownCorner(GameTestHelper h) throws ReflectiveOperationException {
        var worker = edge(h, 246_000);
        var goal = new AndroidMiningGoal(worker);
        var clear = AndroidMiningGoal.class.getDeclaredMethod("clear", Vec3.class, double.class);
        clear.setAccessible(true);
        h.assertFalse((boolean) clear.invoke(goal, new Vec3(0.45, 0, 0), 0.45),
                "採掘場で体の一部が未読込の区画にはみ出した");
        h.assertFalse(h.getLevel().isLoaded(worker.blockPosition().east()), "移動判定で隣の区画を読み込んだ");
        h.succeed();
    }
}
