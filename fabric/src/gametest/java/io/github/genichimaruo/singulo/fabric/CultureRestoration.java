package io.github.genichimaruo.singulo.fabric;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** The same saved barrel holds the earned drops and the actual electronics outputs. */
public final class CultureRestoration {
    private static final List<String> PARTS = List.of("superconducting_coil", "entangled_element",
            "optical_lattice_substrate", "quantum_computing_module", "phase_sync_plate", "bose_condensate_catalyst");
    private static final int[] PRODUCED = {9, 5, 6, 1, 0, 0};
    private static final int[] READY = {7, 5, 5, 1, 1, 3};
    private static final int[] LEFT = {5, 0, 0, 0, 0, 0};

    private CultureRestoration() {}

    private static Item item(String id) { return BuiltInRegistries.ITEM.getOptional(SinguloFabric.id(id)).orElseThrow(); }

    // In the saved arena chunk, clear of the collector, barrel and encounter.
    public static BlockPos coolerSite(BlockPos collector) { return collector.north(10); }

    public static void prepare(GameTestHelper h, GameTestSequence seq, BlockPos site, Supplier<Container> barrel) {
        var batch = CompactorElectronics.forCulture(h, coolerSite(site));
        DeepSeaCollectorGameTests.pauseForRestart(h, seq, site);
        seq.thenWaitUntil(() -> {
            for (int i = 0; i < PARTS.size(); i++)
                h.assertTrue(batch.countItem(item(PARTS.get(i))) == PRODUCED[i], "Missing manufactured " + PARTS.get(i));
        }).thenExecute(() -> {
            var stock = barrel.get();
            for (int i = 0; i < batch.getContainerSize(); i++) {
                var output = batch.removeItem(i, 64);
                int slot = 2 + PARTS.indexOf(BuiltInRegistries.ITEM.getKey(output.getItem()).getPath());
                h.assertTrue(slot >= 2 && stock.getItem(slot).isEmpty(), "Invalid or repeated deposit");
                stock.setItem(slot, output);
            }
            h.assertTrue(batch.isEmpty(), "Untransferred electronics");
            verify(h, stock, PRODUCED);
            System.out.println("SINGULO_CULTURE_STOCK_OK pressure=1+30/60 paused=15 coils=9 elements=5 optics=6 module=1");
        });
    }

    private static void verify(GameTestHelper h, Container stock, int[] counts) {
        for (int i = 0; i < PARTS.size(); i++)
            h.assertTrue(stock.countItem(item(PARTS.get(i))) == counts[i], "Unexpected balance for " + PARTS.get(i));
    }

    public static void append(GameTestHelper h, GameTestSequence seq, BlockPos site, Supplier<Container> barrel,
                              Supplier<ItemStack> seed, Supplier<ItemStack> nucleus) {
        var cold = new CultureColdSupply(h);
        seq.thenExecute(() -> {
            var stock = barrel.get();
            verify(h, stock, PRODUCED);
            cold.start(coolerSite(site), stock.removeItem(2, 2), stock.removeItem(4, 1));
        });
        var harvested = DeepSeaCollectorGameTests.resumeForShell(h, seq, site);
        var shell = AcceleratorGameTests.appendShell(h, seq, false, () -> {
            var stock = barrel.get();
            var type = VoidCollector.Kind.DEEP_SEA.product;
            int earned = stock.countItem(type);
            h.assertTrue(earned >= 2 && earned <= 4 && stock.getItem(1).is(type)
                    && harvested.countItem(type) == 2, "Saved reward or renewable source missing");
            // Always exercise both sources, including a maximum roll. Keep surplus drops in the barrel.
            h.assertTrue(harvested.addItem(stock.removeItem(1, 2)).isEmpty() && stock.countItem(type) == earned - 2,
                    "Pressure stock transfer");
            var four = harvested.removeItem(0, 4);
            h.assertTrue(four.is(type) && four.getCount() == 4 && harvested.isEmpty(), "Incorrect pressure delivery");
            System.out.println("SINGULO_CULTURE_PRESSURE_OK earned=" + earned + " collected=2 used=4 supplied=0 left=" + (earned - 2));
            return four;
        });
        seq.thenWaitUntil(() -> h.assertTrue(cold.complete(), "Cold production incomplete")).thenExecute(() -> {
            var stock = barrel.get();
            cold.deposit(stock);
            verify(h, stock, READY);
        });
        var station = new TimeCrystalSupply(h, (id, count) -> {
            int index = PARTS.indexOf(id);
            h.assertTrue(index >= 0, "Unexpected board input " + id);
            var taken = barrel.get().removeItem(index + 2, count);
            h.assertTrue(taken.is(item(id)) && taken.getCount() == count, "Missing saved input " + id);
            return taken;
        }).fromVault(seq, seed, nucleus);
        VesselAssemblyGameTests.encapsulate(h, seq, h.absolutePos(new BlockPos(35, 1, 15)), shell, station);
    }

    public static void verifySpent(GameTestHelper h, Container stock, BlockPos site) {
        var machine = (VoidCollector) h.getLevel().getBlockEntity(site);
        h.assertTrue(machine.isEmpty() && VoidCollector.waterDepth(h.getLevel(), site) == 15
                && !machine.getBlockState().getValue(VoidCollector.LIT), "Collector produced while stopped");
        verify(h, stock, LEFT);
        h.assertTrue(stock.countItem(item("cold_atoms")) == 1 && stock.countItem(item("degraded_cold_atom_trap")) == 1,
                "Cold production surplus changed");
        System.out.println("SINGULO_CULTURE_SPENT_OK coils=4 elements=5 optics=6 module=1 plate=1 bose=3 leftCoils=5 leftOptics=0");
    }
}
