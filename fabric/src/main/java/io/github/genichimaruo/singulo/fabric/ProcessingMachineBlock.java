package io.github.genichimaruo.singulo.fabric;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorageUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

final class ProcessingMachineBlock extends BaseEntityBlock {
    static final BooleanProperty LIT = BlockStateProperties.LIT;
    static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final MapCodec<ProcessingMachineBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            propertiesCodec(),
            ProcessingStation.CODEC.fieldOf("machine").forGetter(ProcessingMachineBlock::station)
    ).apply(i, ProcessingMachineBlock::new));
    private final ProcessingStation station;

    ProcessingMachineBlock(Properties properties, ProcessingStation station) {
        super(properties);
        this.station = station;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LIT, false));
    }

    ProcessingStation station() { return station; }

    @Override protected MapCodec<ProcessingMachineBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ProcessingMachine(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, entityType(state), ProcessingMachine::tick);
    }

    static BlockEntityType<ProcessingMachine> entityType(BlockState state) {
        var station = ((ProcessingMachineBlock) state.getBlock()).station();
        return station == ProcessingStation.ENCAPSULATOR ? VesselAssembly.ENCAPSULATOR_TYPE : station.laserCooler() ? LaserCooler.TYPE : station.entanglement() ? EntanglementSynthesizer.TYPE
                : station.coolingTower() ? SinguloFabric.COOLING_TOWER_ENTITY : SinguloFabric.MACHINE_ENTITY;
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                        Player player, InteractionHand hand, BlockHitResult hit) {
        if (!level.isClientSide && !stack.is(SinguloFabric.FLUID_CANISTER) && level.getBlockEntity(pos) instanceof ProcessingMachine machine) {
            // The tower shares its existing helium feed with quenching water and lava.
            // Filled buckets transfer a whole bucket or roll back, including the hand exchange.
            var input = station.coolingTower() && (stack.is(Items.WATER_BUCKET) || stack.is(Items.LAVA_BUCKET))
                    ? machine.fluidPort() : machine.waterInput();
            if (input != null && FluidStorageUtil.interactWithFluidStorage(input, player, hand)) {
                return ItemInteractionResult.CONSUME;
            }
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if ((!station.isolatedMenu() || station.laserMenu()) && player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof ProcessingMachine machine) {
            serverPlayer.openMenu(machine);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!level.isClientSide && !state.is(replacement.getBlock()) && level.getBlockEntity(pos) instanceof ProcessingMachine machine) {
            machine.dropStoredItems(level, pos);
        }
        super.onRemove(state, level, pos, replacement, moving);
    }
}
