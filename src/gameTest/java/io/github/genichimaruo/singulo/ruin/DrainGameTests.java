package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class DrainGameTests {
    @GameTest(template = "empty", batch = "antechamber_drain_update")
    public static void drainSkipsAChestInstalledByAnEarlierWaterUpdate(GameTestHelper h) {
        var level = h.getLevel();
        var at = new BlockPos(3, 2, 3);
        var first = h.absolutePos(at.north());
        var later = h.absolutePos(at.east());
        var wet = Blocks.CHEST.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);
        h.setBlock(at, SinguloBlocks.RUIN_RELAY.get());
        TestScope.of(h).defer(() -> h.setBlock(at, Blocks.AIR));
        h.setBlock(at.north(), wet);
        h.setBlock(at.east(), Blocks.WATER);
        // 北の水が抜けたとき、同じ段の東を収納に交換する。
        boolean[] swapped = {false};
        level.setBlockEntity(new ChestBlockEntity(first, wet) {
            @Override public void setBlockState(BlockState state) {
                super.setBlockState(state);
                if (!swapped[0] && state.is(Blocks.CHEST) && !state.getValue(BlockStateProperties.WATERLOGGED)) {
                    swapped[0] = true;
                    var server = h.getLevel();
                    server.setBlockAndUpdate(later, Blocks.CHEST.defaultBlockState());
                    ((ChestBlockEntity) server.getBlockEntity(later)).setItem(0, new ItemStack(Items.DIAMOND, 7));
                }
            }
        });
        int removed = ((RuinRelayBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, at)).drainStep(level);
        h.assertTrue(swapped[0], "排水に伴う交換が発生しなかった");
        h.assertTrue(level.getBlockEntity(later) instanceof ChestBlockEntity chest && chest.getItem(0).is(Items.DIAMOND)
                && chest.getItem(0).getCount() == 7 && removed == 1, "排水で交換後のチェストを壊したか、余計な水を数えた");
        h.succeed();
    }
}
