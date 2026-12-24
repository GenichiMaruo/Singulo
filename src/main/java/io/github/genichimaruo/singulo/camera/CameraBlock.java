package io.github.genichimaruo.singulo.camera;

import com.mojang.serialization.MapCodec;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 壁・床・天井に固定するカメラ。取り付け方向と、操作盤で動かすレンズの向きは別に保つ。 */
public class CameraBlock extends CameraFacingBlock {
    private static final String PUBLIC_NOTICE = "singulo_public_camera_notice";
    private final boolean panoramic;
    private final Map<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);

    public CameraBlock(Properties properties, boolean panoramic) {
        super(properties);
        this.panoramic = panoramic;
        for (Direction face : Direction.values()) {
            shapes.put(face, panoramic ? part(face, 2, 2, 2, 16)
                    : Shapes.or(part(face, 4, 4, 14, 16), part(face, 6, 6, 11, 14), part(face, 4, 5, 1, 11)));
        }
    }

    /** 北向きモデルの左右・上下の余白と奥行きから、それぞれの面の形を作る。 */
    private static VoxelShape part(Direction face, int x, int y, int front, int back) {
        return switch (face) {
            case NORTH -> Block.box(x, y, front, 16 - x, 16 - y, back);
            case SOUTH -> Block.box(x, y, 16 - back, 16 - x, 16 - y, 16 - front);
            case WEST -> Block.box(front, y, x, back, 16 - y, 16 - x);
            case EAST -> Block.box(16 - back, y, x, 16 - front, 16 - y, 16 - x);
            case DOWN -> Block.box(x, front, y, 16 - x, back, 16 - y);
            case UP -> Block.box(x, 16 - back, y, 16 - x, 16 - front, 16 - y);
        };
    }

    public boolean panoramic() { return panoramic; }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer instanceof Player player && level.getBlockEntity(pos) instanceof CameraBlockEntity camera) {
            camera.assignOwner(player);
            if (player instanceof ServerPlayer && camera.viewing() == CameraSettingsBlockEntity.Access.PUBLIC && camera.owns(player)) {
                var persisted = player.getPersistentData().getCompoundOrEmpty(Player.PERSISTED_NBT_TAG);
                if (persisted.getBooleanOr(PUBLIC_NOTICE, false)) return;
                persisted.putBoolean(PUBLIC_NOTICE, true);
                player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
                player.sendSystemMessage(Component.translatable("message.singulo.camera.public_notice"));
            }
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) CameraAccess.open(player, pos);
        return io.github.genichimaruo.singulo.compat.Interactions.sidedSuccess(level.isClientSide());
    }

    @Override
    protected MapCodec<CameraBlock> codec() {
        return simpleCodec(p -> new CameraBlock(p, panoramic));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes.get(state.getValue(FACING));
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Direction face = state.getValue(FACING);
        return Block.canSupportCenter(level, pos.relative(face.getOpposite()), face);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, net.minecraft.world.level.ScheduledTickAccess ticks, BlockPos pos, Direction side, BlockPos nextPos, BlockState neighbor, net.minecraft.util.RandomSource random) {
        if (side == state.getValue(FACING).getOpposite() && !state.canSurvive(level, pos)) return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, level, ticks, pos, side, nextPos, neighbor, random);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CameraBlockEntity(pos, state);
    }
}
