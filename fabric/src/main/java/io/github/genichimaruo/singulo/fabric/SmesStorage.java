package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.machine.SyncedInts;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import team.reborn.energy.api.EnergyStorage;

public class SmesStorage extends BlockEntity implements ExtendedScreenHandlerFactory<BlockPos> {
    static final int IN = 0, OUT = 1;
    static final int CELL_CAPACITY = 10_000_000, CELL_RATE = 100_000;
    static final int MODULE_CAPACITY = 2_000_000_000, MODULE_RATE = 100_000_000;
    private final int capacity, rate;
    private final ChargeSlots charge = new ChargeSlots(this);
    private final EnergyStorage input = new Port(true);
    private final EnergyStorage output = new Port(false);
    private final Counters counters = new Counters();
    private long stored;
    private long transferTick = Long.MIN_VALUE;
    private int inThisTick, outThisTick, lastIn, lastOut;

    SmesStorage(BlockPos pos, BlockState state) {
        this(SinguloFabric.SMES_CELL_ENTITY, pos, state, CELL_CAPACITY, CELL_RATE);
    }

    private SmesStorage(BlockEntityType<?> type, BlockPos pos, BlockState state, int capacity, int rate) {
        super(type, pos, state);
        this.capacity = capacity;
        this.rate = rate;
    }

    static final class Module extends SmesStorage {
        Module(BlockPos pos, BlockState state) {
            super(SinguloFabric.SMES_MODULE_ENTITY, pos, state, MODULE_CAPACITY, MODULE_RATE);
        }
    }

    private void advanceCounters() {
        long now = level == null ? 0L : level.getGameTime();
        if (now == transferTick) return;
        lastIn = transferTick == now - 1 ? inThisTick : 0;
        lastOut = transferTick == now - 1 ? outThisTick : 0;
        transferTick = now;
        inThisTick = outThisTick = 0;
    }

    EnergyStorage port(Direction side) {
        if (side == null) return null;
        return side == getBlockState().getValue(SmesBlock.FACING) ? output : input;
    }

    ChargeSlots chargeSlots() { return charge; }

    static void tick(Level level, BlockPos pos, BlockState state, SmesStorage store) {
        store.advanceCounters();
        Direction front = state.getValue(SmesBlock.FACING);
        BlockPos target = pos.relative(front);
        if (store.stored > 0 && level.isLoaded(target)) {
            EnergyTransfer.move(store.output, EnergyStorage.SIDED.find(level, target, front.getOpposite()), store.rate);
        }
        store.chargeItem();
        boolean active = store.lastOut > 0 || store.outThisTick > 0;
        if (state.getValue(SmesBlock.LIT) != active && level.getGameTime() % 10 == 0) {
            level.setBlock(pos, state.setValue(SmesBlock.LIT, active), Block.UPDATE_ALL);
        }
    }

    private void chargeItem() {
        if (charge.getItem(IN).isEmpty()) return;
        var context = ContainerItemContext.ofSingleSlot(InventoryStorage.of(charge, null).getSlot(IN));
        var target = context.find(EnergyStorage.ITEM);
        if (target == null || !target.supportsInsertion() || target.getAmount() >= target.getCapacity()) {
            if (charge.getItem(OUT).isEmpty()) charge.setItem(OUT, charge.removeItemNoUpdate(IN));
            return;
        }
        EnergyTransfer.move(output, target, rate);
    }

    public static boolean chargeable(ItemStack stack) {
        if (stack.isEmpty()) return false;
        var energy = ContainerItemContext.withConstant(stack).find(EnergyStorage.ITEM);
        return energy != null && energy.supportsInsertion() && energy.getCapacity() > 0;
    }

    public static float chargeFraction(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        var energy = ContainerItemContext.withConstant(stack).find(EnergyStorage.ITEM);
        return energy == null || energy.getCapacity() <= 0 ? 0
                : (float) Math.clamp((double) energy.getAmount() / energy.getCapacity(), 0, 1);
    }

    @Override public BlockPos getScreenOpeningData(ServerPlayer player) { return worldPosition; }

    @Override public Component getDisplayName() { return getBlockState().getBlock().getName(); }

