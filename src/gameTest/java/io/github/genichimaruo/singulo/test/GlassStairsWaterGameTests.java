package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.block.GlassJoin;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * 水に浸かったガラスの階段（0.21.0）: 水は入り、描くときは空いている区画にだけ水を描く。その区画の分け方を確かめる。
 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class GlassStairsWaterGameTests {
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void glassStairsHoldWaterInTheOpenPart(GameTestHelper h) {
        var block = SinguloBlocks.VARIANTS.get("black_reinforced_glass_stairs").get();
        BlockState north = block.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH);
        // 下の段は全部、上の段は北側（z = 0）だけ埋まる
        h.assertTrue(GlassJoin.filledOctants(north) == 0b0011_1111, "Bottom stairs facing north: " + Integer.toBinaryString(GlassJoin.filledOctants(north)));
        BlockState top = north.setValue(StairBlock.HALF, Half.TOP);
        // 上下逆: 上の段は全部、下の段は北側だけ
        h.assertTrue(GlassJoin.filledOctants(top) == 0b1100_1111, "Top stairs facing north: " + Integer.toBinaryString(GlassJoin.filledOctants(top)));
        BlockState east = north.setValue(StairBlock.FACING, Direction.EAST);
        // 東向き: 上の段は東側（x = 1）だけ
        h.assertTrue(GlassJoin.filledOctants(east) == 0b1011_1011,
                "Bottom stairs facing east: " + Integer.toBinaryString(GlassJoin.filledOctants(east)));
        // 水は入る
        BlockPos at = new BlockPos(1, 1, 1);
        h.setBlock(at, north);
        h.assertTrue(((StairBlock) block).canPlaceLiquid(h.getLevel(), h.absolutePos(at), h.getBlockState(at), Fluids.WATER),
                "Glass stairs refuse water");
        h.setBlock(at, north.setValue(StairBlock.WATERLOGGED, true));
        h.assertTrue(h.getLevel().getFluidState(h.absolutePos(at)).is(Fluids.WATER), "Waterlogged glass stairs hold no water");
        // ハーフブロック（0.21.0）: 模様のないガラス4種。アンドロイド用はぶつかり方を持つ形。下付きは下の4区画、上付きは上の4区画
        for (String id : new String[] {"white_glass_panel_slab", "black_reinforced_glass_slab", "android_gate_glass_slab", "android_barrier_glass_slab"}) {
            var slab = SinguloBlocks.VARIANTS.get(id).get();
            h.assertTrue(slab instanceof GlassJoin.Slab, id + " is not a glass slab");
            h.assertTrue(id.startsWith("android") == (slab instanceof io.github.genichimaruo.singulo.android.AndroidGlassSlab),
                    id + " has the wrong android behaviour");
            BlockState s = slab.defaultBlockState();
            h.assertTrue(GlassJoin.filledOctants(s) == 0b0011_0011, id + " bottom: " + Integer.toBinaryString(GlassJoin.filledOctants(s)));
            BlockState t = s.setValue(net.minecraft.world.level.block.SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP);
            h.assertTrue(GlassJoin.filledOctants(t) == 0b1100_1100, id + " top: " + Integer.toBinaryString(GlassJoin.filledOctants(t)));
        }
        BlockPos slabAt = new BlockPos(3, 1, 1);
        h.setBlock(slabAt, SinguloBlocks.VARIANTS.get("android_gate_glass_slab").get().defaultBlockState()
                .setValue(net.minecraft.world.level.block.SlabBlock.WATERLOGGED, true));
        h.assertTrue(h.getLevel().getFluidState(h.absolutePos(slabAt)).is(Fluids.WATER), "Waterlogged glass slab holds no water");
        // 階段の格子（0.24.0 で区画を形の境目で切るようにした）は、2×2×2 の区画と同じ所を埋める
        GlassJoin.Grid stairs = GlassJoin.grid(north);
        for (int i = 0; i < 8; i++) {
            boolean glass = stairs.filledAt((i & 1) * 0.5 + 0.25, (i >> 1 & 1) * 0.5 + 0.25, (i >> 2 & 1) * 0.5 + 0.25);
            h.assertTrue(glass == ((GlassJoin.filledOctants(north) >> i & 1) != 0), "Stairs grid differs at " + i);
        }
        h.succeed();
    }

    /**
     * ガラスの塀（0.24.0）: 模様のないガラス5種。アンドロイド用はぶつかり方を持つ形。水は入り、ガラスの中（柱と腕）は水を描かない区画、
     * そのまわりは水を描く区画に分かれる。
     */
    @GameTest(setupTicks = 20, template = "empty", timeoutTicks = 40)
    public static void glassWallsHoldWaterAroundThePostAndArms(GameTestHelper h) {
        for (String id : new String[] {"white_glass_panel_wall", "black_reinforced_glass_wall", "collapsar_reinforced_glass_wall",
                "android_gate_glass_wall", "android_barrier_glass_wall"}) {
            var wall = SinguloBlocks.VARIANTS.get(id).get();
            h.assertTrue(wall instanceof GlassJoin.Wall, id + " is not a glass wall");
            h.assertTrue(id.startsWith("android") == (wall instanceof io.github.genichimaruo.singulo.android.AndroidGlassWall),
                    id + " has the wrong android behaviour");
        }
        var block = SinguloBlocks.VARIANTS.get("white_glass_panel_wall").get();
        BlockState state = block.defaultBlockState().setValue(net.minecraft.world.level.block.WallBlock.UP, true)
                .setValue(net.minecraft.world.level.block.WallBlock.NORTH_WALL, net.minecraft.world.level.block.state.properties.WallSide.LOW);
        GlassJoin.Grid grid = GlassJoin.grid(state);
        h.assertTrue(grid.filledAt(0.5, 0.5, 0.5), "Post is not glass");
        h.assertTrue(grid.filledAt(0.5, 0.5, 0.1), "North arm is not glass");
        h.assertFalse(grid.filledAt(0.5, 0.95, 0.1), "Water above the low arm is hidden");
        h.assertFalse(grid.filledAt(0.5, 0.5, 0.9), "Water south of the post is hidden");
        h.assertFalse(grid.filledAt(0.1, 0.5, 0.5), "Water west of the post is hidden");
        h.assertFalse(grid.filledAt(0.28, 0.5, 0.1), "Water beside the arm is hidden");
        BlockPos at = new BlockPos(2, 1, 2);
        h.setBlock(at, state.setValue(net.minecraft.world.level.block.WallBlock.WATERLOGGED, true));
        h.assertTrue(h.getLevel().getFluidState(h.absolutePos(at)).is(Fluids.WATER), "Waterlogged glass wall holds no water");
        h.succeed();
    }

    /** 板ガラスの下の十字塀は高さが混ざっても、中央で高い腕が途切れない。 */
    @GameTest(setupTicks = 20, template = "empty", timeoutTicks = 40)
    public static void glassWallCrossFollowsTallPairUnderPanes(GameTestHelper h) {
        var wall = SinguloBlocks.VARIANTS.get("white_glass_panel_wall").get();
        var center = new BlockPos(3, 1, 3);
        h.setBlock(center, wall);
        for (Direction d : Direction.Plane.HORIZONTAL) h.setBlock(center.relative(d), wall);
        h.assertTrue(GlassJoin.Wall.crossAxis(h.getBlockState(center)) == Direction.Axis.Z, "Low cross should keep its default span");

        // 上に東西の板ガラスを並べ、北にも1枚足す。高さと柱は通常の隣接更新だけで決める。
        BlockPos above = center.above();
        h.setBlock(above, Blocks.GLASS_PANE);
        h.setBlock(above.east(), Blocks.GLASS_PANE);
        h.setBlock(above.west(), Blocks.GLASS_PANE);
        BlockState cross = h.getBlockState(center);
        h.assertTrue(!cross.getValue(WallBlock.UP) && cross.getValue(WallBlock.NORTH_WALL) == WallSide.LOW
                && cross.getValue(WallBlock.SOUTH_WALL) == WallSide.LOW && cross.getValue(WallBlock.EAST_WALL) == WallSide.TALL
                && cross.getValue(WallBlock.WEST_WALL) == WallSide.TALL, "Expected tall east-west pair under panes: " + cross);
        h.assertTrue(GlassJoin.grid(cross).filledAt(0.5, 0.95, 0.5) && GlassJoin.Wall.crossAxis(cross) == Direction.Axis.X,
                "The tall east-west span must fill the middle of the cross");
        h.setBlock(above.north(), Blocks.GLASS_PANE);
        cross = h.getBlockState(center);
        h.assertTrue(cross.getValue(WallBlock.NORTH_WALL) == WallSide.TALL && cross.getValue(WallBlock.SOUTH_WALL) == WallSide.LOW
                && GlassJoin.Wall.crossAxis(cross) == Direction.Axis.X, "An extra tall branch should not interrupt the span");
        h.setBlock(above.south(), Blocks.GLASS_PANE);
        h.setBlock(above.east(), Blocks.AIR);
        h.assertTrue(GlassJoin.Wall.crossAxis(h.getBlockState(center)) == Direction.Axis.Z, "Tall north-south span should stay continuous");
        h.succeed();
    }

    /** ガラスの塀の腕の端（0.24.0）: 同じガラスの塀・元のガラスへ続く端には枠を描かず、ほかの種類の塀へつながる端にだけ描く。 */
    @GameTest(setupTicks = 20, template = "empty", timeoutTicks = 40)
    public static void glassWallsCapOnlyTowardOtherWalls(GameTestHelper h) {
        var wall = (GlassJoin.Wall) SinguloBlocks.VARIANTS.get("black_reinforced_glass_wall").get();
        BlockPos west = new BlockPos(1, 1, 3), mid = new BlockPos(2, 1, 3), east = new BlockPos(3, 1, 3);
        h.setBlock(west, wall.defaultBlockState());
        h.setBlock(mid, wall.defaultBlockState());
        h.setBlock(east, net.minecraft.world.level.block.Blocks.COBBLESTONE_WALL);
        for (BlockPos p : new BlockPos[] {west, mid}) {
            h.setBlock(p, h.getBlockState(p).updateShape(Direction.EAST, h.getBlockState(p.east()), h.getLevel(),
                    h.absolutePos(p), h.absolutePos(p.east())));
        }
        BlockState m = h.getBlockState(mid);
        h.assertTrue(m.getValue(net.minecraft.world.level.block.WallBlock.EAST_WALL) != net.minecraft.world.level.block.state.properties.WallSide.NONE,
                "Glass wall does not connect to the stone wall");
        // 端の枠は状態に持たせず、描くときに隣を見て決める（状態の数はバニラの塀と同じ）
        h.assertTrue(wall.getStateDefinition().getPossibleStates().size() == 324, "Glass wall has extra block states");
        int caps = wall.caps(m, h.getLevel(), h.absolutePos(mid));
        h.assertTrue((caps >> Direction.EAST.get2DDataValue() & 1) != 0, "No frame toward the stone wall");
        h.assertTrue((caps >> Direction.WEST.get2DDataValue() & 1) == 0, "Frame between two glass walls of the same glass");
        BlockState w = h.getBlockState(west);
        h.assertTrue((wall.caps(w, h.getLevel(), h.absolutePos(west)) >> Direction.EAST.get2DDataValue() & 1) == 0,
                "Frame between two glass walls of the same glass");
        h.succeed();
    }

    /**
     * 0.25.0: アンドロイド用のガラスの塀（透過・遮断）は、縦に重ねた同じ塀との境目の縁と面を描かない。ほかのガラスの塀と、種類の違う
     * アンドロイド用の塀どうしは描く。面が上の塀へ続くのは、上の塀にも同じ平面の面があるときと、上の塀のガラスが接して覆うときだけ。
     */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void androidGlassWallsStackWithoutSeams(GameTestHelper h) {
        var gate = (GlassJoin.Wall) SinguloBlocks.VARIANTS.get("android_gate_glass_wall").get();
        var barrier = (GlassJoin.Wall) SinguloBlocks.VARIANTS.get("android_barrier_glass_wall").get();
        var white = (GlassJoin.Wall) SinguloBlocks.VARIANTS.get("white_glass_panel_wall").get();
        h.assertTrue(gate.seamless() && barrier.seamless(), "Android glass walls draw seams between stacked walls");
        h.assertFalse(white.seamless(), "White glass panel walls lost their frame between stacked walls");
        BlockPos low = new BlockPos(2, 1, 2), high = low.above();
        h.setBlock(low, gate.defaultBlockState());
        h.setBlock(high, gate.defaultBlockState());
        h.assertTrue(h.getBlockState(high).equals(gate.stacked(h.getLevel(), h.absolutePos(low), Direction.UP)),
                "Stacked gate glass wall above is not joined");
        h.assertTrue(h.getBlockState(low).equals(gate.stacked(h.getLevel(), h.absolutePos(high), Direction.DOWN)),
                "Stacked gate glass wall below is not joined");
        h.setBlock(high, barrier.defaultBlockState());
        h.assertTrue(gate.stacked(h.getLevel(), h.absolutePos(low), Direction.UP) == null, "Gate glass wall joins a barrier glass wall");
        h.setBlock(low, white.defaultBlockState());
        h.setBlock(high, white.defaultBlockState());
        h.assertTrue(white.stacked(h.getLevel(), h.absolutePos(low), Direction.UP) == null, "White glass panel walls join when stacked");

        var up = net.minecraft.world.level.block.WallBlock.UP;
        var low14 = net.minecraft.world.level.block.state.properties.WallSide.LOW;
        BlockState post = gate.defaultBlockState().setValue(up, true);
        BlockState span = gate.defaultBlockState().setValue(up, false)
                .setValue(net.minecraft.world.level.block.WallBlock.EAST_WALL, low14)
                .setValue(net.minecraft.world.level.block.WallBlock.WEST_WALL, low14);
        // 柱の北の側面（z = 4/16）とその裏の面: 上の柱の同じ面へ続く
        h.assertTrue(GlassJoin.Wall.continuesInto(post, post, Direction.UP, Direction.NORTH, 0.5, 0.25), "Post side stops at the post above");
        h.assertTrue(GlassJoin.Wall.continuesInto(post, post, Direction.UP, Direction.SOUTH, 0.5, 0.25), "Back of the post side stops at the post above");
        h.assertTrue(GlassJoin.Wall.continuesInto(post, post, Direction.DOWN, Direction.NORTH, 0.5, 0.25), "Post side stops at the post below");
        // 柱の上の面は、上の柱に覆われる
        h.assertTrue(GlassJoin.Wall.continuesInto(post, post, Direction.UP, Direction.UP, 0.5, 0.5), "Face between stacked posts is drawn");
        // 上が柱のないまっすぐな塀（腕は z = 5/16〜11/16）: 柱の側面は続かず、腕の外の柱の上の面は残る
        h.assertFalse(GlassJoin.Wall.continuesInto(post, span, Direction.UP, Direction.NORTH, 0.5, 0.25), "Post side continues into a span");
        h.assertFalse(GlassJoin.Wall.continuesInto(post, span, Direction.UP, Direction.UP, 0.5, 0.27), "Uncovered top of the post is hidden");
        h.assertTrue(GlassJoin.Wall.continuesInto(post, span, Direction.UP, Direction.UP, 0.5, 0.5), "Top of the post under the span is drawn");
        h.succeed();
    }
}
