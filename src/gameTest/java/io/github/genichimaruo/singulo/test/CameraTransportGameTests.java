package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraNetwork;
import io.github.genichimaruo.singulo.camera.MotionCameraBlockEntity;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class CameraTransportGameTests {
    private CameraTransportGameTests() {}

    private static void setting(CameraBlockEntity camera, String key, int value) {
        var registries = camera.getLevel().registryAccess();
        var tag = camera.saveWithoutMetadata(registries);
        tag.putInt(key, value);
        camera.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, registries, tag));
    }

    @GameTest(template = "tall", batch = "camera_transport")
    public static void rangeAndVideoNetworkRespectBreaks(GameTestHelper h) {
        var level = h.getLevel();
        var base = new BlockPos(2, 1, 2);
        var receiver = h.absolutePos(base);
        var mounted = base.above(9);
        h.setBlock(base, SinguloBlocks.CAMERA_CONTROLLER.get());
        h.setBlock(mounted.east(), Blocks.STONE);
        h.setBlock(mounted, SinguloBlocks.SECURITY_CAMERA.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.WEST));
        CameraBlockEntity camera = h.getBlockEntity(mounted, CameraBlockEntity.class);
        h.assertTrue(CameraNetwork.inRange(level, receiver, camera), "既定の送信距離");
        int previous = ServerConfig.MAX_CAMERA_RANGE.get();
        try {
            ServerConfig.MAX_CAMERA_RANGE.set(8);
            h.assertFalse(CameraNetwork.inRange(level, receiver, camera), "サーバーの無線送信上限");
        } finally {
            ServerConfig.MAX_CAMERA_RANGE.set(previous);
        }
        setting(camera, "CameraRange", 8);
        h.assertTrue(CameraNetwork.inRange(level, receiver.above(), camera), "距離8の境界");
        h.assertFalse(CameraNetwork.inRange(level, receiver, camera), "距離9は圏外");
        h.assertFalse(CameraNetwork.discover(level, receiver).contains(camera), "圏外のカメラが一覧にある");

        h.setBlock(base.above(4), SinguloBlocks.CAMERA_REPEATER.get());
        h.assertTrue(CameraNetwork.inRange(level, receiver, camera), "中継器の先に届かない");
        h.assertTrue(CameraNetwork.discover(level, receiver).contains(camera), "中継先のカメラが一覧にない");
        h.setBlock(base.above(4), Blocks.AIR);
        h.assertFalse(CameraNetwork.inRange(level, receiver, camera), "撤去した中継器が使える");

        for (int i = 1; i < 9; i++) h.setBlock(base.above(i), SinguloBlocks.VIDEO_CABLE.get());
        // 分岐から自分自身に戻る輪があっても同じカメラは一度だけ。
        h.setBlock(base.above(1).east(), SinguloBlocks.VIDEO_CABLE.get());
        h.setBlock(base.above(2).east(), SinguloBlocks.VIDEO_CABLE.get());
        h.assertTrue(CameraNetwork.inRange(level, receiver, camera), "有線で送信できない");
        h.assertTrue(CameraNetwork.discover(level, receiver).stream().filter(c -> c == camera).count() == 1, "配線の輪で重複");
        h.setBlock(base.above(4), SinguloBlocks.SKY_PANEL_CABLE.get());
        h.assertFalse(CameraNetwork.inRange(level, receiver, camera), "人工空パネル接続ケーブルに映像が混線した");
        h.setBlock(base.above(4), SinguloBlocks.VIDEO_CABLE.get());
        h.assertTrue(CameraNetwork.inRange(level, receiver, camera), "再接続が反映されない");
        h.setBlock(mounted, Blocks.AIR);
        h.assertFalse(CameraNetwork.inRange(level, receiver, camera), "撤去した撮影元を参照した");
        h.succeed();
    }

    @GameTest(template = "accelerator", batch = "camera_hops")
    public static void repeaterSearchRespectsHopLimitAndRemovedBridges(GameTestHelper h) {
        var level = h.getLevel();
        var base = new BlockPos(1, 2, 2);
        var origin = h.absolutePos(base);
        h.setBlock(base, SinguloBlocks.CAMERA_CONTROLLER.get());
        for (int i = 1; i <= 4; i++) h.setBlock(base.east(8 * i), SinguloBlocks.CAMERA_REPEATER.get());
        var turn = base.east(32);
        h.setBlock(turn.south(8), SinguloBlocks.CAMERA_REPEATER.get());
        for (var pos : java.util.List.of(turn.south(4), turn.south(16))) {
            h.setBlock(pos.east(), Blocks.STONE);
            h.setBlock(pos, SinguloBlocks.SECURITY_CAMERA.get().defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.WEST));
        }
        CameraBlockEntity four = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, turn.south(4));
        CameraBlockEntity five = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, turn.south(16));
        int previous = ServerConfig.MAX_CAMERA_RANGE.get();
        try {
            ServerConfig.MAX_CAMERA_RANGE.set(8);
            var connected = CameraNetwork.discover(level, origin);
            h.assertTrue(connected.contains(four) && !connected.contains(five)
                    && CameraNetwork.inRange(level, origin, four) && !CameraNetwork.inRange(level, origin, five),
                    "中継器の4段と5段の境界を越えて到達範囲が変化した");
            h.setBlock(base.east(16), Blocks.AIR);
            h.assertFalse(CameraNetwork.discover(level, origin).contains(four), "外した中継器を次の探索で再利用した");
        } finally {
            ServerConfig.MAX_CAMERA_RANGE.set(previous);
        }
        h.succeed();
    }

    @GameTest(template = "large", batch = "motion_camera")
    public static void motionCameraTracksItsLensAndPulsesWhenUnobstructed(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos pos = new BlockPos(4, 5, 1);
        BlockPos origin = h.absolutePos(pos);
        h.setBlock(pos.north(), Blocks.STONE);
        h.setBlock(pos, SinguloBlocks.MOTION_CAMERA.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.SOUTH));
        MotionCameraBlockEntity camera = h.getBlockEntity(pos, MotionCameraBlockEntity.class);
        var registries = level.registryAccess();
        h.assertTrue(BlockEntity.loadStatic(origin, camera.getBlockState(),
                camera.saveWithFullMetadata(registries), registries) instanceof MotionCameraBlockEntity,
                "読み込み直すと動体検知カメラでなくなる");
        var target = pos.south(5);
        var start = h.absolutePos(target).getBottomCenter();
        var pig = h.spawnWithNoFreeWill(EntityType.PIG, target);
        pig.setNoGravity(true);
        h.setBlock(pos.south(2), Blocks.STONE);
        h.runAtTickTime(6, () -> pig.setPos(start.add(0.3, 0, 0)));
        h.runAtTickTime(12, () -> {
            h.assertFalse(camera.active(), "壁の裏の動きを検知した");
            h.setBlock(pos.south(2), Blocks.AIR);
            setting(camera, "Yaw", 90);
            pig.setPos(start);
        });
        h.runAtTickTime(18, () -> {
            h.assertFalse(camera.active(), "旋回後の視野外に反応した");
            setting(camera, "Yaw", 0);
            pig.setPos(start.add(0.3, 0, 0));
        });
        h.runAtTickTime(24, () -> {
            h.assertTrue(camera.active() && level.getSignal(origin, Direction.WEST) == 15, "視野内の動きで信号が出ない");
            // 次の検知時刻に、信号を切らずに延長した場合もチャンクが保存対象になるか確認する。
            h.runAfterDelay(4 - Math.floorMod(level.getGameTime() + origin.hashCode(), 4), () -> {
                pig.setPos(start);
                var state = camera.getBlockState();
                var ticker = state.getTicker(level, SinguloBlockEntities.SECURITY_CAMERA.get());
                var chunk = level.getChunkAt(origin);
                h.assertTrue(camera.active() && ticker != null, "延長前に信号が停止した");
                chunk.tryMarkSaved();
                ticker.tick(level, origin, state, camera);
                h.assertTrue(chunk.isUnsaved() && camera.saveWithoutMetadata(registries).getLongOr("MotionUntil",Long.MIN_VALUE)
                        == level.getGameTime() + MotionCameraBlockEntity.HOLD_TICKS, "延長した停止時刻が保存されない");
            });
        });
        h.runAtTickTime(28 + MotionCameraBlockEntity.HOLD_TICKS + 2, () -> {
            h.assertFalse(camera.active(), "静止した後も信号が止まらない");
            h.assertTrue(level.getSignal(origin, Direction.WEST) == 0, "停止後の信号");
            h.succeed();
        });
    }
}
