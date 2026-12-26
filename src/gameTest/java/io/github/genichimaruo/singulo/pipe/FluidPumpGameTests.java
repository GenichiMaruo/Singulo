package io.github.genichimaruo.singulo.pipe;

import io.github.genichimaruo.singulo.cable.CableBlock;
import io.github.genichimaruo.singulo.drone.FluidDronePortBlockEntity;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.SmesCellBlockEntity;
import io.github.genichimaruo.singulo.machine.ThermoelectricGeneratorBlockEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.energy.SimpleEnergyHandler;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import io.github.genichimaruo.singulo.compat.TransactionalFluidTank;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
@net.neoforged.fml.common.EventBusSubscriber(modid = "singulo")
public final class FluidPumpGameTests {
    private static final BlockPos PUMP = new BlockPos(3, 2, 3);

    private static FluidPumpBlockEntity pump(GameTestHelper h) {
        h.setBlock(PUMP, SinguloBlocks.FLUID_PUMP.get());
        return io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, PUMP);
    }

    private static FluidDronePortBlockEntity port(GameTestHelper h, BlockPos pos) {
        h.setBlock(pos, SinguloBlocks.FLUID_DRONE_PORT.get());
        return io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, pos);
    }

    private static FluidStack lava(int amount) { return new FluidStack(Fluids.LAVA, amount); }

    private static SmesCellBlockEntity cell(GameTestHelper h, BlockPos at, Direction front) {
        h.setBlock(at, SinguloBlocks.SMES_CELL.get().defaultBlockState().setValue(AbstractMachineBlock.FACING, front));
        return io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, at);
    }

    private static final class BatteryChest extends ChestBlockEntity {
        Runnable onQuery;
        final SimpleEnergyHandler energy;
        BatteryChest(BlockPos pos, SimpleEnergyHandler energy) {
            super(pos, Blocks.CHEST.defaultBlockState());
            this.energy = energy;
        }
    }

    private static final class TankChest extends ChestBlockEntity {
        Runnable onQuery;
        final TransactionalFluidTank tank;
        TankChest(BlockPos pos, TransactionalFluidTank tank) {
            super(pos, Blocks.CHEST.defaultBlockState());
            this.tank = tank;
        }
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void registerTestTank(net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.Fluid.BLOCK, BlockEntityType.CHEST,
                (chest, face) -> {
                    if (!(chest instanceof TankChest test)) return null;
                    if (test.onQuery != null) test.onQuery.run();
                    return test.tank;
                });
        event.registerBlockEntity(Capabilities.Energy.BLOCK, BlockEntityType.CHEST,
                (chest, face) -> {
                    if (!(chest instanceof BatteryChest test)) return null;
                    if (test.onQuery != null) test.onQuery.run();
                    return test.energy;
                });
    }

    private static TankChest attach(GameTestHelper h, BlockPos at, TransactionalFluidTank tank) {
        h.setBlock(at, Blocks.CHEST);
        var holder = new TankChest(h.absolutePos(at), tank);
        h.getLevel().setBlockEntity(holder);
        h.getLevel().invalidateCapabilities(h.absolutePos(at));
        return holder;
    }

    private static void removeTankDuringQuery(GameTestHelper h, boolean inlet) {
        var pump = pump(h);
        var source = new TransactionalFluidTank(1000);
        source.fill(lava(500), FluidAction.EXECUTE);
        var dest = new TransactionalFluidTank(1000);
        var from = attach(h, PUMP.north(), source);
        var to = attach(h, PUMP.east(), dest);
        var old = inlet ? from : to;
        var at = inlet ? PUMP.north() : PUMP.east();
        old.onQuery = () -> h.setBlock(at, Blocks.STONE);
        for (int step = 1; step <= 2; step++) {
            int paid = pump.energy().receiveEnergy(4000, false);
            h.assertTrue(old.isRemoved() && h.getBlockState(at).is(Blocks.STONE), "照会中にタンクを撤去できなかった");
            h.assertTrue(paid == 0 && source.getFluidAmount() == 500 && dest.isEmpty(),
                    "照会中に撤去したタンクを使った 回=" + step + " 支払=" + paid
                            + " 元=" + source.getFluidAmount() + " 先=" + dest.getFluidAmount());
        }
        var fresh = new TransactionalFluidTank(1000);
        if (inlet) fresh.fill(lava(500), FluidAction.EXECUTE);
        attach(h, at, fresh);
        int cost = PumpPowerCost.current(-1, 0).charge(500);
        h.assertTrue(pump.energy().receiveEnergy(4000, false) == cost
                        && (inlet ? fresh : source).isEmpty() && (inlet ? dest : fresh).getFluidAmount() == 500
                        && (inlet ? source.getFluidAmount() == 500 : dest.isEmpty()),
                "再接続したタンクとの間で一度だけ送液できない");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pumpChecksInletAfterLookup(GameTestHelper h) {
        removeTankDuringQuery(h, true);
    }

    @GameTest(template = "empty")
    public static void pumpChecksOutletAfterLookup(GameTestHelper h) {
        removeTankDuringQuery(h, false);
    }

    @GameTest(template = "empty")
    public static void pumpRejectsBatteryReplacedDuringLookup(GameTestHelper h) {
        var at = PUMP.south();
        var pos = h.absolutePos(at);
        var source = new TransactionalFluidTank(1000);
        source.fill(lava(500), FluidAction.EXECUTE);
        attach(h, PUMP.north(), source);
        h.setBlock(at, Blocks.CHEST);
        var old = new SimpleEnergyHandler(4000, 0, 4000, 4000) {
            int calls;

            @Override public int extract(int amount, TransactionContext tx) {
                calls++;
                return super.extract(amount, tx);
            }
        };
        var battery = new BatteryChest(pos, old);
        var next = new SimpleEnergyHandler(4000, 0, 4000, 4000);
        h.getLevel().setBlockEntity(battery);
        h.getLevel().invalidateCapabilities(pos);
        battery.onQuery = () -> {
            battery.onQuery = null;
            h.getLevel().setBlockEntity(new BatteryChest(pos, next));
            h.getLevel().invalidateCapabilities(pos);
        };
        var outlet = pump(h).outlet(Direction.EAST);
        var delivered = outlet.drain(500, FluidAction.EXECUTE);
        h.assertTrue(battery.isRemoved(), "照会中に電源が交換されなかった");
        h.assertTrue(delivered.isEmpty() && old.calls == 0 && source.getFluidAmount() == 500
                        && old.getAmountAsInt() == 4000 && next.getAmountAsInt() == 4000,
                "照会中に外れた電源から引き出した 呼出=" + old.calls + " 旧=" + old.getAmountAsInt()
                        + " 新=" + next.getAmountAsInt() + " 送液=" + delivered.getAmount());
        int cost = PumpPowerCost.current(-1, 0).charge(500);
        h.assertTrue(outlet.drain(500, FluidAction.EXECUTE).getAmount() == 500 && old.calls == 0
                        && next.getAmountAsInt() == 4000 - cost && source.isEmpty(),
                "交換した電源で送液できない");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pumpRejectsBatteryReplacedDuringQuote(GameTestHelper h) {
        replaceBattery(h, true);
    }

    @GameTest(template = "empty")
    public static void pumpRechecksBatteryAfterIntake(GameTestHelper h) {
        replaceBattery(h, false);
    }

    private static void replaceBattery(GameTestHelper h, boolean duringQuote) {
        var at = PUMP.south();
        var source = new TransactionalFluidTank(1000) {
            boolean quoted;
            @Override public int extract(int index, FluidResource fluid, int amount, TransactionContext tx) {
                int taken = super.extract(index, fluid, amount, tx);
                if (taken > 0 && quoted && !duringQuote) {
                    quoted = false;
                    h.setBlock(at, Blocks.STONE);
                }
                return taken;
            }
        };
        var energy = new SimpleEnergyHandler(4000, 0, 4000, 4000) {
            @Override public int extract(int amount, TransactionContext tx) {
                if (amount == Integer.MAX_VALUE) {
                    if (duringQuote) h.setBlock(at, Blocks.STONE);
                    else source.quoted = true;
                }
                return super.extract(amount, tx);
            }
        };
        source.fill(lava(500), FluidAction.EXECUTE);
        attach(h, PUMP.north(), source);
        h.setBlock(at, Blocks.CHEST);
        var battery = new BatteryChest(h.absolutePos(at), energy);
        h.getLevel().setBlockEntity(battery);
        h.getLevel().invalidateCapabilities(battery.getBlockPos());
        var outlet = pump(h).outlet(Direction.EAST);
        var delivered = outlet.drain(500, FluidAction.EXECUTE);
        h.assertTrue(battery.isRemoved(), "引き出しの途中で電源を撤去できない");
        h.assertTrue(delivered.isEmpty() && energy.getAmountAsInt() == 4000,
                "撤去した電源から支払った " + (4000 - energy.getAmountAsInt()) + " FE、送液 " + delivered.getAmount() + " mB");
        h.assertTrue(source.getFluidAmount() == 500, "中止した取水を巻き戻せない");
        var next = cell(h, at, Direction.NORTH);
        next.energy().setEnergy(4000);
        int cost = PumpPowerCost.current(-1, 0).charge(500);
        h.assertTrue(outlet.drain(500, FluidAction.EXECUTE).getAmount() == 500 && source.isEmpty()
                && outlet.drain(500, FluidAction.EXECUTE).isEmpty() && next.energy().getEnergyStored() == 4000 - cost,
                "再接続後の送液量か支払いが1回分と違う");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pumpPlacementAndOutputControls(GameTestHelper h) {
        var pos = h.absolutePos(PUMP);
        var block = SinguloBlocks.FLUID_PUMP.get();
        for (Direction face : Direction.values()) {
            var context = new DirectionalPlaceContext(h.getLevel(), pos, face, new ItemStack(block), face);
            var state = block.getStateForPlacement(context);
            h.assertTrue(state.getValue(FluidPumpBlock.INTAKE) == face.getOpposite(), "Intake did not face clicked tank");
            h.setBlock(PUMP, state);
            for (Direction side : Direction.values()) {
                h.assertTrue((io.github.genichimaruo.singulo.compat.FluidResourceView.find(h.getLevel(), pos, side) != null)
                        == (side != face.getOpposite()), "Wrong outlet on " + side);
                h.assertTrue(h.getLevel().getCapability(Capabilities.Energy.BLOCK, pos, side) instanceof FluidPumpBlockEntity.PowerInput, "No FE on " + side);
            }
        }
        var pump = pump(h);
        port(h, PUMP.north()).receiveTank().fill(lava(500), FluidAction.EXECUTE);
        h.assertTrue(pump.energy().receiveEnergy(500, false) == 0, "Idle pump accepted a charge");
        var battery = cell(h, PUMP.south(), Direction.NORTH);
        battery.energy().setEnergy(500);
        var player = TestScope.player(h);
        player.setPos(Vec3.atCenterOf(pos));
        h.setBlock(PUMP.east(), SinguloBlocks.FLUID_PIPE.get());
        var connection = CableBlock.CONNECTIONS.get(Direction.WEST);
        var handle = pump.outlet(Direction.EAST);
        h.assertTrue(!pump.onButton(player, Direction.NORTH.get3DDataValue()), "Intake toggled");
        h.assertTrue(pump.onButton(player, Direction.EAST.get3DDataValue()) && !pump.open(Direction.EAST)
                && !h.getBlockState(PUMP.east()).getValue(connection) && handle.drain(500, FluidAction.EXECUTE).isEmpty(), "Disabled face still delivered");
        h.assertTrue(pump.onButton(player, Direction.EAST.get3DDataValue()) && pump.open(Direction.EAST)
                && h.getBlockState(PUMP.east()).getValue(connection), "Could not reopen face");
        h.assertTrue(handle.drain(500, FluidAction.SIMULATE).getAmount() == 500 && battery.energy().getEnergyStored() == 500, "Simulation charged FE");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pumpTransfersAvailableVolumeAndChargesOnlyDelivery(GameTestHelper h) {
        var source = port(h, PUMP.north()).receiveTank();
        var tank = port(h, PUMP.east()).sendTank();
        var pump = pump(h);
        source.fill(lava(110_000), FluidAction.EXECUTE);
        double oldCost = ServerConfig.PUMP_FE_PER_MB.getAsDouble();
        try {
            ServerConfig.PUMP_FE_PER_MB.set(3.0);
            h.assertTrue(pump.energy().getMaxEnergyStored() == 0 && pump.energy().receiveEnergy(150_002, true) == 150_000
                    && source.getFluidAmount() == 110_000 && tank.isEmpty(), "Simulation moved fluid or quoted unusable FE");
            int spent = pump.energy().receiveEnergy(150_002, false);
            h.assertTrue(tank.getFluidAmount() == 50_000 && source.getFluidAmount() == 60_000 && spent == 150_000,
                    "Did not deliver the full affordable batch during the offer");
            int charged = pump.energy().receiveEnergy(300_000, false);
            h.assertTrue(tank.getFluidAmount() == tank.getCapacity() && charged == (tank.getCapacity() - 50_000) * 3,
                    "Charged for more than receiver capacity");
            h.assertTrue(pump.energy().receiveEnergy(Integer.MAX_VALUE, true) == 0
                    && pump.energy().receiveEnergy(Integer.MAX_VALUE, false) == 0 && pump.energy().getEnergyStored() == 0
                    && source.getFluidAmount() + tank.getFluidAmount() == 110_000, "Full output lost fluid or power");

            tank.drain(2000, FluidAction.EXECUTE);
            ServerConfig.PUMP_FE_PER_MB.set((double) Integer.MAX_VALUE);
            int before = tank.getFluidAmount();
            h.assertTrue(pump.energy().receiveEnergy(Integer.MAX_VALUE - 1, false) == 0, "Banked insufficient power");
            h.assertTrue(pump.energy().receiveEnergy(Integer.MAX_VALUE, false) == Integer.MAX_VALUE
                    && tank.getFluidAmount() == before + 1, "Maximum unit cost overflowed");
            h.assertTrue(pump.outlet(Direction.WEST).drain(5, FluidAction.EXECUTE).isEmpty(), "Unpowered extraction");
            ServerConfig.PUMP_FE_PER_MB.set(0.001);
            h.assertTrue(pump.energy().receiveEnergy(1, false) == 1 && tank.getFluidAmount() == before + 1001,
                    "Minimum unit cost did not deliver one bucket per FE");
        } finally {
            ServerConfig.PUMP_FE_PER_MB.set(oldCost);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void fractionalPumpCostSurvivesPickupAndSmallTransfers(GameTestHelper h) {
        double oldPrice = ServerConfig.PUMP_FE_PER_MB.getAsDouble();
        try {
            ServerConfig.PUMP_FE_PER_MB.set(0.1);
            var source = port(h, PUMP.north()).receiveTank();
            source.fill(lava(1001), FluidAction.EXECUTE);
            var pump = pump(h);
            var battery = cell(h, PUMP.south(), Direction.NORTH);
            battery.energy().setEnergy(100);
            var outlet = pump.outlet(Direction.WEST);
            for (int i = 0; i < 999; i++) {
                h.assertTrue(outlet.drain(1, FluidAction.SIMULATE).getAmount() == 1 && outlet.drain(1, FluidAction.EXECUTE).getAmount() == 1,
                        "Fractional billing stopped early at " + i);
            }
            h.assertTrue(battery.energy().getEnergyStored() == 0 && source.getFluidAmount() == 2, "Unexpected power after 999 separate deliveries");

            // At zero whole FE, the remaining 0.1 FE credit alone must survive harvesting.
            var pos = pump.getBlockPos();
            var drop = Block.getDrops(pump.getBlockState(), h.getLevel(), pos, pump).getFirst();
            h.setBlock(PUMP, net.minecraft.world.level.block.Blocks.AIR);
            var restored = pump(h);
            net.minecraft.world.item.BlockItem.updateCustomBlockEntityTag(h.getLevel(), null, pos, drop);
            var sink = port(h, PUMP.east()).sendTank();
            FluidPumpBlockEntity.tick(h.getLevel(), pos, restored.getBlockState(), restored);
            h.assertTrue(sink.getFluidAmount() == 1 && source.getFluidAmount() == 1 && restored.energy().getEnergyStored() == 0,
                    "The saved credit must pay for exactly the thousandth mB");
            h.assertTrue(restored.outlet(Direction.WEST).drain(1, FluidAction.EXECUTE).isEmpty(), "An unpaid extra mB was delivered");
        } finally {
            ServerConfig.PUMP_FE_PER_MB.set(oldPrice);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pumpRollsBackPowerFluidAndPipeCapacity(GameTestHelper h) {
        var source = port(h, PUMP.north()).receiveTank();
        var pump = pump(h);
        var sink = port(h, PUMP.east(2)).sendTank();
        h.setBlock(PUMP.east(), SinguloBlocks.HORIZON_DUCT.get());
        source.fill(lava(5000), FluidAction.EXECUTE);
        int quote;
        try (var tx = Transaction.openRoot()) {
            quote = pump.energy().insert(500, tx);
            h.assertTrue(quote == 124 && source.isEmpty() && sink.getFluidAmount() == 5000,
                    "Failed to reserve the full route");
            // Deliberately do not commit: a power caller is free to abort the same transfer.
        }
        h.assertTrue(source.getFluidAmount() == 5000 && sink.isEmpty(), "Aborting lost or duplicated fluid");
        try (var tx = Transaction.openRoot()) {
            h.assertTrue(pump.energy().insert(500, tx) == quote, "Abort spent FE credit or pipe capacity");
            tx.commit();
        }
        h.assertTrue(source.isEmpty() && sink.getFluidAmount() == 5000, "Commit was not delivered exactly once");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pumpFillsMultipleOutletsAndHandlesMaxFluidAmount(GameTestHelper h) {
        var source = port(h, PUMP.north()).receiveTank();
        var left = port(h, PUMP.west()).sendTank();
        var right = port(h, PUMP.east()).sendTank();
        var pump = pump(h);
        source.fill(lava(112_345), FluidAction.EXECUTE);
        h.assertTrue(pump.energy().receiveEnergy(120_000, true) == 635 && source.getFluidAmount() == 112_345,
                "Simulation double counted the intake");
        int paid = pump.energy().receiveEnergy(120_000, false);
        h.assertTrue(left.getFluidAmount() + right.getFluidAmount() == 112_345 && source.isEmpty()
                && paid == 635, "Remaining volume did not spill to the other open face");

        h.setBlock(PUMP.east(), Blocks.AIR);
        h.setBlock(PUMP.west(), Blocks.AIR);
        source.setFluid(lava(Integer.MAX_VALUE));
        var destination = new TransactionalFluidTank(Integer.MAX_VALUE);
        attach(h, PUMP.above(), destination);
        h.assertTrue(pump.energy().receiveEnergy(Integer.MAX_VALUE, true) == 10_226_011
                && pump.energy().receiveEnergy(Integer.MAX_VALUE, false) == 10_226_011
                && destination.getFluidAmount() == Integer.MAX_VALUE && source.isEmpty(), "Full-size transfer overflowed");

        // Creative sources can fulfill multiple int-sized drain calls during a single FE offer.
        var unlimited = new TransactionalFluidTank(Integer.MAX_VALUE) {
            @Override public int extract(int index, FluidResource fluid, int amount, TransactionContext tx) { return fluid.matches(getFluid()) ? Math.min(amount, getFluidAmount()) : 0; }
        };
        unlimited.setFluid(lava(Integer.MAX_VALUE));
        attach(h, PUMP.north(), unlimited);
        destination.setFluid(FluidStack.EMPTY);
        var second = new TransactionalFluidTank(Integer.MAX_VALUE);
        attach(h, PUMP.west(), second);
        h.assertTrue(pump.energy().receiveEnergy(11_428_457, false) == 11_428_457
                && (long) destination.getFluidAmount() + second.getFluidAmount() == 2_400_000_112L,
                "Clipped the aggregate routed through two outlets to one FluidStack");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void horizonDuctDeliversTwoPointOneBillionMbEveryTick(GameTestHelper h) {
        int volume = 2_100_000_000;
        int cost = 10_000_000;
        int duration = 20;
        var source = new TransactionalFluidTank(Integer.MAX_VALUE);
        var sink = new TransactionalFluidTank(volume);
        attach(h, PUMP.north(), source);
        attach(h, PUMP.east(3), sink);
        pump(h);
        h.setBlock(PUMP.east(), SinguloBlocks.HORIZON_DUCT.get());
        h.setBlock(PUMP.east(2), SinguloBlocks.HORIZON_DUCT.get());
        BlockPos bus = PUMP.west();
        h.setBlock(bus, SinguloBlocks.HORIZON_BUS.get());
        var modules = new java.util.ArrayList<SmesCellBlockEntity>();
        for (Direction side : java.util.List.of(Direction.WEST, Direction.NORTH, Direction.SOUTH)) {
            BlockPos pos = bus.relative(side);
            h.setBlock(pos, SinguloBlocks.SMES_MODULE.get().defaultBlockState()
                    .setValue(AbstractMachineBlock.FACING, side.getOpposite()));
            SmesCellBlockEntity module = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, pos);
            modules.add(module);
        }
        Runnable supply = () -> {
            modules.get(0).energy().setEnergy(4_000_000);
            modules.get(1).energy().setEnergy(3_000_000);
            modules.get(2).energy().setEnergy(3_000_000);
        };
        h.runAtTickTime(4, () -> {
            supply.run();
            source.fill(lava(Integer.MAX_VALUE), FluidAction.EXECUTE);
        });
        for (int tick = 1; tick <= duration; tick++) {
            int elapsed = tick;
            h.runAtTickTime(4 + elapsed, () -> {
                long stored = modules.stream().mapToLong(module -> module.energy().getEnergyStored()).sum();
                h.assertTrue(source.getFluidAmount() == Integer.MAX_VALUE - volume && sink.getFluidAmount() == volume,
                        "Wrong per-tick intake or delivery at tick " + elapsed);
                h.assertTrue(stored == 0, "Wrong FE debit at tick " + elapsed);
                // Replenish the fixtures. The three modules, cable, pump and duct move the resources themselves.
                supply.run();
                source.fill(lava(volume), FluidAction.EXECUTE);
                if (elapsed < duration) sink.drain(volume, FluidAction.EXECUTE);
            });
        }
        h.runAtTickTime(5 + duration, () -> {
            long stored = modules.stream().mapToLong(module -> module.energy().getEnergyStored()).sum();
            h.assertTrue(source.getFluidAmount() == Integer.MAX_VALUE && stored == cost,
                    "A full output consumed fluid or power");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void pumpFeedsPipeWithinItsBottleneck(GameTestHelper h) {
        var source = port(h, PUMP.north()).receiveTank();
        var target = port(h, PUMP.east(2)).sendTank();
        var pump = pump(h);
        h.setBlock(PUMP.east(), SinguloBlocks.FLUID_PIPE.get());
        source.fill(lava(31_789), FluidAction.EXECUTE);
        int[] previous = {0};
        h.onEachTick(() -> {
            int charged = pump.energy().receiveEnergy(35_000, false);
            int now = target.getFluidAmount();
            int delivered = now - previous[0];
            long expected = delivered > 0 ? 100 + Math.ceilDiv((delivered - 1L) * 9_999_900L, 2_099_999_999L) : 0;
            h.assertTrue(delivered <= 10_000 && now + source.getFluidAmount() == 31_789
                    && charged == expected, "Pipe capacity or accounting mismatch");
            previous[0] = now;
        });
        h.succeedWhen(() -> h.assertTrue(target.getFluidAmount() == 31_789, "Fluid did not pass through pipe"));
    }
    @GameTest(template = "empty")
    public static void smallCableOfferFeedsMachineBeforeNearerPump(GameTestHelper h) {
        var pump = pump(h);
        var source = port(h, PUMP.north()).receiveTank();
        var sink = port(h, PUMP.east()).sendTank();
        source.fill(lava(1000), FluidAction.EXECUTE);
        h.setBlock(PUMP.west(), SinguloBlocks.SUPERCONDUCTING_CABLE.get());
        h.setBlock(PUMP.west(2), SinguloBlocks.SUPERCONDUCTING_CABLE.get());
        var machine = cell(h, PUMP.west(2).south(), Direction.SOUTH);
        int capacity = machine.energy().getMaxEnergyStored();
        machine.energy().setEnergy(capacity - 70);
        var wire = io.github.genichimaruo.singulo.test.harness.TestEnergy.find(h.getLevel(), h.absolutePos(PUMP.west()), Direction.UP);
        h.assertTrue(wire.receiveEnergy(100, true) == 70 && sink.isEmpty() && machine.energy().getEnergyStored() == capacity - 70,
                "Cable quote caused side effects");
        h.assertTrue(wire.receiveEnergy(100, false) == 70 && machine.energy().getEnergyStored() == capacity
                && sink.isEmpty() && pump.energy().getEnergyStored() == 0, "Pump displaced another load");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void adjacentThermoelectricGeneratorKeepsUnusedPower(GameTestHelper h) {
        var pump = pump(h);
        var source = port(h, PUMP.north()).receiveTank();
        h.setBlock(PUMP.above(), SinguloBlocks.THERMOELECTRIC_GENERATOR.get());
        ThermoelectricGeneratorBlockEntity generator = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, PUMP.above());
        var machine = cell(h, PUMP.above(2), Direction.SOUTH);
        int capacity = machine.energy().getMaxEnergyStored();
        machine.energy().setEnergy(capacity - 50);
        generator.energy().setEnergy(100);
        ThermoelectricGeneratorBlockEntity.serverTick(h.getLevel(), generator.getBlockPos(), generator.getBlockState(), generator);
        h.assertTrue(machine.energy().getEnergyStored() == capacity && generator.energy().getEnergyStored() == 50,
                "Idle pump drained the generator");
        var sink = port(h, PUMP.east()).sendTank();
        source.fill(lava(200), FluidAction.EXECUTE);
        machine.energy().setEnergy(capacity - 35);
        ThermoelectricGeneratorBlockEntity.serverTick(h.getLevel(), generator.getBlockPos(), generator.getBlockState(), generator);
        h.assertTrue(machine.energy().getEnergyStored() == capacity && sink.isEmpty()
                && generator.energy().getEnergyStored() == 15, "Directly attached pump took priority");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pumpSharesTickPriceAcrossPullPushAndReload(GameTestHelper h) {
        var pump = pump(h);
        var source = port(h, PUMP.north()).receiveTank();
        var sink = port(h, PUMP.east()).sendTank();
        var battery = cell(h, PUMP.south(), Direction.NORTH);
        battery.energy().setEnergy(104);
        source.fill(lava(1000), FluidAction.EXECUTE);
        h.assertTrue(pump.energy().receiveEnergy(99, false) == 0 && source.getFluidAmount() == 1000,
                "An offer below the starting price changed the intake");
        var outlet = pump.outlet(Direction.WEST);
        h.assertTrue(outlet.drain(1, FluidAction.SIMULATE).getAmount() == 1 && battery.energy().getEnergyStored() == 104,
                "A pull quote consumed FE");
        h.assertTrue(outlet.drain(1, FluidAction.EXECUTE).getAmount() == 1 && battery.energy().getEnergyStored() == 4,
                "The first mB must cost exactly 100 FE");
        h.assertTrue(outlet.drain(499, FluidAction.EXECUTE).getAmount() == 499 && battery.energy().getEnergyStored() == 1,
                "The second pull did not use the tick's cumulative price");

        var registries = h.getLevel().registryAccess();
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(pump, pump.saveWithoutMetadata(registries), registries);
        h.assertTrue(pump.energy().receiveEnergy(1000, true) == 2 && sink.isEmpty()
                && pump.energy().receiveEnergy(2, false) == 2 && sink.getFluidAmount() == 500 && source.isEmpty(),
                "A reload, simulation or second power source charged another activation fee");
        h.runAfterDelay(1, () -> {
            source.fill(lava(1), FluidAction.EXECUTE);
            h.assertTrue(pump.energy().receiveEnergy(99, false) == 0 && pump.energy().receiveEnergy(100, false) == 100
                    && sink.getFluidAmount() == 501, "The next tick reused the previous activation fee");
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void worldSourceRequiresOneWholeBucketOffer(GameTestHelper h) {
        var pump = pump(h);
        var sink = port(h, PUMP.east()).sendTank();
        h.setBlock(PUMP.north(), Blocks.OAK_SLAB.defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true));
        for (int i = 0; i < 2; i++) {
            h.assertTrue(pump.energy().receiveEnergy(104, true) == 0 && pump.energy().receiveEnergy(104, false) == 0,
                    "Banked an offer too small to pick up a source");
        }
        h.assertTrue(h.getBlockState(PUMP.north()).getFluidState().isSource() && sink.isEmpty(), "Partial bucket extracted");
        h.assertTrue(pump.energy().receiveEnergy(105, true) == 105 && pump.energy().receiveEnergy(105, false) == 105
                && sink.getFluidAmount() == 1000 && h.getBlockState(PUMP.north()).getFluidState().isEmpty(),
                "A bucket-sized offer did not pick up exactly one source");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void worldSourceCommitNotifiesNeighborsAndClaimsOnlyOnce(GameTestHelper h) {
        var first = pump(h);
        var firstTank = port(h, PUMP.east()).sendTank();
        BlockPos liquid = PUMP.north();
        BlockPos secondPos = liquid.west();
        h.setBlock(secondPos, SinguloBlocks.FLUID_PUMP.get().defaultBlockState()
                .setValue(FluidPumpBlock.INTAKE, Direction.EAST));
        FluidPumpBlockEntity second = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, secondPos);
        var secondTank = port(h, secondPos.west()).sendTank();

        h.setBlock(liquid, Blocks.WATER);
        h.setBlock(liquid.above(), Blocks.LILY_PAD);
        h.assertTrue(h.getBlockState(liquid.above()).is(Blocks.LILY_PAD), "Missing supported lily pad fixture");

        h.assertTrue(first.energy().receiveEnergy(105, true) == 105, "Water source probe rejected");
        h.assertTrue(h.getBlockState(liquid).is(Blocks.WATER) && h.getBlockState(liquid.above()).is(Blocks.LILY_PAD)
                && firstTank.isEmpty(), "Root simulation changed water, its neighbor or the destination");

        try (var outer = Transaction.openRoot()) {
            try (var abort = Transaction.open(outer)) {
                h.assertTrue(first.energy().insert(105, abort) == 105, "Nested probe did not reserve water");
                h.assertTrue(h.getBlockState(liquid).is(Blocks.WATER) && h.getBlockState(liquid.above()).is(Blocks.LILY_PAD),
                        "Speculative draw wrote the world");
                h.assertTrue(second.energy().insert(105, abort) == 0 && secondTank.isEmpty(),
                        "Another pump claimed a pending source");
            }
            h.assertTrue(firstTank.isEmpty() && second.energy().insert(105, outer) == 105,
                    "Nested abort did not release the source reservation");
            // Abort the outer transaction too.
        }
        h.assertTrue(firstTank.isEmpty() && secondTank.isEmpty() && h.getBlockState(liquid).is(Blocks.WATER)
                && h.getBlockState(liquid.above()).is(Blocks.LILY_PAD),
                "Root abort changed the rendered world or tank");

        h.assertTrue(first.energy().receiveEnergy(105, false) == 105 && firstTank.getFluidAmount() == 1000
                && secondTank.isEmpty() && h.getBlockState(liquid).isAir(),
                "Root commit did not transfer exactly one source");
        h.assertTrue(!h.getBlockState(liquid.above()).is(Blocks.LILY_PAD), "Committed pickup omitted neighbor updates");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void legacyChargeIsSpentOnceAndNeverRefilled(GameTestHelper h) {
        var pump = pump(h);
        var tag = pump.saveWithoutMetadata(h.getLevel().registryAccess());
        tag.putInt("energy", 100);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(pump, tag, h.getLevel().registryAccess());
        h.assertTrue(pump.energy().receiveEnergy(500, false) == 0 && pump.energy().getMaxEnergyStored() == 0,
                "Migration opened a charge buffer");
        var source = port(h, PUMP.north()).receiveTank();
        var sink = port(h, PUMP.east()).sendTank();
        source.fill(lava(1000), FluidAction.EXECUTE);
        FluidPumpBlockEntity.tick(h.getLevel(), pump.getBlockPos(), pump.getBlockState(), pump);
        h.assertTrue(sink.getFluidAmount() == 1 && !pump.saveWithoutMetadata(h.getLevel().registryAccess()).contains("energy"),
                "Legacy FE did not retire after paying for fluid");
        h.assertTrue(pump.energy().receiveEnergy(1000, false) == 5 && sink.getFluidAmount() == 1000
                && pump.energy().receiveEnergy(1000, false) == 0, "Fresh offers created a new reserve");
        h.succeed();
    }


    @GameTest(template = "empty")
    public static void pipeRejectsReceiverReplacedWhileQuoting(GameTestHelper h) {
        replaceWhileQuoting(h, FluidAction.SIMULATE);
    }

    @GameTest(template = "empty")
    public static void pipeRejectsReceiverReplacedBeforeFilling(GameTestHelper h) {
        replaceWhileQuoting(h, FluidAction.EXECUTE);
    }

    /** 最初の受け入れ（ポンプでは見積もり）の途中で、別のタンクに置き換わる。 */
    private static TransactionalFluidTank changingSink(GameTestHelper h, TransactionalFluidTank replacement) {
        var at = PUMP.east();
        var old = new TransactionalFluidTank(1000) {
            boolean changed;
            @Override public int insert(int index, FluidResource fluid, int amount, TransactionContext tx) {
                if (!changed) {
                    changed = true;
                    attach(h, at, replacement);
                }
                return super.insert(index, fluid, amount, tx);
            }
        };
        attach(h, at, old);
        return old;
    }

    private static void replaceWhileQuoting(GameTestHelper h, FluidAction action) {
        var replacement = new TransactionalFluidTank(1000);
        var old = changingSink(h, replacement);
        h.setBlock(PUMP, SinguloBlocks.FLUID_PIPE.get());
        FluidPipeBlockEntity pipe = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, PUMP);
        var input = pipe.inlet(Direction.WEST);
        int sent = input.fill(lava(500), action);
        h.assertTrue(sent == 0 && old.isEmpty() && replacement.isEmpty(), "交換前のタンクに対する受け渡し量が残った " + sent + " mB");
        h.assertTrue(input.fill(lava(500), FluidAction.EXECUTE) == 500 && replacement.getFluidAmount() == 500,
                "次の送液で新しいタンクに届かない");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pumpDoesNotQuoteOrDrawForReplacedReceiver(GameTestHelper h) {
        var source = port(h, PUMP.north()).receiveTank();
        source.fill(lava(500), FluidAction.EXECUTE);
        var pump = pump(h);
        var replacement = new TransactionalFluidTank(1000);
        for (boolean simulate : new boolean[]{true, false}) {
            var old = changingSink(h, replacement);
            h.assertTrue(pump.energy().receiveEnergy(10_000, simulate) == 0 && source.getFluidAmount() == 500
                    && old.isEmpty() && replacement.isEmpty(), "消えた受け手を見積もりに含めたか取水した");
        }
        h.assertTrue(pump.energy().receiveEnergy(10_000, false) > 0 && source.isEmpty()
                && replacement.getFluidAmount() == 500, "次回も交換後の受け手に送れない");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pumpKeepsLiquidWhenNeighbourChangesDuringIntake(GameTestHelper h) {
        replaceWhilePumping(h, false, false);
    }

    @GameTest(template = "empty")
    public static void pumpKeepsLiquidWhenPipeReceiverChangesDuringIntake(GameTestHelper h) {
        replaceWhilePumping(h, true, false);
    }

    @GameTest(template = "empty")
    public static void pumpKeepsLiquidWhenPipeBreaksDuringIntake(GameTestHelper h) {
        replaceWhilePumping(h, true, true);
    }

    private static void replaceWhilePumping(GameTestHelper h, boolean viaPipe, boolean cutPipe) {
        var at = PUMP.east(viaPipe ? 2 : 1);
        var old = new TransactionalFluidTank(1000);
        var replacement = cutPipe ? old : new TransactionalFluidTank(1000);
        boolean[] armed = {false};
        var source = new TransactionalFluidTank(1000) {
            @Override public int extract(int index, FluidResource fluid, int amount, TransactionContext tx) {
                int taken = super.extract(index, fluid, amount, tx);
                // 取水の途中で隣接更新が起き、受け側を交換するか、経路を切る。
                if (taken > 0 && armed[0]) {
                    armed[0] = false;
                    if (cutPipe) h.setBlock(PUMP.east(), Blocks.AIR);
                    else attach(h, at, replacement);
                }
                return taken;
            }
        };
        source.fill(lava(500), FluidAction.EXECUTE);
        attach(h, PUMP.north(), source);
        attach(h, at, old);
        if (viaPipe) h.setBlock(PUMP.east(), SinguloBlocks.FLUID_PIPE.get());
        var pump = pump(h);
        int expected = pump.energy().receiveEnergy(10_000, true);
        h.assertTrue(expected > 0 && source.getFluidAmount() == 500, "事前の見積もりが違う");
        armed[0] = true;
        int spent = pump.energy().receiveEnergy(10_000, false);
        h.assertTrue(!armed[0] && source.getFluidAmount() == 500 && old.isEmpty() && replacement.isEmpty() && spent == 0,
                "切断した経路に送った " + old.getFluidAmount() + " mB 支払い " + spent + " FE");
        if (cutPipe) h.setBlock(PUMP.east(), SinguloBlocks.FLUID_PIPE.get());
        var registries = h.getLevel().registryAccess();
        io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(pump, pump.saveCustomOnly(registries), registries);
        h.assertTrue(pump.energy().receiveEnergy(10_000, false) == expected && (cutPipe || old.isEmpty())
                && source.isEmpty() && replacement.getFluidAmount() == 500 && pump.energy().receiveEnergy(10_000, false) == 0,
                "再読込後に新しいタンクへ過不足なく送れない");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pumpRollsBackWhenNeighbourChangesDuringFinalInsert(GameTestHelper h) {
        replaceDuringFinalInsert(h, false);
    }

    @GameTest(template = "empty")
    public static void pumpRollsBackWhenPipeReceiverChangesDuringFinalInsert(GameTestHelper h) {
        replaceDuringFinalInsert(h, true);
    }

    /** 見積もりまでは同じタンク。実際に受け取ったときだけ、隣接更新で交換する。 */
    private static void replaceDuringFinalInsert(GameTestHelper h, boolean viaPipe) {
        var source = port(h, PUMP.north()).receiveTank();
        source.fill(lava(500), FluidAction.EXECUTE);
        var at = PUMP.east(viaPipe ? 2 : 1);
        var replacement = new TransactionalFluidTank(1000);
        var old = new TransactionalFluidTank(1000) {
            int fills;
            @Override public int insert(int index, FluidResource fluid, int amount, TransactionContext tx) {
                int inserted = super.insert(index, fluid, amount, tx);
                if (inserted > 0 && ++fills == 2) attach(h, at, replacement);
                return inserted;
            }
        };
        attach(h, at, old);
        if (viaPipe) h.setBlock(PUMP.east(), SinguloBlocks.FLUID_PIPE.get());
        var pump = pump(h);
        int spent = pump.energy().receiveEnergy(10_000, false);
        h.assertTrue(old.fills == 2 && source.getFluidAmount() == 500 && old.isEmpty() && replacement.isEmpty() && spent == 0,
                "受け入れ中に交換されたタンクへ送液した " + old.getFluidAmount() + " mB、消費 " + spent + " FE");
        int quote = pump.energy().receiveEnergy(10_000, true);
        h.assertTrue(quote > 0 && pump.energy().receiveEnergy(10_000, false) == quote && source.isEmpty()
                && old.isEmpty() && replacement.getFluidAmount() == 500 && pump.energy().receiveEnergy(10_000, false) == 0,
                "交換後のタンクに1回分だけ送液・課金できない");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pumpFillsAdjacentCauldronOnce(GameTestHelper h) {
        fillCauldron(h, false);
    }

    @GameTest(template = "empty")
    public static void pumpFillsCauldronThroughPipeOnce(GameTestHelper h) {
        fillCauldron(h, true);
    }

    /** 大釜が空から溶岩入りに変わるのは、受け手の撤去とは区別する。 */
    private static void fillCauldron(GameTestHelper h, boolean viaPipe) {
        var source = port(h, PUMP.north()).receiveTank();
        source.fill(lava(2000), FluidAction.EXECUTE);
        var at = PUMP.east(viaPipe ? 2 : 1);
        h.setBlock(at, Blocks.CAULDRON);
        if (viaPipe) h.setBlock(PUMP.east(), SinguloBlocks.FLUID_PIPE.get());
        var pump = pump(h);
        int quote = pump.energy().receiveEnergy(10_000, true);
        h.assertTrue(quote > 0 && source.getFluidAmount() == 2000 && h.getBlockState(at).is(Blocks.CAULDRON),
                "空の大釜を見積もれないか、見積もりだけで送液した");
        h.assertTrue(pump.energy().receiveEnergy(10_000, false) == quote && h.getBlockState(at).is(Blocks.LAVA_CAULDRON)
                && pump.energy().receiveEnergy(10_000, false) == 0 && source.getFluidAmount() == 1000,
                "大釜1杯分だけ送液・課金できない");
        h.succeed();
    }
}
