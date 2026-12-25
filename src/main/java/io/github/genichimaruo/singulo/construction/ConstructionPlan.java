package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.Shapes;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToDoubleFunction;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;

/** 設備のいちばん下をステーションと同じ高さ、手前の外周通路をその背面にそろえる。 */
public final class ConstructionPlan {
    public static final int ROOF_REACH = 3;
    @Nullable public final Blueprints.Kind kind;
    public final Direction back;
    /** ステーションと昇降口の向きは変えず、機械本体の正面と外装位置だけを回す。 */
    public final Direction machineBack;
    public final int size;
    /** ステーション正面から見た右が正。ステーションは外周足場を除いた本体の幅に収める。 */
    public final int offset, minOffset, maxOffset;
    public final BlockPos controller, shaft, approach;
    final Map<BlockPos, BlockState> layout;
    final List<List<BlockPos>> layers = new ArrayList<>();
    final Set<BlockPos> panels;
    private final Set<BlockPos> manual = new java.util.LinkedHashSet<>();
    private final Map<BlockPos, RecordedWater> water = new HashMap<>();
    private final Set<RecordedWater> ready = new HashSet<>();
    final boolean lining;
    final BlockPos low, high, stationFront;
    final AABB bounds;
    final int total;

    public ConstructionPlan(BlockPos station, Direction back, ItemStack card) {
        this(station, back, card, 0);
    }

    private static Map<BlockPos, BlockState> transform(Map<BlockPos, BlockState> source, Direction originalBack,
                                                        boolean flip, Rotation rotation) {
        if (!flip && rotation == Rotation.NONE) return source;
        var mirror = !flip ? Mirror.NONE : originalBack.getAxis() == Direction.Axis.Z ? Mirror.FRONT_BACK : Mirror.LEFT_RIGHT;
        var result = new LinkedHashMap<BlockPos, BlockState>();
        source.forEach((p, state) -> {
            var pos = switch (mirror) {
                case NONE -> p;
                case FRONT_BACK -> new BlockPos(-p.getX(), p.getY(), p.getZ());
                case LEFT_RIGHT -> new BlockPos(p.getX(), p.getY(), -p.getZ());
            };
            var rotated = state.mirror(mirror).rotate(rotation);
            // ステーションなど、向きを持っていても rotate / mirror を実装していないブロックも揃える。
            var facing = BlockStateProperties.HORIZONTAL_FACING;
            if (state.hasProperty(facing) && rotated.hasProperty(facing)) {
                rotated = rotated.setValue(facing, rotation.rotate(mirror.mirror(state.getValue(facing))));
            }
            result.put(pos.rotate(rotation), rotated);
        });
        return result;
    }

