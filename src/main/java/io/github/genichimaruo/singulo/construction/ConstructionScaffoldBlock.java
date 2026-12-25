package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** つながる仮設床。独立した工事や防衛の足場を片付けないよう、生成元を覚える。 */
public class ConstructionScaffoldBlock extends TransparentBlock implements EntityBlock {
    private static final Map<Direction, BooleanProperty> SIDES = Map.of(
            Direction.NORTH, BlockStateProperties.NORTH, Direction.SOUTH, BlockStateProperties.SOUTH,
            Direction.WEST, BlockStateProperties.WEST, Direction.EAST, BlockStateProperties.EAST);
    private static final IntegerProperty RAILS = IntegerProperty.create("rails", 0, 15);
    public static final float RAIL_WIDTH = 2 / 16F, RAIL_HEIGHT = 20 / 16F;
    private static final VoxelShape[] EDGES = edgeShapes();

    public ConstructionScaffoldBlock(Properties properties) {
        super(properties.dynamicShape());
        BlockState state = stateDefinition.any();
        for (var side : SIDES.values()) state = state.setValue(side, false);
        registerDefaultState(state.setValue(RAILS, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        SIDES.values().forEach(side -> builder.add(side));
        builder.add(RAILS);
    }

    BlockState connected(Level level, BlockPos pos) {
        var state = defaultBlockState();
        for (var side : SIDES.entrySet()) {
            BlockPos next = pos.relative(side.getKey());
            var neighbor = LoadedChunks.state(level, next);
            state = state.setValue(side.getValue(), neighbor != null && neighbor.is(this));
        }
        return state;
    }

    /** 手すりを付ける辺を、呼ぶ側が決める。 */
    BlockState railed(Level level, BlockPos pos, java.util.function.Predicate<Direction> open) {
        int mask = 0;
        for (var side : Direction.Plane.HORIZONTAL) if (!open.test(side)) mask |= 1 << side.get2DDataValue();
        return connected(level, pos).setValue(RAILS, mask);
    }

    /** 外周は設計範囲で決める。内側に柱や未施工の隙間があっても手すりは作らない。 */
    BlockState connected(Level level, BlockPos pos, BlockPos low, BlockPos high, BlockPos shaft) {
        int mask = 0;
        for (var side : Direction.Plane.HORIZONTAL) {
            var next = pos.relative(side);
            if (next.getX() == shaft.getX() && next.getZ() == shaft.getZ()) continue;
            if (next.getX() < low.getX() || next.getX() > high.getX()
                    || next.getZ() < low.getZ() || next.getZ() > high.getZ()) mask |= 1 << side.get2DDataValue();
        }
        return connected(level, pos).setValue(RAILS, mask);
    }

    public static boolean hasRail(int mask, Direction side) {
        return side.getAxis().isHorizontal() && (mask & (1 << side.get2DDataValue())) != 0;
    }

    /** 真上の床ができた瞬間に前の段の手すりを消す。描画と衝突は同一の条件。 */
    public static int rails(BlockState state, BlockGetter level, BlockPos pos) {
        int mask = state.getValue(RAILS);
        return mask != 0 && level.getBlockState(pos.above()).isAir() ? mask : 0;
    }

    private static VoxelShape[] edgeShapes() {
        var shapes = new VoxelShape[16];
        for (int mask = 0; mask < shapes.length; mask++) {
            VoxelShape shape = Shapes.block();
            for (var side : Direction.Plane.HORIZONTAL) {
                if (!hasRail(mask, side)) continue;
                int x = side.getStepX(), z = side.getStepZ();
                shape = Shapes.or(shape, Shapes.box(x > 0 ? 1 - RAIL_WIDTH : 0, 1, z > 0 ? 1 - RAIL_WIDTH : 0,
                        x < 0 ? RAIL_WIDTH : 1, 1 + RAIL_HEIGHT, z < 0 ? RAIL_WIDTH : 1));
            }
            shapes[mask] = shape;
        }
        return shapes;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        // 経路探索が床の高さを調べるときは上面を返す。実際の移動時だけ外側2ピクセルを塞ぐ。
        if (!(context instanceof EntityCollisionContext e) || e.getEntity() == null) return Shapes.block();
        return EDGES[rails(state, level, pos)];
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                     Direction facing, BlockPos neighbor, BlockState other, RandomSource random) {
        return SIDES.containsKey(facing) ? state.setValue(SIDES.get(facing), other.is(this)) : state;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        if (!level.isClientSide() && !old.is(this)) level.scheduleTick(pos, this, 200 + level.getRandom().nextInt(100));
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // ステーションを壊した時に未読込だった床。読み込みを強制せず、持ち主のチャンクを待つ。
        if (occupied(level, pos) || level.getBlockEntity(pos) instanceof Anchor anchor && anchor.station != null &&
                (!LoadedChunks.at(level, anchor.station) || level.getBlockEntity(anchor.station) instanceof ScaffoldOwner owner
                        && owner.ownsFloor(pos))) {
            level.scheduleTick(pos, this, 200 + random.nextInt(100));
        } else {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    static boolean occupied(ServerLevel level, BlockPos pos) {
        return !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos.above()), e -> !e.isSpectator()).isEmpty();
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Anchor(pos, state);
    }

    public static final class Anchor extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity {
        BlockPos station;

        public Anchor(BlockPos pos, BlockState state) {
            super(SinguloBlockEntities.CONSTRUCTION_SCAFFOLD.get(), pos, state);
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            if (station != null) tag.putLong("station", station.asLong());
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            station = tag.contains("station") ? BlockPos.of(tag.getLongOr("station", 0L)) : null;
        }
    }
}
