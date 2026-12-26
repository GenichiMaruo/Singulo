package io.github.genichimaruo.singulo.machine;

import io.github.genichimaruo.singulo.energy.AdjacentEnergy;
import io.github.genichimaruo.singulo.energy.SinguloEnergyStorage;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.storage.FixedInventory;
import java.util.EnumMap;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;

/**
 * SMESセル（超伝導磁気エネルギー貯蔵）。10 MFE を蓄える。正面から出し、ほかの5面から受け取る。
 * 右クリックで画面を開き、蓄電量と1 tick あたりの出し入れを見られる。
 * 画面の充電の枠: 「充電する物を入れる枠」の物を蓄えた電力で充電し（出し入れの速さまで。正面から出す分と合わせる）、
 * 満タンになったら「充電済みの物が出てくる枠」へ移す。ホッパーなどからも、入れる枠へ入れ、出てくる枠から取り出せる。
 * 壊すと枠の物を落とす。
 */
public class SmesCellBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity implements AbstractMachineBlock.MenuOpener,
        net.minecraft.world.MenuProvider, AbstractMachineBlock.BreakListener {
    /** 充電の枠: 0 は入れる枠、1 は充電済みの物が出てくる枠。 */
    public static final int CHARGE_IN = 0, CHARGE_OUT = 1;
    public static final int CAPACITY = 10_000_000;
    public static final int RATE = 100_000;

    private final SinguloEnergyStorage energy;
    private final int rate;
    private final EnumMap<Direction, Side> sides = new EnumMap<>(Direction.class);
    private final AdjacentEnergy neighbors = new AdjacentEnergy();
    /** 入出力の上限は、隣の装置の処理順によらずワールドの同じ tick 全体で共有する。 */
    private long transferTick = Long.MIN_VALUE;
    private int inThisTick, outThisTick;
    private int lastIn, lastOut;
    private boolean exporting;
    private final io.github.genichimaruo.singulo.compat.TransactionalItemStackHandler charge = new io.github.genichimaruo.singulo.compat.TransactionalItemStackHandler(2) {
        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        public boolean isItemValid(int slot, net.minecraft.world.item.ItemStack stack) {
            return slot == CHARGE_IN && io.github.genichimaruo.singulo.energy.ItemCharging.chargeable(stack);
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    /** ホッパーなど用: 入れる枠へ入れるだけ、出てくる枠から取り出すだけ。 */
    private final net.neoforged.neoforge.items.IItemHandler chargeAutomation = new net.neoforged.neoforge.items.IItemHandler() {
        @Override
        public int getSlots() {
            return 2;
        }

        @Override
        public net.minecraft.world.item.ItemStack getStackInSlot(int slot) {
            return isRemoved() ? net.minecraft.world.item.ItemStack.EMPTY : charge.getStackInSlot(slot);
        }

        @Override
        public net.minecraft.world.item.ItemStack insertItem(int slot, net.minecraft.world.item.ItemStack stack, boolean simulate) {
            return !isRemoved() && slot == CHARGE_IN ? charge.insertItem(slot, stack, simulate) : stack;
        }

        @Override
        public net.minecraft.world.item.ItemStack extractItem(int slot, int amount, boolean simulate) {
            return !isRemoved() && slot == CHARGE_OUT && amount > 0 ? charge.extractItem(slot, amount, simulate) : net.minecraft.world.item.ItemStack.EMPTY;
        }

        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        public boolean isItemValid(int slot, net.minecraft.world.item.ItemStack stack) {
            return !isRemoved() && charge.isItemValid(slot, stack);
        }
    };

    public SmesCellBlockEntity(BlockPos pos, BlockState state) {
        this(SinguloBlockEntities.SMES_CELL.get(), pos, state, CAPACITY, RATE);
    }

    protected SmesCellBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type, BlockPos pos,
                                  BlockState state, int capacity, int rate) {
        super(type, pos, state);
        this.rate = rate;
        this.energy = new SinguloEnergyStorage(this, capacity, rate, rate) {
            @Override public int insert(int amount, TransactionContext tx) {
                if (amount < 0) throw new IllegalArgumentException("Negative energy insertion");
                if (isRemoved()) return 0;
                updateTransferTick();
                int got = super.insert(Math.min(amount, Math.max(0, rate - inThisTick)), tx);
                if (got > 0) { flowJournal.updateSnapshots(tx); inThisTick += got; }
                return got;
            }

            @Override public int extract(int amount, TransactionContext tx) {
                if (amount < 0) throw new IllegalArgumentException("Negative energy extraction");
                if (isRemoved() || exporting) return 0;
                updateTransferTick();
                int got = super.extract(Math.min(amount, Math.max(0, rate - outThisTick)), tx);
                if (got > 0) { flowJournal.updateSnapshots(tx); outThisTick += got; }
                return got;
            }
        };
    }

    private void updateTransferTick() {
        long now = level == null ? 0 : level.getGameTime();
        if (transferTick == now) return;
        lastIn = transferTick == now - 1 ? inThisTick : 0;
        lastOut = transferTick == now - 1 ? outThisTick : 0;
        transferTick = now;
        inThisTick = 0;
        outThisTick = 0;
    }

    /** SMESモジュール（段階4）。2 GFE を蓄え、100 MFE/t で出し入れする。 */
    public static class Module extends SmesCellBlockEntity {
        public static final int MODULE_CAPACITY = 2_000_000_000;
        public static final int MODULE_RATE = 100_000_000;

        public Module(BlockPos pos, BlockState state) {
            super(SinguloBlockEntities.SMES_MODULE.get(), pos, state, MODULE_CAPACITY, MODULE_RATE);
        }
    }

    public SinguloEnergyStorage energy() {
        return energy;
    }

    /** 充電の枠（画面用）。 */
    public net.neoforged.neoforge.items.ItemStackHandler chargeSlots() {
        return charge;
    }

    /** 充電の枠（ホッパーなど用。入れる枠へ入れ、出てくる枠から取り出す）。 */
    public net.neoforged.neoforge.items.IItemHandler chargeAutomation() {
        return chargeAutomation;
    }

    @Override
    public void onBroken(Level level) {
        for (int i = 0; i < charge.getSlots(); i++) {
            Block.popResource(level, worldPosition, charge.getStackInSlot(i));
            charge.setStackInSlot(i, net.minecraft.world.item.ItemStack.EMPTY);
        }
    }

    @Nullable
    public EnergyHandler energyFor(@Nullable Direction side) {
        if (side == null) {
            return energy;
        }
        Side view = sides.get(side);
        if (view == null) {
            view = new Side(side);
            sides.put(side, view);
        }
        return view;
    }

    @Override
    public void setBlockState(BlockState state) {
        Direction previousFront = getBlockState().getValue(AbstractMachineBlock.FACING);
        super.setBlockState(state);
        if (previousFront != state.getValue(AbstractMachineBlock.FACING)) invalidateCapabilities();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SmesCellBlockEntity be) {
        if (be.isRemoved() || be.exporting) return;
        be.updateTransferTick();
        // 送電先と充電中のアイテムのどちらも、受電処理の中から出力の口を呼び返せる。
        be.exporting = true;
        try {
            be.export(level, pos, state.getValue(AbstractMachineBlock.FACING));
        } finally {
            be.exporting = false;
        }
        if (be.isRemoved()) return;
        boolean active = be.lastOut > 0 || be.outThisTick > 0;
        if (level.getGameTime() % 10 == 0) AbstractMachineBlock.updateLit(be, active, Block.UPDATE_ALL);
    }

    private void export(Level level, BlockPos pos, Direction front) {
        int available = Math.min(energy.getEnergyStored(), rate - outThisTick);
        if (available > 0) {
            var target = neighbors.receiver(level, pos, front);
            if (target != null && target.connected() && facing(front)) {
                try (var tx = Transaction.openRoot()) {
                    int accepted = target.storage().insert(available, tx);
                    if (accepted > 0 && accepted <= available && target.connected() && facing(front)) {
                        tx.commit();
                        debit(accepted);
                    }
                }
            }
        }
        if (isRemoved()) return;
        // 満充電の品は送電枠を使い切っていても出力枠に移す。
        int remaining = Math.min(energy.getEnergyStored(), rate - outThisTick);
        debit((int) io.github.genichimaruo.singulo.energy.ItemCharging.tick(charge, CHARGE_IN, CHARGE_OUT, remaining));
    }

    private boolean facing(Direction front) {
        return !isRemoved() && getBlockState().getValue(AbstractMachineBlock.FACING) == front;
    }

    private void debit(int sent) {
        if (sent > 0) {
            energy.consume(sent);
            outThisTick += sent;
        }
    }

    @Override
    public void openMenu(ServerPlayer player) {
        player.openMenu(this, buf -> buf.writeBlockPos(worldPosition));
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable(getBlockState().getBlock().getDescriptionId());
    }

    @Override
    public net.minecraft.world.inventory.AbstractContainerMenu createMenu(int id, net.minecraft.world.entity.player.Inventory inv,
                                                                          net.minecraft.world.entity.player.Player player) {
        return new SmesMenu(id, inv, worldPosition, charge, SyncedInts.server(SmesMenu.COUNT, i -> switch (i) {
            case SmesMenu.D_STORED -> energy.getEnergyStored();
            case SmesMenu.D_CAPACITY -> energy.getMaxEnergyStored();
            case SmesMenu.D_IN -> lastIn;
            case SmesMenu.D_OUT -> lastOut;
            case SmesMenu.D_RATE -> rate;
            default -> 0;
        }));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("energy", energy.getEnergyStored());
        tag.put("charge", io.github.genichimaruo.singulo.compat.NbtCompat.serialize(charge, registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        energy.setEnergy(tag.getIntOr("energy", 0));
        if (tag.contains("charge")) {
            io.github.genichimaruo.singulo.storage.FixedInventory.load(charge, registries, tag.getCompoundOrEmpty("charge"));
        }
    }

    /** 受け取り専用・出力専用の口。 */
    private final SnapshotJournal<int[]> flowJournal = new SnapshotJournal<>() {
        @Override protected int[] createSnapshot() { return new int[]{inThisTick, outThisTick}; }
        @Override protected void revertToSnapshot(int[] state) {
            inThisTick = state[0]; outThisTick = state[1];
        }
    };
    private final class Side implements IEnergyStorage, EnergyHandler {
        private final Direction face;
        Side(Direction face) { this.face = face; }
        private boolean front() { return face == getBlockState().getValue(AbstractMachineBlock.FACING); }
        @Override public int insert(int amount, TransactionContext tx) {
            if (amount < 0) throw new IllegalArgumentException("Negative energy insertion");
            if (front()) return 0;
            return energy.insert(amount, tx);
        }
        @Override public int extract(int amount, TransactionContext tx) {
            if (amount < 0) throw new IllegalArgumentException("Negative energy extraction");
            if (!front()) return 0;
            return energy.extract(amount, tx);
        }
        @Override public long getAmountAsLong() { return energy.getAmountAsLong(); }
        @Override public long getCapacityAsLong() { return energy.getCapacityAsLong(); }
        @Override public int receiveEnergy(int amount, boolean simulate) {
            if (amount <= 0) return 0;
            try (var tx = Transaction.openRoot()) {
                int got = insert(amount, tx); if (!simulate) tx.commit(); return got;
            }
        }
        @Override public int extractEnergy(int amount, boolean simulate) {
            if (amount <= 0) return 0;
            try (var tx = Transaction.openRoot()) {
                int got = extract(amount, tx); if (!simulate) tx.commit(); return got;
            }
        }
        @Override public int getEnergyStored() { return energy.getEnergyStored(); }
        @Override public int getMaxEnergyStored() { return energy.getMaxEnergyStored(); }
        @Override public boolean canExtract() { return front() && energy.canExtract(); }
        @Override public boolean canReceive() { return !front() && energy.canReceive(); }
    }

    public net.neoforged.neoforge.transfer.ResourceHandler<net.neoforged.neoforge.transfer.item.ItemResource> transferItems() {
        return new io.github.genichimaruo.singulo.compat.ItemTransferView(charge, (s,r) -> !isRemoved() && s == CHARGE_IN, (s,r) -> !isRemoved() && s == CHARGE_OUT);
    }
}