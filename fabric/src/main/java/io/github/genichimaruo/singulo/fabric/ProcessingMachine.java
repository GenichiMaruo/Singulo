package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.machine.SyncedInts;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.SingleFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.core.registries.BuiltInRegistries;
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
import net.minecraft.world.level.material.Fluids;
import team.reborn.energy.api.EnergyStorage;

/** Server-owned processing and default Fabric energy, item and water input ports. */
final class ProcessingMachine extends BlockEntity implements ExtendedScreenHandlerFactory<ProcessingMachineMenu.Opening> {
    static final int CAPACITY = 20_000, RECEIVE_RATE = 2_000;
    static final int WATER_CAPACITY_MB = 8_000;
    private static final long WATER_CAPACITY = 8 * FluidConstants.BUCKET;
    private static final FluidVariant WATER = FluidVariant.of(Fluids.WATER);
    static final int IDLE = 0, RUNNING = 1, NO_POWER = 2, OUTPUT_FULL = 3;

    private record Index(Object snapshot, Map<ProcessingStation, List<RecipeHolder<ProcessingMachineRecipe>>> recipes) {}
    private static final WeakHashMap<RecipeManager, Index> INDEX = new WeakHashMap<>();
    private static final Comparator<RecipeHolder<ProcessingMachineRecipe>> ORDER = Comparator
            .comparingInt((RecipeHolder<ProcessingMachineRecipe> holder) -> holder.value().priority()).reversed()
            .thenComparing(Comparator.comparingInt((RecipeHolder<ProcessingMachineRecipe> holder) ->
                    holder.value().ingredients().size()).reversed())
            .thenComparing(RecipeHolder::id);

    private static synchronized Index index(Level level) {
        RecipeManager manager = level.getRecipeManager();
        var snapshot = manager.getRecipes();
        Index prior = INDEX.get(manager);
        if (prior != null && prior.snapshot() == snapshot) return prior;
        var available = manager.getAllRecipesFor(SinguloFabric.MACHINE_RECIPE);
        var stations = new EnumMap<ProcessingStation, List<RecipeHolder<ProcessingMachineRecipe>>>(ProcessingStation.class);
        for (ProcessingStation station : ProcessingStation.values()) {
            stations.put(station, available.stream()
                    .filter(holder -> holder.value().station().equals(station.getSerializedName())
                            && holder.value().stage() <= station.stage())
                    .sorted(ORDER).toList());
        }
        Index current = new Index(snapshot, stations);
        INDEX.put(manager, current);
        return current;
    }

    private final ProcessingStation station;
    private final Slots slots;
    private final WaterTank water;
    private final Port port = new Port();
    private int stored, received, progress, state = IDLE;
    private long receiptTick = Long.MIN_VALUE;
    private ResourceLocation recipeId, massMode;
    private double mass;
    private final Set<ResourceLocation> massSources = new HashSet<>();
    private boolean dirty = true;
    private Index lastIndex;
    private RecipeHolder<ProcessingMachineRecipe> active;
    private int[] consumed;
    private ItemStack result = ItemStack.EMPTY;

    ProcessingMachine(BlockPos pos, BlockState state) {
        super(SinguloFabric.MACHINE_ENTITY, pos, state);
        station = ((ProcessingMachineBlock) state.getBlock()).station();
        slots = new Slots(station, this);
        water = station.hasWaterTank() ? new WaterTank() : null;
    }

    static void tick(Level level, BlockPos pos, BlockState state, ProcessingMachine machine) {
        machine.process(index(level));
        boolean lit = machine.state == RUNNING;
        if (state.getValue(ProcessingMachineBlock.LIT) != lit) {
            level.setBlock(pos, state.setValue(ProcessingMachineBlock.LIT, lit), Block.UPDATE_ALL);
        }
    }

    EnergyStorage energy() { return port; }
    Slots inventory() { return slots; }
    SingleFluidStorage waterInput() { return water; }
    private long waterAmount() { return water == null ? 0 : water.getAmount(); }
    int outputSlot() { return station.outputSlot(); }
    int progress() { return progress; }
    int state() { return state; }

    private List<RecipeHolder<ProcessingMachineRecipe>> massRecipes(Index index) {
        return index.recipes().get(station).stream().filter(r -> r.value().mass().isPresent())
                .sorted(Comparator.comparing(RecipeHolder::id)).toList();
    }

