package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.test.harness.TestBlocks;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.DropperBlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionApprovalGameTests {
    /** 拒否された松明では発射を予約させず、許可後は通常の設置と同じく1回だけ動かす。 */
    @GameTest(template = "huge", batch = "construction_approval", timeoutTicks = 400)
    public static void rejectedTorchCannotPulseAdjacentDropper(GameTestHelper h) {
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = TestBlocks.get(h, STATION);
        var id = new UUID(0xD20E, be.getBlockPos().asLong());
        be.setOwner(id);
        var worker = guard(h, id);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(1, 1, 1, Direction.SOUTH,
                Map.of(BlockPos.ZERO, Blocks.REDSTONE_TORCH.defaultBlockState())));
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Items.REDSTONE_TORCH));
        be.energy().setEnergy(10_000);
        var level = h.getLevel();
        var pos = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card).controller;
        level.setBlockAndUpdate(pos.south(), Blocks.DROPPER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
        level.setBlockAndUpdate(pos.south().east(), Blocks.BARREL.defaultBlockState());
        var dropper = (DropperBlockEntity) level.getBlockEntity(pos.south());
        var barrel = (BarrelBlockEntity) level.getBlockEntity(pos.south().east());
        dropper.setItem(0, new ItemStack(Blocks.STONE, 8));
        var gate = new Object() { int denied; boolean open; };
        Consumer<BlockEvent.EntityPlaceEvent> deny = event -> {
            if (!gate.open && event.getLevel() == level && event.getPos().equals(pos)) {
                gate.denied++;
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(deny);
        TestScope.of(h).defer(() -> NeoForge.EVENT_BUS.unregister(deny));
        h.assertTrue(be.start(), "Cannot start torch placement");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(gate.denied >= 2, "No repeated placement attempt"))
                .thenIdle(6).thenExecute(() -> {
                    h.assertTrue(level.isEmptyBlock(pos) && dropper.getItem(0).getCount() == 8 && barrel.isEmpty(),
                            "A denied placement emitted a redstone pulse");
                    h.assertTrue(be.energy().getEnergyStored() == 10_000 && !level.captureBlockSnapshots
                            && !level.restoringBlockSnapshots && level.capturedBlockSnapshots.isEmpty(),
                            "A denied placement consumed power or left snapshot capture active");
                    gate.open = true;
                }).thenWaitUntil(() -> h.assertTrue(!be.active() && level.getBlockState(pos).is(Blocks.REDSTONE_TORCH),
                        "Approved torch was not built"))
                .thenIdle(6).thenExecute(() -> h.assertTrue(dropper.getItem(0).getCount() == 7 && barrel.getItem(0).getCount() == 1
                        && be.energy().getEnergyStored() == 10_000 - ConstructionSettings.placeFe()
                        && worker.constructionCargo().isEmpty() && be.inventory().getStackInSlot(1).isEmpty(),
                        "Approved placement did not trigger and spend exactly once")).thenSucceed();
    }
}
