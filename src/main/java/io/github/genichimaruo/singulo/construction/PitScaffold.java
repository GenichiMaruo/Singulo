package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * 露天採掘の仮設足場。掘る段の1つ下に床を張り、入口から昇降路でつなぐ。地山のある所は地山を床にするので、張るのは空いた所だけ。
 * 壁を寄せた採掘場では、入口から底の真上まで桟橋を伸ばし、その先から降ろす。
 */
public final class PitScaffold {
    /** 1 tick に調べるマスと、外すマスの上限。 */
    private static final int LOOKUPS = 2048, SWEEP = 1024, ROUTE_CELLS = OpenPitPlan.SIDE_LIMIT * OpenPitPlan.SIDE_LIMIT;

    /**
     * 昇降路。column の列を上下に動く。ground は地上側、side は作業階側で乗り降りする列（column と同じこともある）。
     * 3つとも、高さは地上に立ったときの足のマス。
     */
    public record Lift(BlockPos column, BlockPos ground, BlockPos side) {}

    /**
     * 今の作業階。アンドロイドは layer の高さを足元にして、rim の中を歩く。lift がなければ入口から歩いて入れる。
     * bridge は、入口から昇降路まで渡した桟橋の床。
     */
    public record Site(OpenPitPlan.Area rim, OpenPitPlan.Area area, int layer, @Nullable Lift lift, LongSet bridge) {
        /** 入口と昇降路の間で歩いてよい列か。採掘場の外は自由に歩ける。 */
        public boolean walkway(int x, int z) {
            return !rim.contains(x, z) || lift != null && bridge.contains(BlockPos.asLong(x, lift.ground.getY() - 1, z));
        }

        /** 作業階で歩いてよいマスか。床のない列は、縁を斜めに渡ろうとして落ちるので通さない。 */
        public boolean floored(ServerLevel level, int x, int y, int z) {
            return y >= layer && !(OpenPitStationBlockEntity.passable(level, new BlockPos(x, layer, z))
                    && OpenPitStationBlockEntity.passable(level, new BlockPos(x, layer - 1, z)));
        }

        /** 昇降路を降りて立つマス。掘り進むと1段下がる。 */
        public BlockPos landing(ServerLevel level) {
            int ground = lift.column.getY(), y = layer;
            if (layer < ground) {
                for (y = ground; y > layer && OpenPitStationBlockEntity.passable(level, new BlockPos(lift.side.getX(), y - 1, lift.side.getZ())); ) y--;
            } else {
                while (y < layer + 4 && !(OpenPitStationBlockEntity.passable(level, new BlockPos(lift.side.getX(), y, lift.side.getZ()))
                        && OpenPitStationBlockEntity.passable(level, new BlockPos(lift.side.getX(), y + 1, lift.side.getZ())))) y++;
            }
            return new BlockPos(lift.side.getX(), y, lift.side.getZ());
        }

        /** 作業階に立っているか。斜面に落ちたり、地上に残ったりしているアンドロイドは含まない。 */
        public boolean holds(double x, double y, double z) {
            return rim.contains((int) Math.floor(x), (int) Math.floor(z)) && y > layer - 0.6 && y < layer + 3.5;
        }
    }

    /** 床を張るマスの下ごしらえの結果。 */
    enum Cell { CLEAR, KEEP, WAIT }

    private final OpenPitStationBlockEntity station;
    /** 自分で張った床のうち、まだ残っている物。 */
    private final LongOpenHashSet owned = new LongOpenHashSet();
    private final LongOpenHashSet wanted = new LongOpenHashSet(), bridge = new LongOpenHashSet();
    private final LongArrayList queue = new LongArrayList(), stale = new LongArrayList(), kept = new LongArrayList();
    private int cursor;
    private boolean retired;
    @Nullable private Site site, next;

    PitScaffold(OpenPitStationBlockEntity station) {
        this.station = station;
    }

    @Nullable Site site() { return site; }
    boolean isEmpty() { return owned.isEmpty(); }
    int size() { return owned.size(); }
    boolean owns(BlockPos pos) { return owned.contains(pos.asLong()); }
    long[] save() { return owned.toLongArray(); }

