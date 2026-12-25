package io.github.genichimaruo.singulo.gravity;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.ruin.lab.PanelDaylight;
import io.github.genichimaruo.singulo.ruin.lab.RayleighSky;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

/** 空の種類に応じて周囲を照らす。下向きの投影面はレイリー散乱パネルと同じ日照の仕組みを使う。 */
public final class ArtificialSkyPanelBlock extends BaseEntityBlock implements io.github.genichimaruo.singulo.compat.RemovalAwareBlock {
    public enum Sky implements StringRepresentable {
        DAWN(13, PanelDaylight.Time.DAWN), SUNSET(11, PanelDaylight.Time.SUNSET),
        NIGHT(0, PanelDaylight.Time.NIGHT), SPACE(0, PanelDaylight.Time.SPACE),
        BLACK_HOLE(0, PanelDaylight.Time.SPACE);

        private final int brightness;
        private final PanelDaylight.Time time;

        Sky(int brightness, PanelDaylight.Time time) {
            this.brightness = brightness;
            this.time = time;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private static final MapCodec<ArtificialSkyPanelBlock> CODEC = simpleCodec(ArtificialSkyPanelBlock::new);
    private static final Direction[] DIRECTIONS = Direction.values();
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    public static final EnumProperty<Sky> SKY = EnumProperty.create("sky", Sky.class);

    public ArtificialSkyPanelBlock(Properties properties) {
        super(properties.lightLevel(ArtificialSkyPanelBlock::emission));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.DOWN).setValue(LIT, false).setValue(SKY, Sky.DAWN));
    }

    private static int emission(BlockState state) {
        return state.getValue(LIT) ? state.getValue(SKY).brightness : 0;
    }

    @Nullable
    public static PanelDaylight.Time daylight(BlockState state) {
        return state.getValue(LIT) && state.getValue(FACING) == Direction.DOWN ? state.getValue(SKY).time : null;
    }

