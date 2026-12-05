package io.github.genichimaruo.singulo.test.android;

import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.STATION;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.androids;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.item;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.station;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.AndroidFabricatorBlockEntity;
import io.github.genichimaruo.singulo.android.AndroidKind;
import io.github.genichimaruo.singulo.android.AndroidStationBlockEntity;
import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** ステーションでの印刷と転送、遺構の印刷台と設計メモリ。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidFabricationGameTests {
    private static final String EMPTY = "empty";

    private AndroidFabricationGameTests() {}

    /** ステーションは、メモリとキットと電力で護衛を1体だけ印刷し、キットと電力を使う。印刷中は傷つかない。 */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void stationPrintsOneGuard(GameTestHelper helper) {
        AndroidStationBlockEntity s = station(helper, 3);
        helper.runAtTickTime(40, () -> {
            List<RuinAndroid> list = androids(helper);
            helper.assertTrue(list.size() == 1, "1体だけ印刷されない: " + list.size());
            RuinAndroid a = list.get(0);
            helper.assertTrue(a instanceof BladeAndroid && a.isGuard() && !a.orphan(), "光刃型の護衛にならない");
            helper.assertTrue(s.items().getStackInSlot(AndroidStationBlockEntity.SLOT_KIT).getCount() == 2, "キットを1つ使っていない");
            helper.assertTrue(s.energy().getEnergyStored() == AndroidStationBlockEntity.CAPACITY - AndroidStationBlockEntity.PRINT_FE,
                    "印刷の電力を使っていない");
            helper.assertTrue(!a.printed(), "印刷がもう終わっている");
            helper.assertFalse(a.hurt(helper.getLevel().damageSources().magic(), 5), "印刷中に傷つく");
            a.discard();
            helper.succeed();
        });
    }

    /** 工場式印刷ユニットを積むと、印刷の電力が半分になり、半分の時間で印刷し終える。 */
    @GameTest(template = EMPTY, batch = "android_print_unit", timeoutTicks = 120)
    public static void printUnitHalvesPrinting(GameTestHelper helper) {
        AndroidStationBlockEntity s = station(helper, 1);
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_PRINT_UNIT, new ItemStack(item("android_factory_print_unit")));
        helper.assertTrue(s.hasPrintUnit(), "工場式印刷ユニットを積めない");
        long[] seen = {-1, -1};
        int[] energy = {-1};
        helper.onEachTick(() -> {
            List<RuinAndroid> list = androids(helper);
            if (!list.isEmpty() && seen[0] < 0) {
                seen[0] = helper.getTick();
                energy[0] = s.energy().getEnergyStored();
            }
            if (!list.isEmpty() && list.get(0).printed() && seen[1] < 0) {
                seen[1] = helper.getTick();
            }
        });
        helper.succeedWhen(() -> {
            List<RuinAndroid> now = androids(helper);
            helper.assertTrue(seen[1] >= 0, "印刷し終わらない: " + now.size() + " " + (now.isEmpty() ? "" : now.get(0).printProgress(0)
                    + " state=" + now.get(0).state() + " alive=" + now.get(0).isAlive()) + " seen=" + seen[0]);
            helper.assertTrue(energy[0] == AndroidStationBlockEntity.CAPACITY - AndroidStationBlockEntity.PRINT_FE / 2,
                    "印刷の電力が半分にならない: " + (AndroidStationBlockEntity.CAPACITY - energy[0]));
            helper.assertTrue(seen[1] - seen[0] <= RuinAndroid.PRINT_TICKS / 2 + 2, "印刷が半分の時間で終わらない: " + (seen[1] - seen[0]));
            androids(helper).forEach(RuinAndroid::discard);
        });
    }

    /** 転送アップグレードがあれば、倒れた護衛の持ち物はステーションへ送られ、次に印刷した護衛が持つ。 */
    @GameTest(template = EMPTY, batch = "android_transfer_inventory", timeoutTicks = 400)
    public static void transferUpgradePassesInventory(GameTestHelper helper) {
        AndroidStationBlockEntity s = station(helper, 2);
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_UPGRADE, new ItemStack(item("android_transfer_upgrade")));
        var water = new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1000);
        boolean[] transferred = {false};
        helper.onEachTick(() -> {
            List<RuinAndroid> current = androids(helper);
            // 持ち物の引継ぎだけを調べる。足場のない空テンプレートから歩いて落ちるのを避ける。
            current.forEach(a -> { a.setNoAi(true); a.setNoGravity(true); });
            if (transferred[0] || helper.getTick() < RuinAndroid.PRINT_TICKS + 30
                    || current.isEmpty() || !current.get(0).printed()) {
                return;
            }
            RuinAndroid first = current.get(0);
            transferred[0] = true;
            first.inventory().setItem(RuinAndroid.SLOT_REPAIR, new ItemStack(item("android_repair_kit"), 5));
            first.inventory().setItem(RuinAndroid.SLOT_TANK, new ItemStack(item("android_dual_tank_upgrade")));
            helper.assertTrue(first.fillTanks(water, false) == 1000, "護衛のタンクに水が入らない");
            // Mekanism を外したワールドでも、以前に積んだ化学物質は保存される。
            CompoundTag saved = first.saveWithoutId(new CompoundTag());
            CompoundTag chemical = saved.getList("chem_tanks", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(1);
            chemical.putString("id", "mekanism:oxygen");
            chemical.putLong("amount", 725);
            first.load(saved);
            helper.assertTrue(first.workConsole() == null && first.chemAmount("mekanism:oxygen") == 725, "待機中の護衛のタンクを復元できない");
            first.kill();
            var registries = helper.getLevel().registryAccess();
            s.loadWithComponents(s.saveWithFullMetadata(registries), registries);
            helper.assertTrue(helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new AABB(helper.absolutePos(STATION)).inflate(8), e -> e.getItem().is(item("android_repair_kit"))).isEmpty(),
                    "転送アップグレードがあるのに持ち物が落ちた");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(transferred[0], "最初の護衛が印刷されない");
            // 同じ組で並んで動くほかのテストのアンドロイドは数えない（このステーションのものだけ）
            List<RuinAndroid> list = androids(helper).stream()
                    .filter(a -> a.isAlive() && helper.absolutePos(STATION).equals(a.home())).toList();
            helper.assertTrue(list.size() == 1, "印刷し直されない: " + list.size());
            RuinAndroid next = list.get(0);
            ItemStack kits = next.inventory().getItem(RuinAndroid.SLOT_REPAIR);
            helper.assertTrue(kits.getCount() == 5, "持ち物が次の護衛に渡らない: " + kits);
            helper.assertTrue(next.workConsole() == null && next.inventory().getItem(RuinAndroid.SLOT_TANK).is(item("android_dual_tank_upgrade")),
                    "次の待機中の護衛にタンクが渡らない");
            helper.assertTrue(next.tankAmount(water) == 1000 && next.chemAmount("mekanism:oxygen") == 725,
                    "ステーションの再読込後に流体か化学物質を失った");
            next.discard();
        });
    }

    /** 遺構のアンドロイドが1体出撃中の印刷台を置く（出撃数2・印刷済み2）。 */
    private static AndroidFabricatorBlockEntity fabricatorWith(GameTestHelper helper, BlockPos at, RuinAndroid a) {
        helper.setBlock(at, SinguloBlocks.RUIN_ANDROID_FABRICATOR.get());
        AndroidFabricatorBlockEntity f = helper.getBlockEntity(at);
        CompoundTag tag = f.saveWithFullMetadata(helper.getLevel().registryAccess());
        tag.putString("kind", AndroidKind.BLADE.id);
        tag.putBoolean("wave", true);
        tag.putInt("wave_size", 2);
        tag.putInt("printed", 2);
        ListTag ids = new ListTag();
        ids.add(NbtUtils.createUUID(a.getUUID()));
        tag.put("androids", ids);
        f.loadWithComponents(tag, helper.getLevel().registryAccess());
        return f;
    }

    private static BladeAndroid ruinAndroid(GameTestHelper helper, BlockPos fabricator) {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        a.setNoAi(true);
        a.setHome(helper.absolutePos(fabricator));
        a.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(5, 1, 5))));
        helper.getLevel().addFreshEntity(a);
        return a;
    }

    private static int memories(GameTestHelper helper, BlockPos at) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(at)).inflate(4),
                e -> e.getItem().is(item(AndroidKind.BLADE.memoryId()))).stream().mapToInt(e -> e.getItem().getCount()).sum();
    }

    /** 読み込みが外れただけ（見つからないだけ）の生きているアンドロイドは、倒した扱いにならない（設計メモリは出ない）。 */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void fabricatorKeepsUnloadedAndroid(GameTestHelper helper) {
        BlockPos at = new BlockPos(2, 1, 2);
        BladeAndroid a = ruinAndroid(helper, at);
        AndroidFabricatorBlockEntity f = fabricatorWith(helper, at, a);
        a.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(memories(helper, at) == 0, "読み込まれていないだけのアンドロイドで設計メモリが出た");
            helper.assertTrue(f.alive() == 1, "読み込まれていないアンドロイドを出撃から外した");
            helper.succeed();
        });
    }

    /** 出撃したアンドロイドが全部倒されたら、設計メモリが（出る回なら）1つだけ出る。 */
    @GameTest(template = EMPTY, timeoutTicks = 160)
    public static void fabricatorDropsMemoryWhenAllDefeated(GameTestHelper helper) {
        BlockPos at = new BlockPos(2, 1, 2);
        BladeAndroid a = ruinAndroid(helper, at);
        AndroidFabricatorBlockEntity f = fabricatorWith(helper, at, a);
        f.setMemoryChanceForTest(1);
        a.kill();
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(f.alive() == 0, "倒したアンドロイドが出撃に残っている");
            helper.assertTrue(memories(helper, at) == 1, "設計メモリが1つ出ない: " + memories(helper, at));
            for (ItemEntity e : helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(at)).inflate(4))) {
                e.discard();
            }
            helper.succeed();
        });
    }

    /** 設計メモリが出ない回: 全部倒しても何も出ず、台は1日休む（確率は半分）。 */
    @GameTest(template = EMPTY, timeoutTicks = 160)
    public static void fabricatorSometimesDropsNoMemory(GameTestHelper helper) {
        helper.assertTrue(AndroidFabricatorBlockEntity.MEMORY_CHANCE == 0.5F, "設計メモリの確率が半分でない: " + AndroidFabricatorBlockEntity.MEMORY_CHANCE);
        BlockPos at = new BlockPos(2, 1, 2);
        BladeAndroid a = ruinAndroid(helper, at);
        AndroidFabricatorBlockEntity f = fabricatorWith(helper, at, a);
        f.setMemoryChanceForTest(0);
        a.kill();
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(f.alive() == 0, "倒したアンドロイドが出撃に残っている");
            helper.assertTrue(memories(helper, at) == 0, "出ない回なのに設計メモリが出た: " + memories(helper, at));
            helper.succeed();
        });
    }

    /** 同じ場所にステーションを置き直しても、前の護衛は身寄りのないアンドロイドになり、新しいステーションでリンクできる。 */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void replacedStationRelinksOldGuard(GameTestHelper helper) {
        station(helper, 1);
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 30, () -> {
            RuinAndroid old = androids(helper).get(0);
            old.moveTo(old.position().add(3, 0, 0));
            helper.setBlock(STATION, net.minecraft.world.level.block.Blocks.AIR);
            AndroidStationBlockEntity s = station(helper, 0);
            helper.runAfterDelay(45, () -> {
                helper.assertTrue(old.orphan(), "置き直したステーションの前の護衛が身寄りのないアンドロイドにならない");
                s.press(AndroidStationBlockEntity.BUTTON_LINK);
                s.press(AndroidStationBlockEntity.BUTTON_MODE_FOLLOW);
                helper.assertTrue(!old.orphan() && helper.absolutePos(STATION).equals(old.home()), "新しいステーションにリンクできない");
                helper.assertTrue(old.mode() == RuinAndroid.MODE_FOLLOW && s.manages(old.getUUID()), "新しいステーションで操作できない");
                old.discard();
                helper.succeed();
            });
        });
    }

    /** 生産アップグレードがあれば2体まで印刷する（1体目がステーションの上からどいてから、2体目を印刷する）。 */
    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void productionUpgradePrintsTwo(GameTestHelper helper) {
        AndroidStationBlockEntity s = station(helper, 3);
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_PRODUCTION, new ItemStack(item("android_production_upgrade")));
        helper.succeedWhen(() -> {
            List<RuinAndroid> list = androids(helper).stream().filter(RuinAndroid::isAlive).toList();
            helper.assertTrue(list.size() == 2, "2体印刷されない: " + list.size());
            helper.assertTrue(list.stream().allMatch(a -> s.manages(a.getUUID())), "ステーションが2体とも受け持っていない");
            helper.assertTrue(s.items().getStackInSlot(AndroidStationBlockEntity.SLOT_KIT).getCount() == 1, "キットを2つ使っていない");
            list.forEach(RuinAndroid::discard);
        });
    }
}
