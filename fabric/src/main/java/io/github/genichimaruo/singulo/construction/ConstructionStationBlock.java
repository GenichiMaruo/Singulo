package io.github.genichimaruo.singulo.construction;

import com.mojang.serialization.MapCodec;
import org.jetbrains.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;

public class ConstructionStationBlock extends BaseEntityBlock {
    public static final MapCodec<ConstructionStationBlock> CODEC = simpleCodec(ConstructionStationBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private BlockEntityType<ConstructionStationBlockEntity> type;

    public ConstructionStationBlock(Properties properties) {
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
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (!level.isClientSide && placer instanceof Player && level.getBlockEntity(pos) instanceof ConstructionStationBlockEntity be) {
            be.claim((Player) placer);
        }
    }

    static ConstructionStationBlock registerIsolated(ConstructionStationBlockEntity.Protection permission) {
        java.util.Objects.requireNonNull(permission);
        var menu = ConstructionMenu.registerIsolated();
        var id = io.github.genichimaruo.singulo.fabric.SinguloFabric.id("construction_station");
        var block = new ConstructionStationBlock(Properties.of().mapColor(net.minecraft.world.level.material.MapColor.SNOW)
                .strength(3.5F, 6.0F).requiresCorrectToolForDrops().sound(net.minecraft.world.level.block.SoundType.METAL).noOcclusion());
        net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.BLOCK, id, block);
        net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.ITEM, id,
                new net.minecraft.world.item.BlockItem(block, new net.minecraft.world.item.Item.Properties()));
        block.type = net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder.<ConstructionStationBlockEntity>create(
                    (pos, state) -> new ConstructionStationBlockEntity(block.type, pos, state, permission, menu), block).build());
        team.reborn.energy.api.EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.power(), block.type);
        return block;
    }

    @Override
    protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, net.minecraft.world.phys.BlockHitResult hit) {
        if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof ConstructionStationBlockEntity station && station.allowed(player))
            serverPlayer.openMenu(station);
        return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual) {
        return level instanceof ServerLevel server && type != null
                ? createTickerHelper(actual, type, (ignored, pos, blockState, station) -> station.tickModules(server))
                : null;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return type == null ? null : type.create(pos, state);
    }
}
