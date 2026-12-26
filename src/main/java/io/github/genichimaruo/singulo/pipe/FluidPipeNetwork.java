package io.github.genichimaruo.singulo.pipe;

import io.github.genichimaruo.singulo.android.work.SurveyGlassesItem;
import io.github.genichimaruo.singulo.cable.MeteredConduitBlockEntity;
import io.github.genichimaruo.singulo.data.ConfigMigration;
import io.github.genichimaruo.singulo.multiblock.PortBlockEntity;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import io.github.genichimaruo.singulo.wormhole.WormholePortBlockEntity;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.fluids.CauldronFluidContent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;

/**
 * つながった液体パイプのひとまとまり。液体は溜めず、搬入時に受け手へ直接届ける。パイプ自体は tick しない。
 * <p>
 * 電線（{@code EnergyNetwork}）と同じく、分かれ目のないパイプの並び（区間）は1つの制約にまとめる。毎周期の仕事は口と分かれ目の数で
 * 決まり、パイプの長さには効かない（つなぎ直したときに1回たどるだけ）。口から口への経路（分かれ目の数で最短）は初めて使うときに
 * 求めて覚え、運べる量は経路のいちばん細い区間・分かれ目の残りで決まる。同じ区間を通る受け渡しはその容量を分け合う。
 * <p>
 * 各機械が押し込んだ液体だけを、受け入れ可能な面へ届ける。
 * <p>
 * 流れの見た目（パイプの中の液体と向き）は {@link #DISPLAY} tick ごとに、実際に流れた経路だけを広げて決め、変わったパイプにだけ送る。
 */
public final class FluidPipeNetwork {
    /** 受け渡しの周期（tick）。 */
    static final int INTERVAL = 5;
    /** 見た目をまとめて送る間隔（tick。INTERVAL の倍数）。 */
    static final int DISPLAY = 10;
    private static final Set<FluidPipeNetwork> ACTIVE = Collections.newSetFromMap(new IdentityHashMap<>());
    /** まだネットワークに入っていないパイプ。読み込みやつなぎ替えのたびに作り直さず、次の tick にまとめて作る。 */
    private static final Set<FluidPipeBlockEntity> PENDING = Collections.newSetFromMap(new IdentityHashMap<>());

    /** 分かれ目・口に面したパイプ（それ自体が1本ぶんの容量を持つ）。 */
    private static final class Node {
        final BlockPos pos;
        final long capacity;
        final List<Segment> edges = new ArrayList<>();

        Node(BlockPos pos, long capacity) {
            this.pos = pos;
            this.capacity = capacity;
        }
    }

    /** 2つの分かれ目の間の、分かれ目のないパイプの並び。容量は中のパイプのいちばん細いもの。 */
    private static final class Segment {
        final Node a, b;
        /** 両端の分かれ目を含む、a から b への並び（見た目を広げるときだけ使う）。 */
        final List<BlockPos> pipes;
        final long capacity;

        Segment(Node a, Node b, List<BlockPos> pipes, Map<BlockPos, Long> capacities) {
            this.a = a;
            this.b = b;
            this.pipes = List.copyOf(pipes);
            long c = Long.MAX_VALUE;
            for (int i = 1; i < pipes.size() - 1; i++) {
                c = Math.min(c, capacities.get(pipes.get(i)));
            }
            this.capacity = c;
        }

        Node other(Node n) {
            return n == a ? b : a;
        }

        int length() {
            return pipes.size() - 1;
        }
    }

    private record Link(BlockPos a, BlockPos b) {
        static Link of(BlockPos a, BlockPos b) {
            return a.asLong() < b.asLong() ? new Link(a, b) : new Link(b, a);
        }
    }

    private record Endpoint(BlockPos pos, Direction side, Node node) {}

    private record Path(List<Node> nodes, List<Segment> segments) {}

    private record Tree(Map<Node, Segment> parent) {}

    private record Step(Node node, int distance) {}

    private record RouteKey(Node from, Node to) {}

    private record SampleKey(Path path, BlockPos from, BlockPos to) {}

    private static final class Sample {
        long amount;
        FluidStack fluid = FluidStack.EMPTY;
        boolean mixed;

        void add(FluidStack f, long n) {
            amount = saturatedAdd(amount, n);
            if (fluid.isEmpty()) {
                fluid = f.copyWithAmount(1);
            } else if (!FluidStack.isSameFluidSameComponents(fluid, f)) {
                mixed = true;
            }
        }

