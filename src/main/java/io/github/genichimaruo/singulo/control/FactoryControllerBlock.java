package io.github.genichimaruo.singulo.control;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.machine.SimpleMachineBlock;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import java.util.EnumMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 制御ターミナル（0.26.0）のブロック。高さ2ブロックの1つの装置で、下の段がコンピューターの本体（ブロックエンティティ・電力の入口・
 * レッドストーンの出口）、上の段が机の上の画面とキーボード。置いた人が持ち主になる。
 * <ul>
 * <li>置くには上に空きが要る。どちらの段を壊しても両方が消え、下の段だけがアイテムを落とす（クリエイティブで上を壊すと何も落とさない）</li>
 * <li>上の段を使うと、下の段を使ったのと同じ（画面を開く・カードを入れる）</li>
 * <li>プログラムの emit() で決めた強さの信号を、下の段の面ごとに出す（隣のブロックを通して伝える強い信号も同じ強さ）。上の段と、
 * 下の段の上の面（画面に覆われている）からは出さない</li>
 * <li>電力は下の段のどの面からでも入れる。電力がなければプログラムは動かない（{@link FactoryControllerBlockEntity#USE_FE}）</li>
 * </ul>
 */
public class FactoryControllerBlock extends SimpleMachineBlock<FactoryControllerBlockEntity> {
    public static final MapCodec<FactoryControllerBlock> CODEC = simpleCodec(FactoryControllerBlock::new);
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    /** 北を正面にした形（1/16 ブロック。モデルと同じ）。下の段: 台・本体の箱・机の板。上の段: キーボード・画面の足・首・画面の枠・背の板・背の箱・上の灯。 */
    private static final double[][] LOWER = {{1, 0, 1, 15, 1, 15}, {1, 1, 2, 15, 14, 15}, {0, 14, 0, 16, 16, 16}};
    private static final double[][] UPPER = {{2, 0, 1, 14, 1, 6}, {5, 0, 8, 11, 1, 13}, {7, 1, 11, 9, 5, 12}, {1, 4, 9, 15, 15, 11},
            {2, 5, 11, 14, 14, 12}, {4, 6, 12, 12, 12, 13}, {7, 15, 9, 9, 16, 11}};
    private static final Map<Direction, VoxelShape> LOWER_SHAPES = shapes(LOWER), UPPER_SHAPES = shapes(UPPER);

    public FactoryControllerBlock(Properties properties) {
        super(properties, SinguloBlockEntities.FACTORY_CONTROLLER, FactoryControllerBlockEntity::new, FactoryControllerBlockEntity::serverTick);
        registerDefaultState(defaultBlockState().setValue(HALF, DoubleBlockHalf.LOWER));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(HALF);
    }

    /** 北向きの箱を、向き（モデルの y 回し）に合わせて回す。 */
    private static Map<Direction, VoxelShape> shapes(double[][] boxes) {
        Map<Direction, VoxelShape> out = new EnumMap<>(Direction.class);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            VoxelShape shape = Shapes.empty();
            for (double[] b : boxes) {
                double[] p = rotate(b[0], b[2], facing), q = rotate(b[3], b[5], facing);
                shape = Shapes.or(shape, Block.box(Math.min(p[0], q[0]), b[1], Math.min(p[1], q[1]), Math.max(p[0], q[0]), b[4],
                        Math.max(p[1], q[1])));
            }
            out.put(facing, shape.optimize());
        }
        return out;
    }

    private static double[] rotate(double x, double z, Direction facing) {
        return switch (facing) {
            case EAST -> new double[]{16 - z, x};
            case SOUTH -> new double[]{16 - x, 16 - z};
            case WEST -> new double[]{z, 16 - x};
            default -> new double[]{x, z};
        };
    }

    public static boolean lower(BlockState state) {
        return !state.hasProperty(HALF) || state.getValue(HALF) == DoubleBlockHalf.LOWER;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return (lower(state) ? LOWER_SHAPES : UPPER_SHAPES).get(state.getValue(FACING));
    }

    /** 上に置ける空きがなければ置かない。 */
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        if (pos.getY() >= (level.getMaxY() + 1) - 1 || !level.getBlockState(pos.above()).canBeReplaced(context)) {
            return null;
        }
        BlockState state = super.getStateForPlacement(context);
        return state == null ? null : state.setValue(HALF, DoubleBlockHalf.LOWER);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!lower(state)) return;
        level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
        if (!level.isClientSide() && placer instanceof Player player && level.getBlockEntity(pos) instanceof FactoryControllerBlockEntity be
                && be.owner() == null) {
            be.setOwner(player.getUUID());
        }
    }

    /** もう一方の段がなくなれば消える（アイテムは下の段の戦利品表だけが落とす）。上の段は下の段の向きと灯に合わせる。 */
    @Override
    protected BlockState updateShape(BlockState state, net.minecraft.world.level.LevelReader level,
                                     net.minecraft.world.level.ScheduledTickAccess ticks, BlockPos pos, Direction direction,
                                     BlockPos neighborPos, BlockState neighbor, net.minecraft.util.RandomSource random) {
        boolean lower = lower(state);
        if (direction.getAxis() == Direction.Axis.Y && lower == (direction == Direction.UP)) {
            if (!neighbor.is(this) || lower(neighbor) == lower) {
                return Blocks.AIR.defaultBlockState();
            }
            if (!lower) {
                return state.setValue(FACING, neighbor.getValue(FACING)).setValue(LIT, neighbor.getValue(LIT));
            }
        }
        return super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random);
    }

    /** 上の段を壊すとき、ターミナルのドロップは下の段を採掘できる道具に限る。 */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && !lower(state)) {
            BlockPos below = pos.below();
            BlockState base = level.getBlockState(below);
            if (base.is(this) && lower(base) && (player.isCreative() || !player.hasCorrectToolForDrops(base, level, below))) {
                level.setBlock(below, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                level.levelEvent(player, 2001, below, Block.getId(base));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /** 上の段を使うと、下の段を使ったのと同じ。 */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!lower(state)) {
            BlockState base = level.getBlockState(pos.below());
            return base.is(this) && lower(base) ? base.useWithoutItem(level, player, hit.withPosition(pos.below())) : InteractionResult.PASS;
        }
        return super.useWithoutItem(state, level, pos, player, hit);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (!lower(state)) {
            BlockState base = level.getBlockState(pos.below());
            return base.is(this) && lower(base) ? base.useItemOn(stack, level, player, hand, hit.withPosition(pos.below()))
                    : InteractionResult.PASS;
        }
        return super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return lower(state) ? super.newBlockEntity(pos, state) : null;
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    /** direction は、問い合わせた隣のブロックからこのブロックへの向き（触れている面はその逆）。上の段は出さない。 */
    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return lower(state) && level.getBlockEntity(pos) instanceof FactoryControllerBlockEntity be ? be.output(direction.getOpposite()) : 0;
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return getSignal(state, level, pos, direction);
    }
}
