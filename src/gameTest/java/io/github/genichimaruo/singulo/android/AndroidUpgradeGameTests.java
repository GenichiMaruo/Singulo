package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** アンドロイドの改良（0.24.0）: メモリの記録・改良台・キットの決まり・印刷したアンドロイドへの効き目。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidUpgradeGameTests {
    private static final String EMPTY = "empty";
    private static final BlockPos BENCH = new BlockPos(2, 1, 2), STATION = new BlockPos(2, 1, 2);

    private AndroidUpgradeGameTests() {}

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.get(Singulo.id(id));
    }

    private static ItemStack memory(AndroidKind kind, AndroidUpgrades upgrades) {
        ItemStack stack = new ItemStack(item(kind.memoryId()));
        AndroidUpgrades.set(stack, upgrades);
        return stack;
    }

    /** 段数・回数の上限・キットの決まり。改良していないメモリには、改良の記録が付かない（ふつうのメモリと重ねられる）。 */
    @GameTest(template = EMPTY)
    public static void upgradeRulesAndKits(GameTestHelper h) {
        AndroidUpgrades up = AndroidUpgrades.NONE;
        for (int i = 0; i < AndroidUpgrades.STAT_MAX; i++) {
            h.assertTrue(up.canRaise(AndroidUpgrades.HEALTH, AndroidKind.BLADE), "体力を3回まで上げられない");
            up = up.raise(AndroidUpgrades.HEALTH);
        }
        h.assertFalse(up.canRaise(AndroidUpgrades.HEALTH, AndroidKind.BLADE), "体力を4回上げられる");
        up = up.raise(AndroidUpgrades.ATTACK).raise(AndroidUpgrades.ATTACK).raise(AndroidUpgrades.SPEED);
        h.assertTrue(up.tier() == AndroidUpgrades.MAX_TIER && !up.canRaise(AndroidUpgrades.SPEED, AndroidKind.BLADE), "6段を超えて上げられる");
        h.assertTrue(AndroidUpgrades.kitFor(0).equals("android_kit") && AndroidUpgrades.kitFor(3).equals("improved_android_kit")
                && AndroidUpgrades.kitFor(4).equals("collapsar_android_kit"), "段数とキットの対応が違う");
        ItemStack plain = new ItemStack(item(AndroidKind.BLADE.memoryId()));
        ItemStack tier2 = memory(AndroidKind.BLADE, AndroidUpgrades.NONE.raise(AndroidUpgrades.HEALTH).raise(AndroidUpgrades.SPEED));
        ItemStack tier5 = memory(AndroidKind.BLADE, new AndroidUpgrades(3, 2, 0, 0));
        ItemStack kit = new ItemStack(item("android_kit")), improved = new ItemStack(item("improved_android_kit")),
                collapsar = new ItemStack(item("collapsar_android_kit"));
        h.assertTrue(AndroidUpgrades.kitFits(plain, kit) && !AndroidUpgrades.kitFits(plain, improved), "ふつうのメモリのキットが違う");
        h.assertTrue(AndroidUpgrades.kitFits(tier2, improved) && !AndroidUpgrades.kitFits(tier2, kit) && !AndroidUpgrades.kitFits(tier2, collapsar),
                "1〜3段のメモリのキットが違う");
        h.assertTrue(AndroidUpgrades.kitFits(tier5, collapsar) && !AndroidUpgrades.kitFits(tier5, improved), "4〜6段のメモリのキットが違う");
        ItemStack cleared = tier2.copy();
        AndroidUpgrades.set(cleared, AndroidUpgrades.NONE);
        h.assertTrue(ItemStack.isSameItemSameComponents(cleared, plain), "改良を消したメモリが、ふつうのメモリと重ならない");
        h.assertTrue(AndroidStationBlockEntity.isKit(improved) && AndroidStationBlockEntity.isKit(collapsar), "改良型のキットを枠に入れられない");
        h.succeed();
    }

    /**
     * 改良台: 項目を選んで「改良」を押すと、5秒かけて電力を使い、終わると材料を使ってメモリに1段を記録する。途中でメモリを抜くと
     * 進みが消え、材料は減らない。
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void benchRaisesOneLevel(GameTestHelper h) {
        h.setBlock(BENCH, SinguloBlocks.ANDROID_UPGRADE_BENCH.get());
        AndroidUpgradeBenchBlockEntity bench = h.getBlockEntity(BENCH);
        bench.energy().setEnergy(AndroidUpgradeBenchBlockEntity.CAPACITY);
        var items = bench.items();
        items.setStackInSlot(AndroidUpgradeBenchBlockEntity.SLOT_MEMORY, new ItemStack(item(AndroidKind.SABER.memoryId())));
        items.setStackInSlot(AndroidUpgradeBenchBlockEntity.SLOT_CIRCUIT, new ItemStack(item("fusion_circuit"), 5));
        items.setStackInSlot(AndroidUpgradeBenchBlockEntity.SLOT_ACTUATOR, new ItemStack(item("precision_actuator"), 3));
        bench.press(AndroidUpgradeBenchBlockEntity.BUTTON_SELECT + AndroidUpgrades.ATTACK);
        bench.press(AndroidUpgradeBenchBlockEntity.BUTTON_START);
        h.assertTrue(bench.working(), "改良を始めない");
        ItemStack[] pulled = new ItemStack[1];
        h.runAfterDelay(20, () -> {
            h.assertTrue(bench.progress() > 0, "進まない");
            pulled[0] = items.extractItem(AndroidUpgradeBenchBlockEntity.SLOT_MEMORY, 1, false);   // 途中で抜く
        });
        h.runAfterDelay(22, () -> {
            h.assertFalse(bench.working(), "メモリを抜いても続ける");
            h.assertTrue(bench.progress() == 0, "メモリを抜いても進みが残る");
            h.assertTrue(items.getStackInSlot(AndroidUpgradeBenchBlockEntity.SLOT_CIRCUIT).getCount() == 5, "やめたのに材料を使った");
            items.setStackInSlot(AndroidUpgradeBenchBlockEntity.SLOT_MEMORY, pulled[0]);
            bench.press(AndroidUpgradeBenchBlockEntity.BUTTON_START);
        });
        int done = 22 + AndroidUpgradeBenchBlockEntity.DURATION + 3;
        h.runAfterDelay(done, () -> {
            ItemStack memory = items.getStackInSlot(AndroidUpgradeBenchBlockEntity.SLOT_MEMORY);
            AndroidUpgrades up = AndroidUpgrades.of(memory);
            h.assertTrue(up.attack() == 1 && up.tier() == 1, "攻撃が1段上がらない: " + up);
            h.assertTrue(items.getStackInSlot(AndroidUpgradeBenchBlockEntity.SLOT_CIRCUIT).getCount() == 3
                    && items.getStackInSlot(AndroidUpgradeBenchBlockEntity.SLOT_ACTUATOR).getCount() == 2, "1段の材料を使っていない");
            h.assertTrue(bench.energy().getEnergyStored() < AndroidUpgradeBenchBlockEntity.CAPACITY - AndroidUpgradeBenchBlockEntity.fe(1) * 9 / 10,
                    "電力を使っていない");
            h.assertFalse(bench.working(), "終わっても止まらない");
            // 4段目からはコラプサー・インゴットも要る
            AndroidUpgrades.set(memory, new AndroidUpgrades(3, 0, 0, 0));
            h.assertTrue("no_material".equals(AndroidUpgradeBenchBlockEntity.problem(memory, AndroidUpgrades.SPEED, new ItemStack[] {
                    new ItemStack(item("fusion_circuit"), 3), new ItemStack(item("precision_actuator"), 1), ItemStack.EMPTY})),
                    "4段目にコラプサー・インゴットが要らない");
            h.succeed();
        });
    }

    /** 改良したメモリのステーションは、合うキットでしか印刷しない。印刷したアンドロイドは改良の分だけ体力と速さが上がる。 */
    @GameTest(template = EMPTY, batch = "android_upgrade_station", timeoutTicks = 160)
    public static void stationPrintsWithTheMatchingKit(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(STATION);
        level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, true);
        h.setBlock(STATION, SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity s = h.getBlockEntity(STATION);
        s.energy().setEnergy(AndroidStationBlockEntity.CAPACITY);
        s.setOwner(java.util.UUID.nameUUIDFromBytes(("android-upgrade-test" + h.absolutePos(BlockPos.ZERO))
                .getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_MEMORY, memory(AndroidKind.BLADE, new AndroidUpgrades(2, 0, 1, 0)));
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_KIT, new ItemStack(item("android_kit"), 2));
        h.runAfterDelay(30, () -> {
            h.assertTrue(androids(h).isEmpty(), "合わないキットで印刷した");
            h.assertTrue(s.items().getStackInSlot(AndroidStationBlockEntity.SLOT_KIT).getCount() == 2, "合わないキットを使った");
            s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_KIT, new ItemStack(item("improved_android_kit"), 2));
        });
        h.runAfterDelay(70, () -> {
            List<RuinAndroid> list = androids(h);
            h.assertTrue(list.size() == 1, "合うキットで印刷しない: " + list.size());
            RuinAndroid a = list.get(0);
            double baseHp = a.getAttribute(Attributes.MAX_HEALTH).getBaseValue();
            h.assertTrue(Math.abs(a.getMaxHealth() - baseHp * 1.4) < 0.01 && a.getHealth() == a.getMaxHealth(), "体力が2段ぶん上がらない");
            double baseSpeed = a.getAttribute(Attributes.MOVEMENT_SPEED).getBaseValue();
            h.assertTrue(Math.abs(a.getAttributeValue(Attributes.MOVEMENT_SPEED) - baseSpeed * 1.1) < 1e-4, "速さが1段上がらない");
            h.assertTrue(s.items().getStackInSlot(AndroidStationBlockEntity.SLOT_KIT).getCount() == 1, "改良型のキットを使っていない");
            // 保存して読み込み直しても、改良は残る
            CompoundTag tag = new CompoundTag();
            a.saveWithoutId(tag);
            RuinAndroid copy = SinguloEntities.BLADE_ANDROID.get().create(level);
            copy.load(tag);
            h.assertTrue(copy.upgrades().health() == 2 && Math.abs(copy.getMaxHealth() - baseHp * 1.4) < 0.01, "読み込み直すと改良が消える");
            a.discard();
            h.succeed();
        });
    }

    private static List<RuinAndroid> androids(GameTestHelper h) {
        BlockPos station = h.absolutePos(STATION);
        return h.getLevel().getEntitiesOfClass(RuinAndroid.class, new AABB(station).inflate(32), a -> station.equals(a.home()));
    }

    /** 基礎攻撃力の改良は、護衛のアンドロイドが与えるダメージに 1段 +15% でかかる。 */
    @GameTest(template = EMPTY)
    public static void attackUpgradeScalesDamage(GameTestHelper h) {
        RuinAndroid a = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel());
        a.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, 1, 1))));
        a.makeGuard(java.util.UUID.randomUUID(), h.absolutePos(new BlockPos(1, 1, 1)), RuinAndroid.MODE_GUARD, 0);
        a.setNoAi(true);
        h.getLevel().addFreshEntity(a);
        a.applyUpgrades(new AndroidUpgrades(0, 2, 0, 0));
        var pig = h.spawn(EntityType.PIG, new BlockPos(5, 1, 5));
        pig.setNoAi(true);
        float before = pig.getHealth();
        pig.hurt(h.getLevel().damageSources().mobAttack(a), 4);
        h.assertTrue(Math.abs(before - pig.getHealth() - 4 * 1.3F) < 0.01, "攻撃の改良がダメージにかからない: " + (before - pig.getHealth()));
        a.discard();
        pig.discard();
        h.succeed();
    }

    /** 携帯印刷機も、メモリの改良の段数に合うキットでしか印刷しない。 */
    @GameTest(template = EMPTY)
    public static void portablePrinterNeedsTheMatchingKit(GameTestHelper h) {
        ItemStack printer = new ItemStack(item("portable_android_printer"));
        List<ItemStack> contents = new java.util.ArrayList<>(PortableAndroidPrinterItem.contents(printer));
        contents.set(PortableAndroidPrinterItem.slot(0, PortableAndroidPrinterItem.SLOT_MEMORY),
                memory(AndroidKind.BLADE, new AndroidUpgrades(0, 0, 0, 0).raise(AndroidUpgrades.HEALTH)));
        contents.set(PortableAndroidPrinterItem.slot(0, PortableAndroidPrinterItem.SLOT_KIT), new ItemStack(item("android_kit"), 3));
        PortableAndroidPrinterItem.setContents(printer, contents);
        h.assertTrue(PortableAndroidPrinterItem.kits(printer, 0) == 0, "合わないキットを数えた");
        h.assertTrue("gui.singulo.portable_printer.wrong_kit".equals(PortableAndroidPrinterItem.problem(printer, 0)), "合わないキットのわけが出ない");
        contents.set(PortableAndroidPrinterItem.slot(0, PortableAndroidPrinterItem.SLOT_KIT), new ItemStack(item("improved_android_kit"), 3));
        PortableAndroidPrinterItem.setContents(printer, contents);
        h.assertTrue(PortableAndroidPrinterItem.kits(printer, 0) == 3, "合うキットを数えない");
        h.assertTrue(PortableAndroidPrinterItem.upgrades(printer, 0).health() == 1, "携帯印刷機がメモリの改良を読まない");
        h.succeed();
    }
}