        void add(Sample other) {
            if (!other.fluid.isEmpty()) {
                add(other.fluid, other.amount);
            }
            mixed |= other.mixed;
        }
    }

    /** 1本のパイプに見せる流れ。 */
    private static final class Flow {
        final Sample sample = new Sample();
        int in, out;
    }

    private static final class SegmentFlow {
        final Sample sample = new Sample();
        boolean forward, backward;
    }

    private final Level level;
    private final Map<BlockPos, FluidPipeBlockEntity> pipes;
    private final Map<BlockPos, Node> nodes;
    private final List<Endpoint> endpoints;
    private final Set<BlockPos> endpointPositions = new HashSet<>();
    private final Set<Segment> segments = Collections.newSetFromMap(new IdentityHashMap<>());
    private final AABB bounds;
    private final Map<Node, Tree> trees = new IdentityHashMap<>();
    private final Map<RouteKey, Path> paths = new HashMap<>();
    /** この周期に使った容量（分かれ目・区間ごと）。 */
    private final Map<Object, Long> used = new IdentityHashMap<>();
    /** 飽和した経路が初めて見つかった時点で、残量のある区間でつながっていたグループ。 */
    @Nullable private Map<Node, Node> openComponents;
    private final Map<SampleKey, Sample> samples = new HashMap<>();
    /** 今、流れ・詰まりを見せているパイプ。 */
    private final Set<BlockPos> lit = new HashSet<>();
    private final long configRevision = ConfigMigration.revision();
    private boolean valid = true;
    private long capacityCycle = Long.MIN_VALUE;
    private boolean routing;
    /** この見た目の間隔で、出せる液体があったか・実際に動いたか（詰まりの表示）。 */
    private boolean offered, moved;

    private FluidPipeNetwork(Level level, Map<BlockPos, FluidPipeBlockEntity> pipes, Map<BlockPos, Node> nodes,
                             List<Endpoint> endpoints) {
        this.level = level;
        this.pipes = pipes;
        this.nodes = nodes;
        this.endpoints = endpoints;
        nodes.values().forEach(n -> segments.addAll(n.edges));
        endpoints.forEach(e -> endpointPositions.add(e.pos));
        AABB b = null;
        for (var e : pipes.entrySet()) {
            b = b == null ? new AABB(e.getKey()) : b.minmax(new AABB(e.getKey()));
            // 前のネットワークが見せていた流れを引き継ぐ（次の見た目の更新で、流れていなければ消す）
            if (e.getValue().visualState() != 0) {
                lit.add(e.getKey());
            }
        }
        bounds = b == null ? new AABB(BlockPos.ZERO) : b;
    }

    static void schedule(FluidPipeBlockEntity pipe) {
        PENDING.add(pipe);
    }

    static void forget(FluidPipeBlockEntity pipe) {
        PENDING.remove(pipe);
    }

    static boolean mayBeEndpoint(Level level, BlockPos pos, @Nullable Direction face) {
        var chunk = LoadedChunks.get(level, pos);
        return chunk != null && (chunk.getBlockEntity(pos) != null
                || level.getCapability(Capabilities.Fluid.BLOCK, pos, chunk.getBlockState(pos), null, face) != null);
    }

    boolean hasNode(BlockPos pos) { return nodes.containsKey(pos); }

    boolean hasEndpoint(BlockPos pos) {
        return endpointPositions.contains(pos);
    }

    void invalidate() {
        if (!valid) {
            return;
        }
        valid = false;
        ACTIVE.remove(this);
        detach();
    }

    private void detach() {
        // 受け渡しの途中に網が切れても、相手が実際に受け取った量が確定してから引き渡す。
        if (routing) return;
        if (capacityCycle == level.getGameTime() / INTERVAL && !used.isEmpty()) {
            for (var node : nodes.values()) pipes.get(node.pos).rememberUsage(capacityCycle, used.getOrDefault(node, 0L));
            for (var segment : segments) {
                MeteredConduitBlockEntity.rememberRun(capacityCycle, pipes, segment.pipes, used.getOrDefault(segment, 0L));
            }
        }
        for (FluidPipeBlockEntity pipe : pipes.values()) {
            if (pipe.network == this) {
                pipe.network = null;
                if (!pipe.isRemoved()) {
                    PENDING.add(pipe);
                }
            }
        }
    }

