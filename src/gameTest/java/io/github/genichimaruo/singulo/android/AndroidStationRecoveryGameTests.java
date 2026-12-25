package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidStationRecoveryGameTests {
    private static final BlockPos STATION = new BlockPos(2, 1, 2);

    @GameTest(template = "empty", timeoutTicks = 360)
    public static void guardTransfersEquipmentWithMobLootDisabled(GameTestHelper helper) {
        var level = helper.getLevel();
        var station = station(helper);
        helper.startSequence().thenWaitUntil(() -> printedGuard(helper, station)).thenExecute(() -> {
            var guard = printedGuard(helper, station);
            // 以前のワールドではステーションの座標だけが保存されている。
            CompoundTag legacy = io.github.genichimaruo.singulo.test.harness.TestNbt.save(guard);
            legacy.remove("home_dimension");
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(guard, legacy);
            guard.inventory().setItem(RuinAndroid.SLOT_REPAIR, item("android_repair_kit", 5));
            boolean previous = level.getGameRules().get(GameRules.MOB_DROPS);
            try {
                level.getGameRules().set(GameRules.MOB_DROPS, false, level.getServer());
                guard.kill(level);
            } finally {
                level.getGameRules().set(GameRules.MOB_DROPS, previous, level.getServer());
            }
        }).thenWaitUntil(() -> printedGuard(helper, station)).thenExecute(() -> {
            var replacement = printedGuard(helper, station);
            assertRepairKits(helper, replacement);
            helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(station.getBlockPos()).inflate(6),
                    drop -> drop.getItem().is(item("android_repair_kit", 1).getItem())).isEmpty(), "転送した装備が地面にも落ちた");
            replacement.discard();
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 360)
    public static void guardReprintsAtHomeAfterNetherDeath(GameTestHelper helper) {
        var station = station(helper);
        helper.startSequence().thenWaitUntil(() -> printedGuard(helper, station)).thenExecute(() -> {
            var guard = printedGuard(helper, station);
            var nether = helper.getLevel().getServer().getLevel(Level.NETHER);
            BlockPos destination = station.getBlockPos().atY(190);
            nether.getChunkAt(destination);
            var traveller = (RuinAndroid) guard.teleport(new TeleportTransition(nether, Vec3.atCenterOf(destination),
                    Vec3.ZERO, 0, 0, TeleportTransition.DO_NOTHING));
            helper.assertTrue(traveller != null && traveller.level() == nether, "護衛がネザーに到着しない");
            try {
                CompoundTag saved = io.github.genichimaruo.singulo.test.harness.TestNbt.save(traveller);
                helper.assertTrue(helper.getLevel().dimension().identifier().toString().equals(saved.getStringOr("home_dimension", "")), "元の次元が保存されない");
                saved.remove("home_dimension");
                CompoundTag pending = saved.copy();
                BlockPos unavailable = station.getBlockPos().above(3);
                pending.put("home", io.github.genichimaruo.singulo.compat.NbtCompat.writeBlockPos(unavailable));
                io.github.genichimaruo.singulo.test.harness.TestNbt.load(traveller, pending);
                traveller.setNoAi(true);
                CompoundTag unresolved = io.github.genichimaruo.singulo.test.harness.TestNbt.save(traveller);
                helper.assertTrue(!unresolved.contains("home_dimension") && io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(unresolved, "home").orElseThrow().equals(unavailable),
                        "ステーション未確認の旧リンクが失われたか、移動先の次元に確定された");
                io.github.genichimaruo.singulo.test.harness.TestNbt.load(traveller, unresolved);
                helper.assertTrue(!traveller.orphan() && traveller.home() == null, "再読込で保留中のリンクが失われた");
                io.github.genichimaruo.singulo.test.harness.TestNbt.load(traveller, saved);
                traveller.setNoAi(true);
                traveller.tickCount = 20;
                traveller.tick();
                helper.assertTrue(!traveller.orphan() && traveller.home() == null, "別次元の同じ座標を自分のステーションとして扱った");
                traveller.inventory().setItem(RuinAndroid.SLOT_REPAIR, item("android_repair_kit", 5));
                traveller.kill(nether);
                helper.assertTrue(!station.manages(traveller.getUUID()), "死亡した護衛が元のステーションに登録されたまま");
            } finally {
                traveller.discard();
            }
        }).thenWaitUntil(() -> printedGuard(helper, station)).thenExecute(() -> {
            var replacement = printedGuard(helper, station);
            assertRepairKits(helper, replacement);
            helper.assertTrue(station.items().getStackInSlot(AndroidStationBlockEntity.SLOT_KIT).isEmpty(), "再印刷に予備キットを使わなかった");
            replacement.discard();
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 240)
    public static void legacyGuardLinksToNewStationAfterHomeRemoval(GameTestHelper helper) {
        var old = station(helper);
        RuinAndroid[] guards = new RuinAndroid[1];
        helper.startSequence().thenWaitUntil(() -> printedGuard(helper, old)).thenExecute(() -> {
            var guard = printedGuard(helper, old);
            guards[0] = guard;
            CompoundTag legacy = io.github.genichimaruo.singulo.test.harness.TestNbt.save(guard);
            legacy.remove("home_dimension");
            helper.setBlock(STATION, Blocks.AIR);
            helper.setBlock(STATION, SinguloBlocks.ANDROID_STATION.get());
            AndroidStationBlockEntity replacement = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, STATION);
            helper.assertTrue(old.isRemoved() && old.getBlockPos().equals(replacement.getBlockPos()), "元のステーションが同じ座標で交換されなかった");
            replacement.setOwner(guard.owner());
            replacement.items().setStackInSlot(AndroidStationBlockEntity.SLOT_MEMORY, item(AndroidKind.BLADE.memoryId(), 1));
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(guard, legacy);
            helper.assertTrue(!guard.orphan() && !replacement.manages(guard.getUUID()), "確認前にリンクが確定した");
        }).thenWaitUntil(() -> {
            var guard = guards[0];
            AndroidStationBlockEntity replacement = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, STATION);
            helper.assertTrue(guard.orphan(), "撤去済みの旧ステーションにリンクしたまま");
            replacement.press(AndroidStationBlockEntity.BUTTON_LINK);
            helper.assertTrue(replacement.manages(guard.getUUID()) && replacement.getBlockPos().equals(guard.home()), "生きている護衛を再リンクできない");
            guard.discard();
        }).thenSucceed();
    }

    /** 防衛戦の部隊がステーションを中身ごと持ち去り、その間に護衛が倒れた。取り返して置き直すと、印刷し直す（0.27.0 の不具合）。 */
    @GameTest(template = "empty", timeoutTicks = 480)
    public static void stationCarriedOffReprintsWhenItsGuardDiedMeanwhile(GameTestHelper helper) {
        var station = station(helper);
        UUID[] lost = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> printedGuard(helper, station)).thenExecute(() -> {
            var guard = printedGuard(helper, station);
            lost[0] = guard.getUUID();
            ItemStack packed = carryOff(helper, station);
            guard.kill(helper.getLevel());
            var restored = placeBack(helper, packed);
            helper.assertTrue(!restored.manages(lost[0]), "倒れた護衛を受け持ったまま（出かけていると待ち続けて印刷しない）");
        }).thenWaitUntil(() -> {
            AndroidStationBlockEntity restored = helper.getBlockEntity(STATION, AndroidStationBlockEntity.class);
            var replacement = printedGuard(helper, restored);
            helper.assertTrue(!replacement.getUUID().equals(lost[0]), "印刷し直していない");
        }).thenExecute(() -> printedGuard(helper, helper.getBlockEntity(STATION, AndroidStationBlockEntity.class)).discard()).thenSucceed();
    }

    /** 持ち去られている間にステーションを失った護衛は、取り返して置き直すと付け直る（キットを使って二重に印刷しない）。 */
    @GameTest(template = "empty", timeoutTicks = 360)
    public static void stationCarriedOffRelinksItsLivingGuard(GameTestHelper helper) {
        var station = station(helper);
        RuinAndroid[] guards = new RuinAndroid[1];
        ItemStack[] packed = new ItemStack[1];
        helper.startSequence().thenWaitUntil(() -> printedGuard(helper, station)).thenExecute(() -> {
            guards[0] = printedGuard(helper, station);
            packed[0] = carryOff(helper, station);
        }).thenWaitUntil(() -> helper.assertTrue(guards[0].orphan(), "ステーションを失ったと気づかない")).thenExecute(() -> {
            var restored = placeBack(helper, packed[0]);
            helper.assertTrue(restored.manages(guards[0].getUUID()) && restored.getBlockPos().equals(guards[0].home()) && !guards[0].orphan(),
                    "生きている護衛が付け直らない");
            helper.assertTrue(restored.items().getStackInSlot(AndroidStationBlockEntity.SLOT_KIT).getCount() == 1, "キットの数が変わった");
            guards[0].discard();
        }).thenSucceed();
    }

    /** しゃがんで右クリックすると、画面を開かずに入れられる。装甲板は積んでいない護衛に積む。 */
    @GameTest(template = "empty", timeoutTicks = 240)
    public static void sneakingInsertsPartsAndPlatesAreFitted(GameTestHelper helper) {
        var station = station(helper);
        var player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        ItemStack plate = item("android_armor_plate", 1);
        helper.assertFalse(station.useItem(player, plate, net.minecraft.world.InteractionHand.MAIN_HAND), "しゃがまずに入った（画面を開かない）");
        player.setShiftKeyDown(true);
        helper.assertTrue(station.useItem(player, plate, net.minecraft.world.InteractionHand.MAIN_HAND) && plate.isEmpty()
                && RuinAndroid.isArmorPlate(station.items().getStackInSlot(AndroidStationBlockEntity.SLOT_PLATE)), "装甲板が入らない");
        ItemStack kits = item("android_kit", 3);
        helper.assertTrue(station.useItem(player, kits, net.minecraft.world.InteractionHand.MAIN_HAND) && kits.isEmpty()
                && station.items().getStackInSlot(AndroidStationBlockEntity.SLOT_KIT).getCount() == 5, "キットが重ならない");
        ItemStack second = item("android_armor_plate", 1);
        helper.assertTrue(station.useItem(player, second, net.minecraft.world.InteractionHand.MAIN_HAND) && second.getCount() == 1,
                "埋まった欄に入れて物が消えた");
        ItemStack dirt = new ItemStack(net.minecraft.world.item.Items.DIRT);
        helper.assertFalse(station.useItem(player, dirt, net.minecraft.world.InteractionHand.MAIN_HAND), "入れられない物を受け取った");
        helper.startSequence().thenWaitUntil(() -> {
            var guard = printedGuard(helper, station);
            helper.assertTrue(RuinAndroid.isArmorPlate(guard.inventory().getItem(RuinAndroid.SLOT_PLATE)), "装甲板を積まない");
            helper.assertTrue(station.items().getStackInSlot(AndroidStationBlockEntity.SLOT_PLATE).isEmpty(), "装甲板が欄に残った");
        }).thenExecute(() -> printedGuard(helper, station).discard()).thenSucceed();
    }

    /** 防衛戦の部隊と同じく、ブロックエンティティを先に外して中身ごとの物にし、ブロックを消す。 */
    private static ItemStack carryOff(GameTestHelper helper, AndroidStationBlockEntity station) {
        var level = helper.getLevel();
        ItemStack packed = io.github.genichimaruo.singulo.raid.RaidBreach.packContents(level, station,
                new ItemStack(SinguloBlocks.ANDROID_STATION.get()));
        level.removeBlockEntity(station.getBlockPos());
        helper.setBlock(STATION, Blocks.AIR);
        return packed;
    }

    /** 中身ごとの物を置く（BlockItem と同じ順: 保存を読み、部品を移し、置いた人を知らせる）。 */
    private static AndroidStationBlockEntity placeBack(GameTestHelper helper, ItemStack packed) {
        var level = helper.getLevel();
        helper.setBlock(STATION, SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity restored = helper.getBlockEntity(STATION, AndroidStationBlockEntity.class);
        packed.get(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA).loadInto(restored, level.registryAccess());
        restored.applyComponentsFromItemStack(packed);
        BlockPos pos = restored.getBlockPos();
        level.getBlockState(pos).getBlock().setPlacedBy(level, pos, level.getBlockState(pos), null, packed);
        return restored;
    }

    private static void printingTick(GameTestHelper h, Consumer<AndroidStationBlockEntity> check) {
        h.startSequence().thenWaitUntil(() -> h.assertTrue(h.getLevel().getGameTime() % 10 == 0, "次の印刷判定を待つ"))
                .thenExecute(() -> check.accept(station(h))).thenSucceed();
    }

    private static void tick(GameTestHelper h, AndroidStationBlockEntity station) {
        AndroidStationBlockEntity.serverTick(h.getLevel(), station.getBlockPos(), station.getBlockState(), station);
    }

    @GameTest(template = "empty")
    public static void rejectedStationPrintKeepsSuppliesAndSlot(GameTestHelper h) {
        printingTick(h, station -> {
            station.kept(0).setItem(RuinAndroid.SLOT_REPAIR, item("android_repair_kit", 3));
            station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_REPAIR_STOCK, item("android_repair_kit", 2));
            station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_PLATE, item("android_armor_plate", 1));
            station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_WEAPON, item("android_weapon_module", 1));
            TestScope.cancelSpawn(h, RuinAndroid.class, () -> tick(h, station));
            h.assertTrue(station.signal() == 0 && station.energy().getEnergyStored() == AndroidStationBlockEntity.CAPACITY
                    && station.items().getStackInSlot(AndroidStationBlockEntity.SLOT_KIT).getCount() == 2
                    && station.kept(0).getItem(RuinAndroid.SLOT_REPAIR).getCount() == 3
                    && station.items().getStackInSlot(AndroidStationBlockEntity.SLOT_REPAIR_STOCK).getCount() == 2
                    && !station.items().getStackInSlot(AndroidStationBlockEntity.SLOT_PLATE).isEmpty()
                    && !station.items().getStackInSlot(AndroidStationBlockEntity.SLOT_WEAPON).isEmpty(),
                    "出現を拒否されたのに印刷の支払いや装備の移動が行われた");
            var restored = TestScope.reload(h, station, AndroidStationBlockEntity.class);
            tick(h, restored);
            var guards = h.getLevel().getEntitiesOfClass(RuinAndroid.class, h.getBounds());
            h.assertTrue(guards.size() == 1 && restored.manages(guards.getFirst().getUUID()) && restored.signal() == 15
                    && restored.energy().getEnergyStored() == AndroidStationBlockEntity.CAPACITY - restored.printFe()
                    && restored.items().getStackInSlot(AndroidStationBlockEntity.SLOT_KIT).getCount() == 1,
                    "拒否解除後に再読込した印刷枠が1体分だけ動かない");
            assertRepairKits(h, guards.getFirst());
        });
    }

    @GameTest(template = "empty")
    public static void stationCannotPrintTwiceFromJoinEvent(GameTestHelper h) {
        printingTick(h, station -> {
            TestScope.onFirstSpawn(h, RuinAndroid.class, event -> tick(h, station), () -> tick(h, station));
            var guards = h.getLevel().getEntitiesOfClass(RuinAndroid.class, h.getBounds());
            h.assertTrue(guards.size() == 1 && station.manages(guards.getFirst().getUUID())
                    && station.energy().getEnergyStored() == AndroidStationBlockEntity.CAPACITY - station.printFe()
                    && station.items().getStackInSlot(AndroidStationBlockEntity.SLOT_KIT).getCount() == 1,
                    "出現処理中に同じ印刷枠を二度使った");
        });
    }

    @GameTest(template = "empty")
    public static void stationRechecksMemoryAfterJoinEvent(GameTestHelper h) {
        printingTick(h, station -> {
            TestScope.onFirstSpawn(h, RuinAndroid.class, event ->
                    station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_MEMORY, item(AndroidKind.WHIP.memoryId(), 1)), () -> tick(h, station));
            h.assertTrue(station.signal() == 0 && station.energy().getEnergyStored() == AndroidStationBlockEntity.CAPACITY
                    && station.items().getStackInSlot(AndroidStationBlockEntity.SLOT_KIT).getCount() == 2
                    && h.getLevel().getEntitiesOfClass(RuinAndroid.class, h.getBounds()).isEmpty(),
                    "出現処理中にメモリを交換したのに旧型を印刷した");
        });
    }

    @GameTest(template = "empty")
    public static void stationReplacedDuringJoinKeepsStoredEquipment(GameTestHelper h) {
        printingTick(h, original -> {
            original.kept(0).setItem(RuinAndroid.SLOT_REPAIR, item("android_repair_kit", 5));
            TestScope.onFirstSpawn(h, RuinAndroid.class, event -> TestScope.reload(h, original, AndroidStationBlockEntity.class),
                    () -> tick(h, original));
            AndroidStationBlockEntity current = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, STATION);
            h.assertTrue(current != original && current.kept(0).getItem(RuinAndroid.SLOT_REPAIR).getCount() == 5
                    && current.energy().getEnergyStored() == AndroidStationBlockEntity.CAPACITY
                    && current.items().getStackInSlot(AndroidStationBlockEntity.SLOT_KIT).getCount() == 2
                    && h.getLevel().getEntitiesOfClass(RuinAndroid.class, h.getBounds()).isEmpty(),
                    "交換したステーションから保管品が消えたか、旧機が管理する個体が残った");
        });
    }

    @GameTest(template = "empty")
    public static void stationFillsInheritedBatteriesWhenPrinting(GameTestHelper h) {
        printingTick(h, station -> {
            station.kept(0).setItem(RuinAndroid.SLOT_BATTERY, item("android_battery_upgrade", 2));
            tick(h, station);
            var guard = h.getLevel().getEntitiesOfClass(RuinAndroid.class, h.getBounds()).getFirst();
            h.assertTrue(guard.batteries() == 2 && guard.charge() == guard.maxCharge(),
                    "引き継いだ増設電池を満たしていない " + guard.charge() + "/" + guard.maxCharge());
        });
    }

    private static AndroidStationBlockEntity station(GameTestHelper helper) {
        helper.setBlock(STATION, SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity station = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, STATION);
        station.setOwner(UUID.randomUUID());
        station.energy().setEnergy(AndroidStationBlockEntity.CAPACITY);
        station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_MEMORY, item(AndroidKind.BLADE.memoryId(), 1));
        station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_KIT, item("android_kit", 2));
        station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_UPGRADE, item("android_transfer_upgrade", 1));
        return station;
    }

    private static RuinAndroid printedGuard(GameTestHelper helper, AndroidStationBlockEntity station) {
        var guards = helper.getLevel().getEntitiesOfClass(RuinAndroid.class, new AABB(station.getBlockPos()).inflate(8),
                guard -> guard.isAlive() && station.manages(guard.getUUID()));
        helper.assertTrue(guards.size() == 1, "ステーションに護衛が1体いない");
        var guard = guards.getFirst();
        guard.setNoAi(true);
        guard.setNoGravity(true);
        helper.assertTrue(guard.printed(), "護衛の印刷中");
        return guard;
    }

    private static void assertRepairKits(GameTestHelper helper, RuinAndroid guard) {
        var kits = guard.inventory().getItem(RuinAndroid.SLOT_REPAIR);
        helper.assertTrue(kits.is(item("android_repair_kit", 1).getItem()) && kits.getCount() == 5, "後継機に自己修理キット5個が渡らない: " + kits);
    }

    private static ItemStack item(String id, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id(id)), count);
    }
}
