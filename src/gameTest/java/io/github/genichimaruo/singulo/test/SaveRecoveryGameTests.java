package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.android.work.ItemCount;
import io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity;
import io.github.genichimaruo.singulo.android.work.WorkOrder;
import io.github.genichimaruo.singulo.item.DimensionalPocketItem;
import io.github.genichimaruo.singulo.machine.CryogenicTurbineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.reactor.PenroseReactorBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import io.github.genichimaruo.singulo.wormhole.WormholeMouthBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class SaveRecoveryGameTests {
    @GameTest(template = "empty")
    public static void machinesKeepTheirSlotsWhenSavedSizeIsWrong(GameTestHelper h) {
        var registry = h.getLevel().registryAccess();
        BlockPos at = new BlockPos(2, 1, 2);
        h.setBlock(at, SinguloBlocks.CRYOGENIC_TURBINE.get());
        CryogenicTurbineBlockEntity turbine = h.getBlockEntity(at);
        turbine.items().setStackInSlot(1, new ItemStack(Items.IRON_INGOT, 3));
        var turbineTag = turbine.saveWithoutMetadata(registry);
        for (int size : new int[]{1, -1, 100}) {
            turbineTag.getCompound("items").putInt("Size", size);
            turbine.loadWithComponents(turbineTag, registry);
            h.assertTrue(turbine.items().getSlots() == 2 && turbine.items().getStackInSlot(1).getCount() == 3,
                    "Turbine lost its output slot or stack");
            h.assertTrue(turbineTag.getCompound("items").getInt("Size") == size, "Load modified the caller's tag");
        }

        h.setBlock(at, SinguloBlocks.MACHINES.get(MachineType.KILN).get());
        MachineBlockEntity kiln = h.getBlockEntity(at);
        kiln.items().setStackInSlot(kiln.type().outputSlot(), new ItemStack(Items.BRICK, 3));
        var kilnTag = kiln.saveWithoutMetadata(registry);
        kilnTag.getCompound("items").putInt("Size", -1);
        kiln.loadWithComponents(kilnTag, registry);
        h.assertTrue(kiln.items().getStackInSlot(kiln.type().outputSlot()).getCount() == 3, "Machine stock lost its output");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void reactorResumesWithIncompleteCollapseState(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos at = new BlockPos(2, 1, 2), nearby = at.east();
        h.setBlock(at, SinguloBlocks.CORE_CONTROLLER.get());
        h.setBlock(nearby, Blocks.STONE);
        PenroseReactorBlockEntity reactor = h.getBlockEntity(at);
        var saved = reactor.saveWithoutMetadata(level.registryAccess());
        saved.putLong("collapse_start", level.getGameTime());
        saved.putLongArray("collapse_pos", new long[]{h.absolutePos(nearby).asLong(), reactor.getBlockPos().asLong()});
        saved.putIntArray("collapse_state", new int[]{Block.getId(Blocks.STONE.defaultBlockState())});
        saved.putInt("collapse_done", -1);
        saved.putInt("spin_target", PenroseReactorBlockEntity.SPIN_TARGETS.length);
        reactor.loadWithComponents(saved, level.registryAccess());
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
        WormholeMouthBlockEntity mouth = h.getBlockEntity(at);
        var registry = h.getLevel().registryAccess();
        var saved = mouth.saveWithoutMetadata(registry);
        saved.putInt("size", Integer.MAX_VALUE);
        saved.putInt("target", Integer.MAX_VALUE);
        mouth.loadWithComponents(saved, registry);
        h.assertTrue(mouth.size() == WormholeMouthBlockEntity.MAX_SIZE && mouth.targetSize() == mouth.size(),
                "Oversized throat would search for entities outside the supported area");
        saved.putInt("size", -1);
        saved.putInt("target", -1);
        mouth.loadWithComponents(saved, registry);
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

    /** ほかのMODを外すなどして品目が消えた、保存済みの1個。 */
    private static CompoundTag removed(CompoundTag saved) {
        saved.getCompound("item").putString("id", "removed_mod:old_item");
        return saved;
    }

    /** 消えた品目を待つ注文があっても、作業指令台を保存できる（保存で例外が出ると、指令台ごとチャンクから落ちる）。 */
    @GameTest(template = "empty")
    public static void consoleStillSavesAfterAWaitingMaterialIsRemoved(GameTestHelper h) {
        var registry = h.getLevel().registryAccess();
        BlockPos at = new BlockPos(2, 1, 2);
        h.setBlock(at, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        WorkConsoleBlockEntity console = h.getBlockEntity(at);
        var order = new WorkOrder(1, new ItemStack(Items.STONE), 4, null);
        order.pendingReserve.add(new ItemCount(new ItemStack(Items.EMERALD), 3));
        order.pendingReserve.add(new ItemCount(new ItemStack(Items.GOLD_INGOT), 5));
        console.orders().add(order);
        var saved = console.saveWithoutMetadata(registry);
        removed(saved.getList("orders", Tag.TAG_COMPOUND).getCompound(0).getList("pending_reserve", Tag.TAG_COMPOUND).getCompound(0));
        console.loadWithComponents(saved, registry);
        var absolute = h.absolutePos(at);
        h.assertTrue(h.getLevel().getChunkAt(absolute).getBlockEntityNbtForSaving(absolute, registry) != null,
                "The console would vanish from the saved chunk");
        var pending = console.orders().getFirst().pendingReserve;
        h.assertTrue(pending.size() == 1 && pending.getFirst().item.is(Items.GOLD_INGOT) && pending.getFirst().count == 5,
                "The order lost a material that still exists");
        h.succeed();
    }

    /** 投入・受け取りの途中で品目が消えても、アンドロイドを保存できる（保存で例外が出ると、持ち物ごと消える）。 */
    @GameTest(template = "empty")
    public static void androidStillSavesAfterACarriedMaterialIsRemoved(GameTestHelper h) {
        var registry = h.getLevel().registryAccess();
        var android = h.spawn(SinguloEntities.BLADE_ANDROID.get(), new BlockPos(2, 1, 2));
        var items = new ListTag();
        items.add(removed(new ItemCount(new ItemStack(Items.EMERALD), 3).save(registry)));
        items.add(new ItemCount(new ItemStack(Items.GOLD_INGOT), 5).save(registry));
        var pickup = new CompoundTag();
        pickup.putLong("point", android.blockPosition().asLong());
        pickup.put("items", items.copy());
        var pickups = new ListTag();
        pickups.add(pickup);
        var work = android.saveWorkState();
        work.put("processing_pending", items);
        work.put("pickups", pickups);
        android.restoreWorkState(work);
        var saved = android.saveWorkState();
        for (var left : new ListTag[]{saved.getList("processing_pending", Tag.TAG_COMPOUND),
                saved.getList("pickups", Tag.TAG_COMPOUND).getCompound(0).getList("items", Tag.TAG_COMPOUND)}) {
            h.assertTrue(left.size() == 1 && ItemCount.load(left.getCompound(0), registry).item.is(Items.GOLD_INGOT),
                    "The android forgot a material that still exists");
        }
        h.succeed();
    }

    /** 次元ポケットは、消えた品目の枠だけが空になり、ほかの枠は残る。 */
    @GameTest(template = "empty")
    public static void pocketKeepsOtherSlotsAfterAnItemIsRemoved(GameTestHelper h) {
        var player = TestScope.player(h);
        var pocket = new DimensionalPocketItem.Pocket(player);
        pocket.setItem(0, new ItemStack(Items.EMERALD, 3));
        pocket.setItem(5, new ItemStack(Items.GOLD_INGOT, 7));
        pocket.setChanged();
        var saved = player.saveWithoutId(new CompoundTag());
        saved.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY).getList("singulo:dimensional_pocket", Tag.TAG_COMPOUND)
                .getCompound(0).putString("id", "removed_mod:old_item");
        var returning = TestScope.player(h);
        returning.load(saved);
        var restored = new DimensionalPocketItem.Pocket(returning);
        h.assertTrue(restored.getItem(0).isEmpty(), "The removed item is still there");
        h.assertTrue(restored.getItem(5).is(Items.GOLD_INGOT) && restored.getItem(5).getCount() == 7,
                "One removed item emptied the whole pocket");
        h.succeed();
    }
}
