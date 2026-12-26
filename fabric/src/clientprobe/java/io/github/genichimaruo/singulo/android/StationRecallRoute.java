package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import team.reborn.energy.api.EnergyStorage;

/** Disposable station probe. Only the client screen issues orders. */
public final class StationRecallRoute {
    private final BlockPos home;
    private RuinAndroid unit;
    private volatile boolean started;
    private volatile int state = -1;
    private volatile int arrivals;
    private int previous = -1;
    private boolean returning;

    public StationRecallRoute(BlockPos home) {
        this.home = home;
        ServerTickEvents.END_WORLD_TICK.register(world -> {
            if (started && world == world.getServer().overworld()) tick(world);
        });
    }

    public void start(ServerLevel world) {
        // Keep the entire path, including the dock, away from ledges and the player.
        world.players().getFirst().teleportTo(home.getX() + 0.5, home.getY() + 1, home.getZ() + 3.5);
        for (int x = -3; x <= 10; x++) for (int z = -4; z <= 4; z++) {
            if (x != 0 || z != 0) world.setBlockAndUpdate(home.offset(x, 0, z), Blocks.STONE.defaultBlockState());
        }
        var station = (OwnedAndroidStation) world.getBlockEntity(home);
        station.slots().setItem(OwnedAndroidStation.MEMORY, new ItemStack(BuiltInRegistries.ITEM.get(RuinAndroidKind.SABER.memoryId)));
        started = true;
    }

    public int state() { return state; }
    public int arrivals() { return arrivals; }

    private void tick(ServerLevel world) {
        var station = (OwnedAndroidStation) world.getBlockEntity(home);
        if (station.linkedAndroid() == null && unit == null) {
            var input = EnergyStorage.SIDED.find(world, home, Direction.SOUTH);
            if (input.getAmount() < OwnedAndroidStation.PRINT_FE + 12000) {
                try (var tx = Transaction.openOuter()) {
                    input.insert(OwnedAndroidStation.MAX_RECEIVE, tx);
                    tx.commit();
                }
            } else if (station.slots().getItem(OwnedAndroidStation.KIT).isEmpty()) {
                station.slots().setItem(OwnedAndroidStation.KIT, new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(AndroidUpgrades.KIT))));
            }
            return;
        }
        var linked = world.getEntity(station.linkedAndroid());
        if (unit == null) {
            if (!(linked instanceof SaberAndroid saber) || !saber.printed()) return;
            unit = saber;
            placeForReturn();
            unit.setState(RuinAndroid.STATE_SOLAR_FOLD);
        }
        check(linked == unit && home.equals(unit.home()), "Assigned Android changed");
        int current = unit.state();
        if (current != previous || returning && unit.tickCount % 100 == 0) {
            var path = unit.getNavigation().getPath();
            org.slf4j.LoggerFactory.getLogger(StationRecallRoute.class).info(
                    "Station recall {} -> {} distance={} charge={} pathEnd={} done={} jammed={}",
                    previous, current, unit.position().distanceTo(Vec3.atBottomCenterOf(home.above())), unit.charge(),
                    path == null ? null : path.getEndNode(), unit.getNavigation().isDone(), unit.jammed());
        }
        if (current == RuinAndroid.STATE_RETREAT && previous != current) {
            check(!returning && !unit.jammed() && (arrivals == 0 && previous == RuinAndroid.STATE_SOLAR_FOLD
                    || arrivals == 1 && previous == RuinAndroid.STATE_LOW_POWER && unit.charge() == 0),
                    "Unexpected recall from " + previous);
            check(unit.distanceToSqr(Vec3.atBottomCenterOf(home.above())) > 9, "Recall started too close to dock");
            returning = true;
        }
        if (current == RuinAndroid.STATE_CHARGING && previous != current) {
            check(returning && previous == RuinAndroid.STATE_RETREAT && unit.blockPosition().equals(home.above()),
                    "Docking without a confirmed return");
            returning = false;
            arrivals++;
        }
        previous = current;
        state = current;
    }

    private void placeForReturn() {
        unit.getNavigation().stop();
        unit.setDeltaMovement(Vec3.ZERO);
        unit.teleportTo(home.getX() + 7.5, home.getY() + 1, home.getZ() + 0.5);
    }

    public void depleteAndJam(ServerLevel world) {
        check(arrivals == 1 && !returning, "Missing solar return");
        placeForReturn();
        unit.spend(unit.charge());
        unit.jam(world.players().getFirst().getUUID());
    }

    public void releaseJam(ServerLevel world) {
        check(unit.jammed() && unit.state() == RuinAndroid.STATE_LOW_POWER, "Recall bypassed jamming");
        unit.unjam();
    }

    public void finish(ServerLevel world) {
        check(arrivals == 2 && unit.state() == RuinAndroid.STATE_CHARGING && unit.charge() > 0,
                "Recall interrupted paid charging");
        started = false;
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new IllegalStateException(message);
    }
}
