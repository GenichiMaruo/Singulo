package io.github.genichimaruo.singulo.pipe;

import io.github.genichimaruo.singulo.compat.TransactionalFluidTank;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.neoforged.neoforge.transfer.energy.SimpleEnergyHandler;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = Singulo.MODID)
public final class PumpSettlementGameTests {
    private static final BlockPos AT = new BlockPos(3, 2, 3);

    /** 見積もりの後で他の負荷にも電力を使い、最初の支払いだけ満額に届かない電源。 */
    private static final class Source extends ChestBlockEntity {
        final SimpleEnergyHandler power;
        final TransactionalFluidTank tank;

        Source(BlockPos pos, int stored, int firstPayment, TransactionalFluidTank tank) {
            super(pos, Blocks.CHEST.defaultBlockState());
            this.tank = tank;
            power = new SimpleEnergyHandler(stored, 0, stored, stored) {
                boolean first = true;
                @Override public int extract(int amount, TransactionContext tx) {
                    // 上限なしの問い合わせは見積もり。額を決めた引き出しが支払い。
                    if (amount != Integer.MAX_VALUE && first) {
                        first = false;
                        amount = Math.min(amount, firstPayment);
                    }
                    return super.extract(amount, tx);
                }
            };
        }
    }

    @SubscribeEvent
    public static void registerSource(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.Energy.BLOCK, BlockEntityType.CHEST,
                (chest, side) -> chest instanceof Source source ? source.power : null);
        event.registerBlockEntity(Capabilities.Fluid.BLOCK, BlockEntityType.CHEST,
                (chest, side) -> chest instanceof Source source ? source.tank : null);
    }

    /** 満額を払えなかった取水は、液体も電力も元のまま。次の取水は、足りなかった分を引きずらない。 */
    private static void check(GameTestHelper h, int amount, int price, int firstPayment) {
        var level = h.getLevel();
        var registries = level.registryAccess();
        h.setBlock(AT, SinguloBlocks.FLUID_PUMP.get());
        FluidPumpBlockEntity pump = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        var tank = new TransactionalFluidTank(1000);
        tank.fill(new FluidStack(Fluids.WATER, amount), FluidAction.EXECUTE);
        var pos = AT.relative(pump.intake());
        h.setBlock(pos, Blocks.CHEST);
        var source = new Source(h.absolutePos(pos), price, firstPayment, tank);
        level.setBlockEntity(source);
        level.invalidateCapabilities(source.getBlockPos());
        var outlet = pump.outlet(pump.intake().getOpposite());
        var first = outlet.drain(amount, FluidAction.EXECUTE);
        h.assertTrue(first.isEmpty() && tank.getFluidAmount() == amount && source.power.getAmountAsInt() == price,
                "満額に届かない支払いで取水したか、電力を失った " + first.getAmount() + " mB 残 " + source.power.getAmountAsInt() + " FE");
        io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(pump, pump.saveCustomOnly(registries), registries);
        h.assertTrue(outlet.drain(amount, FluidAction.SIMULATE).getAmount() == amount && tank.getFluidAmount() == amount
                && source.power.getAmountAsInt() == price, "見積もりが取水・支払いを行った");
        var second = outlet.drain(amount, FluidAction.EXECUTE);
        h.assertTrue(second.getAmount() == amount && tank.isEmpty() && source.power.getAmountAsInt() == 0
                && !pump.saveCustomOnly(registries).contains("energy") && !pump.saveCustomOnly(registries).contains("pending"),
                "再読込後の取水が過不足なく終わらない " + second.getAmount() + "/" + amount + " mB");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void shortStartupPaymentLeavesFluidAndPower(GameTestHelper h) {
        check(h, 1, 100, 40);
    }

    @GameTest(template = "empty", batch = "pump_partial_payment")
    public static void shortPaymentAtFixedPriceLeavesFluidAndPower(GameTestHelper h) {
        double price = ServerConfig.PUMP_FE_PER_MB.getAsDouble();
        try {
            ServerConfig.PUMP_FE_PER_MB.set(3.0);
            check(h, 3, 9, 8);
        } finally {
            ServerConfig.PUMP_FE_PER_MB.set(price);
        }
    }
}
