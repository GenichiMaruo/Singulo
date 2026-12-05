package io.github.genichimaruo.singulo.machine;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.item.NeutrinoScannerItem;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloTags;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.Tags;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ObservatoryScanGameTests {
    private record Marks(List<BlockPos> ores, List<BlockPos> ruins) {}

    private static Marks compareLayer(GameTestHelper helper, BlockPos layerCenter, int dy, int tier, int previousPerList) {
        BlockPos center = layerCenter.below(dy);
        List<BlockPos> previous = Collections.nCopies(previousPerList, center);
        Marks actual = new Marks(new ArrayList<>(previous), new ArrayList<>(previous));
        Marks expected = new Marks(new ArrayList<>(previous), new ArrayList<>(previous));
        ServerLevel level = helper.getLevel();
        NeutrinoObservatoryBlockEntity.collectLayer(level, center, dy, tier, actual.ores, actual.ruins);

        int radius = NeutrinoObservatoryBlockEntity.RADIUS;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dy * dy + dz * dz > radius * radius
                        || expected.ores.size() + expected.ruins.size() >= NeutrinoObservatoryBlockEntity.MAX_MARKS) continue;
                BlockPos p = layerCenter.offset(dx, 0, dz);
                if (!level.isLoaded(p)) continue;
                var state = level.getBlockState(p);
                if (state.is(Tags.Blocks.ORES)) {
                    if (NeutrinoScannerItem.oreTier(state) <= tier) expected.ores.add(p);
                } else if (state.is(SinguloTags.RUIN_BLOCKS)) {
                    expected.ruins.add(p);
                }
            }
        }
        helper.assertTrue(actual.equals(expected), "Layer differs from coordinate-order scan at " + layerCenter
                + ", dy=" + dy + ", tier=" + tier + ", previous marks=" + 2 * previousPerList);
        return actual;
    }

    @GameTest(template = "forge")
    public static void observatoryScanPreservesLayerOrderTierAndCap(GameTestHelper helper) {
        // The two slices straddle a section boundary. At |dy|=47 each fits in a 19x19 square
        // inside the 48x18x20 template, independent of the chunk alignment.
        BlockPos floor = helper.absolutePos(new BlockPos(24, 0, 9));
        int boundaryY = (floor.getY() + 16) & ~15;
        BlockPos upper = new BlockPos(floor.getX(), boundaryY, floor.getZ());
        BlockPos lower = upper.below();
        ServerLevel level = helper.getLevel();
        int dy = boundaryY + 48 < level.getMaxBuildHeight() ? -47 : 47;
        BlockPos iron = upper.west(9), diamond = upper.offset(9, 0, 3), debris = upper.north(9);
        BlockPos ruin = upper.south(9), outside = upper.offset(9, 0, 4);
        level.setBlock(iron, Blocks.IRON_ORE.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(diamond, Blocks.DIAMOND_ORE.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(debris, Blocks.ANCIENT_DEBRIS.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(ruin, SinguloBlocks.RUIN_PANEL.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(outside, Blocks.COAL_ORE.defaultBlockState(), Block.UPDATE_CLIENTS);
        for (int tier = 1; tier <= 3; tier++) {
            Marks marks = compareLayer(helper, upper, dy, tier, 0);
            helper.assertTrue(marks.ores.contains(iron) && marks.ores.contains(diamond) == (tier >= 2)
                    && marks.ores.contains(debris) == (tier >= 3) && marks.ruins.contains(ruin)
                    && !marks.ores.contains(outside), "Incorrect tier or sphere boundary at tier " + tier);
        }
        Marks pole = compareLayer(helper, iron, dy < 0 ? -48 : 48, 3, 0);
        helper.assertTrue(pole.ores.equals(List.of(iron)) && pole.ruins.isEmpty(), "Sphere pole was excluded");

        // Reading whole chunks in turn would visit the third marker before the second.
        int x = (lower.getX() & 15) == 15 ? lower.getX() - 1 : lower.getX();
        int seamZ = (lower.getZ() + 8) & ~15;
        BlockPos first = new BlockPos(x, lower.getY(), seamZ - 1);
        BlockPos second = first.south(), third = first.east();
        level.setBlock(first, SinguloBlocks.RUIN_PANEL.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(second, Blocks.IRON_ORE.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(third, Blocks.IRON_ORE.defaultBlockState(), Block.UPDATE_CLIENTS);
        Marks capped = compareLayer(helper, lower, dy, 3, 749);
        helper.assertTrue(capped.ores.size() == 750 && capped.ruins.size() == 750
                && capped.ruins.get(capped.ruins.size() - 1).equals(first) && capped.ores.get(capped.ores.size() - 1).equals(second),
                "Last two marks did not follow the shared cap in x-then-z order");

        for (int y : new int[]{level.getMinBuildHeight() - 1, level.getMaxBuildHeight()}) {
            Marks beyond = compareLayer(helper, new BlockPos(upper.getX(), y, upper.getZ()), dy, 3, 0);
            helper.assertTrue(beyond.ores.isEmpty() && beyond.ruins.isEmpty(), "Marks outside the build height");
        }
        helper.succeed();
    }
}
