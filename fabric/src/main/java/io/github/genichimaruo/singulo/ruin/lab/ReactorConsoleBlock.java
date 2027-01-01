package io.github.genichimaruo.singulo.ruin.lab;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.block.SoundType;
import org.jetbrains.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 中央動力炉の制御盤。地下アンドロイド研究所の動力炉の部屋の壁際にある。右クリックで動力炉を起動する
 * （起動の演出のあと、施設の電力が戻る。{@link ReactorConsoleBlockEntity}）。壊せない。
 */
public class ReactorConsoleBlock extends BaseEntityBlock {
    public static final MapCodec<ReactorConsoleBlock> CODEC = simpleCodec(ReactorConsoleBlock::new);
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

    public static ReactorConsoleBlock CONSOLE;
    static BlockEntityType<ReactorConsoleBlockEntity> TYPE;

    /** Register only on the isolated test profile until the full lab progression is ported. */
    public static void registerIsolated() {
        var id = SinguloFabric.id("lab_reactor_console");
        CONSOLE = Registry.register(BuiltInRegistries.BLOCK, id, new ReactorConsoleBlock(
                Properties.of().mapColor(MapColor.SAND).strength(-1, 3_600_000).noLootTable().sound(SoundType.STONE).lightLevel(s -> 5)));
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.create(ReactorConsoleBlockEntity::new, CONSOLE).build());
        ServerTickEvents.END_WORLD_TICK.register(LabPower::tick);
    }

    public ReactorConsoleBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH).setValue(POWERED, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HorizontalDirectionalBlock.FACING, POWERED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, context.getHorizontalDirection().getOpposite());
    }

    /** 型紙を回して置いたとき（研究所の部屋など）にも、向きを部屋に合わせて回す。 */
    @Override
    protected BlockState rotate(BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        return state.setValue(HorizontalDirectionalBlock.FACING, rotation.rotate(state.getValue(HorizontalDirectionalBlock.FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(HorizontalDirectionalBlock.FACING)));
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ReactorConsoleBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, TYPE, ReactorConsoleBlockEntity::serverTick);
    }

    @Override
    public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ReactorConsoleBlockEntity be) {
            be.start((ServerLevel) level, player instanceof ServerPlayer sp ? sp : null);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
