package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.machine.SyncedInts;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import team.reborn.energy.api.EnergyStorage;

/** Server-owned dry processing and Fabric energy/item ports. Fluids and upgrades are separate slices. */
final class DryMachine extends BlockEntity implements ExtendedScreenHandlerFactory<DryMachineMenu.Opening> {
    static final int CAPACITY = 20_000, RECEIVE_RATE = 2_000;
    static final int IDLE = 0, RUNNING = 1, NO_POWER = 2, OUTPUT_FULL = 3;

    private record Index(Object snapshot, Map<DryStation, List<RecipeHolder<DryMachineRecipe>>> recipes) {}
    private static final WeakHashMap<RecipeManager, Index> INDEX = new WeakHashMap<>();
    private static final Comparator<RecipeHolder<DryMachineRecipe>> ORDER = Comparator
            .comparingInt((RecipeHolder<DryMachineRecipe> holder) -> holder.value().priority()).reversed()
            .thenComparing(Comparator.comparingInt((RecipeHolder<DryMachineRecipe> holder) ->
                    holder.value().ingredients().size()).reversed())
            .thenComparing(RecipeHolder::id);

    private static synchronized Index index(Level level) {
        RecipeManager manager = level.getRecipeManager();
        var snapshot = manager.getRecipes();
        Index prior = INDEX.get(manager);
        if (prior != null && prior.snapshot() == snapshot) return prior;
        var available = manager.getAllRecipesFor(SinguloFabric.MACHINE_RECIPE);
        var stations = new EnumMap<DryStation, List<RecipeHolder<DryMachineRecipe>>>(DryStation.class);
        for (DryStation station : DryStation.values()) {
            stations.put(station, available.stream()
                    .filter(holder -> holder.value().station().equals(station.getSerializedName())
                            && holder.value().stage() <= station.stage())
                    .sorted(ORDER).toList());
        }
        Index current = new Index(snapshot, stations);
        INDEX.put(manager, current);
        return current;
    }

    private final DryStation station;
    private final Slots slots;
    private final Port port = new Port();
    private int stored, received, progress, state = IDLE;
    private long receiptTick = Long.MIN_VALUE;
    private ResourceLocation recipeId;
    private boolean dirty = true;
    private Index lastIndex;
    private RecipeHolder<DryMachineRecipe> active;
    private int[] consumed;
    private ItemStack result = ItemStack.EMPTY;

    DryMachine(BlockPos pos, BlockState state) {
        super(SinguloFabric.MACHINE_ENTITY, pos, state);
        station = ((DryMachineBlock) state.getBlock()).station();
        slots = new Slots(station, this);
    }

    static void tick(Level level, BlockPos pos, BlockState state, DryMachine machine) {
        machine.process(index(level));
        boolean lit = machine.state == RUNNING;
        if (state.getValue(DryMachineBlock.LIT) != lit) {
            level.setBlock(pos, state.setValue(DryMachineBlock.LIT, lit), Block.UPDATE_ALL);
        }
    }

    EnergyStorage energy() { return port; }
    Slots inventory() { return slots; }
    int outputSlot() { return station.outputSlot(); }
    int progress() { return progress; }
    int state() { return state; }

    private void process(Index index) {
        if (dirty || lastIndex != index) {
            if (lastIndex != null && lastIndex != index) progress = 0;
            dirty = false;
            lastIndex = index;
            select(index.recipes().get(station));
        }
        if (active == null) {
            state = IDLE;
            return;
        }
        if (!canFit(result)) {
            state = OUTPUT_FULL;
            return;
        }
        DryMachineRecipe recipe = active.value();
        if (stored < recipe.energy()) {
            state = NO_POWER;
            return;
        }
        state = RUNNING;
        stored -= recipe.energy();
        progress++;
        if (progress >= recipe.time()) {
            for (int i = 0; i < outputSlot(); i++) {
                if (consumed[i] > 0) {
                    ItemStack stack = slots.getItem(i);
                    slots.setItem(i, stack.copyWithCount(stack.getCount() - consumed[i]));
                }
            }
            slots.setItem(outputSlot(), result.copyWithCount(slots.getItem(outputSlot()).getCount() + result.getCount()));
            progress = 0;
        }
        setChanged();
    }

