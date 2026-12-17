package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.camera.CameraControllerBlock;
import io.github.genichimaruo.singulo.camera.CameraControllerBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraMonitorBlock;
import io.github.genichimaruo.singulo.camera.CameraMonitorBlockEntity;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlockEntity;
import io.github.genichimaruo.singulo.gravity.SkyPanelCableBlock;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** 同じ画面を描く全タイルで探索結果を共有する。人工空では景色切り替えと同じ辺・入り隅・ケーブルをたどる。 */
final class CameraDisplays {
    private static final int MAX_CELLS = 4096;
    private static final Direction[] SIDES = Direction.values();
    private static final Long2ObjectOpenHashMap<CameraDisplays> GROUPS = new Long2ObjectOpenHashMap<>();
    private static Level world;
    private static long tick;

    final Direction right, down;
    // 人工空は複数の向きやケーブルを含む。監視モニターだけが同じ状態の平面を共有する。
    @Nullable private final BlockState monitorState;
    int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
    @Nullable private BlockPos control;
    @Nullable private ResourceLocation image;
    private int imageFrame = -1;

    private CameraDisplays(Direction face, @Nullable BlockState monitorState) {
        this.monitorState = monitorState;
        right = face.getAxis().isVertical() ? Direction.WEST : face.getCounterClockWise();
        down = switch (face) {
            case UP -> Direction.NORTH;
            case DOWN -> Direction.SOUTH;
            default -> Direction.DOWN;
        };
    }

    static void clear() {
        world = null;
        GROUPS.clear();
    }

    /** セクション再構築まで古い描画対象が残ることがある。キャッシュを引く前に実体を照合する。 */
    @Nullable
    static CameraDisplays find(@Nullable BlockEntity display) {
        if (display == null || display.isRemoved()) return null;
        Level level = display.getLevel();
        if (level == null) return null;
        BlockPos start = display.getBlockPos();
        var chunk = level.getChunkSource().getChunkNow(start.getX() >> 4, start.getZ() >> 4);
        if (chunk == null || chunk.getBlockEntity(start) != display) return null;
        BlockState origin = chunk.getBlockState(start);
        if (origin != display.getBlockState()) return null;
        boolean sky = display instanceof ArtificialSkyPanelBlockEntity;
        if (sky) {
            if (!(origin.getBlock() instanceof ArtificialSkyPanelBlock)) return null;
        } else if (!(display instanceof CameraMonitorBlockEntity) || !(origin.getBlock() instanceof CameraMonitorBlock)) {
            return null;
        }
        Direction face = origin.getValue(BlockStateProperties.FACING);
        long now = level.getGameTime() / 10;
        if (level != world || tick != now) {
            GROUPS.clear();
            world = level;
            tick = now;
        }
        CameraDisplays known = GROUPS.get(start.asLong());
        BlockState monitor = sky ? null : origin;
        if (known != null) {
            if (known.monitorState == monitor) return known;
            // 同じ座標に別の種類・向きの画面が置かれた場合は古い接続を使わない。
            GROUPS.clear();
        }
        CameraDisplays group = new CameraDisplays(face, monitor);
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        LongOpenHashSet seen = new LongOpenHashSet();
        queue.enqueue(start.asLong());
        seen.add(start.asLong());
        while (!queue.isEmpty()) {
            BlockPos pos = BlockPos.of(queue.dequeueLong());
            BlockState state = pos.equals(start) ? origin : level.getBlockState(pos);
            if (sky ? !(state.getBlock() instanceof ArtificialSkyPanelBlock || state.getBlock() instanceof SkyPanelCableBlock)
                    : state != monitor) continue;
            GROUPS.put(pos.asLong(), group);
            if (!sky) {
                int x = group.x(pos), y = group.y(pos);
                group.minX = Math.min(group.minX, x);
                group.maxX = Math.max(group.maxX, x);
                group.minY = Math.min(group.minY, y);
                group.maxY = Math.max(group.maxY, y);
            }
            for (Direction side : SIDES) {
                BlockPos next = pos.relative(side);
                if (seen.contains(next.asLong()) || !level.isLoaded(next)) continue;
                BlockState neighbor = level.getBlockState(next);
                if (neighbor.getBlock() instanceof CameraControllerBlock block && block.panoramic() == sky
                        && (group.control == null || next.compareTo(group.control) < 0)
                        && level.getBlockEntity(next) instanceof CameraControllerBlockEntity be && be.cameraPos() != null) {
                    group.control = next;
                } else if (seen.size() < MAX_CELLS && (sky ? ArtificialSkyPanelBlock.sharesSky(state, side, neighbor)
                        : side.getAxis() != face.getAxis() && monitor == neighbor)) {
                    seen.add(next.asLong());
                    queue.enqueue(next.asLong());
                }
            }
            if (sky && seen.size() < MAX_CELLS) ArtificialSkyPanelBlock.enqueueCorners(level, pos, state, seen, queue);
        }
        return group;
    }

    @Nullable
    CameraControllerBlockEntity controller(Level level) {
        return control != null && level.isLoaded(control)
                && level.getBlockEntity(control) instanceof CameraControllerBlockEntity be && be.cameraPos() != null ? be : null;
    }

    /** 連結面の全タイルで1フレームに1度だけ、接続先の確認と撮影要求を行う。 */
    @Nullable
    ResourceLocation image(Level level) {
        if (imageFrame != CameraFeeds.frame()) {
            var controller = controller(level);
            image = controller == null ? null : CameraFeeds.image(controller);
            imageFrame = CameraFeeds.frame();
        }
        return image;
    }

    boolean joins(BlockPos pos, Direction direction) {
        return GROUPS.get(pos.relative(direction).asLong()) == this;
    }

    int x(BlockPos p) { return right.getStepX() * p.getX() + right.getStepZ() * p.getZ(); }
    int y(BlockPos p) { return down.getStepY() * p.getY() + down.getStepZ() * p.getZ(); }
}
