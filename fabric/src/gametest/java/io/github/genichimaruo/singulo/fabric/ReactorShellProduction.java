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
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Five genuine frame boards supply the 120 plain shell positions in RC1's three rings. */
final class ReactorShellProduction {
    private final GameTestHelper h;
    private final ServerLevel level;
    private final BlockPos control, furnace, home;
    private final Accelerator beam;
    private final ProcessingMachine kiln, press, board;
    private final SimpleContainer plates = new SimpleContainer(1), shells = new SimpleContainer(2);
    private final Item frame = item("nihonium_frame").getItem();
    private final Block shell = PenroseIgnition.PARTS.get(PenroseIgnition.Role.SHELL);
    private DegenerateCompactor machine;
    private int beamFE = 2_400_000, kilnFE, pressFE, batchFE, delivered;
    private BlockPos gap;
    private PenroseIgnition core;

    ReactorShellProduction(GameTestHelper h) {
        this.h = h;
        level = h.getLevel();
        control = build(h, 2, 16);
        beam = (Accelerator) level.getBlockEntity(control);
        kiln = installMachine(22, SinguloFabric.KILN);
        press = installMachine(24, SinguloFabric.COMPRESSOR);
        board = installMachine(26, SinguloFabric.PRECISION_ASSEMBLER);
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

    // Process one frame while the accelerator makes the next four Nihonium.
    private void frameBatch(GameTestSequence seq) {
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
            arrangeFrame(board.inventory(), plates, 5);
            supply(h, board.getBlockPos(), 80_000);
        }).thenWaitUntil(() -> h.assertTrue(board.inventory().getItem(board.outputSlot()).is(frame), "Frame board"))
        .thenExecute(() -> {
            move(board.getBlockPos(), furnace, frame, 1);
            h.assertTrue(plates.isEmpty() && board.inventory().isEmpty() && board.energy().getAmount() == 0,
                    "Frame cost or duplicate");
        });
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
        var seq = h.startSequence();
        for (int i = 0; i < 5; i++) frameBatch(seq);
        seq.thenExecute(() -> {
            h.assertTrue(beam.side() == 16 && beamFE == 0 && beam.powerPort().getAmount() == 0 && savedCredit(beam) == 0
                    && beam.slots.getItem(0).isEmpty() && beam.slots.getItem(1).isEmpty()
                    && beam.slots.countItem(HawkingAssembly.RAW) == 0, "Collision settlement");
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
            assemble();
        }).thenIdle(3).thenExecute(() -> {
            h.assertTrue(core.state() == PenroseIgnition.State.UNFORMED && !core.ignite()
                    && core.slot(0).is(PenroseIgnition.SEED), "Wrong ring part admitted");
            level.setBlockAndUpdate(gap, Blocks.AIR.defaultBlockState());
            place(h.makeMockPlayer(GameType.SURVIVAL), gap);
            h.assertTrue(shells.isEmpty(), "Unspent reactor shells");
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
            System.out.println("SINGULO_REACTOR_SHELL_OK side=16 nihonium=20 plates=10 frames=5 upstreamFE=3232000"
                    + " compactorFE=" + delivered + " batches=5 blocked=48 exact=64 placed=120 wrongPart=unformed"
                    + " ignitionFE=50000000000 state=running replay=0");
        }).thenSucceed();
    }

    private void assemble() {
        level.setBlockAndUpdate(home, PenroseIgnition.CONTROLLER.defaultBlockState());
        core = (PenroseIgnition) level.getBlockEntity(home);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var layout = PenroseIgnition.reactorLayout(home);
        for (var e : layout.entrySet()) {
            if (e.getValue() != PenroseIgnition.Role.SHELL) {
                level.setBlockAndUpdate(e.getKey(), PenroseIgnition.PARTS.get(e.getValue()).defaultBlockState());
            } else if (gap == null) {
                gap = e.getKey();
                level.setBlockAndUpdate(gap, PenroseIgnition.PARTS.get(PenroseIgnition.Role.GYRO).defaultBlockState());
            } else place(player, e.getKey());
        }
        h.assertTrue(layout.size() == 138 && shells.countItem(shell.asItem()) == 1
                && core.insert(0, new ItemStack(PenroseIgnition.SEED)), "Unexpected ring requirements");
    }

    private void place(Player player, BlockPos p) {
        var stack = shells.removeItem(shells.getItem(0).isEmpty() ? 1 : 0, 1);
        player.setPos(p.getX() + .5, p.getY() + 1, p.getZ() + .5);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.atCenterOf(p), Direction.UP, p, false);
        h.assertTrue(stack.is(shell.asItem()) && level.isEmptyBlock(p)
                && ((BlockItem) stack.getItem()).place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit))
                        .consumesAction() && stack.isEmpty() && level.getBlockState(p).is(shell), "Shell placement " + p);
    }
}
