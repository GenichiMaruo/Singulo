package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

final class AcceleratorCollector extends BlockEntity {
    static final int REQUIRED = 8;
    static Block block;
    private static BlockEntityType<AcceleratorCollector> type;
    private static final String ID = "strange_matter_collector";
    private int progress, side;
    private long expires;
    final Output output = new Output();

    static void register() {
        block = Accelerator.registerBlock(ID, new CollectorBlock());
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, SinguloFabric.id(ID),
                FabricBlockEntityTypeBuilder.create(AcceleratorCollector::new, block).build());
        ItemStorage.SIDED.registerForBlockEntity((be, face) ->
                InventoryStorage.of(be.output, face == null ? Direction.DOWN : face), type);
    }

    private static final class CollectorBlock extends Block implements EntityBlock {
        CollectorBlock() {
            super(Properties.of().strength(3.5F, 6).requiresCorrectToolForDrops());
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(BlockStateProperties.LIT);
        }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new AcceleratorCollector(pos, state);
        }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return !l.isClientSide && type == t ? (level, pos, state, entity) -> {
                var c = (AcceleratorCollector) entity;
                boolean lit = c.ringSize() > 0 && !c.full();
                if (state.getValue(BlockStateProperties.LIT) != lit)
                    level.setBlock(pos, state.setValue(BlockStateProperties.LIT, lit), Block.UPDATE_CLIENTS);
            } : null;
        }
    }

    AcceleratorCollector(BlockPos pos, BlockState state) { super(type, pos, state); }

    final class Output extends SimpleContainer implements WorldlyContainer {
        Output() { super(1); }
        @Override public void setChanged() { super.setChanged(); AcceleratorCollector.this.setChanged(); }
        @Override public int[] getSlotsForFace(Direction side) { return new int[]{0}; }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) { return false; }
        @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) { return false; }
        @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
            return slot == 0 && !isRemoved() && level != null && level.hasChunkAt(worldPosition)
                    && level.getBlockEntity(worldPosition) == AcceleratorCollector.this;
        }
    }

    int progress() { return progress; }
    int ringSize() { return level != null && level.getGameTime() <= expires ? side : 0; }
    void link(int size) {
        side = size;
        expires = level.getGameTime() + 20;
    }

    boolean full() {
        var stack = output.getItem(0);
        return !stack.isEmpty() && (!stack.is(AcceleratorContainment.matter.asItem())
                || stack.getCount() >= Math.min(output.getMaxStackSize(), stack.getMaxStackSize()));
    }

    boolean collect() {
        if (isRemoved() || full()) return false;
        if (++progress == REQUIRED) {
            output.setItem(0, new ItemStack(AcceleratorContainment.matter, output.getItem(0).getCount() + 1));
            progress = 0;
        }
        setChanged();
        return true;
    }

    private void write(CompoundTag tag, HolderLookup.Provider access) {
        var items = new CompoundTag();
        ContainerHelper.saveAllItems(items, NonNullList.of(ItemStack.EMPTY, output.getItem(0)), access);
        items.putInt("Size", 1);
        tag.put("output", items);
        tag.putInt("progress", progress);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider access) {
        super.saveAdditional(tag, access);
        write(tag, access);
    }
    @Override protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        if (level == null || progress == 0 && output.isEmpty()) return;
        var data = new CompoundTag();
        write(data, level.registryAccess());
        BlockEntity.addEntityType(data, getType());
        builder.set(DataComponents.BLOCK_ENTITY_DATA, CustomData.of(data));
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider access) {
        super.loadAdditional(tag, access);
        var items = NonNullList.withSize(1, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag.getCompound("output"), items, access);
        output.setItem(0, items.getFirst());
        progress = Math.clamp(tag.getInt("progress"), 0, REQUIRED - 1);
        side = 0;
        expires = 0;
    }
}
