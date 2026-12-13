package io.github.genichimaruo.singulo.multiblock;

import javax.annotation.Nullable;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.DeviceMenu;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.storage.FixedInventory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.items.wrapper.RangedWrapper;

/** リング外周の回収機。加速器が実際に加工を完了したときだけ回収が進む。 */
public final class StrangeMatterCollectorBlockEntity extends BlockEntity implements AbstractMachineBlock.MenuOpener {
    public static final int REQUIRED = 8;

    private final ItemStackHandler output = new ItemStackHandler(1) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    private final IItemHandler automation = new RangedWrapper(output, 0, 1) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return false;
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return stack;
        }
    };
    private int progress;
    private int side;
    private long linkExpires;

    public StrangeMatterCollectorBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.STRANGE_MATTER_COLLECTOR.get(), pos, state);
    }

    public IItemHandler automationItems() {
        return automation;
    }

    public int progress() {
        return progress;
    }

    // 表示用の接続情報は保存しない。加速器が撤去・停止されたら次の更新周期で消える。
    void linked(int size) {
        side = size;
        linkExpires = level.getGameTime() + AcceleratorControllerBlockEntity.CHECK_INTERVAL;
    }

    public int ringSize() {
        return level != null && level.getGameTime() <= linkExpires ? side : 0;
    }

    private boolean full() {
        var stack = output.getStackInSlot(0);
        return !stack.isEmpty() && (!stack.is(SinguloBlocks.SIMPLE.get("strange_matter").get().asItem())
                || stack.getCount() >= Math.min(output.getSlotLimit(0), stack.getMaxStackSize()));
    }

    /** 満杯なら進捗を動かさず、別の回収機に今回の加工を譲る。 */
    boolean collect() {
        if (full()) return false;
        if (progress == REQUIRED - 1) {
            var block = new ItemStack(SinguloBlocks.SIMPLE.get("strange_matter").get());
            if (!output.insertItem(0, block, false).isEmpty()) return false;
            progress = 0;
        } else {
            progress++;
        }
        setChanged();
        return true;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, StrangeMatterCollectorBlockEntity be) {
        boolean lit = be.ringSize() > 0 && !be.full();
        if (state.getValue(AbstractMachineBlock.LIT) != lit) {
            level.setBlock(pos, state.setValue(AbstractMachineBlock.LIT, lit), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public void openMenu(ServerPlayer player) {
        DeviceMenu.open(player, this, DeviceMenu.Kind.STRANGE_MATTER_COLLECTOR, output, i -> switch (i) {
            case DeviceMenu.Strange.SIZE -> ringSize();
            case DeviceMenu.Strange.PROGRESS -> progress;
            case DeviceMenu.Strange.REQUIRED -> REQUIRED;
            case DeviceMenu.Strange.FULL -> full() ? 1 : 0;
            default -> 0;
        }, (p, id) -> false);
    }

    private void saveStorage(CompoundTag tag) {
        tag.put("output", output.serializeNBT());
        tag.putInt("progress", progress);
    }

    @Nullable
    public CompoundTag packedData() {
        var tag = new CompoundTag();
        if (progress == 0 && output.getStackInSlot(0).isEmpty()) return null;
        saveStorage(tag);
        return tag;
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        saveStorage(tag);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        FixedInventory.load(output, tag.getCompound("output"));
        progress = io.github.genichimaruo.singulo.compat.Legacy.clamp(tag.getInt("progress"), 0, REQUIRED - 1);
        side = 0;
    }
}