    void load(long[] cells) {
        abort();
        retired = false;
        site = null;
        stale.clear();
        kept.clear();
        wanted.clear();
        owned.clear();
        for (long cell : cells) owned.add(cell);
    }

    /** 張りかけの段をやめる。今の作業階はそのまま使える。 */
    void abort() {
        next = null;
        queue.clear();
        cursor = 0;
    }

    /** 全部の床を不要にする。外すのは {@link #sweep}。 */
    void retire() {
        if (retired) return;
        retired = true;
        abort();
        site = null;
        wanted.clear();
        bridge.clear();
        kept.clear();
        stale.clear();
        stale.addAll(owned);
    }

    private static Block scaffold() { return SinguloBlocks.CONSTRUCTION_SCAFFOLD.get(); }

    /** 足場が置けるか、もう上に立てるか。 */
    private static boolean open(ServerLevel server, BlockPos pos) {
        return OpenPitStationBlockEntity.passable(server, pos);
    }

    // ------------------------------------------------------------------ 張る

    /** 段 layer を掘る床を用意する。true になるまでアンドロイドに掘らせない。done は掘る物がない区画。 */
    boolean prepare(ServerLevel server, OpenPitPlan plan, int lift, int layer, BitSet done, List<RuinAndroid> crew) {
        if (next == null && !plan(server, plan, lift, layer, done, crew)) return false;
        int budget = ConstructionSettings.scaffoldsPerTick();
        for (int looks = LOOKUPS; cursor < queue.size(); cursor++, looks--) {
            if (budget <= 0 || looks <= 0) return false;
            var pos = BlockPos.of(queue.getLong(cursor));
            var state = server.getBlockState(pos);
            if (state.is(scaffold()) && owned.contains(pos.asLong())) {
                wanted.add(pos.asLong());
                var rails = shape(server, plan, pos);
                if (state != rails) server.setBlock(pos, rails, Block.UPDATE_CLIENTS);
                continue;
            }
            if (!open(server, pos) || !server.isInWorldBounds(pos)) continue;
            switch (station.clearCell(server, pos, state)) {
                case WAIT -> { return false; }
                case KEEP -> { continue; }
                case CLEAR -> { }
            }
            if (!server.setBlock(pos, shape(server, plan, pos), Block.UPDATE_CLIENTS)
                    || !(server.getBlockEntity(pos) instanceof ConstructionScaffoldBlock.Anchor anchor)) continue;
            anchor.station = station.getBlockPos();
            anchor.setChanged();
            owned.add(pos.asLong());
            wanted.add(pos.asLong());
            budget--;
        }
        site = next;
        abort();
        stale.clear();
        kept.clear();
        for (long cell : owned) if (!wanted.contains(cell)) stale.add(cell);
        station.setChanged();
        return true;
    }

    /** 昇降路・桟橋・床の範囲を決める。 */
    private boolean plan(ServerLevel server, OpenPitPlan plan, int lift, int layer, BitSet done, List<RuinAndroid> crew) {
        retired = false;
        bridge.clear();
        Lift way = null;
        int ground = plan.gate.getY();
        var entry = plan.gate.relative(plan.back);
        if (layer > ground) way = new Lift(plan.gate, plan.gate, entry);
        else if (layer < ground - 1) {
            way = descend(server, plan, lift, layer);
            if (way == null) {
                station.blocked(entry);
                return false;
            }
        }
        // 昇降路を移す間に、前の昇降路へ桟橋を渡してアンドロイドを閉じ込めない。
        if (site != null && site.lift != null && (way == null || !way.column.equals(site.lift.column))
                && crew.stream().anyMatch(RuinAndroid::ridingPitLift)) return false;

        var area = plan.area(lift);
        var root = way == null ? entry : way.side;
        int home = plan.tileAt(lift, io.github.genichimaruo.singulo.compat.Legacy.clamp(root.getX(), area.x0(), area.x1()), io.github.genichimaruo.singulo.compat.Legacy.clamp(root.getZ(), area.z0(), area.z1()));
        queue.clear();
        cursor = 0;
        wanted.clear();
        bridge.forEach(queue::add);
        for (int tile : tiles(plan, lift, layer, done, home, crew)) {
            var cells = plan.tile(lift, tile);
            for (int z = cells.z0(); z <= cells.z1(); z++) {
                for (int x = cells.x0(); x <= cells.x1(); x++) queue.add(BlockPos.asLong(x, layer - 1, z));
            }
        }
        next = new Site(plan.rim, area, layer, way, new LongOpenHashSet(bridge));
        return true;
    }

