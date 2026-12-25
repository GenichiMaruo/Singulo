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
        int[] half = {1}, full = {0}; // The first half tick is already in storage.
        h.onEachTick(() -> {
            var now = current.get();
            if (!feeding[0] || now.power().getAmount() != 0 || !now.inventory().getItem(TimeCrystalIncubator.OUTPUT).isEmpty()) return;
            // Drive the supply independently of the machine's progress and diagnostic counters.
            if (half[0] < 120) {
                feed(now, 15_000);
                half[0]++;
            } else if (full[0] < 9_540) {
                feed(now, 30_000);
                full[0]++;
            }
        });
        h.startSequence().thenIdle(8).thenExecute(() -> {
                    h.assertTrue(machine.progress() == 0 && machine.power().getAmount() == 15000 && machine.loaded().is(bose.getItem()),
                            "An exhausted seed ran, consumed FE, or failed to retain the real loaded Bose catalyst");
                    inv.setItem(0, chargedSeed(7, 8));
                }).thenWaitUntil(() -> h.assertTrue(machine.power().getAmount() == 0, "Half tick unpaid"))
                .thenExecute(() -> {
                    var saved = machine.saveWithoutMetadata(level.registryAccess());
                    h.assertTrue(machine.progress() == 0 && saved.getDouble("work_fraction") == 0.5
                            && machine.underpoweredTicks() == 1 && machine.loaded().is(bose.getItem())
                            && ItemStack.matches(inv.getItem(0), chargedSeed(7, 8)), "Half tick advanced or consumed inputs");
                    var pos = h.absolutePos(relative);
                    level.removeBlockEntity(pos);
                    var replica = (TimeCrystalIncubator.Controller) block.newBlockEntity(pos, level.getBlockState(pos));
                    level.setBlockEntity(replica);
                    replica.loadWithComponents(saved, level.registryAccess());
                    current.set(replica);
                }).thenIdle(5).thenExecute(() -> {
                    var resumed = current.get();
                    h.assertTrue(resumed.progress() == 0 && resumed.power().getAmount() == 0
                            && resumed.saveWithoutMetadata(level.registryAccess()).getDouble("work_fraction") == 0.5
                            && resumed.underpoweredTicks() == 1 && resumed.inventory().getItem(TimeCrystalIncubator.OUTPUT).isEmpty(),
                            "Unpowered reload lost or duplicated paid work");
                    feeding[0] = true;
                }).thenWaitUntil(() -> h.assertTrue(current.get().progress() >= 500, "Genuine 9,600-tick growth did not begin"))
                .thenExecute(() -> {
                    var running = current.get();
                    int before = running.progress();
                    var saved = running.saveWithoutMetadata(level.registryAccess());
                    h.assertTrue(half[0] == 120 && before == 60 + full[0] - running.power().getAmount() / 30_000
                            && saved.getDouble("work_fraction") == 0, "Half-power ticks counted as full work");
                    h.setBlock(relative, net.minecraft.world.level.block.Blocks.AIR);
                    // Restore the same machine item state after recreation without counting teardown's inventory drops as output.
                    for (var drop : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                            new net.minecraft.world.phys.AABB(h.absolutePos(relative)).inflate(2))) drop.discard();
                    h.setBlock(relative, block);
                    TimeCrystalIncubator.Controller replica = h.getBlockEntity(relative);
                    replica.loadWithComponents(saved, level.registryAccess());
                    h.assertTrue(replica.progress() == before && replica.underpoweredTicks() == 120 && replica.loaded().is(bose.getItem()),
                            "Saved incubator lost progress, supply history or loaded catalyst");
                    // Do not reuse the detached source after confirming the real type and serialized state.
                    current.set(replica);
                }).thenWaitUntil(() -> h.assertTrue(current.get().inventory().getItem(TimeCrystalIncubator.OUTPUT).is(item("time_crystal_catalyst").getItem()),
                        "Original incubator did not finish after the actual powered ticks"))
                .thenExecute(() -> {
                    var finished = current.get();
                    var stock = finished.inventory();
                    var result = stock.getItem(TimeCrystalIncubator.OUTPUT);
                    h.assertTrue(result.getCount() == 1 && ItemStack.matches(result, item("time_crystal_catalyst"))
                            && new UsesData(0, 54_000, 0).equals(((PortCatalystItem) result.getItem()).data(result))
                            && stock.getItem(0).is(item("degraded_time_crystal_seed").getItem())
                            && new UsesData(0, 0, 1).equals(stock.getItem(0).get(SinguloFabric.USES))
                            && stock.getItem(1).isEmpty() && stock.getItem(2).isEmpty() && stock.getItem(3).isEmpty()
                            && finished.loaded().isEmpty() && finished.pendingReturns() == 1
                            && full[0] == 9_540 && finished.power().getAmount() == 0 && finished.progress() == 0,
                            "Output lifetime, seed, paid ticks or shell conservation changed: " + full[0]);
                    AcceleratorGameTests.take(h, h.absolutePos(relative), result.getItem());
                }).thenWaitUntil(() -> h.assertTrue(current.get().inventory().getItem(TimeCrystalIncubator.OUTPUT)
                        .is(item("spent_bose_condensate_catalyst").getItem()), "Spent casing did not drain into the real original output slot"))
                .thenExecute(() -> {
                    var finished = current.get();
                    AcceleratorGameTests.take(h, h.absolutePos(relative), item("spent_bose_condensate_catalyst").getItem());
                    h.assertTrue(finished.pendingReturns() == 0 && finished.inventory().getItem(TimeCrystalIncubator.OUTPUT).isEmpty(),
                            "Duplicate return after growth");
                    System.out.println("SINGULO_INCUBATOR_POWER_OK half=" + half[0] + " full=" + full[0]
                            + " FE=" + (half[0] * 15_000 + full[0] * 30_000) + " life=54000 fraction=0.5 reload=2 casing=1");
                }).thenSucceed();
    }

    private static void feed(TimeCrystalIncubator.Controller machine, long amount) {
        try (var tx = Transaction.openOuter()) {
            if (machine.power().insert(amount, tx) != amount) throw new IllegalStateException("Unexpected FE rejection");
            tx.commit();
        }
    }
    private static ItemStack item(String key) { return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(key))); }
    private static ItemStack chargedSeed(int used, int max) {
        var seed = item("time_crystal_seed");
        seed.set(SinguloFabric.USES, new UsesData(used, max, 0));
        return seed;
    }
}
