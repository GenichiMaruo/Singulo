package io.github.genichimaruo.singulo.construction;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class BlueprintTableBlock extends BaseEntityBlock {
    public static final MapCodec<BlueprintTableBlock> CODEC = simpleCodec(BlueprintTableBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Shapes.or(
            box(1, 0, 1, 15, 2, 15), box(4, 2, 4, 12, 12, 12), box(0, 12, 0, 16, 16, 16));

    private net.minecraft.world.level.block.entity.BlockEntityType<BlueprintTableBlockEntity> type;

    public BlueprintTableBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty()
                && player.getOffhandItem().getItem() instanceof ConstructionBlueprintItem) return InteractionResult.PASS;
        if (level.getBlockEntity(pos) instanceof BlueprintTableBlockEntity table) table.open(player);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    static BlueprintTableBlock registerIsolated(java.util.function.BiPredicate<net.minecraft.server.level.ServerLevel, Player> permission,
            net.minecraft.world.inventory.MenuType<ConstructionScannerMenu> menu) {
        java.util.Objects.requireNonNull(permission);
        java.util.Objects.requireNonNull(menu);
        var id = io.github.genichimaruo.singulo.fabric.SinguloFabric.id("blueprint_table");
        var block = new BlueprintTableBlock(Properties.of().mapColor(net.minecraft.world.level.material.MapColor.SNOW)
                .strength(3.5F, 6.0F).requiresCorrectToolForDrops().sound(net.minecraft.world.level.block.SoundType.METAL).noOcclusion());
        net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.BLOCK, id, block);
        net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.ITEM, id,
                new net.minecraft.world.item.BlockItem(block, new net.minecraft.world.item.Item.Properties()));
        block.type = net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder.<BlueprintTableBlockEntity>create(
                    (pos, state) -> new BlueprintTableBlockEntity(block.type, pos, state, permission, menu), block).build());
        return block;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return type == null ? null : type.create(pos, state);
    }
}
