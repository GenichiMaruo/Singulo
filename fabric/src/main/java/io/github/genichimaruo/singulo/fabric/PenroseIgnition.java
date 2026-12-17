package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.SinguloItem;
import java.util.*;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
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

/** Original default all-shell formation, paid ignition, and un-fuelled Hawking collection in isolation. */
final class PenroseIgnition extends BlockEntity {
    enum State { UNFORMED, DORMANT, IGNITING, RUNNING }
    enum Role { SHELL, GYRO, STABILIZER }
    static final Map<Role,Block> PARTS = new EnumMap<>(Role.class);
    static final long IGNITION_FE = 50_000_000_000L;
    static final int WINDOW = 200, SEQUENCE = 320, HAWKING_TICKS = 6000;
    private static final int RADIUS = 6, CENTER_HEIGHT = 5;
    private static final int SEED_SLOT = 0, HAWKING_SLOT = 3, FIRST_OUTPUT = 5, SLOTS = 9;
    static final BooleanProperty LIT = BlockStateProperties.LIT;
    static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    static Controller CONTROLLER;
    static BlockEntityType<PenroseIgnition> TYPE;
    static Item SEED, CORE, CONDENSATE;
    private final Power energy = new Power();
    private final NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
    private boolean formed, charged, ignitedBefore, harvest = true;
    private int elapsed, remaining, hawking;
    private State state = State.UNFORMED;
    private long charge;
    private double mass;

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
        if (!(slot==SEED_SLOT && isSeed(stack) || slot==HAWKING_SLOT && stack.is(HawkingAssembly.COLLECTOR))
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
                else { items.get(SEED_SLOT).shrink(1); state=State.RUNNING; mass=500; charge=0; ignitedBefore=true; }
            } else if (!charged && --remaining<=0) abort();
        } else if (state==State.RUNNING) {
            double m=mass/1000;
            mass-=0.006/(m*m)/20;
            if (mass<100) { state=formed?State.DORMANT:State.UNFORMED;mass=0; }
            else if (formed) {
                if (harvest && mass>480) mass=Math.max(480,mass-2.0/20);
                if (mass>=150 && mass<=500 && items.get(HAWKING_SLOT).is(HawkingAssembly.COLLECTOR) && ++hawking>=HAWKING_TICKS) {
                    hawking=0;
                    for(int i=FIRST_OUTPUT;i<SLOTS;i++) {
                        var stack=items.get(i);
                        if(stack.isEmpty()) { items.set(i,new ItemStack(CONDENSATE));break; }
                        if(stack.is(CONDENSATE)&&stack.getCount()<stack.getMaxStackSize()) { stack.grow(1);break; }
                    }
                }
            }
        }
        boolean lit=state==State.RUNNING;
        if(block.getValue(LIT)!=lit)world.setBlockAndUpdate(pos,block.setValue(LIT,lit));
        setChanged();
    }

    private final class Power extends SnapshotParticipant<Long> implements EnergyStorage {
        @Override public long insert(long maximum,TransactionContext tx) {
            if(maximum<=0 || !supportsInsertion())return 0;
            long taken=Math.min(maximum,IGNITION_FE-charge);
            if(taken>0) { updateSnapshots(tx);charge+=taken; }
            return taken;
        }
        @Override public boolean supportsInsertion(){return formed && state==State.IGNITING && !charged;}
        @Override public boolean supportsExtraction(){return false;}
        @Override public long extract(long maximum,TransactionContext tx){return 0;}
        @Override public long getCapacity(){return IGNITION_FE;}
        @Override public long getAmount(){return charge;}
        @Override protected Long createSnapshot(){return charge;}
        @Override protected void readSnapshot(Long before){charge=before;}
        @Override protected void onFinalCommit(){setChanged();}
    }

    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider r) {
        super.saveAdditional(tag,r);
        var inventory=ContainerHelper.saveAllItems(new CompoundTag(),items,r);
        inventory.putInt("Size",SLOTS);tag.put("items",inventory);
        tag.putString("state",state.name());tag.putDouble("mass",mass);tag.putDouble("spin",0);
        tag.putInt("hawking",hawking);tag.putBoolean("harvest_mode",harvest);tag.putBoolean("ignited_before",ignitedBefore);
    }

    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider r) {
        super.loadAdditional(tag,r);
        items.clear();ContainerHelper.loadAllItems(tag.getCompound("items"),items,r);
        try{state=State.valueOf(tag.getString("state"));}catch(IllegalArgumentException ignored){state=State.UNFORMED;}
        if(state==State.IGNITING)abort();
        mass=tag.getDouble("mass");
        // Native fuel-powered and spinning cores cannot run prematurely in this isolated profile.
        if(state==State.RUNNING && (!Double.isFinite(mass)||mass<100||mass>5000||tag.getDouble("spin")!=0||tag.getLong("buffer")!=0
                || !items.get(1).isEmpty() || !items.get(2).isEmpty() || !items.get(4).isEmpty()))state=State.UNFORMED;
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
