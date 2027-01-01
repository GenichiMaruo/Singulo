package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.block.GlassJoin;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** 0.23.0: この作品のガラス（アンドロイド用を除く）は、種類が違っても接する面を描かない。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class GlassFamilyGameTests {
    private static final String[] WALL_BASES = {"white_glass_panel", "black_reinforced_glass", "collapsar_reinforced_glass",
            "android_gate_glass", "android_barrier_glass"};

    private GlassFamilyGameTests() {}

    private static BlockState slab(String id, SlabType type) {
        return SinguloBlocks.VARIANTS.get(id).get().defaultBlockState().setValue(SlabBlock.TYPE, type);
    }

    /** アンドロイド用のガラスも、ほかのガラスと同じように空の光をそのまま通し、角を暗くしない。 */
    @GameTest(template = "empty")
    public static void androidGlassPassesSkylightLikeGlass(GameTestHelper h) {
        var at = h.absolutePos(new net.minecraft.core.BlockPos(2, 1, 2));
        int found = 0;
        for (var block : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
            if (!(block instanceof io.github.genichimaruo.singulo.android.AndroidGlassBlock)) continue;
            found++;
            BlockState state = block.defaultBlockState();
            h.assertTrue(state.propagatesSkylightDown(h.getLevel(), at) && state.getLightBlock(h.getLevel(), at) == 0, block + " が空の光を弱める");
            h.assertTrue(state.getShadeBrightness(h.getLevel(), at) == Blocks.GLASS.defaultBlockState().getShadeBrightness(h.getLevel(), at),
                    block + " が角を暗くする");
        }
        h.assertTrue(found >= 2, "アンドロイド用のガラスが見つからない");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void glassWallsKeepThePanelSurfaceIntact(GameTestHelper h) {
        for (String id : WALL_BASES) {
            var wall = (GlassJoin.Wall) SinguloBlocks.VARIANTS.get(id + "_wall").get();
            BlockState panel = wall.base().defaultBlockState();
            BlockState post = wall.defaultBlockState().setValue(WallBlock.UP, true);
            BlockState rail = post.setValue(WallBlock.UP, false).setValue(WallBlock.WEST_WALL, WallSide.LOW)
                    .setValue(WallBlock.EAST_WALL, WallSide.LOW);
            for (BlockState shape : new BlockState[]{post, rail, rail.setValue(WallBlock.UP, true)}) {
                h.assertTrue(GlassJoin.grid(shape).filledAt(0.5, 0.01, 0.5), id + " の塀の底がない");
                h.assertTrue(GlassJoin.filledOctants(shape) == 0, id + " の塀がガラス上面の一部を消した");
                h.assertFalse(panel.skipRendering(shape, Direction.UP), id + " のガラス上面が消えた");
                h.assertTrue(shape.skipRendering(panel, Direction.DOWN), id + " の塀の底がガラス上面と重なる");
            }
        }
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void glassWallsLeaveIceSurfaceVisible(GameTestHelper h) {
        BlockState[] floors = {Blocks.ICE.defaultBlockState(), Blocks.FROSTED_ICE.defaultBlockState()};
        for (String id : WALL_BASES) {
            var wall = SinguloBlocks.VARIANTS.get(id + "_wall").get();
            for (BlockState shape : wall.getStateDefinition().getPossibleStates()) {
                for (BlockState ice : floors) {
                    h.assertFalse(ice.skipRendering(shape, Direction.UP), id + " の下の氷の上面が消えた");
                    h.assertTrue(shape.skipRendering(ice, Direction.DOWN), id + " の塀の底が氷の上面と重なる");
                    h.assertFalse(shape.skipRendering(ice, Direction.EAST), id + " の塀の側面まで消えた");
                    h.assertFalse(shape.skipRendering(ice, Direction.UP), id + " の塀の上面まで消えた");
                }
                h.assertFalse(shape.skipRendering(Blocks.AIR.defaultBlockState(), Direction.DOWN), id + " の宙に浮いた塀の底が消えた");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void differentGlassesHideSharedFaces(GameTestHelper h) {
        BlockState white = SinguloBlocks.WHITE_GLASS_PANEL.get().defaultBlockState();
        BlockState black = SinguloBlocks.BLACK_REINFORCED_GLASS.get().defaultBlockState();
        BlockState collapsarStar = SinguloBlocks.COLLAPSAR_STAR_GLASS.get().defaultBlockState();
        BlockState whiteStar = SinguloBlocks.WHITE_STAR_GLASS_PANEL.get().defaultBlockState();
        BlockState ruin = SinguloBlocks.INTACT_RUIN_GLASS.get().defaultBlockState();
        BlockState lab = SinguloBlocks.LAB_GLASS.get().defaultBlockState();
        BlockState android = SinguloBlocks.ANDROID_BARRIER_GLASS.get().defaultBlockState();
        for (BlockState[] pair : new BlockState[][]{{white, black}, {black, collapsarStar}, {whiteStar, white}, {ruin, lab}, {lab, white}}) {
            h.assertTrue(pair[0].skipRendering(pair[1], Direction.EAST) && pair[1].skipRendering(pair[0], Direction.WEST),
                    "違う種類のガラスの間の面を描いている: " + pair[0] + " / " + pair[1]);
        }
        h.assertFalse(white.skipRendering(android, Direction.EAST), "アンドロイド用のガラスとの間の面まで消した");
        // 違うガラスのハーフブロック（上付き）: 上の別のガラスのブロックとの間の面を描かない。横の面は半分しか覆わないので描く
        BlockState blackSlab = slab("black_reinforced_glass_slab", SlabType.TOP);
        h.assertTrue(blackSlab.skipRendering(white, Direction.UP), "ハーフブロックと上のガラスの間の面を描いている");
        h.assertTrue(white.skipRendering(blackSlab, Direction.DOWN), "ガラスと下のハーフブロックの間の面を描いている");
        h.assertFalse(white.skipRendering(blackSlab, Direction.EAST), "半分しか覆わない横の面を消した");
        // 重ねハーフブロック（白黒）とコラプサーのガラスの間も描かない
        BlockState mixed = SinguloBlocks.MIXED_GLASS_SLAB.get().defaultBlockState();
        h.assertTrue(collapsarStar.skipRendering(mixed, Direction.NORTH) && mixed.skipRendering(collapsarStar, Direction.SOUTH),
                "重ねハーフブロックと別のガラスの間の面を描いている");
        h.succeed();
    }
}
