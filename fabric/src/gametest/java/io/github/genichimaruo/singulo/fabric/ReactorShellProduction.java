package io.github.genichimaruo.singulo.fabric;

import static io.github.genichimaruo.singulo.fabric.AcceleratorGameTests.arrangeFrame;
import static io.github.genichimaruo.singulo.fabric.AcceleratorGameTests.build;
import static io.github.genichimaruo.singulo.fabric.AcceleratorGameTests.compactorShell;
import static io.github.genichimaruo.singulo.fabric.AcceleratorGameTests.pair;
import static io.github.genichimaruo.singulo.fabric.AcceleratorGameTests.reloadCompactor;
import static io.github.genichimaruo.singulo.fabric.AcceleratorGameTests.savedCredit;
import static io.github.genichimaruo.singulo.fabric.AcceleratorGameTests.supply;
import static io.github.genichimaruo.singulo.fabric.BlueprintBoardGameTests.item;

import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import team.reborn.energy.api.EnergyStorage;

/** Six compactor batches pay for every plain shell and every machine part in RC1's three rings. */
final class ReactorShellProduction {
    private final GameTestHelper h;
    private final ServerLevel level;
    private final BlockPos control, furnace, home;
    private final Accelerator beam;
    private final ProcessingMachine kiln, press, board;
    private final SimpleContainer plates = new SimpleContainer(1), shells = new SimpleContainer(3);
    private final SimpleContainer frames = new SimpleContainer(1), drivePlates = new SimpleContainer(1);
    private final ReactorBoards parts;
    private boolean extraRun;
    private ItemStack surplus;
    private final Item frame = item("nihonium_frame").getItem();
    private final Block shell = PenroseIgnition.PARTS.get(PenroseIgnition.Role.SHELL);
    private DegenerateCompactor machine;
    private int beamFE = 2_400_000, kilnFE, pressFE, batchFE, delivered;
    private BlockPos shellAt, driveAt, coilAt;
    private final Block drive = PenroseIgnition.PARTS.get(PenroseIgnition.Role.GYRO);
    private final Block coil = PenroseIgnition.PARTS.get(PenroseIgnition.Role.STABILIZER);
    private PenroseIgnition core;

    ReactorShellProduction(GameTestHelper h) {
        this.h = h;
        level = h.getLevel();
        control = build(h, 2, 16);
        beam = (Accelerator) level.getBlockEntity(control);
        kiln = installMachine(22, SinguloFabric.KILN);
        press = installMachine(24, SinguloFabric.COMPRESSOR);
        board = installMachine(26, SinguloFabric.PRECISION_ASSEMBLER);
        parts = new ReactorBoards(h, board, shells);
        furnace = compactorShell(h, Direction.SOUTH, null);
        machine = (DegenerateCompactor) level.getBlockEntity(furnace);
        home = h.absolutePos(new BlockPos(9, 3, 27));
    }

    private ProcessingMachine installMachine(int x, Block block) {
        var p = new BlockPos(x, 2, 2);
        h.setBlock(p, block);
        return h.getBlockEntity(p);
    }

    private void power() {
        if (beamFE > 0 && beam.powerPort().getAmount() == 0) {
            supply(h, control, 9_600);
            beamFE -= 9_600;
        }
        if (kilnFE > 0 && kiln.energy().getAmount() == 0) {
            supply(h, kiln.getBlockPos(), 2_000);
            kilnFE -= 2_000;
        }
        if (pressFE > 0 && press.energy().getAmount() == 0) {
            supply(h, press.getBlockPos(), 800);
            pressFE -= 800;
        }
        if (batchFE > 0 && machine.powerPort().getAmount() == 0) {
            int amount = Math.min(batchFE, 400_000);
            supply(h, furnace, amount);
            delivered += amount;
            batchFE -= amount;
        }
    }

