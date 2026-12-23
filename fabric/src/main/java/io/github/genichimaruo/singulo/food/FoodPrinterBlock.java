package io.github.genichimaruo.singulo.food;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.phys.BlockHitResult;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Original printer shape, menu, and tick lifecycle. */
public final class FoodPrinterBlock extends BaseEntityBlock {
    static final BooleanProperty LIT = BlockStateProperties.LIT;
    static final BooleanProperty BOOSTED = BooleanProperty.create("boosted");
    private static final VoxelShape SHAPE = Shapes.or(Block.box(1, 0, 1, 15, 14, 15), Block.box(5, 14, 5, 11, 16, 11));
    private BlockEntityType<FoodPrinterBlockEntity> type;
    private static MenuType<FoodPrinterMenu> menu;
    public static MenuType<FoodPrinterMenu> menu() { return menu; }

    private FoodPrinterBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                .setValue(LIT, false).setValue(BOOSTED, false));
    }

    public static FoodPrinterBlock register() {
        var id = SinguloFabric.id("food_printer");
        var block = Registry.register(BuiltInRegistries.BLOCK, id,
                new FoodPrinterBlock(Properties.of().mapColor(MapColor.SNOW).strength(3.5F, 6)
                        .requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion()
                        .lightLevel(state -> state.getValue(LIT) ? 7 : 0)));
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, new Item.Properties()));
        block.type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.create((pos, state) -> new FoodPrinterBlockEntity(block.type, pos, state), block).build());
        menu = Registry.register(BuiltInRegistries.MENU, id,
                new ExtendedScreenHandlerType<>((window, inventory, pos) -> new FoodPrinterMenu(menu, window, inventory, pos, null),
                        BlockPos.STREAM_CODEC));
        ItemStorage.SIDED.registerForBlockEntity((printer, side) -> printer.automation(), block.type);
        team.reborn.energy.api.EnergyStorage.SIDED.registerForBlockEntity((printer, side) -> printer.energy(), block.type);
        return block;
    }

    public BlockEntityType<FoodPrinterBlockEntity> entityType() { return type; }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(FoodPrinterBlock::new); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING, LIT, BOOSTED);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite());
    }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(BlockStateProperties.HORIZONTAL_FACING, rotation.rotate(state.getValue(BlockStateProperties.HORIZONTAL_FACING)));
    }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(BlockStateProperties.HORIZONTAL_FACING)));
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new FoodPrinterBlockEntity(type, pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? createTickerHelper(type, this.type, FoodPrinterBlockEntity::clientTick)
                : createTickerHelper(type, this.type, FoodPrinterBlockEntity::serverTick);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof FoodPrinterBlockEntity printer)) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer serverPlayer) serverPlayer.openMenu(printer);
        return InteractionResult.CONSUME;
    }
    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!level.isClientSide && !state.is(replacement.getBlock())
                && level.getBlockEntity(pos) instanceof FoodPrinterBlockEntity printer) {
            Containers.dropContents(level, pos, printer.items());
        }
        super.onRemove(state, level, pos, replacement, moving);
    }
}
