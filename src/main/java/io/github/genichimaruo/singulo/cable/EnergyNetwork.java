package io.github.genichimaruo.singulo.cable;

import io.github.genichimaruo.singulo.energy.LongEnergyHandler;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import io.github.genichimaruo.singulo.pipe.FluidPumpBlockEntity;
import io.github.genichimaruo.singulo.data.PackBalance;
import io.github.genichimaruo.singulo.generated.ServerConfig;

import io.github.genichimaruo.singulo.data.ConfigMigration;

import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2LongOpenHashMap;
import java.util.*;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.ICapabilityInvalidationListener;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * A network owns the topology, transfer budgets and display samples. Degree-two cable runs are
 * collapsed into segments: recurring transfer work scales with junctions/endpoints, not wire length.
 * Topology/path searches happen only after invalidation or the first request for an endpoint pair.
 */
public final class EnergyNetwork {
    private static final java.util.concurrent.atomic.AtomicLong GENERATIONS = new java.util.concurrent.atomic.AtomicLong();
    private final long generation = GENERATIONS.incrementAndGet();
    private static final Set<EnergyNetwork> ACTIVE = Collections.newSetFromMap(new IdentityHashMap<>());
    /**
     * Lit cables handed over by a network that was replaced only because a neighbouring non-cable block changed
     * (a pipe or machine placed beside a cable). The rebuilt network adopts them, so the light does not blink off
     * for a whole sample window; anything not adopted before the deadline (game time) is cleared.
     */
    private record Handover(EnergyNetwork owner, long until, boolean lit) {}
    private static final Map<Level, Map<BlockPos, Handover>> HANDOVER = new java.util.WeakHashMap<>();

    static final class Flow {
        long generation;
        long amount;
        int dist = Integer.MAX_VALUE;
        int in;
        int out;
    }

    /** A shared capacity constraint, either a junction cable or the interior of a cable run. */
    private static final class Budget {
        final long capacity;
        Budget(long capacity) { this.capacity = capacity; }
    }
    private static final class Node {
        final BlockPos pos;
        final Budget budget;
        final double loss;
        final List<Segment> edges = new ArrayList<>();
        Node(BlockPos pos, CableBlock cable) {
            this.pos = pos;
            this.budget = new Budget(cable.capacity());
            this.loss = cable.lossPerBlock();
        }
    }
    private static final class Segment {
        final Node a, b;
        /** Includes both end nodes, in a-to-b order. Used only when publishing the visual samples. */
        final List<BlockPos> cables;
        final Budget budget;
        final double loss;
        Segment(Node a, Node b, List<BlockPos> cables, Map<BlockPos, CableBlock> blocks) {
            this.a = a; this.b = b; this.cables = List.copyOf(cables);
            long capacity = Long.MAX_VALUE;
            double loss = 0;
            for (int i = 1; i < cables.size() - 1; i++) {
                var cable = blocks.get(cables.get(i));
                capacity = Math.min(capacity, cable.capacity());
                loss += cable.lossPerBlock();
            }
            this.budget = new Budget(capacity);
            this.loss = loss;
        }
        Node other(Node n) { return n == a ? b : a; }
        int length() { return cables.size() - 1; }
    }
    private record Link(BlockPos a, BlockPos b) {
        static Link of(BlockPos a, BlockPos b) {
            return a.asLong() < b.asLong() ? new Link(a,b) : new Link(b,a);
        }
    }
    /** 端点ごとに一つ。照会中の交換通知も記録し、次の要求で新しい相手を引き直す。 */
    private static final class DeviceCache implements ICapabilityInvalidationListener {
        private int revision;
        private boolean resolved;
        @Nullable private EnergyHandler value;

        @Override
        public boolean onInvalidate() {
            revision++;
            resolved = false;
            value = null;
            return true;
        }

        @Nullable
        EnergyHandler get(Level level, BlockPos pos, Direction side) {
            if (resolved) return LoadedChunks.at(level, pos) ? value : null;
            var block = LoadedChunks.target(level, pos);
            if (block == null) return null;
            int before = revision;
            var found = block.capability(Capabilities.Energy.BLOCK, side);
            if (before != revision || !block.connected()) return null;
            value = found;
            resolved = true;
            return value;
        }
    }