    private void move(BlockPos from, BlockPos to, Item product, int count) {
        var src = ItemStorage.SIDED.find(level, from, Direction.DOWN);
        var dest = ItemStorage.SIDED.find(level, to, Direction.UP);
        h.assertTrue(StorageUtil.move(src, dest, ItemVariant.of(product)::equals, count, null) == count,
                "Failed production transfer " + product);
    }

    private void plateBatch(GameTestSequence seq) {
        seq.thenWaitUntil(() -> h.assertTrue(beam.slots.countItem(HawkingAssembly.RAW) >= 4, "Missing collisions"))
        .thenExecute(() -> {
            move(control, kiln.getBlockPos(), HawkingAssembly.RAW, 4);
            kilnFE = 80_000;
        }).thenWaitUntil(() -> h.assertTrue(kiln.inventory().countItem(HawkingAssembly.INGOT) == 2, "Smelting"))
        .thenExecute(() -> {
            move(kiln.getBlockPos(), press.getBlockPos(), HawkingAssembly.INGOT, 2);
            h.assertTrue(kilnFE == 0 && kiln.energy().getAmount() == 0 && kiln.inventory().isEmpty(), "Smelting cost");
            pressFE = 6_400;
        }).thenWaitUntil(() -> h.assertTrue(press.inventory().countItem(HawkingAssembly.PLATE) == 2, "Pressing"))
        .thenExecute(() -> {
            plates.setItem(0, press.inventory().removeItem(press.outputSlot(), 2));
            h.assertTrue(pressFE == 0 && press.energy().getAmount() == 0 && press.inventory().isEmpty(), "Press cost");
        });
    }

    private void frameBatch(GameTestSequence seq, boolean toFurnace) {
        plateBatch(seq);
        seq.thenExecute(() -> {
            arrangeFrame(board.inventory(), plates, 5);
            supply(h, board.getBlockPos(), 80_000);
        }).thenWaitUntil(() -> h.assertTrue(board.inventory().getItem(board.outputSlot()).is(frame), "Frame board"))
        .thenExecute(() -> {
            if (toFurnace) move(board.getBlockPos(), furnace, frame, 1);
            else h.assertTrue(frames.addItem(AcceleratorGameTests.take(h, board.getBlockPos(), frame)).isEmpty(),
                    "Extra frame overflow");
            h.assertTrue(plates.isEmpty() && board.inventory().isEmpty() && board.energy().getAmount() == 0,
                    "Frame cost or duplicate");
        });
    }

    // The same accelerator, kiln and press are available during the 6,000 paid compactor ticks.
    private void extraStock() {
        var seq = h.startSequence().thenWaitUntil(() -> h.assertTrue(extraRun, "Waiting for ring stock"));
        for (int i = 0; i < 2; i++) frameBatch(seq, false);
        for (int i = 0; i < 6; i++) {
            plateBatch(seq);
            seq.thenExecute(() -> h.assertTrue(drivePlates.addItem(plates.removeItem(0, 2)).isEmpty(), "Drive plate overflow"));
        }
        seq.thenExecute(this::settledBeam);
    }

    private void settledBeam() {
        h.assertTrue(beam.side() == 16 && beamFE == 0 && beam.powerPort().getAmount() == 0 && savedCredit(beam) == 0
                && beam.slots.getItem(0).isEmpty() && beam.slots.getItem(1).isEmpty()
                && beam.slots.countItem(HawkingAssembly.RAW) == 0, "Collision settlement");
    }

    private void inputs(int jobs) {
        var cells = machine.slots;
        h.assertTrue(cells.countItem(frame) == jobs && cells.countItem(item("degenerate_matter_shell").getItem()) == jobs
                && cells.countItem(item("superconducting_coil").getItem()) == 3 * jobs
                && cells.countItem(item("time_crystal_module").getItem()) == jobs, "Wrong remaining batches " + jobs);
    }

