package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.ruin.lab.BulkheadBlock;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class PressureRelayGameTests implements FabricGameTest {

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 150)
    public void sunkenRelayChargesAndDrainsBeforeOnlyItsWiredGateOpens(GameTestHelper h) {
        var level = h.getLevel();
        var first = h.absolutePos(new BlockPos(2, 4, 2));
        var second = first.east(6);
        var guarded = first.west(4);
        var door = first.south(6);
        var unrelated = door.south(2);
        var block = RuinRelayBlockEntity.RELAY;
        var panel = RuinRelayBlockEntity.BULKHEAD;
        for (var name : new String[]{"ruin_relay", "bulkhead"}) {
            var id = io.github.genichimaruo.singulo.fabric.SinguloFabric.id(name);
            var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id);
            h.assertTrue(item instanceof net.minecraft.world.item.BlockItem blockItem
                    && blockItem.getBlock() == net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(id),
                    "Missing production block/item pair: " + id);
        }
        var normal = block.defaultBlockState().setValue(RuinRelayBlock.FORWARD, Direction.SOUTH);
        var flipped = normal.setValue(RuinRelayBlock.MIRRORED, true).setValue(RuinRelayBlock.WATERLOGGED, true);
        var wired = panel.defaultBlockState().setValue(BulkheadBlock.WIRED, true);
        level.setBlockAndUpdate(first, normal);
        level.setBlockAndUpdate(second, flipped);
        level.setBlockAndUpdate(guarded, normal);
        for (int x=-1; x<=1; x++) for (int y=0; y<4; y++) level.setBlockAndUpdate(door.east(x).above(y), wired);
        level.setBlockAndUpdate(unrelated, wired);
        for (Direction side : Direction.Plane.HORIZONTAL) level.setBlockAndUpdate(second.above().relative(side), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(second.above(), Blocks.WATER.defaultBlockState());
        var charge = (RuinRelayBlockEntity) level.getBlockEntity(first);
        var drain = (RuinRelayBlockEntity) level.getBlockEntity(second);
        var pendingGuard = (RuinRelayBlockEntity) level.getBlockEntity(guarded);
        var one = authored("extract", 0, 6, 0, 6);
        var two = authored("drain", 6, 6, 6, 0); // mirrored x is west
        charge.loadWithComponents(one, level.registryAccess());
        drain.loadWithComponents(two, level.registryAccess());
        var guardedData = authored("guarded", 0, 6, 0, 6);
        guardedData.putString("guardian", "hull_repairer");
        pendingGuard.loadWithComponents(guardedData, level.registryAccess());
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        block.useWithoutItem(normal, level, guarded, player, new BlockHitResult(Vec3.atCenterOf(guarded), Direction.UP, guarded, false));
        h.assertTrue(!pendingGuard.active(), "Unported original guardian must never be bypassed");
        addBlocks(h, first, 64);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(charge.charge() == 256, "First stack was not worth exactly 256 charge")).thenExecute(() -> {
            var saved = charge.saveWithoutMetadata(level.registryAccess());
            charge.loadWithComponents(saved, level.registryAccess());
            h.assertTrue(!charge.active() && charge.charge() == 256 && !level.getBlockState(door).getValue(BulkheadBlock.OPEN),
                    "Restoring only half the charge must remain locked");
            addBlocks(h, first, 64);
        }).thenWaitUntil(() -> h.assertTrue(charge.active(), "Paid 512 original extract charge did not activate"))
          .thenExecute(() -> {
            h.assertTrue(charge.count(level)[0] == 1 && charge.count(level)[1] == 2
                    && level.getBlockState(door).getCollisionShape(level, door).isEmpty() == false,
                    "Only the first original station is active; gate must still collide");
            block.useWithoutItem(flipped, level, second, player, new BlockHitResult(Vec3.atCenterOf(second), Direction.UP, second, false));
            h.assertTrue(drain.active() && drain.draining() && level.getBlockState(second.above()).isAir(),
                    "Drain didn't remove the highest connected water layer first");
            h.assertTrue(level.getBlockState(unrelated).is(panel) && !level.getBlockState(unrelated).getValue(BulkheadBlock.OPEN),
                    "Unrelated wired gate was modified");
            for (int x=-1; x<=1; x++) for (int y=0; y<4; y++) {
                var p = door.east(x).above(y);
                var state = level.getBlockState(p);
                h.assertTrue(state.getValue(BulkheadBlock.OPEN) && state.getCollisionShape(level, p).isEmpty(),
                        "Expected all original 3×4 gate cells to open");
            }
            var saved = drain.saveWithoutMetadata(level.registryAccess());
            drain.loadWithComponents(saved, level.registryAccess());
        }).thenWaitUntil(() -> h.assertTrue(!drain.draining()
                && !level.getBlockState(second).getValue(RuinRelayBlock.WATERLOGGED) && level.getBlockState(second).is(block),
                "Reloaded drain did not finish in place")).thenSucceed();
    }

    private static void addBlocks(GameTestHelper h, BlockPos pos, int amount) {
        var center = Vec3.atCenterOf(pos).add(0, 3, 0);
        var item = new ItemEntity(h.getLevel(), center.x, center.y, center.z, new ItemStack(Items.COBBLESTONE, amount));
        item.setNoGravity(true);
        h.getLevel().addFreshEntity(item);
    }

    private static CompoundTag authored(String mode, int xDoor, int zDoor, int first, int second) {
        CompoundTag tag = new CompoundTag();
        tag.putString("mode", mode);
        tag.put("door", at(xDoor, 0, zDoor));
        ListTag stations = new ListTag();
        stations.add(at(first, 0, 0));
        stations.add(at(second, 0, 0));
        tag.put("stations", stations);
        return tag;
    }

    private static ListTag at(int x, int y, int z) {
        ListTag v = new ListTag();
        v.add(IntTag.valueOf(x)); v.add(IntTag.valueOf(y)); v.add(IntTag.valueOf(z));
        return v;
    }
}