    private RecipeHolder<ProcessingMachineRecipe> massRecipe(Index index) {
        if (massMode == null || station != ProcessingStation.COMPRESSOR) return null;
        for (var candidate : index.recipes().get(station)) {
            if (candidate.id().equals(massMode) && candidate.value().mass().isPresent()) return candidate;
        }
        return null;
    }

    boolean cycleMassMode() {
        if (station != ProcessingStation.COMPRESSOR || level == null || level.isClientSide) return false;
        var modes = massRecipes(index(level));
        if (modes.isEmpty() && massMode == null) return false;
        var next = modes.stream().map(RecipeHolder::id)
                .filter(id -> massMode == null || id.compareTo(massMode) > 0).findFirst().orElse(null);
        massMode = next;
        dirty = true;
        progress = 0;
        setChanged();
        return true;
    }

    private void absorbMass(double target) {
        ItemStack input = slots.getItem(0);
        if (input.isEmpty() || mass >= target) return;
        double value = MassValues.INSTANCE.massOf(input);
        if (value <= 0) return;
        int taken = 0;
        while (taken < Math.min(input.getCount(), 8) && mass < target) {
            mass += value;
            taken++;
        }
        if (taken > 0) {
            massSources.add(BuiltInRegistries.ITEM.getKey(input.getItem()));
            slots.setItem(0, input.copyWithCount(input.getCount() - taken));
        }
    }

