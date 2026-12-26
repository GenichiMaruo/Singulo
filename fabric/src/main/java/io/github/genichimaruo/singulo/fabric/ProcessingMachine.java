package io.github.genichimaruo.singulo.fabric;

import com.mojang.serialization.JsonOps;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.ruin.RuinDiscovery;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.FilteringStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage;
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

/** Server-owned processing and default Fabric energy, item and fluid ports. */
final class ProcessingMachine extends BlockEntity implements ExtendedScreenHandlerFactory<ProcessingMachineMenu.Opening> {
    static final int OVERCLOCK_SPEED = 3, OVERCLOCK_POWER = 4;
    static final int CAPACITY = 20_000, RECEIVE_RATE = 2_000;
    static final int WATER_CAPACITY_MB = 8_000;
    private static final long WATER_CAPACITY = 8 * FluidConstants.BUCKET;
    private static final FluidVariant WATER = FluidVariant.of(Fluids.WATER);
    private static final FluidVariant LAVA = FluidVariant.of(Fluids.LAVA);
    static final int IDLE = 0, RUNNING = 1, NO_POWER = 2, OUTPUT_FULL = 3, UNFORMED = 4, OFF = 5;

    private record Index(Object snapshot, Map<ProcessingStation, List<RecipeHolder<ProcessingMachineRecipe>>> recipes,
                         boolean towerHasFree) {}
    private static final WeakHashMap<RecipeManager, Index> INDEX = new WeakHashMap<>();
    private static final Comparator<RecipeHolder<ProcessingMachineRecipe>> ORDER = Comparator
            .comparingInt((RecipeHolder<ProcessingMachineRecipe> holder) -> holder.value().priority()).reversed()
            .thenComparing(Comparator.comparingInt((RecipeHolder<ProcessingMachineRecipe> holder) ->
                    holder.value().ingredients().size() + holder.value().fluidIngredients().size()
                            + (holder.value().restore().isPresent() ? 1 : 0)).reversed())
            .thenComparing(RecipeHolder::id);

