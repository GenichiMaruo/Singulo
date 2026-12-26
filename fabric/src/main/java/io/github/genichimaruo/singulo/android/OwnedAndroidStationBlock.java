package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.fabric.ShieldTower;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.material.MapColor;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import team.reborn.energy.api.EnergyStorage;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

public final class OwnedAndroidStationBlock extends BaseEntityBlock {
    static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    static final BooleanProperty LIT = BlockStateProperties.LIT;
    static final BooleanProperty BOOSTED = BooleanProperty.create("boosted");
    private BlockEntityType<OwnedAndroidStation> type;
    private static final MapCodec<OwnedAndroidStationBlock> CODEC = simpleCodec(OwnedAndroidStationBlock::new);

    OwnedAndroidStationBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LIT, false).setValue(BOOSTED, false));
    }

    @Override protected MapCodec<OwnedAndroidStationBlock> codec() { return CODEC; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT, BOOSTED);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    public static OwnedAndroidStationBlock register(RuinAndroidRegistration variants, MenuType<OwnedAndroidStationMenu> menu) {
        var id = SinguloFabric.id("android_station");
        var block = new OwnedAndroidStationBlock(Properties.of().mapColor(MapColor.SNOW).strength(3.5F, 6.0F)
                .requiresCorrectToolForDrops().sound(SoundType.METAL).lightLevel(s -> s.getValue(LIT) ? 7 : 0));
        Registry.register(BuiltInRegistries.BLOCK, id, block);
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, new Item.Properties()));
        block.type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.<OwnedAndroidStation>create((pos, state) -> new OwnedAndroidStation(block.type, pos, state) {
                    @Override protected RuinAndroid createAndroid(net.minecraft.server.level.ServerLevel level, RuinAndroidKind kind) {
                        return switch (kind) {
                            case BLADE -> variants.blade().create(level);
                            case WHIP -> variants.whip().create(level);
                            case SABER -> variants.saber().create(level);
                        };
                    }
                    @Override protected MenuType<OwnedAndroidStationMenu> menuType() { return menu; }
                    @Override protected boolean useOriginalSharing() { return true; }
                }, block).build());
        EnergyStorage.SIDED.registerForBlockEntity((station, side) -> station.powerInput(), block.type);
        ItemStorage.SIDED.registerForBlockEntity((station, side) -> station.supplies, block.type);
        // Vanilla bypasses block use when crouching with an item. Only intercept station supplies.
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            var pos = hit.getBlockPos();
            if (!player.isSecondaryUseActive() || player.isSpectator() || !player.isAlive()
                    || !world.isLoaded(pos) || !world.getBlockState(pos).is(block)) return InteractionResult.PASS;
            var held = player.getItemInHand(hand);
            int slot = OwnedAndroidStation.quickSlot(held);
            if (slot < 0 || player.getCooldowns().isOnCooldown(held.getItem())) return InteractionResult.PASS;
            if (world.isClientSide) return InteractionResult.SUCCESS;
            if (!(player instanceof ServerPlayer server) || !player.canInteractWithBlock(pos, 1.0)
                    || !world.mayInteract(player, pos) || ShieldTower.locked(world, pos, player)
                    || !(world.getBlockEntity(pos) instanceof OwnedAndroidStation station)) return InteractionResult.FAIL;
            station.quickInsert(server, held, slot);
            return InteractionResult.CONSUME;
        });
        return block;
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return type == null ? null : type.create(pos, state); }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> requested) {
        if (level.isClientSide || type == null) return null;
        return createTickerHelper(requested, type, (world, pos, current, station) -> {
            if (!(world instanceof net.minecraft.server.level.ServerLevel server)) return;
            station.tick(server);
            boolean lit = station.powerInput().getAmount() > 0;
            if (lit != current.getValue(LIT)) world.setBlock(pos, current.setValue(LIT, lit), Block.UPDATE_CLIENTS);
        });
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer instanceof Player player && level.getBlockEntity(pos) instanceof OwnedAndroidStation station) station.claim(player);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof OwnedAndroidStation station) {
            if (station.mayOperate(player)) serverPlayer.openMenu(station);
            else player.displayClientMessage(net.minecraft.network.chat.Component.translatable("gui.singulo.android_station.locked"), true);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof OwnedAndroidStation station ? station.comparatorSignal() : 0;
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean piston) {
        if (!state.is(replacement.getBlock()) && level instanceof net.minecraft.server.level.ServerLevel server
                && level.getBlockEntity(pos) instanceof OwnedAndroidStation station) {
            station.unbindOnBreak(server);
            Containers.dropContents(level, pos, station.slots());
        }
        super.onRemove(state, level, pos, replacement, piston);
    }
}