    private static long perCycle(long perTick) {
        return perTick >= Long.MAX_VALUE / INTERVAL ? Long.MAX_VALUE : perTick * INTERVAL;
    }

    static void build(Level level, FluidPipeBlockEntity start) {
        if (start.isRemoved() || LoadedChunks.blockEntity(level, start.getBlockPos()) != start) return;
        Map<BlockPos, FluidPipeBlockEntity> pipes = new HashMap<>();
        Map<BlockPos, Long> capacities = new HashMap<>();
        Map<BlockPos, List<BlockPos>> adjacent = new HashMap<>();
        Map<BlockPos, List<Map.Entry<BlockPos, Direction>>> devices = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        seen.add(start.getBlockPos());
        queue.add(start.getBlockPos());
        while (!queue.isEmpty()) {
            BlockPos pos = queue.remove();
            if (!(level.getBlockEntity(pos) instanceof FluidPipeBlockEntity be)
                    || !(level.getBlockState(pos).getBlock() instanceof FluidPipeBlock block)) {
                continue;
            }
            if (be.network != null && be.network.routing) return;
            pipes.put(pos, be);
            capacities.put(pos, perCycle(block.capacity()));
            List<BlockPos> neighbors = new ArrayList<>(2);
            adjacent.put(pos, neighbors);
            for (Direction d : Direction.values()) {
                BlockPos next = pos.relative(d);
                // 読み込まれていない先は強制的に読み込まない（読み込まれたときに作り直す）
                var chunk = LoadedChunks.get(level, next);
                if (chunk == null) continue;
                var neighbor = chunk.getBlockEntity(next);
                if (neighbor instanceof FluidPipeBlockEntity && chunk.getBlockState(next).getBlock() instanceof FluidPipeBlock) {
                    neighbors.add(next);
                    if (seen.add(next)) {
                        queue.add(next);
                    }
                } else if (neighbor != null || level.getCapability(Capabilities.Fluid.BLOCK,
                        next, chunk.getBlockState(next), null, d.getOpposite()) != null) {
                    devices.computeIfAbsent(pos, p -> new ArrayList<>()).add(Map.entry(next, d.getOpposite()));
                }
            }
        }
        long cycle = level.getGameTime() / INTERVAL;
        boolean resume = false;
        for (var pipe : pipes.values()) {
            if (pipe.network != null) pipe.network.invalidate();
            resume |= pipe.usedIn(cycle) > 0;
        }
        Map<BlockPos, Node> nodes = new HashMap<>();
        for (BlockPos pos : pipes.keySet()) {
            if (adjacent.get(pos).size() != 2 || devices.containsKey(pos) || pipes.get(pos).injectionPoint
                    || resume && pipes.get(pos).usageBoundary(cycle, pipes, adjacent.get(pos))) {
                nodes.put(pos, new Node(pos, capacities.get(pos)));
            }
        }
        Set<Link> links = new HashSet<>();
        for (Node node : nodes.values()) {
            for (BlockPos neighbor : adjacent.get(node.pos)) {
                if (!links.add(Link.of(node.pos, neighbor))) {
                    continue;
                }
                List<BlockPos> run = new ArrayList<>();
                run.add(node.pos);
                BlockPos previous = node.pos, at = neighbor;
                while (!nodes.containsKey(at)) {
                    run.add(at);
                    List<BlockPos> next = adjacent.get(at);
                    BlockPos following = next.get(0).equals(previous) ? next.get(1) : next.get(0);
                    links.add(Link.of(at, following));
                    previous = at;
                    at = following;
                }
                run.add(at);
                Segment segment = new Segment(node, nodes.get(at), run, capacities);
                node.edges.add(segment);
                if (segment.b != node) {
                    segment.b.edges.add(segment);
                }
            }
        }
        List<Endpoint> endpoints = new ArrayList<>();
        devices.forEach((pos, ds) -> ds.forEach(d -> endpoints.add(new Endpoint(d.getKey(), d.getValue(), nodes.get(pos)))));
        endpoints.sort(Comparator.comparingLong((Endpoint e) -> e.pos.asLong()).thenComparingInt(e -> e.side.ordinal()));
        FluidPipeNetwork network = new FluidPipeNetwork(level, pipes, nodes, List.copyOf(endpoints));
        if (resume) {
            network.capacityCycle = cycle;
            for (var node : nodes.values()) {
                long amount = pipes.get(node.pos).usedIn(cycle);
                if (amount > 0) network.used.put(node, amount);
            }
            for (var segment : network.segments) {
                long amount = MeteredConduitBlockEntity.runUsage(cycle, pipes, segment.pipes);
                if (amount > 0) network.used.put(segment, amount);
            }
        }
        for (FluidPipeBlockEntity pipe : pipes.values()) {
            pipe.network = network;
            PENDING.remove(pipe);
        }
        ACTIVE.add(network);
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        for (FluidPipeBlockEntity pipe : List.copyOf(PENDING)) {
            Level level = pipe.getLevel();
            if (level == null || pipe.isRemoved() || !LoadedChunks.at(level, pipe.getBlockPos())) {
                PENDING.remove(pipe);
            } else if (pipe.network == null) {
                build(level, pipe);
            } else {
                PENDING.remove(pipe);
            }
        }
        for (FluidPipeNetwork network : List.copyOf(ACTIVE)) {
            if (!network.valid || network.level.getServer() != event.getServer()) {
                continue;
            }
            if (network.configRevision != ConfigMigration.revision()) {
                network.invalidate();
                continue;
            }
            long now = network.level.getGameTime();
            if (now % DISPLAY == 0 && network.valid) {
                network.publish();
            }
        }
        // Only the inspected pipe needs exact same-bucket updates for the numerical HUD.
        if (!ACTIVE.isEmpty()) {
            for (var player : event.getServer().getPlayerList().getPlayers()) {
                var level = player.level();
                if (level.getGameTime() % DISPLAY != 0 || !SurveyGlassesItem.wearing(player)) continue;
                if (player.pick(player.blockInteractionRange(), 1, false) instanceof BlockHitResult hit
                        && hit.getType() == HitResult.Type.BLOCK && LoadedChunks.at(level, hit.getBlockPos())
                        && level.getBlockEntity(hit.getBlockPos()) instanceof FluidPipeBlockEntity pipe) {
                    pipe.syncSurveyRate();
                }
            }
        }
    }

