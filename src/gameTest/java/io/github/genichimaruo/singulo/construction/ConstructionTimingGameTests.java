package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Action;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Status;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** サーバー設定を変更するため各ケースを独立したバッチで動かす。 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionTimingGameTests {
    private static final int FULL = 1_000_000;

    @GameTest(template = "huge", batch = "construction_free_clearance", timeoutTicks = 500)
    public static void slowFreeClearanceThenSingleTickPlacement(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        build(h, true);
    }

    @GameTest(template = "huge", batch = "construction_free_placement", timeoutTicks = 500)
    public static void singleTickClearanceThenSlowFreePlacement(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        build(h, false);
    }

    private static void build(GameTestHelper h, boolean freeRemoval) {
        int removeFe = ServerConfig.CONSTRUCTION_REMOVE_FE.get();
        int placeFe = ServerConfig.CONSTRUCTION_PLACE_FE.get();
        int removeTicks = ServerConfig.CONSTRUCTION_REMOVE_TICKS.get();
        int placeTicks = ServerConfig.CONSTRUCTION_PLACE_TICKS.get();
        var scope = TestScope.of(h);
        scope.defer(() -> ServerConfig.CONSTRUCTION_REMOVE_FE.set(removeFe));
        scope.defer(() -> ServerConfig.CONSTRUCTION_PLACE_FE.set(placeFe));
        scope.defer(() -> ServerConfig.CONSTRUCTION_REMOVE_TICKS.set(removeTicks));
        scope.defer(() -> ServerConfig.CONSTRUCTION_PLACE_TICKS.set(placeTicks));
        ServerConfig.CONSTRUCTION_REMOVE_FE.set(freeRemoval ? 0 : FULL);
        ServerConfig.CONSTRUCTION_PLACE_FE.set(freeRemoval ? FULL : 0);
        ServerConfig.CONSTRUCTION_REMOVE_TICKS.set(freeRemoval ? 200 : 1);
        ServerConfig.CONSTRUCTION_PLACE_TICKS.set(freeRemoval ? 1 : 200);

        var level = h.getLevel();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xC0577, h.absolutePos(STATION).asLong());
        var worker = guard(h, owner);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        h.setBlock(STATION.east(), Blocks.CHEST);
        ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION.east());
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(1, 1, 1, Direction.SOUTH,
                Map.of(BlockPos.ZERO, Blocks.GLASS.defaultBlockState())));
        var target = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card).controller;
        level.setBlockAndUpdate(target, Blocks.DIRT.defaultBlockState());
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.GLASS));
        h.assertTrue(be.energy().getEnergyStored() == 0 && be.start() && be.clearingTargets().contains(target),
                "Could not start a single-cell clearance at zero FE");

        int[] activeTicks = new int[2];
        h.onEachTick(() -> {
            var step = be.instruction(worker);
            if (step == null) return;
            if (step.action() == Action.CLEAR && worker.state() == RuinAndroid.STATE_MINING) activeTicks[0]++;
            if (step.action() == Action.PLACE && worker.state() == RuinAndroid.STATE_CRAFTING) activeTicks[1]++;
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.status() == Status.POWER,
                "Expected a power wait, got " + be.status() + " " + be.instruction(worker))).thenExecute(() -> {
            boolean cleared = !level.getBlockState(target).is(Blocks.DIRT);
            h.assertTrue(be.energy().getEnergyStored() == 0 && cleared == freeRemoval
                    && chest.countItem(Items.DIRT) == (freeRemoval ? 1 : 0), "Waited for power in the wrong phase");
            for (int needed = FULL - 1; needed > 0;) {
                int received = be.energy().receiveEnergy(needed, false);
                h.assertTrue(received > 0, "Could not charge the station to one FE short");
                needed -= received;
            }
        }).thenIdle(10).thenExecute(() -> {
            h.assertTrue(be.status() == Status.POWER && be.energy().getEnergyStored() == FULL - 1
                    && be.inventory().getStackInSlot(1).is(Items.GLASS) && worker.carryEmpty(),
                    "Started the paid operation one FE short");
            h.assertTrue(be.energy().receiveEnergy(1, false) == 1, "Could not supply the final FE");
        }).thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED,
                "Build stalled in " + be.status() + " " + be.instruction(worker))).thenExecute(() -> {
            // 最後の tick はその場で作業が完了するため、次の tick まで動作が残るのは設定値 - 1 回。
            h.assertTrue(activeTicks[0] == (freeRemoval ? 199 : 0) && activeTicks[1] == (freeRemoval ? 0 : 199),
                    "Unexpected active ticks for removal and placement: " + activeTicks[0] + ", " + activeTicks[1]);
            h.assertTrue(be.energy().getEnergyStored() == 0 && level.getBlockState(target).is(Blocks.GLASS)
                    && be.inventory().getStackInSlot(1).isEmpty() && chest.countItem(Items.DIRT) == 1,
                    "Incorrect energy bill, materials or recovered blocks");
            h.assertTrue(worker.constructionStation() == null && worker.carryEmpty()
                    && level.getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Worker or drops left behind");
        }).thenSucceed();
    }
}