    public ConstructionPlan(BlockPos station, Direction back, ItemStack card, int offset) {
        this.back = back;
        var record = ConstructionBlueprintItem.recording(card);
        kind = record == null ? ConstructionBlueprintItem.kind(card) : null;
        if (record == null && kind == null) throw new IllegalArgumentException("Blank construction blueprint");
        size = record == null ? ConstructionBlueprintItem.size(card, kind) : ConstructionBlueprintItem.turns(card);
        machineBack = Rotation.values()[BlueprintEdit.turns(card)].rotate(back);
        boolean flip = BlueprintEdit.mirrored(card);
        Map<BlockPos, BlockState> relative;
        if (record == null) {
            relative = transform(Blueprints.layout(kind, BlockPos.ZERO, machineBack, size), machineBack, flip, Rotation.NONE);
        } else {
            // 原点まわりに位置と向きを一緒に回し、装置と同じ基準で手前・左右を揃える。
            int turns = Math.floorMod(back.get2DDataValue() - record.back().get2DDataValue() + size, 4);
            relative = transform(record.blocks(), record.back(), flip, Rotation.values()[turns]);
        }
        var offsets = relative.keySet();
        int front = offsets.stream().mapToInt(this::depth).min().orElseThrow();
        int bottom = offsets.stream().mapToInt(BlockPos::getY).min().orElseThrow();
        var right = back.getClockWise();
        shaft = station.relative(right);
        approach = shaft.relative(back.getOpposite());
        stationFront = station.relative(back.getOpposite());
        int min = offsets.stream().mapToInt(p -> along(p, right)).min().orElseThrow();
        int max = offsets.stream().mapToInt(p -> along(p, right)).max().orElseThrow();
        // 偶数幅でも以前と同じ中央を基準にする。端まで寄せても右隣の昇降口は外周の床に接する。
        int center = (min + max) / 2;
        if (flip) center = min + max - center; // 偶数幅の半マスの丸めも反転し、同じ場所に収める。
        minOffset = center - max;
        maxOffset = center - min;
        this.offset = io.github.genichimaruo.singulo.compat.Legacy.clamp(offset, minOffset, maxOffset);
        controller = station.relative(back, 2 - front).relative(right, this.offset - center).above(-bottom);
        var placed = new LinkedHashMap<BlockPos, BlockState>();
        relative.forEach((p, state) -> placed.put(controller.offset(p), state));
        layout = java.util.Collections.unmodifiableMap(placed);
        var spec = kind == null ? null : Shapes.spec(kind, size);
        panels = spec == null ? Set.of() : new HashSet<>(spec.panelSlots(controller, machineBack));
        lining = spec != null && spec.acceptsLining();
        var box = net.minecraft.world.level.levelgen.structure.BoundingBox.encapsulatingPositions(layout.keySet()).orElseThrow();
        low = new BlockPos(box.minX() - 1, box.minY(), box.minZ() - 1);
        high = new BlockPos(box.maxX() + 1, box.maxY(), box.maxZ() + 1);
        bounds = io.github.genichimaruo.singulo.compat.Legacy.fullBlocks(low, high);
        for (int i = 0; i < box.getYSpan(); i++) layers.add(new ArrayList<>());
        var enclosed = new HashMap<BlockPos, Boolean>();
        int count = 0;
        for (var entry : layout.entrySet()) {
            if (!entry.getValue().isAir()) {
                if (recorded() && (RecordedWater.source(entry.getValue())
                        ? !RecordedWater.enclosed(entry.getKey(), low.getY(), layout::get, enclosed, water)
                        : RecordedPlacement.manual(entry.getKey(), entry.getValue(), low.getY(), layout::get, enclosed))) {
                    manual.add(entry.getKey());
                    continue;
                }
                if (recorded() && RecordedPlacement.secondary(entry.getValue())) continue;
                layers.get(entry.getKey().getY() - low.getY()).add(entry.getKey());
                count++;
            }
        }
        total = count;
        // 積み荷の見積もりは奥から。各機の設置順は現場の通行状況で変わる。
        for (var row : layers) row.sort(Comparator.comparingInt(this::depth).reversed()
                .thenComparingInt(p -> along(p, right)));
        layers.replaceAll(List::copyOf);
    }

    public List<BlockPos> parts(int layer) { return layers.get(layer); }
    public Map<BlockPos, BlockState> drawing() { return layout; }
    /** 足場用の外周は撤去範囲に含めない。 */
    public Iterable<BlockPos> volume() {
        return BlockPos.betweenClosed(low.offset(1, 0, 1), high.offset(-1, 0, -1));
    }
    /** 掘削を明示的に選んだ場合だけ、外周の通路と屋根上の作業空間も対象にする。 */
    public Iterable<BlockPos> excavationVolume() {
        return BlockPos.betweenClosed(low, high.above(2));
    }
    /** 昇降口は外周通路に接する1列だけ。ステーションや隣の倉庫まで範囲を広げない。 */
    public Iterable<BlockPos> shaftVolume() {
        return BlockPos.betweenClosed(shaft, shaft.atY(high.getY() + 2));
    }

    /** 昇降口を地上から掘り始める場所。天井の上や足元のない穴からは入れない。 */
    public static boolean entranceStand(Level level, BlockPos feet) {
        return LoadedChunks.at(level, feet) && level.isEmptyBlock(feet) && Double.isFinite(standHeight(level, feet));
    }

    boolean hasEntranceStand(Level level, BlockPos base) {
        for (var side : Direction.Plane.HORIZONTAL) {
            if (entranceStand(level, base.relative(side))) return true;
        }
        return false;
    }

    /** 掘削の初手を判定する時点では、まだ正面の仮設床を張っていない。 */
    boolean canOpenApproach(Level level) {
        return hasEntranceStand(level, approach) || LoadedChunks.at(level, stationFront) && level.isInWorldBounds(stationFront.below())
                && level.isEmptyBlock(stationFront.below()) && level.isEmptyBlock(stationFront) && level.isEmptyBlock(stationFront.above());
    }

    /** 横から入れる場合は正面の壁に触れない。開けるのは昇降口手前の足・頭だけ。 */
    boolean needsApproach(Level level) {
        return LoadedChunks.at(level, approach) && (!level.isEmptyBlock(approach) || !level.isEmptyBlock(approach.above()))
                && !hasEntranceStand(level, shaft);
    }

