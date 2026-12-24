package io.github.genichimaruo.singulo.fabric;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import team.reborn.energy.api.EnergyStorage;

public final class PenroseIgnitionGameTests implements FabricGameTest,ModInitializer {
    @Override public void onInitialize(){ PenroseIgnition.registerIsolated(); }
    // The original 15-cube keeps all three diameter-13 rings inside the test bounds.
    private static BlockPos build(GameTestHelper h) {
        var level = h.getLevel();
        var home = h.absolutePos(new BlockPos(7, 2, 7));
        var layout = PenroseIgnition.reactorLayout(home);
        h.assertTrue(layout.size() == 138 && layout.values().stream().filter(r -> r == PenroseIgnition.Role.GYRO).count() == 6
                && layout.values().stream().filter(r -> r == PenroseIgnition.Role.STABILIZER).count() == 12, "Original ring roles changed");
        level.setBlockAndUpdate(home, PenroseIgnition.CONTROLLER.defaultBlockState());
        layout.forEach((p, role) -> level.setBlockAndUpdate(p, PenroseIgnition.PARTS.get(role).defaultBlockState()));
        return home;
    }

    private static PenroseIgnition reload(GameTestHelper h, BlockPos home, CompoundTag saved) {
        var level = h.getLevel();
        level.removeBlockEntity(home);
        var restored = (PenroseIgnition) PenroseIgnition.CONTROLLER.newBlockEntity(home, level.getBlockState(home));
        level.setBlockEntity(restored);
        restored.loadWithComponents(saved, level.registryAccess());
        return restored;
    }