    private void select(List<RecipeHolder<DryMachineRecipe>> recipes) {
        var inputs = new ArrayList<ItemStack>(outputSlot());
        for (int i = 0; i < outputSlot(); i++) inputs.add(slots.getItem(i));
        var input = new DryMachineRecipe.Input(inputs);
        active = null;
        for (var candidate : recipes) {
            var plan = candidate.value().plan(input);
            if (plan == null) continue;
            ItemStack output = candidate.value().assemble(input, level.registryAccess());
            boolean fits = canFit(output);
            if (active == null || fits) {
                active = candidate;
                consumed = plan;
                result = output;
            }
            if (fits) break;
        }
        var next = active == null ? null : active.id();
        if (next == null || !next.equals(recipeId)) {
            if (progress != 0) setChanged();
            progress = 0;
        } else {
            progress = Math.clamp(progress, 0, active.value().time() - 1);
        }
        recipeId = next;
    }

    private boolean canFit(ItemStack output) {
        ItemStack present = slots.getItem(outputSlot());
        return (present.isEmpty() || ItemStack.isSameItemSameComponents(present, output))
                && output.getCount() <= output.getMaxStackSize() - present.getCount();
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        var stacks = NonNullList.withSize(station.slots(), ItemStack.EMPTY);
        for (int i = 0; i < station.slots(); i++) stacks.set(i, slots.getItem(i));
        tag.put("items", ContainerHelper.saveAllItems(new CompoundTag(), stacks, registries));
        tag.putIntArray("slot_layout", new int[]{outputSlot(), 1});
        tag.putInt("energy", stored);
        tag.putInt("progress", progress);
        if (recipeId != null) tag.putString("recipe", recipeId.toString());
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        var stacks = NonNullList.withSize(station.slots(), ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag.getCompound("items"), stacks, registries);
        for (int i = 0; i < station.slots(); i++) slots.setItem(i, stacks.get(i));
        stored = Math.clamp(tag.getInt("energy"), 0, CAPACITY);
        progress = Math.max(0, tag.getInt("progress"));
        recipeId = tag.contains("recipe") ? ResourceLocation.tryParse(tag.getString("recipe")) : null;
        received = 0;
        receiptTick = Long.MIN_VALUE;
        state = IDLE;
        lastIndex = null;
        dirty = true;
    }

    @Override public Component getDisplayName() { return getBlockState().getBlock().getName(); }
    @Override public DryMachineMenu.Opening getScreenOpeningData(ServerPlayer player) {
        return new DryMachineMenu.Opening(worldPosition, station);
    }
    @Override public AbstractContainerMenu createMenu(int id, Inventory playerInventory, Player player) {
        return new DryMachineMenu(id, playerInventory, worldPosition, station, this, slots, SyncedInts.server(DryMachineMenu.COUNT, i -> switch (i) {
            case DryMachineMenu.ENERGY -> stored;
            case DryMachineMenu.PROGRESS -> progress;
            case DryMachineMenu.DURATION -> active == null ? 0 : active.value().time();
            case DryMachineMenu.STATUS -> state;
            default -> 0;
        }));
    }

    private record Snapshot(int stored, int received, long tick) {}
    private final class Port extends SnapshotParticipant<Snapshot> implements EnergyStorage {
        @Override public long insert(long maximum, TransactionContext tx) {
            long tick = level == null ? 0 : level.getGameTime();
            int used = tick == receiptTick ? received : 0;
            long accepted = Math.min(maximum, Math.min(CAPACITY - stored, RECEIVE_RATE - used));
            if (accepted <= 0) return 0;
            updateSnapshots(tx);
            receiptTick = tick;
            received = used + (int) accepted;
            stored += (int) accepted;
            return accepted;
        }
        @Override public long extract(long maximum, TransactionContext tx) { return 0; }
        @Override public boolean supportsExtraction() { return false; }
        @Override public long getAmount() { return stored; }
        @Override public long getCapacity() { return CAPACITY; }
        @Override protected Snapshot createSnapshot() { return new Snapshot(stored, received, receiptTick); }
        @Override protected void readSnapshot(Snapshot value) {
            stored = value.stored();
            received = value.received();
            receiptTick = value.tick();
        }
        @Override protected void onFinalCommit() { setChanged(); }
    }

    static final class Slots extends SimpleContainer implements WorldlyContainer {
        private final DryMachine owner;
        private final int output;
        private final int[] sided;
        Slots(DryStation station, DryMachine owner) {
            super(station.slots());
            this.owner = owner;
            this.output = station.outputSlot();
            this.sided = new int[station.slots()];
            for (int i = 0; i < sided.length; i++) sided[i] = i;
        }

        @Override public int[] getSlotsForFace(Direction side) { return sided.clone(); }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) { return slot >= 0 && slot < output; }
        @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
            return canPlaceItem(slot, stack);
        }
        @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) { return slot == output; }
        @Override public void setChanged() {
            super.setChanged();
            if (owner != null) {
                owner.dirty = true;
                owner.setChanged();
            }
        }
    }
}
