package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.CoolingTowerControllerBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionTowerClearanceGameTests {
    /** 東の展示と同じく、西側の待機台から軒下へ入る。掘削に切り替えて屋根を開けてはいけない。 */
    @GameTest(template = "huge", batch = "construction_excavation", timeoutTicks = 1200)
    public static void crewClearsFiveLayersUnderIntactTowerRoof(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var level = h.getLevel();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.LIGHT_GRAY_CONCRETE);
        var station = new BlockPos(7, 1, 5);
        h.setBlock(station, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, station);
        var owner = new UUID(0x7C1E, be.getBlockPos().asLong());
        be.setOwner(owner);
        int energy = 30_000;
        be.energy().setEnergy(energy);

        // 東屋と同じ5×5×5の範囲。木材は補給せず、撤去と建設の消費を切り分ける。
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        var wood = Blocks.OAK_PLANKS.defaultBlockState();
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(5, 5, 5, Direction.NORTH,
                Map.of(BlockPos.ZERO, wood, new BlockPos(4, 4, 4), wood)));
        be.inventory().setStackInSlot(0, card);
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        var controller = be.getBlockPos().south(2).above();
        var tower = Blueprints.layout(Blueprints.Kind.COOLING_TOWER, controller, Direction.SOUTH, 7);
        var expected = new HashMap<Item, Integer>();
        tower.forEach((pos, state) -> {
            if (state.isAir()) return;
            level.setBlock(pos, state, Block.UPDATE_ALL);
            if (pos.getY() <= plan.high.getY()) expected.merge(state.getBlock().asItem(), 1, Integer::sum);
        });
        var workers = new ArrayList<RuinAndroid>();
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(level.getBlockEntity(controller) instanceof CoolingTowerControllerBlockEntity machine
                        && machine.structureSize() == 7, "Tower did not form"))
                .thenExecute(() -> {
                    for (int z = -3; z <= 3; z += 3) {
                        var home = station.west(5).south(z);
                        var worker = guard(h, owner, home);
                        io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(worker, Vec3.atBottomCenterOf(h.absolutePos(home.above())), 0, 0);
                        workers.add(worker);
                    }
                    h.assertTrue(be.preview() && be.clearingTargets().size() == 77 && be.start(),
                            "Normal clearance did not select the five overlapping layers");
                })
                .thenWaitUntil(() -> h.assertTrue(!be.demolishing(), "Tower clearance stalled " + be.status()
                        + " left=" + be.clearingTargets().size() + " feet=" + be.clearanceFeet() + " "
                        + workers.stream().map(a -> a.position() + " " + be.instruction(a)).toList()))
                .thenExecute(() -> {
                    int kept = 0;
                    for (var entry : tower.entrySet()) {
                        var p = entry.getKey();
                        if (p.getY() <= plan.high.getY()) h.assertTrue(level.isEmptyBlock(p), "Debris at " + p);
                        else if (!entry.getValue().isAir()) {
                            h.assertTrue(level.getBlockState(p) == entry.getValue(), "Damaged roof at " + p);
                            kept++;
                        }
                    }
                    var recovered = new HashMap<Item, Integer>();
                    for (int i = 1; i < be.inventory().getSlots(); i++) {
                        var stack = be.inventory().getStackInSlot(i);
                        if (!stack.isEmpty()) recovered.merge(stack.getItem(), stack.getCount(), Integer::sum);
                    }
                    h.assertTrue(kept == 42 && recovered.equals(expected)
                            && recovered.values().stream().mapToInt(Integer::intValue).sum() == 77,
                            "Incorrect tower recovery " + recovered + ", kept=" + kept);
                    h.assertTrue(be.energy().getEnergyStored() == energy - 77 * ConstructionStationBlockEntity.COST,
                            "Incorrect FE charge for five layers");
                    h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Dropped parts");
                    for (var p : BlockPos.betweenClosed(plan.low.below(), plan.high)) {
                        h.assertTrue(!be.ownsFloor(p) && !level.getBlockState(p).is(SinguloBlocks.CONSTRUCTION_SCAFFOLD.get()),
                                "Scaffold left at " + p);
                    }
                }).thenSucceed();
    }
}