    /** 床が要る区画。掘る物のある区画を入口側から枝のようにつなぎ、アンドロイドが立っている所も含める。入口に近い順。 */
    private static List<Integer> tiles(OpenPitPlan plan, int lift, int layer, BitSet done, int home, List<RuinAndroid> crew) {
        int columns = plan.columns(lift), count = plan.tiles(lift);
        var order = Comparator.<Integer>comparingInt(t -> Math.max(Math.abs(t % columns - home % columns), Math.abs(t / columns - home / columns)))
                .thenComparingInt(t -> t);
        var work = new ArrayList<Integer>();
        for (int t = done.nextClearBit(0); t < count; t = done.nextClearBit(t + 1)) work.add(t);
        for (var a : crew) {
            int under = plan.tileAt(lift, a.getBlockX(), a.getBlockZ());
            if (under >= 0 && Math.abs(a.getY() - layer) < 4) work.add(under);
        }
        work.sort(order);
        var linked = new BitSet(count);
        linked.set(home);
        for (int tile : work) {
            for (int t = tile; !linked.get(t); ) {
                linked.set(t);
                int dx = home % columns - t % columns, dz = home / columns - t / columns;
                t += Math.abs(dx) >= Math.abs(dz) ? Integer.signum(dx) : Integer.signum(dz) * columns;
            }
        }
        var result = new ArrayList<>(linked.stream().boxed().toList());
        result.sort(order);
        return result;
    }

    /**
     * 地上から降りる列を探す。入口から地上の高さを歩いて、今のベンチの中で layer まで縦に空いている、いちばん近い列。
     * 岩盤などで届く列がなければ、いちばん深く降りられる列にする。途中のマスは桟橋にする。
     */
    @Nullable
    private Lift descend(ServerLevel server, OpenPitPlan plan, int lift, int layer) {
        var rim = plan.rim;
        var area = plan.area(lift);
        int ground = plan.gate.getY(), width = rim.width();
        var came = new int[rim.cells()];
        java.util.Arrays.fill(came, -2);
        var cells = new LongArrayList();
        var first = plan.gate.relative(plan.back);
        if (!open(server, first) || !open(server, first.above())) return null;
        cells.add(first.asLong());
        came[(first.getZ() - rim.z0()) * width + first.getX() - rim.x0()] = -1;
        int best = -1, bestDepth = Integer.MAX_VALUE;
        var sides = List.of(plan.back, plan.back.getClockWise(), plan.back.getCounterClockWise(), plan.back.getOpposite());
        for (int i = 0; i < cells.size() && cells.size() < ROUTE_CELLS; i++) {
            var pos = BlockPos.of(cells.getLong(i));
            if (area.contains(pos.getX(), pos.getZ())) {
                int y = ground;
                while (y > layer + 1 && (open(server, new BlockPos(pos.getX(), y - 1, pos.getZ())) || owns(new BlockPos(pos.getX(), y - 1, pos.getZ())))) y--;
                if (y < bestDepth) {
                    best = i;
                    bestDepth = y;
                    if (y <= layer + 1) break;
                }
            }
            for (var side : sides) {
                var to = pos.relative(side);
                if (!rim.contains(to.getX(), to.getZ())) continue;
                int index = (to.getZ() - rim.z0()) * width + to.getX() - rim.x0();
                if (came[index] != -2 || !open(server, to) || !open(server, to.above())) continue;
                came[index] = i;
                cells.add(to.asLong());
            }
        }
        if (best < 0) return null;
        var column = BlockPos.of(cells.getLong(best));
        var from = plan.gate;
        for (int i = came[(column.getZ() - rim.z0()) * width + column.getX() - rim.x0()]; i >= 0; ) {
            var pos = BlockPos.of(cells.getLong(i));
            if (from.equals(plan.gate)) from = pos;
            bridge.add(pos.below().asLong());
            i = came[(pos.getZ() - rim.z0()) * width + pos.getX() - rim.x0()];
        }
        return new Lift(column, from, column);
    }

