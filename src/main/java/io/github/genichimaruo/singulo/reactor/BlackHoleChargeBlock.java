package io.github.genichimaruo.singulo.reactor;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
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
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 設置型ブラックホール爆弾。床・壁・天井の、右クリックした面に貼り付く。右クリックで画面を開き、質量ペレットを入れて秒読みを始める。
 * 中身・秒読み・起爆は {@link BlackHoleChargeBlockEntity}。lit は秒読みの間だけ true。
 */
public class BlackHoleChargeBlock extends BaseEntityBlock {
    public static final EnumProperty<AttachFace> FACE = BlockStateProperties.ATTACH_FACE;
    /** 壁では貼り付いた面の向き、床と天井では置いた人の向き。 */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    private static final VoxelShape FLOOR = Shapes.or(Block.box(1, 0, 1, 15, 4, 15), Block.box(3, 4, 3, 13, 12.5, 13));
    private static final VoxelShape CEILING = Shapes.or(Block.box(1, 12, 1, 15, 16, 15), Block.box(3, 3.5, 3, 13, 12, 13));
    private static final VoxelShape SOUTH = Shapes.or(Block.box(1, 1, 0, 15, 15, 4), Block.box(3, 3, 4, 13, 13, 12.5));
    private static final VoxelShape NORTH = Shapes.or(Block.box(1, 1, 12, 15, 15, 16), Block.box(3, 3, 3.5, 13, 13, 12));
    private static final VoxelShape EAST = Shapes.or(Block.box(0, 1, 1, 4, 15, 15), Block.box(4, 3, 3, 12.5, 13, 13));
    private static final VoxelShape WEST = Shapes.or(Block.box(12, 1, 1, 16, 15, 15), Block.box(3.5, 3, 3, 12, 13, 13));

    public BlackHoleChargeBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACE, AttachFace.FLOOR).setValue(FACING, Direction.NORTH).setValue(LIT, false));
    }


    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACE, FACING, LIT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction side = context.getClickedFace();
        return side.getAxis().isHorizontal() ? defaultBlockState().setValue(FACE, AttachFace.WALL).setValue(FACING, side)
                : defaultBlockState().setValue(FACE, side == Direction.UP ? AttachFace.FLOOR : AttachFace.CEILING)
                        .setValue(FACING, context.getHorizontalDirection());
    }

    /** 床に置いたモデルを回す角度（ブロックステートの x と y。tools/black_hole_charge_models.py と同じ）。 */
    public static int tilt(BlockState state) {
        return switch (state.getValue(FACE)) {
            case FLOOR -> 0;
            case WALL -> 270;
            case CEILING -> 180;
        };
    }

    public static int turn(BlockState state) {
        int yaw = (int) state.getValue(FACING).toYRot();
        return state.getValue(FACE) == AttachFace.WALL ? yaw : (yaw + 180) % 360;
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
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACE)) {
            case FLOOR -> FLOOR;
            case CEILING -> CEILING;
            case WALL -> switch (state.getValue(FACING)) {
                case NORTH -> NORTH;
                case EAST -> EAST;
                case WEST -> WEST;
                default -> SOUTH;
            };
        };
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        if (player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof BlackHoleChargeBlockEntity be) {
            if (be.mayUse(sp)) {
                net.minecraftforge.network.NetworkHooks.openScreen(sp, be, pos);
            } else {
                sp.displayClientMessage(Component.translatable("message.singulo.black_hole_charge.locked"), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** 信号の出ている所に置いても起爆しない。置いたあとに信号が入ったときだけ秒読みを始める。 */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof BlackHoleChargeBlockEntity be) {
            be.setPowered(level.hasNeighborSignal(pos));
            be.setOwner(placer instanceof Player player ? player.getUUID() : null);
        }
    }

    /** 持ち主専用の爆弾をほかの人が壊したときは、アイテムを渡さない。ブロックが消えるときに {@link #onRemove} で開く。 */
    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, boolean willHarvest, FluidState fluid) {
        boolean trapped = false;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof BlackHoleChargeBlockEntity be) {
            if (be.mayUse(player)) {
                be.release();
            }
            trapped = be.trapped();
        }
        return super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid) && !trapped;
    }

    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        if (!(params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof BlackHoleChargeBlockEntity be))
            return super.getDrops(state, params);
        if (be.trapped()) return List.of();
        var drops = super.getDrops(state, params);
        var tag = new net.minecraft.nbt.CompoundTag();
        be.saveContents(tag);
        if (tag.getInt("pellets") != 0 || tag.getInt("seconds") != BlackHoleChargeBlockEntity.DEFAULT_SECONDS
                || tag.getBoolean("silent") || tag.getBoolean("guarded")) {
            for (var stack : drops) if (stack.is(asItem()))
                net.minecraft.world.item.BlockItem.setBlockEntityData(stack, be.getType(), tag.copy());
        }
        return drops;
    }

    /** 持ち主専用の爆弾は、持ち主のほかの何（人・モブ・機械）に取り除かれても、その場で開く。 */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        var trapped = !state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof BlackHoleChargeBlockEntity be && be.trapped() ? be : null;
        super.onRemove(state, level, pos, next, moving);
        if (trapped != null && level instanceof ServerLevel server) {
            trapped.release();
            trapped.open(server);
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof BlackHoleChargeBlockEntity be) {
            be.onSignal(level.hasNeighborSignal(pos));
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        var data = stack.getTagElement("BlockEntityTag");
        if (data != null) {
            var tag = data;
            tooltip.add(Component.translatable("tooltip.singulo.black_hole_charge.loaded", tag.getInt("pellets"), tag.getInt("seconds"))
                    .withStyle(ChatFormatting.AQUA));
            for (String setting : List.of("silent", "guarded")) {
                if (tag.getBoolean(setting)) {
                    tooltip.add(Component.translatable("gui.singulo.black_hole_charge." + setting).withStyle(ChatFormatting.GRAY));
                }
            }
        }
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BlackHoleChargeBlockEntity(pos, state);
    }

    @Override
    @Nullable
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, SinguloBlockEntities.BLACK_HOLE_CHARGE.get(),
                level.isClientSide ? BlackHoleChargeBlockEntity::clientTick : BlackHoleChargeBlockEntity::serverTick);
    }
}