    /** 足元だけ開いた壁も通路にならない。上から入れる開口があれば既存の梁を残す。 */
    boolean sealedLanding(Level level) {
        var entry = shaft.relative(back);
        boolean openBelow = false;
        for (int y = 0; y <= layers.size() + 1; y++) {
            boolean open = level.isEmptyBlock(entry.above(y));
            if (open && openBelow) return false;
            openBelow = open;
        }
        return true;
    }

    public boolean recorded() { return kind == null; }
    public boolean manual(BlockPos pos) { return manual.contains(pos); }
    boolean hasManual() { return !manual.isEmpty(); }

    @Nullable
    BlockPos nextManual(Level level) {
        for (var p : manual) if (!matches(level, p)) return p;
        return null;
    }
    public BlockState part(BlockPos pos) { return layout.get(pos); }

    public BlockState dryPart(BlockPos pos) {
        var state = part(pos);
        return water.containsKey(pos) && RecordedWater.logged(state) ? RecordedWater.dry(state) : state;
    }

    /** 乾いた部材と注水は別の仕事。再読込や中断を経ても施工先の現状だけで次の資材が決まる。 */
    public Block material(Level level, BlockPos pos) {
        var want = part(pos);
        if (water.containsKey(pos) && RecordedWater.logged(want) && level.getBlockState(pos).is(want.getBlock())) {
            return Blocks.WATER;
        }
        return RecordedPlacement.material(want);
    }

    /** 水没予定地に先に水が流れ込んだ場合。既存の水源はそのまま部材に含める。 */
    public boolean buildingInWater(Level level, BlockPos pos) {
        return water.containsKey(pos) && RecordedWater.logged(part(pos)) && level.getBlockState(pos).is(Blocks.WATER);
    }

    /** 深い池の上段は、部材を置くマスが空気でも直下の水源には立てない。 */
    public boolean buildFromShore(Level level, BlockPos pos) {
        return water.containsKey(pos) && RecordedWater.logged(part(pos))
                && (level.getBlockState(pos).is(Blocks.WATER) || RecordedWater.source(level.getBlockState(pos.below())));
    }

    boolean partial(Level level, BlockPos pos) {
        return water.containsKey(pos) && RecordedWater.partial(part(pos), level.getBlockState(pos));
    }

    public boolean available(Level level, BlockPos pos) {
        if (!level.isEmptyBlock(pos)) return partial(level, pos) || buildingInWater(level, pos);
        // ドア・ベッドの片側だけが空いていても、修復の出庫や施工予約をしない。
        var state = part(pos);
        if (state == null || !RecordedPlacement.paired(state)) return true;
        var other = RecordedPlacement.other(pos, state);
        return LoadedChunks.at(level, other) && level.isEmptyBlock(other);
    }

    /** スケジューラでは池ごとに一度、設置直前には再度実地で確かめる。 */
    void checkWater(Level level, int layer) {
        ready.clear();
        if (water.isEmpty()) return;
        var seen = new HashSet<RecordedWater>();
        for (var p : layers.get(layer)) {
            var pool = water.get(p);
            if (pool != null && seen.add(pool) && pool.ready(level, this)) ready.add(pool);
        }
    }

    public boolean filling(BlockPos pos) { return ready.contains(water.get(pos)); }

    public Set<BlockPos> shore(BlockPos pos) {
        var pool = water.get(pos);
        return pool == null ? Set.of() : pool.shore();
    }

    @Nullable
    RecordedWater pool(BlockPos pos) { return water.get(pos); }

    public boolean onFloor(BlockPos p, int layer) {
        return p.getY() == low.getY() + layer && p.getX() >= low.getX() && p.getX() <= high.getX()
                && p.getZ() >= low.getZ() && p.getZ() <= high.getZ();
    }

    /**
     * 予約するマスは設計段のまま、実際の足の高さだけを求める。設置済みならその上、空きなら下段の上。
     * 下付きハーフは段の上下どちらでも半マスずれる。塀・柵など高い縁や細い足場は立ち位置にしない。
     */
    public static double standHeight(Level level, BlockPos cell) {
        return standHeight(level, cell, null, new BlockPos.MutableBlockPos());
    }

    /** 立ち位置を選ぶ1回の間だけ、作業者の衝突条件と走査用の座標を共用する。床や頭上は毎回読み直す。 */
    public static ToDoubleFunction<BlockPos> standHeights(Level level, CollisionContext worker) {
        var cursor = new BlockPos.MutableBlockPos();
        return cell -> standHeight(level, cell, worker, cursor);
    }

