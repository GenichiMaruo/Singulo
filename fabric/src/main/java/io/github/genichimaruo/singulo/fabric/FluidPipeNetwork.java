package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.lookup.v1.block.BlockApiCache;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Stateless fluid forwarding on the original five-tick cycle. Straight runs are compressed into edges.
 * The path budget participates in the same Fabric transaction as the receiving tank.
 */
final class FluidPipeNetwork {
    static final int INTERVAL = 5;
    static final long DROPLETS_PER_MB = FluidConstants.BUCKET / 1_000;

    private record Budget(long capacity) {}
    private static final class Node {
        final BlockPos pos;
        final Budget budget;
        final List<Segment> edges = new ArrayList<>();

        Node(BlockPos pos, long capacity) { this.pos = pos; this.budget = new Budget(capacity); }
    }

    /** The edge budget covers only the interior. A junction shared by paths has its own budget. */
    private record Segment(Node a, Node b, int length, Budget budget) {
        Node other(Node node) { return node == a ? b : a; }
    }
    private record Link(BlockPos a, BlockPos b) {
        static Link of(BlockPos a, BlockPos b) {
            return a.asLong() < b.asLong() ? new Link(a, b) : new Link(b, a);
        }
    }
    private record Face(BlockPos pos, Direction side) {}
    private record Endpoint(Face face, Node node, BlockApiCache<Storage<FluidVariant>, Direction> lookup) {}
    private record Step(Node node, int distance) {}
    private record Route(Node start, Node end) {}
    private record Path(List<Budget> budgets) {}

    private final ServerLevel level;
    private final List<FluidPipe> pipes;
    private final Map<BlockPos, Node> nodes;
    private final List<Endpoint> endpoints;
    private final Set<Face> faces;
    private final Map<Node, Map<Node, Segment>> trees = new IdentityHashMap<>();
    private final Map<Route, Path> paths = new HashMap<>();
    private final CycleBudget usage = new CycleBudget();
    private long cycle = Long.MIN_VALUE;
    private boolean valid = true;
    private boolean routing;

    private static final class CycleBudget extends SnapshotParticipant<Map<Budget, Long>> {
        Map<Budget, Long> used = new IdentityHashMap<>();
        @Override protected Map<Budget, Long> createSnapshot() { return new IdentityHashMap<>(used); }
        @Override protected void readSnapshot(Map<Budget, Long> snapshot) { used = snapshot; }
    }

    private FluidPipeNetwork(ServerLevel level, List<FluidPipe> pipes, Map<BlockPos, Node> nodes, List<Endpoint> endpoints) {
        this.level = level;
        this.pipes = pipes;
        this.nodes = nodes;
        this.endpoints = endpoints;
        faces = new HashSet<>();
        endpoints.forEach(endpoint -> faces.add(endpoint.face));
    }

    boolean hasNode(BlockPos pos) { return nodes.containsKey(pos); }
    boolean hasEndpoint(BlockPos pos, Direction side) { return faces.contains(new Face(pos, side)); }

    static boolean mayBeEndpoint(ServerLevel level, BlockPos pos, Direction side) {
        return level.getBlockEntity(pos) != null || FluidStorage.SIDED.find(level, pos, side) != null;
    }

    void invalidate() {
        if (!valid) return;
        valid = false;
        for (FluidPipe pipe : pipes) if (pipe.network == this) pipe.network = null;
    }

    private static long capacity(FluidPipeBlock pipe) {
        long factor = INTERVAL * DROPLETS_PER_MB;
        long rate = pipe.rateMb();
        return rate >= Long.MAX_VALUE / factor ? Long.MAX_VALUE : rate * factor;
    }

    static void build(ServerLevel level, FluidPipe start) {
        Map<BlockPos, FluidPipe> pipes = new HashMap<>();
        Map<BlockPos, Long> capacities = new HashMap<>();
        Map<BlockPos, List<BlockPos>> adjacent = new HashMap<>();
        Map<BlockPos, List<Face>> devices = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        queue.add(start.getBlockPos());
        seen.add(start.getBlockPos());
        while (!queue.isEmpty()) {
            BlockPos pos = queue.remove();
            if (!level.isLoaded(pos) || !(level.getBlockState(pos).getBlock() instanceof FluidPipeBlock block)
                    || !(level.getBlockEntity(pos) instanceof FluidPipe pipe) || pipe.isRemoved()) continue;
            pipes.put(pos, pipe);
            capacities.put(pos, capacity(block));
            List<BlockPos> neighbors = new ArrayList<>(2);
            adjacent.put(pos, neighbors);
            for (Direction dir : Direction.values()) {
                BlockPos next = pos.relative(dir);
                if (!level.isLoaded(next)) continue;
                if (level.getBlockEntity(next) instanceof FluidPipe other && !other.isRemoved()
                        && level.getBlockState(next).getBlock() instanceof FluidPipeBlock) {
                    neighbors.add(next);
                    if (seen.add(next)) queue.add(next);
                } else if (mayBeEndpoint(level, next, dir.getOpposite())) {
                    devices.computeIfAbsent(pos, ignored -> new ArrayList<>()).add(new Face(next, dir.getOpposite()));
                }
            }
        }
        Map<BlockPos, Node> nodes = new HashMap<>();
        for (var entry : pipes.entrySet()) {
            BlockPos pos = entry.getKey();
            if (adjacent.get(pos).size() != 2 || devices.containsKey(pos) || entry.getValue().inletNode) {
                nodes.put(pos, new Node(pos, capacities.get(pos)));
            }
        }
        Set<Link> visited = new HashSet<>();
        for (Node root : nodes.values()) {
            for (BlockPos neighbor : adjacent.get(root.pos)) {
                if (!visited.add(Link.of(root.pos, neighbor))) continue;
                BlockPos previous = root.pos, at = neighbor;
                int length = 1;
                long bottleneck = Long.MAX_VALUE;
                while (!nodes.containsKey(at)) {
                    bottleneck = Math.min(bottleneck, capacities.get(at));
                    List<BlockPos> neighbors = adjacent.get(at);
                    BlockPos next = neighbors.get(0).equals(previous) ? neighbors.get(1) : neighbors.get(0);
                    visited.add(Link.of(at, next));
                    previous = at;
                    at = next;
                    length++;
                }
                Node other = nodes.get(at);
                Segment edge = new Segment(root, other, length, new Budget(bottleneck));
                root.edges.add(edge);
                if (root != other) other.edges.add(edge);
            }
        }
        List<Endpoint> endpoints = new ArrayList<>();
        devices.forEach((pos, entries) -> entries.forEach(face -> endpoints.add(new Endpoint(face, nodes.get(pos),
                BlockApiCache.create(FluidStorage.SIDED, level, face.pos)))));
        endpoints.sort(Comparator.comparingLong((Endpoint e) -> e.face.pos.asLong())
                .thenComparingInt(e -> e.face.side.ordinal()));
        pipes.values().forEach(FluidPipe::invalidateNetwork);
        var network = new FluidPipeNetwork(level, List.copyOf(pipes.values()), nodes, List.copyOf(endpoints));
        for (FluidPipe pipe : pipes.values()) pipe.network = network;
    }

