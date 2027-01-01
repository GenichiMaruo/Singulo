package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.platform.event.Automation;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.Map;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** Inspect placement claims through the real Fabric callbacks, including cancellation during a check. */
public final class ConstructionPlacementGameTests implements FabricGameTest {
    private static Player claimant;
    private static BlockPos denied;
    private static UseBlockCallback returnClaim;

    static {
        UseBlockCallback.EVENT.register((player, level, hand, hit) ->
                player == claimant && hit.getBlockPos().equals(denied) ? InteractionResult.FAIL : InteractionResult.PASS);
        UseBlockCallback.EVENT.register((player, level, hand, hit) ->
                returnClaim == null ? InteractionResult.PASS : returnClaim.interact(player, level, hand, hit));
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void doubleBlockIsAuthorizedBeforeEitherHalfAppears(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var actor = h.makeMockPlayer(GameType.SURVIVAL);
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        var lower = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
        var upper = lower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER);
        var layout = Map.of(pos, lower, pos.above(), upper);
        claimant = actor;
        denied = pos.above();
        try {
            h.assertTrue(!RecordedPlacement.placePair(level, layout, pos, actor), "Bypassed protection on the upper half");
            h.assertTrue(level.isEmptyBlock(pos) && level.isEmptyBlock(pos.above()), "Denied placement left a half");
        } finally {
            claimant = null;
            denied = null;
        }
        h.assertTrue(RecordedPlacement.placePair(level, layout, pos, actor), "Authorized door failed");
        h.assertTrue(level.getBlockState(pos) == lower && level.getBlockState(pos.above()) == upper, "Door state changed");
        h.assertTrue(!RecordedPlacement.placePair(level, layout, pos, actor), "Placed the same door twice");
        h.succeed();
    }

    private enum Store { ALLOWED, DENIED, REPLACED }

    @GameTest(template = EMPTY_STRUCTURE)
    public void cancelledPlacementChecksOnlyTheReturnStoreAndStopsRecursion(GameTestHelper h) {
        var level = h.getLevel();
        var actor = h.makeMockPlayer(GameType.SURVIVAL);
        var station = h.absolutePos(new BlockPos(2, 2, 2));
        var origin = station.east();
        var target = station.south();
        level.setBlockAndUpdate(station, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState());
        var storage = new ConstructionStorage(level, station, actor.getUUID());
        for (var mode : Store.values()) {
            level.setBlockAndUpdate(origin, Blocks.BARREL.defaultBlockState());
            var source = (BarrelBlockEntity) level.getBlockEntity(origin);
            source.setItem(0, new ItemStack(Blocks.STONE));
            var cargo = storage.take(Blocks.STONE, 1);
            h.assertTrue(cargo != null && source.isEmpty(), "Failed to withdraw the test part");
            int[] checks = {0};
            returnClaim = (player, world, hand, hit) -> {
                if (world != level) return InteractionResult.PASS;
                if (player == actor && hit.getBlockPos().equals(target)) {
                    h.assertTrue(storage.deposit(cargo.stack(), false, () -> true).getCount() == 1,
                            "Ordinary deposit reentered a placement claim");
                    var rest = storage.giveBack(cargo);
                    h.assertTrue(rest.getCount() == (mode == Store.ALLOWED ? 0 : 1) && Automation.checking(),
                            "Incorrect return or lost the outer permission check: " + mode);
                    return InteractionResult.FAIL;
                }
                if (!hit.getBlockPos().equals(origin)) return InteractionResult.PASS;
                h.assertTrue(++checks[0] == 1 && player.getUUID().equals(actor.getUUID()),
                        "Repeated the store callback or used a different owner");
                h.assertTrue(storage.giveBack(cargo).getCount() == 1, "Recursive return inserted a second copy");
                if (mode == Store.REPLACED) {
                    level.setBlockAndUpdate(origin, Blocks.STONE.defaultBlockState());
                    level.setBlockAndUpdate(origin, Blocks.BARREL.defaultBlockState());
                }
                return mode == Store.DENIED ? InteractionResult.FAIL : InteractionResult.PASS;
            };
            try {
                h.assertTrue(!Automation.mayPlace(level, actor, target), "Placement rejection was ignored");
            } finally {
                returnClaim = null;
            }
            var current = (BarrelBlockEntity) level.getBlockEntity(origin);
            h.assertTrue(checks[0] == 1 && !Automation.checking() && (mode != Store.REPLACED || current != source)
                    && source.countItem(Blocks.STONE.asItem()) == (mode == Store.ALLOWED ? 1 : 0)
                    && (current == source || current.isEmpty()), "Return wrote to an unauthorized store: " + mode);
        }
        h.succeed();
    }
}
