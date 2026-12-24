package io.github.genichimaruo.singulo.multiblock;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/**
 * 決まった形のマルチブロックの設計図と判定。形は箱の中の座標（x: 横 0〜width−1、y: 高さ 0〜height−1、
 * z: 奥行き 0〜depth−1）ごとに「何を置くか」で決める。コントローラは (cx, cy, cz) で、z が小さい側が手前（コントローラの正面側）。
 * <p>
 * 判定はワールドの4つの向きを試す。設計図（ホロ投影機・組み立てコマンド・JEI）も同じ定義から作るので、判定とずれない。
 * 外装板（PANEL）の位置にはマルチブロック搬入出ポートを置いてもよい。外装板と同じブロックを部品（PART）として置く位置
 * （冷却塔の外壁の角など）も、見た目では区別がつかないので、同じようにポートと入れ替えられる。
 */
public final class ShapeSpec {
    public enum Kind {
        /** 決まった部品（枠・意味のある部品）。ポートは置けない */
        PART,
        /** 外装板。マルチブロック搬入出ポートと入れ替えられる */
        PANEL,
        /** 空気でなければならない（中の部屋） */
        AIR,
        CONTROLLER,
        /** 形の外（何があってもよい） */
        IGNORE
    }

    public record Slot(Kind kind, @Nullable Supplier<? extends Block> block) {
        public static final Slot AIR = new Slot(Kind.AIR, null);
        public static final Slot CONTROLLER = new Slot(Kind.CONTROLLER, null);
        public static final Slot IGNORE = new Slot(Kind.IGNORE, null);

        public static Slot part(Supplier<? extends Block> block) {
            return new Slot(Kind.PART, block);
        }

        public static Slot panel(Supplier<? extends Block> block) {
            return new Slot(Kind.PANEL, block);
        }
    }

    public interface Layout {
        Slot at(int x, int y, int z);
    }

    private final int width;
    private final int height;
    private final int depth;
    private final int cx;
    private final int cy;
    private final int cz;
    private final Layout layout;
    /** 外装板として使うブロック（初めて判定するときに設計図から集める。登録が済む前には作れないため）。 */
    @Nullable
    private volatile java.util.Set<Block> panelBlocks;
    /** 外装板の位置にコラプサー内張りを置けるか（加工が速くなる設備だけ。{@link CollapsarLining}）。 */
    private boolean lining;

    public ShapeSpec(int width, int height, int depth, int cx, int cy, int cz, Layout layout) {
        this.width = width;
        this.height = height;
        this.depth = depth;
        this.cx = cx;
        this.cy = cy;
        this.cz = cz;
        this.layout = layout;
    }

    /** 外装板の位置にコラプサー内張りを置けるようにする（設計図を作るときに呼ぶ）。 */
    public ShapeSpec allowLining() {
        lining = true;
        return this;
    }

    public boolean acceptsLining() {
        return lining;
    }

    /** コラプサー内張りを置ける位置（外装板の位置。内張りを受け付けない形なら空）。 */
    public List<BlockPos> liningSlots(BlockPos controller, Direction back) {
        return lining ? panelSlots(controller, back) : new ArrayList<>();
    }

    /** 外装板の位置（マルチブロック搬入出ポートに替えられる。内張りを受け付ける形なら内張りにも）。 */
    public List<BlockPos> panelSlots(BlockPos controller, Direction back) {
        List<BlockPos> out = new ArrayList<>();
        for (Cell c : cells()) {
            if (effectiveKind(c.slot) == Kind.PANEL) {
                out.add(pos(controller, back, c.x, c.y, c.z));
            }
        }
        return out;
    }