    private record Endpoint(BlockPos pos, Direction side, Node node, @Nullable DeviceCache cache) {
        static Endpoint device(Level level, BlockPos pos, Direction side, Node node) {
            if (!(level instanceof ServerLevel server)) return new Endpoint(pos, side, node, null);
            var cache = new DeviceCache();
            server.registerCapabilityListener(pos, cache);
            return new Endpoint(pos, side, node, cache);
        }
    }
    private record Path(List<Node> nodes, List<Segment> segments, int length, double efficiency) {}
    private record Candidate(Endpoint endpoint, int distance) {}
    private record Tree(Map<Node,Segment> parent, Map<Node,Integer> distance) {}
    private record Step(Node node, int distance) {}
    private record RouteKey(Node from, Node to) {}
    private record SampleKey(Path path, @Nullable BlockPos source, Endpoint target) {}
    private static final class Sample { double amount; }
    private static final class SegmentSample {
        double amount;
        boolean forward, backward;
        int fromA = Integer.MAX_VALUE, fromB = Integer.MAX_VALUE;
    }

    /** tick ごとの集計表。見積もりも同じ表に記録し、確定しなければ控えに戻す。ノード・区間・接続先以外は記録しない。 */
    private static final class State {
        final Reference2LongOpenHashMap<Budget> used = new Reference2LongOpenHashMap<>(4);
        final Object2LongOpenHashMap<BlockPos> sourceLimits = new Object2LongOpenHashMap<>(2);
        final Object2LongOpenHashMap<BlockPos> paid = new Object2LongOpenHashMap<>(2);
        final Object2LongOpenHashMap<BlockPos> receiverLimits = new Object2LongOpenHashMap<>(2);
        final Object2LongOpenHashMap<BlockPos> received = new Object2LongOpenHashMap<>(2);

        State() {}
        State(State other) {
            used.putAll(other.used);
            sourceLimits.putAll(other.sourceLimits);
            paid.putAll(other.paid);
            receiverLimits.putAll(other.receiverLimits);
            received.putAll(other.received);
        }

        void clear() {
            used.clear();
            sourceLimits.clear();
            paid.clear();
            receiverLimits.clear();
            received.clear();
        }
    }

    private final Level level;
    private final Map<BlockPos, CableBlockEntity> cables;
    private final Map<BlockPos, CableBlock> cableTypes;
    private final Set<BlockPos> devicePositions = new HashSet<>();
    private final Map<BlockPos, Node> nodes;
    private final List<Endpoint> endpoints;
    private final Map<RouteKey, Path> paths = new HashMap<>();
    private final Map<Node, Tree> trees = new IdentityHashMap<>();
    private final Map<Endpoint, List<Candidate>> preferences = new HashMap<>();
    private final Map<Node, List<Endpoint>> targetOrder = new IdentityHashMap<>();
    private final Map<SampleKey, Sample> samples = new HashMap<>();
    private final Set<BlockPos> lit = new HashSet<>();
    private final long configRevision = ConfigMigration.revision();
    private boolean valid = true;
    private boolean routing;
    private long tick = -1, windowStart = -1, nextVisual;
    private State state = new State();
    /** Counts are exposed to GameTests to verify that a long run stays a single constraint. */
    private final Set<Segment> segments = Collections.newSetFromMap(new IdentityHashMap<>());

    private EnergyNetwork(Level level, Map<BlockPos, CableBlockEntity> cables, Map<BlockPos, Node> nodes,
                          List<Endpoint> endpoints, Map<BlockPos,CableBlock> cableTypes) {
        this.level = level; this.cables = cables; this.nodes = nodes;
        this.endpoints = endpoints; this.cableTypes = cableTypes;
        nodes.values().forEach(n -> segments.addAll(n.edges));
        endpoints.forEach(e -> devicePositions.add(e.pos));
        Map<BlockPos, Handover> handed = HANDOVER.get(level);
        if (handed != null && !handed.isEmpty()) {
            for (BlockPos pos : cables.keySet()) {
                Handover pending = handed.remove(pos);
                if (pending != null && pending.lit()) lit.add(pos);
            }
            if (!lit.isEmpty()) {
                // Keep showing the old light until this network has sampled a full window of its own
                nextVisual = level.getGameTime() + CableBlockEntity.WINDOW;
                ACTIVE.add(this);
            }
        }
    }