    private void process(Index index) {
        var selectedMass = massRecipe(index);
        if (selectedMass != null) absorbMass(selectedMass.value().mass().orElseThrow().amount());
        else if (massMode != null) {
            massMode = null;
            dirty = true;
            setChanged();
        }
        if (dirty || lastIndex != index) {
            if (lastIndex != null && lastIndex != index) progress = 0;
            dirty = false;
            lastIndex = index;
            select(index.recipes().get(station), selectedMass);
        }
        if (active == null) {
            state = IDLE;
            return;
        }
        if (!canFit(result)) {
            state = OUTPUT_FULL;
            return;
        }
        ProcessingMachineRecipe recipe = active.value();
        if (stored < recipe.energy()) {
            state = NO_POWER;
            return;
        }
        if (progress + 1 >= recipe.time() && recipe.waterRequired() > 0) {
            try (Transaction tx = Transaction.openOuter()) {
                if (water == null || !water.consume(recipe.waterRequired(), tx)) {
                    dirty = true;
                    state = IDLE;
                    return;
                }
                tx.commit();
            }
        }
        state = RUNNING;
        stored -= recipe.energy();
        progress++;
        if (progress >= recipe.time()) {
            if (recipe.mass().isPresent()) {
                mass = Math.max(0, mass - recipe.mass().orElseThrow().amount());
                massSources.clear();
                dirty = true;
            }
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

    private void select(List<RecipeHolder<ProcessingMachineRecipe>> recipes, RecipeHolder<ProcessingMachineRecipe> selectedMass) {
        var inputs = new ArrayList<ItemStack>(outputSlot());
        for (int i = 0; i < outputSlot(); i++) inputs.add(slots.getItem(i));
        var input = new ProcessingMachineRecipe.Input(inputs, waterAmount(), mass);
        active = null;
        for (var candidate : selectedMass == null ? recipes : List.of(selectedMass)) {
            if (selectedMass == null && candidate.value().mass().isPresent()) continue;
            var plan = candidate.value().plan(input);
            if (plan == null) continue;
            ItemStack output = candidate.value().assemble(input, level.registryAccess());
            if (selectedMass != null && massSources.size() >= 3 && output.is(SinguloFabric.COMPRESSED_BLOCK_1.asItem())) {
                output.set(SinguloFabric.MIXED_SOURCE, true);
            }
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
        if (water != null) tag.putLong("water_droplets", waterAmount());
        if (station == ProcessingStation.COMPRESSOR) {
            if (massMode != null) tag.putString("mass_recipe", massMode.toString());
            tag.putDouble("mass", mass);
            if (!massSources.isEmpty()) {
                var sources = new ListTag();
                massSources.stream().sorted().forEach(id -> sources.add(StringTag.valueOf(id.toString())));
                tag.put("mass_sources", sources);
            }
        }
        tag.putInt("progress", progress);
        if (recipeId != null) tag.putString("recipe", recipeId.toString());
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        var stacks = NonNullList.withSize(station.slots(), ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag.getCompound("items"), stacks, registries);
        for (int i = 0; i < station.slots(); i++) slots.setItem(i, stacks.get(i));
        stored = Math.clamp(tag.getInt("energy"), 0, CAPACITY);
        if (water != null) {
            water.amount = Math.clamp(tag.getLong("water_droplets"), 0, WATER_CAPACITY);
            water.variant = water.amount == 0 ? FluidVariant.blank() : WATER;
        }
        if (station == ProcessingStation.COMPRESSOR) {
            massMode = ResourceLocation.tryParse(tag.getString("mass_recipe"));
            double value = tag.getDouble("mass");
            mass = Double.isFinite(value) ? Math.clamp(value, 0, 2e9) : 0;
            massSources.clear();
            if (mass > 0) for (Tag source : tag.getList("mass_sources", Tag.TAG_STRING)) {
                var id = ResourceLocation.tryParse(source.getAsString());
                if (id != null) massSources.add(id);
            }
        }
        progress = Math.max(0, tag.getInt("progress"));
        recipeId = tag.contains("recipe") ? ResourceLocation.tryParse(tag.getString("recipe")) : null;
        received = 0;
        receiptTick = Long.MIN_VALUE;
        state = IDLE;
        lastIndex = null;
        dirty = true;
    }

    @Override public Component getDisplayName() { return getBlockState().getBlock().getName(); }
    @Override public ProcessingMachineMenu.Opening getScreenOpeningData(ServerPlayer player) {
        return new ProcessingMachineMenu.Opening(worldPosition, station);
    }
    private RecipeHolder<ProcessingMachineRecipe> displayedMassRecipe() {
        return massMode == null || level == null ? null : massRecipe(index(level));
    }

    private int massTargetDisplay() {
        var recipe = displayedMassRecipe();
        return recipe == null ? 0 : (int) Math.clamp(Math.round(recipe.value().mass().orElseThrow().amount() * 100), 0, Integer.MAX_VALUE);
    }

    private int massOutputDisplay() {
        var recipe = displayedMassRecipe();
        return recipe == null ? 0 : BuiltInRegistries.ITEM.getId(recipe.value().result().getItem());
    }

    @Override public AbstractContainerMenu createMenu(int id, Inventory playerInventory, Player player) {
        return new ProcessingMachineMenu(id, playerInventory, worldPosition, station, this, slots, SyncedInts.server(ProcessingMachineMenu.COUNT, i -> switch (i) {
            case ProcessingMachineMenu.ENERGY -> stored;
            case ProcessingMachineMenu.PROGRESS -> progress;
            case ProcessingMachineMenu.DURATION -> active == null ? 0 : active.value().time();
            case ProcessingMachineMenu.STATUS -> state;
            case ProcessingMachineMenu.WATER_MB -> (int) (waterAmount() / (FluidConstants.BUCKET / 1_000));
            case ProcessingMachineMenu.MASS -> (int) Math.clamp(Math.round(mass * 100), 0, Integer.MAX_VALUE);
            case ProcessingMachineMenu.MASS_TARGET -> massTargetDisplay();
            case ProcessingMachineMenu.MASS_OUTPUT -> massOutputDisplay();
            default -> 0;
        }));
    }

    /** Input-only to pipes, buckets and storage views. Internal use participates in the same snapshot protocol. */
    private final class WaterTank extends SingleFluidStorage {
        @Override protected long getCapacity(FluidVariant variant) { return WATER_CAPACITY; }
        @Override protected boolean canInsert(FluidVariant variant) { return WATER.equals(variant); }
        @Override protected boolean canExtract(FluidVariant variant) { return false; }
        @Override public boolean supportsExtraction() { return false; }

        boolean consume(long required, TransactionContext tx) {
            if (required > amount || !WATER.equals(variant)) return false;
            updateSnapshots(tx);
            amount -= required;
            if (amount == 0) variant = FluidVariant.blank();
            return true;
        }

        @Override protected void onFinalCommit() {
            dirty = true;
            setChanged();
        }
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
        private final ProcessingMachine owner;
        private final int output;
        private final int[] sided;
        Slots(ProcessingStation station, ProcessingMachine owner) {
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
