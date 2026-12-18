package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.SplitMonitorBlockEntity;
import io.github.genichimaruo.singulo.camera.SplitMonitorPayload;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class SplitMonitorGameTests {
    private static final BlockPos MONITOR = new BlockPos(2, 2, 2);

    private static SplitMonitorPayload transmit(SplitMonitorPayload packet) {
        var buffer = new net.minecraft.network.FriendlyByteBuf(Unpooled.buffer());
        try {
            packet.encode(buffer);
            return SplitMonitorPayload.decode(buffer);
        } finally {
            buffer.release();
        }
    }

    private static CameraBlockEntity placeCamera(GameTestHelper h, int slot) {
        BlockPos p = new BlockPos(1 + slot % 3, 3, 3 + slot / 3);
        h.setBlock(p.below(), Blocks.STONE);
        var block = switch (slot % 3) {
            case 0 -> SinguloBlocks.SECURITY_CAMERA.get();
            case 1 -> SinguloBlocks.PANORAMIC_CAMERA.get();
            default -> SinguloBlocks.MOTION_CAMERA.get();
        };
        h.setBlock(p, block.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        return (CameraBlockEntity) h.getBlockEntity(p);
    }

    @GameTest(template = "empty")
    public static void splitMonitorKeepsHiddenSourcesAndSyncsUnlinks(GameTestHelper h) {
        h.setBlock(MONITOR, SinguloBlocks.SPLIT_MONITOR.get());
        SplitMonitorBlockEntity screen = (SplitMonitorBlockEntity) h.getBlockEntity(MONITOR);
        BlockPos pos = screen.getBlockPos();
        var player = TestScope.loggedInPlayer(h, "split_owner");
        player.moveTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(pos.north()));
        screen.assignOwner(player);
        var sources = new ArrayList<Optional<BlockPos>>();
        for (int i = 0; i < 9; i++) sources.add(Optional.of(placeCamera(h, i).getBlockPos()));
        var nine = new SplitMonitorPayload(pos, 3, sources);
        var packet = transmit(nine);
        h.assertTrue(nine.equals(packet) && packet.apply(player) && screen.grid() == 3, "9画面を設定できない");
        var registries = h.getLevel().registryAccess();
        var client = new SplitMonitorBlockEntity(pos, screen.getBlockState());
        client.handleUpdateTag(screen.getUpdateTag());
        for (int i = 0; i < 9; i++) {
            assertLegacyEqual(h, client.source(i), sources.get(i).orElseThrow(), "同期した枠 " + i);
        }
        var four = new SplitMonitorPayload(pos, 2, Collections.nCopies(4, Optional.empty()));
        h.assertTrue(transmit(four).apply(player), "4分割へ戻せない");
        client.handleUpdateTag(screen.getUpdateTag());
        h.assertTrue(client.grid() == 2 && client.source(0) == null, "接続解除がクライアントに反映されない");
        var saved = BlockEntity.loadStatic(pos, screen.getBlockState(), screen.saveWithFullMetadata());
        h.assertTrue(saved instanceof SplitMonitorBlockEntity loaded && loaded.grid() == 2 && loaded.source(0) == null
                && sources.get(8).orElseThrow().equals(loaded.source(8)) && loaded.owns(player), "非表示の枠と所有者の保存");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void splitMonitorRejectsUnauthorizedAndMalformedChangesAtomically(GameTestHelper h) {
        h.setBlock(MONITOR, SinguloBlocks.SPLIT_MONITOR.get());
        SplitMonitorBlockEntity screen = (SplitMonitorBlockEntity) h.getBlockEntity(MONITOR);
        BlockPos pos = screen.getBlockPos();
        var owner = TestScope.loggedInPlayer(h, "split_admin");
        var other = TestScope.loggedInPlayer(h, "split_other");
        owner.moveTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(pos.north()));
        other.moveTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(pos.east()));
        screen.assignOwner(owner);
        var camera = placeCamera(h, 0);
        var restricted = placeCamera(h, 1);
        restricted.assignOwner(other);
        var clear = Optional.<BlockPos>empty();
        var first = Optional.of(camera.getBlockPos());
        var valid = new SplitMonitorPayload(pos, 2, List.of(first, clear, clear, clear));
        h.assertFalse(valid.apply(other), "所有者以外が接続できた");
        h.assertFalse(new SplitMonitorPayload(pos, 1, List.of(first)).apply(owner), "未対応の分割数を受理した");
        h.assertFalse(new SplitMonitorPayload(pos, 3, valid.sources()).apply(owner), "枠数が足りない");
        var invalid = new SplitMonitorPayload(pos, 2, List.of(first, clear, clear, Optional.of(restricted.getBlockPos())));
        h.assertTrue(restricted.canView(owner) && !restricted.canOperate(owner), "閲覧のみのカメラを用意できない");
        h.assertTrue(!invalid.apply(owner) && screen.source(0) == null, "権限のないカメラが混じっても一部の枠が変更された");
        h.assertTrue(valid.apply(owner), "許可されているカメラも拒否された");
        h.setBlock(new BlockPos(1, 3, 3), Blocks.AIR);
        h.assertTrue(new SplitMonitorPayload(pos, 2, Collections.nCopies(4, clear)).apply(owner)
                && screen.source(0) == null, "撤去済みカメラを接続解除できない");
        h.succeed();
    }
    private static void assertLegacyEqual(net.minecraft.gametest.framework.GameTestHelper helper, Object actual, Object expected, String detail) {
        helper.assertTrue(java.util.Objects.equals(actual, expected), detail + ": expected " + expected + ", got " + actual);
    }
}
