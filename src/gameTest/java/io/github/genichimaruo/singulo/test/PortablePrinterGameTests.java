package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.AndroidStationBlockEntity;
import io.github.genichimaruo.singulo.android.PortableAndroidPrinterItem;
import io.github.genichimaruo.singulo.android.PortablePrinterEntity;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * 携帯型アンドロイド印刷機（0.21.0）: メモリ・キット・電力がそろえば地面に置いて印刷し、キット1つと組立ステーションの2倍の電力を使う。
 * 印刷したアンドロイドは使った人の護衛で、ステーションのない（身寄りのない）追従モード。自己修理キットのストックを持たせる。
 * 終わると印刷機は持ち物へ戻る。
 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class PortablePrinterGameTests {
    private static final BlockPos AT = new BlockPos(3, 1, 3);

    private static ServerPlayer prepared(GameTestHelper h) {
        ServerPlayer player = TestScope.player(h);
        BlockPos stand = h.absolutePos(new BlockPos(0, 1, 0));
        player.teleportTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
        h.setBlock(AT.below(), Blocks.STONE);
        var printer = new ItemStack(SinguloItems.PORTABLE_ANDROID_PRINTER.get());
        PortableAndroidPrinterItem.setContents(printer, List.of(item("android_memory_blade", 1), item("android_kit", 2),
                item("android_repair_kit", 10), item("android_armor_plate", 1), item("android_weapon_module", 1)));
        PortableAndroidPrinterItem.energy(printer).receiveEnergy(Integer.MAX_VALUE, false);
        player.setItemInHand(InteractionHand.MAIN_HAND, printer);
        return player;
    }

    private static PortablePrinterEntity place(GameTestHelper h, ServerPlayer player) {
        h.assertTrue(PortableAndroidPrinterItem.deploy(player, InteractionHand.MAIN_HAND, h.absolutePos(AT)), "印刷機を置けない");
        return h.getLevel().getEntitiesOfClass(PortablePrinterEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h)).get(0);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void rejectedPrinterPlacementKeepsHand(GameTestHelper h) {
        var player = prepared(h);
        ItemStack before = player.getMainHandItem().copy();
        TestScope.cancelSpawn(h, PortablePrinterEntity.class, () ->
                h.assertTrue(!PortableAndroidPrinterItem.deploy(player, InteractionHand.MAIN_HAND, h.absolutePos(AT)), "設置拒否を成功と誤認した"));
        h.assertTrue(ItemStack.matches(before, player.getMainHandItem()), "設置できないのに手から印刷機や材料が消えた");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void rejectedPortablePrintReturnsAllSupplies(GameTestHelper h) {
        var player = prepared(h);
        ItemStack before = player.getMainHandItem().copy();
        var placed = place(h, player);
        for (int i = 1; i < PortablePrinterEntity.PRINT_START; i++) placed.tick();
        placed.load(placed.saveWithoutId(new CompoundTag()));
        TestScope.cancelSpawn(h, RuinAndroid.class, placed::tick);
        for (int i = PortablePrinterEntity.PRINT_START; i < PortablePrinterEntity.DONE; i++) placed.tick();
        h.assertTrue(placed.isRemoved() && player.getInventory().items.stream().filter(s -> ItemStack.matches(before, s)).count() == 1,
                "アンドロイドの出現が拒否されたのに、印刷機・キット・電力・装備がそろって戻らない");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void portablePrintAfterReloadPaysOnce(GameTestHelper h) {
        var placed = place(h, prepared(h));
        placed.load(placed.saveWithoutId(new CompoundTag()));
        for (int i = 0; i < PortablePrinterEntity.PRINT_START; i++) placed.tick();
        var androids = h.getLevel().getEntitiesOfClass(RuinAndroid.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h));
        h.assertTrue(androids.size() == 1 && PortableAndroidPrinterItem.kits(placed.printer()) == 1
                && PortableAndroidPrinterItem.energy(placed.printer()).getEnergyStored() == 0
                && androids.get(0).inventory().getItem(RuinAndroid.SLOT_WEAPON).is(SinguloItems.ANDROID_WEAPON_MODULE.get()),
                "印刷開始前の再読込で支払いか装備がずれた");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void oldPrepaidPortablePrintDoesNotChargeAgain(GameTestHelper h) {
        var placed = place(h, prepared(h));
        var saved = placed.saveWithoutId(new CompoundTag());
        var paid = new ItemStack(SinguloItems.PORTABLE_ANDROID_PRINTER.get());
        PortableAndroidPrinterItem.setContents(paid, List.of(item("android_memory_blade", 1), item("android_kit", 1)));
        saved.put("printer", paid.save(new CompoundTag()));
        saved.remove("paymentPending");
        placed.load(saved);
        for (int i = 0; i < PortablePrinterEntity.PRINT_START; i++) placed.tick();
        h.assertTrue(h.getLevel().getEntitiesOfClass(RuinAndroid.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h)).size() == 1
                && ItemStack.matches(placed.printer(), paid), "旧データの支払い済みの印刷で再び材料を要求した");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void rejectedPrinterDropCanReturnAfterReload(GameTestHelper h) {
        var player = prepared(h);
        var placed = place(h, player);
        for (int i = 1; i < PortablePrinterEntity.DONE; i++) placed.tick();
        var expected = placed.printer().copy();
        var slots = player.getInventory().items;
        for (int i = 0; i < slots.size(); i++) slots.set(i, new ItemStack(Items.STONE, 64));
        TestScope.cancelSpawn(h, ItemEntity.class, placed::tick);
        h.assertTrue(!placed.isRemoved() && ItemStack.matches(expected, placed.printer()), "持ち物が満杯でドロップも拒否された印刷機が消えた");
        placed.load(placed.saveWithoutId(new CompoundTag()));
        slots.set(0, ItemStack.EMPTY);
        for (int i = 0; i < 20 && !placed.isRemoved(); i++) placed.tick();
        h.assertTrue(placed.isRemoved() && ItemStack.matches(slots.get(0), expected)
                && h.getLevel().getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h)).isEmpty(), "空きができた後の返却が一度にならない");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void canceledForcedPrinterDropRetainsCase(GameTestHelper h) {
        var player = prepared(h);
        var original = player.getMainHandItem().copy();
        var placed = place(h, player);
        TestScope.cancelSpawn(h, ItemEntity.class, placed::discard);
        h.assertTrue(!placed.isRemoved() && ItemStack.matches(placed.printer(), original), "取り消された強制撤去で印刷機が消えた");
        placed.discard();
        var drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h));
        h.assertTrue(placed.isRemoved() && drops.size() == 1 && ItemStack.matches(drops.get(0).getItem(), original),
                "強制撤去で印刷前の材料が一式戻らない");
        h.succeed();
    }

    private static ItemStack item(String id, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id(id)), count);
    }

    @GameTest(template = "empty", timeoutTicks = PortablePrinterEntity.DONE + 60)
    public static void portablePrinterPrintsAFollowingOrphan(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(h);
        ServerPlayer player = io.github.genichimaruo.singulo.test.harness.TestScope.player(h);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        ItemStack printer = new ItemStack(SinguloItems.PORTABLE_ANDROID_PRINTER.get());
        PortableAndroidPrinterItem.energy(printer).receiveEnergy(PortableAndroidPrinterItem.CAPACITY, false);
        // 容量は、入れたメモリの型の1体分（倍率3の型なら3倍）
        java.util.List<ItemStack> heavy = java.util.List.of(item("android_memory_gunner", 1), item("android_kit", 1));
        ItemStack probe = new ItemStack(SinguloItems.PORTABLE_ANDROID_PRINTER.get());
        PortableAndroidPrinterItem.setContents(probe, heavy);
        h.assertTrue(PortableAndroidPrinterItem.capacity(probe) == 3 * PortableAndroidPrinterItem.CAPACITY,
                "The capacity does not follow the memory: " + PortableAndroidPrinterItem.capacity(probe));
        PortableAndroidPrinterItem.energy(probe).receiveEnergy(Integer.MAX_VALUE, false);
        h.assertTrue(PortableAndroidPrinterItem.problem(probe) == null, "Mk1 cannot print a costly type");
        // メモリがなければ印刷できない
        h.assertTrue("gui.singulo.portable_printer.no_memory".equals(PortableAndroidPrinterItem.problem(printer)), "Prints without a memory");
        PortableAndroidPrinterItem.setContents(printer, List.of(item("android_memory_blade", 1), item("android_kit", 2),
                item("android_repair_kit", 10), item("android_armor_plate", 1)));
        h.assertTrue(PortableAndroidPrinterItem.problem(printer) == null, "Not ready: " + PortableAndroidPrinterItem.problem(printer));
        player.setItemInHand(InteractionHand.MAIN_HAND, printer);
        h.setBlock(new BlockPos(3, 0, 3), net.minecraft.world.level.block.Blocks.STONE);   // 置く地面
        BlockPos at = h.absolutePos(new BlockPos(3, 1, 3));
        BlockPos stand = h.absolutePos(new BlockPos(0, 1, 0));
        player.teleportTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
        h.assertTrue(PortableAndroidPrinterItem.deploy(player, InteractionHand.MAIN_HAND, at), "Could not set the printer down at " + at
                + ": floor " + h.getLevel().getBlockState(at.below()) + ", entities "
                + h.getLevel().getEntities(null, new AABB(at).expandTowards(0, 1, 0)));
        h.assertTrue(player.getMainHandItem().isEmpty(), "The printer stayed in the hand");
        AABB area = new AABB(at).inflate(3);
        h.assertTrue(h.getLevel().getEntitiesOfClass(PortablePrinterEntity.class, area).size() == 1, "No briefcase on the ground");
        h.runAfterDelay(PortablePrinterEntity.DONE + 5, () -> {
            List<RuinAndroid> androids = h.getLevel().getEntitiesOfClass(RuinAndroid.class, area.inflate(4));
            h.assertTrue(androids.size() == 1, "Expected one printed android, found " + androids.size());
            RuinAndroid a = androids.get(0);
            h.assertTrue(a.isGuard() && a.orphan() && player.getUUID().equals(a.owner()), "The android is not an orphan guard of the user");
            h.assertTrue(a.mode() == RuinAndroid.MODE_FOLLOW && a.printed(), "The android does not follow: mode " + a.mode());
            h.assertTrue(h.getLevel().getEntitiesOfClass(PortablePrinterEntity.class, area).isEmpty(), "The briefcase did not close");
            ItemStack back = ItemStack.EMPTY;
            for (ItemStack s : player.getInventory().items) {
                if (s.getItem() instanceof PortableAndroidPrinterItem) {
                    back = s;
                }
            }
            h.assertTrue(!back.isEmpty(), "The printer did not come back to the inventory");
            h.assertTrue(PortableAndroidPrinterItem.kits(back) == 1, "One kit should be used: " + PortableAndroidPrinterItem.kits(back));
            h.assertTrue(PortableAndroidPrinterItem.energy(back).getEnergyStored()
                    == PortableAndroidPrinterItem.CAPACITY - AndroidStationBlockEntity.PRINT_FE * PortableAndroidPrinterItem.COST_FACTOR,
                    "The print did not use twice the station's power");
            h.assertTrue(PortableAndroidPrinterItem.kind(back) != null, "The memory was used up");
            // 自己修理キットのストックは、印刷したアンドロイドに持たせる
            h.assertTrue(a.inventory().getItem(RuinAndroid.SLOT_REPAIR).getCount() == 10 && PortableAndroidPrinterItem.repairKits(back) == 0,
                    "The self-repair kits were not handed over: " + a.inventory().getItem(RuinAndroid.SLOT_REPAIR));
            // 装甲板は積む（胸当てとして装備される）
            h.assertTrue(RuinAndroid.isArmorPlate(a.inventory().getItem(RuinAndroid.SLOT_PLATE))
                    && PortableAndroidPrinterItem.contents(back).get(PortableAndroidPrinterItem.SLOT_PLATE).isEmpty(), "The armor plate was not fitted");
            a.discard();
            h.succeed();
        });
    }

    /** Mk2: 3組を積み、選んだ組（そろっていれば）で印刷し、次の組へ進む。 */
    @GameTest(template = "empty", timeoutTicks = PortablePrinterEntity.DONE + 60)
    public static void portablePrinterMk2PrintsTheChosenSet(GameTestHelper h) {
        ServerPlayer player = io.github.genichimaruo.singulo.test.harness.TestScope.player(h);
        ItemStack printer = new ItemStack(SinguloItems.PORTABLE_ANDROID_PRINTER_2.get());
        h.assertTrue(PortableAndroidPrinterItem.units(printer) == 3
                && PortableAndroidPrinterItem.capacity(printer) == 3 * PortableAndroidPrinterItem.CAPACITY, "Mk2 does not hold three sets");
        PortableAndroidPrinterItem.energy(printer).receiveEnergy(PortableAndroidPrinterItem.capacity(printer), false);
        java.util.List<ItemStack> items = new java.util.ArrayList<>();
        for (int i = 0; i < 12; i++) {
            items.add(ItemStack.EMPTY);
        }
        items.set(PortableAndroidPrinterItem.slot(0, PortableAndroidPrinterItem.SLOT_MEMORY), item("android_memory_blade", 1));
        items.set(PortableAndroidPrinterItem.slot(0, PortableAndroidPrinterItem.SLOT_KIT), item("android_kit", 1));
        items.set(PortableAndroidPrinterItem.slot(1, PortableAndroidPrinterItem.SLOT_MEMORY), item("android_memory_whip", 1));
        items.set(PortableAndroidPrinterItem.slot(1, PortableAndroidPrinterItem.SLOT_KIT), item("android_kit", 2));
        PortableAndroidPrinterItem.setContents(printer, items);
        io.github.genichimaruo.singulo.registry.SinguloComponents.set(printer, io.github.genichimaruo.singulo.registry.SinguloComponents.PRINTER_NEXT.get(), 1);   // 2つ目の組を選ぶ
        h.assertTrue(PortableAndroidPrinterItem.readyUnit(printer) == 1, "The chosen set is not printed next");
        h.setBlock(new BlockPos(3, 0, 3), net.minecraft.world.level.block.Blocks.STONE);
        BlockPos stand = h.absolutePos(new BlockPos(0, 1, 0));
        player.teleportTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
        player.setItemInHand(InteractionHand.MAIN_HAND, printer);
        BlockPos at = h.absolutePos(new BlockPos(3, 1, 3));
        h.assertTrue(PortableAndroidPrinterItem.deploy(player, InteractionHand.MAIN_HAND, at), "Could not set the Mk2 down");
        AABB area = new AABB(at).inflate(7);
        h.runAfterDelay(PortablePrinterEntity.DONE + 5, () -> {
            List<RuinAndroid> androids = h.getLevel().getEntitiesOfClass(RuinAndroid.class, area);
            h.assertTrue(androids.size() == 1 && androids.get(0).getType() == io.github.genichimaruo.singulo.android.AndroidKind.WHIP.type(),
                    "The chosen whip set was not printed: " + androids);
            ItemStack back = ItemStack.EMPTY;
            for (ItemStack s : player.getInventory().items) {
                if (s.getItem() instanceof PortableAndroidPrinterItem) {
                    back = s;
                }
            }
            h.assertTrue(PortableAndroidPrinterItem.kits(back, 1) == 1 && PortableAndroidPrinterItem.kits(back, 0) == 1,
                    "The wrong set used a kit");
            // 3つ目の組は空なので、次は1つ目の組（剣の型）に回る
            h.assertTrue(PortableAndroidPrinterItem.readyUnit(back) == 0, "The next set did not move on: " + PortableAndroidPrinterItem.readyUnit(back));
            androids.forEach(net.minecraft.world.entity.Entity::discard);
            h.succeed();
        });
    }
}
