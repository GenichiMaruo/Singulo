package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.SinguloItem;
import java.util.*;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedSlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import team.reborn.energy.api.EnergyStorage;

/** Original default all-shell formation, paid ignition, pellet generation and jet/Hawking collection in isolation. */
final class PenroseIgnition extends BlockEntity {
    enum State { UNFORMED, DORMANT, IGNITING, RUNNING }
    enum Role { SHELL, GYRO, STABILIZER }
    static final Map<Role,Block> PARTS = new EnumMap<>(Role.class);
    static final long IGNITION_FE = 50_000_000_000L;
    static final int WINDOW = 200, SEQUENCE = 320, JET_TICKS = 1200, HAWKING_TICKS = 6000;
    private static final int RADIUS = 6, CENTER_HEIGHT = 5;
    private static final long BUFFER_CAPACITY = 40_000_000_000L, MAX_OUTPUT = 2_100_000_000L;
    private static final long ENERGY_PER_PELLET = 20_000_000_000L, SPIN_POWER = 200_000_000L;
    private static final double SPIN_ENERGY = 1.2e8, GROWTH = 16 * 0.25, HARVEST_CEILING = 480;
    private static final double[] SPIN_TARGETS = {0, 0.5, 0.9, 0.99, 1};
    private static final int SEED_SLOT = 0, FUEL_SLOT = 1, JET_SLOT = 2, HAWKING_SLOT = 3, FIRST_OUTPUT = 5, SLOTS = 9;
    static final BooleanProperty LIT = BlockStateProperties.LIT;
    static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    static Controller CONTROLLER;
    static BlockEntityType<PenroseIgnition> TYPE;
    static Item SEED, CORE, CONDENSATE;
    private final Power energy = new Power();
    private final NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
    private boolean formed, charged, ignitedBefore, harvest = true;
    private int elapsed, remaining, jet, hawking;
    private State state = State.UNFORMED;
    private long charge, buffer;
    private double mass, spin, pelletCarry;
    private int feedInterval, spinTarget;

    // Preserve the nine upstream slot indices. The ergosphere attachment remains unavailable.
    private final CombinedSlottedStorage<ItemVariant, ReactorSlot> automation = new CombinedSlottedStorage<>(
            java.util.stream.IntStream.range(0, SLOTS).mapToObj(ReactorSlot::new).toList());

    private final class ReactorSlot extends SingleStackStorage {
        private final int slot;

        ReactorSlot(int slot) { this.slot = slot; }
        @Override protected ItemStack getStack() { return items.get(slot); }
        @Override protected void setStack(ItemStack stack) { items.set(slot, stack); }
        @Override public boolean supportsInsertion() {
            return !isRemoved() && (slot == SEED_SLOT || slot == FUEL_SLOT || slot == JET_SLOT || slot == HAWKING_SLOT);
        }
        @Override protected boolean canInsert(ItemVariant resource) {
            return supportsInsertion() && switch (slot) {
                case SEED_SLOT -> resource.isOf(SEED) || resource.isOf(CORE);
                case FUEL_SLOT -> resource.isOf(PelletPress.pellet());
                case JET_SLOT -> resource.isOf(HawkingAssembly.JET);
                case HAWKING_SLOT -> resource.isOf(HawkingAssembly.COLLECTOR);
                default -> false;
            };
        }
        @Override protected int getCapacity(ItemVariant resource) {
            int limit = slot == SEED_SLOT ? 1 : slot == JET_SLOT || slot == HAWKING_SLOT ? 8 : 64;
            return Math.min(limit, super.getCapacity(resource));
        }
        @Override public boolean supportsExtraction() { return !isRemoved() && slot >= FIRST_OUTPUT; }
        @Override protected boolean canExtract(ItemVariant resource) { return supportsExtraction(); }
        @Override protected void onFinalCommit() { setChanged(); }
    }

    PenroseIgnition(BlockPos pos, BlockState state) { super(TYPE, pos, state); }

