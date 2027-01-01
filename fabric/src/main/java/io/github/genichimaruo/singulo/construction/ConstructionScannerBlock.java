package io.github.genichimaruo.singulo.construction;

import com.mojang.serialization.MapCodec;
import org.jetbrains.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;

public final class ConstructionScannerBlock extends BaseEntityBlock {
    public static final MapCodec<ConstructionScannerBlock> CODEC = simpleCodec(ConstructionScannerBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private BlockEntityType<ConstructionScannerBlockEntity> type;

    public ConstructionScannerBlock(Properties properties) {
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

    // No unfinished GUI or network action is installed in an ordinary world.
    static ConstructionScannerBlock registerIsolated(java.util.function.BiPredicate<ServerLevel, Player> permission,
            net.minecraft.world.inventory.MenuType<ConstructionScannerMenu> menu) {
        java.util.Objects.requireNonNull(permission);
        java.util.Objects.requireNonNull(menu);
        var id = io.github.genichimaruo.singulo.fabric.SinguloFabric.id("construction_scanner");
        var block = new ConstructionScannerBlock(Properties.of()
                .mapColor(net.minecraft.world.level.material.MapColor.SNOW).strength(3.5F, 6.0F)
                .requiresCorrectToolForDrops().sound(net.minecraft.world.level.block.SoundType.METAL).noOcclusion());
        net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.BLOCK, id, block);
        net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.ITEM, id,
                new net.minecraft.world.item.BlockItem(block, new net.minecraft.world.item.Item.Properties()));
        block.type = net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder.<ConstructionScannerBlockEntity>create(
                    (pos, state) -> new ConstructionScannerBlockEntity(block.type, pos, state, permission, menu), block).build());
        team.reborn.energy.api.EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.power(), block.type);
        return block;
    }

    @Override
    protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, net.minecraft.world.phys.BlockHitResult hit) {
        if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty()
                && player.getOffhandItem().getItem() instanceof ConstructionBlueprintItem)
            return net.minecraft.world.InteractionResult.PASS;
        if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof ConstructionScannerBlockEntity scanner && scanner.allowed(player))
            serverPlayer.openMenu(scanner);
        return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return type == null ? null : type.create(pos, state);
    }

    @Override
    @Nullable
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level instanceof ServerLevel server && this.type != null ? createTickerHelper(type, this.type,
                (l, p, s, be) -> be.tick(server)) : null;
    }
}