    public static void onLevelUnload(LevelEvent.Unload event) {
        ACTIVE.removeIf(n -> n.level == event.getLevel());
        PENDING.removeIf(p -> p.getLevel() == event.getLevel());
    }

    // ------------------------------------------------------------------ 受け渡し

    private record FlowSnapshot(Map<Object, Long> usage, Map<SampleKey, Sample> samples, boolean offered, boolean moved) {}
    private final SnapshotJournal<FlowSnapshot> flowJournal = new SnapshotJournal<>() {
        @Override protected FlowSnapshot createSnapshot() {
            Map<SampleKey, Sample> copy = new HashMap<>();
            samples.forEach((key, sample) -> {
                Sample entry = new Sample();
                entry.add(sample);
                copy.put(key, entry);
            });
            return new FlowSnapshot(new IdentityHashMap<>(used), copy, offered, moved);
        }

        @Override protected void revertToSnapshot(FlowSnapshot state) {
            used.clear();
            used.putAll(state.usage);
            samples.clear();
            samples.putAll(state.samples);
            offered = state.offered;
            moved = state.moved;
            openComponents = null;
        }
    };

    int route(BlockPos inlet, @Nullable Direction face, FluidResource fluid, int amount, TransactionContext tx,
              @Nullable FluidPumpBlockEntity.Outlet pump) {
        if (routing || !valid || fluid.isEmpty() || amount <= 0 || endpoints.isEmpty()) return 0;
        Node origin = nodes.get(inlet);
        if (origin == null) return 0;
        long cycle = level.getGameTime() / INTERVAL;
        beginCycle(cycle);
        flowJournal.updateSnapshots(tx);
        BlockPos source = face == null ? null : inlet.relative(face);
        BlockPos owner = source == null ? null : ownerOf(level, source);
        BlockPos intake = pump == null ? null : pump.sourceOwner();
        // Every endpoint shares the inlet's capacity. Stop when it is reserved,
        // regardless of rotation within the outlet list and transaction outcome.
        int limit = (int) Math.min(amount, remaining(origin, origin.capacity));
        int remaining = limit;
        FluidStack sample = fluid.toStack(1);
        routing = true;
        try {
            offered = true;
            int index = Math.floorMod(cycle, endpoints.size());
            for (int n = 0; n < endpoints.size() && valid && remaining > 0; n++) {
                Endpoint e = endpoints.get(index);
                if (++index == endpoints.size()) index = 0;
                if (e.pos.equals(source) || !canReach(origin, e.node)) continue;
                var chunk = LoadedChunks.get(level, e.pos);
                if (chunk == null) continue;
                // 所有者・搬入口・ワームホールの判定で同じ受け手を使う。次の送液には持ち越さない。
                var state = chunk.getBlockState(e.pos);
                var entity = state.hasBlockEntity() ? chunk.getBlockEntity(e.pos, LevelChunk.EntityCreationType.IMMEDIATE) : null;
                BlockPos receiver = ownerOf(e.pos, entity);
                if (receiver.equals(owner) || receiver.equals(intake)) continue;
                ResourceHandler<FluidResource> target = entity instanceof WormholePortBlockEntity wormhole
                        ? wormhole.pipeFluids() : level.getCapability(Capabilities.Fluid.BLOCK, e.pos, state, entity, e.side);
                if (target == null || !PipeFluidFilter.accepts(target, sample) || !connected(e, state, entity, receiver)) continue;
                Path path = path(origin, e.node);
                int room = (int) Math.min(remaining, available(path, Map.of()));
                if (room <= 0) continue;
                int sent;
                if (pump != null) {
                    sent = pump.sendTo(target, fluid, room, tx, () -> connected(e, state, entity, receiver));
                } else {
                    try (var work = Transaction.open(tx)) {
                        sent = target.insert(fluid, room, work);
                        // 受け手が受け入れ中に自分を取り替えたら、消えたタンクには残さない。
                        if (sent <= 0 || sent > room || !connected(e, state, entity, receiver)) continue;
                        work.commit();
                    }
                }
                if (sent > 0) {
                    account(path, sent);
                    sample(path, source, e.pos, sample, sent);
                    remaining -= sent;
                }
            }
            return limit - remaining;
        } finally {
            routing = false;
            if (!valid) detach();
        }
    }