    static void build(Level level, BlockPos start) {
        if (!LoadedChunks.at(level, start)) return;
        Map<BlockPos, CableBlockEntity> cables = new HashMap<>();
        Map<BlockPos, CableBlock> blocks = new HashMap<>();
        Map<BlockPos, List<BlockPos>> adjacent = new HashMap<>();
        Map<BlockPos, List<Map.Entry<BlockPos,Direction>>> devices = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        seen.add(start); queue.add(start);
        while (!queue.isEmpty()) {
            BlockPos pos = queue.remove();
            if (!(level.getBlockEntity(pos) instanceof CableBlockEntity be)
                    || !(level.getBlockState(pos).getBlock() instanceof CableBlock cable)) continue;
            // 受け渡し中に接続が変わっても、支払額が決まるまでは同じ導線を別の網へ渡さない。
            if (be.network != null && be.network.routing) return;
            cables.put(pos,be); blocks.put(pos,cable);
            List<BlockPos> neighbors = new ArrayList<>();
            adjacent.put(pos,neighbors);
            for (Direction dir : Direction.values()) {
                BlockPos next = pos.relative(dir);
                var chunk = LoadedChunks.get(level, next);
                if (chunk == null) continue;
                var neighbor = chunk.getBlockEntity(next);
                if (neighbor instanceof CableBlockEntity) {
                    neighbors.add(next);
                    if (seen.add(next)) queue.add(next);
                } else if (neighbor != null || level.getCapability(Capabilities.Energy.BLOCK,
                        next, chunk.getBlockState(next), null, dir.getOpposite()) != null) {
                    // Keep potential endpoints: a port can acquire its capability after forming.
                    devices.computeIfAbsent(pos,p -> new ArrayList<>()).add(Map.entry(next,dir.getOpposite()));
                }
            }
        }
        long now = level.getGameTime();
        boolean resume = false;
        for (var cable : cables.values()) {
            if (cable.network != null) cable.network.invalidate();
            resume |= cable.usedIn(now) > 0;
        }
        Map<BlockPos,Node> nodes = new HashMap<>();
        for (BlockPos pos : cables.keySet()) {
            if (pos.equals(start) || adjacent.get(pos).size() != 2 || devices.containsKey(pos)
                    || resume && cables.get(pos).usageBoundary(now, cables, adjacent.get(pos))) {
                nodes.put(pos,new Node(pos,blocks.get(pos)));
            }
        }
        Set<Link> links = new HashSet<>();
        for (Node node : nodes.values()) {
            for (BlockPos neighbor : adjacent.get(node.pos)) {
                if (!links.add(Link.of(node.pos,neighbor))) continue;
                List<BlockPos> run = new ArrayList<>();
                run.add(node.pos);
                BlockPos previous = node.pos, at = neighbor;
                while (!nodes.containsKey(at)) {
                    run.add(at);
                    List<BlockPos> next = adjacent.get(at);
                    BlockPos following = next.get(0).equals(previous) ? next.get(1) : next.get(0);
                    links.add(Link.of(at,following));
                    previous = at; at = following;
                }
                run.add(at);
                Segment segment = new Segment(node,nodes.get(at),run,blocks);
                node.edges.add(segment); segment.b.edges.add(segment);
            }
        }
        List<Endpoint> endpoints = new ArrayList<>();
        devices.forEach((pos, ds) -> ds.forEach(d -> endpoints.add(Endpoint.device(level,d.getKey(),d.getValue(),nodes.get(pos)))));
        endpoints.sort(Comparator.comparingLong((Endpoint e) -> e.pos.asLong()).thenComparingInt(e -> e.side.ordinal()));
        EnergyNetwork network = new EnergyNetwork(level,cables,nodes,List.copyOf(endpoints),blocks);
        if (resume) {
            network.tick = now;
            for (var node : nodes.values()) {
                long used = cables.get(node.pos).usedIn(now);
                if (used > 0) network.state.used.put(node.budget, used);
            }
            for (var segment : network.segments) {
                long used = MeteredConduitBlockEntity.runUsage(now, cables, segment.cables);
                if (used > 0) network.state.used.put(segment.budget, used);
            }
        }
        cables.values().forEach(be -> be.network = network);
    }

    boolean isValid() { return valid && configRevision == ConfigMigration.revision(); }
    boolean routing() { return routing; }

    private void detach() {
        if (routing) return;
        if (tick == level.getGameTime() && !state.used.isEmpty()) {
            for (var node : nodes.values()) cables.get(node.pos).rememberUsage(tick, state.used.getLong(node.budget));
            for (var segment : segments) {
                MeteredConduitBlockEntity.rememberRun(tick, cables, segment.cables, state.used.getLong(segment.budget));
            }
        }
        for (CableBlockEntity cable : cables.values()) if (cable.network == this) cable.network = null;
    }

