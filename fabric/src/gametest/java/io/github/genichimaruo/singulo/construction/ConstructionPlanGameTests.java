package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.fabric.CoolingTower;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;

public final class ConstructionPlanGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void constructionPlanUsesOriginalRotationTowerMaterialsAndPermission(GameTestHelper h) {
        var world = h.getLevel();
        var station = h.absolutePos(new BlockPos(1, 2, 1));
        var card = new ItemStack(Items.PAPER); // Test only; the actual card and its scanner remain gated.
        card.set(ConstructionComponents.KIND, ConstructionDesign.KIND);
        card.set(ConstructionComponents.TRANSFORM, 1);
        var tower = new ConstructionPlan(station, Direction.NORTH, card, 99);
        h.assertTrue(tower.size == 7 && tower.machineBack == Direction.EAST
                && tower.shaft.equals(station.east()) && tower.offset == tower.maxOffset
                && tower.part(tower.controller).getValue(BlockStateProperties.HORIZONTAL_FACING) == Direction.WEST,
                "Machine rotation altered the station shaft/limits or actual controller facing");
        var towerCount = ConstructionMaterialSurvey.estimate(tower, world, false).required();
        h.assertTrue(towerCount.values().stream().mapToInt(Integer::intValue).sum() == 119
                && towerCount.get(CoolingTower.BASE) == 25 && towerCount.get(CoolingTower.CASING) == 51
                && towerCount.get(CoolingTower.CORE) == 5 && towerCount.get(CoolingTower.GRATE) == 9,
                "Original recognized 7-high tower shell material counts changed");

        var slab = Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE);
        var stair = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST);
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
        card.set(ConstructionComponents.KIND, "recorded");
        card.set(ConstructionComponents.HOLO_SIZE, 1);
        card.set(ConstructionComponents.TRANSFORM, 4);
        card.set(ConstructionComponents.RECORD, new RecordedStructure(5, 2, 1, Direction.NORTH, Map.of(
                BlockPos.ZERO, slab, new BlockPos(1, 0, 0), stair,
                new BlockPos(2, 0, 0), door, new BlockPos(2, 1, 0), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER),
                new BlockPos(3, 0, 0), Blocks.WATER.defaultBlockState(), new BlockPos(4, 0, 0), Blocks.WALL_TORCH.defaultBlockState())));
        var recorded = new ConstructionPlan(station, Direction.EAST, card);
        var base = station.east(2);
        h.assertTrue(recorded.controller.equals(base) && recorded.shaft.equals(station.south())
                && recorded.part(base.east()).getValue(StairBlock.FACING) == Direction.EAST
                && recorded.manual(base.east(3)) && recorded.parts(0).getFirst().equals(base.east(4))
                && recorded.parts(1).isEmpty(),
                "Mirrored/rotated part or far-to-near ordering, paired job, or open water exclusion changed");
        var counts = ConstructionMaterialSurvey.estimate(recorded, world, false);
        h.assertTrue(counts.required().equals(Map.of(Blocks.STONE_SLAB, 2, Blocks.OAK_STAIRS, 1, Blocks.OAK_DOOR, 1, Blocks.TORCH, 1)),
                "Material conversion failed to combine doors/torch or count both slabs: " + counts.required());
        world.setBlockAndUpdate(base, slab);
        world.setBlockAndUpdate(base.east(), Blocks.OBSIDIAN.defaultBlockState());
        var repair = ConstructionMaterialSurvey.estimate(recorded, world, true);
        h.assertTrue(repair.installed().get(Blocks.STONE_SLAB) == 2 && !repair.remaining().containsKey(Blocks.OAK_STAIRS),
                "Repair requested an occupied replacement or did not credit both installed slabs");
        var blocked = ConstructionMaterialSurvey.firstUnavailable(recorded, world, p -> !p.equals(base.east(2).above()));
        h.assertTrue(base.east(2).above().equals(blocked) && world.getBlockState(base.east()).is(Blocks.OBSIDIAN),
                "Read-only preflight should refuse the protected door half and preserve the occupied location");
        h.succeed();
    }
}
