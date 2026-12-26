package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.energy.LongEnergyStorage;
import io.github.genichimaruo.singulo.forge.JetForgeBlockEntity;
import io.github.genichimaruo.singulo.gravity.ImpactGeneratorBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.reactor.PenroseReactorBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import io.github.genichimaruo.singulo.compat.Capabilities;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class EnergyLifetimeGameTests {
    private static final BlockPos AT = new BlockPos(3, 2, 3);

    private static void set(BlockEntity be, String name, Object value) throws ReflectiveOperationException {
        var field = be.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(be, value);
    }

    private static void retained(GameTestHelper h, Block block, boolean output) throws ReflectiveOperationException {
        h.setBlock(AT, block);
        var level = h.getLevel();
        BlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        if (be instanceof ImpactGeneratorBlockEntity panel) panel.absorb(3);
        if (block == SinguloBlocks.GRAVITY_PANEL_RECEIVER.get()) set(be, "groupDemand", 100L);
        if (be instanceof PenroseReactorBlockEntity controller) {
            controller.forceCore(2000, 0);
            set(be, "buffer", 100L);
        }
        if (be instanceof JetForgeBlockEntity) set(be, "bh", JetForgeBlockEntity.BH_ACTIVE);
        if (block == SinguloBlocks.WORMHOLE_GENERATOR_CORE.get() || block == SinguloBlocks.OBSERVATORY_CORE.get()
                || block == SinguloBlocks.JET_FORGE_CORE.get()) set(be, "formed", true);
        IEnergyStorage face = io.github.genichimaruo.singulo.compat.Capabilities.get(level, Capabilities.EnergyStorage.BLOCK, be.getBlockPos(), null);
        h.assertTrue(face != null && (output ? face.canExtract() && face.extractEnergy(1, true) == 1
                        : face.canReceive() && face.receiveEnergy(1, true) == 1), "使用中の電力の口を用意できない " + block);
        // 取り外した直前の窓口をほかの装置が覚えていても、もう電力は動かない。
        level.removeBlockEntity(be.getBlockPos());
        h.assertTrue(be.isRemoved(), "装置が外れていない");
        int before = face.getEnergyStored();
        int simulated = output ? face.extractEnergy(1, true) : face.receiveEnergy(1, true);
        int moved = output ? face.extractEnergy(1, false) : face.receiveEnergy(1, false);
        h.assertTrue(!face.canReceive() && !face.canExtract() && simulated == 0 && moved == 0 && face.getEnergyStored() == before,
                "撤去した装置との間で電力が移動した " + block + " 予測=" + simulated + " 実行=" + moved);
        if (face instanceof LongEnergyStorage high) {
            h.assertTrue(high.extractLong(Long.MAX_VALUE, false) == 0 && high.receiveLong(Long.MAX_VALUE, false) == 0,
                    "撤去した装置の大容量の窓口が開いたまま " + block);
        }
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void removedMachineClosesItsEnergyFace(GameTestHelper h) throws ReflectiveOperationException {
        retained(h, SinguloBlocks.MACHINES.get(MachineType.COMPRESSOR).get(), false);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void removedDockClosesItsEnergyFace(GameTestHelper h) throws ReflectiveOperationException {
        retained(h, SinguloBlocks.STANDBY_DOCK.get(), false);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void removedLiftClosesItsEnergyFace(GameTestHelper h) throws ReflectiveOperationException {
        retained(h, SinguloBlocks.GRAVITY_LIFT.get(), false);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void removedObservatoryClosesItsEnergyFace(GameTestHelper h) throws ReflectiveOperationException {
        retained(h, SinguloBlocks.OBSERVATORY_CORE.get(), false);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void removedWormholeGeneratorClosesItsEnergyFace(GameTestHelper h) throws ReflectiveOperationException {
        retained(h, SinguloBlocks.WORMHOLE_GENERATOR_CORE.get(), false);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void removedJetForgeClosesItsEnergyFace(GameTestHelper h) throws ReflectiveOperationException {
        retained(h, SinguloBlocks.JET_FORGE_CORE.get(), false);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void removedGravityReceiverClosesItsEnergyFace(GameTestHelper h) throws ReflectiveOperationException {
        retained(h, SinguloBlocks.GRAVITY_PANEL_RECEIVER.get(), false);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void removedImpactPanelClosesItsEnergyFace(GameTestHelper h) throws ReflectiveOperationException {
        retained(h, SinguloBlocks.IMPACT_GENERATOR.get(), true);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void removedReactorClosesItsEnergyFace(GameTestHelper h) throws ReflectiveOperationException {
        retained(h, SinguloBlocks.CORE_CONTROLLER.get(), true);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void removedCreativeSourceClosesItsEnergyFace(GameTestHelper h) throws ReflectiveOperationException {
        retained(h, SinguloBlocks.CREATIVE_ENERGY_SOURCE.get(), true);
    }
}
