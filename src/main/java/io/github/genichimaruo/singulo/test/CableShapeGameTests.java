package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.cable.CableBlock;
import io.github.genichimaruo.singulo.cable.CableProfile;
import io.github.genichimaruo.singulo.cable.ConduitCover;
import io.github.genichimaruo.singulo.pipe.PipeProfile;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** ケーブルの当たり判定が見た目（断面）どおりで、まっすぐ敷くと中心も同じ断面になること。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class CableShapeGameTests {
    private CableShapeGameTests() {}

    @GameTest(setupTicks = 20, template = "empty")
    public static void straightCableKeepsProfile(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        for (int z = 1; z <= 3; z++) {
            helper.setBlock(new BlockPos(3, 1, z), SinguloBlocks.TOPOLOGICAL_WIRE.get());
        }
        BlockState mid = helper.getBlockState(new BlockPos(3, 1, 2));
        helper.assertTrue(mid.getValue(CableBlock.STRAIGHT) == CableProfile.Straight.Z, "まっすぐ扱いにならない: " + mid);
        AABB box = mid.getShape(helper.getLevel(), helper.absolutePos(new BlockPos(3, 1, 2)), CollisionContext.empty()).bounds();
        // トポロジカル導線の断面は 5〜11。まっすぐなら奥行きは 0〜16 で、幅・高さは断面のまま
        helper.assertTrue(Math.abs(box.minX - 5 / 16.0) < 1e-6 && Math.abs(box.maxX - 11 / 16.0) < 1e-6
                && box.minZ == 0 && box.maxZ == 1, "当たり判定が断面と合わない: " + box);
        BlockState end = helper.getBlockState(new BlockPos(3, 1, 1));
        helper.assertTrue(end.getValue(CableBlock.STRAIGHT) == CableProfile.Straight.NONE, "端がまっすぐ扱いになる");
        checkShapes(helper, SinguloBlocks.HORIZON_BUS.get(), CableProfile.HORIZON::core, CableProfile.HORIZON::arm);
        checkShapes(helper, SinguloBlocks.HORIZON_DUCT.get(), PipeProfile.HORIZON::core, PipeProfile.HORIZON::arm);
        helper.succeed();
    }

    /** どのつながり方でも形は中心と腕を合わせたもので、2回目からは作り直さない（ワールドを開くたびに全部の状態で尋ねられる）。 */
    private static void checkShapes(GameTestHelper helper, Block block, Function<CableProfile.Straight, VoxelShape> core,
                                    Function<Direction, VoxelShape> arm) {
        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            if (state.getValue(BlockStateProperties.WATERLOGGED) || ConduitCover.of(state) != ConduitCover.State.NONE) continue;
            VoxelShape expected = core.apply(state.getValue(CableBlock.STRAIGHT));
            var connected = java.util.EnumSet.noneOf(Direction.class);
            for (var e : CableBlock.CONNECTIONS.entrySet()) {
                if (state.getValue(e.getValue())) {
                    connected.add(e.getKey());
                    expected = Shapes.or(expected, arm.apply(e.getKey()));
                }
            }
            CableProfile.Straight straight = CableProfile.Straight.NONE;
            if (connected.size() == 2) {
                var side = connected.iterator().next();
                if (connected.contains(side.getOpposite())) straight = switch (side.getAxis()) {
                    case X -> CableProfile.Straight.X;
                    case Y -> CableProfile.Straight.Y;
                    case Z -> CableProfile.Straight.Z;
                };
            }
            helper.assertTrue(CableBlock.withStraight(state).getValue(CableBlock.STRAIGHT) == straight,
                    "直線の向きが両端のつながりと合わない: " + state);
            VoxelShape shape = state.getShape(helper.getLevel(), BlockPos.ZERO, CollisionContext.empty());
            helper.assertTrue(!Shapes.joinIsNotEmpty(shape, expected, BooleanOp.NOT_SAME), "形が中心と腕に合わない: " + state);
            helper.assertTrue(shape == state.getShape(helper.getLevel(), BlockPos.ZERO, CollisionContext.empty()),
                    "形を毎回作り直している: " + state);
        }
    }
}
