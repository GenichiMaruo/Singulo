package io.github.genichimaruo.singulo.test.android;

import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.STATION;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.item;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.worker;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** アンドロイドの装備、持ち物の収納、資材の持ち運び。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidEquipmentGameTests {
    private static final String EMPTY = "empty";

    private AndroidEquipmentGameTests() {}

    /** タンクの画面: 水入りバケツでクリックするとタンクに入り（空のバケツが残る）、空のバケツで汲み、捨てるボタンで空になる。 */
    @GameTest(template = EMPTY)
    public static void tankTakesBuckets(GameTestHelper helper) {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        a.makeGuard(null, helper.absolutePos(STATION), RuinAndroid.MODE_GUARD, 30);
        a.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2))));
        helper.getLevel().addFreshEntity(a);
        a.inventory().setItem(RuinAndroid.SLOT_TANK, new ItemStack(item("android_tank_upgrade")));
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        player.containerMenu.setCarried(new ItemStack(net.minecraft.world.item.Items.WATER_BUCKET));
        helper.assertTrue(a.useTankContainer(player, 0), "水入りバケツでタンクに入れられない");
        var water = new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1);
        helper.assertTrue(a.tankAmount(water) == 1000 && player.containerMenu.getCarried().is(net.minecraft.world.item.Items.BUCKET),
                "タンクに 1000 mB 入って、空のバケツが残らない: " + a.tankAmount(water));
        helper.assertTrue(a.useTankContainer(player, 0) && player.containerMenu.getCarried().is(net.minecraft.world.item.Items.WATER_BUCKET)
                && a.tankAmount(water) == 0, "空のバケツでタンクから汲めない");
        player.containerMenu.setCarried(new ItemStack(net.minecraft.world.item.Items.WATER_BUCKET));
        a.useTankContainer(player, 1);
        helper.assertTrue(a.clearTank(1) && a.tanksEmpty(), "捨てるボタンでタンクが空にならない");
        a.discard();
        helper.succeed();
    }

    /** バッテリーアップグレード1個につき充電の満タンが50%増え、外すと満タンに合わせて減る。 */
    @GameTest(template = EMPTY)
    public static void batteryUpgradeRaisesCharge(GameTestHelper helper) {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        a.makeGuard(null, helper.absolutePos(STATION), RuinAndroid.MODE_GUARD, 30);
        helper.assertTrue(a.maxCharge() == RuinAndroid.CHARGE_MAX, "アップグレードなしの満タンが違う");
        a.inventory().setItem(RuinAndroid.SLOT_BATTERY, new ItemStack(item("android_battery_upgrade"), 2));
        helper.assertTrue(a.batteries() == 2 && a.maxCharge() == RuinAndroid.CHARGE_MAX * 2, "2個で満タンが2倍にならない");
        CompoundTag tag = a.saveWithoutId(new CompoundTag());
        tag.putInt("charge", RuinAndroid.CHARGE_MAX * 2);
        a.load(tag);
        helper.assertTrue(a.charge() == RuinAndroid.CHARGE_MAX * 2, "読み込みで充電が満タンを超えた分を失った: " + a.charge());
        a.inventory().setItem(RuinAndroid.SLOT_BATTERY, new ItemStack(item("android_battery_upgrade"), 1));
        helper.assertTrue(a.maxCharge() == RuinAndroid.CHARGE_MAX * 3 / 2 && a.charge() == a.maxCharge(), "外したときに充電が満タンに合わない");
        a.discard();
        helper.succeed();
    }

    /**
     * バックパックのティア: 12・18・24 の枠が作業で使える。ティアより後ろの枠（旧版の24枠で入れた物）は消さず、作業には使わない。
     * 中身が入ったままでも、中身が収まるバックパックへは付け替えられ、収まらないものへは付け替えられない。
     */
    @GameTest(template = EMPTY)
    public static void backpackTiersSetCapacity(GameTestHelper helper) {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        a.makeGuard(null, helper.absolutePos(STATION), RuinAndroid.MODE_GUARD, 30);
        a.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2))));
        helper.getLevel().addFreshEntity(a);
        String[] tiers = {"android_backpack_upgrade", "android_reinforced_backpack_upgrade", "android_large_backpack_upgrade"};
        int[] slots = {12, 18, 24};
        helper.assertTrue(a.carryCapacity() == RuinAndroid.CARRY_SLOTS, "バックパックなしで持ち物が5でない: " + a.carryCapacity());
        for (int i = 0; i < tiers.length; i++) {
            a.inventory().setItem(RuinAndroid.SLOT_BACKPACK, new ItemStack(item(tiers[i])));
            helper.assertTrue(a.carryCapacity() == RuinAndroid.CARRY_SLOTS + slots[i], tiers[i] + " の運べる欄が違う: " + a.carryCapacity());
        }
        // 旧版の24枠のバックパックで、20枠目に入れた物
        a.inventory().setItem(RuinAndroid.SLOT_BACKPACK, new ItemStack(item(tiers[0])));
        a.inventory().setItem(RuinAndroid.PACK_START + 20, new ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 5));
        for (int slot : a.carrySlots()) {
            helper.assertTrue(slot != RuinAndroid.PACK_START + 20, "ティアより後ろの枠を作業に使う");
        }
        helper.assertTrue(a.inventory().getItem(RuinAndroid.PACK_START + 20).getCount() == 5, "ティアより後ろの枠の物が消えた");
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var menu = new io.github.genichimaruo.singulo.android.AndroidMenu(1, player.getInventory(), a);
        net.minecraft.world.inventory.Slot backpack = menu.slots.stream()
                .filter(s -> s.container == a.inventory() && s.getContainerSlot() == RuinAndroid.SLOT_BACKPACK).findFirst().orElseThrow();
        net.minecraft.world.inventory.Slot packSlot = menu.slots.stream()
                .filter(s -> s.container == a.inventory() && s.getContainerSlot() == RuinAndroid.PACK_START + 14).findFirst().orElseThrow();
        helper.assertFalse(packSlot.mayPlace(new ItemStack(net.minecraft.world.item.Items.DIRT)), "12枠のバックパックで15枠目に入れられる");
        player.containerMenu = menu;
        menu.setCarried(new ItemStack(item(tiers[1])));
        helper.assertFalse(backpack.mayPickup(player), "中身（21枠目）が入らない強化バックパックへ付け替えられる");
        menu.setCarried(new ItemStack(item(tiers[2])));
        helper.assertTrue(backpack.mayPickup(player), "中身が収まる大型バックパックへ付け替えられない");
        menu.setCarried(ItemStack.EMPTY);
        helper.assertFalse(backpack.mayPickup(player), "中身があるのにバックパックを外せる");
        a.discard();
        helper.succeed();
    }

    /** 持ち物は位置ごと保存する（空きスロットがあってもずれない）。0.6.0 の保存も、装甲板を装甲板の場所へ戻す。 */
    @GameTest(template = EMPTY)
    public static void androidInventoryKeepsSlots(GameTestHelper helper) {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        a.makeGuard(null, helper.absolutePos(STATION), RuinAndroid.MODE_GUARD, 30);
        a.inventory().setItem(RuinAndroid.SLOT_PLATE, new ItemStack(item("android_armor_plate")));
        a.inventory().setItem(RuinAndroid.SLOT_BACKPACK, new ItemStack(item("android_backpack_upgrade")));
        a.inventory().setItem(RuinAndroid.PACK_START + 7, new ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 12));
        CompoundTag tag = a.saveWithoutId(new CompoundTag());
        BladeAndroid b = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        b.load(tag);
        helper.assertTrue(RuinAndroid.isArmorPlate(b.inventory().getItem(RuinAndroid.SLOT_PLATE)), "装甲板の場所がずれた");
        helper.assertTrue(b.inventory().getItem(RuinAndroid.SLOT_REPAIR).isEmpty(), "修理キットの場所に物が入った");
        helper.assertTrue(b.inventory().getItem(RuinAndroid.PACK_START + 7).getCount() == 12 && b.hasBackpack(), "バックパックの中身の場所がずれた");
        // 0.6.0 までの保存（位置なしの並び）
        CompoundTag legacy = a.saveWithoutId(new CompoundTag());
        legacy.remove("items");
        ListTag list = new ListTag();
        list.add(new ItemStack(item("android_armor_plate")).save(helper.getLevel().registryAccess()));
        legacy.put("inventory", list);
        BladeAndroid c = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        c.load(legacy);
        helper.assertTrue(RuinAndroid.isArmorPlate(c.inventory().getItem(RuinAndroid.SLOT_PLATE)), "古い保存の装甲板が装甲板の場所に戻らない");
        a.discard();
        b.discard();
        c.discard();
        helper.succeed();
    }

    /** 通常の持ち物が満杯のとき、作業物資は外付けバックパックに収まり、後続の工程で取り出せる。 */
    @GameTest(template = EMPTY)
    public static void externalBackpackStoresAndSuppliesWorkCargo(GameTestHelper helper) {
        BladeAndroid android = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        for (int slot : android.carrySlots()) {
            android.inventory().setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        }
        var cargo = new ItemStack(Items.OAK_FENCE, 3);
        helper.assertTrue(android.addToCarry(cargo).getCount() == 3, "バックパックなしで空きのない持ち物に入った");
        android.inventory().setItem(RuinAndroid.SLOT_BACKPACK, new ItemStack(item("android_backpack_upgrade")));
        helper.assertTrue(android.addToCarry(cargo).isEmpty(), "バックパックにフェンスが入らない");
        var stored = android.inventory().getItem(RuinAndroid.PACK_START);
        helper.assertTrue(stored.is(Items.OAK_FENCE) && stored.getCount() == 3, "バックパックに作業物資が3個保存されない");
        helper.assertTrue(android.takeFromCarry(cargo, 3) && android.inventory().getItem(RuinAndroid.PACK_START).isEmpty(),
                "作業用の取り出しでバックパックの物資を使えない");
        helper.succeed();
    }

    /** 作業の持ち物: 同じ物は1つのスタックにまとまる（半端なスタックに分かれたままにしない）。入れるときも、使ったあとも。 */
    @GameTest(template = EMPTY)
    public static void carryStacksSameItems(GameTestHelper helper) {
        BladeAndroid a = worker(helper, false);
        int[] slots = a.carrySlots();                                  // 作業していないときは、持ち物の5つ全部
        java.util.function.Supplier<Integer> stacks = () -> {
            int n = 0;
            for (int slot : a.carrySlots()) {
                n += a.inventory().getItem(slot).isEmpty() ? 0 : 1;
            }
            return n;
        };
        // 素材を使ったあとのように、板材が3つのスロットに少しずつ残っている
        a.inventory().setItem(slots[0], new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 20));
        a.inventory().setItem(slots[2], new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 20));
        a.inventory().setItem(slots[4], new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 20));
        ItemStack rest = a.addToCarry(new ItemStack(net.minecraft.world.item.Items.OAK_FENCE, 3));
        helper.assertTrue(rest.isEmpty() && stacks.get() == 2, "入れるときに同じ物がまとまらない: " + stacks.get() + " スロット");
        a.addToCarry(new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 50));           // 板材 110 → 2スタック
        helper.assertTrue(stacks.get() == 3, "板材が2スタックにまとまらない: " + stacks.get() + " スロット");
        a.takeFromCarry(new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS), 60);        // 板材 50 → 1スタック
        helper.assertTrue(stacks.get() == 2, "使ったあとに半端なスタックが残る: " + stacks.get() + " スロット");
        a.discard();
        helper.succeed();
    }

    /** 持ち物とバックパックの中の並べ替え: 同じ物はまとめ、物の ID の順に前から詰める。 */
    @GameTest(template = EMPTY)
    public static void androidSortsCarriedItems(GameTestHelper helper) {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        a.setNoAi(true);
        a.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2))));
        helper.getLevel().addFreshEntity(a);
        var inv = a.inventory();
        inv.setItem(RuinAndroid.CARRY_START, new ItemStack(net.minecraft.world.item.Items.STICK, 10));
        inv.setItem(RuinAndroid.CARRY_START + 1, new ItemStack(net.minecraft.world.item.Items.DIRT, 5));
        inv.setItem(RuinAndroid.CARRY_START + 3, new ItemStack(net.minecraft.world.item.Items.STICK, 20));
        helper.assertTrue(a.sortCarry(), "並べ替えられない");
        helper.assertTrue(inv.getItem(RuinAndroid.CARRY_START).is(net.minecraft.world.item.Items.DIRT) && inv.getItem(RuinAndroid.CARRY_START).getCount() == 5,
                "1つめが土5個でない: " + inv.getItem(RuinAndroid.CARRY_START));
        helper.assertTrue(inv.getItem(RuinAndroid.CARRY_START + 1).is(net.minecraft.world.item.Items.STICK) && inv.getItem(RuinAndroid.CARRY_START + 1).getCount() == 30,
                "棒がまとまって2つめに来ない: " + inv.getItem(RuinAndroid.CARRY_START + 1));
        helper.assertTrue(inv.getItem(RuinAndroid.CARRY_START + 2).isEmpty() && inv.getItem(RuinAndroid.CARRY_START + 3).isEmpty(), "後ろが空かない");
        a.discard();
        helper.succeed();
    }

    /**
     * 「預ける」: 近くのチェストまで行って、持ち物を入れる。近くに箱がなければ行かない。
     * 箱を探す範囲（横12・縦4）には、となりのテストの場所のチェストも入りうるので、「箱がない」場合は、どのテストの場所の
     * 高さよりも上（30ブロック上の宙）で確かめてから、テストの場所に戻して、置いたチェストへ預けに行かせる。
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void androidStashesIntoNearbyChest(GameTestHelper helper) {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        a.makeGuard(null, helper.absolutePos(new BlockPos(1, 1, 1)), RuinAndroid.MODE_GUARD, 30);
        a.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 30, 2))));
        helper.getLevel().addFreshEntity(a);
        a.inventory().setItem(RuinAndroid.CARRY_START, new ItemStack(net.minecraft.world.item.Items.STICK, 12));
        helper.assertTrue(a.requestStash() != null, "近くに箱がないのに、預けに行くことになった");
        a.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2))));
        helper.setBlock(new BlockPos(5, 1, 2), net.minecraft.world.level.block.Blocks.CHEST);
        helper.assertTrue(a.requestStash() == null, "近くのチェストへ預けに行かない");
        helper.succeedWhen(() -> {
            net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(new BlockPos(5, 1, 2));
            helper.assertTrue(chest.getItem(0).is(net.minecraft.world.item.Items.STICK) && chest.getItem(0).getCount() == 12, "チェストに棒が入らない");
            helper.assertTrue(a.inventory().getItem(RuinAndroid.CARRY_START).isEmpty(), "持ち物に棒が残っている");
            a.discard();
        });
    }

    /** A full nearby chest must not mask another storage that can accept the cargo. */
    @GameTest(template = EMPTY)
    public static void stashSkipsFullStorage(GameTestHelper helper) throws Exception {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        a.makeGuard(null, helper.absolutePos(STATION), RuinAndroid.MODE_GUARD, 30);
        a.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2))));
        a.inventory().setItem(RuinAndroid.CARRY_START, new ItemStack(Items.STICK, 12));
        BlockPos full = new BlockPos(3, 1, 2), empty = new BlockPos(6, 1, 2);
        helper.setBlock(full, net.minecraft.world.level.block.Blocks.CHEST);
        helper.setBlock(empty, net.minecraft.world.level.block.Blocks.CHEST);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(full);
        for (int i = 0; i < chest.getContainerSize(); i++) chest.setItem(i, new ItemStack(Items.DIRT, 64));
        var accepts = RuinAndroid.class.getDeclaredMethod("stashable", BlockPos.class);
        accepts.setAccessible(true);
        helper.assertFalse((boolean) accepts.invoke(a, helper.absolutePos(full)), "Full chest hides usable storage");
        helper.assertTrue((boolean) accepts.invoke(a, helper.absolutePos(empty)), "Empty chest rejects cargo");
        helper.assertTrue(a.requestStash() == null, "Usable storage was not found");
        var target = RuinAndroid.class.getDeclaredField("stashTarget");
        target.setAccessible(true);
        helper.assertFalse(helper.absolutePos(full).equals(target.get(a)), "Selected full chest");
        a.discard();
        helper.succeed();
    }

    /** Supply ports route cargo to adjacent storage instead of exposing their own inventory. */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void androidStashesViaSupplyPort(GameTestHelper helper) throws Exception {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        a.makeGuard(null, helper.absolutePos(STATION), RuinAndroid.MODE_GUARD, 30);
        a.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 1, 2))));
        helper.getLevel().addFreshEntity(a);
        a.inventory().setItem(RuinAndroid.CARRY_START, new ItemStack(Items.STICK, 12));
        BlockPos port = new BlockPos(5, 1, 2), box = new BlockPos(6, 1, 2);
        helper.setBlock(port, SinguloBlocks.ANDROID_SUPPLY_PORT.get());
        helper.setBlock(box, net.minecraft.world.level.block.Blocks.CHEST);
        var accepts = RuinAndroid.class.getDeclaredMethod("stashable", BlockPos.class);
        accepts.setAccessible(true);
        helper.assertTrue((boolean) accepts.invoke(a, helper.absolutePos(port)), "Supply port does not expose adjacent storage");
        helper.assertTrue(a.requestStash() == null, "Supply storage was not found");
        helper.succeedWhen(() -> {
            net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(box);
            helper.assertTrue(chest.getItem(0).is(Items.STICK) && chest.getItem(0).getCount() == 12, "Cargo did not arrive via supply port");
            helper.assertTrue(a.inventory().getItem(RuinAndroid.CARRY_START).isEmpty(), "Stashed cargo remained in inventory");
            a.discard();
        });
    }
}
