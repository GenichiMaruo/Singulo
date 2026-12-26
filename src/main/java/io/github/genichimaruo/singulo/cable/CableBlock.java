package io.github.genichimaruo.singulo.cable;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;

import io.github.genichimaruo.singulo.energy.EnergyText;

import com.mojang.serialization.MapCodec;
import java.util.EnumMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.capabilities.Capabilities;

/**
 * エネルギーケーブル。隣のケーブル（種類を問わない）と、電力を扱うブロックに自動で接続する。
 * capacity は1 tick に運べる量、lossPerBlock は1ブロックごとの損失の割合。
 * 実際に電力が通っている道だけが光る（{@link CableBlockEntity} が通った面と量をクライアントへ送り、描画で光らせる）。
 */
public class CableBlock extends BaseEntityBlock implements io.github.genichimaruo.singulo.compat.RemovalAwareBlock, io.github.genichimaruo.singulo.compat.BlockTooltip, SimpleWaterloggedBlock {
    public static final Map<Direction, BooleanProperty> CONNECTIONS = new EnumMap<>(Direction.class);
    public static final net.minecraft.world.level.block.state.properties.EnumProperty<CableProfile.Straight> STRAIGHT =
            net.minecraft.world.level.block.state.properties.EnumProperty.create("straight", CableProfile.Straight.class);

    static {
        CONNECTIONS.put(Direction.NORTH, BlockStateProperties.NORTH);
        CONNECTIONS.put(Direction.SOUTH, BlockStateProperties.SOUTH);
        CONNECTIONS.put(Direction.EAST, BlockStateProperties.EAST);
        CONNECTIONS.put(Direction.WEST, BlockStateProperties.WEST);
        CONNECTIONS.put(Direction.UP, BlockStateProperties.UP);
        CONNECTIONS.put(Direction.DOWN, BlockStateProperties.DOWN);
    }

    // EnumMap の走査順は Direction の宣言順。形の照会ごとに6つの Map.Entry を作らない。
    private static final BooleanProperty[] ARMS = CONNECTIONS.values().toArray(BooleanProperty[]::new);
    private static final Direction[] FACES = Direction.values();
    private static final int ALONG_X = pair(Direction.EAST);
    private static final int ALONG_Y = pair(Direction.UP);
    private static final int ALONG_Z = pair(Direction.SOUTH);

    private static int pair(Direction side) {
        return 1 << side.ordinal() | 1 << side.getOpposite().ordinal();
    }

    static int connectionMask(BlockState state) {
        int sides = 0;
        for (int i = 0; i < ARMS.length; i++) {
            if (state.getValue(ARMS[i])) sides |= 1 << i;
        }
        return sides;
    }

    private final java.util.function.LongSupplier capacity;
    private final java.util.function.DoubleSupplier lossPerBlock;
    private final CableProfile profile;

    public CableBlock(Properties properties, long capacity, double lossPerBlock, CableProfile profile) {
        this(properties, () -> capacity, () -> lossPerBlock, profile);
    }

    public CableBlock(Properties properties, java.util.function.LongSupplier capacity, java.util.function.DoubleSupplier lossPerBlock, CableProfile profile) {
        super(properties);
        this.capacity = capacity;
        this.lossPerBlock = lossPerBlock;
        this.profile = profile;
        BlockState state = stateDefinition.any();
        for (BooleanProperty p : CONNECTIONS.values()) {
            state = state.setValue(p, false);
        }
        registerDefaultState(state.setValue(WATERLOGGED, false).setValue(STRAIGHT, CableProfile.Straight.NONE)
                .setValue(ConduitCover.PROPERTY, ConduitCover.State.NONE));
    }

    public CableProfile profile() {
        return profile;
    }

    /** つながり方から、まっすぐ1本だけ通っているかを決める（中心の形を腕と同じ断面にするため）。 */
    public static BlockState withStraight(BlockState state) {
        int sides = connectionMask(state);
        CableProfile.Straight s = CableProfile.Straight.NONE;
        if (sides == ALONG_X) s = CableProfile.Straight.X;
        else if (sides == ALONG_Y) s = CableProfile.Straight.Y;
        else if (sides == ALONG_Z) s = CableProfile.Straight.Z;
        return state.setValue(STRAIGHT, s);
    }