    /** 桟橋は両脇に、地上より高い床は採掘場の外周に手すりを付ける。 */
    private BlockState shape(ServerLevel server, OpenPitPlan plan, BlockPos pos) {
        var block = SinguloBlocks.CONSTRUCTION_SCAFFOLD.get();
        if (bridge.contains(pos.asLong())) {
            var gate = plan.gate.below();
            var column = next == null || next.lift == null ? gate : next.lift.column.below();
            return block.railed(server, pos, side -> {
                var to = pos.relative(side);
                return bridge.contains(to.asLong()) || to.equals(gate) || to.equals(column);
            });
        }
        if (pos.getY() <= plan.datum) return block.connected(server, pos);
        return block.connected(server, pos, new BlockPos(plan.rim.x0(), pos.getY(), plan.rim.z0()),
                new BlockPos(plan.rim.x1(), pos.getY(), plan.rim.z1()), plan.gate);
    }

    // ------------------------------------------------------------------ 外す

    /** 使い終えた床を外す。担当のアンドロイドは下の床へ降ろし、ほかの人や生き物が乗っている所は降りるまで残す。 */
    void sweep(ServerLevel server, Set<UUID> crew) {
        if (stale.isEmpty()) {
            if (kept.isEmpty() || server.getGameTime() % 20 != 0) return;
            stale.addAll(kept);
            kept.clear();
        }
        LongSet busy = occupied(server, crew);
        for (int n = 0; n < SWEEP && !stale.isEmpty(); n++) {
            long cell = stale.removeLong(stale.size() - 1);
            if (wanted.contains(cell) || !owned.contains(cell)) continue;
            if (!LoadedChunks.at(server, BlockPos.of(cell)) || busy.contains(cell)) kept.add(cell);
            else remove(server, cell);
        }
        station.setChanged();
    }

    private void remove(ServerLevel server, long cell) {
        var pos = BlockPos.of(cell);
        if (server.getBlockEntity(pos) instanceof ConstructionScaffoldBlock.Anchor anchor && station.getBlockPos().equals(anchor.station)) {
            server.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        owned.remove(cell);
    }

    /** 本体の撤去。誰かが乗っている床と、読み込まれていない床は、足場ブロックが後で自分で消える。 */
    void dismantle(ServerLevel server) {
        LongSet busy = occupied(server, Set.of());
        for (long cell : owned.toLongArray()) {
            if (LoadedChunks.at(server, BlockPos.of(cell)) && !busy.contains(cell)) remove(server, cell);
        }
        load(new long[0]);
    }

    private LongSet occupied(ServerLevel server, Set<UUID> ignored) {
        var cells = new LongOpenHashSet();
        if (owned.isEmpty()) return cells;
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (long cell : owned) {
            int x = BlockPos.getX(cell), y = BlockPos.getY(cell), z = BlockPos.getZ(cell);
            x0 = Math.min(x0, x);
            y0 = Math.min(y0, y);
            z0 = Math.min(z0, z);
            x1 = Math.max(x1, x);
            y1 = Math.max(y1, y);
            z1 = Math.max(z1, z);
        }
        var box = new AABB(x0, y0, z0, x1 + 1, y1 + 4, z1 + 1);
        for (var e : server.getEntitiesOfClass(LivingEntity.class, box, e -> !e.isSpectator() && !ignored.contains(e.getUUID()))) {
            var feet = e.getBoundingBox();
            // 跳んでいる間に足元を外さないよう、跳ぶ高さの分まで下を見る。
            for (var p : BlockPos.betweenClosed(BlockPos.containing(feet.minX, feet.minY - 1.3, feet.minZ),
                    BlockPos.containing(feet.maxX, feet.minY, feet.maxZ))) cells.add(p.asLong());
        }
        return cells;
    }
}