    private void receive(int n) {
        var src = machine.itemPort();
        var dst = InventoryStorage.of(shells, null);
        var type = ItemVariant.of(shell.asItem());
        int before = shells.countItem(shell.asItem());
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(StorageUtil.move(src, dst, type::equals, n, tx) == n, "Trial withdrawal");
        }
        h.assertTrue(shells.countItem(shell.asItem()) == before
                && StorageUtil.move(src, dst, type::equals, n, null) == n
                && shells.countItem(shell.asItem()) == before + n, "Shell extraction or rollback");
    }

    void run() {
        for (int i = 0; i < 20; i++) pair(h, control, "zinc_ingot");
        h.onEachTick(this::power);
        extraStock();
        var seq = h.startSequence();
        for (int i = 0; i < 5; i++) frameBatch(seq, true);
        seq.thenExecute(() -> {
            settledBeam();
            for (int i = 0; i < 32; i++) pair(h, control, "zinc_ingot");
            beamFE = 3_840_000;
            extraRun = true;
            h.assertTrue(machine.formed() && machine.slots.getItem(0).getCount() == 5
                    && machine.slots.countItem(frame) == 5, "Missing five real frames");
            machine.slots.setItem(1, item("degenerate_matter_shell").copyWithCount(5));
            machine.slots.setItem(2, item("superconducting_coil").copyWithCount(15));
            machine.slots.setItem(3, item("basic_circuit").copyWithCount(5));
            batchFE = 30_000_000;
        }).thenIdle(4).thenExecute(() -> {
            h.assertTrue(machine.paid() == 0 && machine.powerPort().getAmount() == 400_000
                    && machine.slots.removeItem(3, 5).getCount() == 5, "Wrong module ran");
            machine.slots.setItem(3, item("time_crystal_module").copyWithCount(5));
            inputs(5);
        }).thenWaitUntil(() -> h.assertTrue(machine.paid() == 30_000_000, "Half-paid shell"))
        .thenExecute(() -> {
            h.assertTrue(machine.menuValue(0) == 600 && machine.menuValue(1) == 1200 && machine.menuValue(4) == 50_000
                    && machine.slots.getItem(4).isEmpty() && machine.powerPort().getAmount() == 0, "Stage-five charge");
            machine = reloadCompactor(h, furnace);
            inputs(5);
            h.assertTrue(machine.paid() == 30_000_000, "Lost half-paid shell");
            batchFE = 299_999_999 - delivered;
        }).thenWaitUntil(() -> h.assertTrue(machine.menuValue(5) == ProcessingMachine.OUTPUT_FULL
                && machine.powerPort().getAmount() > 0, "Expected third batch to block"))
        .thenIdle(3).thenExecute(() -> {
            inputs(3);
            h.assertTrue(machine.slots.getItem(4).getCount() == 48 && machine.paid() == 0
                    && delivered - machine.powerPort().getAmount() == 120_000_000, "Partial fit consumed resources");
            receive(8);
        }).thenWaitUntil(() -> h.assertTrue(machine.slots.getItem(4).getCount() == 64, "Exact fit failed"))
        .thenExecute(() -> {
            inputs(2);
            receive(64);
        }).thenWaitUntil(() -> h.assertTrue(batchFE == 0 && machine.powerPort().getAmount() == 0, "Last FE stall"))
        .thenExecute(() -> {
            inputs(1);
            h.assertTrue(delivered == 299_999_999 && machine.paid() == 59_999_999
                    && machine.slots.getItem(4).getCount() == 24, "Early fifth output");
            supply(h, furnace, 1);
            delivered++;
        }).thenWaitUntil(() -> h.assertTrue(machine.slots.getItem(4).getCount() == 48, "Last batch"))
        .thenExecute(() -> {
            receive(48);
            inputs(0);
            machine = reloadCompactor(h, furnace);
            h.assertTrue(machine.slots.isEmpty() && machine.paid() == 0 && machine.powerPort().getAmount() == 0
                    && shells.countItem(shell.asItem()) == 120 && delivered == 300_000_000, "Final settlement");
            h.assertTrue(h.getTick() < 11_600 && frames.countItem(frame) == 2, "Original shell deadline or frame stock");
            machine.slots.setItem(0, frames.removeItem(0, 1));
            machine.slots.setItem(1, item("degenerate_matter_shell"));
            machine.slots.setItem(2, item("superconducting_coil").copyWithCount(3));
            machine.slots.setItem(3, item("time_crystal_module"));
            inputs(1);
            batchFE = 60_000_000;
        }).thenWaitUntil(() -> h.assertTrue(machine.slots.getItem(4).getCount() == 24
                && drivePlates.countItem(HawkingAssembly.PLATE) == 12, "Component stock"))
        .thenExecute(() -> {
            receive(24);
            h.assertTrue(machine.slots.isEmpty() && machine.paid() == 0 && machine.powerPort().getAmount() == 0
                    && delivered == 360_000_000 && shells.countItem(shell.asItem()) == 144, "Sixth batch settlement");
            surplus = shells.removeItem(2, 5);
        });
        parts.assemble(seq, frames, drivePlates);
        seq.thenExecute(this::assemble).thenIdle(3).thenExecute(() -> {
            refused("Missing stabilizer");
            var player = h.makeMockPlayer(GameType.SURVIVAL);
            var misplacedDrive = recover(driveAt, drive);
            var misplacedShell = recover(shellAt, shell);
            place(player, shellAt, drive, misplacedDrive);
            place(player, driveAt, shell, misplacedShell);
            place(player, coilAt, coil, parts.stabilizers.split(1));
        }).thenIdle(3).thenExecute(() -> {
            refused("Swapped shell and drive");
            var player = h.makeMockPlayer(GameType.SURVIVAL);
            var recoveredDrive = recover(shellAt, drive);
            var recoveredShell = recover(driveAt, shell);
            place(player, shellAt, shell, recoveredShell);
            place(player, driveAt, drive, recoveredDrive);
            h.assertTrue(shells.isEmpty() && parts.drives.isEmpty() && parts.stabilizers.isEmpty()
                    && parts.controller.isEmpty() && surplus.is(shell.asItem()) && surplus.getCount() == 5,
                    "Unspent reactor parts or wrong surplus");
        }).thenWaitUntil(() -> h.assertTrue(core.state() == PenroseIgnition.State.DORMANT, "Rings did not form"))
        .thenExecute(() -> core = PenroseIgnitionGameTests.reload(h, home, core.saveWithoutMetadata(level.registryAccess())))
        .thenIdle(2).thenExecute(() -> {
            h.assertTrue(core.slot(0).is(PenroseIgnition.SEED) && core.ignite(), "Reloaded rings could not ignite");
            supply(h, home, 50_000_000_000L);
        }).thenWaitUntil(() -> h.assertTrue(core.state() == PenroseIgnition.State.RUNNING, "Ignition incomplete"))
        .thenExecute(() -> {
            core = PenroseIgnitionGameTests.reload(h, home, core.saveWithoutMetadata(level.registryAccess()));
            h.assertTrue(core.state() == PenroseIgnition.State.RUNNING && core.slot(0).isEmpty() && !core.ignite()
                    && machine.slots.isEmpty() && shells.isEmpty(), "Duplicate ignition or shell");
            PenroseIgnitionGameTests.supplyPellets(h, home, 1);
            core.toggleHarvestMode();
            core.setFeedInterval(60);
            h.assertTrue(level.isEmptyBlock(home.east()), "Occupied SMES site");
            level.setBlockAndUpdate(home.east(), SinguloFabric.SMES_MODULE.defaultBlockState()
                    .setValue(SmesBlock.FACING, Direction.EAST));
        }).thenWaitUntil(() -> h.assertTrue(core.slot(1).isEmpty(), "Pellet not consumed"))
        .thenExecute(() -> core = PenroseIgnitionGameTests.reload(h, home, core.saveWithoutMetadata(level.registryAccess())))
        .thenIdle(70).thenExecute(() -> {
            var sink = EnergyStorage.SIDED.find(level, home.east(), Direction.WEST);
            var source = EnergyStorage.SIDED.find(level, home, Direction.EAST);
            h.assertTrue(core.state() == PenroseIgnition.State.RUNNING && core.slot(1).isEmpty()
                    && sink.getAmount() == 1_143_819_168L && source.getAmount() == 0, "Lost or replayed pellet FE");
            System.out.println("SINGULO_REACTOR_SHELL_OK side=16 nihonium=52 plates=26 frames=7 upstreamFE=7923200"
                    + " compactorFE=" + delivered + " batches=6 blocked=48 exact=64 placed=120 wrongPart=unformed"
                    + " ignitionFE=50000000000 state=running replay=0");
            System.out.println("SINGULO_PENROSE_BOARDS_OK shells=144 surplus=5 controller=1 drives=6 stabilizers=12"
                    + " fields=2 modules=4 boardFE=18804000 catalystLeft=11250 lastFE=1 swap=restored pellet=1 smesFE=1143819168");
        }).thenSucceed();
    }

    private void refused(String message) {
        h.assertTrue(core.state() == PenroseIgnition.State.UNFORMED && !core.ignite()
                && core.slot(0).is(PenroseIgnition.SEED), message);
    }

    private ItemStack recover(BlockPos pos, Block expected) {
        var drops = Block.getDrops(level.getBlockState(pos), level, pos, null, null, new ItemStack(Items.DIAMOND_PICKAXE));
        h.assertTrue(drops.size() == 1 && drops.getFirst().is(expected.asItem()) && drops.getFirst().getCount() == 1
                && level.removeBlock(pos, false), "Wrong ring drop");
        return drops.getFirst();
    }

    private void assemble() {
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        place(player, home, PenroseIgnition.CONTROLLER, parts.controller);
        core = (PenroseIgnition) level.getBlockEntity(home);
        var layout = PenroseIgnition.reactorLayout(home);
        // Reserve one of each role. Swap the shell and drive, then recover both through their original loot tables.
        for (var e : layout.entrySet()) {
            var p = e.getKey();
            switch (e.getValue()) {
                case GYRO -> {
                    if (driveAt == null) driveAt = p;
                    else place(player, p, drive, parts.drives.split(1));
                }
                case STABILIZER -> {
                    if (coilAt == null) coilAt = p;
                    else place(player, p, coil, parts.stabilizers.split(1));
                }
                case SHELL -> {
                    if (shellAt == null) shellAt = p;
                    else place(player, p, shell, nextShell());
                }
            }
        }
        h.assertTrue(layout.size() == 138 && shells.countItem(shell.asItem()) == 1
                && parts.drives.getCount() == 1 && parts.stabilizers.getCount() == 1
                && core.insert(0, new ItemStack(PenroseIgnition.SEED)), "Unexpected ring requirements");
        place(player, driveAt, drive, parts.drives.split(1));
        place(player, shellAt, shell, nextShell());
    }

    private ItemStack nextShell() {
        for (int i = 0; i < shells.getContainerSize(); i++)
            if (!shells.getItem(i).isEmpty()) return shells.removeItem(i, 1);
        throw new AssertionError("Missing manufactured shell");
    }

    private void place(Player player, BlockPos p, Block part, ItemStack stack) {
        player.setPos(p.getX() + .5, p.getY() + 1, p.getZ() + .5);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.atCenterOf(p), Direction.UP, p, false);
        h.assertTrue(stack.is(part.asItem()) && level.isEmptyBlock(p)
                && ((BlockItem) stack.getItem()).place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit))
                        .consumesAction() && stack.isEmpty() && level.getBlockState(p).is(part), "Reactor placement " + p);
    }
}