    /** 1 tick に運べる量。Long.MAX_VALUE は上限なし。 */
    public long capacity() {
        return capacity.getAsLong();
    }

    @Override
    public void appendHoverText(net.minecraft.world.item.ItemStack stack, net.minecraft.world.item.Item.TooltipContext context,
                                java.util.List<net.minecraft.network.chat.Component> lines, net.minecraft.world.item.TooltipFlag flag) {
        lines.add(net.minecraft.network.chat.Component.translatable("tooltip.singulo.cable_rate",
                EnergyText.of(capacity()), EnergyText.of(lossPerBlock() * 100)).withStyle(net.minecraft.ChatFormatting.AQUA));
    }

    public double lossPerBlock() {
        return lossPerBlock.getAsDouble();
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(p -> new CableBlock(p, capacity, lossPerBlock, profile));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        CONNECTIONS.values().forEach(builder::add);
        builder.add(STRAIGHT, ConduitCover.PROPERTY, WATERLOGGED);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape(state, profile);
    }

    static VoxelShape shape(BlockState state, CableProfile profile) {
        // 見た目と同じ形: 断面を伸ばした腕と、中心（まっすぐなら腕と同じ断面、分かれ目なら断面を囲む箱）
        return ConduitCover.shape(state, profile.shape(state));
    }

    // ------------------------------------------------------------------ カバー（{@link ConduitCover}）

