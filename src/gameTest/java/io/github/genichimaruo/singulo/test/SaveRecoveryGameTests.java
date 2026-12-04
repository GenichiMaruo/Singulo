package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.machine.CryogenicTurbineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.reactor.PenroseReactorBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.wormhole.WormholeMouthBlockEntity;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class SaveRecoveryGameTests {
    @GameTest(template = "empty")
    public static void machinesKeepTheirSlotsWhenSavedSizeIsWrong(GameTestHelper h) {
        var registry = h.getLevel().registryAccess();
        BlockPos at = new BlockPos(2, 1, 2);
        h.setBlock(at, SinguloBlocks.CRYOGENIC_TURBINE.get());
        CryogenicTurbineBlockEntity turbine = h.getBlockEntity(at, CryogenicTurbineBlockEntity.class);
        turbine.items().setStackInSlot(1, new ItemStack(Items.IRON_INGOT, 3));
        var turbineTag = turbine.saveWithoutMetadata(registry);
        for (int size : new int[]{1, -1, 100}) {
            turbineTag.getCompoundOrEmpty("items").putInt("Size", size);
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(turbine, turbineTag, registry);
            h.assertTrue(turbine.items().getSlots() == 2 && turbine.items().getStackInSlot(1).getCount() == 3,
                    "Turbine lost its output slot or stack");
            h.assertTrue(turbineTag.getCompoundOrEmpty("items").getIntOr("Size", Integer.MIN_VALUE) == size, "Load modified the caller's tag");
        }

        h.setBlock(at, SinguloBlocks.MACHINES.get(MachineType.KILN).get());
        MachineBlockEntity kiln = h.getBlockEntity(at, MachineBlockEntity.class);
        kiln.items().setStackInSlot(kiln.type().outputSlot(), new ItemStack(Items.BRICK, 3));
        var kilnTag = kiln.saveWithoutMetadata(registry);
        kilnTag.getCompoundOrEmpty("items").putInt("Size", -1);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(kiln, kilnTag, registry);
        h.assertTrue(kiln.items().getStackInSlot(kiln.type().outputSlot()).getCount() == 3, "Machine stock lost its output");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void reactorResumesWithIncompleteCollapseState(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos at = new BlockPos(2, 1, 2), nearby = at.east();
        h.setBlock(at, SinguloBlocks.CORE_CONTROLLER.get());
        h.setBlock(nearby, Blocks.STONE);
        PenroseReactorBlockEntity reactor = h.getBlockEntity(at, PenroseReactorBlockEntity.class);
        var saved = reactor.saveWithoutMetadata(level.registryAccess());
        saved.putLong("collapse_start", level.getGameTime());
        saved.putLongArray("collapse_pos", new long[]{h.absolutePos(nearby).asLong(), reactor.getBlockPos().asLong()});
        saved.putIntArray("collapse_state", new int[]{Block.getId(Blocks.STONE.defaultBlockState())});
        saved.putInt("collapse_done", -1);
        saved.putInt("spin_target", PenroseReactorBlockEntity.SPIN_TARGETS.length);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(reactor, saved, level.registryAccess());
        h.assertTrue(reactor.spinTargetIndex() == PenroseReactorBlockEntity.SPIN_TARGETS.length - 1,
                "Operating reactor would index beyond the last spin setting");
        h.assertTrue(reactor.collapseState(0).is(Blocks.STONE) && reactor.collapseState(1).isAir(),
                "Collapse renderer cannot read every saved position");
        PenroseReactorBlockEntity.serverTick(level, reactor.getBlockPos(), reactor.getBlockState(), reactor);
        h.assertTrue(level.getBlockState(h.absolutePos(nearby)).isAir(), "Collapse failed to resume at the first position");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void wormholeKeepsEntitySearchWithinItsMaximumRadius(GameTestHelper h) {
        BlockPos at = new BlockPos(2, 1, 2);
        h.setBlock(at, SinguloBlocks.WORMHOLE_MOUTH.get());
        WormholeMouthBlockEntity mouth = h.getBlockEntity(at, WormholeMouthBlockEntity.class);
        var registry = h.getLevel().registryAccess();
        var saved = mouth.saveWithoutMetadata(registry);
        saved.putInt("size", Integer.MAX_VALUE);
        saved.putInt("target", Integer.MAX_VALUE);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(mouth, saved, registry);
        h.assertTrue(mouth.size() == WormholeMouthBlockEntity.MAX_SIZE && mouth.targetSize() == mouth.size(),
                "Oversized throat would search for entities outside the supported area");
        saved.putInt("size", -1);
        saved.putInt("target", -1);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(mouth, saved, registry);
        h.assertTrue(mouth.size() == 0 && mouth.targetSize() == 1, "Closed throat lost its valid target");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void monitorKeepsReadablePartsOfAnOldReport(GameTestHelper h) {
        var report = new CompoundTag();
        report.putByte("state", (byte) MachineReport.State.BROKEN.ordinal());
        var details = new ListTag();
        details.add(new CompoundTag());
        report.put("details", details);
        var missing = new ListTag();
        for (String id : new String[]{"invalid item", "removed_mod:old_item", "minecraft:iron_ingot"}) {
            var entry = new CompoundTag();
            entry.putString("id", id);
            entry.putInt("count", 4);
            missing.add(entry);
        }
        report.put("missing", missing);
        var restored = MachineReport.load(report, h.getLevel().registryAccess());
        h.assertTrue(restored != null && restored.label().getString().isEmpty() && restored.details().isEmpty()
                && restored.missing().size() == 1 && restored.missing().getFirst().is(Items.IRON_INGOT)
                && restored.missing().getFirst().getCount() == 4, "A missing label or removed item damaged the whole report");
        h.succeed();
    }
}