    @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new SmesMenu(id, inventory, worldPosition, this, charge, SyncedInts.server(SmesMenu.COUNT, i -> switch (i) {
            case SmesMenu.D_STORED -> Math.toIntExact(stored);
            case SmesMenu.D_CAPACITY -> capacity;
            case SmesMenu.D_IN -> lastIn;
            case SmesMenu.D_OUT -> lastOut;
            case SmesMenu.D_RATE -> rate;
            default -> 0;
        }));
    }

    @Override protected void saveAdditional(CompoundTag nbt, HolderLookup.Provider registries) {
        super.saveAdditional(nbt, registries);
        nbt.putInt("energy", Math.toIntExact(stored));
        // Keep the two slot positions and the NeoForge 1.21.1 charge tag envelope.
        var items = new net.minecraft.nbt.ListTag();
        for (int i = 0; i < charge.getContainerSize(); i++) {
            var stack = charge.getItem(i);
            if (stack.isEmpty()) continue;
            var item = (CompoundTag) stack.save(registries);
            item.putInt("Slot", i);
            items.add(item);
        }
        var inventory = new CompoundTag();
        inventory.putInt("Size", 2);
        inventory.put("Items", items);
        nbt.put("charge", inventory);
    }

    @Override protected void loadAdditional(CompoundTag nbt, HolderLookup.Provider registries) {
        super.loadAdditional(nbt, registries);
        stored = Math.clamp(nbt.getInt("energy"), 0, capacity);
        charge.clearContent();
        var items = nbt.getCompound("charge").getList("Items", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < items.size(); i++) {
            var item = items.getCompound(i);
            int slot = item.getInt("Slot");
            if (item.contains("Slot") && slot >= IN && slot <= OUT) {
                charge.setItem(slot, ItemStack.parseOptional(registries, item));
            }
        }
    }

    static final class ChargeSlots extends SimpleContainer implements WorldlyContainer {
        private final SmesStorage owner;

        ChargeSlots(SmesStorage owner) {
            super(2);
            this.owner = owner;
        }

        @Override public int getMaxStackSize() { return 1; }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) { return slot == IN && chargeable(stack); }
        @Override public int[] getSlotsForFace(Direction side) { return new int[]{IN, OUT}; }
        @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
            return canPlaceItem(slot, stack);
        }
        @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) { return slot == OUT; }
        @Override public void setChanged() {
            super.setChanged();
            if (owner != null && owner.getLevel() != null) owner.setChanged();
        }
    }

    private record Snapshot(long stored, int in, int out) {}

    private final class Counters extends SnapshotParticipant<Snapshot> {
        @Override protected Snapshot createSnapshot() { return new Snapshot(stored, inThisTick, outThisTick); }
        @Override protected void readSnapshot(Snapshot snapshot) {
            stored = snapshot.stored();
            inThisTick = snapshot.in();
            outThisTick = snapshot.out();
        }
        @Override protected void onFinalCommit() { setChanged(); }
    }

    private final class Port implements EnergyStorage {
        private final boolean canInsert;

        Port(boolean canInsert) { this.canInsert = canInsert; }

        @Override public long insert(long maxAmount, TransactionContext transaction) {
            if (!canInsert || maxAmount <= 0) return 0;
            advanceCounters();
            long amount = Math.min(Math.min(maxAmount, rate - inThisTick), capacity - stored);
            if (amount <= 0) return 0;
            counters.updateSnapshots(transaction);
            stored += amount;
            inThisTick += Math.toIntExact(amount);
            return amount;
        }

        @Override public long extract(long maxAmount, TransactionContext transaction) {
            if (canInsert || maxAmount <= 0) return 0;
            advanceCounters();
            long amount = Math.min(Math.min(maxAmount, rate - outThisTick), stored);
            if (amount <= 0) return 0;
            counters.updateSnapshots(transaction);
            stored -= amount;
            outThisTick += Math.toIntExact(amount);
            return amount;
        }

        @Override public boolean supportsInsertion() { return canInsert; }
        @Override public boolean supportsExtraction() { return !canInsert; }
        @Override public long getAmount() { return stored; }
        @Override public long getCapacity() { return capacity; }
    }
}