    @Override
    protected net.minecraft.world.InteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state, Level level,
            BlockPos pos, net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand,
            net.minecraft.world.phys.BlockHitResult hit) {
        return ConduitCover.use(stack, state, level, pos, player, hand, hit);
    }

    /** はめ込みの次の tick に、ブロック入りの状態にする（{@link ConduitCover#settle}）。 */
    @Override
    protected void tick(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos, net.minecraft.util.RandomSource random) {
        ConduitCover.settle(state, level, pos);
    }

    /** ブロック入りのカバーは、はめ込んだブロックと同じ爆発への強さ（{@link ConduitCover#explosionResistance}）。 */
    @Override
    public float getExplosionResistance(BlockState state, BlockGetter level, BlockPos pos, net.minecraft.world.level.Explosion explosion) {
        return ConduitCover.explosionResistance(state, level, pos, explosion, super.getExplosionResistance(state, level, pos, explosion));
    }

    /** カバーがあれば、壊してもケーブルは残し、カバーを1つずつ外す（{@link ConduitCover#breakCover}）。 */
    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, net.minecraft.world.entity.player.Player player,
                                       net.minecraft.world.item.ItemStack tool, boolean willHarvest, net.minecraft.world.level.material.FluidState fluid) {
        return !ConduitCover.breakCover(state, level, pos, player) && super.onDestroyedByPlayer(state, level, pos, player, tool, willHarvest, fluid);
    }

    @Override
    protected float getDestroyProgress(BlockState state, net.minecraft.world.entity.player.Player player, BlockGetter level, BlockPos pos) {
        return ConduitCover.destroyProgress(state, player, level, pos, super.getDestroyProgress(state, player, level, pos));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return ConduitCover.collision(state, super.getCollisionShape(state, level, pos, context));
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state) {
        return ConduitCover.occlusion(state);
    }

    /** ブロック・ガラス入りのカバーは、はめ込んだブロックと同じに、ウィザーやエンダードラゴンに壊されない（コラプサー強化ブロックなど）。 */
    @Override
    public boolean canEntityDestroy(BlockState state, BlockGetter level, BlockPos pos, net.minecraft.world.entity.Entity entity) {
        return ConduitCover.canEntityDestroy(state, level, pos, entity, super.canEntityDestroy(state, level, pos, entity));
    }

    /** 光るブロックをはめ込んだカバーは、そのブロックと同じに光る（明るさは場所ごとに違うので、状態だけでは決まらない）。 */
    @Override
    public boolean hasDynamicLightEmission(BlockState state) {
        return ConduitCover.inlaid(state);
    }

    @Override
    public int getLightEmission(BlockState state, BlockGetter level, BlockPos pos) {
        return ConduitCover.inlaid(state) ? ConduitCover.lightEmission(state, level, pos) : super.getLightEmission(state, level, pos);
    }

    @Override
    public net.minecraft.world.level.block.SoundType getSoundType(BlockState state, net.minecraft.world.level.LevelReader level, BlockPos pos,
            net.minecraft.world.entity.@Nullable Entity entity) {
        BlockState inlay = ConduitCover.materialAt(state, level, pos);
        if (inlay != null) {
            return inlay.getSoundType(level, pos, entity);
        }
        return super.getSoundType(state, level, pos, entity);
    }

    /** 枠だけ・カバーなしは光を通し、隣に陰を落とさない（ガラスのように）。ブロック入りはふつうのブロックと同じ。 */
    @Override
    protected boolean propagatesSkylightDown(BlockState state) {
        return !state.getValue(WATERLOGGED) && (ConduitCover.passesLight(state) || super.propagatesSkylightDown(state));
    }

    @Override
    protected int getLightDampening(BlockState state) {
        return ConduitCover.passesLight(state) && !state.getValue(WATERLOGGED) ? 0 : super.getLightDampening(state);
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return ConduitCover.passesLight(state) ? 1.0F : super.getShadeBrightness(state, level, pos);
    }


    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = defaultBlockState().setValue(WATERLOGGED, context.getLevel().getFluidState(context.getClickedPos()).is(Fluids.WATER));
        for (Direction dir : FACES) {
            state = state.setValue(CONNECTIONS.get(dir), connects(context.getLevel(), context.getClickedPos(), dir));
        }
        return withStraight(state);
    }

    @Override
    protected BlockState updateShape(BlockState state, net.minecraft.world.level.LevelReader level, net.minecraft.world.level.ScheduledTickAccess ticks, BlockPos pos, Direction dir, BlockPos neighborPos, BlockState neighborState, net.minecraft.util.RandomSource random) {
        if (state.getValue(WATERLOGGED)) ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        if (level.getBlockEntity(pos) instanceof CableBlockEntity cable) {
            cable.invalidateForNeighbor(neighborPos);
        }
        return withStraight(state.setValue(CONNECTIONS.get(dir), level instanceof Level l ? connects(l, pos, dir)
                : neighborState.getBlock() instanceof CableBlock));
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, net.minecraft.world.level.redstone.Orientation fromPos, boolean moving) {
        // ブロックエンティティだけが変わった場合（装置の設置直後など）も接続を取り直す
        if (level.getBlockEntity(pos) instanceof CableBlockEntity cable) {
            for (Direction direction : Direction.values()) cable.invalidateForNeighbor(pos.relative(direction));
        }
        BlockState updated = state;
        for (Direction dir : FACES) {
            updated = updated.setValue(CONNECTIONS.get(dir), connects(level, pos, dir));
        }
        updated = withStraight(updated);
        if (updated != state) {
            level.setBlock(pos, updated, Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public void beforeEntityRemoval(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        ConduitCover.dropOnRemove(state, level, pos, newState);
        if (!state.is(newState.getBlock())) {
            if (level.isClientSide()) CableBlockEntity.clearConnectedDisplay(level,pos);
            else if (level.getBlockEntity(pos) instanceof CableBlockEntity cable) cable.invalidateNetwork();
        }
    }

    static boolean connects(Level level, BlockPos pos, Direction dir) {
        BlockPos other = pos.relative(dir);
        if (!LoadedChunks.at(level, other)) return false;
        if (level.getBlockState(other).getBlock() instanceof CableBlock) {
            return true;
        }
        return level.getCapability(Capabilities.Energy.BLOCK, other, dir.getOpposite()) != null;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CableBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> net.minecraft.world.level.block.entity.@Nullable BlockEntityTicker<T> getTicker(
            Level level, BlockState state, net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        // A central network publishes active display samples; individual cable blocks never tick.
        return null;
    }
}
