package io.github.genichimaruo.singulo.drone;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import io.github.genichimaruo.singulo.Singulo;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class DroneFlightScalingGameTests {
    private static final class CountingFlights extends LinkedHashMap<Long, DroneNetwork.Flight> {
        int sweeps;

        @Override public Collection<DroneNetwork.Flight> values() {
            sweeps++;
            return super.values();
        }
    }

    @GameTest(template = "empty")
    public static void dispatchBurstScansTheFleetOnlyOncePerTick(GameTestHelper h) throws ReflectiveOperationException {
        var net = new DroneNetwork();
        var table = new CountingFlights();
        var field = DroneNetwork.class.getDeclaredField("flights");
        field.setAccessible(true);
        field.set(net, table);
        var source = BlockPos.ZERO;
        var target = source.east();
        for (int i = 0; i < 1000; i++) net.create(source.above(i), 0, null, source, target);
        for (int i = 0; i < 100; i++) {
            h.assertTrue(net.returning(null, 20).isEmpty(), "Dispatch selected an outgoing drone");
            net.create(source.below(i + 1), 0, null, source, target);
        }
        h.assertTrue(net.flightsAt(target, 20).size() == 1100 && table.sweeps == 1, "Same-tick dispatch rebuilt the fleet index");
        h.assertTrue(net.flightsAt(target, 21).size() == 1100 && table.sweeps == 2, "Next tick did not reconcile public flight fields");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void dispatchLookupsPreserveRoutesOwnersOrderAndSnapshots(GameTestHelper h) {
        var net = new DroneNetwork();
        var owner = new UUID(1, 2);
        var otherOwner = new UUID(2, 3);
        BlockPos a = BlockPos.ZERO, b = a.east(), gate = a.south();
        var first = net.create(a, 0, owner, a, a);
        var second = net.create(a, 1, owner, b, b);
        var guest = net.adopt(second);
        guest.from = guest.homeGate = gate;
        guest.to = a;
        guest.stage = DroneNetwork.RETURN;
        guest.homeDim = Level.NETHER;
        net.advance(second, DroneNetwork.RETURN, 10);
        var before = net.flightsAt(a, 10);
        h.assertTrue(before.equals(List.of(first, guest)) && net.flightsAt(gate, 10).equals(List.of(guest)),
                "Overlapping flight endpoints or a return gate were indexed twice");
        h.assertTrue(net.returning(owner, 10).equals(List.of(second)), "Visitor entered the local return pool");

        net.advanceVirtual(first, DroneNetwork.RETURN, 10);
        h.assertTrue(net.returning(owner, 10).equals(List.of(first, second)), "New lookup missed a stage change in the current tick");
        var trigger = net.create(b, 0, otherOwner, b, gate);
        h.assertTrue(net.returning(owner, 10).equals(List.of(first, second)), "Earlier registration lost priority on entering the return pool");
        net.retask(first, gate, b);
        net.remove(guest);
        net.changed(guest);
        var foreign = new DroneNetwork();
        net.changed(foreign.create(a, 0, owner, a, a));
        h.assertTrue(net.flightsAt(b, 10).equals(List.of(first, second, trigger)) && net.flightsAt(a, 10).isEmpty(),
                "A stale or foreign flight re-entered the index, or retasking changed port order");
        h.assertTrue(net.returning(owner, 10).equals(List.of(second)) && before.equals(List.of(first, guest)),
                "An earlier lookup changed as its flights moved or left the network");

        second.owner = otherOwner;
        second.homeGate = gate;
        net.changed();
        net.remove(trigger);
        h.assertTrue(net.returning(owner, 10).isEmpty() && net.returning(otherOwner, 10).equals(List.of(second))
                && net.flightsAt(gate, 10).equals(List.of(first, second)), "A reported external route edit was missed");
        second.homeDim = Level.NETHER;
        h.assertTrue(net.returning(otherOwner, 11).isEmpty(), "Directly edited visiting flight remained available next tick");
        checkSavedOrderAndReplacement(h, owner);
        h.succeed();
    }

    private static void checkSavedOrderAndReplacement(GameTestHelper h, UUID owner) {
        var source = new DroneNetwork();
        var port = BlockPos.ZERO;
        var older = source.create(port, 0, owner, port, port);
        var newer = source.create(port, 1, owner, port, port);
        var saved = source.save(new net.minecraft.nbt.CompoundTag(), h.getLevel().registryAccess());
        var tags = saved.getListOrEmpty("flights");
        var a = tags.getCompoundOrEmpty(0);
        var b = tags.getCompoundOrEmpty(1);
        tags.clear();
        tags.add(b);
        tags.add(a);
        var replacement = b.copy();
        replacement.putInt("unit", 2);
        tags.add(replacement);
        var net = DroneNetwork.load(saved, h.getLevel().registryAccess());
        var first = net.flight(newer.id);
        var second = net.flight(older.id);
        h.assertTrue(first.unit == 2 && net.flightOf(port, 1) == null && net.flightOf(port, 2) == first
                && net.flightsAt(port, 1).equals(List.of(first, second)), "Duplicate ID left stale entries or lost its NBT order");
        net.advance(second, DroneNetwork.RETURN, 1);
        net.returning(owner, 2);
        net.advance(first, DroneNetwork.RETURN, 2);
        net.create(port, 3, owner, port, port);
        h.assertTrue(net.returning(owner, 2).equals(List.of(first, second)), "Changed membership sorted old saves by ID instead of insertion order");
    }


    @GameTest(template = "empty")
    public static void remoteWatchFindsEachFlightByItsHomeSlot(GameTestHelper h) {
        int[] sizes = Boolean.getBoolean("singulo.testBenchmarks") ? new int[]{128, 512, 2048, 4096} : new int[]{128};
        for (int size : sizes) {
            var net = new DroneNetwork();
            var flights = new DroneNetwork.Flight[size];
            for (int i = 0; i < size; i++) {
                var pos = new BlockPos(i / DroneStationBlockEntity.MAX_UNITS, 80, 12);
                var f = net.create(pos, i % DroneStationBlockEntity.MAX_UNITS, null, BlockPos.ZERO, pos);
                f.homeDim = Level.NETHER;
                flights[i] = f;
            }
            if (Boolean.getBoolean("singulo.testBenchmarks")) {
                long[] nanos = new long[11];
                for (int sample = -4; sample < nanos.length; sample++) {
                    long start = System.nanoTime();
                    int found = 0;
                    for (int repeat = 0; repeat < 4; repeat++) found += sweep(net, flights);
                    long elapsed = System.nanoTime() - start;
                    h.assertTrue(found == 4 * size, "Incorrect remote flight during fleet lookup");
                    if (sample >= 0) nanos[sample] = elapsed / 4;
                }
                Arrays.sort(nanos);
                Singulo.LOGGER.info("Remote watch: {} flights, median {} ms/sweep", size, nanos[5] / 1e6);
            } else {
                h.assertTrue(sweep(net, flights) == size, "Incorrect remote flight during fleet lookup");
            }
            var original = flights[0];
            var replacement = net.create(original.station, original.unit, null, BlockPos.ZERO, BlockPos.ZERO);
            h.assertTrue(net.flightOf(original.station, original.unit) == replacement, "Local flight hidden by visitor");
            var station = original.station;
            original.station = null;
            net.remove(original);
            h.assertTrue(net.visitor(Level.NETHER, station, original.unit) == null
                    && net.flightOf(station, original.unit) == replacement, "Detached flight displaced a local slot");
        }
        h.succeed();
    }

    private static int sweep(DroneNetwork net, DroneNetwork.Flight[] flights) {
        int found = 0;
        for (var f : flights) {
            if (net.visitor(Level.NETHER, f.station, f.unit) == f) found++;
        }
        return found;
    }
}
