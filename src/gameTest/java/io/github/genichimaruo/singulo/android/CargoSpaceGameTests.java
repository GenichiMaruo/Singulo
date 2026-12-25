package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class CargoSpaceGameTests {
    private static ItemStack sample(Random random, boolean oversized) {
        ItemStack stack = switch (random.nextInt(6)) {
            case 0 -> ItemStack.EMPTY;
            case 1 -> new ItemStack(Items.ENDER_PEARL);
            case 2 -> new ItemStack(Items.DIAMOND_PICKAXE);
            case 3 -> {
                var named = new ItemStack(Items.COBBLESTONE);
                named.set(DataComponents.CUSTOM_NAME, Component.literal("A"));
                yield named;
            }
            default -> new ItemStack(Items.COBBLESTONE);
        };
        if (!stack.isEmpty()) stack.setCount(1 + random.nextInt((oversized ? 3 : 1) * stack.getMaxStackSize()));
        return stack;
    }

    /** 私物の枠を飛ばし、名前違い・非スタック・上限を超える注文を実際の搬入と比較する。 */
    @GameTest(template = "empty")
    public static void cargoEstimateMatchesRealInsertion(GameTestHelper h) {
        Random random = new Random(819);
        for (int n = 0; n < 512; n++) {
            AndroidCargoInventory inventory = new AndroidCargoInventory();
            int end = RuinAndroid.CARRY_START + random.nextInt(30);
            int[] slots = java.util.stream.IntStream.range(RuinAndroid.CARRY_START, end).filter(i -> random.nextInt(3) != 0).toArray();
            for (int slot : slots) inventory.setItem(slot, sample(random, false));
            var shipment = new ArrayList<ItemStack>();
            for (int i = random.nextInt(9); i > 0; i--) shipment.add(sample(random, true));
            var saved = Arrays.stream(slots).mapToObj(i -> inventory.getItem(i).copy()).toList();
            boolean predicted = inventory.fits(slots, shipment);
            for (int i = 0; i < slots.length; i++) {
                h.assertTrue(ItemStack.matches(saved.get(i), inventory.getItem(slots[i])), "見積もりで中身が変化 " + n);
            }
            boolean actual = true;
            for (var stack : shipment) {
                int count = stack.getCount();
                actual &= inventory.insertCargo(slots, stack, false).isEmpty();
                h.assertTrue(stack.getCount() == count, "搬入元の数が変化 " + n);
            }
            h.assertTrue(predicted == actual, "搬入の可否が見積もりと違う " + n);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void workSlotsFollowPackChangesAndPrivateCargo(GameTestHelper h) {
        var worker = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        int first = RuinAndroid.CARRY_START;
        var large = new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id("android_large_backpack_upgrade")));
        var small = new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id("android_backpack_upgrade")));
        worker.inventory().setItem(RuinAndroid.SLOT_BACKPACK, large);
        worker.inventory().setItem(first, new ItemStack(Items.DIAMOND));
        worker.inventory().setItem(first + 28, new ItemStack(Items.EMERALD));
        worker.assignWork(h.absolutePos(new BlockPos(3, 2, 3)), 5);
        int[] expected = java.util.stream.IntStream.range(first + 1, first + 28).toArray();
        int[] copy = worker.carrySlots();
        h.assertTrue(Arrays.equals(copy, expected), "大容量の両端の私物が作業枠に入った");
        Arrays.fill(copy, first);
        h.assertTrue(Arrays.equals(worker.carrySlots(), expected), "返り値から枠番号を書き換えられた");
        worker.inventory().setItem(RuinAndroid.SLOT_BACKPACK, small);
        h.assertTrue(worker.carryCapacity() == 16 && worker.carryEmpty(), "小型に変更しても大容量の枠を参照した");
        worker.inventory().setItem(RuinAndroid.SLOT_BACKPACK, ItemStack.EMPTY);
        h.assertTrue(worker.carryCapacity() == 4 && worker.freeCarry() == 4, "装備なしで空き数が違う");
        worker.inventory().setItem(RuinAndroid.SLOT_BACKPACK, large);
        h.assertTrue(Arrays.equals(worker.carrySlots(), expected), "再装着で私物が作業用になった");
        worker.clearWork();
        h.assertTrue(worker.carryCapacity() == 29 && !worker.carryEmpty(), "作業前の枠のままになった");
        worker.discard();
        h.succeed();
    }
}
