package io.github.genichimaruo.singulo.gravity;

import com.mojang.serialization.MapCodec;
import java.util.Map;
import java.util.EnumMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Original lift plate and redstone state. Registered in ordinary Fabric worlds. */
public final class FabricGravityLiftBlock extends Block implements EntityBlock {
    static BlockEntityType<FabricGravityLift> TYPE;

    public static void register(java.util.List<net.minecraft.world.item.Item> items) {
        var id = io.github.genichimaruo.singulo.fabric.SinguloFabric.id("gravity_lift");
        var block = Registry.register(BuiltInRegistries.BLOCK, id,
                new FabricGravityLiftBlock(Properties.of().strength(3).noOcclusion().lightLevel(s -> s.getValue(LIT) ? 9 : 0)));
        items.add(Registry.register(BuiltInRegistries.ITEM, id,
                new net.minecraft.world.item.BlockItem(block, new net.minecraft.world.item.Item.Properties())));
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder.create(FabricGravityLift::new, block).build());
        team.reborn.energy.api.EnergyStorage.SIDED.registerForBlockEntity((entity, side) -> entity.energy, TYPE);
        GravityLiftMenu.register();
    }

    public static final MapCodec<FabricGravityLiftBlock> CODEC = simpleCodec(FabricGravityLiftBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    /** 横向きのリフトを斜め上（45度）へ傾けたか。 */
    public static final BooleanProperty ANGLED = BooleanProperty.create("angled");
    /** 流れの向き: false で台から離れる向き、true で台へ近づく向き。 */
    public static final BooleanProperty REVERSE = BooleanProperty.create("reverse");
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    /** 昇降路が出ているか（電力があり、止められていない。サーバーが決める）。 */
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        SHAPES.put(Direction.UP, Block.box(0, 0, 0, 16, 5, 16));
        SHAPES.put(Direction.DOWN, Block.box(0, 11, 0, 16, 16, 16));
        SHAPES.put(Direction.NORTH, Block.box(0, 0, 11, 16, 16, 16));
        SHAPES.put(Direction.SOUTH, Block.box(0, 0, 0, 16, 16, 5));
        SHAPES.put(Direction.WEST, Block.box(11, 0, 0, 16, 16, 16));
        SHAPES.put(Direction.EAST, Block.box(0, 0, 0, 5, 16, 16));
    }

    public FabricGravityLiftBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP).setValue(ANGLED, false).setValue(REVERSE, false)
                .setValue(POWERED, false).setValue(LIT, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ANGLED, REVERSE, POWERED, LIT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace())
                .setValue(POWERED, context.getLevel().hasNeighborSignal(context.getClickedPos()));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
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
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        super.neighborChanged(state, level, pos, block, from, moving);
        if (level.isClientSide) return;
        boolean powered = level.hasNeighborSignal(pos);
        if (powered != state.getValue(POWERED)) {
            level.setBlock(pos, state.setValue(POWERED, powered), Block.UPDATE_ALL);
        }
        if (level.getBlockEntity(pos) instanceof FabricGravityLift be) be.rescanSoon();
    }

    @Override
    protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            net.minecraft.world.entity.player.Player player, net.minecraft.world.phys.BlockHitResult hit) {
        if (level.isClientSide) return net.minecraft.world.InteractionResult.SUCCESS;
        if (!(player instanceof net.minecraft.server.level.ServerPlayer sp)
                || !(level.getBlockEntity(pos) instanceof FabricGravityLift lift)
                || !GravityLiftMenu.allowed(sp, lift)) return net.minecraft.world.InteractionResult.PASS;
        sp.openMenu(new net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory<BlockPos>() {
            @Override public BlockPos getScreenOpeningData(net.minecraft.server.level.ServerPlayer player) { return pos; }
            @Override public net.minecraft.network.chat.Component getDisplayName() { return getName(); }
            @Override public GravityLiftMenu createMenu(int id, net.minecraft.world.entity.player.Inventory inv,
                    net.minecraft.world.entity.player.Player player) { return new GravityLiftMenu(id, pos, lift); }
        });
        return net.minecraft.world.InteractionResult.CONSUME;
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new FabricGravityLift(pos, state); }

    @SuppressWarnings("unchecked")
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return type == TYPE ? (l, p, s, be) -> FabricGravityLift.tick(l, p, s, (FabricGravityLift) be) : null;
    }
}
