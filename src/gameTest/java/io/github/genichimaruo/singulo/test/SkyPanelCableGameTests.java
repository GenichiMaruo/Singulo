package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.cable.CableBlock;
import io.github.genichimaruo.singulo.cable.CableProfile;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock.Sky;
import io.github.genichimaruo.singulo.gravity.GravityReceiverBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class SkyPanelCableGameTests {
    private SkyPanelCableGameTests() {}

    private static void placeCable(GameTestHelper h, Player player, BlockPos support, Direction side) {
        place(h, player, support, side, SinguloBlocks.SKY_PANEL_CABLE.get());
    }

    private static void place(GameTestHelper h, Player player, BlockPos support, Direction side, Block block) {
        BlockPos pos = h.absolutePos(support);
        var hit = new BlockHitResult(pos.getCenter().relative(side, 0.5), side, pos, false);
        var stack = new ItemStack(block);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var context = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit);
        h.assertTrue(((BlockItem) stack.getItem()).place(context).consumesAction(), "設置できない " + block);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    private static void change(GameTestHelper h, Player player, BlockPos panel) {
        BlockPos pos = h.absolutePos(panel);
        var state = h.getBlockState(panel);
        state.use(h.getLevel(), player, net.minecraft.world.InteractionHand.MAIN_HAND, new BlockHitResult(pos.getCenter(), state.getValue(ArtificialSkyPanelBlock.FACING), pos, false));
    }

    private static Sky sky(GameTestHelper h, BlockPos panel) {
        return h.getBlockState(panel).getValue(ArtificialSkyPanelBlock.SKY);
    }

    @GameTest(template = "empty")
    public static void skyLinksRejectRemovedOrReplacedPanels(GameTestHelper h) {
        var panel = SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState()
                .setValue(ArtificialSkyPanelBlock.FACING, Direction.NORTH);
        var cable = SinguloBlocks.SKY_PANEL_CABLE.get().defaultBlockState();
        var monitor = SinguloBlocks.CAMERA_MONITOR.get().defaultBlockState()
                .setValue(ArtificialSkyPanelBlock.FACING, Direction.NORTH);
        for (var replacement : List.of(Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState(), monitor)) {
            h.assertFalse(ArtificialSkyPanelBlock.sharesSky(replacement, Direction.EAST, panel),
                    "撤去・置換後の位置からパネルにつながった " + replacement);
            h.assertFalse(ArtificialSkyPanelBlock.sharesSky(replacement, Direction.EAST, cable),
                    "撤去・置換後の位置からケーブルにつながった " + replacement);
        }
        h.assertTrue(ArtificialSkyPanelBlock.sharesSky(panel, Direction.EAST, panel), "同じ向きの隣接面がつながらない");
        h.assertFalse(ArtificialSkyPanelBlock.sharesSky(panel, Direction.NORTH, panel), "奥行き方向の面につながった");
        h.assertFalse(ArtificialSkyPanelBlock.sharesSky(panel, Direction.EAST,
                panel.setValue(ArtificialSkyPanelBlock.FACING, Direction.SOUTH)), "逆向きの面につながった");
        h.assertTrue(ArtificialSkyPanelBlock.sharesSky(panel, Direction.SOUTH, cable), "背面のケーブルにつながらない");
        h.assertTrue(ArtificialSkyPanelBlock.sharesSky(cable, Direction.NORTH, panel), "ケーブルからパネルにつながらない");
        h.assertTrue(ArtificialSkyPanelBlock.sharesSky(cable, Direction.EAST, cable), "ケーブル同士がつながらない");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void panelPlacedAtEndOfCableAdoptsRemoteSky(GameTestHelper h) {
        var player = h.makeMockPlayer();
        var panel = SinguloBlocks.ARTIFICIAL_SKY_PANEL.get();
        BlockPos start = new BlockPos(2, 3, 2), end = start.east(2).south();
        h.setBlock(start, panel.defaultBlockState().setValue(ArtificialSkyPanelBlock.SKY, Sky.SPACE));
        placeCable(h, player, start, Direction.EAST);
        placeCable(h, player, start.east(), Direction.SOUTH);
        place(h, player, start.east().south(), Direction.EAST, panel);
        assertLegacyEqual(h, sky(h, end), Sky.SPACE, "配線後に置いたパネルが既設の空を引き継がない");
        assertLegacyEqual(h, h.getBlockState(end).getValue(ArtificialSkyPanelBlock.FACING), Direction.EAST, "向きまで引き継いだ");
        h.assertFalse(h.getBlockState(end).getValue(ArtificialSkyPanelBlock.LIT), "受電器がないのに点灯した");
        change(h, player, end);
        assertLegacyEqual(h, sky(h, start), Sky.BLACK_HOLE, "新しいパネルから既設側への切り替え");
        place(h, player, end, Direction.UP, panel);
        assertLegacyEqual(h, sky(h, end.above()), Sky.BLACK_HOLE, "継ぎ足した壁がブラックホールを引き継がない");
        change(h, player, start);
        assertLegacyEqual(h, sky(h, end.above()), Sky.DAWN, "ケーブルの先の壁が朝焼けに戻らない");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void skyCablePlacementJoinsDifferentSkiesAndUpdatesArms(GameTestHelper h) {
        var player = h.makeMockPlayer();
        var panel = SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState();
        BlockPos center = new BlockPos(3, 3, 3);
        h.setBlock(center.west(), panel.setValue(ArtificialSkyPanelBlock.SKY, Sky.NIGHT));
        h.setBlock(center.east(2), panel);
        placeCable(h, player, center.east(2), Direction.WEST);
        h.setBlock(center, Blocks.WATER);
        placeCable(h, player, center.west(), Direction.EAST);
        assertLegacyEqual(h, sky(h, center.east(2)), Sky.NIGHT, "最寄りのパネルの空を引き継がない");
        assertLegacyEqual(h, sky(h, center.west()), Sky.NIGHT, "接続時に別の空へ進んだ");
        var cable = h.getBlockState(center);
        h.assertTrue(cable.getFluidState().isSourceOfType(Fluids.WATER), "水源が消えた");
        assertLegacyEqual(h, cable.getValue(CableBlock.STRAIGHT), CableProfile.Straight.X, "東西の直線");
        var rotated = cable.rotate(Rotation.CLOCKWISE_90);
        assertLegacyEqual(h, rotated.getValue(CableBlock.STRAIGHT), CableProfile.Straight.Z, "回転後の直線");
        for (Direction side : Direction.values()) {
            assertLegacyEqual(h, rotated.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side)), side.getAxis() == Direction.Axis.Z, "回転後の接続方向");
        }
        h.setBlock(center.north(), SinguloBlocks.GRAVITY_PANEL_RECEIVER.get());
        h.setBlock(center.south(), SinguloBlocks.SKY_PANEL_CABLE.get());
        h.setBlock(center.above(), panel);
        h.setBlock(center.below(), panel);
        for (Direction side : Direction.values()) {
            h.assertTrue(h.getBlockState(center).getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side)), "接続しない方向 " + side);
        }
        assertLegacyEqual(h, h.getBlockState(center).getValue(CableBlock.STRAIGHT), CableProfile.Straight.NONE, "分岐が直線のまま");
        h.setBlock(center.north(), SinguloBlocks.RAYLEIGH_PANEL.get());
        h.setBlock(center.south(), SinguloBlocks.LOW_GRAVITY_PANEL.get());
        h.assertFalse(h.getBlockState(center).getValue(PipeBlock.NORTH), "レイリー散乱パネルに直接接続した");
        h.assertFalse(h.getBlockState(center).getValue(PipeBlock.SOUTH), "重力パネルに直接接続した");
        h.setBlock(center.north(), SinguloBlocks.SKY_PANEL_CONTROLLER.get());
        h.setBlock(center.south(), SinguloBlocks.CAMERA_CONTROLLER.get());
        h.assertTrue(h.getBlockState(center).getValue(PipeBlock.NORTH), "人工空パネル制御盤まで配線されない");
        h.assertFalse(h.getBlockState(center).getValue(PipeBlock.SOUTH), "通常の監視カメラ制御盤に配線された");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void skyCableSharesPowerButSignalsStopAtTheReceiver(GameTestHelper h) {
        var player = h.makeMockPlayer();
        var panel = SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState();
        BlockPos receiver = new BlockPos(1, 4, 3), independent = receiver.south();
        BlockPos branch = receiver.east(), near = branch.north(), bridge = branch.east(), far = bridge.east(2);
        BlockPos wall = far.below().south();
        h.setBlock(receiver, SinguloBlocks.GRAVITY_PANEL_RECEIVER.get());
        h.setBlock(independent, panel);
        h.setBlock(near, panel);
        h.setBlock(far, panel);
        h.setBlock(wall, panel.setValue(ArtificialSkyPanelBlock.FACING, Direction.NORTH));
        h.setBlock(bridge.above(), SinguloBlocks.RAYLEIGH_PANEL.get());
        h.setBlock(bridge.below(), SinguloBlocks.LOW_GRAVITY_PANEL.get());
        placeCable(h, player, receiver, Direction.EAST);
        placeCable(h, player, far, Direction.WEST);
        placeCable(h, player, branch, Direction.EAST);
        GravityReceiverBlockEntity be = (GravityReceiverBlockEntity) h.getBlockEntity(receiver);
        h.onEachTick(() -> be.energy().receiveLong(80, false));
        h.startSequence().thenIdle(5).thenExecute(() -> {
            assertLegacyEqual(h, be.panels(), 4, "ケーブルや対象外のパネルを数えた");
            assertLegacyEqual(h, be.demand(), 80L, "人工空パネル4枚分の消費電力");
            assertLegacyEqual(h, be.activePanels(), 4, "受電器からケーブルの先に電力が届かない");
            change(h, player, near);
            assertLegacyEqual(h, sky(h, wall), Sky.SUNSET, "ケーブルと角を越えて空が切り替わらない");
            assertLegacyEqual(h, sky(h, independent), Sky.DAWN, "受電器越しに別の空まで切り替わった");
            h.setBlock(bridge, Blocks.AIR);
        }).thenIdle(2).thenExecute(() -> {
            assertLegacyEqual(h, be.demand(), 40L, "切断後も遠くのパネルを数えた");
            h.assertTrue(h.getBlockState(near).getValue(ArtificialSkyPanelBlock.LIT), "受電器側も消灯した");
            h.assertFalse(h.getBlockState(wall).getValue(ArtificialSkyPanelBlock.LIT), "切断先が点灯したまま");
            change(h, player, wall);
            assertLegacyEqual(h, sky(h, far), Sky.NIGHT, "切断先の空が切り替わらない");
            assertLegacyEqual(h, sky(h, near), Sky.SUNSET, "切断したケーブルが空を伝えた");
            placeCable(h, player, branch, Direction.EAST);
            assertLegacyEqual(h, sky(h, near), sky(h, wall), "再接続時に空が揃わない");
        }).thenIdle(3).thenExecute(() -> {
            assertLegacyEqual(h, be.activePanels(), 4, "再接続しても給電が戻らない");
            h.assertTrue(h.getBlockState(wall).getValue(ArtificialSkyPanelBlock.LIT), "再接続後の壁が消灯したまま");
        }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void thirdReceiverCanPowerBothCableBranches(GameTestHelper h) {
        BlockPos first = new BlockPos(1, 3, 3), middle = first.east(2), last = middle.east(2);
        for (BlockPos pos : List.of(first, middle, last)) h.setBlock(pos, SinguloBlocks.GRAVITY_PANEL_RECEIVER.get());
        for (BlockPos pos : List.of(first.east(), middle.east())) {
            h.setBlock(pos, SinguloBlocks.SKY_PANEL_CABLE.get());
            h.setBlock(pos.below(), SinguloBlocks.ARTIFICIAL_SKY_PANEL.get());
        }
        GravityReceiverBlockEntity supply = (GravityReceiverBlockEntity) h.getBlockEntity(last);
        h.onEachTick(() -> supply.energy().receiveLong(40, false));
        h.succeedWhen(() -> {
            assertLegacyEqual(h, supply.supplyingPanels(), 2, "末端の受電器から反対側の枝へ給電できない");
            for (BlockPos pos : List.of(first, middle, last)) {
                GravityReceiverBlockEntity be = (GravityReceiverBlockEntity) h.getBlockEntity(pos);
                assertLegacyEqual(h, be.activePanels(), 2, "受電器によって点灯枚数が異なる");
                assertLegacyEqual(h, be.demand(), 40L, "受電器によって必要な電力が異なる");
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void skyCableLoopCountsEachPanelOnceAndKeepsTheShorterPathFirst(GameTestHelper h) {
        var player = h.makeMockPlayer();
        BlockPos receiver = new BlockPos(1, 3, 3), near = receiver.east(), far = near.east(3);
        h.setBlock(receiver, SinguloBlocks.GRAVITY_PANEL_RECEIVER.get());
        h.setBlock(near, SinguloBlocks.ARTIFICIAL_SKY_PANEL.get());
        h.setBlock(far, SinguloBlocks.ARTIFICIAL_SKY_PANEL.get());
        for (Direction side : new Direction[]{Direction.UP, Direction.DOWN}) {
            placeCable(h, player, near, side);
            for (int x = 0; x < 3; x++) placeCable(h, player, near.relative(side).east(x), Direction.EAST);
        }
        GravityReceiverBlockEntity be = (GravityReceiverBlockEntity) h.getBlockEntity(receiver);
        h.onEachTick(() -> be.energy().receiveLong(h.getTick() < 10 ? 20 : 40, false));
        h.runAtTickTime(5, () -> {
            assertLegacyEqual(h, be.panels(), 2, "環状配線でパネルを重複して数えた");
            assertLegacyEqual(h, be.demand(), 40L, "環状配線の消費電力");
            h.assertTrue(h.getBlockState(near).getValue(ArtificialSkyPanelBlock.LIT), "近いパネルが消灯した");
            h.assertFalse(h.getBlockState(far).getValue(ArtificialSkyPanelBlock.LIT), "電力不足でも遠いパネルが点灯した");
            change(h, player, near);
            assertLegacyEqual(h, sky(h, far), Sky.SUNSET, "環状配線で1回切り替えた後の空");
            h.setBlock(near.east().above(), Blocks.AIR);
        });
        h.runAtTickTime(14, () -> {
            assertLegacyEqual(h, be.supplyingPanels(), 2, "残った経路を通って給電できない");
            h.assertTrue(h.getBlockState(far).getValue(ArtificialSkyPanelBlock.LIT), "遠いパネルが再点灯しない");
            h.succeed();
        });
    }
    private static void assertLegacyEqual(net.minecraft.gametest.framework.GameTestHelper helper, Object actual, Object expected, String detail) {
        helper.assertTrue(java.util.Objects.equals(actual, expected), detail + ": expected " + expected + ", got " + actual);
    }
}