    void invalidate() {
        if (!valid) return;
        valid = false;
        // Cut the light immediately, rather than leaving the last ten-tick sample visible.
        clearVisuals();
        detach();
    }
    /** Replaced because a neighbouring non-cable block changed: no cable was cut, so hand the light to the next network. */
    void invalidateKeepingLight() {
        if (!valid) return;
        valid = false;
        if (!lit.isEmpty()) {
            Map<BlockPos, Handover> handed = HANDOVER.computeIfAbsent(level, l -> new HashMap<>());
            long until = level.getGameTime() + 2L * CableBlockEntity.WINDOW;
            // Track unlit branches too: cutting one still invalidates the old component immediately.
            for (BlockPos pos : cables.keySet()) handed.put(pos, new Handover(this, until, lit.contains(pos)));
        }
        lit.clear(); samples.clear();
        detach();
    }
    /** The topology owner is retained only until these cables are adopted or the short handover expires. */
    static EnergyNetwork handoverOwner(Level level, BlockPos pos) {
        Map<BlockPos, Handover> handed = HANDOVER.get(level);
        Handover pending = handed == null ? null : handed.get(pos);
        return pending == null ? null : pending.owner();
    }
    void cancelHandover() {
        Map<BlockPos, Handover> handed = HANDOVER.get(level);
        if (handed == null) return;
        handed.entrySet().removeIf(entry -> {
            // Never erase a cable already adopted by another network or by a newer handover.
            if (entry.getValue().owner() != this) return false;
            if (entry.getValue().lit() && LoadedChunks.at(level, entry.getKey())
                    && level.getBlockEntity(entry.getKey()) instanceof CableBlockEntity be) be.showFlow(null);
            return true;
        });
        if (handed.isEmpty()) HANDOVER.remove(level);
    }
    /** pos is not yet an endpoint of this network (a block beside a cable that may become one). */
    boolean isNewDevice(BlockPos pos) {
        return !devicePositions.contains(pos);
    }
    boolean topologyChanged(BlockPos pos) {
        if (!LoadedChunks.at(level, pos)) return true;
        if (cables.containsKey(pos)) {
            return level.getBlockEntity(pos) != cables.get(pos) || level.getBlockState(pos).getBlock() != cableTypes.get(pos);
        }
        var neighbor = level.getBlockEntity(pos);
        if (neighbor instanceof CableBlockEntity) return true;
        boolean endpoint = neighbor != null;
        if (!endpoint) for (Direction d : Direction.values()) {
            if (level.getCapability(Capabilities.Energy.BLOCK,pos,d) != null) { endpoint = true; break; }
        }
        return endpoint != devicePositions.contains(pos);
    }
    long capacity(BlockPos pos) {
        return level.getBlockState(pos).getBlock() instanceof CableBlock cable ? cable.capacity() : 0;
    }
    /** A capability may be called directly on a run interior, without a physical adjacent device. */
    void ensureEntry(BlockPos pos) {
        if (routing || nodes.containsKey(pos) || !valid || !cableTypes.containsKey(pos)) return;
        roll();
        Segment old = null;
        int at = -1;
        for (Segment edge : segments) {
            int i = edge.cables.indexOf(pos);
            if (i > 0 && i < edge.cables.size()-1) { old = edge; at = i; break; }
        }
        if (old == null) return;
        // Flush samples expressed in the old graph; energy remains entirely in the source/receiver.
        if (!samples.isEmpty()) publish();
        Node entry = new Node(pos,cableTypes.get(pos));
        Segment first = new Segment(old.a,entry,old.cables.subList(0,at+1),cableTypes);
        Segment second = new Segment(entry,old.b,old.cables.subList(at,old.cables.size()),cableTypes);
        old.a.edges.remove(old); old.b.edges.remove(old);
        old.a.edges.add(first); entry.edges.add(first); entry.edges.add(second); old.b.edges.add(second);
        nodes.put(pos,entry); segments.remove(old); segments.add(first); segments.add(second);
        long used = state.used.removeLong(old.budget);
        if (used > 0) {
            state.used.put(first.budget,used); state.used.put(entry.budget,used); state.used.put(second.budget,used);
        }
        paths.clear(); trees.clear(); preferences.clear(); targetOrder.clear();
    }
    int segmentCount() { return segments.size(); }
    int junctionCount() { return nodes.size(); }
    int cachedPathCount() { return paths.size(); }
    int accountedConstraints() { return state.used.size(); }