    @Override
    protected MapCodec<ArtificialSkyPanelBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT, SKY);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ArtificialSkyPanelBlockEntity(pos, state);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        BlockPos pos = context.getClickedPos();
        // パネルの縁をクリックしたら同じ面を延ばす。スニーク中は角を曲がって設置できる。
        if (!context.isSecondaryUseActive() && !context.replacingClickedOnBlock()) {
            BlockState support = context.getLevel().getBlockState(pos.relative(face.getOpposite()));
            if (support.is(this) && support.getValue(FACING).getAxis() != face.getAxis()) {
                return defaultBlockState().setValue(FACING, support.getValue(FACING)).setValue(SKY, support.getValue(SKY));
            }
        }
        BlockState placed = defaultBlockState().setValue(FACING, face);
        Level level = context.getLevel();
        for (Direction side : DIRECTIONS) {
            if (side.getAxis() == face.getAxis()) continue;
            BlockPos next = pos.relative(side);
            if (faces(level, next, face)) return placed.setValue(SKY, level.getBlockState(next).getValue(SKY));
            BlockPos corner = cornerNeighbor(level, pos, face, side);
            if (corner != null) return placed.setValue(SKY, level.getBlockState(corner).getValue(SKY));
        }
        return placed;
    }

    private static boolean faces(BlockGetter level, BlockPos pos, Direction facing) {
        BlockState state = level instanceof Level world ? LoadedChunks.state(world, pos) : level.getBlockState(pos);
        return state != null && state.getBlock() instanceof ArtificialSkyPanelBlock && state.getValue(FACING) == facing;
    }

    /** 入り隅では2枚の投影面が同じ空間の隣り合う2面を囲む。ブロックの位置は斜めになる。 */
    @Nullable
    public static BlockPos cornerNeighbor(BlockGetter level, BlockPos pos, Direction facing, Direction side) {
        if (side.getAxis() == facing.getAxis()) return null;
        BlockPos corner = pos.relative(facing).relative(side);
        return faces(level, corner, side.getOpposite()) ? corner : null;
    }

    public static void enqueueCorners(Level level, BlockPos pos, BlockState state, LongOpenHashSet visited, LongArrayFIFOQueue queue) {
        if (!(state.getBlock() instanceof ArtificialSkyPanelBlock)) return;
        for (Direction side : DIRECTIONS) {
            BlockPos corner = cornerNeighbor(level, pos, state.getValue(FACING), side);
            if (corner != null && visited.add(corner.asLong())) queue.enqueue(corner.asLong());
        }
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, level, pos, old, moved);
        if (!old.is(this) || old.getValue(FACING) != state.getValue(FACING)) PanelTopology.changed(level, pos);
        if (daylight(state) != null || old.is(this) && daylight(old) != null) RayleighSky.update(level, pos, state);
    }

    @Override
    public void beforeEntityRemoval(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!next.is(this)) {
            PanelTopology.changed(level, pos);
            RayleighSky.unregister(level, pos);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty() || !player.mayBuild()
                || !level.mayInteract(player, pos) || ShieldTowerBlockEntity.locked(level, pos, player)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            Sky sky = state.cycle(SKY).getValue(SKY);
            var surface = changeSurface(level, pos, player, sky);
            var name = Component.translatable("message.singulo.artificial_sky_panel." + sky.getSerializedName());
            var status = Component.translatable("message.singulo.artificial_sky_panel.power", name,
                    surface.lit(), surface.panels(), (long) surface.panels() * GravityReceiverBlockEntity.RAYLEIGH_COST);
            if (surface.lit() < surface.panels()) {
                status.append(" · ").append(Component.translatable("message.singulo.artificial_sky_panel.receiver_hint"));
            }
            player.sendOverlayMessage(status);
        }
        return io.github.genichimaruo.singulo.compat.Interactions.sidedSuccess(level.isClientSide());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        joinSkies(level, pos, placer);
    }

    /** ケーブルの片端を延ばしただけなら探索せず、両端がつながったときに既設の空に揃える。 */
    static void joinSkies(Level level, BlockPos pos, @Nullable LivingEntity placer) {
        if (level.isClientSide()) return;
        BlockState origin = LoadedChunks.state(level, pos);
        if (origin == null) return;
        boolean panel = origin.getBlock() instanceof ArtificialSkyPanelBlock;
        int links = 0;
        for (Direction side : DIRECTIONS) {
            BlockPos next = pos.relative(side);
            BlockState state = LoadedChunks.state(level, next);
            if (state == null) continue;
            Block block = state.getBlock();
            if (block instanceof SkyPanelCableBlock || !panel && block instanceof ArtificialSkyPanelBlock) links++;
        }
        if (links >= (panel ? 1 : 2)) {
            changeSurface(level, pos, placer instanceof Player player ? player : null, null);
        }
    }

    public static boolean sharesSky(BlockState from, Direction side, BlockState next) {
        boolean cable = from.getBlock() instanceof SkyPanelCableBlock;
        if (!cable && !(from.getBlock() instanceof ArtificialSkyPanelBlock)) return false;
        if (next.getBlock() instanceof SkyPanelCableBlock) return true;
        if (!(next.getBlock() instanceof ArtificialSkyPanelBlock)) return false;
        if (cable) return true;
        Direction face = from.getValue(FACING);
        return side.getAxis() != face.getAxis() && next.getValue(FACING) == face;
    }

    private record Surface(int panels, int lit) {}

    /** 投影面の辺と専用ケーブルをたどる。設置時は最寄りの既設パネルの空を選び、受電器は経由しない。 */
    private static Surface changeSurface(Level level, BlockPos start, @Nullable Player player, @Nullable Sky sky) {
        BlockState origin = LoadedChunks.state(level, start);
        if (origin == null) return new Surface(0, 0);
        int panels = 0, lit = 0;
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        LongOpenHashSet visited = new LongOpenHashSet();
        queue.enqueue(start.asLong());
        visited.add(start.asLong());
        boolean placingPanel = sky == null && origin.getBlock() instanceof ArtificialSkyPanelBlock;
        while (!queue.isEmpty()) {
            BlockPos pos = BlockPos.of(queue.dequeueLong());
            if (player != null ? (!level.mayInteract(player, pos) || ShieldTowerBlockEntity.locked(level, pos, player))
                    : ShieldTowerBlockEntity.shielded(level, pos.getCenter(), 0)) continue;
            BlockState state = LoadedChunks.state(level, pos);
            if (state == null) continue;
            boolean cable = state.getBlock() instanceof SkyPanelCableBlock;
            if (!cable && !(state.getBlock() instanceof ArtificialSkyPanelBlock)) continue;
            if (!cable && !(placingPanel && pos.equals(start))) {
                // 変更できる人工空だけを数える。配線や別の受電面の必要電力は含めない。
                panels++;
                if (state.getValue(LIT)) lit++;
                if (sky == null) sky = state.getValue(SKY);
                setSky(level, pos, state, sky);
            }
            for (Direction side : DIRECTIONS) {
                BlockPos next = pos.relative(side);
                if (visited.contains(next.asLong())) continue;
                BlockState neighbor = LoadedChunks.state(level, next);
                if (neighbor != null && sharesSky(state, side, neighbor)) {
                    visited.add(next.asLong());
                    queue.enqueue(next.asLong());
                }
            }
            enqueueCorners(level, pos, state, visited, queue);
        }
        if (placingPanel && sky != null) {
            BlockState current = LoadedChunks.state(level, start);
            if (current != null && current.is(origin.getBlock())) setSky(level, start, current, sky);
        }
        return new Surface(panels, lit);
    }

    private static void setSky(Level level, BlockPos pos, BlockState state, Sky sky) {
        if (state.getValue(SKY) != sky) {
            level.setBlock(pos, state.setValue(SKY, sky), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }
}
