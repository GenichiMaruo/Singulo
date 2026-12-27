package io.github.genichimaruo.singulo.test.harness;

import io.github.genichimaruo.singulo.test.AssemblerPowerGameTests;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Loaded only in the regression-test server, before the registries freeze. */
public final class ParityBootstrap implements ModInitializer {
    public static final List<BiConsumer<Level, List<BlockPos>>> EXPLOSION = new CopyOnWriteArrayList<>();

    @Override
    public void onInitialize() {
        ParityEvents.register();
        ServerLifecycleEvents.SERVER_STARTING.register(QuietLog::start);
        ServerLifecycleEvents.SERVER_STARTED.register(TestReports::start);
        ServerTickEvents.END_SERVER_TICK.register(TestReports::watch);
        ServerLifecycleEvents.SERVER_STOPPING.register(TestReports::beforeShutdown);
        ServerLifecycleEvents.SERVER_STOPPED.register(TestReports::stop);
        AssemblerPowerGameTests.registerAddonItems();
        var caps = new ParityCapabilities();
        io.github.genichimaruo.singulo.android.CargoSettlementGameTests.register(caps);
        io.github.genichimaruo.singulo.android.work.AndroidEndpointApiGameTests.registerEndpointFace(caps);
        io.github.genichimaruo.singulo.android.work.StorageViewGameTests.registerTestStorage(caps);
        io.github.genichimaruo.singulo.cable.CableSafetyGameTests.registerSink(caps);
        io.github.genichimaruo.singulo.pipe.FluidPumpGameTests.registerTestTank(caps);
        io.github.genichimaruo.singulo.pipe.PumpSettlementGameTests.registerSource(caps);
        io.github.genichimaruo.singulo.test.EnergyDeliveryGameTests.registerLoads(caps);
        io.github.genichimaruo.singulo.test.FluidExportGameTests.registerFluidSink(caps);
        io.github.genichimaruo.singulo.test.IdleEjectionGameTests.registerCounter(caps);
        io.github.genichimaruo.singulo.test.ItemExportGameTests.registerItemSink(caps);
        io.github.genichimaruo.singulo.test.MachineReportGameTests.registerMachineReport(caps);
        io.github.genichimaruo.singulo.test.PortIdleGameTests.register(caps);
        io.github.genichimaruo.singulo.test.WormholeRouteGameTests.registerPowerChest(caps);
    }
}
