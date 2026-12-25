package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.fabric.JetForgeMenu.Forge;
import io.github.genichimaruo.singulo.item.SinguloItem;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.SingleFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.FilteringStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import team.reborn.energy.api.EnergyStorage;

/** RC1 server fixture: foundation ports, default rates, both authored recipes. */
public final class JetForge extends BlockEntity implements AcceleratorPort.Host {
    public static final int OK = 0, NO_POWER = 1, BROKEN = 2, OUTPUT_FULL = 3, NO_CORE = 4, UNLOADED = 5, HELD = 6, STARTING = 7;
    public static final double POWER_EXPONENT = 1.5;
    public static final int TANK_MB = 16_000;
    private static final long MB = FluidConstants.BUCKET / 1000;
    private int hold, payment, rated;
    private long receivedSinceTick;
    private double intake;

    static Block controller, FOUNDATION, TRUSS, HEAT_SINK, CONFINEMENT_COIL, COLLIMATOR, LEVITATOR, COLLECTOR;
    private static BlockEntityType<JetForge> type;
    static final long MAX_INPUT = 1_000_000_000L, IGNITION = 25_000_000_000L;
    static final String CASSETTE_ID = "collapsar_parallel_cassette";
    static Item cassette;
    private static final String INGOT = "accretion_jet_forge/collapsar_ingot", PASTA = "accretion_jet_forge/nuclear_pasta";
    private String activeRecipe = INGOT;
    private int batch = 1, irradiateTicks = 1200;
    private int limit() { return items.getItem(Forge.SLOT_CASSETTE).is(cassette) ? 4 : 1; }
    private static final int SEED = 0, INPUT = 1, OUTPUT = 4, EMPTY = 5, SLOTS = 7;
    private int duration(int p) {
        return switch (p) {
            case PRIME -> 60;
            case IGNITE -> 80;
            case FOCUS -> 90;
            case IRRADIATE -> irradiateTicks;
            case FINISH -> 40;
            case COOL -> 100;
            default -> 0;
        };
    }
    static final int IDLE = 0, PRIME = 1, IGNITE = 2, FOCUS = 3, IRRADIATE = 4, FINISH = 5, COOL = 6;
    public static final int NONE = 0, IGNITING = 1, ACTIVE = 2;

