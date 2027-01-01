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
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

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
        h.assertTrue(ItemStack.isSameItemSameTags(cleared, plain), "改良を消したメモリが、ふつうのメモリと重ならない");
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
        AndroidUpgradeBenchBlockEntity bench = (AndroidUpgradeBenchBlockEntity) h.getBlockEntity(BENCH);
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

    /** 改良の途中でメモリを1回の操作で入れ替えても、進みは引き継がれない（0.24.0 のレビュー。高い段の改良を安く済ませない）。 */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void benchSwapResetsProgress(GameTestHelper h) {
        h.setBlock(BENCH, SinguloBlocks.ANDROID_UPGRADE_BENCH.get());
        AndroidUpgradeBenchBlockEntity bench = (AndroidUpgradeBenchBlockEntity) h.getBlockEntity(BENCH);
        bench.energy().setEnergy(AndroidUpgradeBenchBlockEntity.CAPACITY);
        var items = bench.items();
        items.setStackInSlot(AndroidUpgradeBenchBlockEntity.SLOT_MEMORY, new ItemStack(item(AndroidKind.SABER.memoryId())));
        items.setStackInSlot(AndroidUpgradeBenchBlockEntity.SLOT_CIRCUIT, new ItemStack(item("fusion_circuit"), 5));
        items.setStackInSlot(AndroidUpgradeBenchBlockEntity.SLOT_ACTUATOR, new ItemStack(item("precision_actuator"), 3));
        bench.press(AndroidUpgradeBenchBlockEntity.BUTTON_SELECT + AndroidUpgrades.ATTACK);
        bench.press(AndroidUpgradeBenchBlockEntity.BUTTON_START);
        h.runAfterDelay(20, () -> {
            h.assertTrue(bench.progress() > 0, "進まない");
            // 抜かずに、段の高い同じ型のメモリへ1回で入れ替える
            items.setStackInSlot(AndroidUpgradeBenchBlockEntity.SLOT_MEMORY, memory(AndroidKind.SABER, new AndroidUpgrades(3, 0, 0, 0)));
            h.assertFalse(bench.working(), "メモリを入れ替えても続ける");
            h.assertTrue(bench.progress() == 0, "メモリを入れ替えても進みが残る");
            h.succeed();
        });
    }

    /** 改良したメモリのステーションは、合うキットでしか印刷しない。印刷したアンドロイドは改良の分だけ体力と速さが上がり、段数が手元へ送られる。 */
    @GameTest(template = EMPTY, batch = "android_upgrade_station", timeoutTicks = 160)
    public static void stationPrintsWithTheMatchingKit(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(STATION);
        level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, true);
        h.setBlock(STATION, SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity s = (AndroidStationBlockEntity) h.getBlockEntity(STATION);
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
            h.assertTrue(a.upgradeTier() == 3, "改良の段数が手元へ送られない（縁の色と肩の印）: " + a.upgradeTier());
            // 保存して読み込み直しても、改良は残る
            CompoundTag tag = new CompoundTag();
            a.saveWithoutId(tag);
            RuinAndroid copy = SinguloEntities.BLADE_ANDROID.get().create(level);
            copy.load(tag);
            h.assertTrue(copy.upgrades().health() == 2 && Math.abs(copy.getMaxHealth() - baseHp * 1.4) < 0.01, "読み込み直すと改良が消える");
            h.assertTrue(copy.upgradeTier() == 3, "読み込み直すと改良の段数の印が消える");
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

    private static <T extends RuinAndroid> T armed(GameTestHelper h, EntityType<T> type, int weapon) {
        T a = type.create(h.getLevel());
        a.applyUpgrades(new AndroidUpgrades(0, 0, 0, weapon));
        return a;
    }

    /** 画面の顔のアイコンと付け毛の色は、どの型にもあり、別の型の色を借りない。 */
    @GameTest(setupTicks = 20, template = EMPTY)
    public static void everyKindHasItsOwnFaceColors(GameTestHelper h) {
        var colors = io.github.genichimaruo.singulo.generated.GeneratedAndroidColors.BY_KIND;
        var seen = new java.util.HashSet<Object>();
        for (AndroidKind kind : AndroidKind.values()) {
            h.assertTrue(colors.containsKey(kind.id), kind + " の髪と瞳の色がない");
            h.assertTrue(seen.add(colors.get(kind.id)), kind + " の髪と瞳の色がほかの型と同じ");
        }
        h.succeed();
    }

    /** 斧型の跳びかかり: 武器を改造すると、着地の斬撃が届く範囲も広がる。 */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void axeLeapReachGrowsWithItsWeapon(GameTestHelper h) {
        for (BlockPos p : BlockPos.betweenClosed(0, 0, 0, 7, 0, 7)) h.setBlock(p, net.minecraft.world.level.block.Blocks.STONE);
        var husk = h.spawn(EntityType.HUSK, new BlockPos(6, 1, 3));
        husk.setNoAi(true);
        husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
        husk.setHealth(200);
        husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        // 的は、改造なしの範囲のすぐ外、2回改造した範囲の内側
        AxeAndroid[] axe = {leaping(h, husk, 0)};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(axe[0].state() != AxeAndroid.STATE_LEAP, "着地を待っている"))
                .thenExecute(() -> {
                    h.assertTrue(husk.getHealth() == 200, "改造していない斧が、範囲の外まで届いた");
                    axe[0].discard();
                    axe[0] = leaping(h, husk, 2);
                })
                .thenWaitUntil(() -> h.assertTrue(axe[0].state() != AxeAndroid.STATE_LEAP, "着地を待っている"))
                .thenExecute(() -> h.assertTrue(husk.getHealth() < 200, "武器を改造しても、跳びかかりの範囲が広がらない"))
                .thenSucceed();
    }

    private static AxeAndroid leaping(GameTestHelper h, net.minecraft.world.entity.monster.Monster target, int weapon) {
        AxeAndroid axe = armed(h, SinguloEntities.AXE_ANDROID.get(), weapon);
        axe.moveTo(target.getX() - AxeAndroid.LEAP_RADIUS - AxeAndroid.LEAP_STEP - target.getBbWidth() / 2, target.getY(), target.getZ(), 0, 0);
        h.getLevel().addFreshEntity(axe);
        io.github.genichimaruo.singulo.test.harness.TestScope.of(h).defer(axe::discard);
        axe.setTarget(target);
        axe.setState(AxeAndroid.STATE_LEAP);
        return axe;
    }

    /** 武器の改造: 型ごとの数が、改造の回数だけ増える。回数は手元へも送る（鞭の長さ・衝撃波の描画に使う）。 */
    @GameTest(template = EMPTY)
    public static void weaponModificationsScaleEachKind(GameTestHelper h) {
        for (AndroidKind kind : AndroidKind.values()) {
            h.assertTrue(kind.weaponLevels >= 2 && kind.weaponLevels <= 3, kind + " の武器の改造の回数が2〜3でない");
        }
        h.assertTrue(armed(h, SinguloEntities.BLADE_ANDROID.get(), 0).pillarsAround() == 2
                && armed(h, SinguloEntities.BLADE_ANDROID.get(), 2).pillarsAround() == 4, "光柱の数が増えない");
        h.assertTrue(Math.abs(armed(h, SinguloEntities.WHIP_ANDROID.get(), 2).reach() - (WhipAndroid.REACH + 2 * WhipAndroid.REACH_STEP)) < 1e-9,
                "鞭がのびない");
        h.assertTrue(armed(h, SinguloEntities.SABER_ANDROID.get(), 0).waves() == 1 && armed(h, SinguloEntities.SABER_ANDROID.get(), 2).waves() == 3,
                "斬撃波が増えない");
        AxeAndroid axe = armed(h, SinguloEntities.AXE_ANDROID.get(), 1);
        h.assertTrue(axe.shockwaveLength() > AxeAndroid.SHOCKWAVE_LENGTH && axe.leapRadius() > AxeAndroid.LEAP_RADIUS, "斧の範囲が広がらない");
        h.assertTrue(armed(h, SinguloEntities.BIT_ANDROID.get(), 0).bitsOut() == BitAndroid.BITS_OUT
                && armed(h, SinguloEntities.BIT_ANDROID.get(), 2).bitsOut() == BitAndroid.BITS, "ビットが増えない");
        h.assertTrue(armed(h, SinguloEntities.GUNNER_ANDROID.get(), 2).magazine() == GunnerAndroid.MAGAZINE + 2, "弾が増えない");
        h.assertTrue(armed(h, SinguloEntities.SPARK_ANDROID.get(), 2).arcChain() == SparkAndroid.ARC_CHAIN + 2, "アークの連鎖が増えない");
        h.assertTrue(armed(h, SinguloEntities.MEDIC_ANDROID.get(), 2).repairAmount() == MedicAndroid.REPAIR_AMOUNT + 2, "修理の量が増えない");
        ScytheAndroid scythe0 = armed(h, SinguloEntities.SCYTHE_ANDROID.get(), 0), scythe2 = armed(h, SinguloEntities.SCYTHE_ANDROID.get(), 2);
        h.assertTrue(scythe2.hookRadius() == scythe0.hookRadius() + 2 && scythe2.gatherRadius() == scythe0.gatherRadius() + 2
                && scythe2.totalityTicks() == scythe0.totalityTicks() + 20, "引き寄せと皆既がのびない");
        ShiftAndroid shift0 = armed(h, SinguloEntities.SHIFT_ANDROID.get(), 0), shift1 = armed(h, SinguloEntities.SHIFT_ANDROID.get(), 1),
                shift2 = armed(h, SinguloEntities.SHIFT_ANDROID.get(), 2), shift3 = armed(h, SinguloEntities.SHIFT_ANDROID.get(), 3);
        h.assertTrue(shift0.shots() == 1 && shift1.shots() == 2 && shift2.shots() == 2 && shift3.shots() == 3, "砲の弾が増えない");
        h.assertTrue(shift1.shiftTicks() == ShiftAndroid.SHIFT && shift2.shiftTicks() < ShiftAndroid.SHIFT
                && shift2.shiftTicks() > ShiftAndroid.SHIFT_SWAP, "道具を変える時間が縮まない、または変わる前に終わる");
        h.assertTrue(ShiftAndroid.SHOT_FIRE + ShiftAndroid.SHOT_GAP * 2 < ShiftAndroid.SHOT, "3発目が砲撃の時間に収まらない");
        // 保存して読み込み直しても、回数は手元へ送る値ごと戻る
        CompoundTag tag = new CompoundTag();
        shift3.saveWithoutId(tag);
        ShiftAndroid copy = SinguloEntities.SHIFT_ANDROID.get().create(h.getLevel());
        copy.load(tag);
        h.assertTrue(copy.weaponLevel() == 3 && copy.shots() == 3, "読み込み直すと武器の改造が消える");
        h.succeed();
    }

    /** 刀型の武器の改造: 残心の深い斬撃に続けて、改造1回ごとに浅い追い斬りが入る。 */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void katanaFollowUpCuts(GameTestHelper h) {
        float[] loss = new float[2];
        for (int run = 0; run < 2; run++) {
            KatanaAndroid k = SinguloEntities.KATANA_ANDROID.get().create(h.getLevel());
            k.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, 1, 1 + run * 3))));
            k.setNoAi(true);
            h.getLevel().addFreshEntity(k);
            k.skipPrinting(RuinAndroid.PRINT_TICKS);
            k.applyUpgrades(new AndroidUpgrades(0, 0, 0, run * 2));
            var dummy = h.spawn(EntityType.ZOMBIE, new BlockPos(5, 1, 1 + run * 3));
            dummy.setNoAi(true);
            dummy.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
            dummy.setHealth(200);
            Vec3 from = k.position(), to = dummy.position().add(1.5, 0, 0);
            h.assertTrue(k.cutAlong(h.getLevel(), from, to) == 1, "通り道の相手を斬らない");
            float before = dummy.getHealth();
            k.releaseCuts(h.getLevel());
            loss[run] = before - dummy.getHealth();
            k.discard();
            dummy.discard();
        }
        h.assertTrue(loss[1] - loss[0] > 2 * KatanaAndroid.IAI_FOLLOW_DAMAGE * 0.9F, "追い斬りが入らない: " + loss[0] + " / " + loss[1]);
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
