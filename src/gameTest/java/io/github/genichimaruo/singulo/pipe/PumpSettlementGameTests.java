package io.github.genichimaruo.singulo.pipe;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = Singulo.MODID)
public final class PumpSettlementGameTests {
    private static final BlockPos AT = new BlockPos(3, 2, 3);

    /** 見積もりの後で他の負荷にも電力を使い、最初の引き出しだけ満額に届かない電源。 */
    private static final class Source extends ChestBlockEntity {
        final EnergyStorage power;
        final FluidTank tank;

        Source(BlockPos pos, int stored, int firstPayment, int refund, FluidTank tank) {
            super(pos, Blocks.CHEST.defaultBlockState());
            this.tank = tank;
            power = new EnergyStorage(stored, refund, stored, stored) {
                boolean first = true;
                @Override public int extractEnergy(int amount, boolean simulate) {
                    if (!simulate && first) {
                        first = false;
                        amount = Math.min(amount, firstPayment);
                    }
                    return super.extractEnergy(amount, simulate);
                }
            };
        }
    }

    @SubscribeEvent
    public static void registerSource(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, BlockEntityType.CHEST,
                (chest, side) -> chest instanceof Source source ? source.power : null);
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, BlockEntityType.CHEST,
                (chest, side) -> chest instanceof Source source ? source.tank : null);
    }

    private static void check(GameTestHelper h, int amount, int price, int firstPayment, int refund, int firstDelivery) {
        var level = h.getLevel();
        var registries = level.registryAccess();
        h.setBlock(AT, SinguloBlocks.FLUID_PUMP.get());
        FluidPumpBlockEntity pump = h.getBlockEntity(AT);
        var tank = new FluidTank(1000);
        tank.fill(new FluidStack(Fluids.WATER, amount), FluidAction.EXECUTE);
        var pos = AT.relative(pump.intake());
        h.setBlock(pos, Blocks.CHEST);
        var source = new Source(h.absolutePos(pos), price, firstPayment, refund, tank);
        level.setBlockEntity(source);
        level.invalidateCapabilities(source.getBlockPos());
        var outlet = pump.outlet(pump.intake().getOpposite());
        h.assertTrue(outlet.drain(amount, FluidAction.SIMULATE).getAmount() == amount && tank.getFluidAmount() == amount
                && source.power.getEnergyStored() == price, "見積もりが取水・支払いを行った");
        var first = outlet.drain(amount, FluidAction.EXECUTE);
        h.assertTrue(first.getAmount() == firstDelivery && tank.isEmpty(), "初回の引き出し量が違う");
        pump.loadCustomOnly(pump.saveCustomOnly(registries), registries);
        int remainder = amount - firstDelivery;
        var second = outlet.drain(remainder, FluidAction.EXECUTE);
        h.assertTrue(second.getAmount() == remainder && first.getAmount() + second.getAmount() == amount
                && source.power.getEnergyStored() == 0 && !pump.saveCustomOnly(registries).contains("energy")
                && !pump.saveCustomOnly(registries).contains("pending"),
                "返せない電力を再読込後の支払いに充てられない 残り " + second.getAmount() + "/" + remainder + " mB");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pumpKeepsPartialStartupPaymentWhenSupplierCannotRefund(GameTestHelper h) {
        check(h, 1, 100, 40, 0, 0);
    }

    @GameTest(template = "empty", batch = "pump_partial_payment")
    public static void pumpOnlyRetainsTheRejectedPartOfARefund(GameTestHelper h) {
        double price = ServerConfig.PUMP_FE_PER_MB.getAsDouble();
        try {
            ServerConfig.PUMP_FE_PER_MB.set(3.0);
            check(h, 3, 9, 8, 1, 2);
        } finally {
            ServerConfig.PUMP_FE_PER_MB.set(price);
        }
    }
}
