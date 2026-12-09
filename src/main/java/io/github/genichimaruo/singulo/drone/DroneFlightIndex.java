package io.github.genichimaruo.singulo.drone;

import io.github.genichimaruo.singulo.drone.DroneNetwork.Flight;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;

/** A tick's ordered dispatch lookups. Only flights changed since the last lookup need revisiting after a registration or removal. */
final class DroneFlightIndex {
    private final Map<BlockPos, Bucket> ports = new HashMap<>();
    private final Map<UUID, Bucket> returning = new HashMap<>();
    private final Map<Flight, Keys> indexed = new HashMap<>();
    private final Set<Flight> changed = new LinkedHashSet<>();
    private long tick = Long.MIN_VALUE;
    private boolean membershipChanged;
    private boolean unknownChanges;

    private record Keys(@Nullable BlockPos from, @Nullable BlockPos to, @Nullable BlockPos gate, @Nullable UUID owner) {
        static final Keys EMPTY = new Keys(null, null, null, null);

        static Keys of(Flight f) {
            return new Keys(immutable(f.from), immutable(f.to), immutable(f.homeGate), returningOwner(f));
        }

        boolean matches(Flight f) {
            return Objects.equals(from, f.from) && Objects.equals(to, f.to)
                    && Objects.equals(gate, f.homeGate) && Objects.equals(owner, returningOwner(f));
        }

        boolean contains(@Nullable BlockPos pos) {
            return pos == null || pos.equals(from) || pos.equals(to) || pos.equals(gate);
        }

        @Nullable
        private static BlockPos immutable(@Nullable BlockPos pos) {
            return pos == null ? null : pos.immutable();
        }

        @Nullable
        private static UUID returningOwner(Flight f) {
            return f.stage == DroneNetwork.RETURN && !f.away() ? DroneNetwork.ownerKey(f.owner) : null;
        }
    }

    /** A list already returned to a caller must remain iterable even when that caller changes the network. */
    private static final class Bucket {
        private static final Comparator<Flight> ORDER = Comparator.comparingLong(f -> f.registrationOrder);
        private final ArrayList<Flight> entries = new ArrayList<>(1);
        @Nullable private List<Flight> view;

        List<Flight> snapshot() {
            if (view == null) view = List.copyOf(entries);
            return view;
        }

        void edit(Flight f, boolean add) {
            view = null;
            if (!add) {
                entries.remove(Collections.binarySearch(entries, f, ORDER));
            } else if (entries.isEmpty() || ORDER.compare(entries.get(entries.size() - 1), f) < 0) {
                entries.add(f);
            } else {
                int index = Collections.binarySearch(entries, f, ORDER);
                entries.add(-index - 1, f);
            }
        }
    }

    void routeChanged(Flight f) {
        if (tick != Long.MIN_VALUE) {
            changed.add(f);
            membershipChanged = true;
        }
    }

    void membershipChanged(Flight f) {
        routeChanged(f);
        membershipChanged = true;
    }

    void removed(Flight f) {
        Keys old = indexed.remove(f);
        if (old != null) updateMembership(f, old, Keys.EMPTY);
        changed.remove(f);
        membershipChanged = true;
    }

    void unknownChange() {
        unknownChanges = true;
        membershipChanged = true;
    }

    void refresh(long now, Map<Long, Flight> flights) {
        if (now != tick || membershipChanged && unknownChanges) {
            // Public route fields may change directly. Reconcile them on the next tick, or on a reported untracked change.
            for (Flight f : flights.values()) update(f);
            tick = now;
        } else if (membershipChanged) {
            for (Flight f : changed) update(f);
        } else {
            return;
        }
        changed.clear();
        membershipChanged = false;
        unknownChanges = false;
    }

    private void update(Flight f) {
        Keys old = indexed.getOrDefault(f, Keys.EMPTY);
        if (old.matches(f)) return;
        Keys keys = Keys.of(f);
        indexed.put(f, keys);
        updateMembership(f, old, keys);
    }

    private void updateMembership(Flight f, Keys old, Keys next) {
        editPorts(f, old, next, false);
        editPorts(f, next, old, true);
        if (!Objects.equals(old.owner, next.owner)) {
            edit(returning, old.owner, f, false);
            edit(returning, next.owner, f, true);
        }
    }

    private void editPorts(Flight f, Keys keys, Keys retained, boolean add) {
        if (!retained.contains(keys.from)) edit(ports, keys.from, f, add);
        if (!retained.contains(keys.to) && !keys.to.equals(keys.from)) edit(ports, keys.to, f, add);
        if (!retained.contains(keys.gate) && !keys.gate.equals(keys.from) && !keys.gate.equals(keys.to)) edit(ports, keys.gate, f, add);
    }

    private static <K> void edit(Map<K, Bucket> map, @Nullable K key, Flight f, boolean add) {
        if (key == null) return;
        Bucket bucket = add ? map.computeIfAbsent(key, k -> new Bucket()) : map.get(key);
        bucket.edit(f, add);
        if (!add && bucket.entries.isEmpty()) map.remove(key);
    }

    List<Flight> flightsAt(BlockPos pos) {
        Bucket bucket = ports.get(pos);
        return bucket == null ? List.of() : bucket.snapshot();
    }

    List<Flight> returning(UUID owner) {
        Bucket bucket = returning.get(owner);
        return bucket == null ? List.of() : bucket.snapshot();
    }
}
