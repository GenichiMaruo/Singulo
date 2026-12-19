package io.github.genichimaruo.singulo.construction;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;

final class OpenPitStationBlock extends BaseEntityBlock {
    private BlockEntityType<OpenPitStationBlockEntity> type;

    private OpenPitStationBlock(Properties properties) { super(properties); }

    static OpenPitStationBlock registerIsolated() {
        var id = SinguloFabric.id("open_pit_station");
        var block = Registry.register(BuiltInRegistries.BLOCK, id, new OpenPitStationBlock(Properties.of().strength(3.5F, 6.0F)));
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, new Item.Properties()));
        block.type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.<OpenPitStationBlockEntity>create((p, s) -> new OpenPitStationBlockEntity(block.type, p, s), block).build());
        team.reborn.energy.api.EnergyStorage.SIDED.registerForBlockEntity((station, side) -> station.power(), block.type);
        return block;
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(OpenPitStationBlock::new); }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(BlockStateProperties.HORIZONTAL_FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, c.getHorizontalDirection().getOpposite());
    }

    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return type.create(p, s); }

    @Override public void setPlacedBy(Level level, BlockPos p, BlockState s, LivingEntity placer, ItemStack stack) {
        if (level instanceof ServerLevel && placer instanceof Player player
                && level.getBlockEntity(p) instanceof OpenPitStationBlockEntity station) station.claim(player);
    }

    @Override protected net.minecraft.world.ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level level,
            BlockPos p, Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        if (!(stack.getItem() instanceof StationModuleItem)) return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level instanceof ServerLevel && level.getBlockEntity(p) instanceof OpenPitStationBlockEntity station)
            return station.install(player, stack) ? net.minecraft.world.ItemInteractionResult.CONSUME : net.minecraft.world.ItemInteractionResult.FAIL;
        return net.minecraft.world.ItemInteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos p, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel && level.getBlockEntity(p) instanceof OpenPitStationBlockEntity station) {
            if (player.isShiftKeyDown()) {
                station.openOutput(player);
                return InteractionResult.CONSUME;
            }
            return station.toggle(player) ? InteractionResult.CONSUME : InteractionResult.FAIL;
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!next.is(this) && level instanceof ServerLevel server
                && level.getBlockEntity(pos) instanceof OpenPitStationBlockEntity station) {
            station.recoverContents(server);
        }
        super.onRemove(state, level, pos, next, moving);
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState s, BlockEntityType<T> actual) {
        return level instanceof ServerLevel server ? createTickerHelper(actual, type, (l, p, state, station) -> {
            station.survey(server);
            station.recruit(server);
            if (server.getGameTime() % 20 == 0) station.routeOutput(server);
        }) : null;
    }
}
