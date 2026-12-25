package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.UsesData;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static io.github.genichimaruo.singulo.fabric.AcceleratorGameTests.supply;
import static io.github.genichimaruo.singulo.fabric.AcceleratorGameTests.take;
import static io.github.genichimaruo.singulo.fabric.TimeCrystalIncubator.CATALYST;
import static io.github.genichimaruo.singulo.fabric.TimeCrystalIncubator.OUTPUT;

public final class CultureRestoration {
    private CultureRestoration() {}

    private static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id)));
    }

    /** Only the unmodified, unused degraded seed comes from the player's vault transfer. */
    public static void append(GameTestHelper h, GameTestSequence seq, Supplier<ItemStack> claim) {
        var world = h.getLevel();
        var vat = h.absolutePos(new BlockPos(3, 2, 3));
        int[] available = {24_000_000};
        seq.thenExecute(() -> {
            var seed = claim.get();
            h.assertTrue(seed.getCount() == 1 && seed.is(item("degraded_time_crystal_seed").getItem())
                    && seed.getComponentsPatch().isEmpty(), "Expected one original unmodified vault seed");
            var block = BuiltInRegistries.BLOCK.get(SinguloFabric.id("time_crystal_incubator"));
            h.assertTrue(world.isEmptyBlock(vat) && world.setBlockAndUpdate(vat, block.defaultBlockState()), "Incubator setup");
            var machine = (TimeCrystalIncubator.Controller) world.getBlockEntity(vat);
            var slots = machine.inventory();
            slots.setItem(0, new ItemStack(Items.AMETHYST_SHARD, 4));
            slots.setItem(1, item("entangled_element"));
            slots.setItem(3, seed);
            slots.setItem(CATALYST, item("bose_condensate_catalyst"));
            h.onEachTick(() -> {
                if (available[0] > 0 && machine.power().getAmount() == 0) {
                    supply(h, vat, 300_000);
                    available[0] -= 300_000;
                }
            });
        }).thenWaitUntil(() -> h.assertTrue(((TimeCrystalIncubator.Controller) world.getBlockEntity(vat))
                .inventory().getItem(OUTPUT).is(item("time_crystal_seed").getItem()), "Loot seed not restored")).thenExecute(() -> {
            var machine = (TimeCrystalIncubator.Controller) world.getBlockEntity(vat);
            var expected = item("time_crystal_seed");
            expected.set(SinguloFabric.USES, new UsesData(0, 8, 0));
            take(h, vat, ItemVariant.of(expected));
            h.assertTrue(machine.inventory().isEmpty() && available[0] == 0 && machine.power().getAmount() == 0,
                    "Unexpected inputs or payment after restoration");
        }).thenWaitUntil(() -> h.assertTrue(((TimeCrystalIncubator.Controller) world.getBlockEntity(vat))
                .inventory().getItem(OUTPUT).is(item("spent_bose_condensate_catalyst").getItem()), "Missing casing"))
                .thenExecute(() -> take(h, vat, item("spent_bose_condensate_catalyst").getItem()));
    }
}
