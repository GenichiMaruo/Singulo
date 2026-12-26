package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.android.AndroidStationBlockEntity;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.drone.CargoDrone;
import io.github.genichimaruo.singulo.drone.DroneKind;
import io.github.genichimaruo.singulo.drone.DroneNetwork;
import io.github.genichimaruo.singulo.drone.DroneStationBlockEntity;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.BitSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** 着工したあとは実際の作業員が受け取り・昇降・設置・帰還を行う。 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionWorkerGameTests {
    static final BlockPos STATION = new BlockPos(7, 1, 3);
    static final BlockPos HOME = new BlockPos(4, 1, 1);

    static RuinAndroid guard(GameTestHelper h, UUID owner) {
        return guard(h, owner, HOME);
    }

    public static RuinAndroid guard(GameTestHelper h, UUID owner, BlockPos dock) {
        var level = h.getLevel();
        h.setBlock(dock, SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity home = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, dock);
        var worker = SinguloEntities.BLADE_ANDROID.get().create(level);
        var saved = home.saveWithoutMetadata();
        saved.putUUID("android0", worker.getUUID());
        home.load(saved);
        home.setOwner(owner);
        worker.makeGuard(owner, home.getBlockPos(), RuinAndroid.MODE_GUARD, 30);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(worker, Vec3.atBottomCenterOf(h.absolutePos(STATION.west().north())), 0, 0);
        h.assertTrue(level.addFreshEntity(worker), "Failed to spawn idle guard");
        TestScope.of(h).defer(worker::discard);
        return worker;
    }

    private record Site(ConstructionStationBlockEntity station, ConstructionPlan plan, BlockPos foot, RuinAndroid worker,
                        UUID owner, int initialEnergy) {}

    /** 空の敷地から3体で建設。部品が届く前に手前へ進んで奥を塞がない。 */
    @GameTest(template = "huge", batch = "construction_workers", timeoutTicks = 2400)
    public static void crewBuildsAnEntireEngineFromScratch(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var level = h.getLevel();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xC057, h.absolutePos(STATION).asLong());
        var workers = java.util.List.of(guard(h, owner), guard(h, owner, HOME.east()), guard(h, owner, HOME.east(2)));
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), Blueprints.Kind.GENESIS_ENGINE.id());
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        be.inventory().insertItem(0, card, false);
        be.inventory().insertItem(1, new ItemStack(SinguloBlocks.SIMPLE.get("genesis_frame").get(), 8), false);
        be.inventory().insertItem(2, new ItemStack(SinguloBlocks.SIMPLE.get("genesis_pylon").get(), 12), false);
        be.energy().receiveEnergy(10_000, false);
        h.assertTrue(be.start(), "Failed to start the crew");
        var assigned = new java.util.HashSet<UUID>();
        h.onEachTick(() -> {
            for (var a : workers) if (a.constructionStation() != null) assigned.add(a.getUUID());
        });
        h.runAfterDelay(100, () -> be.inventory().insertItem(3, new ItemStack(SinguloBlocks.GENESIS_CORE.get()), false));
        h.succeedWhen(() -> {
            h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED,
                    "Stopped at " + be.layer() + " " + be.status() + " " + be.value(5) + " " +
                            workers.stream().map(a -> a.position() + " " + be.instruction(a)).toList());
            h.assertTrue(assigned.size() == 3 && workers.stream().allMatch(a -> a.constructionStation() == null), "Lost crew");
            h.assertTrue(Blueprints.formedSize(level, plan.controller, plan.kind) == 7, "No formed engine");
            h.assertTrue(be.energy().getEnergyStored() == 5800, "Wrong energy cost");
            for (int i = 1; i <= 3; i++) h.assertTrue(be.inventory().getStackInSlot(i).isEmpty(), "Excess material");
        });
    }

    /** プリセットにない一辺9のリングを組み立て、設計と実際の機械の認識が一致することを確認する。 */
    @GameTest(template = "huge", batch = "construction_odd_accelerator", timeoutTicks = 1200)
    public static void guardBuildsOddSizedAcceleratorFromControllerDesign(GameTestHelper h) {
        // Separate this construction-only arena from neighboring fights. A natural
        // hostile outside the site can engage the worker before it crosses the wall.
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateQuietProgramFixture(h);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.excludeNaturalMobs(h, 24, 8);
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xB109, h.absolutePos(STATION).asLong());
        var worker = guard(h, owner);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        var kind = Blueprints.Kind.PARTICLE_ACCELERATOR;
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        ConstructionBlueprintItem.design(card, kind, 9);
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blueprints.controllerBlock(kind)));
        be.inventory().setStackInSlot(2, new ItemStack(SinguloBlocks.FOCUSING_MAGNET.get(), 8));
        be.inventory().setStackInSlot(3, new ItemStack(SinguloBlocks.ACCELERATOR_TUBE.get(), 24));
        be.energy().setEnergy(10_000);
        h.assertTrue(be.start(), "Custom-size blueprint rejected");
        h.succeedWhen(() -> {
            if (be.status() != ConstructionStationBlockEntity.Status.FINISHED) {
                var level = h.getLevel();
                var blocked = new BlockPos(be.value(10), be.value(11), be.value(12));
                h.fail("Custom accelerator stalled " + be.status() + " installed=" + be.value(5)
                        + "/" + be.value(6) + " " + be.instruction(worker)
                        + " worker=" + worker.position() + " move=" + worker.getDeltaMovement()
                        + " activity=" + worker.state() + " target=" + worker.getTarget()
                        + " ground=" + worker.onGround() + " floating=" + worker.floating()
                        + " blocked=" + (be.value(9) == 0 ? "none" : blocked + " " + level.getBlockState(blocked))
                        + " support=" + level.getBlockState(worker.blockPosition().below())
                        + " other entities=" + level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                                plan.bounds.inflate(2), entity -> entity != worker).stream()
                                .map(entity -> entity.getType() + "@" + entity.position()).toList());
            }
            h.assertTrue(Blueprints.formedSize(h.getLevel(), plan.controller, kind) == 9, "Wrong ring side");
            h.assertTrue(be.energy().getEnergyStored() == 10_000 - 33 * ConstructionStationBlockEntity.COST,
                    "Wrong energy for the controller and 32 ring segments");
            for (int i = 1; i <= 3; i++) h.assertTrue(be.inventory().getStackInSlot(i).isEmpty(), "Unused materials");
        });
    }

    private static Site site(GameTestHelper h, boolean topOnly) {
        var level = h.getLevel();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = TestScope.loggedInPlayer(h, new UUID(0xC057, h.absolutePos(STATION).asLong()), topOnly ? "air_owner" : "site_owner");
        owner.setGameMode(GameType.SURVIVAL);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(owner, Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(11, 1, 1))), 0, 0);
        var worker = guard(h, owner.getUUID());
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner.getUUID());
        ItemStack card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), Blueprints.Kind.GENESIS_ENGINE.id());
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        BlockPos foot = plan.controller.offset(-2, 0, -2);
        for (var entry : plan.layout.entrySet()) {
            var p = entry.getKey();
            boolean gap = topOnly ? p.equals(foot.above(3)) : p.getX() == foot.getX() && p.getZ() == foot.getZ();
            if (!gap) level.setBlock(p, entry.getValue(), Block.UPDATE_ALL);
        }
        h.assertTrue(level.isEmptyBlock(foot) == !topOnly && level.isEmptyBlock(foot.above(3)), "Unexpected initial column");
        var inventory = be.inventory();
        inventory.setStackInSlot(1, new ItemStack(SinguloBlocks.SIMPLE.get("genesis_frame").get(), 2));
        inventory.setStackInSlot(2, new ItemStack(SinguloBlocks.SIMPLE.get("genesis_pylon").get(), 4));
        for (int i = 0; i < 10; i++) be.energy().receiveEnergy(10_000, false);
        int initialEnergy = be.energy().getEnergyStored();
        h.assertTrue(inventory.insertItem(0, card, false).isEmpty(), "Station rejected the blueprint");
        h.assertTrue(be.start(), "Station rejected start");
        return new Site(be, plan, foot, worker, owner.getUUID(), initialEnergy);
    }

    @GameTest(template = "huge", batch = "construction_pause", timeoutTicks = 400)
    public static void pausedUpperWorkerReturnsAfterReloadEvenWithoutPower(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h, true);
        var be = site.station;
        var worker = site.worker;
        var level = h.getLevel();
        var inv = be.inventory();
        var pylon = inv.getStackInSlot(2).getItem();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(worker.getBlockY() == site.foot.getY() + 3
                && !worker.floating() && worker.inventory().countItem(pylon) == 1, "Did not ascend with the last pylon"))
                .thenExecute(() -> {
                    be.energy().setEnergy(0);
                    // 護衛が上にいる間に返却先を埋め、帰還中に再読み込みする。
                    inv.setStackInSlot(2, new ItemStack(pylon, 64));
                    for (int slot = 3; slot < inv.getSlots(); slot++) inv.setStackInSlot(slot, new ItemStack(Blocks.STONE, 64));
                    h.assertTrue(be.pause(), "Could not call the worker back");
                    be.load(be.saveWithoutMetadata());
                }).thenWaitUntil(() -> h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.BLOCKED
                        && worker.blockPosition().equals(be.shaft()), "Did not wait at the full return point"))
                .thenExecute(() -> {
                    h.assertTrue(worker.inventory().countItem(pylon) == 1 && inv.getStackInSlot(2).getCount() == 64
                            && level.isEmptyBlock(site.foot.above(3)), "Lost, placed or duplicated a pylon during recall");
                    inv.extractItem(2, 1, false);
                }).thenWaitUntil(() -> h.assertTrue(be.paused(), "Did not finish returning after a space opened"))
                .thenExecute(() -> {
                    h.assertTrue(inv.getStackInSlot(2).getCount() == 64 && worker.inventory().countItem(pylon) == 0
                            && worker.constructionStation() == null && be.layer() == 3 && be.ownsFloor(be.landing().below()),
                            "Paused job lost its floor or did not return the last part");
                    be.cancel();
                }).thenWaitUntil(() -> h.assertTrue(!be.active(), "Could not cancel a paused job")).thenSucceed();
    }

    /** 創世炉の手前の枠1個とその上の柱3段を、ドローンなしで組み上げる。 */
    @GameTest(template = "huge", batch = "construction_workers", timeoutTicks = 800)
    public static void survivalGuardBuildsUpTheShaftAndClearsEachFloor(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var level = h.getLevel();
        var site = site(h, false);
        var be = site.station;
        var inventory = be.inventory();
        var worker = site.worker;
        var plan = site.plan;
        var foot = site.foot;
        var built = new BitSet();
        var floors = new BitSet();
        var scaffold = SinguloBlocks.CONSTRUCTION_SCAFFOLD.get();
        var marker = plan.controller.north().west();
        h.onEachTick(new Runnable() {
            boolean assigned, flew;

            @Override
            public void run() {
                assigned |= be.getBlockPos().equals(worker.constructionStation());
                flew |= worker.floating() && worker.getY() > foot.getY() + 1;
                for (int y = 0; y < 4; y++) {
                    if (y < 3 && level.getBlockState(marker.above(y)).is(scaffold)
                            && (y == 0 || level.isEmptyBlock(marker.above(y - 1)))) {
                        h.assertTrue(plan.matches(level, foot.above(y)), "Floor appeared before its frame or pylon");
                        floors.set(y);
                    }
                    if (built.get(y) || !plan.matches(level, foot.above(y))) continue;
                    h.assertTrue(assigned && built.cardinality() == y, "Builder skipped a layer or bypassed the assigned guard");
                    h.assertTrue(y == 0 || floors.get(y - 1), "Did not retire the preceding floor before working on layer " + y);
                    if (y > 1) h.assertTrue(flew, "Guard placed upper pylons without using the lift");
                    built.set(y);
                }
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(built.cardinality() == 4 && be.status() == ConstructionStationBlockEntity.Status.FINISHED,
                    "Incomplete column " + built + ", floors " + floors + ", layer " + be.layer() + ", " + be.status()
                            + ", guard " + worker.position() + ", job " + be.instruction(worker));
            h.assertTrue(worker.constructionStation() == null && !worker.floating() && worker.getY() < foot.getY() + 0.5,
                    "Guard did not return safely");
            h.assertTrue(Blueprints.formedSize(level, plan.controller, plan.kind) == 7, "Finished engine is not formed");
            for (var p : BlockPos.betweenClosed(plan.low, plan.high)) {
                h.assertFalse(level.getBlockState(p).is(scaffold), "Left a scaffold at " + p);
            }
            h.assertTrue(inventory.getStackInSlot(1).getCount() == 1 && inventory.getStackInSlot(2).getCount() == 1,
                    "Consumed the wrong amount of material");
            h.assertTrue(site.initialEnergy - be.energy().getEnergyStored() == 4 * ConstructionStationBlockEntity.COST,
                    "Wrong cost for four hand-carried parts");
            h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Dropped materials at the site");
        });
    }

    static CargoDrone cargoDrone(GameTestHelper h, UUID owner) {
        var level = h.getLevel();
        BlockPos base = new BlockPos(10, 1, 2);
        h.setBlock(base, SinguloBlocks.DRONE_STATION.get());
        DroneStationBlockEntity station = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, base);
        var home = station.getBlockPos();
        var drone = CargoDrone.spawn(level, home, 0, DroneKind.ROTOR, DroneStationBlockEntity.hover(home, 0), false);
        h.assertTrue(drone != null, "Drone could not spawn");
        var net = DroneNetwork.get(level);
        TestScope.of(h).defer(() -> {
            var f = net.flightOf(home, 0);
            if (f != null) net.remove(f);
            drone.discard();
        });
        var saved = station.saveWithoutMetadata();
        saved.putUUID("drone0", drone.getUUID());
        station.load(saved);
        station.setOwner(owner);
        return drone;
    }

    /** 4段目だけが残る工事。ドローンが実際に上の床に着いてから、護衛がそこで受け取る。 */
    @GameTest(template = "huge", batch = "construction_workers", timeoutTicks = 400)
    public static void guardCollectsAirliftedPartsAtUpperLanding(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var level = h.getLevel();
        var site = site(h, true);
        var be = site.station;
        var drone = cargoDrone(h, site.owner);
        h.onEachTick(new Runnable() {
            boolean landed, received;

            @Override
            public void run() {
                if (be.layer() == 3 && drone.docked() && drone.crateTier() != 0
                        && drone.position().distanceToSqr(Vec3.atBottomCenterOf(be.landing())) < 0.01) landed = true;
                var step = be.instruction(site.worker);
                if (step != null && step.action() == ConstructionStationBlockEntity.Action.PICKUP) {
                    h.assertTrue(landed && step.stand().equals(be.landing()), "Worker fetched the cargo before the drone landed: "
                            + step + ", drone " + drone.position() + " toward " + drone.diagnosticGoal() + ", landed " + landed
                            + ", layer " + be.layer() + ", blocked " + drone.diagnosticStuck());
                    received = true;
                }
                if (be.status() != ConstructionStationBlockEntity.Status.FINISHED || !drone.idle()) return;
                h.assertTrue(received && site.plan.matches(level, site.foot.above(3)), "No handover at the top landing");
                h.assertTrue(be.inventory().getStackInSlot(2).getCount() == 3, "Airlift changed the number of parts used");
                h.assertTrue(site.initialEnergy - be.energy().getEnergyStored() == 1_000 + ConstructionStationBlockEntity.COST,
                        "Expected one flight and one placement");
                h.succeed();
            }
        });
    }
}