    // 経路が残っていても、見積もりやポンプの取水が隣接更新を起こし、タンクだけが替わることがある。
    private boolean connected(Endpoint e, BlockState state, @Nullable BlockEntity entity, BlockPos receiver) {
        if (!valid) return false;
        if (entity == null) {
            var current = LoadedChunks.state(level, e.pos);
            // 大釜は取引中に水位や中身に応じてブロック自体が替わり、取り消しで元に戻る。
            return current == state || current != null && CauldronFluidContent.getForBlock(state.getBlock()) != null
                    && CauldronFluidContent.getForBlock(current.getBlock()) != null;
        }
        return !entity.isRemoved() && entity.getBlockState() == state && ownerOf(e.pos, entity).equals(receiver);
    }

    static BlockPos ownerOf(Level level, BlockPos pos) {
        return ownerOf(pos, LoadedChunks.blockEntity(level, pos));
    }

    private static BlockPos ownerOf(BlockPos pos, @Nullable BlockEntity entity) {
        return entity instanceof PortBlockEntity port && port.controllerPos() != null ? port.controllerPos() : pos;
    }

    private void beginCycle(long cycle) {
        if (capacityCycle != cycle) {
            resetCapacity();
            capacityCycle = cycle;
        }
    }

    void resetCapacity() {
        used.clear();
        openComponents = null;
    }

    // ------------------------------------------------------------------ 容量

    private long remaining(Object key, long capacity) {
        return capacity == Long.MAX_VALUE ? capacity : Math.max(0, capacity - used.getOrDefault(key, 0L));
    }

    private boolean canReach(Node from, Node to) {
        return remaining(to, to.capacity) > 0
                && (openComponents == null || openComponents.get(from) == openComponents.get(to));
    }

    private long available(Path path, Map<Object, Long> reserved) {
        long a = Long.MAX_VALUE;
        for (Node n : path.nodes) {
            a = Math.min(a, remaining(n, n.capacity) - reserved.getOrDefault(n, 0L));
            if (a == 0) break;
        }
        for (Segment s : path.segments) {
            if (a == 0) break;
            a = Math.min(a, remaining(s, s.capacity) - reserved.getOrDefault(s, 0L));
        }
        if (a == 0 && reserved.isEmpty() && openComponents == null) openComponents = findOpenComponents();
        return a;
    }