    static void register() {
        JetForgeMenu.register();
        FOUNDATION = part("foundation");
        TRUSS = part("truss");
        HEAT_SINK = part("heat_sink");
        CONFINEMENT_COIL = part("confinement_coil");
        COLLIMATOR = part("collimator");
        LEVITATOR = part("levitator");
        COLLECTOR = part("collector");
        controller = Accelerator.registerBlock("jet_forge_core", new Controller());
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, SinguloFabric.id("jet_forge_core"),
                FabricBlockEntityTypeBuilder.create(JetForge::new, controller).build());
        EnergyStorage.SIDED.registerForBlockEntity((be, face) -> be.power, type);
        FluidStorage.SIDED.registerForBlockEntity((be, face) -> be.tank, type);
        ItemStorage.SIDED.registerForBlockEntity((be, face) -> face == null ? null : be.items.transfer(face), type);
        cassette = material(CASSETTE_ID);
        material("nuclear_pasta");
        ProcessingMachineRecipe.acceptsForgeBoard = r -> r.stage() == 5 && r.time() == 400 && r.energy() == 200_000
                && r.priority() == 0 && r.byproduct().isEmpty() && r.result().getComponentsPatch().isEmpty()
                && EntanglementSynthesizer.matches(r.result(), CASSETTE_ID, 1)
                && r.shape().equals(List.of("  A  ", " DAD ", "BC CB", " DAD ", "  A  "))
                && DegenerateCompactor.matchesParts(r, List.of("singulo:collapsar_ingot", "singulo:superconducting_coil",
                        "singulo:entangled_element", "singulo:nihonium_plate"), new int[]{4,2,2,4}, 0);
        ProcessingMachineRecipe.acceptsForge = r -> r.stage() == 5 && r.priority() == 0 && r.minSize() == 0
                && r.shape().isEmpty() && r.mass().isEmpty() && r.restore().isEmpty() && r.fluidResults().isEmpty()
                && r.byproduct().isEmpty() && r.result().getComponentsPatch().isEmpty()
                && (matches(r, "collapsar_ingot", "collapsar_billet", 16, 1000, 1200, 250_000_000)
                    || matches(r, "nuclear_pasta", "degenerate_matter_shell", 32, 2000, 1800, 125_000_000));
    }

    private static Item material(String id) {
        return Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(id),
                new SinguloItem(new Item.Properties().rarity(Rarity.EPIC), 5, false));
    }

    private static boolean matches(ProcessingMachineRecipe r, String product, String input, int pellets, int mb, int ticks, int fe) {
        return r.time() == ticks && r.energy() == fe && EntanglementSynthesizer.matches(r.result(), product, 1)
                && r.fluidIngredients().equals(List.of(new ProcessingMachineRecipe.FluidInput("singulo:liquid_helium", mb)))
                && DegenerateCompactor.matchesParts(r, List.of("singulo:" + input, "singulo:mass_pellet"), new int[]{1,pellets}, 0);
    }

    private static Block part(String name) {
        return Accelerator.registerBlock("jet_forge_" + name,
                new Block(BlockBehaviour.Properties.of().strength(3.5F, 6).requiresCorrectToolForDrops()));
    }

    private static final class Controller extends Block implements EntityBlock {
        Controller() {
            super(Properties.of().strength(3.5F, 6).requiresCorrectToolForDrops());
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(BlockStateProperties.LIT);
        }
        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level world, BlockPos pos,
                                                               Player player, InteractionHand hand, BlockHitResult hit) {
            if (stack.is(cassette) && world.getBlockEntity(pos) instanceof JetForge forge
                    && forge.items.getItem(Forge.SLOT_CASSETTE).isEmpty()) {
                if (!world.isClientSide) {
                    forge.items.setItem(Forge.SLOT_CASSETTE, stack.copyWithCount(1));
                    if (!player.isCreative()) stack.shrink(1);
                }
                return ItemInteractionResult.sidedSuccess(world.isClientSide);
            }
            return super.useItemOn(stack, state, world, pos, player, hand, hit);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos,
                                                              Player player, BlockHitResult hit) {
            return AcceleratorMenu.open(world, pos, player);
        }
        @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new JetForge(p, s); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return !l.isClientSide && t == type ? (world, p, state, be) -> ((JetForge) be).tick() : null;
        }
        @Override protected void onRemove(BlockState s, Level world, BlockPos p, BlockState next, boolean moving) {
            if (!world.isClientSide && !next.is(this) && world.getBlockEntity(p) instanceof JetForge forge) {
                forge.bindPorts(List.of());
                Containers.dropContents(world, p, forge.items);
                if (forge.phase >= FINISH) Block.popResource(world, p, forge.result);
                else Containers.dropContents(world, p, forge.charged);
            }
            super.onRemove(s, world, p, next, moving);
        }
    }

    // RC1 ShapeSpec allows auxiliary ports only at PANEL cells.
    record Slot(Block block, boolean allowsPort) {
        static final Slot IGNORE = part(null), AIR = part(null), CONTROLLER = part(controller);
        static Slot part(Block b) { return new Slot(b, false); }
        static Slot panel(Block b) { return new Slot(b, true); }
    }
    private record Cell(int x, int y, int z, Slot slot) {}
    private static final class Shape {
        static final List<Cell> cells = new ArrayList<>();
        static {
            for (int y = 0; y < JetForgeLayout.H; y++) for (int x = 0; x < JetForgeLayout.W; x++)
                for (int z = 0; z < JetForgeLayout.D; z++) {
                    Slot s = JetForgeLayout.slot(x, y, z);
                    if (s != Slot.IGNORE) cells.add(new Cell(x, y, z, s));
                }
        }
    }

    private BlockPos at(Direction d, int x, int y, int z) {
        return worldPosition.relative(d.getClockWise(), x - JetForgeLayout.CX).above(y)
                .relative(d, z - JetForgeLayout.CZ);
    }

    private enum Match { VALID, BROKEN, UNLOADED }
    private Match check(Direction d, int from, int to) {
        for (int i = from; i < Math.min(to, Shape.cells.size()); i++) {
            Cell c = Shape.cells.get(i);
            BlockPos p = at(d, c.x, c.y, c.z);
            if (!level.hasChunkAt(p)) return Match.UNLOADED;
            BlockState state = level.getBlockState(p);
            if (c.slot.allowsPort && state.is(AcceleratorPort.block)) {
                sweep.add(p.immutable());
                continue;
            }
            if (c.slot == Slot.AIR ? !state.isAir() : !state.is(c.slot.block)) return Match.BROKEN;
        }
        if (from == 0) {
            var center = BlockPos.containing(JetForgeLayout.core(worldPosition, d));
            if (!level.hasChunkAt(center)) return Match.UNLOADED;
            if (!level.isEmptyBlock(center)) return Match.BROKEN;
        }
        return Match.VALID;
    }

    boolean formed, unloaded;
    private Direction back;
    private int cursor;
    private long nextFind, nextStart;

    private final List<BlockPos> sweep = new ArrayList<>();
    private List<BlockPos> ports = List.of();

    @Override public Component getDisplayName() { return getBlockState().getBlock().getName(); }
    @Override public BlockPos getScreenOpeningData(ServerPlayer player) { return worldPosition; }
    @Override public JetForgeMenu createMenu(int id, Inventory inventory, Player player) {
        var menu = new JetForgeMenu(id, inventory, this);
        return menu.stillValid(player) ? menu : null;
    }

    private int elapsed(int until) {
        int time = 0;
        for (int p = PRIME; p < until; p++) time += duration(p);
        return time;
    }

    int menuValue(int index) {
        return switch (index) {
            case Forge.PHASE -> phase;
            case Forge.ELAPSED -> elapsed(phase) + ticks;
            case Forge.TOTAL -> elapsed(COOL + 1);
            case Forge.HOLD -> hold;
            case Forge.FORMED -> formed ? 1 : 0;
            case Forge.CORE -> bh == ACTIVE ? 1 : 0;
            case Forge.COOLANT -> (int) (tank.getAmount() / MB);
            case Forge.BUFFER_MFE -> (int) (buffer / 1_000_000);
            case Forge.CAPACITY_MFE -> (int) (power.getCapacity() / 1_000_000);
            case Forge.INTAKE_MFE -> (int) Math.round(intake / 1_000_000);
            case Forge.DEMAND_MFE -> (int) (phaseDemand(phase == IDLE ? IRRADIATE : phase, rated) / 1_000_000);
            case Forge.BH -> bh;
            case Forge.SEED -> core(items.getItem(SEED)) ? 1 : 0;
            case Forge.IGNITION_PCT -> chargedCore ? 100 : (int) (100 * ignition / IGNITION);
            case Forge.IGNITION_SECS -> bh != IGNITING ? 0 : Math.max(0, chargedCore ? 320 - elapsed : left) / 20;
            case Forge.IGNITION_GFE -> (int) (IGNITION / 1_000_000_000L);
            case Forge.BATCH -> phase == IDLE ? limit() : batch;
            case Forge.PHASE_TICK -> ticks;
            case Forge.IRRADIATE_FE -> rated;
            case Forge.PAYMENT_FE -> payment;
            default -> duration(index - Forge.FIRST_DURATION + PRIME);
        };
    }

    @Override public EnergyStorage powerPort() { return power; }
    @Override public Storage<FluidVariant> fluidPort() { return tank; }
    @Override public Storage<ItemVariant> itemPort() { return items.transfer(Direction.UP); }
    @Override public boolean hasPortOutput() { return !items.getItem(OUTPUT).isEmpty() || !items.getItem(EMPTY).isEmpty(); }
    @Override public boolean acceptsPort(BlockPos pos) {
        return formed && !unloaded && !isRemoved() && ports.contains(pos) && shapeLoaded();
    }

    // Publish only complete sweeps. Rebind replaced port entities even at unchanged positions.
    private void bindPorts(List<BlockPos> found) {
        var previous = ports;
        ports = List.copyOf(found);
        for (var pos : previous) {
            if (!ports.contains(pos) && level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof AcceleratorPort port)
                port.unlink(worldPosition);
        }
        for (var pos : ports) {
            if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof AcceleratorPort port)
                port.link(worldPosition);
        }
    }

    private boolean shapeLoaded() {
        var a = at(back, 0, 0, 0);
        var b = at(back, JetForgeLayout.W - 1, 0, JetForgeLayout.D - 1);
        return level.hasChunksAt(Math.min(a.getX(), b.getX()), Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()), Math.max(a.getZ(), b.getZ()));
    }

    private void inspect() {
        if (!formed) {
            if (level.getGameTime() < nextFind) return;
            nextFind = level.getGameTime() + 40;
            unloaded = false;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                if (bh == ACTIVE && back != null && d != back) continue;
                sweep.clear();
                var match = check(d, 0, Shape.cells.size());
                if (match == Match.UNLOADED) unloaded = true;
                if (match == Match.VALID) {
                    back = d;
                    formed = true;
                    unloaded = false;
                    cursor = 0;
                    bindPorts(sweep);
                    setChanged();
                    return;
                }
            }
            return;
        }
        if (!shapeLoaded()) {
            unloaded = true;
            cursor = 0;
            return;
        }
        if (cursor == 0) sweep.clear();
        var match = check(back, cursor, cursor + 256);
        unloaded = match == Match.UNLOADED;
        if (match == Match.BROKEN) {
            formed = false;
            bindPorts(List.of());
            nextFind = level.getGameTime() + 40;
        }
        cursor = match == Match.VALID && cursor + 256 < Shape.cells.size() ? cursor + 256 : 0;
        if (match == Match.VALID && cursor == 0) bindPorts(sweep);
    }

    final Slots items = new Slots();
    private final SimpleContainer charged = new SimpleContainer(3);
    final Coolant tank = new Coolant();
    final Power power = new Power();
    int bh, elapsed, left, phase, ticks;
    long ignition, buffer, consumed;
    double fraction;
    private boolean chargedCore;
    private ItemStack result = ItemStack.EMPTY;

    JetForge(BlockPos pos, BlockState state) {
        super(type, pos, state);
        items.addListener(c -> setChanged());
    }

    private static boolean authored(net.minecraft.world.item.crafting.RecipeHolder<ProcessingMachineRecipe> holder) {
        var r = holder.value();
        if (!r.station().equals("accretion_jet_forge")) return false;
        return holder.id().equals(SinguloFabric.id(INGOT)) && EntanglementSynthesizer.matches(r.result(), "collapsar_ingot", 1)
                || holder.id().equals(SinguloFabric.id(PASTA)) && EntanglementSynthesizer.matches(r.result(), "nuclear_pasta", 1);
    }

    private static java.util.stream.Stream<ProcessingMachineRecipe> recipes(Level level) {
        if (level == null) return java.util.stream.Stream.empty();
        return level.getRecipeManager().getAllRecipesFor(SinguloFabric.MACHINE_RECIPE).stream()
                .filter(JetForge::authored).map(h -> h.value());
    }

    static boolean core(ItemStack s) { return s.is(PenroseIgnition.SEED) || s.is(PenroseIgnition.CORE); }

    boolean ignite() {
        if (!formed || bh != NONE || !core(items.getItem(SEED)) || level == null || level.isClientSide || isRemoved())
            return false;
        ignition = elapsed = 0;
        left = 200;
        chargedCore = false;
        bh = IGNITING;
        setChanged();
        return true;
    }

    private void abort() {
        bh = NONE;
        ignition = elapsed = 0;
        chargedCore = false;
        setChanged();
    }

    private void tick() {
        inspect();
        intake = 0.9 * intake + 0.1 * receivedSinceTick;
        receivedSinceTick = 0;
        payment = 0;
        hold = unloaded ? UNLOADED : !formed ? BROKEN : bh == IGNITING ? STARTING : bh == NONE ? NO_CORE
                : phase == IDLE && level.hasNeighborSignal(worldPosition) ? HELD : OK;
        if ((level.getGameTime() + worldPosition.asLong()) % 5 == 0) drainContainer();
        if (!formed || unloaded) {
            if (bh == IGNITING && !unloaded) abort();
            return;
        }
        if (bh == IGNITING) {
            elapsed++;
            if (ignition >= IGNITION) chargedCore = true;
            if (chargedCore && elapsed >= 320) {
                if (!core(items.getItem(SEED))) { abort(); return; }
                items.removeItem(SEED, 1);
                ignition = 0;
                bh = ACTIVE;
            } else if (!chargedCore && --left <= 0) abort();
            setChanged();
        } else if (bh == ACTIVE) {
            if (phase == IDLE) {
                if (hold == HELD || level.getGameTime() < nextStart) return;
                nextStart = level.getGameTime() + 10;
                start();
            } else advance();
        }
        var state = getBlockState();
        if (state.getValue(BlockStateProperties.LIT) != (phase != IDLE))
            level.setBlock(worldPosition, state.setValue(BlockStateProperties.LIT, phase != IDLE), Block.UPDATE_ALL);
    }

    private boolean fits(ItemStack stack) {
        var out = items.getItem(OUTPUT);
        return out.isEmpty() || ItemStack.isSameItemSameComponents(out, stack)
                && out.getCount() + stack.getCount() <= out.getMaxStackSize();
    }

    private void start() {
        if (buffer == 0) return;
        for (var holder : level.getRecipeManager().getAllRecipesFor(SinguloFabric.MACHINE_RECIPE)) {
            if (authored(holder) && reserve(holder.value())) return;
        }
    }

    private boolean reserve(ProcessingMachineRecipe r) {
        var out = items.getItem(OUTPUT);
        int room = r.result().getMaxStackSize() - out.getCount();
        long dose = r.fluidIngredients().getFirst().droplets();
        batches:
        for (int n = Math.min(limit(), room / r.result().getCount()); n > 0; n--) {
            if (dose * n > tank.getAmount() || (long) n * r.energy() > Integer.MAX_VALUE) continue;
            var product = r.result().copyWithCount(n * r.result().getCount());
            if (!fits(product)) continue;
            int[] take = new int[3];
            for (var part : r.ingredients()) {
                int need = n * part.count();
                for (int i = 0; i < take.length && need > 0; i++) {
                    var stack = items.getItem(INPUT + i);
                    if (!part.ingredient().test(stack)) continue;
                    int used = Math.min(stack.getCount() - take[i], need);
                    take[i] += used;
                    need -= used;
                }
                if (need != 0) continue batches;
            }
            // Commit the complete reservation once. Removing the cassette only affects later work.
            for (int i = 0; i < take.length; i++) charged.setItem(i, items.removeItem(INPUT + i, take[i]));
            tank.restore(tank.getAmount() - dose * n);
            result = product;
            batch = n;
            rated = n * r.energy();
            irradiateTicks = r.time();
            activeRecipe = EntanglementSynthesizer.matches(r.result(), "nuclear_pasta", 1) ? PASTA : INGOT;
            phase = PRIME;
            setChanged();
            return true;
        }
        return false;
    }

    public static long phaseDemand(int phase, long full) {
        return switch (phase) {
            case IGNITE -> full / 4;
            case FOCUS -> full / 2;
            case IRRADIATE -> full;
            default -> 0;
        };
    }

    private void advance() {
        long demand = phaseDemand(phase, rated);
        if (ticks < duration(phase)) {
            double speed = 1;
            if (demand > 0) {
                if (buffer == 0) { hold = NO_POWER; return; }
                long payment = Math.min(buffer, demand);
                speed = Math.pow((double) payment / demand, POWER_EXPONENT);
                if (ticks == duration(phase) - 1 && fraction > 0 && fraction + speed >= 1)
                    payment = Math.clamp((long) Math.ceil(payment * ((1 - fraction) / speed) - 1e-7), 1L, payment);
                buffer -= payment;
                consumed += payment;
                this.payment = (int) payment;
            }
            setChanged();
            if (speed < 1) {
                fraction += speed;
                if (fraction < 1) return;
                fraction -= 1;
            }
            ticks++;
        }
        if (ticks < duration(phase)) return;
        if (phase == COOL) {
            if (!fits(result)) { hold = OUTPUT_FULL; return; }
            var out = items.getItem(OUTPUT);
            if (out.isEmpty()) items.setItem(OUTPUT, result);
            else out.grow(result.getCount());
            result = ItemStack.EMPTY;
            charged.clearContent();
            phase = IDLE;
            nextStart = level.getGameTime() + 10;
        } else phase++;
        payment = 0;
        ticks = 0;
        fraction = 0;
        setChanged();
    }

    private static boolean ingredient(Level level, ItemStack stack) {
        return recipes(level).anyMatch(r -> r.ingredients().stream().anyMatch(p -> p.ingredient().test(stack)));
    }

    // Work on a detached single unit. A stack of filled cartridges needs only one return slot.
    private static ContainerItemContext unit(ItemStack stack) {
        return ContainerItemContext.ofSingleSlot(InventoryStorage.of(new SimpleContainer(stack.copyWithCount(1)), null).getSlot(0));
    }

    static boolean feed(Level level, ItemStack stack) {
        return ingredient(level, stack) || recipes(level).findAny().isPresent() && coolant(unit(stack).find(FluidStorage.ITEM)) > 0;
    }

    private static long coolant(Storage<FluidVariant> source) {
        if (source == null) return 0;
        for (var view : source) {
            if (!view.isResourceBlank() && view.getResource().equals(FluidVariant.of(LaserCooler.LIQUID_HELIUM))) return view.getAmount();
        }
        return 0;
    }

    private void drainContainer() {
        for (int i = INPUT; i < OUTPUT; i++) {
            var stack = items.getItem(i);
            if (stack.isEmpty() || ingredient(level, stack)) continue;
            var context = unit(stack);
            var source = context.find(FluidStorage.ITEM);
            long amount = coolant(source);
            if (amount <= 0 || amount > tank.getCapacity() - tank.getAmount()) continue;
            var helium = FluidVariant.of(LaserCooler.LIQUID_HELIUM);
            try (var tx = Transaction.openOuter()) {
                if (source.extract(helium, amount, tx) != amount) continue;
                var empty = context.getItemVariant().toStack();
                var held = items.getItem(EMPTY);
                if (!empty.isEmpty() && !held.isEmpty() && (!ItemStack.isSameItemSameComponents(empty, held)
                        || held.getCount() >= held.getMaxStackSize())) continue;
                if (tank.insert(helium, amount, tx) != amount) continue;
                items.removeItem(i, 1);
                if (!empty.isEmpty()) items.setItem(EMPTY, empty.copyWithCount(held.getCount() + 1));
                tx.commit();
                return;
            }
        }
    }

    final class Slots extends SimpleContainer implements WorldlyContainer {
        Slots() { super(SLOTS); }

        // InventorySlotWrapper uses Container.getMaxStackSize() without the stack.
        // Limit bulk offers here and reject repeated offers in canPlaceItem.
        Storage<ItemVariant> transfer(Direction side) {
            return new FilteringStorage<>(InventoryStorage.of(this, side)) {
                @Override public long insert(ItemVariant resource, long amount, TransactionContext tx) {
                    return super.insert(resource, core(resource.toStack()) ? Math.min(amount, 1) : amount, tx);
                }
            };
        }


        @Override public int getMaxStackSize(ItemStack stack) { return core(stack) ? 1 : super.getMaxStackSize(stack); }
        @Override public int[] getSlotsForFace(Direction side) { return new int[]{0,1,2,3,4,5}; }
        @Override public boolean canPlaceItem(int i, ItemStack stack) {
            if (isRemoved()) return false;
            if (i == SEED) return getItem(SEED).isEmpty() && core(stack);
            return i >= INPUT && i < OUTPUT && feed(level, stack);
        }
        @Override public boolean canPlaceItemThroughFace(int i, ItemStack s, Direction d) { return canPlaceItem(i,s); }
        @Override public boolean canTakeItemThroughFace(int i, ItemStack s, Direction d) { return !isRemoved() && (i == OUTPUT || i == EMPTY); }
    }

    final class Coolant extends SingleFluidStorage {
        @Override protected long getCapacity(FluidVariant v) { return TANK_MB * MB; }
        @Override protected boolean canInsert(FluidVariant v) {
            return !isRemoved() && v.equals(FluidVariant.of(LaserCooler.LIQUID_HELIUM)) && recipes(level).findAny().isPresent();
        }
        @Override protected boolean canExtract(FluidVariant v) { return false; }
        @Override public boolean supportsExtraction() { return false; }
        @Override protected void onFinalCommit() { setChanged(); }
        void restore(long value) {
            amount = Math.clamp(value, 0L, TANK_MB * MB);
            variant = amount == 0 ? FluidVariant.blank() : FluidVariant.of(LaserCooler.LIQUID_HELIUM);
        }
    }

    private record Receipt(long tick, long received, long buffer, long ignition, long intake) {}
    final class Power extends SnapshotParticipant<Receipt> implements EnergyStorage {
        private long tick = Long.MIN_VALUE, received;
        @Override public long insert(long amount, TransactionContext tx) {
            if (isRemoved() || !formed || bh == NONE || amount <= 0) return 0;
            long now = level.getGameTime();
            long used = now == tick ? received : 0;
            long room = bh == IGNITING ? IGNITION - ignition : getCapacity() - buffer;
            long accepted = Math.min(Math.min(amount, room), MAX_INPUT - used);
            if (accepted <= 0) return 0;
            updateSnapshots(tx);
            tick = now;
            received = used + accepted;
            receivedSinceTick += accepted;
            if (bh == IGNITING) ignition += accepted;
            else buffer += accepted;
            return accepted;
        }
        @Override public long extract(long n, TransactionContext tx) { return 0; }
        @Override public boolean supportsExtraction() { return false; }
        @Override public long getAmount() { return buffer; }
        @Override public long getCapacity() { return MAX_INPUT * 4; }
        @Override protected Receipt createSnapshot() { return new Receipt(tick, received, buffer, ignition, receivedSinceTick); }
        @Override protected void readSnapshot(Receipt s) {
            tick = s.tick; received = s.received; buffer = s.buffer; ignition = s.ignition;
            receivedSinceTick = s.intake;
        }
        @Override protected void onFinalCommit() { setChanged(); }
    }

    private static CompoundTag save(SimpleContainer slots, HolderLookup.Provider registries) {
        var stacks = NonNullList.withSize(slots.getContainerSize(), ItemStack.EMPTY);
        for (int i = 0; i < stacks.size(); i++) stacks.set(i, slots.getItem(i));
        return ContainerHelper.saveAllItems(new CompoundTag(), stacks, registries);
    }

    private static void load(SimpleContainer slots, CompoundTag tag, HolderLookup.Provider registries) {
        var stacks = NonNullList.withSize(slots.getContainerSize(), ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, stacks, registries);
        for (int i = 0; i < stacks.size(); i++) slots.setItem(i, stacks.get(i));
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("items", save(items, registries));
        tag.putLong("helium_droplets", tank.getAmount());
        tag.putLong("buffer", buffer);
        tag.putLong("consumed", consumed);
        tag.putInt("energy_per_tick", rated);
        tag.putInt("batch_size", batch);
        tag.putInt("irradiate_ticks", irradiateTicks);
        tag.putInt("bh", bh);
        tag.putLong("ignition_stored", ignition);
        tag.putInt("ignition_elapsed", elapsed);
        tag.putInt("ignition_left", left);
        tag.putBoolean("ignition_charged", chargedCore);
        tag.putInt("back", back == null ? -1 : back.get3DDataValue());
        if (phase != IDLE) {
            tag.putString("recipe", SinguloFabric.id(activeRecipe).toString());
            tag.putInt("phase", phase);
            tag.putInt("phase_ticks", ticks);
            tag.putDouble("phase_fraction", fraction);
            tag.put("charged", save(charged, registries));
            tag.put("result", result.save(registries));
        }
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        load(items, tag.getCompound("items"), registries);
        tank.restore(tag.getLong("helium_droplets"));
        buffer = Math.clamp(tag.getLong("buffer"), 0L, power.getCapacity());
        consumed = tag.getLong("consumed");
        bh = tag.getInt("bh");
        ignition = tag.getLong("ignition_stored");
        elapsed = tag.getInt("ignition_elapsed");
        left = tag.getInt("ignition_left");
        chargedCore = tag.getBoolean("ignition_charged");
        back = tag.getInt("back") < 0 ? null : Direction.from3DDataValue(tag.getInt("back"));
        phase = tag.getInt("phase");
        // Before the cassette, every active save was a single 1200-tick billet.
        activeRecipe = SinguloFabric.id(PASTA).toString().equals(tag.getString("recipe")) ? PASTA : INGOT;
        batch = Math.clamp(tag.getInt("batch_size"), 1, 4);
        irradiateTicks = tag.contains("irradiate_ticks") ? Math.max(1, tag.getInt("irradiate_ticks")) : 1200;
        rated = tag.getInt("energy_per_tick");
        if (phase != IDLE && rated <= 0) rated = (activeRecipe.equals(PASTA) ? 125_000_000 : 250_000_000) * batch;
        payment = 0;
        receivedSinceTick = 0;
        intake = 0;
        ticks = tag.getInt("phase_ticks");
        fraction = tag.getDouble("phase_fraction");
        load(charged, tag.getCompound("charged"), registries);
        result = ItemStack.parseOptional(registries, tag.getCompound("result"));
        formed = unloaded = false;
        ports = List.of();
        sweep.clear();
        cursor = 0;
        nextFind = nextStart = 0;
    }
}
