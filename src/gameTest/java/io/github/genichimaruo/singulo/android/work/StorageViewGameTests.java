package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import io.github.genichimaruo.singulo.compat.Capabilities;
import io.github.genichimaruo.singulo.compat.RegisterCapabilitiesEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class StorageViewGameTests {
    static {
        registerTestStorage(new RegisterCapabilitiesEvent());
    }

    private static void registerTestStorage(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, BlockEntityType.ENDER_CHEST,
                (block, face) -> block instanceof Storage storage ? storage.ordinary : null);
    }

    /** 通常の窓口は同じまま、作業者に開いている枠だけが変わる。 */
    private static final class Storage extends EnderChestBlockEntity implements AndroidStorageView {
        private final ItemStackHandler ordinary = new ItemStackHandler(1);
        private ItemStackHandler visible = new ItemStackHandler(1);
        private int lookups;

        Storage(BlockPos at) {
            super(at, Blocks.ENDER_CHEST.defaultBlockState());
        }

        @Override
        public IItemHandler androidItems(Direction side) {
            lookups++;
            return visible;
        }
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void invalidationRefreshesTheWorkersOwnStorageView(GameTestHelper h) {
        var at = new BlockPos(2, 2, 2);
        var pos = h.absolutePos(at);
        var level = h.getLevel();
        h.setBlock(at, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        h.setBlock(at.east(), Blocks.ENDER_CHEST);
        WorkConsoleBlockEntity console = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, at);
        var neighbor = new Storage(pos.east());
        neighbor.visible.setStackInSlot(0, new ItemStack(Items.IRON_INGOT));
        level.setBlockEntity(neighbor);
        for (int i = 0; i < 16; i++) {
            var view = console.adjacentItems.get(Direction.EAST);
            h.assertTrue(view != null && view.getStackInSlot(0).is(Items.IRON_INGOT), "最初の在庫が見えない");
        }
        h.assertTrue(neighbor.lookups == 1, "変更のない在庫の窓口を作り直した " + neighbor.lookups);
        neighbor.visible = new ItemStackHandler(1);
        neighbor.visible.setStackInSlot(0, new ItemStack(Items.GOLD_INGOT));
        io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, pos.east());
        var current = console.adjacentItems.get(Direction.EAST);
        h.assertTrue(current != null && current.getStackInSlot(0).is(Items.GOLD_INGOT) && neighbor.lookups == 2,
                "無効化の後に作業者が以前の在庫を参照した " + neighbor.lookups);
        h.succeed();
    }
}
