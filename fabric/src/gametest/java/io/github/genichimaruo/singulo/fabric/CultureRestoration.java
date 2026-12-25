package io.github.genichimaruo.singulo.fabric;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;

/** Join the existing shell, crystal and forge fixtures in one world with the actual saved rewards. */
public final class CultureRestoration {
    private CultureRestoration() {}

    public static void append(GameTestHelper h, GameTestSequence seq, Supplier<ItemStack> seed,
                              Supplier<ItemStack> nucleus, Supplier<ItemStack> pressure) {
        var shell = AcceleratorGameTests.appendShell(h, seq, false, () -> {
            var crystals = pressure.get();
            int earned = crystals.getCount();
            var type = BuiltInRegistries.ITEM.get(SinguloFabric.id("pressure_crystal"));
            h.assertTrue(crystals.is(type) && earned >= 2 && earned <= 4, "Direct pressure roll");
            var bag = new SimpleContainer(crystals);
            int supplied = 4 - earned;
            if (supplied > 0) h.assertTrue(bag.addItem(new ItemStack(type, supplied)).isEmpty(), "Pressure supplement");
            System.out.println("SINGULO_CULTURE_PRESSURE_OK earned=" + earned + " supplied=" + supplied);
            return bag.removeItem(0, 4);
        });
        var station = new TimeCrystalSupply(h).fromVault(seq, seed, nucleus);
        VesselAssemblyGameTests.encapsulate(h, seq, h.absolutePos(new BlockPos(35, 1, 15)), shell, station);
    }
}