    private static void supplyPellets(GameTestHelper h, BlockPos home, int count) {
        var fuel = ItemStorage.SIDED.find(h.getLevel(), home, Direction.UP);
        var pellets = ItemVariant.of(PelletPress.pellet());
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(fuel.insert(ItemVariant.of(Items.COAL), 1, tx) == 0
                    && fuel.insert(pellets, count, tx) == count && fuel.extract(pellets, 1, tx) == 0,
                    "Fuel must accept only genuine mass pellets and prevent automation extracting them");
        }
        h.assertTrue(((PenroseIgnition) h.getLevel().getBlockEntity(home)).slot(1).isEmpty(), "Simulated fuel was retained");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(fuel.insert(pellets, count, tx) == count, "Pellet insertion failed");
            tx.commit();
        }
    }

    @GameTest(template="singulo:huge",timeoutTicks=6800)
    public void formedAndPaidPenroseProducesOriginalHawkingCondensate(GameTestHelper h){
        var level=h.getLevel();
        var home=build(h);
        var ref=new AtomicReference<>((PenroseIgnition)level.getBlockEntity(home));
        var obstruction=home.above(5).east();
        level.setBlockAndUpdate(obstruction,Blocks.GLASS.defaultBlockState());
        h.assertTrue(ref.get().insert(0,new ItemStack(PenroseIgnition.SEED))
                && ref.get().insert(3,new ItemStack(HawkingAssembly.COLLECTOR)),"Authentic seed and collector slots unavailable");
        long[] paid={0};boolean[] funding={false};
        h.onEachTick(()->{
            if(!funding[0] || paid[0]==50_000_000_000L)return;
            var port=EnergyStorage.SIDED.find(level,home,Direction.DOWN);
            try(var tx=Transaction.openOuter()){
                long got=port.insert(500_000_000L,tx);
                h.assertTrue(got==500_000_000L,"Original long charge rejected");
                tx.commit();paid[0]+=got;
            }
        });
        h.startSequence().thenIdle(45).thenExecute(()->{
            h.assertTrue(ref.get().state()==PenroseIgnition.State.UNFORMED && !ref.get().ignite(),"Blocked vacuum cannot ignite");
            level.setBlockAndUpdate(obstruction,Blocks.AIR.defaultBlockState());
        }).thenWaitUntil(()->h.assertTrue(ref.get().state()==PenroseIgnition.State.DORMANT,"Original ring did not form"))
        .thenExecute(()->h.assertTrue(ref.get().ignite(),"Formed dormant reactor did not accept ignition"))
        .thenIdle(205).thenExecute(()->{
            h.assertTrue(ref.get().state()==PenroseIgnition.State.DORMANT && ref.get().slot(0).is(PenroseIgnition.SEED),"Unfunded start lost seed");
            h.assertTrue(ref.get().ignite(),"Timeout must allow a new attempt");
            funding[0]=true;
        }).thenIdle(150).thenExecute(()->{
            h.assertTrue(paid[0]==50_000_000_000L && ref.get().state()==PenroseIgnition.State.IGNITING
                    && ref.get().slot(0).is(PenroseIgnition.SEED),"Paid start did not wait its original sequence");
        }).thenWaitUntil(()->h.assertTrue(ref.get().state()==PenroseIgnition.State.RUNNING,"Original paid ignition never completed"))
        .thenExecute(()->h.assertTrue(ref.get().mass()>499 && ref.get().mass()<=500 && ref.get().slot(0).isEmpty()
                && ref.get().slot(5).isEmpty(),"Original mass or seed consumption changed"))
        .thenIdle(3000).thenExecute(()->{
            var before=ref.get();
            int ticks=before.hawking();
            double mass=before.mass();
            var tag=before.saveWithoutMetadata(level.registryAccess());
            var after=reload(h, home, tag);
            ref.set(after);
            h.assertTrue(ticks>0 && ticks<6000 && after.hawking()==ticks && after.mass()==mass
                    && after.slot(3).is(HawkingAssembly.COLLECTOR) && after.slot(5).isEmpty(),"Original timer or collector failed persistence");
        }).thenWaitUntil(()->h.assertTrue(ref.get().slot(5).is(PenroseIgnition.CONDENSATE),"No authentic condensate after full in-band cycle"))
        .thenExecute(()->h.assertTrue(ref.get().slot(5).getCount()==1 && ref.get().mass()>=150 && ref.get().mass()<=500
                && ref.get().hawking()==0,"One eligible full cycle must make exactly one condensate")).thenSucceed();
    }

    @GameTest(template = "singulo:huge", timeoutTicks = 690)
    public void paidPenroseFeedsAndExportsAcrossReload(GameTestHelper h) {
        var level = h.getLevel();
        var home = build(h);
        var ref = new AtomicReference<>((PenroseIgnition) level.getBlockEntity(home));
        h.assertTrue(ref.get().insert(0, new ItemStack(PenroseIgnition.SEED)), "Seed rejected");
        supplyPellets(h, home, 3);
        long perPellet = 1_143_819_168L; // 20 GFE × (1 − sqrt(8/9)), rounded once per pellet.
        long remainder = 2 * perPellet - 2_100_000_000L;

        h.startSequence().thenWaitUntil(() -> h.assertTrue(ref.get().state() == PenroseIgnition.State.DORMANT, "Not formed"))
        .thenExecute(() -> {
            h.assertTrue(ref.get().ignite(), "Cannot start ignition");
            var port = EnergyStorage.SIDED.find(level, home, Direction.NORTH);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(port.insert(5_000_000_000L, tx) == 5_000_000_000L && port.extract(Long.MAX_VALUE, tx) == 0,
                        "Ignition FE must not be retrievable as production");
                tx.commit();
            }
            ref.set(reload(h, home, ref.get().saveWithoutMetadata(level.registryAccess())));
            h.assertTrue(ref.get().state() == PenroseIgnition.State.DORMANT && ref.get().slot(0).is(PenroseIgnition.SEED)
                    && ref.get().slot(1).getCount() == 3, "Interrupted ignition must stop with seed and fuel intact");
        }).thenIdle(3).thenExecute(() -> {
            h.assertTrue(ref.get().ignite(), "Cannot retry ignition");
            var port = EnergyStorage.SIDED.find(level, home, Direction.NORTH);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(port.insert(Long.MAX_VALUE, tx) == 50_000_000_000L, "Retry credited obsolete ignition charge");
                tx.commit();
            }
        }).thenWaitUntil(() -> h.assertTrue(ref.get().state() == PenroseIgnition.State.RUNNING, "No live core"))
        .thenIdle(80).thenExecute(() -> {
            var core = ref.get();
            h.assertTrue(core.mass() > 480 && core.mass() < 500 && core.slot(1).getCount() == 3 && core.slot(0).isEmpty(),
                    "New core failed to protect the harvest ceiling");
            core.toggleHarvestMode();
            core.setFeedInterval(60);
        }).thenIdle(55).thenExecute(() -> h.assertTrue(ref.get().slot(1).getCount() == 3, "Ignored 60-tick feed interval"))
        .thenWaitUntil(() -> h.assertTrue(ref.get().slot(1).getCount() == 1, "Two paid pellets never fed"))
        .thenExecute(() -> {
            var north = EnergyStorage.SIDED.find(level, home, Direction.NORTH);
            var west = EnergyStorage.SIDED.find(level, home, Direction.WEST);
            h.assertTrue(north.getAmount() == 2 * perPellet && north.getCapacity() == 40_000_000_000L
                    && ref.get().mass() > 499 && ref.get().mass() < 500, "Incorrect mass growth or zero-spin yield");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(north.extract(Long.MAX_VALUE, tx) == 2_100_000_000L, "Output probe exceeded the tick limit");
            }
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(north.insert(100, tx) == 0 && north.extract(1_000_000_000L, tx) == 1_000_000_000L
                        && west.extract(Long.MAX_VALUE, tx) == 1_100_000_000L && north.extract(1, tx) == 0,
                        "Push/pull budget was not shared or rollback consumed it");
                tx.commit();
            }
            h.assertTrue(north.getAmount() == remainder, "Output debited twice");
        }).thenIdle(2).thenExecute(() -> {
            var saved = ref.get().saveWithoutMetadata(level.registryAccess());
            h.assertTrue(saved.getLong("buffer") == remainder && !saved.getBoolean("harvest_mode")
                    && saved.getInt("feed_interval") == 60, "Missing paid buffer or mode");
            ref.set(reload(h, home, saved));
            level.setBlockAndUpdate(home.east(), SinguloFabric.SMES_MODULE.defaultBlockState().setValue(SmesBlock.FACING, Direction.EAST));
        }).thenIdle(10).thenExecute(() -> {
            var sink = EnergyStorage.SIDED.find(level, home.east(), Direction.WEST);
            h.assertTrue(sink.getAmount() == remainder && ref.get().slot(1).getCount() == 1, "SMES did not receive the exact residual FE");
        }).thenIdle(70).thenExecute(() -> {
            var sink = EnergyStorage.SIDED.find(level, home.east(), Direction.WEST);
            var source = EnergyStorage.SIDED.find(level, home, Direction.EAST);
            h.assertTrue(ref.get().slot(1).isEmpty() && sink.getAmount() == remainder + perPellet && source.getAmount() == 0,
                    "Resumed controller failed to send exactly one more pellet to real SMES");
        }).thenSucceed();
    }

    @GameTest(template = "singulo:huge", timeoutTicks = 220)
    public void penroseSpinAndFuelPauseWithBrokenRing(GameTestHelper h) {
        var level = h.getLevel();
        var home = build(h);
        var core = (PenroseIgnition) level.getBlockEntity(home);
        supplyPellets(h, home, 2);
        // Explicit running-state fixture. The paid ignition test covers entry into this state.
        var saved = core.saveWithoutMetadata(level.registryAccess());
        saved.putString("state", "RUNNING");
        // One pellet fits below the 480 ceiling. A second would raise the mass above it.
        saved.putDouble("mass", 474);
        saved.putLong("buffer", 450_000_000L);
        var missing = home.above(11);
        level.setBlockAndUpdate(missing, Blocks.AIR.defaultBlockState());
        var paused = reload(h, home, saved);
        paused.setSpinTargetIndex(1);
        var ref = new AtomicReference<>(paused);
        h.startSequence().thenIdle(55).thenExecute(() -> {
            var tag = paused.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(paused.slot(1).getCount() == 2 && paused.mass() < 474 && tag.getLong("buffer") == 450_000_000L
                    && tag.getDouble("spin") == 0, "Broken rings must only evaporate the core");
            level.setBlockAndUpdate(missing, PenroseIgnition.PARTS.get(PenroseIgnition.Role.GYRO).defaultBlockState());
        }).thenWaitUntil(() -> h.assertTrue(paused.saveWithoutMetadata(level.registryAccess()).getLong("buffer") == 250_000_000L,
                "First spin increment did not debit 200 MFE"))
        .thenExecute(() -> {
            var tag = paused.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(tag.getDouble("spin") == 200_000_000L / (paused.mass() * 1.2e8)
                    && tag.getInt("spin_target") == 1, "Incorrect spin work or target");
            ref.set(reload(h, home, tag));
        }).thenIdle(4).thenExecute(() -> {
            var tag = ref.get().saveWithoutMetadata(level.registryAccess());
            h.assertTrue(tag.getLong("buffer") == 0 && tag.getDouble("spin") > 0.0079 && tag.getDouble("spin") < 0.0081,
                    "Resumed spin lost or repeated work");
        }).thenIdle(105).thenExecute(() -> {
            var tag = ref.get().saveWithoutMetadata(level.registryAccess());
            h.assertTrue(ref.get().slot(1).getCount() == 1 && ref.get().mass() > 477 && ref.get().mass() <= 480
                    && tag.getDouble("spin") > 0.0278 && tag.getDouble("spin") < 0.0281 && tag.getLong("buffer") == 0,
                    "Automatic harvest must feed once below 476, then stop and spend only its yield on spin");
        }).thenSucceed();
    }

    @GameTest(template = "singulo:huge", timeoutTicks = 150)
    public void penroseAutomaticFeedCapsMassAndStoredEnergy(GameTestHelper h) {
        var level = h.getLevel();
        var home = build(h);
        var core = (PenroseIgnition) level.getBlockEntity(home);
        supplyPellets(h, home, 3);
        // Fixture at the mass cap. Automatic injection slows to 3% only after the buffer fills.
        var saved = core.saveWithoutMetadata(level.registryAccess());
        saved.putString("state", "RUNNING");
        saved.putDouble("mass", 5_000);
        saved.putBoolean("harvest_mode", false);
        saved.putLong("buffer", 39_000_000_000L);
        var live = reload(h, home, saved);
        var port = EnergyStorage.SIDED.find(level, home, Direction.NORTH);
        h.startSequence().thenIdle(8).thenExecute(() -> {
            h.assertTrue(live.slot(1).getCount() == 2 && live.mass() <= 5_000 && port.getAmount() == 40_000_000_000L,
                    "First pellet exceeded mass or storage ceiling");
        // Evaporation puts the fourth accrual just below one pellet. The fifth leaves
        // about 0.25 in the accumulator, so minimum feed reaches one again near tick 106.
        }).thenIdle(92).thenExecute(() -> {
            h.assertTrue(live.slot(1).getCount() == 2, "Full storage failed to throttle automatic feed");
        }).thenIdle(12).thenExecute(() -> {
            h.assertTrue(live.slot(1).getCount() == 1 && live.mass() <= 5_000 && port.getAmount() == 40_000_000_000L,
                    "Minimum feed or saturation changed");
            var ending = live.saveWithoutMetadata(level.registryAccess());
            ending.putDouble("mass", 100);
            ending.putDouble("spin", 0.5);
            reload(h, home, ending);
        }).thenIdle(2).thenExecute(() -> {
            var stopped = (PenroseIgnition) level.getBlockEntity(home);
            var tag = stopped.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(stopped.state() == PenroseIgnition.State.DORMANT && stopped.mass() == 0
                    && tag.getDouble("spin") == 0 && tag.getLong("buffer") == 0 && stopped.slot(1).getCount() == 1
                    && !port.supportsExtraction(), "Evaporated core retained energy or a stale output port");
        }).thenSucceed();
    }

    // Supplied running-state fixture, one eligible tick before original Hawking production.
    @GameTest(template = "singulo:huge", timeoutTicks = 1260)
    public void condensateFillsAndRelocatesOneVesselWithoutMovingTheReactor(GameTestHelper h) {
        var level = h.getLevel();
        var home = build(h);
        var from = home.offset(2, 0, 2);
        var to = home.offset(-2, 0, 2);
        var reactor = (PenroseIgnition) level.getBlockEntity(home);
        var inlet = ItemStorage.SIDED.find(level, home, Direction.NORTH);
        var collector = ItemVariant.of(HawkingAssembly.COLLECTOR);
        var seed = ItemVariant.of(PenroseIgnition.SEED);
        var condensate = ItemVariant.of(PenroseIgnition.CONDENSATE);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(inlet.insert(seed, 2, tx) == 1 && inlet.insert(collector, 9, tx) == 8
                    && inlet.extract(seed, 1, tx) == 0 && inlet.extract(collector, 1, tx) == 0
                    && inlet.insert(condensate, 1, tx) == 0, "Original slot limits or directions changed");
        }
        h.assertTrue(reactor.slot(0).isEmpty() && reactor.slot(3).isEmpty(), "Simulated attachments were retained");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(inlet.insert(collector, 1, tx) == 1, "Collector was rejected");
            tx.commit();
        }
        supplyPellets(h, home, 2);
        var running = reactor.saveWithoutMetadata(level.registryAccess());
        running.putString("state", "RUNNING");
        running.putBoolean("ignited_before", true);
        running.putDouble("mass", 490);
        running.putDouble("spin", 0.5);
        running.putLong("buffer", 2_345_678_901L);
        running.putInt("hawking", PenroseIgnition.HAWKING_TICKS - 1);
        var core = reload(h, home, running);
        level.setBlockAndUpdate(from, VesselAssembly.ENCAPSULATOR.defaultBlockState());
        level.setBlockAndUpdate(to.below(), Blocks.STONE.defaultBlockState());
        var station = (ProcessingMachine) level.getBlockEntity(from);
        var inv = station.inventory();
        int[] paidTicks = {0};
        boolean[] working = {false};
        int residue = 123_456;
        h.onEachTick(() -> {
            if (!working[0] || paidTicks[0] >= 1200) return;
            long amount = 200_000L + (paidTicks[0] == 0 ? residue : 0);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(station.energy().insert(amount, tx) == amount, "Encapsulator rejected work budget");
                tx.commit();
                paidTicks[0]++;
            }
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(core.slot(5).is(PenroseIgnition.CONDENSATE),
                "No real Hawking output"))
        .thenExecute(() -> {
            var before = core.saveWithoutMetadata(level.registryAccess());
            var source = ItemStorage.SIDED.find(level, home, Direction.DOWN);
            var target = ItemStorage.SIDED.find(level, from, Direction.UP);
            for (int i = 0; i < 6; i++) inv.setItem(i, new ItemStack(Items.STONE, 64));
            h.assertTrue(StorageUtil.move(source, target, condensate::equals, 1, null) == 0
                    && before.equals(core.saveWithoutMetadata(level.registryAccess())), "Full receiver lost condensate");
            inv.clearContent();
            inv.setItem(0, new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("empty_black_hole_vessel"))));
            inv.setItem(2, new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("exotic_matter")), 2));
            var ready = station.saveWithoutMetadata(level.registryAccess());
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(StorageUtil.move(source, target, condensate::equals, 1, tx) == 1, "Probe failed");
            }
            h.assertTrue(before.equals(core.saveWithoutMetadata(level.registryAccess()))
                    && ready.equals(station.saveWithoutMetadata(level.registryAccess())), "Transfer rollback changed NBT");
            h.assertTrue(StorageUtil.move(source, target, condensate::equals, 2, null) == 1 && core.slot(5).isEmpty()
                    && inv.getItem(1).is(PenroseIgnition.CONDENSATE), "Expected exactly one condensate in slot 1");
            working[0] = true;
        }).thenWaitUntil(() -> h.assertTrue(inv.getItem(station.outputSlot()).is(VesselAssembly.FILLED_VESSEL),
                "The actual Encapsulator recipe did not finish"))
        .thenExecute(() -> {
            h.assertTrue(paidTicks[0] == 1200 && station.energy().getAmount() == residue && station.progress() == 0
                    && inv.getItem(station.outputSlot()).getCount() == 1
                    && inv.getItem(0).isEmpty() && inv.getItem(1).isEmpty() && inv.getItem(2).isEmpty(),
                    "Expected one vessel for 240 MFE and the exact original ingredients");
            var original = core.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(original.getLong("buffer") == 2_345_678_901L && original.getDouble("spin") == 0.5
                    && core.slot(1).getCount() == 2 && core.slot(3).is(HawkingAssembly.COLLECTOR),
                    "Harvesting disturbed running reactor reserves");
            relocate(h, home, from, to, station, residue);
            h.assertTrue(original.equals(core.saveWithoutMetadata(level.registryAccess())), "Relocation changed reactor NBT");
            var restored = reload(h, home, original);
            h.assertTrue(original.equals(restored.saveWithoutMetadata(level.registryAccess())),
                    "Reactor lost its mass, spin, inventory, FE or collector timer on reload");
        }).thenSucceed();
    }

    private static UseOnContext click(ServerPlayer player, BlockPos pos) {
        return new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    private static void relocate(GameTestHelper h, BlockPos home, BlockPos from, BlockPos to,
                                 ProcessingMachine station, int residue) {
        var level = h.getLevel();
        var player = h.makeMockServerPlayerInLevel();
        var oldPort = ItemStorage.SIDED.find(level, from, Direction.DOWN);
        var filled = ItemVariant.of(VesselAssembly.FILLED_VESSEL);
        try {
            player.setGameMode(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(home.south(2)));
            var wrench = new ItemStack(VesselAssembly.RELOCATION_WRENCH);
            player.setItemInHand(InteractionHand.MAIN_HAND, wrench);
            player.setShiftKeyDown(true);
            h.assertTrue(wrench.useOn(click(player, home)) == InteractionResult.PASS,
                    "Wrench must never pack the Penrose controller");
            var bag = player.getInventory();
            int free = bag.getFreeSlot();
            h.assertTrue(free >= 0, "Missing test inventory slot");
            while (bag.getFreeSlot() >= 0) bag.setItem(bag.getFreeSlot(), new ItemStack(Items.STONE, 64));
            var before = station.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(wrench.useOn(click(player, from)) == InteractionResult.FAIL && level.getBlockEntity(from) == station
                    && before.equals(station.saveWithoutMetadata(level.registryAccess())), "Full inventory lost the station");
            bag.setItem(free, ItemStack.EMPTY);
            h.assertTrue(wrench.useOn(click(player, from)).consumesAction() && level.getBlockState(from).isAir()
                    && level.getEntitiesOfClass(ItemEntity.class, new AABB(from).inflate(1)).isEmpty(),
                    "Packing failed or spilled the vessel");
            var packed = bag.getItem(free);
            h.assertTrue(packed.is(VesselAssembly.ENCAPSULATOR.asItem()) && packed.getMaxStackSize() == 1
                    && packed.has(DataComponents.BLOCK_ENTITY_DATA), "Missing packed station state");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(oldPort.extract(filled, 1, tx) == 0, "Detached item view duplicated vessel");
            }
            var carried = ItemStack.parse(level.registryAccess(), packed.save(level.registryAccess())).orElseThrow();
            player.setShiftKeyDown(false);
            player.setItemInHand(InteractionHand.MAIN_HAND, carried);
            bag.setItem(free, wrench);
            h.assertTrue(carried.useOn(click(player, to.below())).consumesAction() && carried.isEmpty(), "Reinstallation failed");
            var moved = (ProcessingMachine) level.getBlockEntity(to);
            h.assertTrue(moved != null && moved.energy().getAmount() == residue && moved.progress() == 0
                    && moved.inventory().getItem(moved.outputSlot()).getCount() == 1, "Lost residual charge or duplicated output");
            var output = ItemStorage.SIDED.find(level, to, Direction.DOWN);
            var destination = InventoryStorage.of(bag, null);
            h.assertTrue(StorageUtil.move(output, destination, filled::equals, 2, null) == 1
                    && StorageUtil.move(output, destination, filled::equals, 1, null) == 0
                    && bag.countItem(VesselAssembly.FILLED_VESSEL) == 1
                    && moved.inventory().getItem(moved.outputSlot()).isEmpty(),
                    "Exactly one original filled vessel must reach the Survival inventory");
        } finally {
            player.discard();
        }
    }
}