    /** 周期内に分断されたグループは再接続しない。同じグループの経路の残量は引き続き個別に確かめる。 */
    private Map<Node, Node> findOpenComponents() {
        Map<Node, Node> found = new IdentityHashMap<>();
        var queue = new ArrayDeque<Node>();
        for (Node root : nodes.values()) {
            if (remaining(root, root.capacity) == 0 || found.containsKey(root)) continue;
            found.put(root, root);
            queue.add(root);
            while (!queue.isEmpty()) {
                Node node = queue.remove();
                for (Segment edge : node.edges) {
                    Node next = edge.other(node);
                    if (remaining(edge, edge.capacity) > 0 && remaining(next, next.capacity) > 0
                            && found.putIfAbsent(next, root) == null) {
                        queue.add(next);
                    }
                }
            }
        }
        return found;
    }

    private void account(Path path, long amount) {
        reserve(used, path, amount);
    }

    private static void reserve(Map<Object, Long> map, Path path, long amount) {
        for (Node n : path.nodes) {
            map.merge(n, amount, FluidPipeNetwork::saturatedAdd);
        }
        for (Segment s : path.segments) {
            map.merge(s, amount, FluidPipeNetwork::saturatedAdd);
        }
    }

    /** 最短（パイプの本数）の木。区間をまとめたグラフの上で、根ごとに1回だけ作る。 */
    private Tree tree(Node root) {
        return trees.computeIfAbsent(root, r -> {
            Map<Node, Integer> distance = new IdentityHashMap<>();
            Map<Node, Segment> parent = new IdentityHashMap<>();
            PriorityQueue<Step> wave = new PriorityQueue<>(Comparator.comparingInt(Step::distance)
                    .thenComparingLong(step -> step.node.pos.asLong()));
            distance.put(root, 0);
            wave.add(new Step(root, 0));
            while (!wave.isEmpty()) {
                Step step = wave.remove();
                if (step.distance != distance.get(step.node)) {
                    continue;
                }
                for (Segment edge : step.node.edges) {
                    Node next = edge.other(step.node);
                    int d = step.distance + edge.length();
                    if (d < distance.getOrDefault(next, Integer.MAX_VALUE)) {
                        distance.put(next, d);
                        parent.put(next, edge);
                        wave.add(new Step(next, d));
                    }
                }
            }
            return new Tree(parent);
        });
    }

    private Path path(Node from, Node to) {
        return paths.computeIfAbsent(new RouteKey(from, to), key -> {
            Map<Node, Segment> parent = tree(to).parent;
            List<Node> ns = new ArrayList<>();
            List<Segment> es = new ArrayList<>();
            Node at = from;
            ns.add(at);
            while (at != to) {
                Segment edge = parent.get(at);
                if (edge == null) {
                    throw new IllegalStateException("Disconnected pipe graph");
                }
                es.add(edge);
                at = edge.other(at);
                ns.add(at);
            }
            return new Path(List.copyOf(ns), List.copyOf(es));
        });
    }

    // ------------------------------------------------------------------ 見た目

    private void sample(Path path, BlockPos from, BlockPos to, FluidStack fluid, long amount) {
        moved = true;
        samples.computeIfAbsent(new SampleKey(path, from, to), k -> new Sample()).add(fluid, amount);
    }

    /** 測量メガネをかけた人が近くにいるか（詰まりを見せるのは、そのときだけ）。 */
    private boolean observed() {
        if (level.players().isEmpty()) return false;
        AABB around = bounds.inflate(24);
        for (var player : level.players()) {
            if (around.contains(player.position()) && SurveyGlassesItem.wearing(player)) {
                return true;
            }
        }
        return false;
    }