    static void registerIsolated() {
        PARTS.put(Role.SHELL, part("reactor_shell"));
        PARTS.put(Role.GYRO, part("reactor_gyro_drive"));
        PARTS.put(Role.STABILIZER, part("reactor_stabilizer"));
        var key = SinguloFabric.id("reactor_core_controller");
        CONTROLLER = Registry.register(BuiltInRegistries.BLOCK,key,new Controller());
        Registry.register(BuiltInRegistries.ITEM,key,new BlockItem(CONTROLLER,new Item.Properties()));
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,key,FabricBlockEntityTypeBuilder.create(PenroseIgnition::new,CONTROLLER).build());
        SEED = item("singularity_seed");
        CORE = PortCatalystItem.registerIsolated("singularity_core",5,72_000);
        CONDENSATE = item("hawking_condensate");
        EnergyStorage.SIDED.registerForBlockEntity((be,side) -> be.energy, TYPE);
        ItemStorage.SIDED.registerForBlockEntity((be,side) -> be.automation, TYPE);
    }

    private static Item item(String name) {
        return Registry.register(BuiltInRegistries.ITEM,SinguloFabric.id(name),new SinguloItem(new Item.Properties(),5,false));
    }

    private static Block part(String name) {
        var id = SinguloFabric.id(name);
        var block = Registry.register(BuiltInRegistries.BLOCK,id,new Block(BlockBehaviour.Properties.of().strength(5,12)
                .requiresCorrectToolForDrops().sound(SoundType.METAL)));
        Registry.register(BuiltInRegistries.ITEM,id,new BlockItem(block,new Item.Properties()));
        return block;
    }

    private static final List<int[]> RING = ring();
    private static List<int[]> ring() {
        var points = new ArrayList<int[]>();
        for (int k = 0; k < 3600; k++) {
            double angle = 2 * Math.PI * k / 3600;
            int u = (int)Math.round(RADIUS * Math.cos(angle));
            int v = (int)Math.round(RADIUS * Math.sin(angle));
            if (points.isEmpty() || points.getLast()[0] != u || points.getLast()[1] != v) points.add(new int[]{u,v});
        }
        if (Arrays.equals(points.getFirst(),points.getLast())) points.removeLast();
        var out = new ArrayList<int[]>();
        for (int i=0;i<points.size();i++) {
            var p=points.get(i); var q=points.get((i+1)%points.size()); out.add(p);
            if (Math.abs(p[0]-q[0])==1 && Math.abs(p[1]-q[1])==1) {
                var a=new int[]{q[0],p[1]}; var b=new int[]{p[0],q[1]};
                out.add(Math.abs(Math.hypot(a[0],a[1])-RADIUS)<Math.abs(Math.hypot(b[0],b[1])-RADIUS)?a:b);
            }
        }
        return List.copyOf(out);
    }

    static Map<BlockPos,Role> reactorLayout(BlockPos controller) {
        var center=controller.above(CENTER_HEIGHT);
        var out=new LinkedHashMap<BlockPos,Role>();
        for (var pt:RING) {
            int x=pt[0],y=pt[1];
            var role=x==0||y==0?Role.GYRO:Math.abs(x)==Math.abs(y)?Role.STABILIZER:Role.SHELL;
            out.put(center.offset(x,y,0),role); out.put(center.offset(0,x,y),role); out.put(center.offset(x,0,y),role);
        }
        return out;
    }

    private boolean areaLoaded(Level world) {
        return world.hasChunksAt(worldPosition.getX()-RADIUS,worldPosition.getZ()-RADIUS,
                worldPosition.getX()+RADIUS,worldPosition.getZ()+RADIUS);
    }

    private boolean validShape(Level world) {
        if (!areaLoaded(world)) return false;
        var center=worldPosition.above(CENTER_HEIGHT);
        for (var p:BlockPos.betweenClosed(center.offset(-1,-1,-1),center.offset(1,1,1)))
            if (!world.getBlockState(p).isAir()) return false;
        for (var entry:reactorLayout(worldPosition).entrySet())
            if (!world.getBlockState(entry.getKey()).is(PARTS.get(entry.getValue()))) return false;
        return true;
    }

    boolean insert(int slot, ItemStack stack) {
        if (!(slot==SEED_SLOT && isSeed(stack) || slot==JET_SLOT && stack.is(HawkingAssembly.JET)
                || slot==HAWKING_SLOT && stack.is(HawkingAssembly.COLLECTOR))
                || stack.isEmpty() || !items.get(slot).isEmpty()) return false;
        items.set(slot,stack.split(1)); setChanged(); return true;
    }

    private static boolean isSeed(ItemStack stack) { return stack.is(SEED)||stack.is(CORE); }
    State state() { return state; }
    double mass() { return mass; }
    int hawking() { return hawking; }
    ItemStack slot(int i) { return items.get(i).copy(); }

    boolean ignite() {
        if (level==null || level.isClientSide || state!=State.DORMANT || !formed || !validShape(level) || !isSeed(items.get(SEED_SLOT)))
            return false;
        state=State.IGNITING; charge=0; elapsed=0; remaining=WINDOW; charged=false; setChanged(); return true;
    }

    private void abort() {
        state=State.DORMANT; charge=0; elapsed=remaining=0; charged=false; setChanged();
    }

    void toggleHarvestMode() { harvest = !harvest; setChanged(); }
    void setFeedInterval(int ticks) { feedInterval = Math.clamp(ticks, 0, 1200); setChanged(); }
    void setSpinTargetIndex(int index) { spinTarget = Math.clamp(index, 0, SPIN_TARGETS.length - 1); setChanged(); }

    // v0.30.1 prograde ISCO accretion efficiency. Spin paid for this tick affects the next pellet.
    static double efficiency(double spin) {
        double a = Math.clamp(spin, 0, 1);
        double z1 = 1 + Math.cbrt(1 - a * a) * (Math.cbrt(1 + a) + Math.cbrt(1 - a));
        double z2 = Math.sqrt(3 * a * a + z1 * z1);
        double rIsco = 3 + z2 - Math.sqrt((3 - z1) * (3 + z1 + 2 * z2));
        return 1 - Math.sqrt(1 - 2 / (3 * rIsco));
    }

    private boolean feed() {
        long perPellet = Math.round(ENERGY_PER_PELLET * efficiency(spin));
        double limit = mass / 1000.0 / 20.0;
        double wanted = (double) (BUFFER_CAPACITY - buffer) / perPellet;
        // The original automatic mode maintains a 3% minimum even at full charge.
        double rate = feedInterval > 0 ? Math.min(limit, 1.0 / feedInterval)
                : Math.max(0.03 * limit, Math.min(limit, wanted));
        if (harvest && mass + GROWTH > HARVEST_CEILING) rate = 0;
        pelletCarry += rate;
        int whole = (int) pelletCarry;
        if (whole == 0) return false;
        ItemStack stack = items.get(FUEL_SLOT);
        int taken = stack.is(PelletPress.pellet()) ? Math.min(whole, stack.getCount()) : 0;
        pelletCarry = taken < whole ? 0 : pelletCarry - whole;
        if (taken == 0) return false;
        stack.shrink(taken);
        // At default settings even the maximum mass feeds at most one pellet per tick.
        buffer = Math.min(BUFFER_CAPACITY, buffer + perPellet * taken);
        mass = Math.min(5000, mass + taken * GROWTH);
        return true;
    }

    private void spinUp() {
        double target = SPIN_TARGETS[spinTarget];
        if (spin >= target || buffer == 0) return;
        long paid = Math.min(buffer, SPIN_POWER);
        buffer -= paid;
        spin = Math.min(target, spin + paid / (mass * SPIN_ENERGY));
    }

    private void tick(Level world,BlockPos pos,BlockState block) {
        if (!areaLoaded(world)) { formed=false; return; }
        if (!formed || world.getGameTime()%40==0) formed=validShape(world);
        if (!formed && state==State.IGNITING) abort();
        if (!formed && state!=State.RUNNING) state=State.UNFORMED;
        else if (formed && state==State.UNFORMED) state=State.DORMANT;
        if (state==State.IGNITING) {
            elapsed++;
            if (charge>=IGNITION_FE) charged=true;
            if (charged && elapsed>=SEQUENCE) {
                if (!validShape(world) || !isSeed(items.get(SEED_SLOT))) abort();
                else { items.get(SEED_SLOT).shrink(1); state=State.RUNNING; mass=500; spin=0; charge=0; ignitedBefore=true; }
            } else if (!charged && --remaining<=0) abort();
        } else if (state==State.RUNNING) {
            boolean fed = formed && feed();
            double m=mass/1000;
            mass-=0.006/(m*m)/20;
            if (mass<100) { state=formed?State.DORMANT:State.UNFORMED;mass=spin=0;buffer=0; }
            else if (formed) {
                if (harvest && mass > HARVEST_CEILING) mass = Math.max(HARVEST_CEILING, mass - 2.0 / 20);
                spinUp();
                // RC1 checks the buffer after spin-up, before export. Feeding also counts on its own.
                ItemStack jets = items.get(JET_SLOT);
                if ((fed || buffer > 0) && jets.is(HawkingAssembly.JET) && (jet += jets.getCount()) >= JET_TICKS) {
                    jet -= JET_TICKS;
                    // The existing isolated loot fixture owns this ID. Resolve only after registration.
                    output(BuiltInRegistries.ITEM.getOptional(SinguloFabric.id("jet_condensate")).orElseThrow());
                }
                if (mass >= 150 && mass <= 500 && items.get(HAWKING_SLOT).is(HawkingAssembly.COLLECTOR)
                        && ++hawking >= HAWKING_TICKS) {
                    hawking = 0;
                    output(CONDENSATE);
                }
            }
        }
        // An incomplete ring still lets a live core discharge already generated FE.
        if (state == State.RUNNING && buffer > 0) EnergyTransfer.pushToNeighbors(world, pos, energy, MAX_OUTPUT);
        boolean lit=state==State.RUNNING;
        if(block.getValue(LIT)!=lit)world.setBlockAndUpdate(pos,block.setValue(LIT,lit));
        setChanged();
    }

    // RC1 consumes this collection cycle even if every output is full. No deferred drops.
    private void output(Item product) {
        var result = new ItemStack(product);
        for (int i = FIRST_OUTPUT; i < SLOTS; i++) {
            var stack = items.get(i);
            if (stack.isEmpty()) {
                items.set(i, result);
                return;
            }
            if (ItemStack.isSameItemSameComponents(stack, result) && stack.getCount() < stack.getMaxStackSize()) {
                items.set(i, stack.copyWithCount(stack.getCount() + 1));
                return;
            }
        }
    }

    private record PowerSnapshot(long charge, long buffer, long outputTick, long sent) {}

    private final class Power extends SnapshotParticipant<PowerSnapshot> implements EnergyStorage {
        private long outputTick = Long.MIN_VALUE, sent;

        @Override public long insert(long maximum, TransactionContext tx) {
            if (maximum <= 0 || !supportsInsertion()) return 0;
            long taken = Math.min(maximum, IGNITION_FE - charge);
            if (taken > 0) { updateSnapshots(tx); charge += taken; }
            return taken;
        }

        @Override public boolean supportsInsertion() {
            return !isRemoved() && formed && state == State.IGNITING && !charged;
        }

        @Override public boolean supportsExtraction() {
            return !isRemoved() && state == State.RUNNING && level != null && areaLoaded(level);
        }

        @Override public long extract(long maximum, TransactionContext tx) {
            if (maximum <= 0 || !supportsExtraction()) return 0;
            long now = level.getGameTime();
            long used = outputTick == now ? sent : 0;
            long taken = Math.min(maximum, Math.min(buffer, MAX_OUTPUT - used));
            if (taken > 0) {
                updateSnapshots(tx);
                outputTick = now;
                sent = used + taken;
                buffer -= taken;
            }
            return taken;
        }

        @Override public long getCapacity() { return state == State.RUNNING ? BUFFER_CAPACITY : IGNITION_FE; }
        @Override public long getAmount() { return state == State.RUNNING ? buffer : charge; }
        @Override protected PowerSnapshot createSnapshot() { return new PowerSnapshot(charge, buffer, outputTick, sent); }
        @Override protected void readSnapshot(PowerSnapshot before) {
            charge = before.charge();
            buffer = before.buffer();
            outputTick = before.outputTick();
            sent = before.sent();
        }
        @Override protected void onFinalCommit() { setChanged(); }
    }

    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider r) {
        super.saveAdditional(tag,r);
        var inventory=ContainerHelper.saveAllItems(new CompoundTag(),items,r);
        inventory.putInt("Size",SLOTS);tag.put("items",inventory);
        tag.putString("state",state.name());tag.putDouble("mass",mass);tag.putDouble("spin",spin);
        tag.putLong("buffer", buffer);
        tag.putInt("spin_target", spinTarget);
        tag.putInt("feed_interval", feedInterval);
        tag.putInt("jet", jet);
        tag.putInt("hawking",hawking);tag.putBoolean("harvest_mode",harvest);tag.putBoolean("ignited_before",ignitedBefore);
    }

    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider r) {
        super.loadAdditional(tag,r);
        items.clear();ContainerHelper.loadAllItems(tag.getCompound("items"),items,r);
        try{state=State.valueOf(tag.getString("state"));}catch(IllegalArgumentException ignored){state=State.UNFORMED;}
        // As upstream, neither an unfinished ignition nor fractional feed credit survives disk load.
        formed = charged = false;
        charge = elapsed = remaining = 0;
        pelletCarry = 0;
        if (state == State.IGNITING) state = State.DORMANT;
        mass = tag.getDouble("mass");
        spin = tag.getDouble("spin");
        buffer = Math.clamp(tag.getLong("buffer"), 0L, BUFFER_CAPACITY);
        spinTarget = Math.clamp(tag.getInt("spin_target"), 0, SPIN_TARGETS.length - 1);
        feedInterval = Math.clamp(tag.getInt("feed_interval"), 0, 1200);
        var stack = items.get(FUEL_SLOT);
        var jets = items.get(JET_SLOT);
        if (state == State.RUNNING && (!Double.isFinite(mass) || mass < 100 || mass > 5000
                || !Double.isFinite(spin) || spin < 0 || spin > 1 || !stack.isEmpty() && !stack.is(PelletPress.pellet())
                || !jets.isEmpty() && (!jets.is(HawkingAssembly.JET) || jets.getCount() > 8)
                || !items.get(4).isEmpty())) state = State.UNFORMED;
        if (state != State.RUNNING) { mass = spin = 0; buffer = 0; }
        jet = Math.clamp(tag.getInt("jet"), 0, JET_TICKS - 1);
        hawking=Math.clamp(tag.getInt("hawking"),0,HAWKING_TICKS-1);
        ignitedBefore=tag.getBoolean("ignited_before");harvest=tag.contains("harvest_mode")?tag.getBoolean("harvest_mode"):!ignitedBefore;
    }

    static final class Controller extends BaseEntityBlock {
        Controller(){super(BlockBehaviour.Properties.of().mapColor(net.minecraft.world.level.material.MapColor.SNOW).strength(3.5F,6F)
                .requiresCorrectToolForDrops().sound(SoundType.METAL).lightLevel(state->state.getValue(LIT)?7:0));
            registerDefaultState(stateDefinition.any().setValue(LIT,false).setValue(FACING,Direction.NORTH));}
        @Override protected com.mojang.serialization.MapCodec<? extends BaseEntityBlock> codec(){return simpleCodec(p->new Controller());}
        @Override protected RenderShape getRenderShape(BlockState state){return RenderShape.MODEL;}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){builder.add(FACING,LIT);}
        @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s){return new PenroseIgnition(p,s);}
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> type){
            return l.isClientSide?null:createTickerHelper(type,TYPE,(world,p,state,be)->be.tick(world,p,state));
        }
    }
}
