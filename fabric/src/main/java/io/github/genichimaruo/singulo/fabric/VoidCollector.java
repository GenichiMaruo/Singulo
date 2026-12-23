package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.SinguloItem;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;

/** Original End-only passive Void Dust collector. Its assembly recipe awaits the original Stage-4 inputs. */
public final class VoidCollector extends BlockEntity implements WorldlyContainer {
    static final int MAX_TICKS = 1200, CHECK_INTERVAL = 20;
    static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    static final BooleanProperty LIT = BlockStateProperties.LIT;
    static CollectorBlock BLOCK;
    static BlockEntityType<VoidCollector> TYPE;
    static Item DUST;
    private static SoundEvent COLLECT;
    private ItemStack output = ItemStack.EMPTY;
    private double progress;

    private VoidCollector(BlockPos pos, BlockState state) { super(TYPE,pos,state); }

    static void register(List<Item> creativeItems) {
        var id = SinguloFabric.id("void_collector");
        BLOCK = Registry.register(BuiltInRegistries.BLOCK,id,new CollectorBlock());
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,id,FabricBlockEntityTypeBuilder.create(VoidCollector::new,BLOCK).build());
        creativeItems.add(Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(BLOCK, new Item.Properties()) {
            @Override
            public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
                super.appendHoverText(stack, context, tooltip, flag);
                SinguloItem.addStageLine(tooltip, 4);
                tooltip.add(Component.translatable("desc.singulo.void_collector"));
            }
        }));
        DUST = Registry.register(BuiltInRegistries.ITEM,SinguloFabric.id("void_dust"),new SinguloItem(new Item.Properties(),4,false));
        creativeItems.add(DUST);
        ItemStorage.SIDED.registerForBlockEntity((collector, side) -> collector.automation, TYPE);
        var sound = SinguloFabric.id("void_collector.collect");
        COLLECT = Registry.register(BuiltInRegistries.SOUND_EVENT,sound,SoundEvent.createVariableRangeEvent(sound));
    }

    static boolean overVoid(Level level,BlockPos pos) {
        if (level.dimension()!=Level.END) return false;
        for (var cursor=pos.below().mutable(); cursor.getY()>=level.getMinBuildHeight();cursor.move(Direction.DOWN)) {
            if (!level.isLoaded(cursor) || !level.getBlockState(cursor).isAir()) return false;
        }
        return true;
    }

    private void tick(Level level,BlockPos pos,BlockState state) {
        if ((level.getGameTime()+pos.asLong())%CHECK_INTERVAL!=0) return;
        boolean active = overVoid(level,pos);
        double previous = progress;
        if (active) {
            progress += CHECK_INTERVAL/(double)MAX_TICKS;
            while (progress>=1) {
                if (!output.isEmpty() && (!output.is(DUST) || output.getCount()>=output.getMaxStackSize())) {
                    progress=1;
                    break;
                }
                if (output.isEmpty()) output = new ItemStack(DUST); else output.grow(1);
                progress -= 1;
                level.playSound(null,pos,COLLECT,SoundSource.BLOCKS,0.7F,1F);
            }
        }
        if (state.getValue(LIT)!=active) level.setBlockAndUpdate(pos,state.setValue(LIT,active));
        if (progress != previous) setChanged();
    }

    private void collect(Player player) {
        if (!output.isEmpty()) {
            var inventory = player.getInventory();
            int before = inventory.countItem(output.getItem());
            inventory.add(output.copy());
            // A Creative inventory can report success without storing overflow.
            // Measure the amount actually received before removing it from the block.
            int transferred = inventory.countItem(output.getItem()) - before;
            if (transferred > 0) removeItem(0, transferred);
        }
        player.displayClientMessage(overVoid(level,worldPosition)
                ? Component.translatable("message.singulo.void_collector.rate",100,60)
                : Component.translatable("message.singulo.void_collector.idle"),true);
    }

    private boolean live() {
        return level != null && !level.isClientSide && !isRemoved() && level.isLoaded(worldPosition)
                && level.getBlockEntity(worldPosition) == this;
    }

    private final Storage<ItemVariant> automation = new Storage<>() {
        private final InventoryStorage inventory = InventoryStorage.of(VoidCollector.this, null);

        @Override public boolean supportsInsertion() { return false; }

        @Override public long insert(ItemVariant variant, long amount, TransactionContext transaction) { return 0; }

        @Override public long extract(ItemVariant variant, long amount, TransactionContext transaction) {
            if (!live() || variant.isBlank() || !variant.equals(ItemVariant.of(DUST))) return 0;
            return inventory.getSlot(0).extract(variant, amount, transaction);
        }

        @Override public Iterator<StorageView<ItemVariant>> iterator() {
            if (!live()) return List.<StorageView<ItemVariant>>of().iterator();
            var slot = inventory.getSlot(0);
            StorageView<ItemVariant> view = new StorageView<>() {
                @Override public boolean isResourceBlank() { return slot.isResourceBlank(); }
                @Override public ItemVariant getResource() { return slot.getResource(); }
                @Override public long getAmount() { return slot.getAmount(); }
                @Override public long getCapacity() { return slot.getCapacity(); }
                @Override public long extract(ItemVariant variant, long amount, TransactionContext transaction) {
                    return automation.extract(variant, amount, transaction);
                }
            };
            return List.of(view).iterator();
        }
    };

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
    public boolean canTakeItemThroughFace(int slot,ItemStack stack,Direction side){return slot==0 && stack.is(DUST);}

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
        CollectorBlock() {
            this(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(3.5F, 6F)
                    .requiresCorrectToolForDrops().sound(SoundType.METAL).lightLevel(s -> s.getValue(LIT) ? 7 : 0));
        }
        private CollectorBlock(Properties properties) {
            super(properties);
            registerDefaultState(stateDefinition.any().setValue(LIT, false).setValue(FACING, Direction.NORTH));
        }
        @Override protected com.mojang.serialization.MapCodec<? extends BaseEntityBlock> codec() {
            return simpleCodec(CollectorBlock::new);
        }
        @Override protected RenderShape getRenderShape(BlockState state){return RenderShape.MODEL;}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){builder.add(FACING,LIT);}
        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return s.setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return s.rotate(m.getRotation(s.getValue(FACING)));}
        @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new VoidCollector(pos,state);}
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> t){
            return l.isClientSide?null:createTickerHelper(t,TYPE,(world,pos,state,be)->be.tick(world,pos,state));
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player player,BlockHitResult hit){
            if (player.isSpectator()) return InteractionResult.PASS;
            if (!l.isClientSide && l.getBlockEntity(p) instanceof VoidCollector collector && collector.stillValid(player)) {
                collector.collect(player);
            }
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
        @Override protected void onRemove(BlockState old,Level l,BlockPos p,BlockState next,boolean moving){
            if(!old.is(next.getBlock()) && !l.isClientSide && l.getBlockEntity(p) instanceof VoidCollector be) Containers.dropContents(l,p,be);
            super.onRemove(old,l,p,next,moving);
        }
    }
}
