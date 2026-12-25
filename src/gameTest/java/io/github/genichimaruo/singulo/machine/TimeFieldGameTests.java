package io.github.genichimaruo.singulo.machine;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class TimeFieldGameTests {
    private static final int RADIUS = 3;

    private static TiplerCylinderBlockEntity cylinder(ServerLevel level, BlockPos base) {
        var tipler = new TiplerCylinderBlockEntity(base, SinguloBlocks.TIPLER_CORE.get().defaultBlockState());
        TimeFields.set(level, base, tipler.fieldCenter(), RADIUS, true);
        return tipler;
    }

    private static void advance(ServerLevel level, TiplerCylinderBlockEntity cylinder, int radius, double extra) {
        try {
            var tick = TiplerCylinderBlockEntity.class.getDeclaredMethod("accelerateVanilla", ServerLevel.class, int.class, double.class);
            tick.setAccessible(true);
            tick.invoke(cylinder, level, radius, extra);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static FurnaceBlockEntity start(GameTestHelper h, BlockPos pos) {
        h.setBlock(pos, Blocks.FURNACE);
        FurnaceBlockEntity furnace = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, pos);
        furnace.setItem(0, new ItemStack(Items.RAW_IRON));
        furnace.setItem(1, new ItemStack(Items.COAL));
        return furnace;
    }

    @GameTest(setupTicks = 20, template = "huge", batch = "time_field_overlap")
    public static void extraTicksStayInsideTheOwnersSphere(GameTestHelper h) {
        var level = h.getLevel();
        var lower = cylinder(level, h.absolutePos(new BlockPos(6, 1, 6)));
        var upper = cylinder(level, h.absolutePos(new BlockPos(6, 8, 6)));
        try {
            var furnace = start(h, new BlockPos(6, 12, 6));
            advance(level, lower, RADIUS, 1);
            h.assertTrue(furnace.cookingProgress == 0, "同じ列にある別の場のかまどまで加速した");
            advance(level, upper, RADIUS, 1);
            h.assertTrue(furnace.cookingProgress == 1, "範囲内のかまどを加速しなかった");
        } finally {
            TimeFields.remove(level, lower.getBlockPos());
            TimeFields.remove(level, upper.getBlockPos());
        }
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "huge", batch = "time_field_overlap")
    public static void overlappingCylindersShareOneMultiplier(GameTestHelper h) {
        var level = h.getLevel();
        var left = cylinder(level, h.absolutePos(new BlockPos(4, 1, 6)));
        var right = cylinder(level, h.absolutePos(new BlockPos(9, 1, 6)));
        var reactor = h.absolutePos(new BlockPos(6, 3, 6));
        try {
            var furnace = start(h, new BlockPos(6, 4, 6));
            advance(level, right, RADIUS, 1);
            advance(level, left, RADIUS, 1);
            h.assertTrue(furnace.cookingProgress == 1, "重なった加速を二重に適用した");
            TimeFields.set(level, reactor, reactor, RADIUS, false);
            advance(level, left, RADIUS, 1);
            advance(level, right, RADIUS, 1);
            h.assertTrue(furnace.cookingProgress == 1, "時間膨張と重なっても加速した");
            TimeFields.remove(level, reactor);
            TimeFields.remove(level, left.getBlockPos());
            advance(level, right, RADIUS, 1);
            h.assertTrue(furnace.cookingProgress == 2, "片方の停止後も残った加速が働かない");
        } finally {
            TimeFields.remove(level, reactor);
            TimeFields.remove(level, left.getBlockPos());
            TimeFields.remove(level, right.getBlockPos());
        }
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void cropAccelerationDoesNotWaitForChunkGeneration(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 232_000, p -> {
            var tipler = cylinder(level, p.below(3));
            try {
                // 乱数に依存しないよう、1回分の余りを中心の1マスにだけ使う。
                var carry = TiplerCylinderBlockEntity.class.getDeclaredField("randomTickCarry");
                carry.setAccessible(true);
                carry.setDouble(tipler, 1.0);
                advance(level, tipler, 0, 0);
                h.assertTrue(level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                        "作物の加速で準備中のチャンクを読み込んだ");
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            } finally {
                TimeFields.remove(level, tipler.getBlockPos());
            }
        });
        h.succeed();
    }
}
