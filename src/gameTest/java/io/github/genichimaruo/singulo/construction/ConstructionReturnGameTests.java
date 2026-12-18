package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Action;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** 1段目の部品9個を実際に払い出す。同じ品の私物は発注前から護衛に持たせておく。 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionReturnGameTests {
    private static final int PERSONAL = 7;
    private static final BlockPos STORE = STATION.east();

    private record Site(ConstructionStationBlockEntity station, RuinAndroid worker, ConstructionPlan plan,
                        BarrelBlockEntity barrel, Block frame, Block core) {
        int local(Block block) {
            int count = 0;
            var inv = station.inventory();
            for (int i = 1; i < inv.getSlots(); i++) {
                var stack = inv.getStackInSlot(i);
                if (stack.is(block.asItem())) count += stack.getCount();
            }
            return count;
        }

        int placed(GameTestHelper h, Block block) {
            return (int) plan.parts(0).stream().filter(p -> plan.part(p).is(block) && plan.matches(h.getLevel(), p)).count();
        }

        void reload(GameTestHelper h) {
            var registries = h.getLevel().registryAccess();
            station.load(station.saveWithoutMetadata());
            worker.load(worker.saveWithoutId(new CompoundTag()));
        }

        void checkWorker(GameTestHelper h) {
            h.assertTrue(worker.isAlive() && worker.constructionCargo().isEmpty()
                    && worker.inventory().countItem(frame.asItem()) == PERSONAL && worker.inventory().countItem(core.asItem()) == 0,
                    "Cargo became personal or personal items were returned");
            h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Cargo dropped on the ground");
        }

        void checkOrigins(GameTestHelper h) {
            checkWorker(h);
            int used = placed(h, frame);
            h.assertTrue(local(frame) == Math.max(0, 2 - used) && barrel.countItem(frame.asItem()) == 6 - Math.max(0, used - 2)
                    && local(core) == 0 && barrel.countItem(core.asItem()) == 1 - placed(h, core),
                    "Did not return exactly the uninstalled parts to their original stores");
        }
    }

    private static Site site(GameTestHelper h) {
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        // Keep the idle guard on the fixture until recruitment. The shared GameTest world
        // can have lower terrain immediately north of this raised platform.
        for (var p : BlockPos.betweenClosed(0, 1, 0, 14, 2, 0)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xBACC, h.absolutePos(STATION).asLong());
        var worker = guard(h, owner);
        var frame = SinguloBlocks.SIMPLE.get("genesis_frame").get();
        var core = SinguloBlocks.GENESIS_CORE.get();
        worker.inventory().setItem(worker.carrySlots()[0], new ItemStack(frame, PERSONAL));
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity station = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        station.setOwner(owner);
        h.setBlock(STORE, Blocks.BARREL);
        BarrelBlockEntity barrel = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STORE);
        barrel.setItem(0, new ItemStack(frame, 6));
        barrel.setItem(1, new ItemStack(core));
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), Blueprints.Kind.GENESIS_ENGINE.id());
        station.inventory().setStackInSlot(0, card);
        station.inventory().setStackInSlot(1, new ItemStack(frame, 2));
        station.energy().receiveEnergy(10_000, false);
        h.assertTrue(station.start(), "Station rejected start");
        return new Site(station, worker, new ConstructionPlan(station.getBlockPos(), Direction.SOUTH, card), barrel, frame, core);
    }

    @GameTest(template = "huge", batch = "construction_return", timeoutTicks = 300)
    public static void cancelReturnsTheUnusedBatchEvenWhenTrappedAfterReload(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var s = site(h);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(s.placed(h, s.frame) > 0 && !s.worker.constructionCargo().isEmpty(),
                "Guard did not partially consume a batch")).thenExecute(() -> {
            var cell = STATION.east(4).north();
            for (var side : Direction.Plane.HORIZONTAL) {
                h.setBlock(cell.relative(side), Blocks.STONE);
                h.setBlock(cell.relative(side).above(), Blocks.STONE);
            }
            s.worker.getNavigation().stop();
            s.worker.moveTo(Vec3.atBottomCenterOf(h.absolutePos(cell)));
            s.worker.setDeltaMovement(Vec3.ZERO);
            s.reload(h);
            s.station.cancel();
            s.station.cancel();
            s.checkOrigins(h);
            s.reload(h);
        }).thenWaitUntil(() -> h.assertTrue(!s.station.active() && s.worker.constructionStation() == null,
                "Could not cancel with no path to the entrance")).thenExecute(() -> s.checkOrigins(h)).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_return", timeoutTicks = 300)
    public static void cancelDuringFullPauseDeliversToOwnerOnlyOnce(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var s = site(h);
        var owner = TestScope.loggedInPlayer(h, s.worker.owner(), "return_owner");
        owner.setGameMode(GameType.SURVIVAL);
        owner.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(12, 1, 1))));
        // テスト用の埋め込み接続はサーバーの通信ループにいない。通常は接続側が doTick で
        // PlayerTickEvent.Post を発火し、40tickごとに保留品を受け取る。
        h.onEachTick(owner::doTick);
        var inv = owner.getInventory();
        for (int i = 0; i < inv.items.size(); i++) inv.setItem(i, new ItemStack(Blocks.DIRT, 64));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(s.barrel.isEmpty() && s.local(s.frame) == 0,
                "Did not pick up the batch")).thenExecute(() -> {
            for (int i = 1; i < s.station.inventory().getSlots(); i++) {
                s.station.inventory().setStackInSlot(i, new ItemStack(Blocks.STONE, 64));
            }
            for (int i = 0; i < s.barrel.getContainerSize(); i++) s.barrel.setItem(i, new ItemStack(Blocks.DIRT, 64));
            h.assertTrue(s.station.pause() && !s.worker.constructionCargo().isEmpty(), "Pause did not wait for space");
            s.reload(h);
            s.station.cancel();
            s.checkWorker(h);
            s.reload(h);
            s.station.cancel();
            s.station.recoverCargo(s.worker);
        }).thenWaitUntil(() -> h.assertTrue(!s.station.active(), "Full stores prevented cancellation"))
                .thenExecute(() -> {
                    s.checkWorker(h);
                    h.assertTrue(inv.countItem(Blocks.DIRT.asItem()) == inv.items.size() * 64, "Overwrote the owner's items");
                    inv.clearContent();
                }).thenWaitUntil(() -> h.assertTrue(inv.countItem(s.frame.asItem()) == 8 && inv.countItem(s.core.asItem()) == 1,
                        "Missing return at player tick " + owner.tickCount + ", frames=" + inv.countItem(s.frame.asItem())
                                + ", cores=" + inv.countItem(s.core.asItem())))
                .thenIdle(40).thenExecute(() -> {
                    h.assertTrue(inv.countItem(s.frame.asItem()) == 8 && inv.countItem(s.core.asItem()) == 1, "Delivered twice");
                    s.checkWorker(h);
                }).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_return", timeoutTicks = 200)
    public static void cancelDuringPickupStopsTheRestOfTheOrder(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var s = site(h);
        boolean[] interrupted = {false};
        int[] barrelClicks = {0};
        String[] lastBarrelAction = {"not observed"};
        Consumer<PlayerInteractEvent.RightClickBlock> stop = event -> {
            if (interrupted[0] || !event.getPos().equals(s.barrel.getBlockPos()) || event.getLevel() != h.getLevel()) return;
            var step = s.station.instruction(s.worker);
            barrelClicks[0]++;
            lastBarrelAction[0] = step == null ? "no instruction" : step.toString();
            if (step != null && step.action() == Action.PICKUP) {
                interrupted[0] = true;
                s.station.cancel();
            }
        };
        MinecraftForge.EVENT_BUS.addListener(stop);
        TestScope.of(h).defer(() -> MinecraftForge.EVENT_BUS.unregister(stop));
        h.succeedWhen(() -> {
            h.assertTrue(interrupted[0] && !s.station.active(), "Did not interrupt a pickup"
                    + "; interrupted=" + interrupted[0] + ", active=" + s.station.active()
                    + ", status=" + s.station.status() + ", barrelClicks=" + barrelClicks[0]
                    + ", lastBarrelInstruction=" + lastBarrelAction[0]
                    + ", worker=" + s.worker.blockPosition() + ", station=" + s.station.getBlockPos()
                    + ", assignedStation=" + s.worker.constructionStation() + ", onGround=" + s.worker.onGround()
                    + ", cargoEmpty=" + s.worker.constructionCargo().isEmpty()
                    + ", barrelFrames=" + s.barrel.countItem(s.frame.asItem())
                    + ", localFrames=" + s.local(s.frame) + ", FE=" + s.station.energy().getEnergyStored());
            s.checkOrigins(h);
        });
    }

    @GameTest(template = "huge", batch = "construction_return", timeoutTicks = 300)
    public static void cancelDuringRejectedPlacementReturnsTheReservedPart(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var s = site(h);
        boolean[] interrupted = {false};
        Consumer<BlockEvent.EntityPlaceEvent> stop = event -> {
            if (event.getLevel() != h.getLevel() || !s.plan.parts(0).contains(event.getPos())) return;
            interrupted[0] = true;
            s.station.cancel();
            event.setCanceled(true);
        };
        MinecraftForge.EVENT_BUS.addListener(stop);
        TestScope.of(h).defer(() -> MinecraftForge.EVENT_BUS.unregister(stop));
        h.succeedWhen(() -> {
            h.assertTrue(interrupted[0] && !s.station.active() && s.placed(h, s.frame) + s.placed(h, s.core) == 0,
                    "Rejected placement was committed");
            s.checkOrigins(h);
        });
    }

    @GameTest(template = "huge", batch = "construction_return", timeoutTicks = 200)
    public static void cancelInsideReturnNeverWritesToReplacedStorage(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var s = site(h);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(s.barrel.isEmpty() && s.local(s.frame) == 0,
                "Did not collect the parts")).thenExecute(() -> {
            Consumer<PlayerInteractEvent.RightClickBlock> swap = event -> {
                if (event.getLevel() != h.getLevel() || !event.getPos().equals(s.barrel.getBlockPos())) return;
                h.setBlock(STORE, Blocks.STONE);
                s.station.cancel();
            };
            MinecraftForge.EVENT_BUS.addListener(swap);
            try {
                h.assertTrue(s.station.pause(), "Did not start recall");
            } finally {
                MinecraftForge.EVENT_BUS.unregister(swap);
            }
            h.assertTrue(s.barrel.isRemoved() && s.barrel.isEmpty() && s.local(s.frame) == 8 && s.local(s.core) == 1,
                    "Returned cargo to a disconnected handler");
            s.checkWorker(h);
        }).thenWaitUntil(() -> h.assertTrue(!s.station.active(), "Nested cancel was lost")).thenSucceed();
    }
}
