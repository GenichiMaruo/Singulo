package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.wormhole.UnstableMouthItem;
import io.github.genichimaruo.singulo.wormhole.WormholeStabilizerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

import static io.github.genichimaruo.singulo.wormhole.WormholeStabilizerBlockEntity.*;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class StabilizerReservationGameTests {
    private static final BlockPos AT = new BlockPos(3, 1, 3);

    private static void tick(GameTestHelper h, WormholeStabilizerBlockEntity st) {
        st.energy().setEnergy(FE_PER_TICK);
        serverTick(h.getLevel(), st.getBlockPos(), st.getBlockState(), st);
    }

    /** 固定化を開始してからホッパーで補給し、返却先が満杯の間に口を取り出す。 */
    private static WormholeStabilizerBlockEntity cancelFull(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.WORMHOLE_STABILIZER.get());
        WormholeStabilizerBlockEntity st = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        var matter = new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id("exotic_matter")));
        var casing = new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id("wormhole_mouth_casing")));
        var input = st.automationItems();
        input.insertItem(0, UnstableMouthItem.createPair(h.getLevel())[0], false);
        input.insertItem(SLOT_FUEL, matter.copyWithCount(MATTER_PER_MOUTH), false);
        input.insertItem(SLOT_CASING, casing.copyWithCount(CASING_PER_MOUTH), false);
        tick(h, st);
        h.assertTrue(st.energy().getEnergyStored() == 0 && input.getStackInSlot(SLOT_FUEL).isEmpty(), "固定化が始まらない");
        input.insertItem(SLOT_FUEL, matter.copyWithCount(matter.getMaxStackSize()), false);
        input.insertItem(SLOT_CASING, casing.copyWithCount(casing.getMaxStackSize()), false);
        st.items().extractItem(0, 1, false);
        h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(st.getBlockPos())).isEmpty(),
                "満杯の枠に返せない素材が床に落ちた");
        return st;
    }

    @GameTest(template = "empty")
    public static void stabilizerRetriesFullRefundAfterReload(GameTestHelper h) {
        var st = cancelFull(h);
        var level = h.getLevel();
        var registries = level.registryAccess();
        var restored = (WormholeStabilizerBlockEntity) BlockEntity.loadStatic(st.getBlockPos(), st.getBlockState(),
                st.saveWithFullMetadata(registries), registries);
        level.setBlockEntity(restored);
        var items = restored.items();
        items.extractItem(SLOT_FUEL, 64, false);
        tick(h, restored);
        h.assertTrue(items.getStackInSlot(SLOT_FUEL).getCount() == MATTER_PER_MOUTH, "空いた燃料枠に戻らない");
        items.extractItem(SLOT_CASING, 64, false);
        tick(h, restored);
        tick(h, restored);
        h.assertTrue(items.getStackInSlot(SLOT_FUEL).getCount() == MATTER_PER_MOUTH
                && items.getStackInSlot(SLOT_CASING).getCount() == CASING_PER_MOUTH, "返却で材料が増減した");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void stabilizerDropsPendingPartsOnceOnBreak(GameTestHelper h) {
        var st = cancelFull(h);
        var fuel = st.items().getStackInSlot(SLOT_FUEL).copy();
        var casing = st.items().getStackInSlot(SLOT_CASING).copy();
        h.setBlock(AT, net.minecraft.world.level.block.Blocks.AIR);
        int fuelCount = 0, casingCount = 0;
        for (var entity : h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(st.getBlockPos()))) {
            var stack = entity.getItem();
            if (stack.is(fuel.getItem())) fuelCount += stack.getCount();
            if (stack.is(casing.getItem())) casingCount += stack.getCount();
        }
        h.assertTrue(fuelCount == fuel.getCount() + MATTER_PER_MOUTH
                && casingCount == casing.getCount() + CASING_PER_MOUTH, "撤去時に保留中の材料が増減した");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void stabilizerReusesUnreturnedIngredientsExactlyOnce(GameTestHelper h) {
        var st = cancelFull(h);
        var items = st.items();
        int fuel = items.getStackInSlot(SLOT_FUEL).getCount();
        int casing = items.getStackInSlot(SLOT_CASING).getCount();
        items.insertItem(0, UnstableMouthItem.createPair(h.getLevel())[0], false);
        for (int i = 0; i < STABILIZE_TICKS; i++) tick(h, st);
        h.assertTrue(isSealed(items.getStackInSlot(0)) && items.getStackInSlot(SLOT_FUEL).getCount() == fuel
                && items.getStackInSlot(SLOT_CASING).getCount() == casing, "満杯で停止したか、保留中の素材と補給分を二重消費した");
        items.extractItem(SLOT_FUEL, fuel, false);
        items.extractItem(SLOT_CASING, casing, false);
        tick(h, st);
        h.assertTrue(items.getStackInSlot(SLOT_FUEL).isEmpty() && items.getStackInSlot(SLOT_CASING).isEmpty(), "消費済みの素材が戻った");
        h.succeed();
    }
}
