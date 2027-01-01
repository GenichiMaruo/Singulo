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
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;

/** Shared passive collection and output for the original End and deep-sea machines. */
public final class VoidCollector extends BlockEntity implements WorldlyContainer {
    static final int MAX_TICKS = 1200, CHECK_INTERVAL = 20;
    static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    static final BooleanProperty LIT = BlockStateProperties.LIT;
    static CollectorBlock BLOCK;
    static BlockEntityType<VoidCollector> TYPE;
    static Item DUST;
    enum Kind {
        VOID("void_collector", "void_dust", 4),
        DEEP_SEA("deep_sea_collector", "pressure_crystal", 3);

        final String id, productId;
        final int stage;
        CollectorBlock block;
        BlockEntityType<VoidCollector> type;
        Item product;
        SoundEvent collectSound;

        Kind(String id, String productId, int stage) {
            this.id = id;
            this.productId = productId;
            this.stage = stage;
        }

        double rate(Level level, BlockPos pos) {
            if (this == VOID) return overVoid(level, pos) ? 1.0 : 0.0;
            int depth = waterDepth(level, pos);
            return depth < 16 ? 0.0 : depth / 48.0;
        }
    }

    private final Kind kind;
    private ItemStack output = ItemStack.EMPTY;
    private double progress;

    private VoidCollector(Kind kind, BlockPos pos, BlockState state) {
        super(kind.type, pos, state);
        this.kind = kind;
    }

    static void register(List<Item> creativeItems) {
        for (Kind kind : Kind.values()) {
            var id = SinguloFabric.id(kind.id);
            kind.block = Registry.register(BuiltInRegistries.BLOCK, id, new CollectorBlock(kind));
            kind.type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                    FabricBlockEntityTypeBuilder.create((pos, state) -> new VoidCollector(kind, pos, state),
                            kind.block).build());
            creativeItems.add(Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(kind.block, new Item.Properties()) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
                    super.appendHoverText(stack, context, tooltip, flag);
                    SinguloItem.addStageLine(tooltip, kind.stage);
                    tooltip.add(Component.translatable("desc.singulo." + kind.id));
                }
            }));
            kind.product = Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(kind.productId),
                    new SinguloItem(new Item.Properties(), kind.stage, false));
            creativeItems.add(kind.product);
            ItemStorage.SIDED.registerForBlockEntity((collector, side) -> collector.automation, kind.type);
            var sound = SinguloFabric.id(kind.id + ".collect");
            kind.collectSound = Registry.register(BuiltInRegistries.SOUND_EVENT, sound,
                    SoundEvent.createVariableRangeEvent(sound));
        }
        BLOCK = Kind.VOID.block;
        TYPE = Kind.VOID.type;
        DUST = Kind.VOID.product;
    }

    /** Original continuous source-water column, capped at 48; never loads a chunk. */
    static int waterDepth(Level level, BlockPos pos) {
        int depth = 0;
        for (var cursor = pos.above().mutable(); depth < 48 && level.isLoaded(cursor)
                && level.getFluidState(cursor).is(Fluids.WATER); cursor.move(Direction.UP)) depth++;
        return depth;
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
        double rate = kind.rate(level, pos);
        boolean active = rate > 0;
        double previous = progress;
        // RC1 retries the fully earned crystal after a blocked output, even if pressure fell.
        // A dry collector adds zero progress and stays unlit. Keep the End collector unchanged.
        if (active || (kind == Kind.DEEP_SEA && progress == 1)) {
            progress += rate * CHECK_INTERVAL / MAX_TICKS;
            while (progress>=1) {
                if (!output.isEmpty() && (!output.is(kind.product) || output.getCount()>=output.getMaxStackSize())) {
                    progress=1;
                    break;
                }
                if (output.isEmpty()) output = new ItemStack(kind.product); else output.grow(1);
                progress -= 1;
                level.playSound(null, pos, kind.collectSound, SoundSource.BLOCKS, 0.7F, 1F);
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
        double rate = kind.rate(level, worldPosition);
        String message = "message.singulo." + kind.id;
        player.displayClientMessage(rate > 0
                ? Component.translatable(message + ".rate", Math.round(rate * 100), (int) Math.round(MAX_TICKS / rate / 20))
                : Component.translatable(message + ".idle"), true);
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
            if (!live() || variant.isBlank() || !variant.equals(ItemVariant.of(kind.product))) return 0;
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
    public boolean canTakeItemThroughFace(int slot,ItemStack stack,Direction side){return slot==0 && stack.is(kind.product);}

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
        private final Kind kind;

        CollectorBlock(Kind kind) {
            this(kind, BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(3.5F, 6F)
                    .requiresCorrectToolForDrops().sound(SoundType.METAL).lightLevel(s -> s.getValue(LIT) ? 7 : 0));
        }
        private CollectorBlock(Kind kind, Properties properties) {
            super(properties);
            this.kind = kind;
            registerDefaultState(stateDefinition.any().setValue(LIT, false).setValue(FACING, Direction.NORTH));
        }
        @Override protected com.mojang.serialization.MapCodec<? extends BaseEntityBlock> codec() {
            return simpleCodec(properties -> new CollectorBlock(kind, properties));
        }
        @Override protected RenderShape getRenderShape(BlockState state){return RenderShape.MODEL;}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){builder.add(FACING,LIT);}
        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return s.setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return s.rotate(m.getRotation(s.getValue(FACING)));}
        @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new VoidCollector(kind, pos, state);}
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> t){
            return l.isClientSide?null:createTickerHelper(t,kind.type,(world,pos,state,be)->be.tick(world,pos,state));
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
