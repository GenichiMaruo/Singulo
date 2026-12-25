package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import io.github.genichimaruo.singulo.item.UsesData;

public final class TimeCrystalIncubatorGameTests implements FabricGameTest, ModInitializer {
    private static TimeCrystalIncubator block;

    @Override public void onInitialize() { block = TimeCrystalIncubator.registerIsolated(); }

    @GameTest(template = "singulo:accelerator_bay", timeoutTicks = 15_000)
    public void incubatorSuppliesOriginalEncapsulator(GameTestHelper h) {
        new TimeCrystalSupply(h).run();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 10_100)
    public void originalIncubatorGrowsPureAdjustedCatalystAndReturnsSpentShell(GameTestHelper h) {
        var level = h.getLevel();
        var relative = new BlockPos(3, 2, 3);
        h.setBlock(relative, block);
        TimeCrystalIncubator.Controller machine = h.getBlockEntity(relative);
        var recipe = level.getRecipeManager().getAllRecipesFor(SinguloFabric.MACHINE_RECIPE).stream()
                .filter(r -> r.id().equals(SinguloFabric.id("time_crystal_incubator/time_crystal_catalyst"))).findFirst().orElseThrow().value();
        h.assertTrue(recipe.time() == 9600 && recipe.energy() == 30000 && recipe.stage() == 4
                && recipe.ingredients().getLast().uses() == 36000 && recipe.ingredients().getLast().tier() == 3,
                "The isolated profile did not expose the exact original recipe/time/energy/tier");
        var current = new java.util.concurrent.atomic.AtomicReference<>(machine);
        var inv = machine.inventory();
        inv.setItem(0, chargedSeed(8, 8));
        inv.setItem(1, new ItemStack(Items.ECHO_SHARD));
        inv.setItem(2, item("entangled_element").copyWithCount(2));
        inv.setItem(3, item("phase_sync_plate"));
        var bose = item("bose_condensate_catalyst");
        h.assertTrue(!inv.canPlaceItem(4, bose) && inv.canPlaceItem(TimeCrystalIncubator.CATALYST, bose)
                && !inv.canPlaceItem(TimeCrystalIncubator.OUTPUT, item("time_crystal_catalyst"))
                && !inv.canPlaceItem(TimeCrystalIncubator.CATALYST, chargedSeed(0, 8)),
                "Incubator port changed the original material, catalyst or output slot roles");
        inv.setItem(TimeCrystalIncubator.CATALYST, bose);
        feed(machine, 15000);
        boolean[] feeding = {false};
        long[] exactFull = {0};
        h.onEachTick(() -> {
            var now = current.get();
            if (!feeding[0] || now.power().getAmount() != 0 || !now.inventory().getItem(TimeCrystalIncubator.OUTPUT).isEmpty()) return;
            int input = now.underpoweredTicks() < 120 ? 15000 : 30000;
            if (input == 30000) exactFull[0]++;
            feed(now, input);
        });
        h.startSequence().thenIdle(8).thenExecute(() -> {
                    h.assertTrue(machine.progress() == 0 && machine.power().getAmount() == 15000 && machine.loaded().is(bose.getItem()),
                            "An exhausted seed ran, consumed FE, or failed to retain the real loaded Bose catalyst");
                    inv.setItem(0, chargedSeed(7, 8));
                    feeding[0] = true;
                }).thenWaitUntil(() -> h.assertTrue(machine.progress() >= 500, "Genuine 9,600-tick growth did not begin"))
                .thenExecute(() -> {
                    int before = machine.progress();
                    var saved = machine.saveWithoutMetadata(level.registryAccess());
                    h.setBlock(relative, net.minecraft.world.level.block.Blocks.AIR);
                    // Restore the same machine item state after recreation without counting teardown's inventory drops as output.
                    for (var drop : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                            new net.minecraft.world.phys.AABB(h.absolutePos(relative)).inflate(2))) drop.discard();
                    h.setBlock(relative, block);
                    TimeCrystalIncubator.Controller replica = h.getBlockEntity(relative);
                    replica.loadWithComponents(saved, level.registryAccess());
                    h.assertTrue(replica.progress() == before && replica.underpoweredTicks() == 120 && replica.loaded().is(bose.getItem()),
                            "Saved incubator lost progress, impurity or loaded catalyst");
                    // Do not reuse the detached source after confirming the real type and serialized state.
                    current.set(replica);
                }).thenWaitUntil(() -> h.assertTrue(current.get().inventory().getItem(TimeCrystalIncubator.OUTPUT).is(item("time_crystal_catalyst").getItem()),
                        "Original incubator did not finish after the actual powered ticks"))
                .thenExecute(() -> {
                    var finished = current.get();
                    var stock = finished.inventory();
                    var result = stock.getItem(TimeCrystalIncubator.OUTPUT);
                    h.assertTrue(result.getCount() == 1 && new UsesData(0, 53325, 0).equals(result.get(SinguloFabric.USES))
                            && stock.getItem(0).is(item("degraded_time_crystal_seed").getItem())
                            && new UsesData(0, 0, 1).equals(stock.getItem(0).get(SinguloFabric.USES))
                            && stock.getItem(1).isEmpty() && stock.getItem(2).isEmpty() && stock.getItem(3).isEmpty()
                            && finished.loaded().isEmpty() && finished.pendingReturns() == 1 && exactFull[0] == 9480,
                            "Output lifetime, charged seed, paid tick count or shell conservation differs from original rules: " + exactFull[0]);
                    stock.removeItem(TimeCrystalIncubator.OUTPUT, 1);
                }).thenWaitUntil(() -> h.assertTrue(current.get().inventory().getItem(TimeCrystalIncubator.OUTPUT)
                        .is(item("spent_bose_condensate_catalyst").getItem()), "Spent casing did not drain into the real original output slot"))
                .thenSucceed();
    }

    private static void feed(TimeCrystalIncubator.Controller machine, long amount) {
        try (var tx = Transaction.openOuter()) { machine.power().insert(amount, tx); tx.commit(); }
    }
    private static ItemStack item(String key) { return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(key))); }
    private static ItemStack chargedSeed(int used, int max) {
        var seed = item("time_crystal_seed");
        seed.set(SinguloFabric.USES, new UsesData(used, max, 0));
        return seed;
    }
}