    /** 流れた経路だけを広げて、パイプに見せる流れを決める。変わらないパイプには何も送らない。 */
    private void publish() {
        boolean blocked = offered && !moved && observed();
        // 前回の点灯分を消す必要があるときと、観測中の詰まりだけは流量ゼロでも処理する。
        if (samples.isEmpty() && lit.isEmpty() && !blocked) {
            offered = false;
            moved = false;
            return;
        }
        Map<Node, Flow> nodeFlow = new IdentityHashMap<>();
        Map<Segment, SegmentFlow> segmentFlow = new IdentityHashMap<>();
        for (var e : samples.entrySet()) {
            SampleKey key = e.getKey();
            Sample s = e.getValue();
            Path path = key.path;
            for (int i = 0; i < path.nodes.size(); i++) {
                Node node = path.nodes.get(i);
                Flow f = nodeFlow.computeIfAbsent(node, k -> new Flow());
                f.sample.add(s);
                BlockPos previous = i == 0 ? key.from : neighbor(path.segments.get(i - 1), node);
                BlockPos next = i == path.segments.size() ? key.to : neighbor(path.segments.get(i), node);
                if (previous != null) f.in |= bit(direction(node.pos, previous));
                f.out |= bit(direction(node.pos, next));
                if (i < path.segments.size()) {
                    Segment edge = path.segments.get(i);
                    SegmentFlow sf = segmentFlow.computeIfAbsent(edge, k -> new SegmentFlow());
                    sf.sample.add(s);
                    if (node == edge.a) {
                        sf.forward = true;
                    } else {
                        sf.backward = true;
                    }
                }
            }
        }
        Set<BlockPos> current = new HashSet<>();
        nodeFlow.forEach((node, f) -> show(node.pos, 1, f.in, f.out, f.sample, current));
        segmentFlow.forEach((edge, sf) -> {
            for (int i = 1; i < edge.pipes.size() - 1; i++) {
                BlockPos pos = edge.pipes.get(i);
                int toA = bit(direction(pos, edge.pipes.get(i - 1))), toB = bit(direction(pos, edge.pipes.get(i + 1)));
                int in = (sf.forward ? toA : 0) | (sf.backward ? toB : 0);
                int out = (sf.forward ? toB : 0) | (sf.backward ? toA : 0);
                show(pos, 1, in, out, sf.sample, current);
            }
        });
        if (blocked) {
            Sample none = new Sample();
            for (BlockPos pos : pipes.keySet()) {
                if (!current.contains(pos)) {
                    show(pos, 2, 0, 0, none, current);
                }
            }
        }
        for (BlockPos old : lit) {
            if (!current.contains(old)) {
                FluidPipeBlockEntity be = pipes.get(old);
                if (be != null && !be.isRemoved() && LoadedChunks.at(level, old)) {
                    be.show(0, 0, 0, 0, FluidStack.EMPTY, false);
                }
            }
        }
        lit.clear();
        lit.addAll(current);
        samples.clear();
        offered = false;
        moved = false;
    }

    private void show(BlockPos pos, int state, int in, int out, Sample s, Set<BlockPos> current) {
        FluidPipeBlockEntity be = pipes.get(pos);
        if (be == null || be.isRemoved() || !LoadedChunks.at(level, pos)) {
            return;
        }
        long perTick = s.amount / DISPLAY;
        be.show(state, in, out, s.amount > 0 ? Math.max(1, perTick) : 0, s.fluid, s.mixed);
        current.add(pos);
    }

    private static BlockPos neighbor(Segment edge, Node node) {
        return node == edge.a ? edge.pipes.get(1) : edge.pipes.get(edge.pipes.size() - 2);
    }

    private static int bit(@Nullable Direction d) {
        return d == null ? 0 : 1 << d.get3DDataValue();
    }

    @Nullable
    static Direction direction(BlockPos from, BlockPos to) {
        return Direction.getApproximateNearest(to.getX() - from.getX(), to.getY() - from.getY(), to.getZ() - from.getZ());
    }

    private static long saturatedAdd(long a, long b) {
        return Long.MAX_VALUE - a < b ? Long.MAX_VALUE : a + b;
    }

    // ------------------------------------------------------------------ テスト用

    /** このネットワークのパイプの数。 */
    int pipeCount() {
        return pipes.size();
    }

    /** 区間の数（長い1本は1つにまとまる）。 */
    int segmentCount() {
        return segments.size();
    }

    /** 分かれ目の数。 */
    int junctionCount() {
        return nodes.size();
    }

    /** 覚えている経路の数。 */
    int cachedPathCount() {
        return paths.size();
    }

    /** テスト用: pipe のネットワークの {パイプの数, 区間の数, 分かれ目の数}（まだ作られていなければ null）。 */
    @Nullable
    public static int[] statsForTest(FluidPipeBlockEntity pipe) {
        FluidPipeNetwork n = pipe.network;
        return n == null || !n.valid ? null : new int[]{n.pipeCount(), n.segmentCount(), n.junctionCount()};
    }

    /** pipe が属するネットワーク（まだ作られていなければ null）。 */
    @Nullable
    static FluidPipeNetwork of(FluidPipeBlockEntity pipe) {
        return pipe.network;
    }
}