    private void roll() {
        long now = level.getGameTime();
        if (now != tick) { state.clear(); tick = now; }
    }
    private EnergyHandler capability(Endpoint e) {
        return e.cache != null ? e.cache.get(level, e.pos, e.side)
                : LoadedChunks.capability(level, e.pos, Capabilities.Energy.BLOCK, e.side);
    }
    private static long probeExtract(EnergyHandler source, long amount, TransactionContext parent) {
        try (var tx = Transaction.open(parent)) { return LongEnergyHandler.extract(source, amount, tx); }
    }
    private static long probeInsert(EnergyHandler target, long amount, TransactionContext parent) {
        try (var tx = Transaction.open(parent)) { return LongEnergyHandler.insert(target, amount, tx); }
    }
    private long sourceLeft(State s, Endpoint e, EnergyHandler cap, long offer, TransactionContext tx) {
        long limit = s.sourceLimits.getOrDefault(e.pos, -1L);
        // 供給元を試すのは一度だけ。問い合わせ中に外れた窓口に二度目の引き出しを頼まない。
        long extractable = Long.MAX_VALUE;
        if (cap != null && (limit < 0 || offer == 0)) {
            extractable = probeExtract(cap, Long.MAX_VALUE, tx);
            if (!valid || offer == 0 && (extractable <= 0 || capability(e) != cap)) return 0;
        }
        if (limit < 0) {
            limit = Math.max(extractable, offer);
            s.sourceLimits.put(e.pos, limit);
        } else if (offer > limit) {
            limit = offer;
            s.sourceLimits.put(e.pos, limit);
        }
        long available = Math.max(0, limit - s.paid.getLong(e.pos));
        return offer == 0 ? Math.min(available, extractable) : available;
    }
    private long receiverLeft(State s, Endpoint e, EnergyHandler cap, TransactionContext tx) {
        if (!valid || capability(e) != cap) return 0;
        long limit = probeInsert(cap, Long.MAX_VALUE, tx);
        if (!valid || capability(e) != cap) return 0;
        limit = Math.max(limit, s.receiverLimits.getLong(e.pos));
        s.receiverLimits.put(e.pos, limit);
        return Math.max(0, limit - s.received.getLong(e.pos));
    }
    private static long remaining(State s, Budget b) {
        return b.capacity - s.used.getLong(b);
    }
    private static long available(State s, Path path) {
        long available = Long.MAX_VALUE;
        for (Node n : path.nodes) available = Math.min(available,remaining(s,n.budget));
        for (Segment edge : path.segments) available = Math.min(available,remaining(s,edge.budget));
        return available;
    }
    private static void account(State s, Path path, Endpoint source, Endpoint target, long paid, long received) {
        for (Node n : path.nodes) s.used.addTo(n.budget, paid);
        for (Segment edge : path.segments) s.used.addTo(edge.budget, paid);
        s.paid.addTo(source.pos, paid);
        s.received.addTo(target.pos, received);
    }

    /** Immediate FE compatibility, with receiver-side nearest-source priority independent of push order. */
    long distribute(BlockPos entry, @Nullable BlockPos source, long amount, TransactionContext transaction) {
        if (amount < 0) throw new IllegalArgumentException("Negative energy insertion");
        if (amount == 0 || !valid || routing) return 0;
        Node node = nodes.get(entry);
        if (node == null) return 0;
        // 受け手が同じ導線網に折り返すと、まだ差し引いていない容量を再び使えてしまう。見積もりの循環もここで止める。
        routing = true;
        try {
            return route(node, source, amount, transaction);
        } finally {
            routing = false;
            if (!valid) detach();
        }
    }

    private long route(Node node, @Nullable BlockPos source, long amount, TransactionContext transaction) {
        BlockPos entry = node.pos;
        roll();
        // 見積もりも実送電も同じ集計表に記録する。確定しなかった分は取引の巻き戻しで元に戻る。
        flowJournal.updateSnapshots(transaction);
        State s = state;
        Direction face = source == null ? Direction.DOWN : direction(source,entry);
        if (face == null) face = Direction.DOWN;
        Endpoint caller = new Endpoint(source == null ? entry : source,face,node,null);
        EnergyHandler callerCap = source == null ? null : capability(caller);
        long callerLeft = Math.min(amount,sourceLeft(s,caller,callerCap,amount,transaction));
        if (callerLeft <= 0) return 0;
        long callerPaid = 0;
        List<Endpoint> pumps = null;
        for (Endpoint target : orderedTargets(node)) {
            if (!valid) break;
            if (target.pos.equals(caller.pos)) continue;
            EnergyHandler receiver = capability(target);
            if (receiver instanceof FluidPumpBlockEntity.PowerInput) {
                if (pumps == null) pumps = new ArrayList<>();
                pumps.add(target);
                continue;
            }
            if (receiver == null || receiverLeft(s,target,receiver,transaction) <= 0) continue;
            List<Candidate> candidates = orderedSources(target);
            Path callerPath = path(node,target.node);
            boolean offered = false;
            for (int i = 0; valid && i <= candidates.size(); i++) {
                Candidate candidate = i == candidates.size() ? null : candidates.get(i);
                // Insert the offered FE into the same deterministic order, including synthetic FE callers.
                boolean before = candidate == null || compare(caller,callerPath,candidate) <= 0;
                if (!offered && before) {
                    offered = true;
                    long paid = transfer(s,caller,callerCap,target,receiver,callerPath,callerLeft,transaction,true);
                    callerLeft -= paid; callerPaid += paid;
                }
                if (candidate == null || candidate.endpoint.pos.equals(caller.pos)) continue;
                if (receiverLeft(s,target,receiver,transaction) <= 0) break;
                EnergyHandler supplier = capability(candidate.endpoint);
                if (supplier == null) continue;
                long supply = sourceLeft(s,candidate.endpoint,supplier,0,transaction);
                if (supply <= 0) continue;
                transfer(s,candidate.endpoint,supplier,target,receiver,path(candidate.endpoint.node,target.node),
                        supply,transaction,false);
            }
        }
        // Pumps spend only what this source still offers after ordinary consumers have been served.
        if (pumps != null) for (Endpoint target : pumps) {
            if (callerLeft <= 0 || !valid) break;
            if (!(capability(target) instanceof FluidPumpBlockEntity.PowerInput pump) || !valid) continue;
            long paid = supplyPump(s, caller, target, pump, path(node, target.node), callerLeft, transaction);
            callerLeft -= paid;
            callerPaid += paid;
        }
        return callerPaid;
    }

