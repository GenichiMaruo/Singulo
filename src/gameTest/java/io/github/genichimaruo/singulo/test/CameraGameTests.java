package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraControllerBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraMonitorBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraPreviewPayload;
import io.github.genichimaruo.singulo.camera.CameraSettingsPayload;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class CameraGameTests {
    private CameraGameTests() {}

    private static BlockState against(GameTestHelper h, Block block, Player player, BlockPos base, Direction side) {
        BlockPos pos = h.absolutePos(base);
        var hit = new BlockHitResult(pos.getCenter().relative(side, 0.5), side, pos, false);
        return block.getStateForPlacement(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, new ItemStack(block), hit));
    }

    @GameTest(template = "empty")
    public static void camerasAndMonitorsFaceOutFromAllSixSurfaces(GameTestHelper h) {
        BlockPos base = new BlockPos(3, 3, 3);
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        var facing = BlockStateProperties.FACING;
        var monitor = SinguloBlocks.CAMERA_MONITOR.get();
        h.setBlock(base, Blocks.STONE);
        for (Direction face : Direction.values()) {
            BlockPos pos = base.relative(face);
            for (Block block : List.<Block>of(SinguloBlocks.SECURITY_CAMERA.get(), SinguloBlocks.PANORAMIC_CAMERA.get(), monitor)) {
                BlockState state = against(h, block, player, base, face);
                h.assertValueEqual(state.getValue(facing), face, "取り付けた面の外側を向く");
                h.assertTrue(state.canSurvive(h.getLevel(), h.absolutePos(pos)), "取り付け面に固定できる");
                h.assertValueEqual(state.rotate(Rotation.CLOCKWISE_90).getValue(facing), Rotation.CLOCKWISE_90.rotate(face), "回転");
                h.assertValueEqual(state.mirror(Mirror.FRONT_BACK).getValue(facing), Mirror.FRONT_BACK.mirror(face), "反転");
                h.setBlock(pos, state);
                if (block == monitor) {
                    CameraMonitorBlockEntity be = h.getBlockEntity(pos, CameraMonitorBlockEntity.class);
                    h.assertValueEqual(be.facing(), face, "モニターの表示面");
                } else {
                    CameraBlockEntity be = h.getBlockEntity(pos, CameraBlockEntity.class);
                    h.assertValueEqual(be.facing(), face, "カメラの基準方向");
                }
            }
            h.setBlock(pos, Blocks.AIR);
        }
        h.setBlock(base, monitor.defaultBlockState().setValue(facing, Direction.DOWN));
        h.assertValueEqual(against(h, monitor, player, base, Direction.EAST).getValue(facing), Direction.DOWN, "画面の縁から延長");
        player.setShiftKeyDown(true);
        h.assertValueEqual(against(h, monitor, player, base, Direction.EAST).getValue(facing), Direction.EAST, "スニークで別の向き");
        BlockState camera = against(h, SinguloBlocks.SECURITY_CAMERA.get(), player, base, Direction.DOWN);
        h.setBlock(base, Blocks.AIR);
        h.assertTrue(camera.updateShape(h.getLevel(), h.getLevel(), h.absolutePos(base.below()), Direction.UP,
                h.absolutePos(base), Blocks.AIR.defaultBlockState(), h.getLevel().getRandom()).isAir(), "取り付け面が消えたらカメラが外れる");
        h.succeed();
    }

    private static CameraSettingsPayload transmit(CameraSettingsPayload settings) {
        return transmit(CameraSettingsPayload.STREAM_CODEC, settings);
    }

    private static CameraPreviewPayload transmit(CameraPreviewPayload preview) {
        return transmit(CameraPreviewPayload.STREAM_CODEC, preview);
    }

    private static <T> T transmit(StreamCodec<ByteBuf, T> codec, T payload) {
        ByteBuf buffer = Unpooled.buffer();
        try {
            codec.encode(buffer, payload);
            return codec.decode(buffer);
        } finally {
            buffer.release();
        }
    }

    private static BlockEntity reload(GameTestHelper h, BlockEntity entity) {
        var registries = h.getLevel().registryAccess();
        return BlockEntity.loadStatic(entity.getBlockPos(), entity.getBlockState(), entity.saveWithFullMetadata(registries), registries);
    }

    private static void sync(GameTestHelper h, BlockEntity source, BlockEntity client) {
        var registries = h.getLevel().registryAccess();
        client.handleUpdateTag(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, registries, source.getUpdateTag(registries)));
    }

    private static CameraBlockEntity mounted(GameTestHelper h, BlockPos pos, boolean panoramic) {
        h.setBlock(pos.below(), Blocks.STONE);
        var block = panoramic ? SinguloBlocks.PANORAMIC_CAMERA.get() : SinguloBlocks.SECURITY_CAMERA.get();
        h.setBlock(pos, block.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        return h.getBlockEntity(pos, CameraBlockEntity.class);
    }

    @GameTest(template = "empty")
    public static void liveCameraSteeringCanSwitchCancelAndCommit(GameTestHelper h) {
        BlockPos at = new BlockPos(1, 2, 2);
        h.setBlock(at, SinguloBlocks.CAMERA_CONTROLLER.get());
        CameraControllerBlockEntity control = h.getBlockEntity(at, CameraControllerBlockEntity.class);
        var first = mounted(h, new BlockPos(3, 3, 4), false);
        var second = mounted(h, new BlockPos(5, 3, 4), false);
        var dome = mounted(h, new BlockPos(5, 3, 5), true);
        BlockPos from = control.getBlockPos(), a = first.getBlockPos(), b = second.getBlockPos();
        ServerPlayer owner = TestScope.loggedInPlayer(h, "camera_aim");
        ServerPlayer other = TestScope.loggedInPlayer(h, "camera_other");
        owner.setPos(from.east().getBottomCenter());
        other.setPos(from.south().getBottomCenter());
        h.assertTrue(new CameraSettingsPayload(from, a, 15, -20, 0).apply(owner), "最初の監視カメラを接続");
        var preview = new CameraPreviewPayload(from, a, -90, 90, 0);
        var received = transmit(preview);
        h.assertTrue(preview.equals(received) && received.apply(owner) && first.yaw() == -90 && first.pitch() == 90,
                "適用前からカメラの向きが変わる");
        var clientFirst = new CameraBlockEntity(a, first.getBlockState());
        sync(h, first, clientFirst);
        h.assertTrue(clientFirst.yaw() == -90 && clientFirst.pitch() == 90, "プレビュー中の向きを同期");
        h.assertTrue(reload(h, first) instanceof CameraBlockEntity saved && saved.yaw() == 15 && saved.pitch() == -20,
                "保存される向きは確定済みのまま");
        h.assertTrue(!new CameraPreviewPayload(from, a, 91, 0, 0).apply(owner)
                && !new CameraPreviewPayload(from, a, 0, -91, 0).apply(owner)
                && !new CameraPreviewPayload(from, dome.getBlockPos(), 0, 0, 0).apply(owner)
                && first.yaw() == -90 && first.pitch() == 90, "不正な角度や種類ではプレビューを変えない");
        var switchToB = new CameraPreviewPayload(from, b, 63, -45, 0);
        h.assertTrue(switchToB.apply(owner) && b.equals(control.cameraPos()) && second.yaw() == 63 && second.pitch() == -45,
                "プレビュー中に接続先を切り替える");
        sync(h, first, clientFirst);
        h.assertTrue(first.yaw() == 15 && first.pitch() == -20 && clientFirst.yaw() == 15 && clientFirst.pitch() == -20,
                "元のカメラを確定済みの向きに戻して同期");
        var clientControl = new CameraControllerBlockEntity(from, control.getBlockState());
        sync(h, control, clientControl);
        h.assertTrue(b.equals(clientControl.cameraPos()) && reload(h, control) instanceof CameraControllerBlockEntity saved
                && a.equals(saved.cameraPos()), "仮の接続先は同期だけ行い保存しない");
        var cancel = transmit(new CameraPreviewPayload(from, null, 0, 0, 0));
        cancel.apply(other);
        h.assertTrue(b.equals(control.cameraPos()) && second.yaw() == 63, "別のプレイヤーはプレビューを取り消せない");
        var heartbeat = transmit(switchToB.heartbeat());
        h.assertTrue(heartbeat.apply(owner) && second.yaw() == 63, "操作中の定期通信は向きを維持");
        h.assertTrue(preview.apply(other) && !heartbeat.apply(owner) && !cancel.apply(owner)
                && a.equals(control.cameraPos()) && first.yaw() == -90, "元の操作者の定期通信と取消は次の操作を妨げない");
        h.assertTrue(switchToB.apply(owner) && first.yaw() == 15, "再度スライダーを動かせば操作できる");
        cancel.apply(owner);
        sync(h, control, clientControl);
        h.assertTrue(a.equals(control.cameraPos()) && a.equals(clientControl.cameraPos())
                && second.yaw() == 0 && second.pitch() == 0, "取り消しで接続先とカメラの向きが戻る");
        other.setGameMode(GameType.SPECTATOR);
        h.assertTrue(!switchToB.apply(other), "観戦者はプレビューできない");
        owner.setPos(h.absolutePos(new BlockPos(6, 6, 6)).getCenter());
        h.assertTrue(!switchToB.apply(owner) && a.equals(control.cameraPos()) && second.yaw() == 0, "遠くからの仮操作を拒否");
        owner.setPos(from.east().getBottomCenter());
        h.assertTrue(switchToB.apply(owner) && new CameraSettingsPayload(from, b, 72, -18, 0).apply(owner),
                "プレビュー中に最後の調整を確定");
        h.assertTrue(!heartbeat.apply(owner), "確定後の定期通信はプレビューを再開しない");
        cancel.apply(owner);
        h.assertTrue(b.equals(control.cameraPos()) && second.yaw() == 72 && second.pitch() == -18
                && reload(h, second) instanceof CameraBlockEntity saved && saved.yaw() == 72 && saved.pitch() == -18,
                "確定後は遅れて届いた取り消しで巻き戻らない");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void staleSteeringExpiresAfterLastHeartbeat(GameTestHelper h) {
        BlockPos at = new BlockPos(1, 2, 2);
        h.setBlock(at, SinguloBlocks.CAMERA_CONTROLLER.get());
        CameraControllerBlockEntity control = h.getBlockEntity(at, CameraControllerBlockEntity.class);
        var camera = mounted(h, new BlockPos(3, 3, 4), false);
        ServerPlayer player = TestScope.loggedInPlayer(h, "camera_idle");
        player.setNoGravity(true);
        player.setPos(control.getBlockPos().east().getBottomCenter());
        var draft = new CameraPreviewPayload(control.getBlockPos(), camera.getBlockPos(), -30, 18, 0);
        h.assertTrue(draft.apply(player), "仮接続して旋回");
        h.runAfterDelay(20, () -> h.assertTrue(draft.heartbeat().apply(player), "操作画面の通信を受信"));
        h.runAfterDelay(65, () -> h.assertTrue(camera.yaw() == -30 && camera.pitch() == 18,
                "操作を続けている間は調整中の角度を維持"));
        h.runAfterDelay(82, () -> {
            h.assertTrue(control.cameraPos() == null && camera.yaw() == 0 && camera.pitch() == 0,
                    "通信が途絶えた場合は仮接続と角度を取り消す");
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void livePanoramaChangesProjectionWithoutChangingQuality(GameTestHelper h) {
        BlockPos at = new BlockPos(2, 2, 3);
        h.setBlock(at, SinguloBlocks.SKY_PANEL_CONTROLLER.get());
        CameraControllerBlockEntity control = h.getBlockEntity(at, CameraControllerBlockEntity.class);
        var first = mounted(h, new BlockPos(3, 3, 5), true);
        var second = mounted(h, new BlockPos(5, 3, 5), true);
        BlockPos from = control.getBlockPos(), a = first.getBlockPos(), b = second.getBlockPos();
        ServerPlayer player = TestScope.loggedInPlayer(h, "panorama_aim");
        player.setPos(from.north().getBottomCenter());
        h.assertTrue(new CameraSettingsPayload(from, a, 45, -12, 30, 2).apply(player), "高解像度で投影を開始");
        var preview = transmit(new CameraPreviewPayload(from, b, -180, 90, 180));
        h.assertTrue(preview.apply(player) && b.equals(control.cameraPos()) && control.yaw() == -180
                && control.pitch() == 90 && control.roll() == 180 && control.quality() == 2,
                "適用前に画質を保って投影元と投影角を変更");
        h.assertTrue(second.yaw() == 0 && second.pitch() == 0, "全天球カメラ本体の向きは固定");
        var client = new CameraControllerBlockEntity(from, control.getBlockState());
        sync(h, control, client);
        h.assertTrue(b.equals(client.cameraPos()) && client.yaw() == -180 && client.pitch() == 90
                && client.roll() == 180 && client.quality() == 2, "人工空パネルに映すプレビューの設定を同期");
        h.assertTrue(reload(h, control) instanceof CameraControllerBlockEntity saved && a.equals(saved.cameraPos())
                && saved.yaw() == 45 && saved.pitch() == -12 && saved.roll() == 30 && saved.quality() == 2,
                "プレビュー中も確定済みの投影設定だけを保存");
        h.assertTrue(!new CameraPreviewPayload(from, b, 181, 0, 0).apply(player)
                && !new CameraPreviewPayload(from, b, 0, 0, -181).apply(player), "範囲外の投影角を拒否");
        var cancel = new CameraPreviewPayload(from, null, 0, 0, 0);
        cancel.apply(player);
        sync(h, control, client);
        h.assertTrue(a.equals(client.cameraPos()) && client.yaw() == 45 && client.pitch() == -12
                && client.roll() == 30 && client.quality() == 2, "取り消して元の投影設定に戻す");
        h.assertTrue(preview.apply(player) && new CameraSettingsPayload(from, b, -180, 90, 180, 1).apply(player),
                "プレビューと同じ投影角で画質を変えて確定");
        cancel.apply(player);
        h.assertTrue(control.quality() == 1 && reload(h, control) instanceof CameraControllerBlockEntity saved
                && b.equals(saved.cameraPos()) && saved.yaw() == -180 && saved.pitch() == 90
                && saved.roll() == 180 && saved.quality() == 1, "プレビューを終了し、最後の画質と投影設定を保存");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void cameraControlPersistsAndRejectsInvalidChanges(GameTestHelper h) {
        BlockPos control = new BlockPos(1, 2, 2);
        BlockPos lens = new BlockPos(4, 3, 4);
        h.setBlock(control, SinguloBlocks.CAMERA_CONTROLLER.get());
        h.setBlock(lens.above(), Blocks.STONE);
        h.setBlock(lens, SinguloBlocks.SECURITY_CAMERA.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN));
        CameraControllerBlockEntity controller = h.getBlockEntity(control, CameraControllerBlockEntity.class);
        CameraBlockEntity camera = h.getBlockEntity(lens, CameraBlockEntity.class);
        BlockPos from = h.absolutePos(control);
        BlockPos to = h.absolutePos(lens);
        ServerPlayer player = TestScope.loggedInPlayer(h, "camera_user");
        player.setPos(from.getX() + 1.5, from.getY(), from.getZ() + 0.5);
        h.assertValueEqual(camera.range(), 64, "既定の送信距離は64ブロック");
        h.assertTrue(transmit(new CameraSettingsPayload(from, to, -90, 65, 0)).apply(player), "操作盤から監視カメラを変更");
        h.assertTrue(reload(h, camera) instanceof CameraBlockEntity c && c.facing() == Direction.DOWN
                && c.yaw() == -90 && c.pitch() == 65, "取り付け方向とカメラ角度を保存");
        h.assertTrue(reload(h, controller) instanceof CameraControllerBlockEntity linked && to.equals(linked.cameraPos()),
                "操作盤の接続を保存");
        h.assertTrue(!new CameraSettingsPayload(from, to, -91, 0, 0).apply(player)
                && !new CameraSettingsPayload(from, to, 0, 91, 0).apply(player)
                && !new CameraSettingsPayload(from, to, 0, 0, Integer.MIN_VALUE).apply(player), "不正な角度は拒否");
        h.assertTrue(!new CameraSettingsPayload(from, to, 0, 0, 0, 1).apply(player)
                && controller.quality() == 0, "監視カメラの制御盤では投影画質を指定できない");
        player.setPos(h.absolutePos(new BlockPos(6, 6, 6)).getCenter());
        h.assertTrue(!new CameraSettingsPayload(from, to, 0, 0, 0).apply(player), "手の届かない操作盤からは変更できない");
        player.setPos(from.getX() + 1.5, from.getY(), from.getZ() + 0.5);
        player.setGameMode(GameType.SPECTATOR);
        h.assertTrue(!new CameraSettingsPayload(from, to, 25, 20, 0).apply(player), "観戦者は変更できない");
        h.assertTrue(camera.yaw() == -90 && camera.pitch() == 65 && to.equals(controller.cameraPos()), "拒否時に変更しない");
        player.setGameMode(GameType.SURVIVAL);
        h.setBlock(lens, Blocks.AIR);
        h.assertTrue(!new CameraSettingsPayload(from, to, 0, 0, 0).apply(player), "撤去済みのカメラを指定できない");
        h.assertTrue(transmit(new CameraSettingsPayload(from, null, 0, 0, 0)).apply(player)
                && controller.cameraPos() == null, "カメラの撤去後にも切断できる");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void panoramicProjectionAnglesArePerController(GameTestHelper h) {
        BlockPos first = new BlockPos(2, 2, 3);
        BlockPos second = first.east();
        BlockPos lens = new BlockPos(4, 3, 5);
        h.setBlock(first, SinguloBlocks.SKY_PANEL_CONTROLLER.get());
        h.setBlock(second, SinguloBlocks.SKY_PANEL_CONTROLLER.get());
        h.setBlock(lens.below(), Blocks.STONE);
        h.setBlock(lens, SinguloBlocks.PANORAMIC_CAMERA.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        h.setBlock(first.west(), SinguloBlocks.CAMERA_CONTROLLER.get());
        CameraBlockEntity camera = h.getBlockEntity(lens, CameraBlockEntity.class);
        CameraControllerBlockEntity a = h.getBlockEntity(first, CameraControllerBlockEntity.class);
        CameraControllerBlockEntity b = h.getBlockEntity(second, CameraControllerBlockEntity.class);
        ServerPlayer player = TestScope.loggedInPlayer(h, "panorama_user");
        BlockPos from = h.absolutePos(first);
        BlockPos to = h.absolutePos(lens);
        player.setPos(from.getX() + 0.5, from.getY(), from.getZ() - 1.5);
        h.assertTrue(!new CameraSettingsPayload(from.west(), to, 25, 30, 0).apply(player), "監視カメラの操作盤には接続できない");
        h.assertTrue(transmit(new CameraSettingsPayload(from, to, 180, -90, 150)).apply(player)
                && a.quality() == 0, "画質を指定しなければ標準で接続");
        var ultra = new CameraSettingsPayload(from, to, 180, -90, 150, 2);
        var received = transmit(ultra);
        h.assertTrue(ultra.equals(received) && received.apply(player) && a.quality() == 2,
                "接続先と投影角を変えず画質だけ変更");
        h.assertTrue(!new CameraSettingsPayload(from, to, 0, 0, 0, -1).apply(player)
                && !new CameraSettingsPayload(from, to, 0, 0, 0, 3).apply(player), "範囲外の画質は拒否");
        h.assertTrue(new CameraSettingsPayload(h.absolutePos(second), to, 12, 23, -45, 1).apply(player),
                "同じカメラに別の画質で接続");
        h.assertTrue(camera.panoramic() && camera.yaw() == 0 && camera.pitch() == 0, "全天球カメラの撮影範囲は固定");
        h.assertTrue(reload(h, a) instanceof CameraControllerBlockEntity saved && to.equals(saved.cameraPos())
                && saved.yaw() == 180 && saved.pitch() == -90 && saved.roll() == 150
                && saved.quality() == 2, "1台目の投影角と画質を保存");
        var registries = h.getLevel().registryAccess();
        var client = new CameraControllerBlockEntity(b.getBlockPos(), b.getBlockState());
        client.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, registries, b.getUpdateTag(registries)));
        h.assertTrue(to.equals(client.cameraPos()) && client.yaw() == 12 && client.pitch() == 23 && client.roll() == -45
                && client.quality() == 1, "2台目の投影角と画質を独立して同期");
        h.assertTrue(new CameraSettingsPayload(h.absolutePos(second), null, 12, 23, -45, 1).apply(player), "2台目だけ切断");
        client.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, registries, b.getUpdateTag(registries)));
        h.assertTrue(client.cameraPos() == null && client.roll() == 0 && client.quality() == 0
                && to.equals(a.cameraPos()) && a.quality() == 2, "切断した制御盤の投影角と画質だけ初期化");
        h.succeed();
    }
}
