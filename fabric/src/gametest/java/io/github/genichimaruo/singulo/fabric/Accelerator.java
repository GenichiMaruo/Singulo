package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.SinguloItem;
import java.math.BigInteger;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.function.DoubleSupplier;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.SingleFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.BlockHitResult;
import team.reborn.energy.api.EnergyStorage;

/** RC1 default-profile collision path. Only the disposable server and UI probes register this machine. */
final class Accelerator extends BlockEntity implements AcceleratorPort.Host {
    static final int MIN = 8, MAX = 32;
    static final int UPGRADE = 4, BUFFER = 5;
    private static final List<ResourceLocation> COLLISIONS = List.of("gold_ingot_from_bismuth", "nihonium", "muon_bundle")
            .stream().map(name -> SinguloFabric.id("particle_accelerator/" + name)).toList();
    static Block controller, tube, magnet;
    static Item monopole, upgrade;
    static BlockEntityType<Accelerator> type;

    static void register() {
        tube = registerBlock("accelerator_tube", new Part());
        magnet = registerBlock("accelerator_focusing_magnet", new Part());
        controller = registerBlock("accelerator_controller", new Controller());
        monopole = Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("magnetic_monopole"),
                new SinguloItem(new Item.Properties(), 2, false));
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, SinguloFabric.id("accelerator_controller"),
                FabricBlockEntityTypeBuilder.create(Accelerator::new, controller).build());
        upgrade = Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("monopole_upgrade"),
                new SinguloItem(new Item.Properties(), 2, false));
        AcceleratorRates.register();
        AcceleratorPort.register();
        AcceleratorMenu.register();
        ProcessingMachineRecipe.acceptsCollision = Accelerator::supported;
        EnergyStorage.SIDED.registerForBlockEntity((be, face) -> be.power, type);
        FluidStorage.SIDED.registerForBlockEntity((be, face) -> be.tank, type);
        ItemStorage.SIDED.registerForBlockEntity((be, face) -> face == null ? null : InventoryStorage.of(be.slots, face), type);
    }

    private static boolean supported(ProcessingMachineRecipe r) {
        if (r.result().getCount() != 1 || !r.byproduct().isEmpty() || !r.fluidResults().isEmpty()
                || r.restore().isPresent() || r.mass().isPresent() || !r.shape().isEmpty() || r.priority() != 0) return false;
        if (r.stage() == 2) return r.minSize() == 0 && r.ingredients().isEmpty()
                && r.result().is(CosmicMuonCollector.BUNDLE) && r.time() == 80 && r.energy() == 300
                && r.fluidIngredients().equals(List.of(new ProcessingMachineRecipe.FluidInput("singulo:hydrogen", 50)));
        if (r.stage() != 3 || !r.fluidIngredients().isEmpty() || r.ingredients().size() != 2
                || r.ingredients().stream().anyMatch(part -> part.count() != 1 || part.uses() != 0 || part.tier() != 0))
            return false;
        return r.minSize() == 16 && r.result().is(HawkingAssembly.RAW) && r.time() == 400 && r.energy() == 600
                || r.minSize() == 0 && r.result().is(net.minecraft.world.item.Items.GOLD_INGOT)
                && r.time() == 200 && r.energy() == 400;
    }

    static Block registerBlock(String name, Block block) {
        var id = SinguloFabric.id(name);
        Registry.register(BuiltInRegistries.BLOCK, id, block);
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, new Item.Properties()));
        return block;
    }

    private static class Part extends Block {
        Part() { super(Properties.of().strength(3.5F, 6).requiresCorrectToolForDrops()); }
        @Override protected void onPlace(BlockState state, Level world, BlockPos pos, BlockState old, boolean moving) {
            super.onPlace(state, world, pos, old, moving);
            if (!world.isClientSide && !old.is(this)) invalidate(world, pos);
        }
        @Override protected void onRemove(BlockState state, Level world, BlockPos pos, BlockState next, boolean moving) {
            if (!world.isClientSide && !next.is(this)) invalidate(world, pos);
            super.onRemove(state, world, pos, next, moving);
        }
    }

    private static final class Controller extends Part implements EntityBlock {
        @Override protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos,
                                                               Player player, BlockHitResult hit) {
            return AcceleratorMenu.open(world, pos, player);
        }
        Controller() { registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(BlockStateProperties.LIT);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            var world = context.getLevel();
            var pos = context.getClickedPos();
            for (var dir : Direction.Plane.HORIZONTAL) {
                var ring = inspect(world, pos.relative(dir), pos);
                if (ring != null && ring.conflict()) return null;
            }
            return defaultBlockState();
        }
        @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new Accelerator(p, s); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return !l.isClientSide && type.equals(t) ? (world, p, state, be) -> ((Accelerator) be).tick() : null;
        }
        @Override protected void onRemove(BlockState s, Level world, BlockPos p, BlockState next, boolean moving) {
            if (!world.isClientSide && !next.is(this) && world.getBlockEntity(p) instanceof Accelerator be)
                Containers.dropContents(world, p, be.slots);
            super.onRemove(s, world, p, next, moving);
        }
    }

    private static boolean track(BlockState s) { return s.is(tube) || s.is(magnet); }

    // Start from the changed cell even after removal. Also catches controllers inside the square.
    private static void invalidate(Level world, BlockPos start) {
        var seen = new HashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        queue.add(start.immutable());
        seen.add(start);
        while (!queue.isEmpty() && seen.size() <= 4 * (MAX - 1) + 1) {
            var p = queue.remove();
            for (var d : Direction.Plane.HORIZONTAL) {
                var n = p.relative(d);
                if (!world.hasChunkAt(n)) continue;
                var state = world.getBlockState(n);
                if (track(state) && seen.add(n)) queue.add(n);
                if (state.is(controller) && world.getBlockEntity(n) instanceof Accelerator be) be.invalidateRing();
            }
        }
    }

    private record Ring(BoundingBox bounds, boolean conflict) {
        int side() { return bounds.getXSpan(); }
        boolean loaded(Level world) {
            int x = bounds.minX(), z = bounds.minZ(), u = bounds.maxX(), v = bounds.maxZ();
            return world.hasChunksAt(x, z - 1, u, z + 1) && world.hasChunksAt(x, v - 1, u, v + 1)
                    && world.hasChunksAt(x - 1, z, x + 1, v) && world.hasChunksAt(u - 1, z, u + 1, v);
        }
    }

    // Only horizontal neighbours participate. A missing chunk is not an empty stretch of track.
    private static Ring inspect(Level world, BlockPos start, BlockPos self) {
        if (!world.hasChunkAt(start) || !track(world.getBlockState(start))) return null;
        var parts = new HashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        parts.add(start);
        queue.add(start);
        boolean conflict = false;
        while (!queue.isEmpty()) {
            var p = queue.remove();
            for (var d : Direction.Plane.HORIZONTAL) {
                var n = p.relative(d);
                if (!world.hasChunkAt(n)) return null;
                var state = world.getBlockState(n);
                if (state.is(controller) && !n.equals(self)) conflict = true;
                if (track(state) && parts.add(n)) {
                    if (parts.size() > 4 * (MAX - 1)) return null;
                    queue.add(n);
                }
            }
        }
        var box = BoundingBox.encapsulatingPositions(parts).orElseThrow();
        int side = box.getXSpan();
        if (side < MIN || side > MAX || side != box.getZSpan() || parts.size() != 4 * (side - 1)) return null;
        int magnets = 0;
        for (var p : parts) {
            boolean x = p.getX() == box.minX() || p.getX() == box.maxX();
            boolean z = p.getZ() == box.minZ() || p.getZ() == box.maxZ();
            if (!x && !z) return null;
            if (world.getBlockState(p).is(magnet)) magnets++;
            else if (x && z) return null;
        }
        return magnets >= side - 1 ? new Ring(box, conflict) : null;
    }

    private Ring findRing() {
        for (var dir : Direction.Plane.HORIZONTAL) {
            var found = inspect(level, worldPosition.relative(dir), worldPosition);
            if (found != null && !found.conflict()) {
                toRing = dir;
                return found;
            }
        }
        return null;
    }

    // The GUI probe has no collector or terrain machinery. Only the server test mod installs this.
    interface Exterior {
        void inspect(Accelerator owner, BoundingBox bounds, AcceleratorRates settings, boolean completed);
    }
    static java.util.function.Supplier<Exterior> exteriorFactory;
    final Exterior exterior = exteriorFactory == null ? null : exteriorFactory.get();

    private Direction toRing;
    private Ring ring;
    private boolean enabled = true;
    private int status, usage, shownDuration;
    // Transient RC1 display samples. They never contribute to payment or saved work.
    private int lastPayment;
    private double estimatedSpeed;
    private long nextCheck;
    private ResourceLocation recipe;
    // The saved fraction is credit / (duration * unitsPerTick). Under an explicit zero
    // price credit counts completed ticks, never invented FE.
    private long credit;
    private int workRate, duration, stored, received;
    private long receiptTick = Long.MIN_VALUE;
    final Slots slots = new Slots();
    private final Power power = new Power();
    private final Hydrogen tank = new Hydrogen();

    Accelerator(BlockPos pos, BlockState state) { super(type, pos, state); }
    int side() { return ring == null ? 0 : ring.side(); }

    void invalidateRing() { nextCheck = 0; }

    @Override public boolean acceptsPort(BlockPos p) {
        return !isRemoved() && nextCheck != 0 && ring != null && ring.loaded(level)
                && (worldPosition.relative(toRing.getClockWise()).equals(p)
                || worldPosition.relative(toRing.getCounterClockWise()).equals(p));
    }

    private void connect(Direction side) {
        var p = worldPosition.relative(side);
        if (level.hasChunkAt(p) && level.getBlockEntity(p) instanceof AcceleratorPort port) port.link(worldPosition);
    }

    @Override public boolean hasPortOutput() { return !slots.getItem(2).isEmpty() || !slots.getItem(3).isEmpty(); }
    @Override public EnergyStorage powerPort() { return power; }
    @Override public Storage<FluidVariant> fluidPort() { return tank; }
    @Override public Storage<ItemVariant> itemPort() { return InventoryStorage.of(slots, Direction.UP); }

    @Override public Component getDisplayName() { return getBlockState().getBlock().getName(); }
    @Override public BlockPos getScreenOpeningData(ServerPlayer player) { return worldPosition; }
    @Override public AcceleratorMenu createMenu(int id, Inventory inventory, Player player) {
        return AcceleratorMenu.at(id, player, worldPosition);
    }

    void togglePower() {
        enabled = !enabled;
        setChanged();
    }

    private AcceleratorRates rates() {
        return AcceleratorRates.current(level == null ? null : level.getServer());
    }

    private int capacity() { return rates().capacity(slots.getItem(BUFFER).is(SinguloFabric.CAPACITY_UPGRADE_1)); }

    static boolean acceptsUpgrade(ItemStack stack) {
        return stack.is(upgrade) || stack.is(SinguloFabric.OVERCLOCK_CHIP);
    }

    private double speed() {
        return usage > 0 ? (double) lastPayment / usage : status == ProcessingMachine.RUNNING ? 1 : 0;
    }

    private int unitsPerTick() { return Math.max(1, workRate); }

    // Until another debit is possible keep the old payment basis (even across reload).
    // Swapping chips while stalled must not round away FE or advance the collision.
    private long converted(int ticks, int rate) {
        if (credit == 0 || duration == ticks && workRate == rate) return credit;
        long before = (long) duration * unitsPerTick();
        long after = (long) ticks * Math.max(1, rate);
        return BigInteger.valueOf(credit).multiply(BigInteger.valueOf(after))
                .divide(BigInteger.valueOf(before)).longValueExact();
    }

    private long displayedCredit() { return shownDuration == 0 ? credit : converted(shownDuration, usage); }
    private int displayedRate() { return shownDuration == 0 ? unitsPerTick() : Math.max(1, usage); }

    int menuValue(int word) {
        return switch (word) {
            case 0 -> (int) (displayedCredit() / displayedRate());
            case 1 -> shownDuration == 0 ? duration : shownDuration;
            case 2 -> stored;
            case 3 -> capacity();
            case 4 -> usage;
            case 5 -> status;
            case 9 -> side();
            case 10 -> (enabled ? 1 : 0) | 2; // make_free default, no material-free collision
            case 16 -> tank.getAmount() == 0 ? 0 : BuiltInRegistries.FLUID.getId(SinguloFabric.HYDROGEN) + 1;
            case 17 -> (int) (tank.getAmount() / (FluidConstants.BUCKET / 1000));
            // RC1 reserves 18 and 19 for side data even on multiblocks without side controls.
            case 20 -> lastPayment;
            case 21 -> Float.floatToRawIntBits((float) speed());
            case 22 -> Float.floatToRawIntBits((float) (displayedCredit() % displayedRate()) / displayedRate());
            case 23 -> estimatedSpeed <= 0 || recipe == null ? 0
                    : (int) Math.ceil((duration - (double) credit / unitsPerTick()) / (20 * estimatedSpeed));
            default -> 0;
        };
    }

    // Pre-upgrade Fabric wrote paid_fe and work_duration at these fixed collision rates.
    private static int legacyRate(ResourceLocation id) {
        return switch (id.getPath()) {
            case "particle_accelerator/gold_ingot_from_bismuth" -> 400;
            case "particle_accelerator/nihonium" -> 600;
            case "particle_accelerator/muon_bundle" -> 300;
            default -> -1;
        };
    }

    private void resetWork() {
        if (credit > 0) setChanged();
        recipe = null;
        credit = workRate = duration = 0;
        estimatedSpeed = 0;
    }

    void tick() { tick(rates(), level.random::nextDouble); }

    // The tests can exercise an exact draw and rate snapshot without changing other worlds.
    void tick(AcceleratorRates settings, DoubleSupplier roll) {
        if (isRemoved()) return;
        if (level.getGameTime() >= nextCheck || ring != null && !ring.loaded(level)) {
            ring = findRing();
            nextCheck = level.getGameTime() + 20;
            if (ring != null) {
                connect(toRing.getClockWise());
                connect(toRing.getCounterClockWise());
                if (enabled && exterior != null) exterior.inspect(this, ring.bounds(), settings, false);
            }
        }
        lastPayment = usage = shownDuration = 0;
        if (!enabled) status = ProcessingMachine.OFF;
        else if (ring == null) {
            resetWork();
            status = ProcessingMachine.UNFORMED;
        } else status = process(settings, roll);
        boolean active = status == ProcessingMachine.RUNNING;
        if (!active || recipe == null) estimatedSpeed = 0;
        else {
            double speed = speed();
            estimatedSpeed = estimatedSpeed == 0 ? speed : estimatedSpeed + (speed - estimatedSpeed) * 0.1;
        }
        var state = getBlockState();
        if (state.getValue(BlockStateProperties.LIT) != active)
            level.setBlock(worldPosition, state.setValue(BlockStateProperties.LIT, active), Block.UPDATE_ALL);
    }

    private int output(ItemStack result) {
        for (int i = 2; i < 4; i++) {
            var here = slots.getItem(i);
            if (here.isEmpty() || ItemStack.isSameItemSameComponents(here, result)
                    && here.getCount() + result.getCount() <= here.getMaxStackSize()) return i;
        }
        return -1;
    }

    private void put(int slot, ItemStack result) {
        slots.setItem(slot, result.copyWithCount(slots.getItem(slot).getCount() + result.getCount()));
    }

    private int process(AcceleratorRates settings, DoubleSupplier roll) {
        var chip = slots.getItem(UPGRADE);
        var input = new ProcessingMachineRecipe.Input(List.of(slots.getItem(0), slots.getItem(1)), tank.getAmount());
        ResourceLocation blocked = null;
        for (var id : COLLISIONS) {
            var entry = level.getRecipeManager().byKey(id).orElse(null);
            if (entry == null || !(entry.value() instanceof ProcessingMachineRecipe r)
                    || !r.station().equals("particle_accelerator") || side() < r.minSize()) continue;
            var plan = r.plan(input);
            if (plan == null) continue;
            int out = output(r.result());
            if (out < 0) {
                if (blocked == null) {
                    blocked = id;
                    usage = settings.usage(r.energy(), chip);
                    shownDuration = settings.duration(r.time(), side(), chip);
                }
                continue;
            }
            if (!id.equals(recipe)) resetWork();
            recipe = id;
            usage = settings.usage(r.energy(), chip);
            shownDuration = settings.duration(r.time(), side(), chip);
            if (usage > settings.capacity(slots.getItem(BUFFER).is(SinguloFabric.CAPACITY_UPGRADE_1))
                    || usage > 0 && stored == 0) return ProcessingMachine.NO_POWER;
            if (duration != shownDuration) estimatedSpeed = 0;
            credit = converted(shownDuration, usage);
            duration = shownDuration;
            workRate = usage;
            long total = (long) duration * unitsPerTick();
            if (usage == 0) {
                credit++;
            } else {
                lastPayment = (int) Math.min(Math.min(stored, usage), total - credit);
                stored -= lastPayment;
                credit += lastPayment;
            }
            setChanged();
            if (credit < total) return ProcessingMachine.RUNNING;
            for (int i = 0; i < 2; i++) if (plan.consumed()[i] > 0) slots.removeItem(i, plan.consumed()[i]);
            if (!r.fluidIngredients().isEmpty()) tank.consume(r.fluidIngredients().getFirst().droplets());
            put(out, r.result());
            resetWork();
            if (roll.getAsDouble() < 0.001 * side() / MAX) {
                var bonus = new ItemStack(monopole);
                int extra = output(bonus);
                if (extra >= 0) put(extra, bonus);
            }
            // A lost or changed ring cannot authorize collection or leakage at the cached size.
            if (exterior != null) {
                var current = findRing();
                if (current == null || !current.bounds().equals(ring.bounds())) invalidateRing();
                else exterior.inspect(this, current.bounds(), settings, true);
            }
            return ProcessingMachine.RUNNING;
        }
        if (blocked == null || !blocked.equals(recipe)) resetWork();
        return blocked == null ? ProcessingMachine.IDLE : ProcessingMachine.OUTPUT_FULL;
    }

    // RC1 indices 0–1 input, 2–3 output. Upgrades 4 and 5 are manual only.
    final class Slots extends SimpleContainer implements WorldlyContainer {
        Slots() { super(6); }
        @Override public void setChanged() { super.setChanged(); Accelerator.this.setChanged(); }
        @Override public int[] getSlotsForFace(Direction side) { return new int[]{0, 1, 2, 3}; }
        @Override public boolean canPlaceItem(int i, ItemStack s) { return i >= 0 && i < 2 && !isRemoved(); }
        @Override public boolean canPlaceItemThroughFace(int i, ItemStack s, Direction side) { return canPlaceItem(i, s); }
        @Override public boolean canTakeItemThroughFace(int i, ItemStack s, Direction side) {
            return !isRemoved() && (i == 2 || i == 3);
        }
    }

    private final class Hydrogen extends SingleFluidStorage {
        @Override protected long getCapacity(FluidVariant v) { return 8 * FluidConstants.BUCKET; }
        @Override protected boolean canInsert(FluidVariant v) { return !isRemoved() && v.equals(FluidVariant.of(SinguloFabric.HYDROGEN)); }
        @Override protected boolean canExtract(FluidVariant v) { return false; }
        @Override public boolean supportsExtraction() { return false; }
        @Override protected void onFinalCommit() { setChanged(); }
        void consume(long n) { restore(amount - n); }
        void restore(long n) {
            amount = Math.clamp(n, 0L, 8 * FluidConstants.BUCKET);
            variant = amount == 0 ? FluidVariant.blank() : FluidVariant.of(SinguloFabric.HYDROGEN);
        }
    }

    private record Receipt(int energy, int used, long tick) {}
    private final class Power extends SnapshotParticipant<Receipt> implements EnergyStorage {
        @Override public long insert(long max, TransactionContext tx) {
            if (isRemoved() || level == null) return 0;
            long now = level.getGameTime();
            int used = now == receiptTick ? received : 0;
            long accepted = Math.min(max, Math.min(capacity() - stored, rates().receive() - used));
            if (accepted <= 0) return 0;
            updateSnapshots(tx);
            receiptTick = now;
            stored += (int) accepted;
            received = used + (int) accepted;
            return accepted;
        }
        @Override public long extract(long max, TransactionContext tx) { return 0; }
        @Override public boolean supportsExtraction() { return false; }
        @Override public long getAmount() { return stored; }
        @Override public long getCapacity() { return capacity(); }
        @Override protected Receipt createSnapshot() { return new Receipt(stored, received, receiptTick); }
        @Override protected void readSnapshot(Receipt s) {
            stored = s.energy();
            received = s.used();
            receiptTick = s.tick();
        }
        @Override protected void onFinalCommit() { setChanged(); }
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        var stacks = NonNullList.withSize(6, ItemStack.EMPTY);
        for (int i = 0; i < 6; i++) stacks.set(i, slots.getItem(i));
        var items = ContainerHelper.saveAllItems(new CompoundTag(), stacks, registries);
        items.putInt("Size", 6);
        tag.put("items", items);
        tag.putBoolean("enabled", enabled);
        tag.putInt("energy", stored);
        tag.putLong("hydrogen_droplets", tank.getAmount());
        tag.putLong("receipt_tick", receiptTick);
        tag.putInt("received", received);
        if (credit > 0 && recipe != null) {
            tag.putString("recipe", recipe.toString());
            tag.putInt("work_duration", duration);
            tag.putInt("work_rate", workRate);
            if (workRate == 0) tag.putInt("work_ticks", (int) credit);
            else if (credit <= Integer.MAX_VALUE) tag.putInt("paid_fe", (int) credit);
            else tag.putLong("paid_fe", credit);
        }
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        var stacks = NonNullList.withSize(6, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag.getCompound("items"), stacks, registries);
        for (int i = 0; i < 6; i++) slots.setItem(i, stacks.get(i));
        enabled = !tag.contains("enabled") || tag.getBoolean("enabled");
        status = usage = shownDuration = lastPayment = 0;
        // Lowering the multiplier or removing Mk1 retains the excess and blocks receipt.
        stored = Math.max(0, tag.getInt("energy"));
        tank.restore(tag.getLong("hydrogen_droplets"));
        receiptTick = tag.contains("receipt_tick") ? tag.getLong("receipt_tick") : Long.MIN_VALUE;
        received = Math.max(0, tag.getInt("received"));
        nextCheck = 0;
        ring = null;
        resetWork();
        var id = ResourceLocation.tryParse(tag.getString("recipe"));
        if (id != null && COLLISIONS.contains(id)) {
            recipe = id;
            duration = tag.getInt("work_duration");
            boolean legacy = !tag.contains("work_rate");
            workRate = legacy ? legacyRate(id) : tag.getInt("work_rate");
            credit = workRate == 0 ? tag.getInt("work_ticks") : tag.getLong("paid_fe");
            if (duration < 1 || legacy && duration > 400 || workRate < 0 || credit <= 0
                    || credit >= (long) duration * unitsPerTick()) resetWork();
        }
    }
}
