package io.github.genichimaruo.singulo.multiblock;

import com.mojang.serialization.MapCodec;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import javax.annotation.Nullable;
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
        refresh(level, pos);
    }

    /** Bounded traversal also resets surviving pieces when the ring is broken. */
    public static void refresh(ServerLevel level, BlockPos start) {
        refreshAndFindBounds(level, start);
    }

    @Nullable
    static BoundingBox refreshAndFindBounds(ServerLevel level, BlockPos start) {
        Set<BlockPos> parts = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        int limit = 4 * (Structures.RING_MAX_SIDE - 1) + 1;
        boolean loaded = true;
        boolean sameRoles = true;
        while (!queue.isEmpty() && parts.size() < limit) {
            BlockPos p = queue.removeFirst();
            if (!level.hasChunkAt(p)) {
                loaded = false;
                continue;
            }
            if (parts.contains(p)) continue;
            BlockState state = level.getBlockState(p);
            boolean track = state.getBlock() instanceof AcceleratorPartBlock;
            if (track != Structures.isRingBlock(state)) sameRoles = false;
            if (!track) {
                continue;
            }
            parts.add(p);
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                queue.add(p.relative(direction));
            }
        }
        if (parts.isEmpty()) return null;
        BoundingBox bounds = null;
        if (!sameRoles) {
            // Addon blocks can join the functional ring without sharing its track, or vice versa.
            bounds = Structures.ringBounds(level, start);
        } else if (loaded && parts.size() < limit) {
            var box = BoundingBox.encapsulatingPositions(parts).orElseThrow();
            if (Structures.ringSide(level, parts, box) > 0) bounds = box;
        }
        for (BlockPos p : parts) {
            BlockState previous = level.getBlockState(p);
            Segment segment = Segment.NONE;
            if (bounds != null) {
                boolean west = p.getX() == bounds.minX(), east = p.getX() == bounds.maxX();
                boolean north = p.getZ() == bounds.minZ(), south = p.getZ() == bounds.maxZ();
                segment = north ? (west ? Segment.NORTH_WEST : east ? Segment.NORTH_EAST : Segment.NORTH)
                        : south ? (west ? Segment.SOUTH_WEST : east ? Segment.SOUTH_EAST : Segment.SOUTH)
                        : west ? Segment.WEST : Segment.EAST;
            }
            if (previous.getValue(SEGMENT) != segment) {
                level.setBlock(p, previous.setValue(SEGMENT, segment), Block.UPDATE_CLIENTS);
                // Continue clearing an oversized invalid component without an unbounded flood fill.
                if (bounds == null) {
                    for (Direction direction : Direction.Plane.HORIZONTAL) {
                        BlockPos n = p.relative(direction);
                        if (level.hasChunkAt(n) && level.getBlockState(n).getBlock() instanceof AcceleratorPartBlock part
                                && level.getBlockState(n).getValue(SEGMENT) != Segment.NONE) {
                            level.scheduleTick(n, part, 1);
                        }
                    }
                }
            }
        }
        return bounds;
    }
}
