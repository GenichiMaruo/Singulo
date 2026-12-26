package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import io.github.genichimaruo.singulo.test.harness.PendingNoticeCheck;
import net.minecraft.gametest.framework.GameTestHelper;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RuinBoundaryGameTests {
    @GameTest(template = "empty")
    public static void brakeStopSkipsDamagedNotices(GameTestHelper h) {
        var at = h.absolutePos(new BlockPos(2, 2, 2));
        var notice = new PendingBrakeStops.Stop(net.minecraft.world.level.ChunkPos.containing(at), at, 2);
        PendingNoticeCheck.check(h, notice, PendingBrakeStops::load, "chunk", "brake", "segment");
        h.succeed();
    }

    @GameTest(template = "forge", batch = "brake_legacy_floor")
    public static void engagedBrakeCanRecoverOldUnstoppedFloors(GameTestHelper h) {
        var level = h.getLevel();
        var at = new BlockPos(4, 1, 4);
        var abs = h.absolutePos(at);
        h.setBlock(at, SinguloBlocks.DRAG_BRAKE.get().defaultBlockState().setValue(DragBrakeBlock.ENGAGED, true));
        h.setBlock(at.above(8), SinguloBlocks.FRAME_DRAG_FLOOR.get());
        h.setBlock(at.above(9), SinguloBlocks.FRAME_DRAG_FLOOR.get());
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var hit = new net.minecraft.world.phys.BlockHitResult(abs.getCenter(), net.minecraft.core.Direction.UP, abs, false);
        h.getBlockState(at).useWithoutItem(level, player, hit);
        h.assertTrue(h.getBlockState(at).getValue(DragBrakeBlock.ENGAGED), "制動器が戻った");
        h.assertFalse(h.getBlockState(at.above(8)).getValue(FrameDragFloorBlock.ACTIVE), "旧セーブの取り残された床が止まらない");
        h.assertTrue(h.getBlockState(at.above(9)).getValue(FrameDragFloorBlock.ACTIVE), "上下8ブロックを越えて停止した");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "brake_saved_stop")
    public static void savedBrakeStopsOnlyOnceAndInBounds(GameTestHelper h) {
        var level = h.getLevel();
        var registry = level.registryAccess();
        var floor = new BlockPos(3, 2, 3);
        var abs = h.absolutePos(floor);
        var active = SinguloBlocks.FRAME_DRAG_FLOOR.get().defaultBlockState();
        h.setBlock(floor.below(), SinguloBlocks.DRAG_BRAKE.get().defaultBlockState().setValue(DragBrakeBlock.ENGAGED, true));
        h.setBlock(floor, active);
        h.setBlock(floor.above(), active.setValue(FrameDragFloorBlock.SEGMENT, 2));
        var pending = new PendingBrakeStops();
        var chunk = net.minecraft.world.level.ChunkPos.containing(abs);
        var entry = new PendingBrakeStops.Stop(chunk, abs.below(), 0);
        pending.keep(entry);
        pending.keep(entry);
        pending.keep(new PendingBrakeStops.Stop(chunk, abs.east(96), 2));
        var saved = pending.save(new net.minecraft.nbt.CompoundTag(), registry);
        var data = PendingBrakeStops.load(saved, registry);
        var entries = data.save(new net.minecraft.nbt.CompoundTag(), registry).getListOrEmpty("pending");
        h.assertTrue(entries.size() == 1, "重複や遠すぎるチャンクの記録が残った");
        data.deliverReady(level);
        h.assertFalse(h.getBlockState(floor).getValue(FrameDragFloorBlock.ACTIVE), "保存した停止が届かない");
        h.assertTrue(h.getBlockState(floor.above()).getValue(FrameDragFloorBlock.ACTIVE), "別の区画の床も止まった");
        h.setBlock(floor, active);
        data.deliverReady(level);
        h.assertTrue(h.getBlockState(floor).getValue(FrameDragFloorBlock.ACTIVE), "同じ停止を二重に届けた");
        h.succeed();
    }

    @GameTest(template = "forge", batch = "brake_floor_boundary")
    public static void brakeStopsItsSegmentAfterTheChunkReturns(GameTestHelper h) {
        var level = h.getLevel();
        var start = new BlockPos(3, 2, 3);
        var brake = start.east(15 - (h.absolutePos(start).getX() & 15));
        var floor = brake.east();
        var abs = h.absolutePos(floor);
        h.setBlock(brake, SinguloBlocks.DRAG_BRAKE.get().defaultBlockState().setValue(DragBrakeBlock.ENGAGED, true));
        var active = SinguloBlocks.FRAME_DRAG_FLOOR.get().defaultBlockState();
        h.setBlock(floor, active);
        h.setBlock(floor.above(), active.setValue(FrameDragFloorBlock.SEGMENT, 1));
        var chunk = level.getChunkAt(abs);
        PendingChunks.outside(h, abs, () -> {
            DragBrakeBlock.stop(level, h.absolutePos(brake), 0);
            h.assertTrue(chunk.getBlockState(abs).getValue(FrameDragFloorBlock.ACTIVE), "範囲外の床を書き換えた");
        });
        h.runAfterDelay(2, () -> {
            h.assertFalse(h.getBlockState(floor).getValue(FrameDragFloorBlock.ACTIVE), "戻った区画の床が動き続けている");
            h.assertTrue(h.getBlockState(floor.above()).getValue(FrameDragFloorBlock.ACTIVE), "別区画の床も止まった");
            h.succeed();
        });
    }


    @GameTest(template = "empty")
    public static void pressureGateWaitsForAllCells(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 196_000, p -> h.assertTrue(PressureRoomSeal.setGate(level, p, true) == 0
                && PressureRoomSeal.locked(level, p, PressureRoomSeal.Room.DOME)
                && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null, "準備中の隔壁を開放した"));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void relayWaitsForItsSite(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 198_000, p -> {
            var relay = new RuinRelayBlockEntity(p, SinguloBlocks.RUIN_RELAY.get().defaultBlockState());
            h.assertTrue(relay.drainStep(level) == 0
                    && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null, "排水で遺構を読み込んだ");
        });
        h.succeed();
    }
    @GameTest(template = "empty")
    public static void reconstructionWaitsForItsAnchor(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 206_000, p -> h.assertTrue(RuinReconstruction.plan(level, p) == null
                && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null, "遺構の復元で制御装置を読み込んだ"));
        h.succeed();
    }
}
