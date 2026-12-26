package io.github.genichimaruo.singulo.fabric;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.Properties;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.storage.LevelResource;
import team.reborn.energy.api.EnergyStorage;

public final class CableBalanceGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void cableSettingsKeepLongRatesAndRejectInvalidValues(GameTestHelper h) {
        var p = new Properties();
        p.setProperty("horizonCableRate", "5000000000");
        p.setProperty("topologicalCableLoss", "1");
        p.setProperty("superconductingCableRate", "1");
        p.setProperty("minimumCableEfficiency", "0");
        var balance = CableBalance.parse(p);
        h.assertTrue(balance.limits(SinguloFabric.HORIZON_BUS).capacity() == 5_000_000_000L
                && balance.limits(SinguloFabric.TOPOLOGICAL_WIRE).lossPerBlock() == 1
                && balance.limits(SinguloFabric.SUPERCONDUCTING_CABLE).capacity() == 1
                && balance.limits(SinguloFabric.COPPER_WIRE).capacity() == 2000
                && balance.minimumEfficiency() == 0, "Cable settings were truncated or crossed tiers");
        for (String pair : new String[]{"copperCableRate=0", "horizonCableRate=9223372036854775808",
                "topologicalCableLoss=NaN", "superconductingCableLoss=-0.1", "minimumCableEfficiency=1.01"}) {
            var bad = new Properties();
            String[] parts = pair.split("=");
            bad.setProperty(parts[0], parts[1]);
            try {
                CableBalance.parse(bad);
                h.fail("Accepted " + pair);
            } catch (IllegalArgumentException expected) {
                // Server startup falls back to the unmodified cable defaults.
            }
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void worldCableFileControlsActualSmesDelivery(GameTestHelper h) {
        var level = h.getLevel();
        var file = level.getServer().getWorldPath(LevelResource.ROOT).resolve("serverconfig/singulo-cables.properties");
        var p = new Properties();
        try (var reader = Files.newBufferedReader(file)) {
            p.load(reader);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        long rate = Long.parseLong(p.getProperty("copperCableRate", "2000").trim());
        double loss = Double.parseDouble(p.getProperty("copperCableLoss", "0.001"));
        double floor = Double.parseDouble(p.getProperty("minimumCableEfficiency", "0.5"));
        var pos = new BlockPos(1, 2, 2);
        h.setBlock(pos, SinguloFabric.COPPER_WIRE);
        h.setBlock(pos.east(), SinguloFabric.COPPER_WIRE);
        h.setBlock(pos.east(2), SinguloFabric.COPPER_WIRE);
        h.setBlock(pos.east(3), SinguloFabric.SMES_CELL);
        var wire = EnergyStorage.SIDED.find(level, h.absolutePos(pos), Direction.WEST);
        var cell = EnergyStorage.SIDED.find(level, h.absolutePos(pos.east(3)), Direction.WEST);
        h.assertTrue(wire.getCapacity() == rate, "Wire port ignores world rate");
        double efficiency = Math.max(floor, 1 - 2 * loss);
        long expected = (long) (Math.min(rate, 2000L) * efficiency);
        for (boolean commit : new boolean[]{false, true}) {
            h.assertTrue(cell.getAmount() == 0, "Simulation leaked FE");
            try (var tx = Transaction.openOuter()) {
                long paid = wire.insert(2000, tx);
                h.assertTrue(cell.getAmount() == expected && paid >= expected && paid <= Math.min(rate, 2000L)
                        && (expected != 0 || paid == 0), "Unexpected cable payment/delivery " + paid + "/" + cell.getAmount());
                if (commit) tx.commit();
            }
        }
        SinguloFabric.LOGGER.info("World cable test: {} FE/t, loss {}, floor {}, stored {} FE", rate, loss, floor, cell.getAmount());
        h.assertTrue(cell.getAmount() == expected, "Committed FE changed");
        h.succeed();
    }
}
