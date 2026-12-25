package io.github.genichimaruo.singulo.multiblock;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import com.mojang.serialization.MapCodec;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** A completed square ring shares a continuous beam track across tubes and magnets. */
public class AcceleratorPartBlock extends PartBlock {
    public enum Segment implements StringRepresentable {
        NONE, NORTH, EAST, SOUTH, WEST, NORTH_EAST, SOUTH_EAST, SOUTH_WEST, NORTH_WEST;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final EnumProperty<Segment> SEGMENT = EnumProperty.create("segment", Segment.class);

    public AcceleratorPartBlock(Properties properties, Role role) {
        super(properties, role);
        registerDefaultState(stateDefinition.any().setValue(SEGMENT, Segment.NONE));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return simpleCodec(p -> new AcceleratorPartBlock(p, role()));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SEGMENT);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moved) {
        super.onPlace(state, level, pos, oldState, moved);
        if (!level.isClientSide() && !oldState.is(state.getBlock())) {
            level.scheduleTick(pos, this, 1);
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (state.getValue(SEGMENT) != Segment.NONE) Structures.trackRemoved(level, pos);
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
    }

    @Override
    protected BlockState updateShape(BlockState state, net.minecraft.world.level.LevelReader level, net.minecraft.world.level.ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighbor, net.minecraft.util.RandomSource random) {
        if (direction.getAxis().isHorizontal()) {
            ticks.scheduleTick(pos, this, 1);
        }
        return state;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // 一括設置時、同じ tick の後で隣も直接つながった軌道を確認するなら、その確認に任せる。
        // 既に軌道のある部分は、探索上限を越える長い枝の先へ消去を任せない。
        var at = new BlockPos.MutableBlockPos();
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            at.setWithOffset(pos, dir);
            var other = LoadedChunks.state(level, at);
            if (other != null && other.getBlock() instanceof AcceleratorPartBlock part
                    && (state.getValue(SEGMENT) == Segment.NONE || other.getValue(SEGMENT) != Segment.NONE)
                    && level.getBlockTicks().willTickThisTick(at, part)) return;
        }
        refresh(level, pos);
    }

    /** Bounded traversal also resets surviving pieces when the ring is broken. */
    public static void refresh(ServerLevel level, BlockPos start) {
        refreshAndInspect(level, start);
    }

    static Structures.RingScan refreshAndInspect(ServerLevel level, BlockPos start) {
        var scan = Structures.scanRing(level, start, Structures.ScanKind.TRACK);
        // 部品の役割と軌道の有無が違うアドオンだけは別に機能上の輪を判定する。
        var ring = scan.sameRoles() ? scan : Structures.scanRing(level, start, Structures.ScanKind.RING);
        BoundingBox bounds = ring.bounds();
        for (BlockPos p : scan.parts()) {
            BlockState previous = LoadedChunks.state(level, p);
            if (previous == null || !(previous.getBlock() instanceof AcceleratorPartBlock)) continue;
            Segment segment = Segment.NONE;
            if (bounds != null) {
                boolean west = p.getX() == bounds.minX(), east = p.getX() == bounds.maxX();
                boolean north = p.getZ() == bounds.minZ(), south = p.getZ() == bounds.maxZ();
                segment = north ? (west ? Segment.NORTH_WEST : east ? Segment.NORTH_EAST : Segment.NORTH)
                        : south ? (west ? Segment.SOUTH_WEST : east ? Segment.SOUTH_EAST : Segment.SOUTH)
                        : west ? Segment.WEST : Segment.EAST;
            }
            if (previous.getValue(SEGMENT) != segment) {
                // 表示用の軌道だけが変わる。部品の接続や当たり判定は同じなので、隣の再走査を起こさない。
                level.setBlock(p, previous.setValue(SEGMENT, segment), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                // 上限や未読込の境界で全体を確認できなかった場合だけ、残った部品へ続きを任せる。
                if (bounds == null && !scan.complete()) {
                    for (Direction direction : Direction.Plane.HORIZONTAL) {
                        BlockPos n = p.relative(direction);
                        var neighbor = LoadedChunks.state(level, n);
                        if (neighbor != null && neighbor.getBlock() instanceof AcceleratorPartBlock part && neighbor.getValue(SEGMENT) != Segment.NONE) {
                            level.scheduleTick(n, part, 1);
                        }
                    }
                }
            }
        }
        return ring;
    }
}
