package io.github.genichimaruo.singulo.control;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ControllerRemovalGameTests {
    @GameTest(setupTicks = 20, template = "empty")
    public static void removedControllerCannotTakeMoreEnergy(GameTestHelper h) {
        var controller = new FactoryControllerBlockEntity(h.absolutePos(new BlockPos(2, 2, 2)),
                SinguloBlocks.FACTORY_CONTROLLER.get().defaultBlockState());
        controller.setLevel(h.getLevel());
        var input = controller.energy();
        h.assertTrue(input.receiveEnergy(25, false) == 25, "設置中の端末に充電できない");
        controller.setRemoved();
        int quote = input.receiveEnergy(100, true);
        int received = input.receiveEnergy(100, false);
        h.assertTrue(quote == 0 && received == 0 && !input.canReceive() && input.getEnergyStored() == 25,
                "撤去した端末が受電した " + quote + "/" + received);
        controller.clearRemoved();
        h.assertTrue(input.canReceive() && input.receiveEnergy(100, false) == 100 && input.getEnergyStored() == 125,
                "読み込み後も受電が止まっている");
        h.succeed();
    }
}