    long insert(BlockPos inlet, @Nullable Direction side, @Nullable BlockPos exclude,
                FluidVariant fluid, long amount, TransactionContext tx) {
        Node origin = nodes.get(inlet);
        if (!valid || routing || origin == null || endpoints.isEmpty()) return 0;
        long now = level.getGameTime() / INTERVAL;
        if (cycle != now) {
            usage.used.clear();
            cycle = now;
        }
        long limit = Math.min(amount, remaining(origin.budget));
        if (limit == 0) return 0;
        BlockPos source = side == null ? null : inlet.relative(side);
        long accepted = 0;
        int next = Math.floorMod(cycle, endpoints.size());
        routing = true;
        try {
            for (int count = 0; count < endpoints.size() && valid && accepted < limit; count++) {
                Endpoint target = endpoints.get(next);
                if (++next == endpoints.size()) next = 0;
                if (target.face.pos.equals(source) || target.face.pos.equals(exclude) || !level.isLoaded(target.face.pos)
                        || remaining(target.node.budget) == 0) continue;
                Storage<FluidVariant> receiver = target.lookup.find(target.face.side);
                if (receiver == null || !receiver.supportsInsertion() || !valid
                        || level.getBlockEntity(target.face.pos) instanceof FluidPipe) continue;
                Path path = path(origin, target.node);
                long offer = limit - accepted;
                for (Budget budget : path.budgets) {
                    offer = Math.min(offer, remaining(budget));
                    if (offer == 0) break;
                }
                if (offer == 0) continue;
                try (var attempt = tx.openNested()) {
                    long moved = receiver.insert(fluid, offer, attempt);
                    if (moved < 0 || moved > offer) throw new IllegalStateException("Invalid fluid insertion amount");
                    if (moved == 0 || !valid) continue;
                    usage.updateSnapshots(attempt);
                    for (Budget budget : path.budgets) {
                        if (budget.capacity != Long.MAX_VALUE) usage.used.merge(budget, moved, Long::sum);
                    }
                    accepted += moved;
                    attempt.commit();
                }
            }
            return accepted;
        } finally {
            routing = false;
        }
    }

    private long remaining(Budget budget) {
        return budget.capacity == Long.MAX_VALUE ? Long.MAX_VALUE : budget.capacity - usage.used.getOrDefault(budget, 0L);
    }

    private Map<Node, Segment> tree(Node end) {
        return trees.computeIfAbsent(end, root -> {
            Map<Node, Integer> distance = new IdentityHashMap<>();
            Map<Node, Segment> parent = new IdentityHashMap<>();
            var wave = new PriorityQueue<>(Comparator.comparingInt(Step::distance).thenComparingLong(s -> s.node.pos.asLong()));
            wave.add(new Step(root, 0));
            distance.put(root, 0);
            while (!wave.isEmpty()) {
                Step step = wave.remove();
                if (step.distance != distance.get(step.node)) continue;
                for (Segment edge : step.node.edges) {
                    Node next = edge.other(step.node);
                    int candidate = step.distance + edge.length;
                    if (candidate < distance.getOrDefault(next, Integer.MAX_VALUE)) {
                        distance.put(next, candidate);
                        parent.put(next, edge);
                        wave.add(new Step(next, candidate));
                    }
                }
            }
            return parent;
        });
    }

    private Path path(Node start, Node end) {
        return paths.computeIfAbsent(new Route(start, end), key -> {
            Map<Node, Segment> parent = tree(end);
            List<Budget> budgets = new ArrayList<>();
            Node at = start;
            budgets.add(at.budget);
            while (at != end) {
                Segment edge = parent.get(at);
                if (edge == null) throw new IllegalStateException("Disconnected fluid-pipe graph");
                budgets.add(edge.budget);
                at = edge.other(at);
                budgets.add(at.budget);
            }
            return new Path(List.copyOf(budgets));
        });
    }

    int nodeCount() { return nodes.size(); }
}
