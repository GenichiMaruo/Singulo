package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.SinguloItem;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;

/** Altitude-dependent passive cosmic ray collection from the original machine. */
public final class CosmicMuonCollector extends BlockEntity implements WorldlyContainer, ExtendedScreenHandlerFactory<BlockPos> {
    static final int MAX_TICKS = 1200, CHECK_INTERVAL = 20;
    static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    static final BooleanProperty LIT = BlockStateProperties.LIT;
    static CollectorBlock BLOCK;
    static BlockEntityType<CosmicMuonCollector> TYPE;
    static Item BUNDLE;
    public static MenuType<CosmicMuonMenu> MENU;
    private ItemStack output = ItemStack.EMPTY;
    private double progress;

    private CosmicMuonCollector(BlockPos pos, BlockState state) { super(TYPE,pos,state); }

    static void register(java.util.List<Item> items) {
        var id = SinguloFabric.id("cosmic_muon_collector");
        BLOCK = Registry.register(BuiltInRegistries.BLOCK,id,new CollectorBlock());
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,id,FabricBlockEntityTypeBuilder.create(CosmicMuonCollector::new,BLOCK).build());
        items.add(Registry.register(BuiltInRegistries.ITEM,id,new BlockItem(BLOCK,new Item.Properties())));
        BUNDLE = Registry.register(BuiltInRegistries.ITEM,SinguloFabric.id("muon_bundle"),new SinguloItem(new Item.Properties(),2,false));
        items.add(BUNDLE);
        MENU = Registry.register(BuiltInRegistries.MENU, id, new ExtendedScreenHandlerType<>(CosmicMuonMenu::client, BlockPos.STREAM_CODEC));
        ItemStorage.SIDED.registerForBlockEntity((collector, side) -> InventoryStorage.of(collector, side), TYPE);
    }

    static double rateAt(Level level, BlockPos pos) {
        return level != null && level.canSeeSky(pos.above()) ? Math.clamp((pos.getY() - 100) / 100.0, 0, 1) : 0;
    }

    private void tick(Level level, BlockPos pos, BlockState state) {
        if (level.getGameTime() % CHECK_INTERVAL != 0) return;
        double rate = rateAt(level, pos);
        progress += rate * CHECK_INTERVAL / MAX_TICKS;
        while (progress >= 1) {
            if (!output.isEmpty() && (!output.is(BUNDLE) || output.getCount() >= output.getMaxStackSize())) {
                progress = 1;
                break;
            }
            if (output.isEmpty()) output = new ItemStack(BUNDLE); else output.grow(1);
            progress -= 1;
        }
        if (state.getValue(LIT) != (rate > 0)) level.setBlockAndUpdate(pos, state.setValue(LIT, rate > 0));
        setChanged();
    }

    @Override public Component getDisplayName() { return getBlockState().getBlock().getName(); }
    @Override public BlockPos getScreenOpeningData(ServerPlayer player) { return worldPosition; }
    @Override public CosmicMuonMenu createMenu(int id, Inventory inventory, Player player) {
        return new CosmicMuonMenu(id, inventory, this, SyncedInts.server(4, i -> switch (i) {
            case 0 -> (int)Math.round(rateAt(level, worldPosition) * 100);
            case 1 -> worldPosition.getY();
            case 2 -> level != null && level.canSeeSky(worldPosition.above()) ? 1 : 0;
            case 3 -> (int)Math.round(Math.min(1, progress) * 100);
            default -> 0;
        }));
    }

    public int getContainerSize(){ return 1; }
    public boolean isEmpty(){ return output.isEmpty(); }
    public ItemStack getItem(int slot){ return slot==0?output:ItemStack.EMPTY; }
    public ItemStack removeItem(int slot,int count){ var take=slot==0?output.split(count):ItemStack.EMPTY; if(!take.isEmpty()) setChanged(); return take; }
    public ItemStack removeItemNoUpdate(int slot){ if(slot!=0) return ItemStack.EMPTY; var take=output; output=ItemStack.EMPTY; return take; }
    public void setItem(int slot,ItemStack stack){ if(slot==0){output=stack;setChanged();} }
    public void clearContent(){setItem(0,ItemStack.EMPTY);}
    public boolean stillValid(Player player){return Container.stillValidBlockEntity(this,player);}
    public boolean canPlaceItem(int slot,ItemStack stack){ return false; }
    public int[] getSlotsForFace(Direction side){return new int[]{0};}
    public boolean canPlaceItemThroughFace(int slot,ItemStack stack,Direction side){return false;}
    public boolean canTakeItemThroughFace(int slot,ItemStack stack,Direction side){return slot==0 && stack.is(BUNDLE);}

    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider registries){
        super.saveAdditional(tag,registries);
        var contents=new CompoundTag();
        contents.putInt("Size",1);
        var items=new ListTag();
        if(!output.isEmpty()){ var slot=(CompoundTag)output.save(registries);slot.putInt("Slot",0);items.add(slot); }
        contents.put("Items",items);
        tag.put("output",contents);
        tag.putDouble("progress",progress);
    }

    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider registries){
        super.loadAdditional(tag,registries);
        output=ItemStack.EMPTY;
        for(var entry:tag.getCompound("output").getList("Items",Tag.TAG_COMPOUND)){
            var item=(CompoundTag)entry;
            if(item.getInt("Slot")==0) output=ItemStack.parseOptional(registries,item);
        }
        var saved=tag.getDouble("progress");
        progress=Double.isFinite(saved)?Math.clamp(saved,0,1):0;
    }

    static final class CollectorBlock extends BaseEntityBlock {
        CollectorBlock(){super(BlockBehaviour.Properties.of().strength(3.5F,6F).requiresCorrectToolForDrops().sound(SoundType.METAL).lightLevel(s->s.getValue(LIT)?7:0));registerDefaultState(stateDefinition.any().setValue(LIT,false).setValue(FACING,Direction.NORTH));}
        @Override protected com.mojang.serialization.MapCodec<? extends BaseEntityBlock> codec(){return simpleCodec(p->new CollectorBlock());}
        @Override protected RenderShape getRenderShape(BlockState state){return RenderShape.MODEL;}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){builder.add(FACING,LIT);}
        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return s.setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return s.rotate(m.getRotation(s.getValue(FACING)));}
        @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new CosmicMuonCollector(pos,state);}
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> t){
            return l.isClientSide?null:createTickerHelper(t,TYPE,(world,pos,state,be)->be.tick(world,pos,state));
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player player,BlockHitResult hit){
            if(player instanceof ServerPlayer server && l.getBlockEntity(p) instanceof CosmicMuonCollector collector) server.openMenu(collector);
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
        @Override protected void onRemove(BlockState old,Level l,BlockPos p,BlockState next,boolean moving){
            if(!old.is(next.getBlock()) && !l.isClientSide && l.getBlockEntity(p) instanceof CosmicMuonCollector be) Containers.dropContents(l,p,be);
            super.onRemove(old,l,p,next,moving);
        }
    }
}