    // 順序と距離は接続が変わるまで一定。照会のたびに並べ替え用の関数を作らない。
    private List<Endpoint> orderedTargets(Node node) {
        if (endpoints.size() < 2) return endpoints;
        List<Endpoint> known = targetOrder.get(node);
        if (known != null) return known;
        List<Endpoint> ordered = new ArrayList<>(endpoints);
        var distances = tree(node).distance;
        ordered.sort(Comparator.comparingInt((Endpoint e) -> distances.get(e.node))
                .thenComparingLong(e -> e.pos.asLong()).thenComparingInt(e -> e.side.ordinal()));
        known = List.copyOf(ordered);
        targetOrder.put(node, known);
        return known;
    }

    private List<Candidate> orderedSources(Endpoint target) {
        if (endpoints.size() < 2) return List.of();
        List<Candidate> known = preferences.get(target);
        if (known != null) return known;
        List<Candidate> choices = new ArrayList<>();
        var distances = tree(target.node).distance;
        for (Endpoint e : endpoints) {
            if (!e.pos.equals(target.pos)) choices.add(new Candidate(e, distances.get(e.node)));
        }
        choices.sort(Comparator.comparingInt(Candidate::distance)
                .thenComparingLong(c -> c.endpoint.pos.asLong()).thenComparingInt(c -> c.endpoint.side.ordinal()));
        known = List.copyOf(choices);
        preferences.put(target, known);
        return known;
    }

    private static int compare(Endpoint caller, Path path, Candidate other) {
        int order = Integer.compare(path.length,other.distance);
        if (order == 0) order = Long.compare(caller.pos.asLong(),other.endpoint.pos.asLong());
        return order != 0 ? order : Integer.compare(caller.side.ordinal(),other.endpoint.side.ordinal());
    }
    // Preserve individual FE above the exact integer range of double on lossless paths.
    private static long delivered(long budget, double efficiency) {
        return efficiency == 1 ? budget : Math.min(budget, (long) (budget * efficiency));
    }

    private static long chargeFor(long received, double efficiency) {
        return efficiency == 1 ? received : Math.max(received, (long) Math.ceil(received / efficiency));
    }

    private long supplyPump(State s, Endpoint source, Endpoint target, EnergyHandler pump, Path path,
                            long offer, TransactionContext tx) {
        long budget = Math.min(offer, available(s, path));
        if (budget <= 0 || path.efficiency <= 0) return 0;
        int request = (int) Math.min(Integer.MAX_VALUE, delivered(budget, path.efficiency));
        if (request <= 0) return 0;
        try (var transfer = Transaction.open(tx)) {
            int received = pump.insert(request, transfer);
            if (received <= 0 || received > request || capability(target) != pump) return 0;
            long paid = Math.min(budget, chargeFor(received, path.efficiency));
            transfer.commit();
            return recordTransfer(s, source, target, path, paid, received);
        }
    }

    private long transfer(State s, Endpoint source, EnergyHandler supplier, Endpoint target, EnergyHandler receiver,
                          Path path, long offer, TransactionContext transaction, boolean offered) {
        long budget = Math.min(offer,available(s,path));
        if (!valid || budget <= 0 || path.efficiency <= 0) return 0;
        long wanted = Math.min(receiverLeft(s,target,receiver,transaction),delivered(budget, path.efficiency));
        if (wanted <= 0) return 0;
        long received = probeInsert(receiver,wanted,transaction);
        if (!valid || capability(target) != receiver || !offered && capability(source) != supplier) return 0;
        long paid = Math.min(budget,chargeFor(received, path.efficiency));
        if (paid <= 0) return 0;
        // A transfer is atomic even when a third-party handler rejects a previously simulated amount.
        try (var transfer = Transaction.open(transaction)) {
            if (!offered) {
                if (LongEnergyHandler.extract(supplier,paid,transfer) != paid) return 0;
                if (!valid || capability(target) != receiver || capability(source) != supplier) return 0;
            }
            if (LongEnergyHandler.insert(receiver,received,transfer) != received) return 0;
            // 別の導線の増減だけなら、受け手が残る限り今回分を確定する。窓口が消えたら引き出しごと戻す。
            if (capability(target) != receiver || !offered && capability(source) != supplier) return 0;
            transfer.commit();
        }
        return recordTransfer(s, source, target, path, paid, received);
    }