    // No extra recipes in the normal profile. The isolated server checks both recipe IDs and content.
    static java.util.function.Predicate<RecipeHolder<ProcessingMachineRecipe>> extraCompression = holder -> false;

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
                            && (holder.value().stage() <= station.recipeStageCeiling() || holder.value().metalCompression()
                                    || station == ProcessingStation.COMPRESSOR && extraCompression.test(holder)))
                    .sorted(ORDER).toList());
        }
        boolean towerHasFree = stations.get(ProcessingStation.COOLING_TOWER).stream().anyMatch(r -> r.value().free());
        Index current = new Index(snapshot, stations, towerHasFree);
        INDEX.put(manager, current);
        return current;
    }

    private final ProcessingStation station;
    private final Slots slots;
    private final ProcessTank water, hydrogen, oxygenProduct, nitrogen, liquidHelium, heliumGas;
    private ItemStack loadedCatalyst = ItemStack.EMPTY;
    private int towerHeight;
    private boolean makeFree = true;
    private long nextStructureCheck = Long.MIN_VALUE;
    private final Storage<FluidVariant> fluids;
    private final PortCatalystMagazine assemblyMagazine = new PortCatalystMagazine(() -> {
        dirty = true;
        setChanged();
    });
    private final Port port = new Port();
    private int stored, received, progress, paidDuration, state = IDLE;
    private long paidUsage = -1;
    // Integer FE already paid toward the next kiln tick, at the job's locked rate.
    private int kilnPaidFe;
    private long receiptTick = Long.MIN_VALUE;
    private ResourceLocation recipeId, massMode;
    private double mass, metalMass;
    private final Set<ResourceLocation> massSources = new HashSet<>();
    private boolean dirty = true;
    private Index lastIndex;
    private RecipeHolder<ProcessingMachineRecipe> active;
    private ProcessingMachineRecipe.Plan inputPlan;
    private ItemStack result = ItemStack.EMPTY, byproduct = ItemStack.EMPTY;

    ProcessingMachine(BlockPos pos, BlockState state) {
        super(ProcessingMachineBlock.entityType(state), pos, state);
        station = ((ProcessingMachineBlock) state.getBlock()).station();
        slots = new Slots(station, this);
        water = station.hasWaterTank() || station == ProcessingStation.KILN
                ? new ProcessTank(station.hasWaterTank() ? WATER : FluidVariant.of(SinguloFabric.OXYGEN), true) : null;
        hydrogen = station == ProcessingStation.ELECTROLYZER ? new ProcessTank(FluidVariant.of(SinguloFabric.HYDROGEN), false) : null;
        oxygenProduct = hydrogen == null ? null : new ProcessTank(FluidVariant.of(SinguloFabric.OXYGEN), false);
        nitrogen = station.coolingTower() || station.entanglement() || station.laserCooler() || station.catalyticReactor() ? new ProcessTank(FluidVariant.of(SinguloFabric.NITROGEN), !station.coolingTower()) : null;
        liquidHelium = LaserCooler.LIQUID_HELIUM != null && (station.laserCooler() || station.coolingTower())
                ? new ProcessTank(FluidVariant.of(LaserCooler.LIQUID_HELIUM), station.laserCooler()) : null;
        heliumGas = LaserCooler.HELIUM != null && (station.coolingTower() || station == ProcessingStation.COMPRESSOR)
                ? station.coolingTower() ? new ProcessTank(FluidVariant.of(LaserCooler.HELIUM), true, WATER, LAVA)
                        : new ProcessTank(FluidVariant.of(LaserCooler.HELIUM), false) : null;
        // The compressor only exports gas; the tower takes gas and exports two distinct liquids.
        // Helium ports are available once the common fluid registry has installed both phases.
        var sided = new ArrayList<Storage<FluidVariant>>();
        for (var tank : new ProcessTank[]{water, hydrogen, oxygenProduct, nitrogen, heliumGas, liquidHelium}) {
            if (tank != null) sided.add(tank);
        }
        fluids = sided.isEmpty() ? null : sided.size() == 1 ? sided.getFirst() : new CombinedStorage<>(sided);
    }

    static void tick(Level level, BlockPos pos, BlockState state, ProcessingMachine machine) {
        machine.flushReturns();
        machine.loadLaserCatalyst();
        if (machine.station.assembly()) machine.assemblyMagazine.tick(machine.slots, machine.station.catalystSlot(), machine::returnAssemblyCatalyst);
        machine.ejectProducts();
        // As in RC1, OFF takes precedence over formation and recipe selection.
        if (machine.state != OFF) {
            if (machine.station.coolingTower() && level.getGameTime() >= machine.nextStructureCheck) {
                machine.nextStructureCheck = level.getGameTime() + 20;
                machine.refreshTowerHeight();
            }
            if (machine.station.coolingTower() && machine.towerHeight == 0) machine.state = UNFORMED;
            else machine.process(index(level));
        }
        boolean lit = machine.state == RUNNING;
        if (state.getValue(ProcessingMachineBlock.LIT) != lit) {
            level.setBlock(pos, state.setValue(ProcessingMachineBlock.LIT, lit), Block.UPDATE_ALL);
        }
    }

    EnergyStorage energy() { return port; }
    Slots inventory() { return slots; }
    SingleFluidStorage waterInput() { return station.hasWaterTank() ? water : null; }
    Storage<FluidVariant> fluidPort() { return fluids; }
    private static int mb(ProcessTank tank) {
        return tank == null ? 0 : (int) (tank.getAmount() / (FluidConstants.BUCKET / 1_000));
    }

    void dropStoredItems(Level world, BlockPos pos) {
        net.minecraft.world.Containers.dropContents(world, pos, slots);
        if (station.assembly()) {
            for (var stack : assemblyMagazine.contents()) Block.popResource(world, pos, stack);
            assemblyMagazine.clear();
        }
        if (!loadedCatalyst.isEmpty()) {
            Block.popResource(world, pos, loadedCatalyst);
            loadedCatalyst = ItemStack.EMPTY;
        }
    }

    private void loadLaserCatalyst() {
        if (!station.laserCooler() || !loadedCatalyst.isEmpty()) return;
        int slot = station.catalystSlot();
        var reserve = slots.getItem(slot);
        if (!LaserCooler.activeMuon(reserve)) return;
        loadedCatalyst = reserve.copyWithCount(1);
        slots.setItem(slot, reserve.copyWithCount(reserve.getCount() - 1));
    }

    boolean ejectCatalyst(Player player) {
        if (!(station.assembly() || station.laserMenu()) || !slots.getItem(station.catalystSlot()).isEmpty()) return false;
        ItemStack out;
        if (station.assembly()) {
            out = assemblyMagazine.eject();
            if (out.isEmpty()) return false;
        } else {
            if (loadedCatalyst.isEmpty()) return false;
            out = loadedCatalyst;
            loadedCatalyst = ItemStack.EMPTY;
            dirty = true; // A pending Bose plan must recheck its whole-catalyst ingredient.
            setChanged();
        }
        if (!player.getInventory().add(out)) player.drop(out, false);
        return true;
    }

    private void ejectProducts() {
        if (hydrogen == null || hydrogen.getAmount() == 0 && oxygenProduct.getAmount() == 0) return;
        for (Direction side : Direction.values()) {
            BlockPos target = worldPosition.relative(side);
            if (!level.isLoaded(target)) continue;
            var sink = FluidStorage.SIDED.find(level, target, side.getOpposite());
            if (sink == null || !sink.supportsInsertion()) continue;
            StorageUtil.move(hydrogen, sink, fluid -> true, hydrogen.getAmount(), null);
            StorageUtil.move(oxygenProduct, sink, fluid -> true, oxygenProduct.getAmount(), null);
            if (hydrogen.getAmount() == 0 && oxygenProduct.getAmount() == 0) break;
        }
    }
    private long waterAmount() { return water == null ? 0 : water.getAmount(); }
    private void refreshTowerHeight() {
        int height = CoolingTower.recognize(level, worldPosition, getBlockState().getBlock());
        if (towerHeight == 0 && height > 0) RuinDiscovery.coolingTowerFormed(level, worldPosition);
        if (height != towerHeight) dirty = true;
        towerHeight = height;
        // An unformed tower cancels work without refund or ingredient loss. Wait for all
        // possible footprints to load before treating an unavailable cell as a broken one.
        if (height == 0 && progress > 0
                && level.hasChunksAt(worldPosition.offset(-4, 0, -4), worldPosition.offset(4, 0, 4))) {
            setChanged();
            resetProgress();
            recipeId = null;
            active = null;
            dirty = true;
        }
    }
    long nitrogenAmount() { return nitrogen == null ? 0 : nitrogen.getAmount(); }
    long heliumAmount() { return liquidHelium == null ? 0 : liquidHelium.getAmount(); }
    long heliumGasAmount() { return feedAmount(heliumGas == null ? FluidVariant.blank() : heliumGas.accepted); }
    private long feedAmount(FluidVariant kind) {
        return heliumGas != null && kind.equals(heliumGas.getResource()) ? heliumGas.getAmount() : 0;
    }
    ItemStack loadedCatalyst() { return station.assembly() ? assemblyMagazine.loaded() : loadedCatalyst.copy(); }
    int towerHeight() { return towerHeight; }
    int outputSlot() { return station.outputSlot(); }
    int capacity() {
        int slot = station.capacitySlot();
        return slot >= 0 && station.acceptsCapacity(slots.getItem(slot)) ? ProcessingStation.MK1_CAPACITY : station.capacity();
    }
    int progress() { return progress; }
    private boolean overclocked() { return slots.getItem(station.upgradeSlot()).is(SinguloFabric.OVERCLOCK_CHIP); }
    private int duration(ProcessingMachineRecipe recipe) {
        if (paidDuration > 0 && assemblyPayment(inputPlan) == 0) return paidDuration;
        // A replacement catalyst changes the plan speed. Keep the chip rate locked to the paid job.
        double speed = station.coolingTower() ? Math.max(1, towerHeight / 5.0) : inputPlan.catalystSpeed();
        // A saved pre-RC1 assembly still pays 100 FE/t (400 with the chip) until completion.
        boolean chip = paidUsage < 0 ? overclocked() : paidUsage == (long) recipe.energy() * OVERCLOCK_POWER
                || paidUsage == 100L * OVERCLOCK_POWER && recipe.rc1CatalystBoard();
        if (chip) speed *= OVERCLOCK_SPEED;
        return Math.max(1, (int) Math.round(recipe.time() / speed));
    }
    private long usage(ProcessingMachineRecipe recipe, int duration) {
        if (paidUsage >= 0) return paidUsage;
        if (station == ProcessingStation.ELECTROLYZER || station.coolingTower() && recipe.free()) {
            // Do not create an energy-positive loop with the hydrogen fuel cell.
            long total = (long) recipe.energy() * recipe.time();
            return total / duration + (total % duration == 0 ? 0 : 1);
        }
        return (long) recipe.energy() * (overclocked() ? OVERCLOCK_POWER : 1);
    }
    private boolean hasPaidWork() { return progress > 0 || kilnPaidFe > 0; }
    private void resetProgress() { progress = 0; kilnPaidFe = 0; paidDuration = 0; paidUsage = -1; }
    int state() { return state; }

    static List<RecipeHolder<ProcessingMachineRecipe>> massRecipes(Level level, ProcessingStation station) {
        return index(level).recipes().get(station).stream().filter(r -> r.value().mass().isPresent())
                .sorted(Comparator.comparing(RecipeHolder::id)).toList();
    }

    private RecipeHolder<ProcessingMachineRecipe> massRecipe(Index index) {
        if (massMode == null || station != ProcessingStation.COMPRESSOR) return null;
        for (var candidate : index.recipes().get(station)) {
            if (candidate.id().equals(massMode) && candidate.value().mass().isPresent()) return candidate;
        }
        return null;
    }

    private boolean hasFreeSwitch() {
        return station.coolingTower() && towerHeight > 0 && lastIndex != null && lastIndex.towerHasFree();
    }

    boolean toggleMakeFree() {
        if (!hasFreeSwitch() || level == null || level.isClientSide || !index(level).towerHasFree()) return false;
        makeFree = !makeFree;
        // RC1 reselects on the next tick. Keep paid work only if the same recipe still wins.
        dirty = true;
        setChanged();
        return true;
    }

    boolean togglePower() {
        if (!station.supportsPowerSwitch() || level == null || level.isClientSide) return false;
        // OFF is both the processing gate and the existing menu's synchronized status.
        state = state == OFF ? IDLE : OFF;
        // Recheck even a short pause before spending another tick on a potentially dismantled tower.
        if (station.coolingTower() && state != OFF) nextStructureCheck = Long.MIN_VALUE;
        setChanged();
        return true;
    }

    boolean cycleMassMode() {
        if (station != ProcessingStation.COMPRESSOR || level == null || level.isClientSide) return false;
        var modes = massRecipes(level, station);
        if (modes.isEmpty() && massMode == null) return false;
        var next = modes.stream().map(RecipeHolder::id)
                .filter(id -> massMode == null || id.compareTo(massMode) > 0).findFirst().orElse(null);
        massMode = next;
        // Like NeoForge, let select() invalidate paid work on the next enabled tick.
        // Cycling back while paused has not started a different recipe.
        dirty = true;
        setChanged();
        return true;
    }

    private double availableMass(RecipeHolder<ProcessingMachineRecipe> selected) {
        return selected != null && selected.value().mass().orElseThrow().metalOnly() ? metalMass : mass;
    }

    private void absorbMass(ProcessingMachineRecipe.MassPart need) {
        ItemStack input = slots.getItem(0);
        boolean metal = need.metalOnly();
        double have = metal ? metalMass : mass;
        if (input.isEmpty() || have >= need.amount() || metal && !input.is(MassValues.METAL_CORE)) return;
        double value = MassValues.INSTANCE.massOf(input);
        if (value <= 0) return;
        int taken = 0;
        while (taken < Math.min(input.getCount(), 8) && have < need.amount()) {
            have += value;
            taken++;
        }
        if (taken > 0) {
            if (metal) {
                metalMass = have;
            } else {
                mass = have;
                massSources.add(BuiltInRegistries.ITEM.getKey(input.getItem()));
            }
            slots.setItem(0, input.copyWithCount(input.getCount() - taken));
        }
    }

    private void process(Index index) {
        var selectedMass = massRecipe(index);
        if (selectedMass != null) absorbMass(selectedMass.value().mass().orElseThrow());
        else if (massMode != null) {
            massMode = null;
            dirty = true;
            setChanged();
        }
        if (dirty || lastIndex != index) {
            var paid = lastIndex != null && lastIndex != index && hasPaidWork() && active != null ? active.value() : null;
            dirty = false;
            lastIndex = index;
            select(index.recipes().get(station), selectedMass, paid);
        }
        if (active == null) {
            state = IDLE;
            return;
        }
        if (!canFitItems(result, byproduct) || !canFitProducts(active.value()) || !canReturnAssemblySpent(inputPlan)) {
            state = OUTPUT_FULL;
            return;
        }
        ProcessingMachineRecipe recipe = active.value();
        int duration = duration(recipe);
        // Switching to a higher tier may already cover the new duration with paid ticks.
        long usage = progress >= duration && assemblyPayment(inputPlan) > 0 ? 0 : usage(recipe, duration);
        long cost = usage;
        int advance = 1;
        int remainder = 0;
        if (station == ProcessingStation.KILN && usage > 0 && usage <= capacity()) {
            // RC1 caps each payment at one rated tick and at the remaining recipe debt.
            long due = (long) (duration - progress) * usage - kilnPaidFe;
            cost = Math.min(Math.min(stored, usage), due);
            long paid = kilnPaidFe + cost;
            advance = (int) (paid / usage);
            remainder = (int) (paid % usage);
        }
        if (stored < cost || usage > 0 && cost == 0) {
            state = NO_POWER;
            return;
        }
        boolean finishing = progress + advance >= duration;
        if (finishing && recipe.minSize() > 0) {
            // Recheck a tall-tower recipe if the player removed the upper section this tick.
            refreshTowerHeight();
            if (towerHeight < recipe.minSize()) {
                state = towerHeight == 0 ? UNFORMED : IDLE;
                return;
            }
        }
        if (finishing && (!recipe.fluidIngredients().isEmpty() || !recipe.fluidResults().isEmpty())) {
            try (Transaction tx = Transaction.openOuter()) {
                if (!payFluids(recipe, tx)) {
                    dirty = true;
                    state = IDLE;
                    return;
                }
                for (var product : recipe.fluidResults()) productTank(product).produce(product.droplets(), tx);
                tx.commit();
            }
        }
        state = RUNNING;
        stored -= (int) cost;
        paidDuration = duration;
        paidUsage = usage;
        kilnPaidFe = remainder;
        progress += advance;
        if (progress >= duration) {
            if (recipe.mass().isPresent()) {
                var need = recipe.mass().orElseThrow();
                if (need.metalOnly()) metalMass = Math.max(0, metalMass - need.amount());
                else mass = Math.max(0, mass - need.amount());
                massSources.clear();
                dirty = true;
            }
            int catalystPayment = assemblyPayment(inputPlan);
            if (catalystPayment > 0) {
                if (!assemblyMagazine.consume(catalystPayment, slots, station.catalystSlot()))
                    throw new IllegalStateException("Previously validated assembly catalyst became unpayable");
                assemblyMagazine.flush(this::returnAssemblyCatalyst);
            }
            for (int i = 0; i < outputSlot(); i++) {
                int count = inputPlan.consumed()[i], uses = inputPlan.uses()[i];
                if (count > 0) {
                    ItemStack stack = slots.getItem(i);
                    slots.setItem(i, stack.copyWithCount(stack.getCount() - count));
                } else if (uses > 0) {
                    var stack = slots.getItem(i);
                    var used = station.coolingTower() ? ControlUnitItem.spend(stack, uses)
                            : EntanglementSynthesizer.isFragment(stack) ? EntanglementSynthesizer.spendFragment(stack, uses)
                            : LaserCooler.isTrap(stack) ? LaserCooler.spendTrap(stack, uses)
                            : RuinCaches.spendLog(stack, uses);
                    slots.setItem(i, used);
                    if (slots.exhausted(used)) slots.pendingReturns.set(i);
                }
            }
            if (station.laserCooler() && inputPlan.consumed()[outputSlot()] > 0) {
                // A Bose job can consume the entire loaded original. A spent casing is an ordinary material input.
                loadedCatalyst = ItemStack.EMPTY;
            }
            if (!result.isEmpty()) putOutput(outputSlot(), result);
            if (!byproduct.isEmpty()) putOutput(outputSlot() + 1, byproduct);
            flushReturns();
            resetProgress();
        }
        setChanged();
    }

    // Reload creates fresh ItemStacks, so record equality cannot identify the same recipe.
    private boolean sameRecipe(ProcessingMachineRecipe before, ProcessingMachineRecipe after) {
        var ops = level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        var codec = SinguloFabric.MACHINE_SERIALIZER.codec().codec();
        var old = codec.encodeStart(ops, before).result();
        return old.isPresent() && old.equals(codec.encodeStart(ops, after).result());
    }

    private void select(List<RecipeHolder<ProcessingMachineRecipe>> recipes, RecipeHolder<ProcessingMachineRecipe> selectedMass,
                        ProcessingMachineRecipe paid) {
        var inputs = new ArrayList<ItemStack>(outputSlot());
        for (int i = 0; i < outputSlot(); i++)
            inputs.add(slots.pendingReturns.get(i) ? ItemStack.EMPTY : slots.getItem(i));
        if (station.laserCooler()) inputs.add(loadedCatalyst);
        if (station.assembly()) inputs.add(assemblyMagazine.pooled(slots, station.catalystSlot()));
        var input = new ProcessingMachineRecipe.Input(inputs, station.coolingTower() ? feedAmount(WATER) : waterAmount(),
                nitrogenAmount(), availableMass(selectedMass), heliumAmount(), heliumGasAmount(), station.coolingTower() ? feedAmount(LAVA) : 0);
        active = null;
        for (var candidate : selectedMass == null ? recipes : List.of(selectedMass)) {
            if (selectedMass == null && candidate.value().mass().isPresent() || candidate.value().minSize() > towerHeight) continue;
            if (!makeFree && candidate.value().free()) continue;
            var plan = candidate.value().plan(input);
            if (plan == null) continue;
            ItemStack output = candidate.value().assemble(input, level.registryAccess());
            if (selectedMass != null && massSources.size() >= 3 && output.is(SinguloFabric.COMPRESSED_BLOCK_1.asItem())) {
                output.set(SinguloFabric.MIXED_SOURCE, true);
            }
            boolean fits = canFitItems(output, candidate.value().byproduct()) && canFitProducts(candidate.value()) && canReturnAssemblySpent(plan);
            if (active == null || fits) {
                active = candidate;
                inputPlan = plan;
                result = output;
                byproduct = candidate.value().byproduct();
            }
            if (fits) break;
        }
        var next = active == null ? null : active.id();
        if (next == null || !next.equals(recipeId) || paid != null && !sameRecipe(paid, active.value())) {
            if (hasPaidWork()) setChanged();
            resetProgress();
        } else {
            int limit = assemblyPayment(inputPlan) > 0 ? active.value().time() : duration(active.value());
            progress = Math.clamp(progress, 0, limit - 1);
        }
        recipeId = next;
    }

    /** Reserve every actual input in the same transaction, including the tower's internal nitrogen store. */
    private boolean payFluids(ProcessingMachineRecipe recipe, TransactionContext tx) {
        for (var ingredient : recipe.fluidIngredients()) {
            var tank = switch (ingredient.fluid()) {
                case "singulo:liquid_helium" -> liquidHelium;
                case "singulo:helium" -> heliumGas;
                case "singulo:liquid_nitrogen" -> nitrogen;
                case "minecraft:water" -> station.coolingTower() ? heliumGas : water;
                case "minecraft:lava" -> station.coolingTower() ? heliumGas : null;
                case "singulo:oxygen" -> water;
                default -> null;
            };
            if (tank == null || !tank.consume(switch (ingredient.fluid()) {
                case "minecraft:water" -> WATER;
                case "minecraft:lava" -> LAVA;
                default -> tank.accepted;
            }, ingredient.droplets(), tx)) return false;
        }
        return true;
    }

    private ProcessTank productTank(ProcessingMachineRecipe.FluidProduct product) {
        return switch (product.id()) {
            case "singulo:liquid_nitrogen" -> nitrogen;
            case "singulo:liquid_helium" -> liquidHelium;
            case "singulo:helium" -> heliumGas;
            case "singulo:hydrogen" -> hydrogen;
            case "singulo:oxygen" -> oxygenProduct;
            default -> null;
        };
    }

    private boolean canFitProducts(ProcessingMachineRecipe recipe) {
        for (var product : recipe.fluidResults()) {
            var tank = productTank(product);
            if (tank == null || product.droplets() > WATER_CAPACITY - tank.getAmount()) return false;
        }
        return true;
    }

    private int assemblyPayment(ProcessingMachineRecipe.Plan plan) {
        return station.assembly() && plan.uses().length > outputSlot() ? plan.uses()[outputSlot()] : 0;
    }

    private boolean canReturnAssemblySpent(ProcessingMachineRecipe.Plan plan) {
        int payment = assemblyPayment(plan);
        if (payment == 0) return true;
        var spent = assemblyMagazine.spentBy(payment, slots, station.catalystSlot());
        return spent.isEmpty() || canFit(station.spentSlot(), spent);
    }

    private ItemStack returnAssemblyCatalyst(ItemStack stack) {
        int slot = stack.getItem() instanceof PortCatalystItem ? outputSlot() : station.spentSlot();
        ItemStack present = slots.getItem(slot);
        if (!present.isEmpty() && !ItemStack.isSameItemSameComponents(present, stack)) return stack;
        int moved = Math.min(stack.getCount(), stack.getMaxStackSize() - present.getCount());
        if (moved <= 0) return stack;
        putOutput(slot, stack.copyWithCount(moved));
        return stack.copyWithCount(stack.getCount() - moved);
    }

    // The archive and tower each have one output. Products take priority over spent originals.
    private void flushReturns() {
        for (int i = slots.pendingReturns.nextSetBit(0); i >= 0; i = slots.pendingReturns.nextSetBit(i + 1)) {
            var item = slots.getItem(i);
            if (item.isEmpty()) slots.pendingReturns.clear(i);
            else if (canFit(outputSlot(), item)) {
                slots.setItem(i, ItemStack.EMPTY);
                putOutput(outputSlot(), item);
            }
        }
    }

    private void putOutput(int slot, ItemStack output) {
        slots.setItem(slot, output.copyWithCount(slots.getItem(slot).getCount() + output.getCount()));
    }

    private boolean canFitItems(ItemStack output, ItemStack secondary) {
        int outputs = station.outputCount();
        return (output.isEmpty() || outputs > 0 && canFit(outputSlot(), output))
                && (secondary.isEmpty() || outputs > 1 && canFit(outputSlot() + 1, secondary));
    }

    private boolean canFit(int slot, ItemStack output) {
        ItemStack present = slots.getItem(slot);
        return (present.isEmpty() || ItemStack.isSameItemSameComponents(present, output))
                && output.getCount() <= output.getMaxStackSize() - present.getCount();
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        var stacks = NonNullList.withSize(station.slots(), ItemStack.EMPTY);
        for (int i = 0; i < station.slots(); i++) stacks.set(i, slots.getItem(i));
        tag.put("items", ContainerHelper.saveAllItems(new CompoundTag(), stacks, registries));
        if (!slots.pendingReturns.isEmpty()) tag.putIntArray("pending_returns", slots.pendingReturns.stream().toArray());
        tag.putIntArray("slot_layout", new int[]{outputSlot(), station.outputCount()});
        tag.putInt("energy", stored);
        if (station.supportsPowerSwitch()) tag.putBoolean("enabled", state != OFF);
        if (station.coolingTower()) tag.putBoolean("make_free", makeFree);
        if (water != null) tag.putLong(station == ProcessingStation.KILN ? "oxygen_input_droplets" : "water_droplets", waterAmount());
        if (hydrogen != null) {
            tag.putLong("hydrogen_droplets", hydrogen.getAmount());
            tag.putLong("oxygen_droplets", oxygenProduct.getAmount());
        }
        if (station == ProcessingStation.COMPRESSOR) {
            if (massMode != null) tag.putString("mass_recipe", massMode.toString());
            tag.putDouble("mass", mass);
            tag.putDouble("metal_mass", metalMass);
            if (!massSources.isEmpty()) {
                var sources = new ListTag();
                massSources.stream().sorted().forEach(id -> sources.add(StringTag.valueOf(id.toString())));
                tag.put("mass_sources", sources);
            }
        }
        if (nitrogen != null) tag.putLong("nitrogen_droplets", nitrogen.getAmount());
        if (liquidHelium != null) tag.putLong("liquid_helium_droplets", liquidHelium.getAmount());
        if (heliumGas != null) tag.putLong("helium_gas_droplets", heliumGasAmount());
        if (station.coolingTower()) {
            tag.putLong("tower_feed_water_droplets", feedAmount(WATER));
            tag.putLong("tower_feed_lava_droplets", feedAmount(LAVA));
        }
        if (station.assembly()) tag.put("magazine", assemblyMagazine.save(registries));
        if (station.laserCooler() && !loadedCatalyst.isEmpty()) {
            var magazine = new CompoundTag();
            magazine.put("loaded", loadedCatalyst.save(registries));
            tag.put("magazine", magazine);
        }
        tag.putInt("progress", progress);
        if (kilnPaidFe > 0) tag.putDouble("work_fraction", (double) kilnPaidFe / paidUsage);
        if (paidDuration > 0) {
            tag.putInt("paid_duration", paidDuration);
            tag.putLong("paid_usage", paidUsage);
        }
        if (recipeId != null) tag.putString("recipe", recipeId.toString());
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        var stacks = NonNullList.withSize(station.slots(), ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag.getCompound("items"), stacks, registries);
        for (int i = 0; i < station.slots(); i++) slots.setItem(i, stacks.get(i));
        slots.pendingReturns.clear();
        for (int i : tag.getIntArray("pending_returns")) {
            if (i >= 0 && i < outputSlot() && slots.exhausted(slots.getItem(i))) slots.pendingReturns.set(i);
        }
        // As in NeoForge, removing a rail upgrade blocks further input until the surplus is spent.
        int savedLimit = station == ProcessingStation.COMPRESSOR || station.laserMenu() ? ProcessingStation.MK1_CAPACITY : capacity();
        stored = Math.clamp(tag.getInt("energy"), 0, savedLimit);
        if (water != null) {
            water.restore(tag.getLong(station == ProcessingStation.KILN ? "oxygen_input_droplets" : "water_droplets"));
        }
        if (hydrogen != null) {
            hydrogen.restore(tag.getLong("hydrogen_droplets"));
            oxygenProduct.restore(tag.getLong("oxygen_droplets"));
        }
        if (station == ProcessingStation.COMPRESSOR) {
            massMode = ResourceLocation.tryParse(tag.getString("mass_recipe"));
            double value = tag.getDouble("mass");
            mass = Double.isFinite(value) ? Math.clamp(value, 0, 2e9) : 0;
            double metal = tag.getDouble("metal_mass"); // Missing in earlier Fabric saves, defaults to zero.
            metalMass = Double.isFinite(metal) ? Math.clamp(metal, 0, 2e9) : 0;
            massSources.clear();
            if (mass > 0) for (Tag source : tag.getList("mass_sources", Tag.TAG_STRING)) {
                var id = ResourceLocation.tryParse(source.getAsString());
                if (id != null) massSources.add(id);
            }
        }
        if (nitrogen != null) nitrogen.restore(tag.getLong("nitrogen_droplets"));
        if (liquidHelium != null) liquidHelium.restore(tag.getLong("liquid_helium_droplets"));
        if (heliumGas != null) {
            long gas = tag.getLong("helium_gas_droplets");
            long feedWater = station.coolingTower() ? tag.getLong("tower_feed_water_droplets") : 0;
            long feedLava = station.coolingTower() ? tag.getLong("tower_feed_lava_droplets") : 0;
            if (gas > 0) heliumGas.restore(gas);
            else if (feedWater > 0) heliumGas.restore(feedWater, WATER);
            else if (feedLava > 0) heliumGas.restore(feedLava, LAVA);
            else heliumGas.restore(0);
        }
        if (station.assembly()) assemblyMagazine.load(tag.getCompound("magazine"), registries);
        loadedCatalyst = station.laserCooler()
                ? ItemStack.parse(registries, tag.getCompound("magazine").getCompound("loaded"))
                        .filter(LaserCooler::activeMuon).map(item -> item.copyWithCount(1)).orElse(ItemStack.EMPTY)
                : ItemStack.EMPTY;
        nextStructureCheck = Long.MIN_VALUE;
        towerHeight = 0;
        makeFree = !station.coolingTower() || !tag.contains("make_free") || tag.getBoolean("make_free");
        progress = Math.max(0, tag.getInt("progress"));
        kilnPaidFe = 0;
        if (station == ProcessingStation.KILN && tag.getInt("paid_duration") > 0) {
            double fraction = tag.getDouble("work_fraction");
            long rate = tag.getLong("paid_usage");
            if (rate > 0 && rate <= capacity() && fraction > 0 && fraction < 1) {
                kilnPaidFe = Math.min((int) rate - 1, (int) (fraction * rate + 1.0e-6));
            }
        }
        paidDuration = hasPaidWork() ? Math.max(0, tag.getInt("paid_duration")) : 0;
        recipeId = tag.contains("recipe") ? ResourceLocation.tryParse(tag.getString("recipe")) : null;
        paidUsage = paidDuration > 0 && tag.contains("paid_usage") ? Math.max(0, tag.getLong("paid_usage")) : -1;
        received = 0;
        receiptTick = Long.MIN_VALUE;
        state = station.supportsPowerSwitch() && tag.contains("enabled") && !tag.getBoolean("enabled")
                ? OFF : IDLE;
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

    private int catalystDisplay(int word) {
        if (word == ProcessingMachineMenu.NITROGEN_MB) return mb(nitrogen);
        if (word == ProcessingMachineMenu.HELIUM_MB) return mb(liquidHelium);
        var loaded = loadedCatalyst();
        if (word == ProcessingMachineMenu.LOADED_ITEM)
            return loaded.isEmpty() ? -1 : BuiltInRegistries.ITEM.getId(loaded.getItem());
        if (!(loaded.getItem() instanceof PortCatalystItem catalyst)) return 0;
        var data = catalyst.data(loaded);
        return word == ProcessingMachineMenu.LOADED_USES ? data.remaining()
                : Math.round(1000F * data.remaining() / Math.max(1, data.max()));
    }

    @Override public AbstractContainerMenu createMenu(int id, Inventory playerInventory, Player player) {
        return new ProcessingMachineMenu(id, playerInventory, worldPosition, station, this, slots, SyncedInts.server(ProcessingMachineMenu.COUNT, i ->
                (station.laserMenu() && i >= ProcessingMachineMenu.WATER_MB && i != ProcessingMachineMenu.POWER_USAGE
                        || station.assembly() && i >= ProcessingMachineMenu.LOADED_ITEM && i <= ProcessingMachineMenu.LOADED_USES)
                        ? catalystDisplay(i) : switch (i) {
            case ProcessingMachineMenu.ENERGY -> stored;
            case ProcessingMachineMenu.PROGRESS -> progress;
            case ProcessingMachineMenu.DURATION -> state == OFF ? paidDuration : active == null ? 0 : duration(active.value());
            case ProcessingMachineMenu.STATUS -> state;
            case ProcessingMachineMenu.WATER_MB -> mb(water);
            case ProcessingMachineMenu.HYDROGEN_MB -> {
                if (station != ProcessingStation.KILN && station != ProcessingStation.COMPRESSOR && !station.laserMenu())
                    yield mb(nitrogen != null ? nitrogen : hydrogen);
                yield state == OFF || active == null ? 0 : (int) Math.min(Integer.MAX_VALUE, usage(active.value(), duration(active.value())));
            }
            case ProcessingMachineMenu.OXYGEN_MB -> mb(station == ProcessingStation.COMPRESSOR ? heliumGas : oxygenProduct);
            case ProcessingMachineMenu.MASS -> (int) Math.clamp(Math.round(availableMass(displayedMassRecipe()) * 100), 0, Integer.MAX_VALUE);
            case ProcessingMachineMenu.MASS_TARGET -> station.coolingTower()
                    ? (hasFreeSwitch() ? ProcessingMachineMenu.HAS_FREE : 0) | (makeFree ? ProcessingMachineMenu.MAKE_FREE : 0)
                    : massTargetDisplay();
            case ProcessingMachineMenu.MASS_OUTPUT -> massOutputDisplay();
            default -> 0;
        }));
    }

    /** Fixed-fluid tank with asymmetric public ports and transactional internal changes. */
    private final class ProcessTank extends SingleFluidStorage {
        private final FluidVariant accepted;
        private final boolean input;
        private final List<FluidVariant> alternateInputs;
        ProcessTank(FluidVariant accepted, boolean input, FluidVariant... alternateInputs) {
            this.accepted = accepted;
            this.input = input;
            this.alternateInputs = List.of(alternateInputs);
        }
        @Override protected long getCapacity(FluidVariant variant) { return WATER_CAPACITY; }
        @Override protected boolean canInsert(FluidVariant variant) { return input && (accepted.equals(variant) || alternateInputs.contains(variant)); }
        @Override protected boolean canExtract(FluidVariant variant) { return !input; }
        @Override public boolean supportsInsertion() { return input; }
        @Override public boolean supportsExtraction() { return !input; }

        void restore(long saved) { restore(saved, accepted); }

        void restore(long saved, FluidVariant savedKind) {
            amount = Math.clamp(saved, 0, WATER_CAPACITY);
            variant = amount == 0 ? FluidVariant.blank() : savedKind;
        }

        void produce(long droplets, TransactionContext tx) {
            updateSnapshots(tx);
            variant = accepted;
            amount += droplets;
        }

        boolean consume(FluidVariant expected, long required, TransactionContext tx) {
            if (required > amount || !expected.equals(variant)) return false;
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
            long accepted = Math.min(maximum, Math.min(Math.max(0, capacity() - stored), station.receiveRate() - used));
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
        @Override public long getCapacity() { return capacity(); }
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
        private final boolean assembly;
        private final int upgrade;
        private final int outputs;
        private final ProcessingStation station;
        private final int[] sided;
        private final BitSet pendingReturns = new BitSet(0);
        Slots(ProcessingStation station, ProcessingMachine owner) {
            super(station.slots());
            this.owner = owner;
            this.station = station;
            this.output = station.outputSlot();
            this.assembly = station.assembly();
            this.upgrade = station.upgradeSlot();
            this.outputs = station.outputCount();
            this.sided = new int[upgrade + (assembly ? 2 : 0)];
            for (int i = 0; i < upgrade; i++) sided[i] = i;
            if (assembly) {
                sided[upgrade] = station.catalystSlot();
                sided[upgrade + 1] = station.spentSlot();
            }
        }

        // Only the last use creates a return. Inserting the very same item for repair must not.
        private boolean exhausted(ItemStack stack) {
            if (stack.getCount() != 1 || !(archiveOriginal(stack)
                    || station.coolingTower() && stack.is(SinguloFabric.DEGRADED_CONTROL_UNIT))) return false;
            var data = stack.get(SinguloFabric.USES);
            return data != null && data.remaining() == 0;
        }

        boolean returning(int slot) { return pendingReturns.get(slot); }

        @Override public void setItem(int slot, ItemStack stack) {
            if (returning(slot) && !Transaction.isOpen()) pendingReturns.clear(slot);
            super.setItem(slot, stack);
        }

        @Override public ItemStack removeItemNoUpdate(int slot) {
            var taken = super.removeItemNoUpdate(slot);
            if (!taken.isEmpty()) pendingReturns.clear(slot);
            return taken;
        }

        boolean archiveOriginal(ItemStack stack) {
            return station == ProcessingStation.ARCHIVE_TERMINAL
                    && (stack.is(RuinCaches.OBSERVATION_LOG) || EntanglementSynthesizer.isFragment(stack));
        }

        Storage<ItemVariant> itemPort(Direction side) {
            var port = InventoryStorage.of(this, side);
            if (station != ProcessingStation.ARCHIVE_TERMINAL) return port;
            // Limit incoming transfers only. Old saves can still contain full stacks.
            return new FilteringStorage<>(port) {
                @Override public long insert(ItemVariant resource, long amount, TransactionContext tx) {
                    return super.insert(resource, archiveOriginal(resource.toStack()) ? Math.min(amount, 1) : amount, tx);
                }
            };
        }

        @Override public int[] getSlotsForFace(Direction side) { return sided.clone(); }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) {
            if (returning(slot)) return false;
            if (archiveOriginal(stack)) {
                // Shift-click and automation retry across every empty input. Leave room for the card.
                for (int i = 0; i < output; i++) if (getItem(i).is(stack.getItem())) return false;
            }
            if (slot == upgrade) return stack.is(SinguloFabric.OVERCLOCK_CHIP);
            if (slot == station.capacitySlot()) return station.acceptsCapacity(stack);
            if (assembly && slot == station.catalystSlot()) return PortCatalystMagazine.accepts(stack);
            if (station.laserCooler()) {
                if (slot == station.catalystSlot()) return LaserCooler.activeMuon(stack);
                if (stack.getItem() instanceof PortCatalystItem
                        || LaserCooler.isWornTrap(stack) && !LaserCooler.canRestoreTrap(stack)
                        || LaserCooler.isTrap(stack) && !LaserCooler.canSpendTrap(stack, 1)) return false;
            }
            return slot >= 0 && slot < output;
        }
        @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
            return slot != upgrade && slot != station.capacitySlot()
                    && (!assembly || slot == station.catalystSlot()) && canPlaceItem(slot, stack);
        }
        @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
            return returning(slot) || slot >= output && slot - output < outputs || assembly && slot == station.spentSlot()
                    || station.laserCooler() && slot < output && LaserCooler.isWornTrap(stack);
        }
        @Override public void setChanged() {
            // InventoryStorage edits the slot speculatively and marks it changed again on final
            // commit. A simulated or aborted extraction must not erase the return marker.
            if (!pendingReturns.isEmpty() && (!Transaction.isOpen() || Transaction.getLifecycle() == Transaction.Lifecycle.OUTER_CLOSING)) {
                for (int i = pendingReturns.nextSetBit(0); i >= 0; i = pendingReturns.nextSetBit(i + 1)) {
                    if (getItem(i).isEmpty()) pendingReturns.clear(i);
                }
            }
            super.setChanged();
            if (owner != null) {
                owner.dirty = true;
                owner.setChanged();
            }
        }
    }
}
