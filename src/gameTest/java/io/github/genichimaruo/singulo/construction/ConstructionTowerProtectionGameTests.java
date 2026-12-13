package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.test.harness.TestBlocks;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Status;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.CoolingTowerControllerBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionTowerProtectionGameTests {
    private static final int ENERGY = 30_000;
    private record Site(ConstructionStationBlockEntity station, CoolingTowerControllerBlockEntity tower,
                        ConstructionPlan plan, UUID owner) {}

    private static Site prepare(GameTestHelper h) {
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = TestBlocks.get(h, STATION);
        var owner = new UUID(0x70AE, be.getBlockPos().asLong());
        be.setOwner(owner);
        be.energy().setEnergy(ENERGY);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        var wood = Blocks.OAK_PLANKS.defaultBlockState();
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(5, 5, 5, Direction.SOUTH,
                Map.of(BlockPos.ZERO, wood, new BlockPos(4, 4, 4), wood)));
        be.inventory().setStackInSlot(0, card);
        var controller = STATION.south(2).above();
        Blueprints.layout(Blueprints.Kind.COOLING_TOWER, h.absolutePos(controller), Direction.SOUTH, 7)
                .forEach((p, state) -> {
                    if (!state.isAir()) h.getLevel().setBlock(p, state, Block.UPDATE_ALL);
                });
        return new Site(be, TestBlocks.get(h, controller), new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card), owner);
    }

    /** 仮設床で形成が解けた状態を保存しても、最後の1部品まで元の塔を参照する。 */
    @GameTest(template = "huge", batch = "construction_parts")
    public static void savedPartsRememberTowerUntilLastTargetChanges(GameTestHelper h) {
        var site = prepare(h);
        var level = h.getLevel();
        var tower = site.tower.getBlockPos();
        var band = tower.south().above(3);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(site.tower.structureSize() == 7, "Tower did not form"))
                .thenExecute(() -> {
                    var selection = new ConstructionClearance();
                    selection.select(level, site.plan, false);
                    h.assertTrue(selection.size() == 77 && tower.equals(Blueprints.controllerOf(level, band)),
                            "Missing approved tower parts");
                    level.setBlock(tower.south().above(), SinguloBlocks.CONSTRUCTION_SCAFFOLD.get().defaultBlockState(), Block.UPDATE_ALL);
                    h.assertTrue(Blueprints.controllerOf(level, band) == null, "Scaffold did not interrupt the tower");
                    var saved = new CompoundTag();
                    selection.save(saved);
                    var legacy = saved.copy();
                    for (var entry : legacy.getListOrEmpty("clearance")) {
                        ((CompoundTag) entry).remove("tower");
                    }
                    selection.load(legacy, level.registryAccess(), site.plan);
                    site.tower.energy().setEnergy(1);
                    h.assertTrue(tower.equals(selection.blockedTower(level)), "Legacy save ignored a protected controller");
                    selection.load(saved, level.registryAccess(), site.plan);
                    for (var p : List.copyOf(selection.positions())) if (!p.equals(band)) selection.remove(p);
                    h.assertTrue(selection.size() == 1 && tower.equals(selection.blockedTower(level))
                            && !selection.towerSafe(level, band), "Forgot the controller on reload");
                    site.tower.energy().setEnergy(0);
                    h.assertTrue(selection.blockedTower(level) == null && selection.towerSafe(level, band),
                            "Restored tower stayed blocked");
                    site.tower.energy().setEnergy(1);
                    level.setBlock(band, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                    h.assertTrue(selection.discardChanged(level, site.plan) && selection.size() == 0
                            && selection.blockedTower(level) == null, "Removed target still blocks the site");
                }).thenSucceed();
    }

    /** 施工前と撤去イベント中の双方で塔に物を入れる。後者では仮設床で既に未形成になっている。 */
    @GameTest(template = "huge", batch = "construction_parts", timeoutTicks = 400)
    public static void changedTowerStopsDeckAndRechecksBreakPermission(GameTestHelper h) {
        var site = prepare(h);
        var be = site.station;
        var level = h.getLevel();
        var tower = site.tower;
        var inside = tower.getBlockPos().south().above();
        var gate = new Object() { BlockPos part; };
        Consumer<BreakBlockEvent> fill = event -> {
            if (event.getLevel() != level || gate.part != null || !be.clearingTargets().contains(event.getPos())) return;
            gate.part = event.getPos().immutable();
            tower.items().setStackInSlot(0, new ItemStack(Blocks.GLASS));
        };
        NeoForge.EVENT_BUS.addListener(fill);
        TestScope.of(h).defer(() -> NeoForge.EVENT_BUS.unregister(fill));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(tower.structureSize() == 7, "Tower did not form"))
                .thenExecute(() -> {
                    guard(h, site.owner);
                    h.assertTrue(be.preview() && be.clearingTargets().size() == 77 && be.start(), "Cannot clear");
                    tower.items().setStackInSlot(0, new ItemStack(Blocks.GLASS));
                })
                .thenWaitUntil(() -> h.assertTrue(be.status() == Status.PROTECTED, "Tower was not protected before paving"))
                .thenExecute(() -> {
                    h.assertTrue(level.isEmptyBlock(inside) && gate.part == null && be.clearingTargets().size() == 77,
                            "Changed tower was disturbed before clearance");
                    tower.items().setStackInSlot(0, ItemStack.EMPTY);
                })
                .thenWaitUntil(() -> h.assertTrue(gate.part != null, "No removal attempt after restoring tower " + be.status()))
                .thenExecute(() -> {
                    h.assertTrue(be.ownsFloor(inside) && Blueprints.controllerOf(level, gate.part) == null,
                            "Expected an unformed tower during removal");
                    h.assertTrue(!level.isEmptyBlock(gate.part) && tower.items().getStackInSlot(0).is(Blocks.GLASS.asItem())
                            && be.clearingTargets().size() == 77 && be.energy().getEnergyStored() == ENERGY,
                            "Changed tower was dismantled or charged during the break event");
                    for (int i = 1; i < be.inventory().getSlots(); i++) {
                        h.assertTrue(be.inventory().getStackInSlot(i).isEmpty(), "A blocked break returned a part");
                    }
                    tower.items().setStackInSlot(0, ItemStack.EMPTY);
                })
                .thenWaitUntil(() -> h.assertTrue(be.clearingTargets().size() == 76, "Tower did not resume"))
                .thenExecute(() -> h.assertTrue(be.energy().getEnergyStored() == ENERGY - ConstructionStationBlockEntity.COST,
                        "Incorrect FE cost after recovery")).thenSucceed();
    }
}