    private long recordTransfer(State s, Endpoint source, Endpoint target, Path path, long paid, long received) {
        if (paid <= 0) return 0;
        account(s,path,source,target,paid,received);
        if (!valid) return paid;
        Sample sample = samples.computeIfAbsent(new SampleKey(path,source.pos,target),k -> new Sample());
        sample.amount += paid;
        if (windowStart < 0) windowStart = level.getGameTime();
        return paid;
    }

    private record AccountingSnapshot(State state, Map<SampleKey,Double> samples, long windowStart) {}
    private final SnapshotJournal<AccountingSnapshot> flowJournal = new SnapshotJournal<>() {
        @Override protected AccountingSnapshot createSnapshot() {
            Map<SampleKey,Double> copied = new HashMap<>();
            samples.forEach((key,value) -> copied.put(key,value.amount));
            return new AccountingSnapshot(new State(state),copied,windowStart);
        }
        @Override protected void revertToSnapshot(AccountingSnapshot snapshot) {
            state = snapshot.state;
            samples.clear();
            snapshot.samples.forEach((key,value) -> { Sample sample = new Sample(); sample.amount=value; samples.put(key,sample); });
            windowStart = snapshot.windowStart;
        }
        @Override protected void onRootCommit(AccountingSnapshot previous) {
            if (valid && !samples.isEmpty()) ACTIVE.add(EnergyNetwork.this);
        }
    };
    private Tree tree(Node root) {
        return trees.computeIfAbsent(root,r -> {
            Map<Node,Integer> distance = new IdentityHashMap<>();
            Map<Node,Segment> parent = new IdentityHashMap<>();
            PriorityQueue<Step> wave = new PriorityQueue<>(Comparator.comparingInt(Step::distance)
                    .thenComparingLong(step -> step.node.pos.asLong()));
            distance.put(root,0); wave.add(new Step(root,0));
            while (!wave.isEmpty()) {
                Step step = wave.remove();
                if (step.distance != distance.get(step.node)) continue;
                for (Segment edge : step.node.edges) {
                    Node next = edge.other(step.node);
                    int d = step.distance+edge.length();
                    if (d < distance.getOrDefault(next,Integer.MAX_VALUE)) {
                        distance.put(next,d); parent.put(next,edge); wave.add(new Step(next,d));
                    }
                }
            }
            return new Tree(parent,distance);
        });
    }
    private Path path(Node from, Node to) {
        return paths.computeIfAbsent(new RouteKey(from,to),key -> {
            Map<Node,Segment> parent = tree(to).parent;
            List<Node> ns = new ArrayList<>(); List<Segment> es = new ArrayList<>();
            Node at = from; int length = 0; double loss = 0;
            ns.add(at);
            while (at != to) {
                Segment edge = parent.get(at);
                if (edge == null) throw new IllegalStateException("Disconnected cable graph");
                es.add(edge); length += edge.length(); loss += edge.loss;
                at = edge.other(at); ns.add(at); loss += at.loss;
            }
            return new Path(List.copyOf(ns),List.copyOf(es),length,Math.max(PackBalance.value(ServerConfig.MINIMUM_CABLE_EFFICIENCY),1-loss));
        });
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        CableBlockEntity.retryPower(event.getServer());
        for (var levels = HANDOVER.entrySet().iterator(); levels.hasNext();) {
            var e = levels.next();
            Level level = e.getKey();
            if (level.getServer() != event.getServer()) continue;
            long now = level.getGameTime();
            e.getValue().entrySet().removeIf(h -> {
                if (h.getValue().until() > now) return false;
                // No network adopted this cable in time (nothing flows any more): put its light out
                if (h.getValue().lit() && LoadedChunks.at(level, h.getKey()) && level.getBlockEntity(h.getKey()) instanceof CableBlockEntity be) be.showFlow(null);
                return true;
            });
            if (e.getValue().isEmpty()) levels.remove();
        }
        for (Iterator<EnergyNetwork> it = ACTIVE.iterator(); it.hasNext();) {
            EnergyNetwork n = it.next();
            if (!n.valid) { n.clearVisuals(); it.remove(); continue; }
            if (n.level.getServer() != event.getServer()) continue;
            if (n.level.getGameTime() >= n.nextVisual) {
                n.publish();
                n.nextVisual = n.level.getGameTime()+CableBlockEntity.WINDOW;
                if (n.lit.isEmpty() && n.samples.isEmpty()) it.remove();
            }
        }
    }
    public static void onLevelUnload(net.neoforged.neoforge.event.level.LevelEvent.Unload event) {
        ACTIVE.removeIf(n -> n.level == event.getLevel());
        if (event.getLevel() instanceof Level level) HANDOVER.remove(level);
    }
    private void clearVisuals() {
        for (BlockPos pos : lit) {
            CableBlockEntity be = cables.get(pos);
            if (!be.isRemoved() && LoadedChunks.at(level, pos)) be.showFlow(null);
        }
        lit.clear(); samples.clear();
    }
    /** Expand only the active display segments, once per window; electrical work never walks a run. */
    private void publish() {
        long now = level.getGameTime();
        double ticks = windowStart < 0 ? CableBlockEntity.WINDOW : Math.max(1,now-windowStart+1);
        Map<Node,Flow> nodeFlow = new IdentityHashMap<>();
        Map<Segment,SegmentSample> segmentFlow = new IdentityHashMap<>();
        for (var e : samples.entrySet()) {
            SampleKey sample = e.getKey(); Path path = sample.path;
            long amount = (long)Math.max(1,e.getValue().amount/ticks);
            int distance = 0;
            for (int i = 0; i < path.nodes.size(); i++) {
                Node node = path.nodes.get(i);
                Flow f = nodeFlow.computeIfAbsent(node,k -> new Flow());
                f.amount = saturatedAdd(f.amount,amount); f.dist = Math.min(f.dist,distance);
                BlockPos previous = i == 0 ? sample.source : neighbor(path.segments.get(i-1),node);
                BlockPos next = i == path.segments.size() ? sample.target.pos : neighbor(path.segments.get(i),node);
                f.in |= bit(previous == null ? null : direction(node.pos,previous));
                f.out |= bit(direction(node.pos,next));
                if (i < path.segments.size()) {
                    Segment edge = path.segments.get(i);
                    SegmentSample flow = segmentFlow.computeIfAbsent(edge,k -> new SegmentSample());
                    flow.amount += amount;
                    if (node == edge.a) { flow.forward = true; flow.fromA = Math.min(flow.fromA,distance); }
                    else { flow.backward = true; flow.fromB = Math.min(flow.fromB,distance); }
                    distance += edge.length();
                }
            }
        }
        Set<BlockPos> current = new HashSet<>();
        nodeFlow.forEach((node,flow) -> show(node.pos,flow,current));
        segmentFlow.forEach((edge,sample) -> {
            for (int i = 1; i < edge.cables.size()-1; i++) {
                BlockPos pos = edge.cables.get(i);
                Flow f = new Flow(); f.amount = (long)sample.amount;
                Direction toA = direction(pos,edge.cables.get(i-1)), toB = direction(pos,edge.cables.get(i+1));
                if (sample.forward) { f.in |= bit(toA); f.out |= bit(toB); f.dist = Math.min(f.dist,sample.fromA+i); }
                if (sample.backward) { f.in |= bit(toB); f.out |= bit(toA); f.dist = Math.min(f.dist,sample.fromB+edge.length()-i); }
                show(pos,f,current);
            }
        });
        for (BlockPos old : lit) if (!current.contains(old)) {
            CableBlockEntity be = cables.get(old);
            if (!be.isRemoved() && LoadedChunks.at(level, old)) be.showFlow(null);
        }
        lit.clear(); lit.addAll(current); samples.clear(); windowStart = now+1;
    }
    private static BlockPos neighbor(Segment edge, Node node) {
        return node == edge.a ? edge.cables.get(1) : edge.cables.get(edge.cables.size()-2);
    }
    private void show(BlockPos pos, Flow flow, Set<BlockPos> current) {
        flow.generation = generation;
        CableBlockEntity be = cables.get(pos);
        if (be != null && !be.isRemoved() && LoadedChunks.at(level, pos)) { be.showFlow(flow); current.add(pos); }
    }
    private static long saturatedAdd(long a, long b) { return Long.MAX_VALUE-a < b ? Long.MAX_VALUE : a+b; }
    private static int bit(@Nullable Direction d) { return d == null ? 0 : 1 << d.get3DDataValue(); }
    @Nullable private static Direction direction(BlockPos from, BlockPos to) {
        int dx=to.getX()-from.getX(), dy=to.getY()-from.getY(), dz=to.getZ()-from.getZ();
        for (Direction direction : Direction.values()) {
            if (direction.getStepX()==dx && direction.getStepY()==dy && direction.getStepZ()==dz) return direction;
        }
        return null;
    }
}
