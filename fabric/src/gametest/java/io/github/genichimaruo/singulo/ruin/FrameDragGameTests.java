package io.github.genichimaruo.singulo.ruin;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class FrameDragGameTests implements FabricGameTest, ModInitializer {
    @Override public void onInitialize() { FrameDragPalette.registerIsolated(); }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
    public void originalFrameDragMovesEntitiesAndOnlyItsBrakeSegmentStops(GameTestHelper h) {
        var level = h.getLevel();
        var start = h.absolutePos(new BlockPos(2, 4, 2));
        var brake = start.south(3).above();
        var different = start.north(2);
        var outside = brake.east(49);
        level.getChunk(outside);
        var floor = FrameDragPalette.FLOOR;
        var active = floor.defaultBlockState().setValue(FrameDragFloorBlock.FACING, Direction.EAST)
                .setValue(FrameDragFloorBlock.SEGMENT, 2);
        var other = active.setValue(FrameDragFloorBlock.SEGMENT, 3);
        for (int i = -1; i < 7; i++) level.setBlockAndUpdate(start.east(i), active);
        level.setBlockAndUpdate(different, other);
        level.setBlockAndUpdate(outside, active);
        var lever = FrameDragPalette.BRAKE.defaultBlockState().setValue(DragBrakeBlock.SEGMENT, 2);
        level.setBlockAndUpdate(brake, lever);
        var adjacentRelay = brake.south(2);
        level.setBlockAndUpdate(adjacentRelay, RuinRelayBlockEntity.RELAY.defaultBlockState());
        var relayBefore = level.getBlockState(adjacentRelay);
        var actual = drop(level, start);
        double before = actual.getX();
        h.startSequence().thenIdle(12).thenExecute(() -> {
            h.assertTrue(actual.getX() > before + 0.3, "Original active floor did not physically move the item east");
            h.assertTrue(Math.abs(actual.getZ() - (start.getZ() + .5)) < .02, "Original tangent must not move the item sideways");
            actual.discard();

            var creative = h.makeMockPlayer(GameType.CREATIVE);
            creative.getAbilities().flying = true;
            floor.stepOn(level, start, active, creative);
            h.assertTrue(creative.getDeltaMovement().equals(Vec3.ZERO), "Creative flight must remain unaffected");
            var player = h.makeMockPlayer(GameType.SURVIVAL);
            player.setPos(brake.getX() + .5, brake.getY(), brake.getZ() + 1.5);
            var hit = new BlockHitResult(Vec3.atCenterOf(brake), Direction.UP, brake, false);
            level.setBlockAndUpdate(brake, Blocks.STONE.defaultBlockState());
            FrameDragPalette.BRAKE.useWithoutItem(lever, level, brake, player, hit);
            h.assertTrue(level.getBlockState(start).equals(active), "Stale brake interaction stopped the floor");
            level.setBlockAndUpdate(brake, lever);
            FrameDragPalette.BRAKE.useWithoutItem(lever, level, brake, player, hit);
            var stopped = active.setValue(FrameDragFloorBlock.ACTIVE, false);
            h.assertTrue(level.getBlockState(start).equals(stopped) && level.getBlockState(start.east(4)).equals(stopped)
                    && level.getBlockState(different).equals(other) && level.getBlockState(outside).equals(active)
                    && level.getBlockState(adjacentRelay).equals(relayBefore), "Brake must stop only its original segment/reach, not the unrelated relay");
            var registry = level.registryAccess().lookupOrThrow(Registries.BLOCK);
            var savedBrake = NbtUtils.writeBlockState(level.getBlockState(brake));
            var savedFloor = NbtUtils.writeBlockState(stopped);
            h.assertTrue(NbtUtils.readBlockState(registry, savedBrake).getValue(DragBrakeBlock.ENGAGED)
                    && NbtUtils.readBlockState(registry, savedFloor).equals(stopped), "Brake/floor block-state serialization lost activation state or phase");
            var freshItem = drop(level, start);
            double x = freshItem.getX();
            h.runAfterDelay(14, () -> {
                h.assertTrue(Math.abs(freshItem.getX() - x) < .03, "A fresh item should not start sliding on the stopped floor");
                h.succeed();
            });
        }).thenIdle(30);
    }

    private static ItemEntity drop(net.minecraft.server.level.ServerLevel level, BlockPos on) {
        var drop = new ItemEntity(level, on.getX() + .5, on.getY() + 1.02, on.getZ() + .5, new ItemStack(Items.APPLE));
        drop.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(drop);
        return drop;
    }
}
