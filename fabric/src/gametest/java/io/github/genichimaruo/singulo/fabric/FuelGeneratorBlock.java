package io.github.genichimaruo.singulo.fabric;

import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/** GameTest registration only. Never creates a BlockItem or grants a recipe. */
final class FuelGeneratorBlock extends BaseEntityBlock {
    private static final BooleanProperty BOOSTED = BooleanProperty.create("boosted");
    private static final MapCodec<FuelGeneratorBlock> CODEC = simpleCodec(FuelGeneratorBlock::new);
    private BlockEntityType<FuelGenerator> type;

    private FuelGeneratorBlock(Properties settings) {
        super(settings);
        registerDefaultState(stateDefinition.any().setValue(HORIZONTAL_FACING, Direction.NORTH)
                .setValue(LIT, false).setValue(BOOSTED, false));
    }

    static void register(FuelGenerator.Kind kind) {
        var id = SinguloFabric.id(kind.id);
        var block = Registry.register(BuiltInRegistries.BLOCK, id, new FuelGeneratorBlock(
                Properties.of().mapColor(MapColor.SNOW).strength(3.5F, 6.0F).requiresCorrectToolForDrops()
                        .sound(SoundType.METAL).lightLevel(s -> s.getValue(LIT) ? 7 : 0)));
        block.type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.<FuelGenerator>create(
                        (pos, state) -> new FuelGenerator(block.type, pos, state, kind), block).build());
        MachinePorts.register(block.type);
        ItemStorage.SIDED.registerForBlockEntity((be, face) ->
                InventoryStorage.of(be.slots, face == null ? Direction.UP : face), block.type);
    }

    @Override protected MapCodec<FuelGeneratorBlock> codec() { return CODEC; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HORIZONTAL_FACING, LIT, BOOSTED);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(HORIZONTAL_FACING, rotation.rotate(state.getValue(HORIZONTAL_FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(HORIZONTAL_FACING)));
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return type.create(pos, state);
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual) {
        return level.isClientSide ? null : createTickerHelper(actual, type, FuelGenerator::tick);
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!next.is(this) && !level.isClientSide && level.getBlockEntity(pos) instanceof FuelGenerator be) {
            for (int i = 0; i < 2; i++) Block.popResource(level, pos, be.slots.removeItemNoUpdate(i));
        }
        super.onRemove(state, level, pos, next, moving);
    }
}
