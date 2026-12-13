package io.github.genichimaruo.singulo.drone;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionAirliftGameTests {
    private static final BlockPos HOME = new BlockPos(2, 1, 2);
    private static final BlockPos SOURCE = new BlockPos(2, 1, 6);
    private static final BlockPos LANDING = new BlockPos(6, 5, 6);

    private static UUID owner(GameTestHelper h) {
        return new UUID(0xA12F17, h.absolutePos(HOME).asLong());
    }

    @GameTest(template = "large", batch = "drones", timeoutTicks = 200)
    public static void airliftVisitsBothDocksAndReturnsEmpty(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var level = h.getLevel();
        var net = DroneNetwork.get(level);
        var home = h.absolutePos(HOME);
        var source = h.absolutePos(SOURCE);
        var landing = h.absolutePos(LANDING);
        var owner = owner(h);
        h.setBlock(SOURCE, SinguloBlocks.CONSTRUCTION_STATION.get());
        h.setBlock(LANDING, Blocks.STONE);
        h.setBlock(HOME, SinguloBlocks.DRONE_STATION.get());
        DroneStationBlockEntity station = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, HOME);
        station.setOwner(owner);
        station.energy().setEnergy(DroneStationBlockEntity.PRINT_FE);
        station.items().setStackInSlot(DroneStationBlockEntity.SLOT_MEMORY,
                new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("drone_memory"))));
        station.items().setStackInSlot(DroneStationBlockEntity.SLOT_KIT,
                new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("drone_kit"))));
        var lift = new ConstructionAirlift();
        TestScope.of(h).defer(() -> {
            lift.cancel(level);
            var current = net.flightOf(home, 0);
            if (current != null) net.remove(current);
            level.getEntitiesOfClass(CargoDrone.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h), d -> home.equals(d.station())).forEach(CargoDrone::discard);
        });
        h.onEachTick(new Runnable() {
            boolean pickup, airborne, unloaded, delivered;

            @Override
            public void run() {
                if (!delivered) {
                    delivered = lift.tick(level, source, owner, landing);
                    if (delivered) {
                        h.assertTrue(pickup && airborne && unloaded && !lift.inFlight(), "Delivery skipped pickup, travel or unloading");
                        h.assertTrue(net.flightOf(home, 0).stage == DroneNetwork.RETURN, "Did not release drone");
                    }
                }
                var flight = net.flightOf(home, 0);
                if (flight == null) {
                    if (delivered) h.succeed();
                    return;
                }
                h.assertTrue(flight.crate.isEmpty(), "Duplicated reserved materials in the flight record");
                if (delivered) return;
                var drone = (CargoDrone) level.getEntity(flight.drone);
                h.assertTrue(!drone.idle(), "A busy drone is available for other jobs");
                h.assertTrue(flight.airlift == lift, "Lost airlift at " + drone.position() + " toward " + drone.diagnosticGoal()
                        + ", stage " + flight.stage + ", blocked " + drone.diagnosticStuck() + ", loaded " + drone.crateTier());
                if (drone.docked() && drone.position().distanceToSqr(Vec3.atBottomCenterOf(source.above())) < 0.01) pickup = true;
                if (drone.crateTier() != 0 && !drone.docked() && !airborne) {
                    airborne = true;
                    h.assertTrue(pickup && landing.equals(flight.target()), "Loaded before visiting the station");
                    h.assertTrue(DroneStationBlockEntity.call(level, source, owner, landing) == null,
                            "An ordinary port took the construction flight");
                    var saved = DroneNetwork.load(net.save(new CompoundTag()));
                    var restored = saved.flight(flight.id);
                    h.assertTrue(restored.stage == DroneNetwork.RETURN && restored.crate.isEmpty() && home.equals(restored.target()),
                            "Reload left a phantom crate or an orphan flight");
                }
                if (flight.target().equals(landing) && drone.docked() && drone.crateTier() != 0 && airborne) {
                    h.assertTrue(drone.position().distanceToSqr(Vec3.atBottomCenterOf(landing.above())) < 0.01, "Unloaded on the wrong floor");
                    unloaded = true;
                }
            }
        });
    }

    @GameTest(template = "large", batch = "drones")
    public static void airliftRequiresAnOwnerAndAnOpenDockAndReleasesOnUnload(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var level = h.getLevel();
        var net = DroneNetwork.get(level);
        var home = h.absolutePos(HOME);
        var source = h.absolutePos(SOURCE);
        var landing = h.absolutePos(LANDING);
        var owner = owner(h);
        var drone = CargoDrone.spawn(level, home, 0, DroneKind.ROTOR, DroneStationBlockEntity.hover(home, 0), false);
        h.assertTrue(drone != null, "Could not create returning drone");
        var flight = net.create(home, 0, owner, home, home);
        flight.drone = drone.getUUID();
        net.advance(flight, DroneNetwork.RETURN, level.getGameTime());
        TestScope.of(h).defer(() -> {
            net.remove(flight);
            drone.discard();
        });
        var foreign = new ConstructionAirlift();
        foreign.tick(level, source, new UUID(1, 2), landing);
        h.assertFalse(foreign.inFlight(), "Another owner borrowed the drone");
        var blocked = new ConstructionAirlift();
        h.setBlock(LANDING.above(), Blocks.STONE);
        blocked.tick(level, source, owner, landing);
        h.assertFalse(blocked.inFlight(), "Dispatched to an obstructed floor");
        h.setBlock(LANDING.above(), Blocks.AIR);
        var cancelled = new ConstructionAirlift();
        cancelled.tick(level, source, owner, landing);
        h.assertTrue(cancelled.inFlight(), "Could not dispatch a returning drone");
        cancelled.cancel(level);
        h.assertTrue(!cancelled.inFlight() && flight.stage == DroneNetwork.RETURN, "Cancel left the drone busy");
        var next = new ConstructionAirlift();
        next.tick(level, source, owner, landing);
        cancelled.cancel(level);
        h.assertTrue(next.inFlight() && flight.airlift == next, "An old station stole the new flight");
        drone.discard();
        h.assertTrue(!next.inFlight() && flight.virtual && home.equals(flight.target()) && flight.crate.isEmpty(),
                "An unloaded drone falsely delivered materials or lost its return flight");
        h.succeed();
    }
}