    private static double standHeight(Level level, BlockPos cell, @Nullable CollisionContext worker,
                                      BlockPos.MutableBlockPos cursor) {
        var chunk = LoadedChunks.get(level, cell);
        if (chunk == null) return Double.NaN;
        var state = chunk.getBlockState(cell);
        boolean empty = state.isAir();
        if (empty) state = chunk.getBlockState(cursor.setWithOffset(cell, Direction.DOWN));
        return surface(level, chunk, cell, state, empty, worker, cursor);
    }

    /** 設置によって退路が変わるかを、ブロックを置く前に調べる。 */
    public static double surface(Level level, BlockPos support, BlockState state) {
        var chunk = LoadedChunks.get(level, support);
        return chunk == null ? Double.NaN
                : surface(level, chunk, support, state, false, null, new BlockPos.MutableBlockPos());
    }

    private static double surface(Level level, LevelChunk chunk, BlockPos cell, BlockState state, boolean empty,
                                  @Nullable CollisionContext worker, BlockPos.MutableBlockPos cursor) {
        if (state.isAir() || state.is(Blocks.MAGMA_BLOCK) || !state.getFluidState().isEmpty()) return Double.NaN;
        int y = cell.getY() - (empty ? 1 : 0);
        cursor.set(cell.getX(), y + 2, cell.getZ());
        if (!level.isInWorldBounds(cursor) || !chunk.getBlockState(cursor).isAir()) return Double.NaN;
        // 空きマスなら足場の1つ上はすでに空気と確認済み。
        if (!empty && !chunk.getBlockState(cursor.move(Direction.DOWN)).isAir()) return Double.NaN;
        cursor.setY(y);
        if (!(state.getBlock() instanceof SlabBlock || state.getBlock() instanceof StairBlock)
                && !state.isFaceSturdy(level, cursor, Direction.UP)) return Double.NaN;
        var shape = state.getCollisionShape(level, cursor);
        if (shape.isEmpty() || worker != null && state.getCollisionShape(level, cursor, worker).isEmpty()) return Double.NaN;
        double h = shape.max(Direction.Axis.Y);
        return h >= 0.5 && h <= 1 ? y + h : Double.NaN;
    }

    /** 施工段の直上に既存の屋根などがあると、内側に立てないか、設置後に上を歩けない。 */
    public static boolean lowCeiling(Level level, BlockPos target) {
        var chunk = LoadedChunks.get(level, target);
        return chunk != null && (!chunk.getBlockState(target.above()).isAir() || !chunk.getBlockState(target.above(2)).isAir());
    }

    public boolean inReach(Level level, BlockPos from, BlockPos target) {
        if (from.getY() != target.getY()) return false;
        if (buildFromShore(level, target) && shore(target).contains(from)) return true;
        // 完成した池は連続する水面の岸から給水。水が回った中心部に足場を要求しない。
        if (filling(target) && material(level, target) == Blocks.WATER) return shore(target).contains(from);
        int distance = from.distManhattan(target);
        if (distance == 1) return true;
        // 軒下は外周の足場から水平に施工する。途中に1個でもブロックがあれば通さない。
        if (distance >= 2 && distance <= ROOF_REACH && (from.getX() == target.getX() || from.getZ() == target.getZ())
                && lowCeiling(level, target)) {
            int dx = Integer.signum(target.getX() - from.getX()), dz = Integer.signum(target.getZ() - from.getZ());
            for (int i = 1; i < distance; i++) if (!level.isEmptyBlock(from.offset(i * dx, 0, i * dz))) return false;
            return true;
        }
        int forward = depth(target) - depth(from);
        if (forward < 1 || forward > 2 || Math.abs(column(target) - column(from)) > 1) return false;
        return level.isEmptyBlock(from.relative(back))
                && (forward == 1 || level.isEmptyBlock(target.relative(back, -1)));
    }

    public int column(BlockPos pos) { return along(pos, back.getClockWise()); }

    public int depth(BlockPos pos) {
        return along(pos, back);
    }

    private static int along(BlockPos pos, Direction direction) {
        return pos.getX() * direction.getStepX() + pos.getZ() * direction.getStepZ();
    }

    public boolean matches(Level level, BlockPos pos) {
        if (recorded()) return RecordedPlacement.matches(level, layout, pos);
        return Blueprints.matches(layout.get(pos), level.getBlockState(pos), panels.contains(pos), lining);
    }

    boolean loaded(Level level) {
        return LoadedChunks.between(level, low, high);
    }

    Iterable<BlockPos> floor(int layer) {
        return BlockPos.betweenClosed(low.above(layer), high.atY(low.getY() + layer));
    }
}
