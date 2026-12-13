package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.multiblock.AcceleratorRing;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.Structures;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class AcceleratorControllerGameTests {
    private static final Blueprints.Kind KIND = Blueprints.Kind.PARTICLE_ACCELERATOR;
    private static final BlockPos OUTSIDE = new BlockPos(7, 2, 2);
    private static final BlockPos INSIDE = new BlockPos(5, 2, 4); // 内角で北と西の2辺に接する

    private static void track(GameTestHelper h) {
        var controller = h.absolutePos(OUTSIDE);
        Blueprints.layout(KIND, controller, Direction.SOUTH, 8).forEach((p, state) -> {
            if (!p.equals(controller)) h.getLevel().setBlockAndUpdate(p, state);
        });
    }

    private static boolean place(GameTestHelper h, Player player, BlockPos pos, Direction face) {
        var support = h.absolutePos(pos).relative(face.getOpposite());
        var hit = new BlockHitResult(support.getCenter().relative(face, 0.5), face, support, false);
        var stack = player.getMainHandItem();
        var context = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit);
        return ((BlockItem) stack.getItem()).place(context).consumesAction();
    }

    @GameTest(template = "huge")
    public static void secondControllerIsRejectedOnEitherSideWithoutConsumingIt(GameTestHelper h) {
        track(h);
        var level = h.getLevel();
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(h);
        player.setGameMode(GameType.SURVIVAL);
        var controller = Blueprints.controllerBlock(KIND);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(controller, 2));
        h.assertTrue(place(h, player, INSIDE, Direction.SOUTH)
                && Structures.findRing(level, h.absolutePos(INSIDE)) == 8, "One controller at an inside corner must work");
        var far = new BlockPos(7, 2, 11);
        h.assertTrue(!place(h, player, far, Direction.SOUTH) && h.getBlockState(far).isAir()
                && player.getMainHandItem().getCount() == 1, "Outside placement consumed or placed the second controller");
        h.setBlock(INSIDE, Blocks.AIR);
        h.assertTrue(place(h, player, OUTSIDE, Direction.NORTH), "First outside controller was refused");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(controller));
        h.assertTrue(!place(h, player, INSIDE, Direction.SOUTH) && h.getBlockState(INSIDE).isAir()
                && player.getMainHandItem().is(controller.asItem()), "Inside placement consumed or placed a second controller");
        var ring = Structures.inspectRing(level, h.absolutePos(OUTSIDE), false);
        h.assertTrue(ring != null && ring.direction() == Direction.SOUTH && ring.side() == 8, "Wrong controller direction");
        var perimeter = new HashSet<BlockPos>();
        Structures.forEachOuter(ring.bounds(), perimeter::add);
        h.assertTrue(perimeter.size() == 32 && perimeter.contains(h.absolutePos(OUTSIDE)) && perimeter.contains(h.absolutePos(far))
                && !perimeter.contains(h.absolutePos(INSIDE)) && !perimeter.contains(h.absolutePos(new BlockPos(3, 2, 2))),
                "Outer perimeter included a diagonal or missed a face");
        h.succeed();
    }

    private static void tick(GameTestHelper h, MachineBlockEntity machine) {
        MachineBlockEntity.serverTick(h.getLevel(), machine.getBlockPos(), machine.getBlockState(), machine);
    }

    /** 直接設置と撤去を同じ時刻に行い、20tickの再検査待ちに依存しないことを確認する。 */
    @GameTest(template = "huge")
    public static void forcedDuplicateImmediatelyStopsBothAndRestoresExistingStock(GameTestHelper h) {
        track(h);
        var level = h.getLevel();
        var controller = Blueprints.controllerBlock(KIND);
        h.setBlock(OUTSIDE, controller);
        h.setBlock(OUTSIDE.east(), SinguloBlocks.MULTIBLOCK_PORT.get());
        MachineBlockEntity first = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, OUTSIDE);
        var stock = new ItemStack(Items.DIAMOND, 7);
        first.items().setStackInSlot(0, stock.copy());
        first.energy().setEnergy(12_345);
        tick(h, first);
        h.assertTrue(first.structureSize() == 8, "A port should not count as a second controller");
        h.setBlock(INSIDE, controller);
        MachineBlockEntity second = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, INSIDE);
        tick(h, first);
        tick(h, second);
        var outer = h.absolutePos(OUTSIDE);
        h.assertTrue(first.structureSize() == 0 && second.structureSize() == 0 && AcceleratorRing.find(level, outer) == null
                && Blueprints.formedSize(level, outer, KIND) == 0 && Blueprints.formedSize(level, h.absolutePos(INSIDE), KIND) == 0,
                "Two controllers shared a ring");
        h.setBlock(INSIDE, Blocks.AIR);
        tick(h, first);
        h.assertTrue(first.structureSize() == 8 && AcceleratorRing.find(level, outer) != null
                && first.energy().getEnergyStored() == 12_345 && ItemStack.matches(first.items().getStackInSlot(0), stock),
                "Removing the duplicate did not restore operation with the original items and energy");
        h.succeed();
    }

    @GameTest(template = "huge")
    public static void reopeningThenClosingTrackInvalidatesControllerImmediately(GameTestHelper h) {
        track(h);
        var controller = Blueprints.controllerBlock(KIND);
        h.setBlock(OUTSIDE, controller);
        MachineBlockEntity first = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, OUTSIDE);
        tick(h, first);
        h.assertTrue(first.structureSize() == 8, "Initial ring did not form");
        var gap = OUTSIDE.south().west();
        var track = h.getBlockState(gap);
        h.setBlock(gap, Blocks.AIR);
        h.setBlock(INSIDE, controller);
        h.setBlock(gap, track);
        tick(h, first);
        h.assertTrue(first.structureSize() == 0, "A cached controller kept running after a second was added through a gap");
        h.succeed();
    }

    @GameTest(template = "huge")
    public static void controllersPlacedBeforeTheLastTubeCannotShareTheRing(GameTestHelper h) {
        var controller = Blueprints.controllerBlock(KIND);
        h.setBlock(OUTSIDE, controller);
        var opposite = new BlockPos(7, 2, 11);
        h.setBlock(opposite, controller);
        track(h);
        var level = h.getLevel();
        var top = h.absolutePos(OUTSIDE);
        var bottom = h.absolutePos(opposite);
        h.assertTrue(Structures.ringBounds(level, top.south()) != null && Structures.findRing(level, top) == 0
                && Structures.findRing(level, bottom) == 0, "Completing a track bypassed controller exclusivity");
        h.setBlock(OUTSIDE, Blocks.AIR);
        h.setBlock(new BlockPos(3, 2, 2), controller);
        h.setBlock(OUTSIDE.south().above(), controller);
        h.assertTrue(Structures.findRing(level, bottom) == 8, "A diagonal or vertically adjacent controller blocked the ring");
        h.succeed();
    }
}