    /** 形成できている形の、コラプサー内張りの数（読み込まれていない位置は数えない）。 */
    public int countLinings(Level level, BlockPos controller, Direction back) {
        if (!lining) return 0;
        int n = 0;
        var p = new BlockPos.MutableBlockPos();
        for (Cell c : cells()) {
            if (effectiveKind(c.slot) != Kind.PANEL) continue;
            locate(p, controller, back, c);
            if (level.isLoaded(p) && level.getBlockState(p).is(SinguloBlocks.COLLAPSAR_LINING.get())) {
                n++;
            }
        }
        return n;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public int depth() {
        return depth;
    }

    public Slot slot(int x, int y, int z) {
        return layout.at(x, y, z);
    }

    /** 箱の辺の上にあるか（x・y・z のうち、端にある軸の数）。2以上なら辺、3なら角。 */
    public static int edges(int x, int y, int z, int w, int h, int d) {
        return (x == 0 || x == w - 1 ? 1 : 0) + (y == 0 || y == h - 1 ? 1 : 0) + (z == 0 || z == d - 1 ? 1 : 0);
    }

    /** コントローラの位置と奥の向き（back）から、(x, y, z) のワールドの位置。 */
    public BlockPos pos(BlockPos controller, Direction back, int x, int y, int z) {
        Direction right = back.getClockWise();
        return controller.offset((x - cx) * right.getStepX() + (z - cz) * back.getStepX(), y - cy,
                (x - cx) * right.getStepZ() + (z - cz) * back.getStepZ());
    }

    /** 箱の中心（ワールド座標）。 */
    public Vec3 center(BlockPos controller, Direction back) {
        BlockPos a = pos(controller, back, 0, 0, 0);
        BlockPos b = pos(controller, back, width - 1, height - 1, depth - 1);
        return new Vec3((a.getX() + b.getX()) / 2.0 + 0.5, (a.getY() + b.getY()) / 2.0 + 0.5, (a.getZ() + b.getZ()) / 2.0 + 0.5);
    }

    /** 形成できている向き。ports に搬入出ポートの位置を入れる。できていなければ null。 */
    @Nullable
    public Direction find(Level level, BlockPos controller, Block controllerBlock, @Nullable List<BlockPos> ports) {
        for (Direction back : Direction.Plane.HORIZONTAL) {
            List<BlockPos> found = new ArrayList<>();
            if (matches(level, controller, back, controllerBlock, found)) {
                if (ports != null) {
                    ports.addAll(found);
                }
                return back;
            }
        }
        return null;
    }

    /** 外装板と同じブロックを部品として置く位置も、外装板として扱う（ポートと入れ替えられる）。 */
    private Kind effectiveKind(Slot slot) {
        if (slot.kind() != Kind.PART) {
            return slot.kind();
        }
        if (panelBlocks == null) {
            java.util.Set<Block> found = new java.util.HashSet<>();
            for (Cell c : cells()) {
                if (c.slot.kind() == Kind.PANEL) found.add(c.slot.block().get());
            }
            panelBlocks = found;
        }
        return panelBlocks.contains(slot.block().get()) ? Kind.PANEL : Kind.PART;
    }

    /** この位置にマルチブロック搬入出ポートを置けるか（外装板の位置か、外装板と同じブロックの位置）。 */
    public boolean acceptsPort(int x, int y, int z) {
        Slot slot = layout.at(x, y, z);
        return slot.kind() != Kind.IGNORE && effectiveKind(slot) == Kind.PANEL;
    }

    public boolean matches(Level level, BlockPos controller, Direction back, Block controllerBlock, List<BlockPos> ports) {
        if (matchesCells(level, controller, back, controllerBlock, 0, cellCount(), ports) != Boolean.TRUE) {
            ports.clear();
            return false;
        }
        return true;
    }

    /** 形の外を除いた設計図。座標と部品の定義だけを共有し、ワールドの状態は毎回確かめる。 */
    private record Cell(int x, int y, int z, Slot slot) {}

    @Nullable
    private volatile Cell[] cells;

    private Cell[] cells() {
        Cell[] result = cells;
        if (result == null) {
            List<Cell> found = new ArrayList<>();
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    for (int z = 0; z < depth; z++) {
                        Slot slot = layout.at(x, y, z);
                        if (slot.kind() != Kind.IGNORE) found.add(new Cell(x, y, z, slot));
                    }
                }
            }
            cells = result = found.toArray(Cell[]::new);
        }
        return result;
    }

    private void locate(BlockPos.MutableBlockPos pos, BlockPos controller, Direction back, Cell cell) {
        pos.set(controller).move(back.getClockWise(), cell.x - cx).move(0, cell.y - cy, 0).move(back, cell.z - cz);
    }

    /** 判定する位置の数（大きな形は {@link #matchesCells} で何回かに分けて確かめる）。 */
    public int cellCount() {
        return cells().length;
    }

    /** Check the small chunk footprint without reading blocks or loading chunks. */
    public boolean chunksLoaded(Level level, BlockPos controller, Direction back) {
        BlockPos a = pos(controller, back, 0, 0, 0);
        BlockPos b = pos(controller, back, width - 1, 0, depth - 1);
        for (int x = Math.min(a.getX(), b.getX()) >> 4; x <= (Math.max(a.getX(), b.getX()) >> 4); x++) {
            for (int z = Math.min(a.getZ(), b.getZ()) >> 4; z <= (Math.max(a.getZ(), b.getZ()) >> 4); z++) {
                if (!level.isLoaded(new BlockPos(x << 4, controller.getY(), z << 4))) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * 判定する位置のうち [from, to) だけを確かめる。ports にはその範囲の搬入出ポートを足す。
     * 読み込まれていないチャンクにかかる位置があれば null（読み込んでまで確かめない。形が壊れたとは見なさない）。
     */
    @Nullable
    public Boolean matchesCells(Level level, BlockPos controller, Direction back, Block controllerBlock, int from, int to,
                                List<BlockPos> ports) {
        Cell[] all = cells();
        int end = Math.min(to, all.length);
        var pos = new BlockPos.MutableBlockPos();
        var source = level.getChunkSource();
        LevelChunk chunk = null;
        for (int i = Math.max(0, from); i < end; i++) {
            Cell cell = all[i];
            locate(pos, controller, back, cell);
            if (level.isOutsideBuildHeight(pos)) return null;
            int x = pos.getX() >> 4, z = pos.getZ() >> 4;
            // 判定順を変えず、連続する同じチャンクだけをこの呼び出しの中で使い回す。
            if (chunk == null || chunk.getPos().x != x || chunk.getPos().z != z) {
                if (!source.hasChunk(x, z)) return null;
                chunk = source.getChunkNow(x, z);
                if (chunk == null) return null;
            }
            Slot slot = cell.slot;
            if (!matchesBlock(chunk.getBlockState(pos), effectiveKind(slot), expected(slot, controllerBlock), pos, ports)) {
                return false;
            }
        }
        return true;
    }

    private static Block expected(Slot slot, Block controllerBlock) {
        return slot.block() == null ? controllerBlock : slot.block().get();
    }

    private boolean matchesBlock(BlockState state, Kind kind, Block expected, BlockPos pos, @Nullable List<BlockPos> ports) {
        return switch (kind) {
            case PART, CONTROLLER -> state.is(expected);
            case PANEL -> {
                if (lining && state.is(SinguloBlocks.COLLAPSAR_LINING.get())) yield true;
                if (state.is(SinguloBlocks.MULTIBLOCK_PORT.get()) || (state.is(SinguloBlocks.WORMHOLE_GENERATOR_PORT.get())
                        && expected == SinguloBlocks.WORMHOLE_GENERATOR_SHELL.get())) {
                    if (ports != null) ports.add(pos.immutable());
                    yield true;
                }
                yield state.is(expected);
            }
            case AIR -> state.isAir();
            case IGNORE -> true;
        };
    }

    private record PlacedCell(BlockPos pos, Kind kind, Block expected) {}
    private record ChunkCells(int x, int z, List<PlacedCell> cells) {}

    /** A fixed controller's rotated blueprint. Only geometry is retained, never chunks or block states from the world. */
    public final class Placement {
        private final int baseY;
        private final ChunkCells[] chunks;
        private int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;

        private Placement(BlockPos controller, Direction back, Block controllerBlock) {
            BlockPos a = pos(controller, back, 0, 0, 0);
            BlockPos b = pos(controller, back, width - 1, 0, depth - 1);
            baseY = a.getY();
            int x0 = Math.min(a.getX(), b.getX()) >> 4, x1 = Math.max(a.getX(), b.getX()) >> 4;
            int z0 = Math.min(a.getZ(), b.getZ()) >> 4, z1 = Math.max(a.getZ(), b.getZ()) >> 4;
            int rows = z1 - z0 + 1;
            chunks = new ChunkCells[(x1 - x0 + 1) * rows];
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    chunks[(x - x0) * rows + (z - z0)] = new ChunkCells(x, z, new ArrayList<>());
                }
            }
            for (Cell c : cells()) {
                Slot slot = c.slot;
                BlockPos p = pos(controller, back, c.x, c.y, c.z);
                minY = Math.min(minY, p.getY());
                maxY = Math.max(maxY, p.getY());
                int index = ((p.getX() >> 4) - x0) * rows + ((p.getZ() >> 4) - z0);
                chunks[index].cells.add(new PlacedCell(p, effectiveKind(slot), expected(slot, controllerBlock)));
            }
        }

        /** Null means the footprint is not loaded. A missing chunk takes precedence over a broken cell. */
        @Nullable
        public Boolean matches(ServerLevel level) {
            if (level.isOutsideBuildHeight(baseY)) return null;
            boolean formed = minY >= level.getMinBuildHeight() && maxY < level.getMaxBuildHeight();
            var source = level.getChunkSource();
            for (ChunkCells group : chunks) {
                if (!source.hasChunk(group.x, group.z)) return null;
                var chunk = source.getChunkNow(group.x, group.z);
                if (chunk == null) return null;
                if (!formed) continue;
                for (int i = 0; i < group.cells.size(); i++) {
                    PlacedCell cell = group.cells.get(i);
                    if (!matchesBlock(chunk.getBlockState(cell.pos), cell.kind, cell.expected, cell.pos, null)) {
                        formed = false;
                        break;
                    }
                }
            }
            return formed;
        }
    }

    public Placement at(BlockPos controller, Direction back, Block controllerBlock) {
        return new Placement(controller, back, controllerBlock);
    }

    /** 設計図: 部品・外装板・空気の位置と、置くもの（コントローラと形の外は含めない）。 */
    public void place(BlockPos controller, Direction back, BiConsumer<BlockPos, BlockState> out) {
        for (Cell c : cells()) {
            switch (c.slot.kind()) {
                case PART, PANEL -> out.accept(pos(controller, back, c.x, c.y, c.z), c.slot.block().get().defaultBlockState());
                case AIR -> out.accept(pos(controller, back, c.x, c.y, c.z), Blocks.AIR.defaultBlockState());
                default -> {
                }
            }
        }
    }
}
