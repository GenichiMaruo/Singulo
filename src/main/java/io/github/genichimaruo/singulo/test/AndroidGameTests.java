package io.github.genichimaruo.singulo.test;
import io.github.genichimaruo.singulo.android.work.WorkJob;
import io.github.genichimaruo.singulo.android.work.WorkConsoleView;
import io.github.genichimaruo.singulo.android.work.WorkCapacity;
import io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity;
import io.github.genichimaruo.singulo.android.work.RecipeData;
import io.github.genichimaruo.singulo.android.work.ProcedureStep;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;
import net.minecraft.world.entity.EntitySpawnReason;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.AndroidFabricatorBlockEntity;
import io.github.genichimaruo.singulo.android.AndroidKind;
import io.github.genichimaruo.singulo.android.AndroidLaser;
import io.github.genichimaruo.singulo.android.AndroidStationBlockEntity;
import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;

/** アンドロイド（充電・護衛・組立ステーション・転送アップグレード・アンドロイド用のガラス）の確認。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidGameTests {
    private static final String EMPTY = "empty";
    private static final BlockPos STATION = new BlockPos(2, 1, 2);

    private AndroidGameTests() {}

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.getValue(Singulo.id(id));
    }

    /** 染めたティーカップを右クリックで置くと、その色のカップのブロックになり、壊すと同じ色のティーカップが落ちる。 */
    @GameTest(template = EMPTY)
    public static void teacupPlacesAsDyedBlockAndDropsItself(GameTestHelper helper) {
        BlockPos floor = new BlockPos(2, 1, 2);
        helper.setBlock(floor, net.minecraft.world.level.block.Blocks.STONE);
        ItemStack cup = new ItemStack(item("android_teacup"));
        cup.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new net.minecraft.world.item.component.DyedItemColor(0x3366CC));
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, cup);
        BlockPos abs = helper.absolutePos(floor);
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(abs).add(0, 0.5, 0),
                net.minecraft.core.Direction.UP, abs, false);
        cup.useOn(new net.minecraft.world.item.context.UseOnContext(player, net.minecraft.world.InteractionHand.MAIN_HAND, hit));
        BlockPos placed = floor.above();
        helper.assertBlockPresent(io.github.genichimaruo.singulo.registry.SinguloBlocks.TEACUP.get(), placed);
        helper.assertTrue(io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, placed) instanceof io.github.genichimaruo.singulo.android.TeacupBlockEntity be
                && be.color() == 0x3366CC, "置いたカップが染めた色にならない");
        helper.assertTrue(player.getMainHandItem().isEmpty(), "置いたのにティーカップが減らない");
        helper.getLevel().destroyBlock(helper.absolutePos(placed), true);
        helper.succeedWhen(() -> {
            var drops = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new net.minecraft.world.phys.AABB(helper.absolutePos(placed)).inflate(2));
            helper.assertTrue(drops.stream().anyMatch(e -> e.getItem().is(item("android_teacup"))
                    && (net.minecraft.world.item.component.DyedItemColor.getOrDefault(e.getItem(), 0) & 0xFFFFFF) == 0x3366CC),
                    "壊しても同じ色のティーカップが落ちない: " + drops.stream().map(e -> e.getItem() + " " + e.getItem().getComponents()).toList());
        });
    }

    /** 電力・設計メモリ・キットのあるステーションを置く。 */
    private static AndroidStationBlockEntity station(GameTestHelper helper, int kits) {
        return station(helper, STATION, kits);
    }

    private static AndroidStationBlockEntity station(GameTestHelper helper, BlockPos station, int kits) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(station);
        // Accelerated tests can outrun asynchronous ticket promotion. Wait for
        // the fixture's chunk to tick before starting its 40-tick print clock.
        level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, true);
        level.getChunkAt(pos);
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
        level.getServer().managedBlock(() -> {
            level.getChunkSource().pollTask();
            return level.isPositionEntityTicking(pos) || System.nanoTime() >= deadline;
        });
        helper.assertTrue(level.isPositionEntityTicking(pos), "Station fixture chunk did not become ticking");
        helper.setBlock(station, SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity s = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, station);
        s.energy().setEnergy(AndroidStationBlockEntity.CAPACITY);
        // 持ち主のいないステーションは、24ブロック以内の持ち主のいない身寄りのない護衛を見つけると、リンクを待って印刷しない。
        // となりで並んで動くテストが置いていった護衛で止まらないよう、テストの場所から決まる持ち主にする（置き直しても同じ）。
        s.setOwner(java.util.UUID.nameUUIDFromBytes(("android-station-test" + helper.absolutePos(BlockPos.ZERO))
                .getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_MEMORY, new ItemStack(item(AndroidKind.BLADE.memoryId())));
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_KIT, new ItemStack(item("android_kit"), kits));
        return s;
    }

    /** ふつうの拠点と同じく、ステーション・階段の下の段まで床を張る（上の面へ1段で上がれるように）。 */
    private static void floor(GameTestHelper helper) {
        for (BlockPos p : BlockPos.betweenClosed(0, 0, 0, 7, 0, 7)) {
            helper.setBlock(p, net.minecraft.world.level.block.Blocks.STONE);
        }
    }

    /** このテストのステーションが印刷したアンドロイド（並んで動くほかのテストのものは数えない。少し離れていても数える）。 */
    private static List<RuinAndroid> androids(GameTestHelper helper) {
        BlockPos station = helper.absolutePos(STATION);
        return helper.getLevel().getEntitiesOfClass(RuinAndroid.class, new AABB(station).inflate(32), a -> station.equals(a.home()));
    }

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
            helper.assertFalse(a.hurtOrSimulate(helper.getLevel().damageSources().magic(), 5), "印刷中に傷つく");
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

    /** 護衛はプレイヤーの攻撃で傷つかず、ふつうのダメージでは傷つく。体力はコンパレーターに出る。 */
    @GameTest(template = EMPTY, batch = "android_guard_hp", timeoutTicks = 160)
    public static void guardIgnoresPlayersAndReportsHealth(GameTestHelper helper) {
        AndroidStationBlockEntity s = station(helper, 1);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 30, () -> {
            RuinAndroid a = androids(helper).get(0);
            float before = a.getHealth();
            a.hurtOrSimulate(helper.getLevel().damageSources().playerAttack(player), 10);
            helper.assertTrue(a.getHealth() == before, "プレイヤーの攻撃で傷ついた");
            a.invulnerableTime = 0;
            a.hurtOrSimulate(helper.getLevel().damageSources().magic(), 15);
            helper.assertTrue(a.getHealth() < before, "ふつうのダメージで傷つかない: printed=" + a.printed() + " state=" + a.state()
                    + " hp=" + a.getHealth() + "/" + before);
            // 体力を知らせる（毎秒）のを待って、コンパレーターの値を見る
            helper.runAfterDelay(25, () -> {
                // Recovery and the periodic report coincide every 100 entity ticks.
                a.setHealth(a.getMaxHealth() / 2);
                a.tickCount = 100;
                a.tick();
                helper.assertTrue(a.getHealth() > a.getMaxHealth() / 2, "Recovery did not run at the report boundary");
                int signal = s.signal();
                int want = (int) Math.ceil(15 * a.getHealth() / a.getMaxHealth());
                helper.assertTrue(signal == want, "コンパレーターの値が体力と合わない: " + signal + " / " + want);
                a.discard();
                helper.succeed();
            });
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
            CompoundTag saved = io.github.genichimaruo.singulo.test.harness.TestNbt.save(first);
            CompoundTag chemical = saved.getListOrEmpty("chem_tanks").getCompoundOrEmpty(1);
            chemical.putString("id", "mekanism:oxygen");
            chemical.putLong("amount", 725);
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(first, saved);
            helper.assertTrue(first.workConsole() == null && first.chemAmount("mekanism:oxygen") == 725, "待機中の護衛のタンクを復元できない");
            first.kill((net.minecraft.server.level.ServerLevel) first.level());
            var registries = helper.getLevel().registryAccess();
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(s, s.saveWithFullMetadata(registries), registries);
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
        AndroidFabricatorBlockEntity f = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, at);
        CompoundTag tag = f.saveWithFullMetadata(helper.getLevel().registryAccess());
        tag.putString("kind", AndroidKind.BLADE.id);
        tag.putBoolean("wave", true);
        tag.putInt("wave_size", 2);
        tag.putInt("printed", 2);
        ListTag ids = new ListTag();
        ids.add(io.github.genichimaruo.singulo.compat.NbtCompat.createUUID(a.getUUID()));
        tag.put("androids", ids);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(f, tag, helper.getLevel().registryAccess());
        return f;
    }

    private static BladeAndroid ruinAndroid(GameTestHelper helper, BlockPos fabricator) {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        a.setNoAi(true);
        a.setHome(helper.absolutePos(fabricator));
        a.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(5, 1, 5))));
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
        a.kill((net.minecraft.server.level.ServerLevel) a.level());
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
        a.kill((net.minecraft.server.level.ServerLevel) a.level());
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(f.alive() == 0, "倒したアンドロイドが出撃に残っている");
            helper.assertTrue(memories(helper, at) == 0, "出ない回なのに設計メモリが出た: " + memories(helper, at));
            helper.succeed();
        });
    }

    /** 護衛の技はボス・中立の動物・村人・プレイヤーに当たらず、敵対モブには当たる。遺構の技は仲間以外に当たる。 */
    @GameTest(template = EMPTY)
    public static void guardAttacksSpareBossesAndNeutrals(GameTestHelper helper) {
        var level = helper.getLevel();
        BladeAndroid guard = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        guard.makeGuard(null, helper.absolutePos(STATION), RuinAndroid.MODE_GUARD, 30);
        BladeAndroid ruin = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        List<LivingEntity> spared = List.of(SinguloEntities.GRAVITY_REMNANT.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED), EntityType.COW.create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED),
                EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED), player);
        for (LivingEntity e : spared) {
            helper.assertFalse(RuinAndroid.canHit(true, guard, e), "護衛の技が当たる: " + e.getType());
            helper.assertFalse(RuinAndroid.canHit(true, null, e), "出した護衛がいない技が当たる: " + e.getType());
        }
        var zombie = EntityType.ZOMBIE.create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        helper.assertTrue(RuinAndroid.canHit(true, guard, zombie), "護衛の技が敵対モブに当たらない");
        helper.assertTrue(RuinAndroid.canHit(false, ruin, EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED)), "遺構の技が村人に当たらない");
        helper.assertFalse(RuinAndroid.canHit(false, ruin, SinguloEntities.WHIP_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED)), "遺構の技が遺構の仲間に当たる");
        helper.succeed();
    }

    /** 出した護衛がいなくなっても、光柱は村人を傷つけず、敵対モブだけを傷つける。 */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void orphanGuardLaserSparesVillagers(GameTestHelper helper) {
        var level = helper.getLevel();
        helper.setBlock(new BlockPos(3, 1, 3), net.minecraft.world.level.block.Blocks.STONE);
        Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 2, 3)));
        BladeAndroid guard = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        guard.makeGuard(null, helper.absolutePos(STATION), RuinAndroid.MODE_GUARD, 30);
        guard.setNoAi(true);
        guard.snapTo(at.add(3, 0, 0));
        level.addFreshEntity(guard);
        var villager = EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        var zombie = EntityType.ZOMBIE.create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        for (var e : List.<net.minecraft.world.entity.Mob>of(villager, zombie)) {
            e.setNoAi(true);
            e.snapTo(at);
            level.addFreshEntity(e);
        }
        AndroidLaser.spawn(level, guard, at);
        AndroidLaser laser = level.getEntitiesOfClass(AndroidLaser.class, new AABB(at, at).inflate(3)).getFirst();
        guard.remove(Entity.RemovalReason.KILLED);
        laser.tickCount = AndroidLaser.WARN;
        laser.tick();
        helper.assertTrue(villager.getHealth() == villager.getMaxHealth(), "出した護衛がいない光柱が村人を傷つけた");
        helper.assertTrue(zombie.getHealth() < zombie.getMaxHealth(), "出した護衛がいない光柱が敵対モブを傷つけない");
        laser.discard();
        villager.discard();
        zombie.discard();
        helper.succeed();
    }

    /** 同じ場所にステーションを置き直しても、前の護衛は身寄りのないアンドロイドになり、新しいステーションでリンクできる。 */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void replacedStationRelinksOldGuard(GameTestHelper helper) {
        station(helper, 1);
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 30, () -> {
            RuinAndroid old = androids(helper).get(0);
            old.snapTo(old.position().add(3, 0, 0));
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

    /**
     * 許可証にだれかが登録されていれば、護衛は許可証に載っていない人を敵とみなす（狙う・技が当たる・味方ではない・ダメージを受ける）。
     * 持ち主・登録者・クリエイティブの人は対象外。許可証がなければ、だれも敵とみなさない。
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void guardsAttackPlayersOffThePermit(GameTestHelper helper) {
        AndroidStationBlockEntity s = station(helper, 1);
        // makeMockServerPlayerInLevel の人はいつもクリエイティブ扱いなので、サバイバルの人を作る
        var owner = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var friend = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var stranger = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var builder = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        s.setOwner(owner.getUUID());
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 30, () -> {
            RuinAndroid a = androids(helper).get(0);
            a.setNoAi(true);
            helper.assertFalse(a.intruder(stranger), "許可証がないのに、登録していない人を敵とみなした");
            helper.assertTrue(a.isAlliedTo(stranger), "許可証がないのに、登録していない人が味方でない");
            ItemStack permit = new ItemStack(item("shield_permit"));
            io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, owner);
            io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, friend);
            s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_PERMIT, permit);
            s.press(AndroidStationBlockEntity.BUTTON_MODE_FOLLOW);       // 設定を押すと、許可証もアンドロイドへ渡る
            s.press(AndroidStationBlockEntity.BUTTON_MODE_GUARD);
            helper.assertTrue(a.intruder(stranger), "許可証に載っていない人を敵とみなさない");
            helper.assertFalse(a.intruder(owner) || a.intruder(friend), "持ち主か登録した人を敵とみなした");
            helper.assertFalse(a.intruder(builder), "クリエイティブの人を敵とみなした");
            helper.assertTrue(RuinAndroid.canHit(true, a, stranger), "許可証に載っていない人に護衛の技が当たらない");
            helper.assertFalse(RuinAndroid.canHit(true, a, friend), "登録した人に護衛の技が当たる");
            helper.assertFalse(a.isAlliedTo(stranger), "許可証に載っていない人が味方のまま");
            helper.assertTrue(a.isAlliedTo(friend), "登録した人が味方でない");
            stranger.snapTo(a.position().add(2, 0, 0));
            helper.assertTrue(a.guardTargetsForTest(stranger), "ステーションの近くにいる、許可証に載っていない人を狙わない");
            float before = a.getHealth();
            a.invulnerableTime = 0;
            a.hurtOrSimulate(helper.getLevel().damageSources().playerAttack(friend), 2);
            helper.assertTrue(a.getHealth() == before, "登録した人の攻撃でダメージを受けた");
            a.invulnerableTime = 0;
            a.hurtOrSimulate(helper.getLevel().damageSources().playerAttack(stranger), 2);
            helper.assertTrue(a.getHealth() < before, "許可証に載っていない人の攻撃でダメージを受けない");
            helper.succeed();
        });
    }

    /**
     * 許可証: 持ち主と登録した人だけが操作でき、追従する人を登録した人から選べる。
     * 追従中「ついていくだけ」なら敵を狙わず、「護衛する」なら狙う。
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void permitAndFollowSettings(GameTestHelper helper) {
        AndroidStationBlockEntity s = station(helper, 1);
        var owner = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var friend = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var stranger = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        s.setOwner(owner.getUUID());
        ItemStack permit = new ItemStack(item("shield_permit"));
        io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, owner);
        io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, friend);
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_PERMIT, permit);
        helper.assertTrue(s.mayOperate(owner) && s.mayOperate(friend), "持ち主か登録した人がステーションを使えない");
        helper.assertFalse(s.mayOperate(stranger), "登録していない人がステーションを使える");
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 30, () -> {
            RuinAndroid a = androids(helper).get(0);
            s.press(AndroidStationBlockEntity.BUTTON_MODE_FOLLOW);
            s.press(AndroidStationBlockEntity.BUTTON_FOLLOW_ONLY);
            helper.assertTrue(a.ownerPlayer() == owner, "はじめは持ち主に追従しない");
            s.press(AndroidStationBlockEntity.BUTTON_LEADER);
            helper.assertTrue(a.ownerPlayer() == friend, "選んだ登録者に追従しない");
            s.press(AndroidStationBlockEntity.BUTTON_LEADER);
            helper.assertTrue(a.ownerPlayer() == owner, "切り替えが持ち主に戻らない");
            helper.assertTrue(a.mayOperate(friend) && !a.mayOperate(stranger), "アンドロイドの画面を開ける人が許可証と合わない");
            // 索敵の AI のタイミングによらないよう、狙いを直接付けて、毎 tick の見直しで外されるかを見る
            a.setNoAi(true);
            owner.snapTo(a.position());
            var zombie = EntityType.ZOMBIE.create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
            zombie.setNoAi(true);
            zombie.snapTo(a.position().add(3, 0, 0));
            helper.getLevel().addFreshEntity(zombie);
            a.setTarget(zombie);
            helper.runAfterDelay(3, () -> {
                helper.assertTrue(a.getTarget() == null, "ついていくだけなのに敵を狙う");
                s.press(AndroidStationBlockEntity.BUTTON_ESCORT);
                a.setTarget(zombie);
                helper.runAfterDelay(3, () -> {
                    helper.assertTrue(a.getTarget() == zombie, "護衛するのに敵を狙わない");
                    zombie.discard();
                    a.discard();
                    helper.succeed();
                });
            });
        });
    }

    /** 許可証から外された人は、開いていたアンドロイドの画面でも、名前の変更・解体・持ち物の出し入れができない。持ち主はできる。 */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void removedMemberLosesAndroidScreen(GameTestHelper helper) {
        AndroidStationBlockEntity s = station(helper, 1);
        var owner = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var friend = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        s.setOwner(owner.getUUID());
        ItemStack permit = new ItemStack(item("shield_permit"));
        io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, owner);
        io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, friend);
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_PERMIT, permit);
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 30, () -> {
            RuinAndroid a = androids(helper).get(0);
            owner.snapTo(a.position());
            friend.snapTo(a.position());
            var friendMenu = new io.github.genichimaruo.singulo.android.AndroidMenu(1, friend.getInventory(), a);
            var ownerMenu = new io.github.genichimaruo.singulo.android.AndroidMenu(2, owner.getInventory(), a);
            helper.assertTrue(friendMenu.stillValid(friend), "登録した人が画面を使えない");
            // 許可証を持ち主だけのものに替えて、アンドロイドへ伝える
            ItemStack ownerOnly = new ItemStack(item("shield_permit"));
            io.github.genichimaruo.singulo.item.ShieldPermitItem.add(ownerOnly, owner);
            s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_PERMIT, ownerOnly);
            s.press(AndroidStationBlockEntity.BUTTON_MODE_GUARD);
            helper.assertFalse(friendMenu.stillValid(friend), "外された人の画面が開いたまま使える");
            friendMenu.rename(friend, "Intruder");
            helper.assertFalse(a.hasCustomName(), "外された人が名前を変えられる");
            helper.assertFalse(friendMenu.clickMenuButton(friend, io.github.genichimaruo.singulo.android.AndroidMenu.BUTTON_DISMANTLE),
                    "外された人が解体できる");
            helper.assertTrue(ownerMenu.stillValid(owner), "持ち主の画面が使えなくなった");
            ownerMenu.rename(owner, "Mine");
            helper.assertTrue(a.hasCustomName(), "持ち主が名前を変えられない");
            a.discard();
            helper.succeed();
        });
    }

    /** アンドロイドの画面で「追従のみ／追従・護衛」を切り替えると、ステーションの設定も変わり、上書きで戻らない。 */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void androidScreenSwitchesEscort(GameTestHelper helper) {
        AndroidStationBlockEntity s = station(helper, 1);
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 30, () -> {
            RuinAndroid a = androids(helper).get(0);
            s.press(AndroidStationBlockEntity.BUTTON_MODE_FOLLOW);
            a.chooseEscort(false);
            helper.assertFalse(s.escort(), "アンドロイドの画面の切り替えがステーションに伝わらない");
            helper.runAfterDelay(45, () -> {
                helper.assertFalse(a.escort(), "ステーションの設定で切り替えが戻った");
                a.chooseEscort(true);
                helper.assertTrue(s.escort() && a.escort(), "護衛に戻せない");
                a.discard();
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

    /** 巡回路の欄に作業位置カード（床のブロック）を置く。 */
    private static void routeCard(GameTestHelper helper, AndroidStationBlockEntity s, int index, BlockPos floor) {
        ItemStack card = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(card, helper.getLevel(), helper.absolutePos(floor),
                helper.getLevel().getBlockState(helper.absolutePos(floor)).getBlock());
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_ROUTE + index, card);
    }

    /** 巡回: 巡回路の2つの地点を、順に回る（どちらの上にも立つ）。 */
    @GameTest(template = EMPTY, batch = "android_patrol", timeoutTicks = 1200)
    public static void patrolWalksRoute(GameTestHelper helper) {
        AndroidStationBlockEntity s = station(helper, 1);
        BlockPos[] points = {new BlockPos(1, 0, 6), new BlockPos(6, 0, 6)};
        for (int i = 0; i < points.length; i++) {
            routeCard(helper, s, i, points[i]);
        }
        s.press(AndroidStationBlockEntity.BUTTON_MODE_PATROL);
        for (int i = 0; i < 3; i++) {
            s.press(AndroidStationBlockEntity.BUTTON_DWELL);     // 立ち止まる時間: 5秒 → 10 → 20 → 0秒
        }
        boolean[] visited = new boolean[points.length];
        helper.onEachTick(() -> {
            for (RuinAndroid a : androids(helper)) {
                for (int i = 0; i < points.length; i++) {
                    Vec3 stand = Vec3.atBottomCenterOf(helper.absolutePos(points[i].above()));
                    visited[i] |= a.printed() && a.position().subtract(stand).horizontalDistance() < 1.7;
                }
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(androids(helper).stream().allMatch(a -> a.mode() == RuinAndroid.MODE_PATROL), "動き方が巡回にならない");
            helper.assertTrue(visited[0] && visited[1], "巡回路の地点を回らない: " + visited[0] + ", " + visited[1]);
            androids(helper).forEach(RuinAndroid::discard);
        });
    }

    /**
     * 経路の決まり: 巡回の地点（東の帯の中）へ向かうとき、帯（対象範囲）に入るので経由地点（帯の南の端）を通り、
     * そのあいだ進入禁止ゾーン（ステーションと帯のあいだの列。南の端だけ空いている）に入らない。
     */
    @GameTest(template = EMPTY, batch = "android_patrol", timeoutTicks = 1200)
    public static void patrolFollowsRouteRules(GameTestHelper helper) {
        AndroidStationBlockEntity s = station(helper, 1);
        var level = helper.getLevel();
        // 経由地点のカードは床の高さに置く（Forge の GameTest は型を NeoForge より1段低く置くので、床の上の空気だと立つ高さが2段ずれる）
        BlockPos point = new BlockPos(6, 0, 1), via = new BlockPos(6, -1, 7);
        routeCard(helper, s, 0, point);
        // 1行目: 経由地点・対象範囲（x 5〜7 の帯）・進入禁止ゾーン（x 4 の列、z 0〜6）
        ItemStack viaCard = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(viaCard, level, helper.absolutePos(via),
                level.getBlockState(helper.absolutePos(via)).getBlock());
        ItemStack scope = new ItemStack(item("area_card"));
        io.github.genichimaruo.singulo.android.work.AreaCardItem.record(scope, level, helper.absolutePos(new BlockPos(5, 0, 0)),
                helper.absolutePos(new BlockPos(7, 0, 7)));
        ItemStack zone = new ItemStack(item("area_card"));
        io.github.genichimaruo.singulo.android.work.AreaCardItem.record(zone, level, helper.absolutePos(new BlockPos(4, 0, 0)),
                helper.absolutePos(new BlockPos(4, 0, 6)));
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_RULES, viaCard);
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_RULES + 1, scope);
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_RULES + 2, zone);
        s.press(AndroidStationBlockEntity.BUTTON_MODE_PATROL);
        boolean[] passedVia = {false}, reached = {false}, trespassed = {false};
        helper.onEachTick(() -> {
            for (RuinAndroid a : androids(helper)) {
                if (!a.printed()) {
                    continue;
                }
                Vec3 rel = a.position().subtract(Vec3.atLowerCornerOf(helper.absolutePos(BlockPos.ZERO)));
                passedVia[0] |= rel.subtract(6.5, 1, 7.5).horizontalDistance() < 1.6;
                reached[0] |= passedVia[0] && rel.subtract(6.5, 1, 1.5).horizontalDistance() < 1.6;
                trespassed[0] |= !passedVia[0] && rel.x >= 4 && rel.x < 5 && rel.z >= 0 && rel.z < 7;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertFalse(trespassed[0], "経由地点へ向かうあいだに、進入禁止ゾーンに入った");
            helper.assertTrue(passedVia[0], "対象範囲に入るのに、経由地点を通らない");
            helper.assertTrue(reached[0], "経由地点を通ったあと、巡回の地点へ行かない: " + androids(helper).stream()
                    .map(a -> a.position().subtract(Vec3.atLowerCornerOf(helper.absolutePos(BlockPos.ZERO))).toString()).toList());
            androids(helper).forEach(RuinAndroid::discard);
        });
    }

    /** タンクの画面: 水入りバケツでクリックするとタンクに入り（空のバケツが残る）、空のバケツで汲み、捨てるボタンで空になる。 */
    @GameTest(template = EMPTY)
    public static void tankTakesBuckets(GameTestHelper helper) {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        a.makeGuard(null, helper.absolutePos(STATION), RuinAndroid.MODE_GUARD, 30);
        a.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2))));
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

    /** 拠点の暮らし: 昼、手の空いた護衛は、ステーションのそばの階段に座る（座れる物がなければ地面に。ほかに掃く仕草などもする）。
     * 迎撃モードは暮らしをしないので、巡回路のない巡回モード（ステーションのそばで待つ）で確かめる。 */
    @GameTest(template = EMPTY, batch = "android_life", timeoutTicks = 2400)
    public static void idleGuardSitsOnStairs(GameTestHelper helper) {
        helper.getLevel().getServer().clockManager().setTotalTicks(helper.getLevel().dimensionType().defaultClock().orElseThrow(), 1000);
        floor(helper);
        station(helper, 1).press(AndroidStationBlockEntity.BUTTON_MODE_PATROL);
        BlockPos stair = new BlockPos(5, 1, 2);
        helper.setBlock(stair, net.minecraft.world.level.block.Blocks.OAK_STAIRS);
        // 作業台（名前に "bench" が入る）は椅子ではない。階段より近くに置く
        BlockPos bench = new BlockPos(3, 1, 3);
        helper.setBlock(bench, io.github.genichimaruo.singulo.registry.SinguloBlocks.ANDROID_WORKBENCH.get());
        boolean[] sat = {false}, onBench = {false};
        helper.onEachTick(() -> {
            for (RuinAndroid a : androids(helper)) {
                if (a.printed() && a.tickCount % 60 == 0 && a.state() == RuinAndroid.STATE_IDLE) {
                    a.lifeNow("SIT");                      // 過ごし方は多いので、座るところだけを確かめる
                }
                sat[0] |= a.state() == RuinAndroid.STATE_SIT
                        && a.position().subtract(Vec3.atBottomCenterOf(helper.absolutePos(stair))).horizontalDistance() < 0.45;
                onBench[0] |= a.state() == RuinAndroid.STATE_SIT
                        && a.position().subtract(Vec3.atBottomCenterOf(helper.absolutePos(bench))).horizontalDistance() < 0.6;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(!onBench[0], "作業台に座った（作業台の中に埋まる）");
            helper.assertTrue(sat[0], "手の空いた護衛が、そばの階段に座らない");
            androids(helper).forEach(RuinAndroid::discard);
        });
    }

    /** 拠点の暮らし: しばらく落ちたままの物を拾って、そばのチェストへしまう。 */
    @GameTest(template = EMPTY, batch = "android_life_tidy", timeoutTicks = 1200)
    public static void idleGuardTidiesIntoChest(GameTestHelper helper) {
        helper.getLevel().getServer().clockManager().setTotalTicks(helper.getLevel().dimensionType().defaultClock().orElseThrow(), 1000);
        floor(helper);
        station(helper, 1).press(AndroidStationBlockEntity.BUTTON_MODE_PATROL);
        BlockPos chest = new BlockPos(6, 1, 6);
        helper.setBlock(chest, net.minecraft.world.level.block.Blocks.CHEST);
        net.minecraft.world.entity.item.ItemEntity drop = helper.spawnItem(Items.APPLE, 2.5F, 1, 6.5F);
        drop.setPickUpDelay(0);
        helper.onEachTick(() -> {
            // 落ちた物が「しばらく落ちたまま」（10秒）になってから急かす（先に別の暮らしを始めて、時間切れにならないように）
            if (drop.isAlive() && drop.getAge() < 20 * 11) {
                return;
            }
            for (RuinAndroid a : androids(helper)) {
                if (a.printed() && a.tickCount % 40 == 0 && a.state() == RuinAndroid.STATE_IDLE) {
                    a.lifeNow();
                }
            }
        });
        helper.succeedWhen(() -> {
            var be = (net.minecraft.world.level.block.entity.ChestBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, chest);
            String why = " (落ちた物: " + (drop.isAlive() ? "残っている age=" + drop.getAge() + " at=" + drop.position() : "消えた")
                    + androids(helper).stream().map(a -> " / " + a.state() + " hand=" + a.getMainHandItem() + " pos=" + a.blockPosition()
                    + " exact=" + a.position() + " home=" + a.home() + " life=" + a.lifeState() + " guard=" + a.isGuard() + " active=" + a.active()
                    + " target=" + a.getTarget()).reduce("", String::concat) + ")";
            helper.assertTrue(!be.isEmpty() && be.getItem(0).is(Items.APPLE), "落ちていた物を、そばのチェストへしまわない" + why);
            androids(helper).forEach(RuinAndroid::discard);
        });
    }

    /** 迎撃モード: 手の空いた護衛は暮らし（座るなど）をせず、1体はステーションの上、もう1体はすぐ横で待つ。 */
    @GameTest(template = EMPTY, batch = "android_guard_dock", timeoutTicks = 1200)
    public static void interceptGuardsWaitOnStation(GameTestHelper helper) {
        helper.getLevel().getServer().clockManager().setTotalTicks(helper.getLevel().dimensionType().defaultClock().orElseThrow(), 1000);
        floor(helper);
        // ステーションが2体印刷する（ステーションが受け持たない護衛は、はぐれになって持ち場を持たない）
        AndroidStationBlockEntity station = station(helper, 2);
        station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_PRODUCTION, new ItemStack(item("android_production_upgrade")));
        helper.setBlock(new BlockPos(5, 1, 2), net.minecraft.world.level.block.Blocks.OAK_STAIRS);
        java.util.function.Supplier<List<RuinAndroid>> guardsNow = () -> androids(helper).stream().filter(RuinAndroid::isAlive).toList();
        Vec3 dock = Vec3.atBottomCenterOf(helper.absolutePos(STATION).above());
        boolean[] lived = {false}, placed = {false};
        String[] where = {""};
        helper.onEachTick(() -> {
            for (RuinAndroid a : guardsNow.get()) {
                if (a.tickCount % 40 == 0) {
                    a.lifeNow();
                }
                lived[0] |= RuinAndroid.lifeState(a.state());
            }
            long on = guardsNow.get().stream().filter(a -> a.position().subtract(dock).horizontalDistance() < 0.6
                    && Math.abs(a.getY() - dock.y) < 0.5).count();
            long beside = guardsNow.get().stream().filter(a -> a.position().subtract(dock).horizontalDistance() < 1.6
                    && Math.abs(a.getY() - (dock.y - 1)) < 0.5).count();
            where[0] = "上=" + on + " 横=" + beside + guardsNow.get().stream().map(a -> " / " + a.position() + " s=" + a.state())
                    .reduce("", String::concat);
            placed[0] |= guardsNow.get().size() == 2 && on == 1 && beside == 1;
        });
        helper.succeedWhen(() -> {
            helper.assertFalse(lived[0], "迎撃モードなのに、暮らし（座る・手入れなど）を始めた");
            helper.assertTrue(placed[0], "1体が上、1体がすぐ横で待たない: " + where[0]);
            guardsNow.get().forEach(RuinAndroid::discard);
        });
    }

    /** 範囲カード: 2つの角を記録すると、その範囲になる。 */
    @GameTest(template = EMPTY)
    public static void areaCardRecordsTwoCorners(GameTestHelper helper) {
        ItemStack card = new ItemStack(item("area_card"));
        helper.assertTrue(io.github.genichimaruo.singulo.android.work.AreaCardItem.box(card) == null, "未記録なのに範囲がある");
        io.github.genichimaruo.singulo.android.work.AreaCardItem.recordFirst(card, helper.getLevel(), new BlockPos(3, 1, 9));
        helper.assertTrue(io.github.genichimaruo.singulo.android.work.AreaCardItem.box(card) == null, "1つ目の角だけで範囲になった");
        io.github.genichimaruo.singulo.android.work.AreaCardItem.recordSecond(card, new BlockPos(1, 4, 5));
        var box = io.github.genichimaruo.singulo.android.work.AreaCardItem.box(card);
        helper.assertTrue(box != null && box.getXSpan() == 3 && box.getYSpan() == 4 && box.getZSpan() == 5, "範囲の大きさが違う: " + box);
        helper.assertTrue(card.getMaxStackSize() == 1, "記録したカードが重なる");
        helper.succeed();
    }

    /** 巡回中に敵の群れ（5体）を見つけたら、ステーションがレッドストーン信号を出し、記録に残す。倒した相手も記録に残る。 */
    @GameTest(template = EMPTY, batch = "android_patrol", timeoutTicks = 1200)
    public static void patrolRaisesAlarm(GameTestHelper helper) {
        floor(helper); // Keep the real combat path walkable on either loader.
        AndroidStationBlockEntity s = station(helper, 1);
        routeCard(helper, s, 0, new BlockPos(2, 0, 5));
        s.press(AndroidStationBlockEntity.BUTTON_MODE_PATROL);
        boolean[] alarmed = {false};
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 40, () -> {
            for (int i = 0; i < 5; i++) {
                // Sunlight must not kill the victim before the guard can earn a kill log.
                var zombie = EntityType.HUSK.create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
                zombie.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1 + i, 1, 6))));
                zombie.setNoAi(true);
                zombie.setPersistenceRequired();
                helper.getLevel().addFreshEntity(zombie);
            }
        });
        boolean[] powered = {false};
        helper.onEachTick(() -> {
            alarmed[0] |= s.alarming();
            BlockPos at = helper.absolutePos(STATION);
            powered[0] |= helper.getLevel().getBlockState(at).getSignal(helper.getLevel(), at, net.minecraft.core.Direction.EAST) == 15;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(alarmed[0], "敵の群れを見つけても、警報を出さない");
            helper.assertTrue(powered[0], "警報なのに、ステーションがレッドストーン信号を出さない");
            RuinAndroid a = androids(helper).get(0);
            var log = a.patrolLog();
            helper.assertTrue(log.stream().anyMatch(e -> e.kind() == io.github.genichimaruo.singulo.android.AndroidPatrol.KIND_ALARM),
                    "警報が記録に残らない");
            helper.assertTrue(log.stream().anyMatch(e -> e.kind() == io.github.genichimaruo.singulo.android.AndroidPatrol.KIND_KILL),
                    "倒した相手が記録に残らない: state=" + a.state() + " pos=" + a.position()
                            + " target=" + a.getTarget() + " day=" + helper.getLevel().getDefaultClockTime());
            a.discard();
        });
    }

    /** バッテリーアップグレード1個につき充電の満タンが50%増え、外すと満タンに合わせて減る。 */
    @GameTest(template = EMPTY)
    public static void batteryUpgradeRaisesCharge(GameTestHelper helper) {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        a.makeGuard(null, helper.absolutePos(STATION), RuinAndroid.MODE_GUARD, 30);
        helper.assertTrue(a.maxCharge() == RuinAndroid.CHARGE_MAX, "アップグレードなしの満タンが違う");
        a.inventory().setItem(RuinAndroid.SLOT_BATTERY, new ItemStack(item("android_battery_upgrade"), 2));
        helper.assertTrue(a.batteries() == 2 && a.maxCharge() == RuinAndroid.CHARGE_MAX * 2, "2個で満タンが2倍にならない");
        CompoundTag tag = io.github.genichimaruo.singulo.test.harness.TestNbt.save(a, new CompoundTag());
        tag.putInt("charge", RuinAndroid.CHARGE_MAX * 2);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(a, tag);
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
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        a.makeGuard(null, helper.absolutePos(STATION), RuinAndroid.MODE_GUARD, 30);
        a.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2))));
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
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        a.makeGuard(null, helper.absolutePos(STATION), RuinAndroid.MODE_GUARD, 30);
        a.inventory().setItem(RuinAndroid.SLOT_PLATE, new ItemStack(item("android_armor_plate")));
        a.inventory().setItem(RuinAndroid.SLOT_BACKPACK, new ItemStack(item("android_backpack_upgrade")));
        a.inventory().setItem(RuinAndroid.PACK_START + 7, new ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 12));
        CompoundTag tag = io.github.genichimaruo.singulo.test.harness.TestNbt.save(a, new CompoundTag());
        BladeAndroid b = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(b, tag);
        helper.assertTrue(RuinAndroid.isArmorPlate(b.inventory().getItem(RuinAndroid.SLOT_PLATE)), "装甲板の場所がずれた");
        helper.assertTrue(b.inventory().getItem(RuinAndroid.SLOT_REPAIR).isEmpty(), "修理キットの場所に物が入った");
        helper.assertTrue(b.inventory().getItem(RuinAndroid.PACK_START + 7).getCount() == 12 && b.hasBackpack(), "バックパックの中身の場所がずれた");
        // 0.6.0 までの保存（位置なしの並び）
        CompoundTag legacy = io.github.genichimaruo.singulo.test.harness.TestNbt.save(a, new CompoundTag());
        legacy.remove("items");
        ListTag list = new ListTag();
        list.add(io.github.genichimaruo.singulo.compat.NbtCompat.save(new ItemStack(item("android_armor_plate")), helper.getLevel().registryAccess()));
        legacy.put("inventory", list);
        BladeAndroid c = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(c, legacy);
        helper.assertTrue(RuinAndroid.isArmorPlate(c.inventory().getItem(RuinAndroid.SLOT_PLATE)), "古い保存の装甲板が装甲板の場所に戻らない");
        a.discard();
        b.discard();
        c.discard();
        helper.succeed();
    }

    /** 作業の場所: 指令台・資材口（隣にチェスト）・納品口・レシピ棚・作業台。 */
    private static final BlockPos CONSOLE = new BlockPos(0, 1, 0), SUPPLY = new BlockPos(1, 1, 0), CHEST = new BlockPos(1, 1, 1),
            DELIVERY = new BlockPos(3, 1, 0), RACK = new BlockPos(4, 1, 0), TABLE = new BlockPos(4, 1, 3);

    private static ItemStack recipeCard(GameTestHelper helper, java.util.List<ItemStack> grid, ItemStack output) {
        ItemStack card = new ItemStack(item("recipe_card"));
        new io.github.genichimaruo.singulo.android.work.RecipeData(grid, output).write(card, helper.getLevel().registryAccess());
        return card;
    }

    /**
     * 作業の工場を組む: 指令台に資材口・納品口・レシピ棚を作業位置カードでつなぎ、棚に「原木→板材」「板材→棒」のレシピを並べる。
     * チェストには原木 logs 本。
     */
    private static io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity workshop(GameTestHelper helper, int logs) {
        var level = helper.getLevel();
        helper.setBlock(CONSOLE, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        helper.setBlock(SUPPLY, SinguloBlocks.ANDROID_SUPPLY_PORT.get());
        helper.setBlock(CHEST, net.minecraft.world.level.block.Blocks.CHEST);
        helper.setBlock(DELIVERY, SinguloBlocks.ANDROID_DELIVERY_PORT.get());
        helper.setBlock(RACK, SinguloBlocks.ANDROID_RECIPE_RACK.get());
        helper.setBlock(TABLE, net.minecraft.world.level.block.Blocks.CRAFTING_TABLE);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        chest.setItem(0, new ItemStack(net.minecraft.world.item.Items.OAK_LOG, logs));
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        ItemStack link = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(link, level, helper.absolutePos(CONSOLE),
                SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        for (BlockPos p : List.of(SUPPLY, DELIVERY, RACK)) {
            io.github.genichimaruo.singulo.android.work.WorkLinkedBlockEntity b = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, p);
            b.useItem(player, link, net.minecraft.world.InteractionHand.MAIN_HAND);
        }
        ItemStack table = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(table, level, helper.absolutePos(TABLE),
                net.minecraft.world.level.block.Blocks.CRAFTING_TABLE);
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        java.util.List<ItemStack> planks = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        planks.set(0, new ItemStack(net.minecraft.world.item.Items.OAK_LOG));
        java.util.List<ItemStack> sticks = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        sticks.set(0, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS));
        sticks.set(3, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS));
        rack.items().setStackInSlot(0, table);
        rack.items().setStackInSlot(1, recipeCard(helper, planks, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 4)));
        rack.items().setStackInSlot(2, recipeCard(helper, sticks, new ItemStack(net.minecraft.world.item.Items.STICK, 4)));
        return io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CONSOLE);
    }

    /** 2つ目の資材口（隣にチェスト）。指令台から遠い隅に置き、指令台につなぐ。 */
    private static final BlockPos SUPPLY2 = new BlockPos(6, 1, 5), CHEST2 = new BlockPos(6, 1, 6);

    private static io.github.genichimaruo.singulo.android.work.SupplyPortBlockEntity secondPort(GameTestHelper helper) {
        var level = helper.getLevel();
        helper.setBlock(SUPPLY2, SinguloBlocks.ANDROID_SUPPLY_PORT.get());
        helper.setBlock(CHEST2, net.minecraft.world.level.block.Blocks.CHEST);
        ItemStack link = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(link, level, helper.absolutePos(CONSOLE),
                SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        io.github.genichimaruo.singulo.android.work.SupplyPortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, SUPPLY2);
        port.useItem(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), link, net.minecraft.world.InteractionHand.MAIN_HAND);
        return port;
    }

    private static int countIn(GameTestHelper helper, BlockPos chestPos, net.minecraft.world.item.Item item) {
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, chestPos);
        int n = 0;
        for (int i = 0; i < chest.getContainerSize(); i++) {
            n += chest.getItem(i).is(item) ? chest.getItem(i).getCount() : 0;
        }
        return n;
    }

    /** 資材口の優先の取り出し: 登録した資材口から先に取る（近くの資材口にも同じ物があっても）。登録は保存しても残る。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void supplyPortTakePriority(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var port = secondPort(helper);
        var planks = net.minecraft.world.item.Items.OAK_PLANKS;
        port.entries().setItem(0, new ItemStack(planks));
        port.cycleMode(0);                                                  // 両方 → 取り出し
        helper.assertTrue(port.priority(new ItemStack(planks), true) == 9 && port.priority(new ItemStack(planks), false) == 0,
                "取り出しだけの登録の優先度が合わない");
        var tag = port.saveWithoutMetadata(helper.getLevel().registryAccess());
        port.entries().setItem(0, ItemStack.EMPTY);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(port, tag, helper.getLevel().registryAccess());
        helper.assertTrue(port.priority(new ItemStack(planks), true) == 9, "優先の登録が保存されない");
        net.minecraft.world.level.block.entity.ChestBlockEntity near = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        near.setItem(1, new ItemStack(planks, 4));
        net.minecraft.world.level.block.entity.ChestBlockEntity far = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST2);
        far.setItem(0, new ItemStack(planks, 4));
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.STICK), 4,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.STICK) == 4, "棒が4本届かない");
            helper.assertTrue(countIn(helper, CHEST2, planks) == 2 && countIn(helper, CHEST, planks) == 4,
                    "優先の資材口から板材を取らない（近く " + countIn(helper, CHEST, planks) + "、優先 " + countIn(helper, CHEST2, planks) + "）");
            a.discard();
        });
    }

    /**
     * 取り出しの優先は、寿命の短い順より先: 近くの資材口に使いかけの時間結晶触媒、優先を登録した資材口に新品があれば、
     * 優先した資材口の新品を使う（使いかけは残る）。
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void supplyPortPriorityBeatsShortLife(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var port = secondPort(helper);
        var level = helper.getLevel();
        var catalyst = item("time_crystal_catalyst");
        port.entries().setItem(0, new ItemStack(catalyst));
        BlockPos at = new BlockPos(0, 1, 3);
        helper.setBlock(at, SinguloBlocks.MACHINES.get(io.github.genichimaruo.singulo.machine.MachineType.PRECISION_ASSEMBLER).get());
        io.github.genichimaruo.singulo.machine.MachineBlockEntity m = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, at);
        helper.onEachTick(() -> m.energy().setEnergy(m.energy().getMaxEnergyStored()));
        int max = io.github.genichimaruo.singulo.item.UsesHelper.get(new ItemStack(catalyst)).max();
        ItemStack worn = new ItemStack(catalyst);
        worn.set(io.github.genichimaruo.singulo.registry.SinguloComponents.USES.get(),
                new io.github.genichimaruo.singulo.item.UsesData(max - 40_000, max, 0));
        net.minecraft.world.level.block.entity.ChestBlockEntity near = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        near.setItem(1, worn);
        near.setItem(2, new ItemStack(item("optical_lattice_substrate")));
        near.setItem(3, new ItemStack(item("steel_plate"), 2));
        net.minecraft.world.level.block.entity.ChestBlockEntity far = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST2);
        far.setItem(0, new ItemStack(catalyst));
        ItemStack loc = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(loc, level, helper.absolutePos(at),
                level.getBlockState(helper.absolutePos(at)).getBlock());
        java.util.List<ItemStack> in = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        in.set(0, new ItemStack(item("optical_lattice_substrate")));
        in.set(1, new ItemStack(item("steel_plate"), 2));
        in.set(2, new ItemStack(catalyst));
        ItemStack card = new ItemStack(item("recipe_card"));
        io.github.genichimaruo.singulo.android.work.RecipeData.processing(in, new ItemStack(item("time_crystal_module")), List.of(),
                ItemStack.EMPTY).write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS, loc);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS + 1, card);
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(item("time_crystal_module")), 1,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, item("time_crystal_module")) == 1, "モジュールが届かない");
            helper.assertTrue(countIn(helper, CHEST2, catalyst) == 0, "優先した資材口の新品を使わない");
            boolean wornLeft = false;
            for (int i = 0; i < near.getContainerSize(); i++) {
                wornLeft |= near.getItem(i).is(catalyst) && io.github.genichimaruo.singulo.item.UsesHelper.remaining(near.getItem(i)) == 40_000;
            }
            helper.assertTrue(wornLeft, "優先していない資材口の使いかけを使った");
            a.discard();
        });
    }

    /** 資材口の優先の返却: 余った物は、登録した資材口へ戻す（近くの資材口ではなく）。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void supplyPortReturnPriority(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var port = secondPort(helper);
        var stick = net.minecraft.world.item.Items.STICK;
        port.entries().setItem(0, new ItemStack(stick));
        port.cycleMode(0);
        port.cycleMode(0);                                                  // 両方 → 取り出し → 返却
        net.minecraft.world.level.block.entity.ChestBlockEntity near = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        near.setItem(1, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 2));
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(stick), 2,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, stick) == 2, "棒が2本届かない");
            helper.assertTrue(countIn(helper, CHEST2, stick) == 2 && countIn(helper, CHEST, stick) == 0,
                    "余った棒を優先の資材口へ戻さない（近く " + countIn(helper, CHEST, stick) + "、優先 " + countIn(helper, CHEST2, stick) + "）");
            a.discard();
        });
    }

    /** オークのフェンス50個（原木 → 板材 → 棒 → フェンスの3工程）を作らせても、持ち物からあふれた物を地面に落とさない。 */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void fiftyFencesNeverDrop(GameTestHelper helper) {
        fiftyFences(helper, false, false);
    }

    /** 同じ（JEI から記録したように、棒はどの板材でも作れるレシピ）。 */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void fiftyFencesWithVariantsNeverDrop(GameTestHelper helper) {
        fiftyFences(helper, true, false);
    }

    /** 同じ（どの板材でも作れるレシピ、バックパックあり）。 */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void fiftyFencesWithBackpackNeverDrop(GameTestHelper helper) {
        fiftyFences(helper, true, true);
    }

    /** 射撃型（シエル）は内蔵のバックパックも作業に使う: 持ち物の5枠に収まらない量（板材640個 = 10スタック）を作るとき、バックパックの枠にも入れる。 */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void gunnerUsesBuiltInPackForCrafting(GameTestHelper helper) {
        var console = workshop(helper, 64);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        chest.setItem(1, new ItemStack(net.minecraft.world.item.Items.OAK_LOG, 64));
        chest.setItem(2, new ItemStack(net.minecraft.world.item.Items.OAK_LOG, 32));
        var g = SinguloEntities.GUNNER_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        g.makeGuard(null, helper.absolutePos(new BlockPos(2, 1, 4)), RuinAndroid.MODE_GUARD, 30);
        g.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2))));
        helper.getLevel().addFreshEntity(g);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS), 640,
                List.of(g.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        int[] most = {0};
        helper.onEachTick(() -> {
            int used = 0;
            for (int i = 0; i < RuinAndroid.PACK_SLOTS; i++) {
                if (!g.inventory().getItem(RuinAndroid.PACK_START + i).isEmpty()) {
                    used++;
                }
            }
            most[0] = Math.max(most[0], used);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(most[0] > 0, "内蔵のバックパックを使わない");
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.OAK_PLANKS) >= 640,
                    "板材が640個届かない: " + delivered(helper, net.minecraft.world.item.Items.OAK_PLANKS));
            g.discard();
        });
    }

    /** 同じ種類の別の物も使うレシピ（どの板材でも作れる棒）があっても、全部持てるなら素材は1回でまとめて取る（射撃型の内蔵バックパック）。 */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void variantRecipesFetchInOneTrip(GameTestHelper helper) {
        var console = workshop(helper, 22);
        java.util.List<ItemStack> sticks = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        sticks.set(0, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS));
        sticks.set(3, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS));
        java.util.List<String> alts = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ""));
        alts.set(0, "{\"tag\":\"minecraft:planks\"}");
        alts.set(3, "{\"tag\":\"minecraft:planks\"}");
        ItemStack card = new ItemStack(item("recipe_card"));
        io.github.genichimaruo.singulo.android.work.RecipeData.crafting(sticks, new ItemStack(net.minecraft.world.item.Items.STICK, 4), alts)
                .write(card, helper.getLevel().registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        rack.items().setStackInSlot(2, card);
        java.util.List<ItemStack> fence = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        for (int i : new int[]{0, 2, 3, 5}) {
            fence.set(i, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS));
        }
        fence.set(1, new ItemStack(net.minecraft.world.item.Items.STICK));
        fence.set(4, new ItemStack(net.minecraft.world.item.Items.STICK));
        rack.items().setStackInSlot(3, recipeCard(helper, fence, new ItemStack(net.minecraft.world.item.Items.OAK_FENCE, 3)));
        var g = SinguloEntities.GUNNER_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        g.makeGuard(null, helper.absolutePos(new BlockPos(2, 1, 4)), RuinAndroid.MODE_GUARD, 30);
        g.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2))));
        helper.getLevel().addFreshEntity(g);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.OAK_FENCE), 50,
                List.of(g.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        int[] trips = {0};
        boolean[] wasEmpty = {true};
        helper.onEachTick(() -> {
            boolean empty = g.carryEmpty();
            if (wasEmpty[0] && !empty) {
                trips[0]++;
            }
            wasEmpty[0] = empty;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.OAK_FENCE) >= 50, "フェンスが届かない");
            helper.assertTrue(trips[0] <= 1, "素材を取りに行った回数: " + trips[0]);
            g.discard();
        });
    }

    private static void fiftyFences(GameTestHelper helper, boolean variants, boolean backpack) {
        var console = workshop(helper, 22);
        if (variants) {
            // 棒のレシピを、どの板材でも作れるもの（JEI の「+」で記録したとき）に置き換える
            java.util.List<ItemStack> sticks = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
            sticks.set(0, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS));
            sticks.set(3, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS));
            java.util.List<String> alts = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ""));
            alts.set(0, "{\"tag\":\"minecraft:planks\"}");
            alts.set(3, "{\"tag\":\"minecraft:planks\"}");
            ItemStack card = new ItemStack(item("recipe_card"));
            io.github.genichimaruo.singulo.android.work.RecipeData.crafting(sticks, new ItemStack(net.minecraft.world.item.Items.STICK, 4), alts)
                    .write(card, helper.getLevel().registryAccess());
            io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity r = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
            r.items().setStackInSlot(2, card);
        }
        var level = helper.getLevel();
        java.util.List<ItemStack> fence = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        for (int i : new int[]{0, 2, 3, 5}) {
            fence.set(i, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS));
        }
        fence.set(1, new ItemStack(net.minecraft.world.item.Items.STICK));
        fence.set(4, new ItemStack(net.minecraft.world.item.Items.STICK));
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        rack.items().setStackInSlot(3, recipeCard(helper, fence, new ItemStack(net.minecraft.world.item.Items.OAK_FENCE, 3)));
        BladeAndroid a = worker(helper, false);
        if (backpack) {
            a.inventory().setItem(RuinAndroid.SLOT_BACKPACK, new ItemStack(item("android_backpack_upgrade")));
        }
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.OAK_FENCE), 50,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        java.util.Map<String, Integer> dropped = new java.util.TreeMap<>();
        helper.onEachTick(() -> {
            for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, helper.getBounds())) {
                dropped.merge(e.getItem().getHoverName().getString(), e.getItem().getCount(), Integer::sum);
                e.discard();
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(dropped.isEmpty(), "地面に落とした: " + dropped);
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.OAK_FENCE) >= 50,
                    "フェンスが50個届かない: " + delivered(helper, net.minecraft.world.item.Items.OAK_FENCE));
            a.discard();
        });
    }

    /**
     * アンドロイド作業台の預かり箱: 作った物が持ち物に入りきらなければ足元に落とさず預かり箱へ入れ、あとの工程（棒）は預かり箱の
     * 板材を持ち物へ戻して作り、残った完成品は取りに来て届ける（作り始めに、空いている持ち物を思いがけない物でふさぐ）。
     */
    @GameTest(template = EMPTY, timeoutTicks = 3600)
    public static void workbenchBufferCatchesOverflow(GameTestHelper helper) {
        var console = workshop(helper, 2);
        var level = helper.getLevel();
        helper.setBlock(TABLE, SinguloBlocks.ANDROID_WORKBENCH.get());
        ItemStack bench = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(bench, level, helper.absolutePos(TABLE),
                SinguloBlocks.ANDROID_WORKBENCH.get());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        rack.items().setStackInSlot(0, bench);
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.STICK), 8,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity wb = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, TABLE);
        boolean[] stuffed = {false}, used = {false};
        java.util.Map<String, Integer> dropped = new java.util.TreeMap<>();
        helper.onEachTick(() -> {
            if (!stuffed[0] && a.state() == RuinAndroid.STATE_CRAFTING) {
                stuffed[0] = true;
                for (int slot : a.carrySlots()) {
                    if (a.inventory().getItem(slot).isEmpty()) {
                        a.inventory().setItem(slot, new ItemStack(net.minecraft.world.item.Items.DIRT, 64));
                    }
                }
            }
            used[0] |= !wb.bufferEmpty();
            for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, helper.getBounds())) {
                dropped.merge(e.getItem().getHoverName().getString(), e.getItem().getCount(), Integer::sum);
                e.discard();
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(stuffed[0] && used[0], "預かり箱を使っていない");
            helper.assertTrue(dropped.isEmpty(), "地面に落とした: " + dropped);
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.STICK) == 8,
                    "棒が8本届かない: " + delivered(helper, net.minecraft.world.item.Items.STICK));
            helper.assertTrue(wb.bufferEmpty(), "預かり箱に物が残った");
            helper.assertTrue(console.orders().isEmpty(), "注文が終わらない");
            a.discard();
        });
    }

    /**
     * 上位のアンドロイド作業台: 段階が上がるほど速く作り（0.5秒 → 0.25秒 → 0.1秒）、預かり箱が大きい（27 → 54 → 81枠）。
     * 作業の音は、上の段階ほど少しずつ速い間隔で鳴らし（0.5秒 → 0.4秒 → 0.3秒）、1回の音でまとめて作る。充電の減りは 10 → 6 → 3。
     * 作業指令台も作業場所として受け付け、量子アンドロイド作業台で棒を作って届ける。
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void upperWorkbenchTiers(GameTestHelper helper) {
        var level = helper.getLevel();
        net.minecraft.world.level.block.Block[] benches = {SinguloBlocks.ANDROID_WORKBENCH.get(), SinguloBlocks.ADVANCED_ANDROID_WORKBENCH.get(),
                SinguloBlocks.QUANTUM_ANDROID_WORKBENCH.get()};
        int[] ticks = {10, 5, 2}, beats = {10, 8, 6}, costs = {10, 6, 3}, slots = {27, 54, 81};
        for (int i = 0; i < benches.length; i++) {
            var b = benches[i];
            helper.assertTrue(io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity.tier(b) == i + 2, "段階が違う: " + b);
            helper.assertTrue(io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity.craftTicks(b) == ticks[i], "作る時間が違う: " + b);
            helper.assertTrue(io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity.beatTicks(b) == beats[i], "音の間隔が違う: " + b);
            helper.assertTrue(io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity.craftCost(b) == costs[i], "充電の減りが違う: " + b);
            helper.assertTrue(io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity.isWorkbench(b), "作業台として扱わない: " + b);
            BlockPos at = new BlockPos(5 + i, 1, 5);
            helper.setBlock(at, b);
            io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity wb = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, at);
            helper.assertTrue(wb.buffer().getSlots() == slots[i], "預かり箱の枠の数が違う: " + wb.buffer().getSlots());
        }
        var console = workshop(helper, 2);
        helper.setBlock(TABLE, SinguloBlocks.QUANTUM_ANDROID_WORKBENCH.get());
        ItemStack bench = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(bench, level, helper.absolutePos(TABLE),
                SinguloBlocks.QUANTUM_ANDROID_WORKBENCH.get());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        rack.items().setStackInSlot(0, bench);
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.STICK), 8,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "量子アンドロイド作業台で注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.STICK) >= 8,
                    "棒が届かない: " + delivered(helper, net.minecraft.world.item.Items.STICK));
            a.discard();
        });
    }

    /**
     * 加工モードの面は、装置の向きから見た面（正面・背面・左・右。左右は正面から見て）でも記録できる。東向きのかまどなら、
     * 正面は東、背面は西、左は南、右は北。上・下・東西南北・自動もそのまま。面の切り替えは 自動 → 上 → 下 → 正面 → … → 東 → 自動。
     */
    @GameTest(template = EMPTY)
    public static void processingFacesFollowMachineFacing(GameTestHelper helper) {
        var state = net.minecraft.world.level.block.Blocks.FURNACE.defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, net.minecraft.core.Direction.EAST);
        net.minecraft.core.Direction[] expect = {net.minecraft.core.Direction.EAST, net.minecraft.core.Direction.WEST,
                net.minecraft.core.Direction.SOUTH, net.minecraft.core.Direction.NORTH};
        java.util.List<ItemStack> grid = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        grid.set(0, new ItemStack(net.minecraft.world.item.Items.RAW_IRON));
        for (int k = 0; k < 4; k++) {
            int faces = io.github.genichimaruo.singulo.android.work.RecipeData.DEFAULT_FACES;
            for (int role = 0; role < 3; role++) {
                faces = io.github.genichimaruo.singulo.android.work.RecipeData.withFaceChoice(faces, role, 3 + k);
            }
            var r = io.github.genichimaruo.singulo.android.work.RecipeData.processing(grid, new ItemStack(net.minecraft.world.item.Items.IRON_INGOT),
                    List.of(), ItemStack.EMPTY, faces);
            helper.assertTrue(r.inputFace(state) == expect[k] && r.outputFace(state) == expect[k] && r.fuelFace(state) == expect[k],
                    "向きから見た面が違う: " + io.github.genichimaruo.singulo.android.work.RecipeData.RELATIVE_KEYS[k] + " → " + r.inputFace(state));
            helper.assertFalse(r.inputAuto() || r.outputAuto(), "向きから見た面が自動になる");
            helper.assertTrue(r.inputFaceKey().equals(io.github.genichimaruo.singulo.android.work.RecipeData.RELATIVE_KEYS[k]), "面の名前が違う: " + r.inputFaceKey());
        }
        // 選び方はひと回りすると元に戻り、上・下・東西南北・自動はこれまでどおり
        int faces = io.github.genichimaruo.singulo.android.work.RecipeData.DEFAULT_FACES;
        for (int c = 0; c < io.github.genichimaruo.singulo.android.work.RecipeData.FACE_CHOICES; c++) {
            int f = io.github.genichimaruo.singulo.android.work.RecipeData.withFaceChoice(faces, 1, c);
            helper.assertTrue(io.github.genichimaruo.singulo.android.work.RecipeData.faceChoice(f, 1) == c, "面の選び方が戻らない: " + c);
        }
        var up = io.github.genichimaruo.singulo.android.work.RecipeData.processing(grid, new ItemStack(net.minecraft.world.item.Items.IRON_INGOT),
                List.of(), ItemStack.EMPTY, io.github.genichimaruo.singulo.android.work.RecipeData.withFaceChoice(faces, 0, 7));
        helper.assertTrue(up.inputFace(state) == net.minecraft.core.Direction.NORTH && up.outputAuto(), "東西南北・自動が変わった");
        helper.succeed();
    }

    /** 預かり箱の物は、右クリックで受け取れ（取りに来られなくなったとき）、壊すと落ちる。保存しても消えない。 */
    @GameTest(template = EMPTY)
    public static void workbenchBufferIsKept(GameTestHelper helper) {
        helper.setBlock(TABLE, SinguloBlocks.ANDROID_WORKBENCH.get());
        io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity wb = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, TABLE);
        wb.buffer().insertItem(0, new ItemStack(net.minecraft.world.item.Items.OAK_FENCE, 10), false);
        CompoundTag tag = wb.saveWithoutMetadata(helper.getLevel().registryAccess());
        var copy = new io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity(helper.absolutePos(TABLE),
                helper.getBlockState(TABLE));
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(copy, tag, helper.getLevel().registryAccess());
        helper.assertTrue(copy.buffer().getStackInSlot(0).getCount() == 10, "保存すると預かり箱の物が消える");
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        wb.openMenu(player);
        helper.assertTrue(wb.bufferEmpty() && player.getInventory().countItem(net.minecraft.world.item.Items.OAK_FENCE) == 10,
                "右クリックで預かり箱の物を受け取れない");
        wb.buffer().insertItem(0, new ItemStack(net.minecraft.world.item.Items.STICK, 5), false);
        helper.getLevel().destroyBlock(helper.absolutePos(TABLE), false);
        helper.runAtTickTime(2, () -> {
            helper.assertTrue(helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new AABB(helper.absolutePos(TABLE)).inflate(2), e -> e.getItem().is(net.minecraft.world.item.Items.STICK)).size() == 1,
                    "壊しても預かり箱の物が落ちない");
            helper.succeed();
        });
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

    /**
     * 作っている途中で充電が切れたら、作業を中断してステーションへ充電しに行き、満タンになったら続きをして注文を終える
     * （充電切れと起動を繰り返して止まったままにならない）。
     */
    @GameTest(template = EMPTY, timeoutTicks = 4800)
    public static void craftingPausesToRecharge(GameTestHelper helper) {
        floor(helper);
        var console = workshop(helper, 4);
        AndroidStationBlockEntity s = station(helper, 1);
        // 注文する人をステーションの持ち主にする（印刷された護衛は、持ち主の注文を受ける）
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        s.setOwner(player.getUUID());
        int[] lowPower = {0};
        int[] last = {-1};
        boolean[] ordered = {false}, charged = {false};
        StringBuilder trail = new StringBuilder();
        helper.onEachTick(() -> {
            List<RuinAndroid> list = androids(helper);
            if (list.isEmpty() || !list.get(0).printed()) {
                return;
            }
            RuinAndroid a = list.get(0);
            if (!ordered[0] && a.state() == RuinAndroid.STATE_IDLE) {
                ordered[0] = true;
                CompoundTag saved = io.github.genichimaruo.singulo.test.harness.TestNbt.save(a, new CompoundTag());
                saved.putInt("charge", 25);                        // 2回作ると切れる
                io.github.genichimaruo.singulo.test.harness.TestNbt.load(a, saved);
                var error = console.start(player, new ItemStack(net.minecraft.world.item.Items.STICK), 16,
                        List.of(a.getUUID()), helper.absolutePos(DELIVERY));
                helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
            }
            int st = a.state();
            if (st == RuinAndroid.STATE_LOW_POWER && last[0] != RuinAndroid.STATE_LOW_POWER) {
                lowPower[0]++;
            }
            charged[0] |= st == RuinAndroid.STATE_CHARGING;
            if (st != last[0] && trail.length() < 1200) {
                trail.append(helper.getTick()).append(':').append(st).append('(').append(a.charge()).append(") ");
            }
            last[0] = st;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(ordered[0], "印刷されない");
            helper.assertTrue(lowPower[0] >= 1 && lowPower[0] <= 2, "充電切れを繰り返している: " + lowPower[0] + " 回 " + trail);
            helper.assertTrue(charged[0], "ステーションで充電していない: " + trail);
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.STICK) == 16,
                    "棒が16本届かない: " + delivered(helper, net.minecraft.world.item.Items.STICK));
            helper.assertTrue(console.orders().isEmpty(), "注文が終わらない");
            androids(helper).forEach(RuinAndroid::discard);
        });
    }

    /** 手が空いていてステーションの近くにいれば、充電が減っているときは自分で戻って満タンにする。 */
    @GameTest(template = EMPTY, timeoutTicks = 1600)
    public static void idleGuardTopsUpCharge(GameTestHelper helper) {
        floor(helper);
        station(helper, 1);
        boolean[] drained = {false}, docked = {false};
        helper.onEachTick(() -> {
            List<RuinAndroid> list = androids(helper);
            if (list.isEmpty() || !list.get(0).printed() || drained[0] || list.get(0).state() != RuinAndroid.STATE_IDLE) {
                if (!list.isEmpty() && drained[0]) {
                    docked[0] |= list.get(0).state() == RuinAndroid.STATE_CHARGING;
                }
                return;
            }
            RuinAndroid a = list.get(0);
            drained[0] = true;
            CompoundTag saved = io.github.genichimaruo.singulo.test.harness.TestNbt.save(a, new CompoundTag());
            saved.putInt("charge", a.maxCharge() / 2);                     // 半分（充電切れではない）
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(a, saved);
            a.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(6, 1, 6))));
        });
        helper.succeedWhen(() -> {
            List<RuinAndroid> list = androids(helper);
            helper.assertTrue(drained[0] && docked[0], "充電が減っても、ステーションへ充電しに戻らない");
            RuinAndroid a = list.get(0);
            helper.assertTrue(a.charge() == a.maxCharge(), "満タンにならない: " + a.charge());
            list.forEach(RuinAndroid::discard);
        });
    }

    /** 素材が足りない注文は、計算で止まる（原木1本では棒16本は作れない）。在庫で足りれば作れる。 */
    @GameTest(template = EMPTY)
    public static void workPlanNeedsMaterials(GameTestHelper helper) {
        var console = workshop(helper, 1);
        ItemStack stick = new ItemStack(net.minecraft.world.item.Items.STICK);
        var short_ = console.plan(stick, 16);
        helper.assertFalse(short_.ok(), "素材が足りないのに作れることになった");
        var ok = console.plan(stick, 8);
        helper.assertTrue(ok.ok() && ok.steps.size() == 2, "原木1本から棒8本の工程が2つにならない: " + ok.steps.size());
        helper.succeed();
    }

    /** 「新規」の注文: 在庫にある完成品は使わず、注文した数を新しく作る（在庫を使う注文なら、在庫だけで足りる）。 */
    @GameTest(template = EMPTY)
    public static void workOrderFreshIgnoresFinishedStock(GameTestHelper helper) {
        var console = workshop(helper, 1);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        chest.setItem(1, new ItemStack(net.minecraft.world.item.Items.STICK, 4));
        ItemStack stick = new ItemStack(net.minecraft.world.item.Items.STICK);
        var fromStock = console.plan(stick, 4);
        helper.assertTrue(fromStock.ok() && fromStock.steps.isEmpty(), "在庫の棒4本で足りるのに、作る工程がある: " + fromStock.steps.size());
        var fresh = console.plan(stick, 4, true);
        helper.assertTrue(fresh.ok() && fresh.steps.size() == 2, "新規なのに、在庫の棒を使った（工程の数: " + fresh.steps.size() + "）");
        helper.succeed();
    }

    /** 持ち物とバックパックの中の並べ替え: 同じ物はまとめ、物の ID の順に前から詰める。 */
    @GameTest(template = EMPTY)
    public static void androidSortsCarriedItems(GameTestHelper helper) {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        a.setNoAi(true);
        a.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2))));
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
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        a.makeGuard(null, helper.absolutePos(new BlockPos(1, 1, 1)), RuinAndroid.MODE_GUARD, 30);
        a.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 30, 2))));
        helper.getLevel().addFreshEntity(a);
        a.inventory().setItem(RuinAndroid.CARRY_START, new ItemStack(net.minecraft.world.item.Items.STICK, 12));
        helper.assertTrue(a.requestStash() != null, "近くに箱がないのに、預けに行くことになった");
        a.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2))));
        helper.setBlock(new BlockPos(5, 1, 2), net.minecraft.world.level.block.Blocks.CHEST);
        helper.assertTrue(a.requestStash() == null, "近くのチェストへ預けに行かない");
        helper.succeedWhen(() -> {
            net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, new BlockPos(5, 1, 2));
            helper.assertTrue(chest.getItem(0).is(net.minecraft.world.item.Items.STICK) && chest.getItem(0).getCount() == 12, "チェストに棒が入らない");
            helper.assertTrue(a.inventory().getItem(RuinAndroid.CARRY_START).isEmpty(), "持ち物に棒が残っている");
            a.discard();
        });
    }

    /** アンドロイドが資材口から原木を取り、作業台で板材と棒を作って、納品口へ棒を届ける。作業中は持ち物を取り出せない。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidCraftsAndDelivers(GameTestHelper helper) {
        var console = workshop(helper, 2);
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        a.makeGuard(null, helper.absolutePos(new BlockPos(2, 1, 4)), RuinAndroid.MODE_GUARD, 30);
        a.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2))));
        helper.getLevel().addFreshEntity(a);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var error = console.start(player, new ItemStack(net.minecraft.world.item.Items.STICK), 8, List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.assertTrue(a.isWorking(), "アンドロイドが作業中にならない");
        long making = io.github.genichimaruo.singulo.android.work.WorkConsoleView.making(console, new ItemStack(net.minecraft.world.item.Items.STICK));
        helper.assertTrue(making == 8, "作っている最中の数（画面の枠）が注文の数でない: " + making);
        io.github.genichimaruo.singulo.android.work.DeliveryPortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, DELIVERY);
        helper.succeedWhen(() -> {
            int sticks = 0;
            for (int i = 0; i < port.handler().getSlots(); i++) {
                if (port.handler().getStackInSlot(i).is(net.minecraft.world.item.Items.STICK)) {
                    sticks += port.handler().getStackInSlot(i).getCount();
                }
            }
            helper.assertTrue(sticks == 8, "棒が8本届かない: " + sticks);
            helper.assertTrue(console.orders().isEmpty(), "注文が終わらない");
            helper.assertFalse(a.isWorking(), "注文が終わっても作業中のまま");
            // 作った板材は、資材置き場へ戻さずに、そのまま棒に使う
            net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
            for (int i = 0; i < chest.getContainerSize(); i++) {
                helper.assertFalse(chest.getItem(i).is(net.minecraft.world.item.Items.OAK_PLANKS), "作った板材を資材置き場へ戻した");
            }
            a.discard();
        });
    }

    /** アンドロイドを選ばずに注文すると、作業量に見合う人数だけ招集する（作業台1つの小さな注文に、3体のうち1体だけ）。 */
    @GameTest(template = EMPTY)
    public static void workConsoleRecruitsOnlyNeeded(GameTestHelper helper) {
        var console = workshop(helper, 2);
        List<BladeAndroid> crew = new java.util.ArrayList<>();
        for (int i = 0; i < 3; i++) {
            BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
            a.makeGuard(null, helper.absolutePos(new BlockPos(2, 1, 4)), RuinAndroid.MODE_GUARD, 30);
            a.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1 + i, 1, 2))));
            helper.getLevel().addFreshEntity(a);
            crew.add(a);
        }
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        // Other concurrently running fixtures may also have unowned guards in range.
        var candidates = console.candidates(player);
        helper.assertTrue(candidates.containsAll(crew), "用意した3体が選べる候補にならない");
        var error = console.start(player, new ItemStack(net.minecraft.world.item.Items.STICK), 8, List.of(), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        var order = console.orders().get(0);
        long working = order.workers.stream().map(id -> helper.getLevel().getEntity(id))
                .filter(e -> e instanceof RuinAndroid a && a.isWorking()).count();
        helper.assertTrue(order.workers.size() == 1 && working == 1, "必要以上に招集した: 受け持ち " + order.workers.size() + " / 作業中 " + working);
        // 画面で「自動」（だれも選ばない）にすると、選べる候補をみな送ってくる。そのときも必要な数だけ
        console.cancel(order.id, null);
        var error2 = console.start(player, new ItemStack(net.minecraft.world.item.Items.STICK), 8,
                crew.stream().map(RuinAndroid::getUUID).toList(), true, helper.absolutePos(DELIVERY));
        helper.assertTrue(error2 == null, "自動で注文できない: " + (error2 == null ? "" : error2.getString()));
        var auto = console.orders().get(console.orders().size() - 1);
        helper.assertTrue(auto.workers.size() == 1, "自動の注文で、候補を全員招集した: " + auto.workers.size());
        crew.forEach(RuinAndroid::discard);
        helper.succeed();
    }

    /** Automatic recruitment must retain the distant backpack worker needed by a six-stack cake recipe. */
    @GameTest(template = EMPTY)
    public static void workConsoleAutoKeepsCapableWorker(GameTestHelper helper) {
        var console = workshop(helper, 0);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        for (int i = 0; i < 3; i++) chest.setItem(i, new ItemStack(Items.MILK_BUCKET));
        chest.setItem(3, new ItemStack(Items.SUGAR, 2));
        chest.setItem(4, new ItemStack(Items.EGG));
        chest.setItem(5, new ItemStack(Items.WHEAT, 3));
        var grid = List.of(new ItemStack(Items.MILK_BUCKET), new ItemStack(Items.MILK_BUCKET), new ItemStack(Items.MILK_BUCKET),
                new ItemStack(Items.SUGAR), new ItemStack(Items.EGG), new ItemStack(Items.SUGAR),
                new ItemStack(Items.WHEAT), new ItemStack(Items.WHEAT), new ItemStack(Items.WHEAT));
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        rack.items().setStackInSlot(3, recipeCard(helper, grid, new ItemStack(Items.CAKE)));
        BladeAndroid small = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        BladeAndroid capable = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        for (BladeAndroid a : List.of(small, capable)) {
            a.makeGuard(null, helper.absolutePos(new BlockPos(2, 1, 4)), RuinAndroid.MODE_GUARD, 30);
            a.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(a == small ? new BlockPos(1, 1, 0) : new BlockPos(6, 1, 6))));
            helper.getLevel().addFreshEntity(a);
        }
        capable.inventory().setItem(RuinAndroid.SLOT_BACKPACK, new ItemStack(item("android_backpack_upgrade")));
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        for (boolean gui : List.of(false, true)) {
            var ids = gui ? List.of(small.getUUID(), capable.getUUID()) : List.<java.util.UUID>of();
            var error = console.start(player, new ItemStack(Items.CAKE), 1, ids, gui, helper.absolutePos(DELIVERY));
            helper.assertTrue(error == null, "Cake order rejected before recruitment: " + error);
            var order = console.orders().get(console.orders().size() - 1);
            if (gui) {
                // Explicit GUI candidates isolate the closest-small / distant-capable regression.
                helper.assertTrue(order.workers.contains(capable.getUUID()), "Automatic recruitment discarded the only capable worker");
            } else {
                // Empty IDs deliberately discover all nearby guards, including other fixtures.
                helper.assertTrue(order.workers.stream().allMatch(id ->
                                helper.getLevel().getEntity(id) instanceof RuinAndroid a && a.carryCapacity() >= 6),
                        "Automatic recruitment selected a worker unable to carry the six cake input stacks");
            }
            helper.assertTrue(order.workers.size() == 1, "Cake requires only its capable worker, not extra idle workers");
            console.cancel(order.id, null);
        }
        small.discard();
        capable.discard();
        helper.succeed();
    }

    /** 納品口に届いた item の数。 */
    private static int delivered(GameTestHelper helper, net.minecraft.world.item.Item item) {
        io.github.genichimaruo.singulo.android.work.DeliveryPortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, DELIVERY);
        int n = 0;
        for (int i = 0; i < port.handler().getSlots(); i++) {
            if (port.handler().getStackInSlot(i).is(item)) {
                n += port.handler().getStackInSlot(i).getCount();
            }
        }
        return n;
    }

    /** 作業を始めたアンドロイド（採掘アップグレードつきにもできる）。 */
    private static BladeAndroid worker(GameTestHelper helper, boolean miner) {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        a.makeGuard(null, helper.absolutePos(new BlockPos(2, 1, 4)), RuinAndroid.MODE_GUARD, 30);
        a.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2))));
        if (miner) {
            a.inventory().setItem(RuinAndroid.SLOT_MINING, new ItemStack(item("android_mining_upgrade")));
        }
        helper.getLevel().addFreshEntity(a);
        return a;
    }

    /** 加工モード: かまどに原鉄を上から入れ、焼けた鉄インゴットを下から取り出して、納品口へ届ける。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidSmeltsInFurnace(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var level = helper.getLevel();
        BlockPos furnacePos = new BlockPos(0, 1, 3);
        helper.setBlock(furnacePos, net.minecraft.world.level.block.Blocks.FURNACE);
        net.minecraft.world.level.block.entity.FurnaceBlockEntity furnace = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, furnacePos);
        furnace.setItem(1, new ItemStack(net.minecraft.world.item.Items.COAL, 4));
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        chest.setItem(1, new ItemStack(net.minecraft.world.item.Items.RAW_IRON, 2));
        ItemStack loc = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(loc, level, helper.absolutePos(furnacePos),
                net.minecraft.world.level.block.Blocks.FURNACE);
        java.util.List<ItemStack> in = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        in.set(0, new ItemStack(net.minecraft.world.item.Items.RAW_IRON));
        ItemStack card = new ItemStack(item("recipe_card"));
        new io.github.genichimaruo.singulo.android.work.RecipeData(io.github.genichimaruo.singulo.android.work.RecipeData.MODE_PROCESSING, in,
                new ItemStack(net.minecraft.world.item.Items.IRON_INGOT), List.of()).write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS, loc);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS + 1, card);
        BladeAndroid a = worker(helper, false);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var error = console.start(player, new ItemStack(net.minecraft.world.item.Items.IRON_INGOT), 2, List.of(a.getUUID()),
                helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.IRON_INGOT) == 2, "鉄インゴットが2つ届かない");
            helper.assertTrue(console.orders().isEmpty(), "注文が終わらない");
            a.discard();
        });
    }

    /**
     * 触媒を使う装置の失活触媒: 記録していなくても、精密組立台の専用排出枠から持ち帰る。
     * （時間結晶触媒2個からモジュール3個。1個目は2個目の途中で、2個目は3個目で使い切る）。
     */
    @GameTest(template = EMPTY, timeoutTicks = 3000)
    public static void androidTakesSpentCatalystsOut(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var level = helper.getLevel();
        BlockPos at = new BlockPos(0, 1, 3);
        helper.setBlock(at, SinguloBlocks.MACHINES.get(io.github.genichimaruo.singulo.machine.MachineType.PRECISION_ASSEMBLER).get());
        io.github.genichimaruo.singulo.machine.MachineBlockEntity m = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, at);
        helper.onEachTick(() -> m.energy().setEnergy(m.energy().getMaxEnergyStored()));
        m.items().insertItem(m.type().catalystSlot(), new ItemStack(item("time_crystal_catalyst"), 2), false);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        chest.setItem(1, new ItemStack(item("optical_lattice_substrate"), 3));
        chest.setItem(2, new ItemStack(item("steel_plate"), 6));
        ItemStack loc = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(loc, level, helper.absolutePos(at),
                level.getBlockState(helper.absolutePos(at)).getBlock());
        java.util.List<ItemStack> in = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        in.set(0, new ItemStack(item("optical_lattice_substrate")));
        in.set(1, new ItemStack(item("steel_plate"), 2));
        ItemStack card = new ItemStack(item("recipe_card"));
        io.github.genichimaruo.singulo.android.work.RecipeData.processing(in, new ItemStack(item("time_crystal_module")), List.of(),
                ItemStack.EMPTY).write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS, loc);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS + 1, card);
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(item("time_crystal_module")), 3,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, item("time_crystal_module")) == 3, "失活触媒で出口がふさがり、モジュールが3つ届かない: "
                    + delivered(helper, item("time_crystal_module")));
            ItemStack shells = m.items().getStackInSlot(m.type().spentCatalystSlot());
            int left = shells.is(item("spent_time_crystal_catalyst")) ? shells.getCount() : 0;
            for (ItemStack waiting : m.magazine().contents()) {
                left += waiting.is(item("spent_time_crystal_catalyst")) ? waiting.getCount() : 0;
            }
            helper.assertTrue(left <= 1, "使い切った触媒を持ち帰らない（装置に " + left + " 個）");
            helper.assertTrue(console.orders().isEmpty(), "注文が終わらない");
            a.discard();
        });
    }

    /** 触媒は使いかけでも使い、寿命の短いものから使う（新品の時間結晶触媒は残る）。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidUsesShortLivedCatalystFirst(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var level = helper.getLevel();
        BlockPos at = new BlockPos(0, 1, 3);
        helper.setBlock(at, SinguloBlocks.MACHINES.get(io.github.genichimaruo.singulo.machine.MachineType.PRECISION_ASSEMBLER).get());
        io.github.genichimaruo.singulo.machine.MachineBlockEntity m = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, at);
        helper.onEachTick(() -> m.energy().setEnergy(m.energy().getMaxEnergyStored()));
        ItemStack fresh = new ItemStack(item("time_crystal_catalyst"));
        int max = io.github.genichimaruo.singulo.item.UsesHelper.get(fresh).max();
        ItemStack worn = new ItemStack(item("time_crystal_catalyst"));
        worn.set(io.github.genichimaruo.singulo.registry.SinguloComponents.USES.get(),
                new io.github.genichimaruo.singulo.item.UsesData(max - 40_000, max, 0));       // 残り 40,000（モジュール1個ぶん）
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        chest.setItem(1, fresh);
        chest.setItem(2, worn);
        chest.setItem(3, new ItemStack(item("optical_lattice_substrate")));
        chest.setItem(4, new ItemStack(item("steel_plate"), 2));
        ItemStack loc = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(loc, level, helper.absolutePos(at),
                level.getBlockState(helper.absolutePos(at)).getBlock());
        java.util.List<ItemStack> in = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        in.set(0, new ItemStack(item("optical_lattice_substrate")));
        in.set(1, new ItemStack(item("steel_plate"), 2));
        in.set(2, new ItemStack(item("time_crystal_catalyst")));                            // 記録した見本は新品
        ItemStack card = new ItemStack(item("recipe_card"));
        io.github.genichimaruo.singulo.android.work.RecipeData.processing(in, new ItemStack(item("time_crystal_module")), List.of(),
                ItemStack.EMPTY).write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS, loc);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS + 1, card);
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(item("time_crystal_module")), 1,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, item("time_crystal_module")) == 1, "モジュールが届かない");
            boolean freshLeft = false;
            boolean wornLeft = false;
            for (int i = 0; i < chest.getContainerSize(); i++) {
                ItemStack s = chest.getItem(i);
                if (s.is(item("time_crystal_catalyst"))) {
                    freshLeft |= io.github.genichimaruo.singulo.item.UsesHelper.remaining(s) == max;
                    wornLeft |= io.github.genichimaruo.singulo.item.UsesHelper.remaining(s) < max;
                }
            }
            helper.assertTrue(freshLeft && !wornLeft, "寿命の短い触媒から使わない（新品が残る " + freshLeft + "、使いかけが残る " + wornLeft + "）");
            a.discard();
        });
    }

    /** 燃料の「満タン」: 燃料が切れたら、1個ずつではなく、装置に入るだけ（在庫の石炭5個を全部）持ってくる。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidFillsFuel(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var level = helper.getLevel();
        BlockPos furnacePos = new BlockPos(0, 1, 3);
        helper.setBlock(furnacePos, net.minecraft.world.level.block.Blocks.FURNACE);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        chest.setItem(1, new ItemStack(net.minecraft.world.item.Items.RAW_IRON, 2));
        chest.setItem(2, new ItemStack(net.minecraft.world.item.Items.COAL, 5));
        ItemStack loc = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(loc, level, helper.absolutePos(furnacePos),
                net.minecraft.world.level.block.Blocks.FURNACE);
        java.util.List<ItemStack> in = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        in.set(0, new ItemStack(net.minecraft.world.item.Items.RAW_IRON));
        ItemStack card = new ItemStack(item("recipe_card"));
        io.github.genichimaruo.singulo.android.work.RecipeData.processing(in, new ItemStack(net.minecraft.world.item.Items.IRON_INGOT), List.of(),
                new ItemStack(net.minecraft.world.item.Items.COAL), io.github.genichimaruo.singulo.android.work.RecipeData.DEFAULT_FACES
                        | io.github.genichimaruo.singulo.android.work.RecipeData.FUEL_FILL).write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS, loc);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS + 1, card);
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.IRON_INGOT), 2,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.IRON_INGOT) == 2, "鉄インゴットが2つ届かない");
            int coal = 0;
            for (int i = 0; i < chest.getContainerSize(); i++) {
                coal += chest.getItem(i).is(net.minecraft.world.item.Items.COAL) ? chest.getItem(i).getCount() : 0;
            }
            helper.assertTrue(coal == 0, "満タンなのに石炭を全部持ってこない（残り " + coal + "）");
            a.discard();
        });
    }

    /**
     * 燃料が素材置き場になく、作れるとき: 燃料（樫の板材）を作る注文を自動で出し、原木から板材を作って、かまどに足して焼き上げる。
     */
    @GameTest(template = EMPTY, batch = "android_multitask", timeoutTicks = 3000)
    public static void androidOrdersMissingFuel(GameTestHelper helper) {
        var console = workshop(helper, 2);                  // 原木2本と、板材・棒のレシピ
        var level = helper.getLevel();
        BlockPos furnacePos = new BlockPos(0, 1, 3);
        helper.setBlock(furnacePos, net.minecraft.world.level.block.Blocks.FURNACE);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        chest.setItem(1, new ItemStack(net.minecraft.world.item.Items.RAW_IRON, 2));
        ItemStack loc = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(loc, level, helper.absolutePos(furnacePos),
                net.minecraft.world.level.block.Blocks.FURNACE);
        java.util.List<ItemStack> in = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        in.set(0, new ItemStack(net.minecraft.world.item.Items.RAW_IRON));
        ItemStack card = new ItemStack(item("recipe_card"));
        io.github.genichimaruo.singulo.android.work.RecipeData.processing(in, new ItemStack(net.minecraft.world.item.Items.IRON_INGOT), List.of(),
                new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 2)).write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS, loc);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS + 1, card);
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.IRON_INGOT), 2,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        boolean[] fuelOrdered = {false};
        helper.onEachTick(() -> fuelOrdered[0] |= console.orders().stream().anyMatch(o -> o.target.is(net.minecraft.world.item.Items.OAK_PLANKS)));
        helper.succeedWhen(() -> {
            helper.assertTrue(fuelOrdered[0], "燃料（板材）を作る注文を出さない");
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.IRON_INGOT) == 2, "燃料を作って、鉄インゴットを2つ届けない");
            helper.assertTrue(console.orders().isEmpty(), "注文が終わらない");
            a.discard();
        });
    }

    /** 入れる面を間違えたレシピ（かまどの下の面から原鉄）: 立ち尽くさず、注文の時点で理由を出して断る。 */
    @GameTest(template = EMPTY)
    public static void wrongInputFaceIsRefused(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var level = helper.getLevel();
        BlockPos furnacePos = new BlockPos(0, 1, 3);
        helper.setBlock(furnacePos, net.minecraft.world.level.block.Blocks.FURNACE);
        net.minecraft.world.level.block.entity.FurnaceBlockEntity furnace = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, furnacePos);
        furnace.setItem(1, new ItemStack(net.minecraft.world.item.Items.OAK_LOG, 4));   // 下の面にも見える燃料の欄が埋まっていても見分ける
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        chest.setItem(1, new ItemStack(net.minecraft.world.item.Items.RAW_IRON, 2));
        ItemStack loc = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(loc, level, helper.absolutePos(furnacePos),
                net.minecraft.world.level.block.Blocks.FURNACE);
        java.util.List<ItemStack> in = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        in.set(0, new ItemStack(net.minecraft.world.item.Items.RAW_IRON));
        int down = net.minecraft.core.Direction.DOWN.get3DDataValue();
        ItemStack card = new ItemStack(item("recipe_card"));
        io.github.genichimaruo.singulo.android.work.RecipeData.processing(in, new ItemStack(net.minecraft.world.item.Items.IRON_INGOT), List.of(),
                ItemStack.EMPTY, io.github.genichimaruo.singulo.android.work.RecipeData.faces(down, down,
                        io.github.genichimaruo.singulo.android.work.RecipeData.FACE_AUTO)).write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS, loc);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS + 1, card);
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.IRON_INGOT), 2,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error != null && error.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                && t.getKey().equals("gui.singulo.work_console.error.wrong_face"), "入れる面の間違いを断らない: " + error);
        a.discard();
        helper.succeed();
    }

    /**
     * 装置の加工を待つあいだに、ほかの作業をする: かまどに原鉄を入れたら、焼けるのを待たずに、もう1つの注文（棒）を作って届け、
     * 焼けたら取りに戻って、鉄インゴットも届ける。
     */
    @GameTest(template = EMPTY, batch = "android_multitask", timeoutTicks = 3000)
    public static void androidWorksWhileFurnaceSmelts(GameTestHelper helper) {
        var console = workshop(helper, 2);
        var level = helper.getLevel();
        BlockPos furnacePos = new BlockPos(0, 1, 3);
        helper.setBlock(furnacePos, net.minecraft.world.level.block.Blocks.FURNACE);
        net.minecraft.world.level.block.entity.FurnaceBlockEntity furnace = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, furnacePos);
        furnace.setItem(1, new ItemStack(net.minecraft.world.item.Items.COAL, 4));
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        chest.setItem(1, new ItemStack(net.minecraft.world.item.Items.RAW_IRON, 4));
        ItemStack loc = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(loc, level, helper.absolutePos(furnacePos),
                net.minecraft.world.level.block.Blocks.FURNACE);
        java.util.List<ItemStack> in = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        in.set(0, new ItemStack(net.minecraft.world.item.Items.RAW_IRON));
        ItemStack card = new ItemStack(item("recipe_card"));
        new io.github.genichimaruo.singulo.android.work.RecipeData(io.github.genichimaruo.singulo.android.work.RecipeData.MODE_PROCESSING, in,
                new ItemStack(net.minecraft.world.item.Items.IRON_INGOT), List.of()).write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS, loc);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS + 1, card);
        BladeAndroid a = worker(helper, false);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var error = console.start(player, new ItemStack(net.minecraft.world.item.Items.IRON_INGOT), 4, List.of(a.getUUID()),
                helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "鉄インゴットを注文できない: " + (error == null ? "" : error.getString()));
        error = console.start(player, new ItemStack(net.minecraft.world.item.Items.STICK), 8, List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "作業中のアンドロイドに、2つ目の注文を受け持たせられない: " + (error == null ? "" : error.getString()));
        int[] ingotsWhenSticksDone = {-1};
        helper.onEachTick(() -> {
            if (ingotsWhenSticksDone[0] < 0 && delivered(helper, net.minecraft.world.item.Items.STICK) >= 8) {
                ingotsWhenSticksDone[0] = delivered(helper, net.minecraft.world.item.Items.IRON_INGOT);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.IRON_INGOT) == 4, "鉄インゴットが4つ届かない");
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.STICK) == 8, "棒が8本届かない");
            helper.assertTrue(console.orders().isEmpty(), "注文が終わらない");
            helper.assertTrue(ingotsWhenSticksDone[0] >= 0 && ingotsWhenSticksDone[0] < 4,
                    "かまどを待っているあいだに棒を作らなかった（棒が届いたときの鉄インゴット: " + ingotsWhenSticksDone[0] + "）");
            helper.assertFalse(a.isWorking(), "注文が終わっても作業中のまま");
            a.discard();
        });
    }

    /** 同じ種類の別の物も使うレシピ: 見本は樫の板材でも、素材置き場の白樺の板材から棒を作る。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidCraftsWithVariants(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var level = helper.getLevel();
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        chest.setItem(1, new ItemStack(net.minecraft.world.item.Items.BIRCH_PLANKS, 2));
        // 棒のレシピを、同じ種類も使うものに置き換える（板材の欄は、どの木の板材でもよい）
        java.util.List<ItemStack> sticks = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        sticks.set(0, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS));
        sticks.set(3, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS));
        String planks = io.github.genichimaruo.singulo.android.work.ItemCount.key(
                net.minecraft.world.item.crafting.Ingredient.of(helper.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ITEM).getOrThrow(net.minecraft.tags.ItemTags.PLANKS)));
        var roundTrip = io.github.genichimaruo.singulo.android.work.ItemCount.parse(planks);
        helper.assertTrue(roundTrip != null && roundTrip.test(new ItemStack(net.minecraft.world.item.Items.BIRCH_PLANKS)),
                "Serialized alternatives must retain tag membership");
        var legacy = io.github.genichimaruo.singulo.android.work.ItemCount.parse("{\"tag\":\"minecraft:planks\"}");
        helper.assertTrue(legacy != null && legacy.test(new ItemStack(net.minecraft.world.item.Items.BIRCH_PLANKS)),
                "Old recipe-card alternative tags must remain readable");
        java.util.List<String> alts = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ""));
        alts.set(0, planks);
        alts.set(3, planks);
        ItemStack card = new ItemStack(item("recipe_card"));
        io.github.genichimaruo.singulo.android.work.RecipeData.crafting(sticks, new ItemStack(net.minecraft.world.item.Items.STICK, 4), alts)
                .write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        rack.items().setStackInSlot(2, card);
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.STICK), 4,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "白樺の板材で棒を注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.STICK) == 4, "棒が4本届かない");
            a.discard();
        });
    }

    /** 加工モードの燃料: かまどの燃料が切れていれば、素材置き場から記録した燃料（石炭）を取ってきて入れる。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidFetchesFuel(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var level = helper.getLevel();
        BlockPos furnacePos = new BlockPos(0, 1, 3);
        helper.setBlock(furnacePos, net.minecraft.world.level.block.Blocks.FURNACE);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        chest.setItem(1, new ItemStack(net.minecraft.world.item.Items.RAW_IRON, 2));
        chest.setItem(2, new ItemStack(net.minecraft.world.item.Items.COAL, 2));
        ItemStack loc = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(loc, level, helper.absolutePos(furnacePos),
                net.minecraft.world.level.block.Blocks.FURNACE);
        java.util.List<ItemStack> in = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        in.set(0, new ItemStack(net.minecraft.world.item.Items.RAW_IRON));
        ItemStack card = new ItemStack(item("recipe_card"));
        io.github.genichimaruo.singulo.android.work.RecipeData.processing(in, new ItemStack(net.minecraft.world.item.Items.IRON_INGOT), List.of(),
                new ItemStack(net.minecraft.world.item.Items.COAL)).write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS, loc);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS + 1, card);
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.IRON_INGOT), 2,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.IRON_INGOT) == 2, "燃料を取ってきて鉄インゴットを2つ届けない");
            a.discard();
        });
    }

    /** 手順カードの採掘: 採掘アップグレードを積んだアンドロイドが、範囲の石を掘って丸石を集め、納品口へ届ける。積んでいなければ注文できない。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidMinesWithProcedure(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var level = helper.getLevel();
        BlockPos from = new BlockPos(0, 1, 5), to = new BlockPos(1, 1, 5);
        helper.setBlock(from, net.minecraft.world.level.block.Blocks.STONE);
        helper.setBlock(to, net.minecraft.world.level.block.Blocks.STONE);
        var step = new io.github.genichimaruo.singulo.android.work.ProcedureStep(io.github.genichimaruo.singulo.android.work.ProcedureStep.MINE,
                helper.absolutePos(from), helper.absolutePos(to), ItemStack.EMPTY);
        ItemStack card = new ItemStack(item("procedure_card"));
        io.github.genichimaruo.singulo.android.work.RecipeData.procedure(List.of(step.recordedIn(level)), new ItemStack(net.minecraft.world.item.Items.COBBLESTONE))
                .write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS * 2 + 1, card);   // 場所のカードがない行
        BladeAndroid plain = worker(helper, false);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        ItemStack cobble = new ItemStack(net.minecraft.world.item.Items.COBBLESTONE);
        helper.assertTrue(console.start(player, cobble, 2, List.of(plain.getUUID()), helper.absolutePos(DELIVERY)) != null,
                "採掘アップグレードなしで採掘の注文ができた");
        plain.discard();
        BladeAndroid a = worker(helper, true);
        var error = console.start(player, cobble, 2, List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.COBBLESTONE) == 2, "丸石が2つ届かない");
            helper.assertTrue(level.getBlockState(helper.absolutePos(from)).isAir() && level.getBlockState(helper.absolutePos(to)).isAir(),
                    "範囲の石が掘られていない");
            helper.assertTrue(console.orders().isEmpty(), "注文が終わらない");
            a.discard();
        });
    }

    /**
     * 登録した注文（在庫を保つ）: 素材置き場の板材（1枚）が4枚を下回っているので、指令台が自分で注文し、原木から作って素材置き場へ入れる
     * （今ある板材を予約するだけで終わらせない）。
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void standingOrderKeepsStock(GameTestHelper helper) {
        var console = workshop(helper, 2);
        net.minecraft.world.level.block.entity.ChestBlockEntity seed = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        seed.setItem(5, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS));
        BladeAndroid a = worker(helper, false);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var error = console.register(player, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS), 4,
                io.github.genichimaruo.singulo.android.work.StandingOrder.KEEP, null, List.of(a.getUUID()));   // 並んで動くほかのテストのアンドロイドを巻き込まない
        helper.assertTrue(error == null, "登録できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
            int planks = 0;
            for (int i = 0; i < chest.getContainerSize(); i++) {
                if (chest.getItem(i).is(net.minecraft.world.item.Items.OAK_PLANKS)) {
                    planks += chest.getItem(i).getCount();
                }
            }
            helper.assertTrue(planks >= 4, "板材が素材置き場に4枚そろわない: " + planks);
            helper.assertTrue(console.orders().isEmpty(), "注文が終わらない");
            helper.assertFalse(a.isWorking(), "注文が終わっても作業中のまま");
            a.discard();
        });
    }

    /** 登録した注文（信号で1回）: 信号が入るまでは注文せず、入ったら1回だけ注文して、納品口へ届ける。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void standingOrderOnPulse(GameTestHelper helper) {
        var console = workshop(helper, 2);
        BladeAndroid a = worker(helper, false);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        console.register(player, new ItemStack(net.minecraft.world.item.Items.STICK), 4,
                io.github.genichimaruo.singulo.android.work.StandingOrder.PULSE, helper.absolutePos(DELIVERY), List.of(a.getUUID()));   // 並んで動くほかのテストのアンドロイドを巻き込まない
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(console.orders().isEmpty(), "信号がないのに注文した");
            console.onSignal(true);
            console.onSignal(false);
            helper.succeedWhen(() -> {
                helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.STICK) == 4, "棒が4本届かない");
                helper.assertTrue(console.orders().isEmpty(), "注文が終わらない");
                a.discard();
            });
        });
    }

    /** 作業中に襲われたら、襲ってきた相手を迎え撃ち、片付けたら作業に戻って注文を終える。 */
    @GameTest(template = EMPTY, batch = "android_defense", timeoutTicks = 2400)
    public static void workingAndroidFightsBack(GameTestHelper helper) {
        var console = workshop(helper, 2);
        BladeAndroid a = worker(helper, false);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        console.start(player, new ItemStack(net.minecraft.world.item.Items.STICK), 8, List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        net.minecraft.world.entity.monster.zombie.Zombie[] attacker = {null};
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(a.tickCount >= 5 && a.active(), "個体のAIが動き始めるのを待つ"))
                .thenExecute(() -> {
                    var zombie = EntityType.ZOMBIE.create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
                    zombie.snapTo(a.position().add(1.5, 0, 0));
                    zombie.setNoAi(true);
                    zombie.setPersistenceRequired();       // プレイヤーから遠いと消える（遠くで動くほかのテストのプレイヤーが一番近いとき）
                    zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(200);
                    zombie.setHealth(200);
                    helper.getLevel().addFreshEntity(zombie);
                    attacker[0] = zombie;
                    a.invulnerableTime = 0;
                    helper.assertTrue(a.hurtOrSimulate(helper.getLevel().damageSources().mobAttack(zombie), 1), "応戦確認用の攻撃が入らなかった");
                    Singulo.LOGGER.info("Android defense fixture: entityTick={}, hurtTick={}, lastAttackerMatches={}, active={}, working={}",
                            a.tickCount, a.getLastHurtByMobTimestamp(), a.getLastHurtByMob() == zombie, a.active(), a.isWorking());
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(a.getTarget() == attacker[0], "作業中に襲ってきた相手を狙わない: tick=" + a.tickCount
                            + " active=" + a.active() + " lastAttacker=" + (a.getLastHurtByMob() == attacker[0]));
                    helper.assertTrue(a.isWorking(), "戦っている間に作業を取り上げられた");
                })
                .thenExecute(() -> attacker[0].discard())
                .thenWaitUntil(() -> helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.STICK) == 8,
                        "片付けたあと作業に戻らない"))
                .thenExecute(a::discard)
                .thenSucceed();
    }

    /** 手順カード1枚（steps、できる物 output）を、場所のカードのない行に並べる。 */
    private static void procedureCard(GameTestHelper helper, List<io.github.genichimaruo.singulo.android.work.ProcedureStep> steps, ItemStack output) {
        ItemStack card = new ItemStack(item("procedure_card"));
        io.github.genichimaruo.singulo.android.work.RecipeData.procedure(steps.stream().map(s -> s.recordedIn(helper.getLevel())).toList(), output)
                .write(card, helper.getLevel().registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS * 3 + 1, card);
    }

    /** 四方と天井をふさいだ、歩いて出られない洞窟へ入れる。 */
    private static void intoCave(GameTestHelper helper, RuinAndroid a) {
        for (BlockPos at : BlockPos.betweenClosed(new BlockPos(5, 1, 5), new BlockPos(7, 3, 7))) {
            helper.setBlock(at, at.getX() == 6 && at.getZ() == 6 && at.getY() < 3
                    ? net.minecraft.world.level.block.Blocks.AIR : net.minecraft.world.level.block.Blocks.OBSIDIAN);
        }
        a.getNavigation().stop();
        a.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(6, 1, 6))));
    }

    /** 採掘の途中で洞窟から出られなくなっても、作業場へ戻って注文をやり遂げる。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void minerLostInACaveReturnsAndFinishesTheOrder(GameTestHelper helper) {
        var console = workshop(helper, 0);
        BlockPos from = new BlockPos(0, 1, 5), to = new BlockPos(1, 1, 5);
        var cobble = new ItemStack(net.minecraft.world.item.Items.COBBLESTONE);
        helper.setBlock(from, net.minecraft.world.level.block.Blocks.STONE);
        helper.setBlock(to, net.minecraft.world.level.block.Blocks.STONE);
        procedureCard(helper, List.of(new io.github.genichimaruo.singulo.android.work.ProcedureStep(
                io.github.genichimaruo.singulo.android.work.ProcedureStep.MINE, helper.absolutePos(from), helper.absolutePos(to), ItemStack.EMPTY)), cobble);
        BladeAndroid a = worker(helper, true);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), cobble, 2,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(helper.getBlockState(from).isAir() != helper.getBlockState(to).isAir(), "1つ目を掘らない"))
                .thenExecute(() -> intoCave(helper, a))
                .thenWaitUntil(() -> helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.COBBLESTONE) == 2 && console.orders().isEmpty(),
                        "洞窟から戻らない: " + helper.relativeVec(a.position()) + " 届いた数 " + delivered(helper, net.minecraft.world.item.Items.COBBLESTONE)))
                .thenExecute(a::discard).thenSucceed();
    }

    /** 収穫: 育ちきった小麦を取って植え直し、小麦を納品口へ届ける。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidHarvestsAndReplants(GameTestHelper helper) {
        var console = workshop(helper, 0);
        for (int x = 0; x < 2; x++) {
            helper.setBlock(new BlockPos(x, 1, 5), net.minecraft.world.level.block.Blocks.FARMLAND);
            helper.setBlock(new BlockPos(x, 2, 5), ((net.minecraft.world.level.block.CropBlock) net.minecraft.world.level.block.Blocks.WHEAT)
                    .getStateForAge(7));
        }
        procedureCard(helper, List.of(new io.github.genichimaruo.singulo.android.work.ProcedureStep(
                io.github.genichimaruo.singulo.android.work.ProcedureStep.HARVEST, helper.absolutePos(new BlockPos(0, 2, 5)),
                helper.absolutePos(new BlockPos(1, 2, 5)), ItemStack.EMPTY)), new ItemStack(net.minecraft.world.item.Items.WHEAT, 2));
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.WHEAT), 2, List.of(a.getUUID()),
                helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.WHEAT) == 2, "小麦が2つ届かない");
            helper.assertTrue(helper.getBlockState(new BlockPos(0, 2, 5)).is(net.minecraft.world.level.block.Blocks.WHEAT)
                    && helper.getBlockState(new BlockPos(1, 2, 5)).is(net.minecraft.world.level.block.Blocks.WHEAT), "植え直していない");
            a.discard();
        });
    }

    /** 収穫: 芽生えたアメジストの上の、育ちきった塊だけを取る（芽生えたアメジストは壊さない）。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidHarvestsAmethyst(GameTestHelper helper) {
        var console = workshop(helper, 0);
        helper.setBlock(new BlockPos(1, 1, 6), net.minecraft.world.level.block.Blocks.BUDDING_AMETHYST);
        helper.setBlock(new BlockPos(1, 2, 6), net.minecraft.world.level.block.Blocks.AMETHYST_CLUSTER);
        procedureCard(helper, List.of(new io.github.genichimaruo.singulo.android.work.ProcedureStep(
                io.github.genichimaruo.singulo.android.work.ProcedureStep.HARVEST, helper.absolutePos(new BlockPos(0, 1, 5)),
                helper.absolutePos(new BlockPos(2, 3, 7)), ItemStack.EMPTY)), new ItemStack(net.minecraft.world.item.Items.AMETHYST_SHARD, 4));
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.AMETHYST_SHARD), 4,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.AMETHYST_SHARD) == 4, "アメジストの欠片が4つ届かない");
            helper.assertTrue(helper.getBlockState(new BlockPos(1, 1, 6)).is(net.minecraft.world.level.block.Blocks.BUDDING_AMETHYST),
                    "芽生えたアメジストを壊した");
            a.discard();
        });
    }

    /** 伐採: 伐採アップグレードを積んだアンドロイドが、木を丸ごと切って原木を届ける。積んでいなければ注文できない。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidFellsTree(GameTestHelper helper) {
        var console = workshop(helper, 0);
        helper.setBlock(new BlockPos(1, 0, 6), net.minecraft.world.level.block.Blocks.DIRT);
        for (int y = 1; y <= 3; y++) {
            helper.setBlock(new BlockPos(1, y, 6), net.minecraft.world.level.block.Blocks.OAK_LOG);
        }
        helper.setBlock(new BlockPos(1, 4, 6), net.minecraft.world.level.block.Blocks.OAK_LEAVES);
        procedureCard(helper, List.of(new io.github.genichimaruo.singulo.android.work.ProcedureStep(
                io.github.genichimaruo.singulo.android.work.ProcedureStep.FELL, helper.absolutePos(new BlockPos(0, 1, 5)),
                helper.absolutePos(new BlockPos(2, 1, 7)), ItemStack.EMPTY)), new ItemStack(net.minecraft.world.item.Items.OAK_LOG, 3));
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        BladeAndroid plain = worker(helper, false);
        helper.assertTrue(console.start(player, new ItemStack(net.minecraft.world.item.Items.OAK_LOG), 3, List.of(plain.getUUID()),
                helper.absolutePos(DELIVERY)) != null, "伐採アップグレードなしで伐採の注文ができた");
        plain.discard();
        BladeAndroid a = worker(helper, false);
        a.inventory().setItem(RuinAndroid.SLOT_FELLING, new ItemStack(item("android_felling_upgrade")));
        var error = console.start(player, new ItemStack(net.minecraft.world.item.Items.OAK_LOG), 3, List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.OAK_LOG) == 3, "原木が3つ届かない");
            helper.assertFalse(helper.getBlockState(new BlockPos(1, 3, 6)).is(net.minecraft.world.level.block.Blocks.OAK_LOG), "木の上が残った");
            a.discard();
        });
    }

    /** 毛刈り: 範囲の羊の毛を刈り、落ちた羊毛を拾って届ける。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidShearsSheep(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var sheep = EntityType.SHEEP.create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        sheep.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 6))));
        sheep.setNoAi(true);
        helper.getLevel().addFreshEntity(sheep);
        procedureCard(helper, List.of(new io.github.genichimaruo.singulo.android.work.ProcedureStep(
                io.github.genichimaruo.singulo.android.work.ProcedureStep.SHEAR, helper.absolutePos(new BlockPos(0, 1, 5)),
                helper.absolutePos(new BlockPos(2, 1, 7)), ItemStack.EMPTY)), new ItemStack(net.minecraft.world.item.Items.WHITE_WOOL));
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.WHITE_WOOL), 1,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.WHITE_WOOL) >= 1, "羊毛が届かない");
            helper.assertTrue(sheep.isSheared(), "毛を刈っていない");
            sheep.discard();
            a.discard();
        });
    }

    /**
     * 畑づくり（0.20.0）: 農業アップグレードを道具の枠（どちらでもよい）に積んだアンドロイドが、土を耕して種をまき、骨粉で育て、
     * 収穫して小麦を届ける。アップグレードがないと注文できない。
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidTillsSowsAndFertilizes(GameTestHelper helper) {
        var console = workshop(helper, 0);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(CHEST, net.minecraft.world.level.block.entity.ChestBlockEntity.class);
        chest.setItem(1, new ItemStack(net.minecraft.world.item.Items.WHEAT_SEEDS, 2));
        chest.setItem(2, new ItemStack(net.minecraft.world.item.Items.BONE_MEAL, 32));
        for (int x = 0; x < 2; x++) {
            helper.setBlock(new BlockPos(x, 1, 5), net.minecraft.world.level.block.Blocks.DIRT);
        }
        BlockPos from = helper.absolutePos(new BlockPos(0, 2, 5)), to = helper.absolutePos(new BlockPos(1, 2, 5));
        procedureCard(helper, List.of(
                new io.github.genichimaruo.singulo.android.work.ProcedureStep(io.github.genichimaruo.singulo.android.work.ProcedureStep.PLANT, from, to, new ItemStack(net.minecraft.world.item.Items.WHEAT_SEEDS, 2)),
                new io.github.genichimaruo.singulo.android.work.ProcedureStep(io.github.genichimaruo.singulo.android.work.ProcedureStep.PLANT, from, to, new ItemStack(net.minecraft.world.item.Items.BONE_MEAL, 16)),
                new io.github.genichimaruo.singulo.android.work.ProcedureStep(io.github.genichimaruo.singulo.android.work.ProcedureStep.HARVEST, from, to, ItemStack.EMPTY)), new ItemStack(net.minecraft.world.item.Items.WHEAT, 2));
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        BladeAndroid plain = worker(helper, false);
        helper.assertTrue(console.start(player, new ItemStack(net.minecraft.world.item.Items.WHEAT), 2, List.of(plain.getUUID()), helper.absolutePos(DELIVERY)) != null,
                "農業アップグレードなしで畑づくりの注文ができた");
        plain.discard();
        BladeAndroid a = worker(helper, false);
        a.inventory().setItem(RuinAndroid.SLOT_MINING, new ItemStack(item("android_farming_upgrade")));     // 1つ目の道具の枠
        helper.assertTrue(a.canFarm() && !a.canMine(), "道具の枠の農業アップグレードが効かない");
        var error = console.start(player, new ItemStack(net.minecraft.world.item.Items.WHEAT), 2, List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.WHEAT) == 2, "小麦が2つ届かない");
            for (int x = 0; x < 2; x++) {
                helper.assertTrue(helper.getBlockState(new BlockPos(x, 1, 5)).is(net.minecraft.world.level.block.Blocks.FARMLAND), "土を耕していない");
                helper.assertTrue(helper.getBlockState(new BlockPos(x, 2, 5)).is(net.minecraft.world.level.block.Blocks.WHEAT), "植え直していない");
            }
            a.discard();
        });
    }

    /** 釣り（0.20.0）: 釣りアップグレードを積んだアンドロイドが、範囲の水で鱈が釣れるまで釣って届ける。アップグレードがないと注文できない。 */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void androidFishesUntilCaught(GameTestHelper helper) {
        var console = workshop(helper, 0);
        for (int x = 0; x < 3; x++) {
            for (int z = 5; z < 8; z++) {
                helper.setBlock(new BlockPos(x, 0, z), net.minecraft.world.level.block.Blocks.WATER);
            }
        }
        procedureCard(helper, List.of(new io.github.genichimaruo.singulo.android.work.ProcedureStep(io.github.genichimaruo.singulo.android.work.ProcedureStep.FISH, helper.absolutePos(new BlockPos(0, 0, 5)),
                helper.absolutePos(new BlockPos(2, 0, 7)), ItemStack.EMPTY)), new ItemStack(net.minecraft.world.item.Items.COD));
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        BladeAndroid plain = worker(helper, false);
        helper.assertTrue(console.start(player, new ItemStack(net.minecraft.world.item.Items.COD), 1, List.of(plain.getUUID()), helper.absolutePos(DELIVERY)) != null,
                "釣りアップグレードなしで釣りの注文ができた");
        plain.discard();
        BladeAndroid a = worker(helper, false);
        a.inventory().setItem(RuinAndroid.SLOT_FELLING, new ItemStack(item("android_fishing_upgrade")));    // 2つ目の道具の枠
        var error = console.start(player, new ItemStack(net.minecraft.world.item.Items.COD), 1, List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.COD) >= 1, "鱈が届かない");
            a.discard();
        });
    }

    /**
     * 装飾の枠は頭・首/背中・手・顔・腰・服の6つで、6つ同時に着けられ、どれもクライアントへ伝わる（描くため）。
     * どの装飾も着ける所が決まっていて、その枠にだけ入り、染められる。染めた色が描く色になる。
     * 装飾を増やしたら、ここの一覧にも足す（足し忘れると失敗する）。
     */
    @GameTest(template = EMPTY)
    public static void androidWearsSixAccessoriesAtOnce(GameTestHelper helper) {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        a.makeGuard(null, helper.absolutePos(STATION), RuinAndroid.MODE_GUARD, 30);
        helper.assertTrue(RuinAndroid.DECOR_SLOTS == 6, "装飾の枠が6つでない");
        // 枠の順（AndroidAccessoryItem の HEAD, BACK, HAND, FACE, WAIST, OUTFIT）
        String[][] wear = {
                {"android_ribbon", "android_hair_flower", "android_beret", "android_headdress", "android_witch_hat", "android_cat_ears",
                        "android_straw_hat", "android_ponytail", "android_twin_tails", "android_diamond_tiara", "android_headphones",
                        "android_bunny_ears", "android_orbit_ring", "android_space_helmet", "android_mini_top_hat", "android_casquette",
                        "android_deer_antlers", "android_dog_ears", "android_bear_ears", "android_fox_ears", "android_imp_horns", "android_dragon_horns"},
                {"android_cape", "android_scarf", "android_fairy_wings", "android_necktie", "android_diamond_necklace", "android_mech_wings",
                        "android_bell_choker", "android_windup_key", "android_shoulder_chick", "android_starry_capelet", "android_ruffle_collar"},
                {"android_book", "android_bouquet", "android_teacup", "android_umbrella", "android_broom", "android_lantern", "android_teddy_bear",
                        "android_black_hole_bottle", "android_sheep_pillow"},
                {"android_glasses", "android_monocle", "android_diamond_earrings", "android_visor", "android_heart_glasses", "android_fox_mask",
                        "android_lollipop"},
                {"android_waist_ribbon", "android_apron", "android_diamond_brooch", "android_cat_tail", "android_tool_pouch", "android_bunny_tail",
                        "android_test_tube_belt", "android_strawberry_pochette", "android_fox_tail", "android_dog_tail", "android_imp_tail",
                        "android_dragon_tail"},
                {"android_long_skirt", "android_maid_dress", "android_sailor_uniform", "android_hakama", "android_lab_coat",
                        "android_mechanic_overalls", "android_hoodie_outfit", "android_starry_dress", "android_stage_outfit",
                        "android_harlequin_dress", "android_winter_coat", "android_fluffy_loungewear",
                        "android_down_jacket", "android_plaid_miniskirt", "android_slouchy_sweater"}};
        long listed = java.util.Arrays.stream(wear).mapToLong(p -> p.length).sum();
        long registered = net.minecraft.core.registries.BuiltInRegistries.ITEM.stream()
                .filter(i -> i instanceof io.github.genichimaruo.singulo.android.AndroidAccessoryItem).count();
        helper.assertTrue(listed == registered, "装飾の一覧が登録と合わない: " + listed + " / " + registered);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var menu = new io.github.genichimaruo.singulo.android.AndroidMenu(1, player.getInventory(), a);
        for (int part = 0; part < wear.length; part++) {
            for (String id : wear[part]) {
                ItemStack stack = new ItemStack(item(id));
                helper.assertTrue(stack.getItem() instanceof io.github.genichimaruo.singulo.android.AndroidAccessoryItem acc && acc.part() == part,
                        id + " の着ける所が違う");
                helper.assertTrue(stack.is(net.minecraft.tags.ItemTags.CAULDRON_CAN_REMOVE_DYE) || stack.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.Identifier.withDefaultNamespace("dyeable"))), id + " が染められない");
                for (int other = 0; other < wear.length; other++) {
                    helper.assertTrue(menu.getSlot(RuinAndroid.decorSlot(other)).mayPlace(stack) == (other == part),
                            id + " が枠 " + other + " に入るかどうかが違う");
                }
            }
            ItemStack worn = new ItemStack(item(wear[part][0]));
            worn.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new net.minecraft.world.item.component.DyedItemColor(0x123450 + part));
            a.inventory().setItem(RuinAndroid.decorSlot(part), worn);
        }
        for (int part = 0; part < wear.length; part++) {
            ItemStack worn = a.decor(part);
            helper.assertTrue(worn.is(item(wear[part][0])), "枠 " + part + " の装飾が伝わらない");
            helper.assertTrue(((io.github.genichimaruo.singulo.android.AndroidAccessoryItem) worn.getItem()).color(worn) == 0x123450 + part,
                    "枠 " + part + " で染めた色が使われない");
        }
        a.discard();
        helper.succeed();
    }

    /** 0.17 までの保存で頭の枠にあったメガネ・背中の枠にあった腰リボンは、読み込むと顔・腰の枠へ移る（枠が空いていれば）。 */
    @GameTest(template = EMPTY)
    public static void oldDecorMovesToTheFaceAndWaistSlots(GameTestHelper helper) {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        a.inventory().setItem(RuinAndroid.SLOT_DECOR + io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, new ItemStack(item("android_glasses")));
        a.inventory().setItem(RuinAndroid.SLOT_DECOR + io.github.genichimaruo.singulo.android.AndroidAccessoryItem.BACK, new ItemStack(item("android_waist_ribbon")));
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        io.github.genichimaruo.singulo.test.harness.TestNbt.save(a, tag);
        BladeAndroid b = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(b, tag);
        helper.assertTrue(b.inventory().getItem(RuinAndroid.SLOT_DECOR + io.github.genichimaruo.singulo.android.AndroidAccessoryItem.FACE).is(item("android_glasses")),
                "メガネが顔の枠へ移らない");
        helper.assertTrue(b.inventory().getItem(RuinAndroid.SLOT_DECOR + io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST).is(item("android_waist_ribbon")),
                "腰リボンが腰の枠へ移らない");
        helper.assertTrue(b.inventory().getItem(RuinAndroid.SLOT_DECOR + io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD).isEmpty()
                && b.inventory().getItem(RuinAndroid.SLOT_DECOR + io.github.genichimaruo.singulo.android.AndroidAccessoryItem.BACK).isEmpty(),
                "移したあとに元の枠に残る");
        a.discard();
        b.discard();
        helper.succeed();
    }

    /**
     * 服の枠を足しても、前からある枠の番号は変わらない（1.0.0-rc3 までの保存では、最後の枠が武装モジュールだった）。
     * 服の枠を知らない保存を読むと服は空になり、ほかの物はそのまま残る。服を着て保存すると、読み込んでも着ている。
     */
    @GameTest(template = EMPTY)
    public static void theOutfitSlotKeepsOldInventories(GameTestHelper helper) {
        helper.assertTrue(RuinAndroid.SLOT_WEAPON == RuinAndroid.SLOT_DECOR + 5 && RuinAndroid.SLOT_OUTFIT == RuinAndroid.SLOT_WEAPON + 1
                && RuinAndroid.INVENTORY_SIZE == RuinAndroid.SLOT_OUTFIT + 1, "前からある枠の番号がずれた");
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        a.inventory().setItem(RuinAndroid.SLOT_WEAPON, new ItemStack(item("android_weapon_module")));
        a.inventory().setItem(RuinAndroid.decorSlot(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST), new ItemStack(item("android_apron")));
        net.minecraft.nbt.CompoundTag old = new net.minecraft.nbt.CompoundTag();
        io.github.genichimaruo.singulo.test.harness.TestNbt.save(a, old);
        BladeAndroid b = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(b, old);
        helper.assertTrue(b.inventory().getItem(RuinAndroid.SLOT_WEAPON).is(item("android_weapon_module"))
                && b.decor(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST).is(item("android_apron"))
                && b.inventory().getItem(RuinAndroid.SLOT_OUTFIT).isEmpty(), "服の枠のない保存を読むと、持ち物が変わる");
        ItemStack dress = new ItemStack(item("android_starry_dress"));
        dress.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new net.minecraft.world.item.component.DyedItemColor(0x884422));
        b.inventory().setItem(RuinAndroid.SLOT_OUTFIT, dress.copy());
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        io.github.genichimaruo.singulo.test.harness.TestNbt.save(b, tag);
        BladeAndroid c = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(c, tag);
        helper.assertTrue(ItemStack.matches(c.inventory().getItem(RuinAndroid.SLOT_OUTFIT), dress)
                && c.inventory().getItem(RuinAndroid.SLOT_WEAPON).is(item("android_weapon_module")), "着ている服が保存されない");
        a.discard();
        b.discard();
        c.discard();
        helper.succeed();
    }

    /** 満杯の納品箱へ少しずつ届けても、製作の余りを注文数に足さない。 */
    @GameTest(template = EMPTY)
    public static void partialDeliveryKeepsSurplus(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var planks = net.minecraft.world.item.Items.OAK_PLANKS;
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        chest.setItem(0, new ItemStack(planks, 3));
        BladeAndroid a = worker(helper, false);
        a.setNoAi(true);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(planks), 3, List.of(a.getUUID()), null);
        helper.assertTrue(error == null, "在庫の納品を注文できない");
        var job = console.requestJob(a);
        var pickups = console.planPickup(job, a.blockPosition());
        helper.assertTrue(pickups != null, "受け取りを計画できない");
        for (var pickup : pickups) {
            helper.assertTrue(console.fetchAt(a, job, pickup), "予約した板材を取れない");
        }
        a.addToCarry(new ItemStack(planks)); // 同じ種類の製作の余り
        for (int i = 0; i < console.outbox().getContainerSize(); i++) {
            console.outbox().setItem(i, new ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
        }
        console.outbox().setItem(0, new ItemStack(planks, 63));
        helper.assertFalse(console.deliver(a, job), "1個だけで納品完了になった");
        CompoundTag controller = console.saveWithFullMetadata(helper.getLevel().registryAccess());
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(console, controller, helper.getLevel().registryAccess());
        helper.assertTrue(console.orders().getFirst().deliverInProgress == 2, "再読込で未納品数を失った");
        console.outbox().setItem(0, new ItemStack(planks, 63));
        helper.assertFalse(console.deliver(a, job), "2個だけで納品完了になった");
        console.outbox().setItem(0, ItemStack.EMPTY);
        helper.assertTrue(console.deliver(a, job), "残り1個の納品が終わらない");
        helper.assertTrue(console.outbox().getItem(0).getCount() == 1, "最後に残数を超えて納品した");
        helper.assertTrue(console.orders().getFirst().delivered == 3, "納品数が注文と違う");
        int surplus = 0;
        for (int slot : a.carrySlots()) {
            if (a.inventory().getItem(slot).is(planks)) {
                surplus += a.inventory().getItem(slot).getCount();
            }
        }
        helper.assertTrue(surplus == 1, "製作の余りが持ち物に残らない");
        console.complete(job);
        helper.assertTrue(console.orders().isEmpty(), "納品後に注文が終わらない");
        a.discard();
        helper.succeed();
    }

    /** 流体の計算結果は、見本の個数ではなくmBで製作数と余りを表示する。 */
    @GameTest(template = EMPTY)
    public static void fluidPlanUsesMillibuckets(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var level = helper.getLevel();
        ItemStack water = io.github.genichimaruo.singulo.android.work.FluidSamples.of(
                new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1000));
        ItemStack card = new ItemStack(item("recipe_card"));
        var step = new io.github.genichimaruo.singulo.android.work.ProcedureStep(
                io.github.genichimaruo.singulo.android.work.ProcedureStep.EXTRACT, helper.absolutePos(TABLE), null, water);
        io.github.genichimaruo.singulo.android.work.RecipeData.procedure(List.of(step.recordedIn(level)), water).write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS * 3 + 1, card);
        var plan = console.plan(io.github.genichimaruo.singulo.android.work.FluidSamples.key(water), 1500);
        helper.assertTrue(plan.ok(), "流体の計画を作れない");
        var view = io.github.genichimaruo.singulo.android.work.WorkConsoleView.plan(console, plan, level.registryAccess());
        var made = view.getListOrEmpty("crafted").getCompoundOrEmpty(0);
        helper.assertTrue(made.getLongOr("count", 0L) == 2000 && made.getLongOr("surplus", 0L) == 500, "mBで表示していない");
        helper.succeed();
    }

    /** 止まっている理由: 電力のないステーションで充電しようとすると、「ステーションの電力が足りない」を出す。電力が戻れば消える。 */
    @GameTest(template = EMPTY, timeoutTicks = 1200)
    public static void stallShowsStationOutOfPower(GameTestHelper helper) {
        floor(helper);
        AndroidStationBlockEntity s = station(helper, 1);
        boolean[] drained = {false}, seen = {false};
        helper.onEachTick(() -> {
            List<RuinAndroid> list = androids(helper);
            if (list.isEmpty() || !list.get(0).printed()) {
                return;
            }
            RuinAndroid a = list.get(0);
            if (!drained[0]) {
                // 印刷できたら、ステーションの電力とアンドロイドの充電を空にする
                drained[0] = true;
                s.energy().setEnergy(0);
                CompoundTag saved = io.github.genichimaruo.singulo.test.harness.TestNbt.save(a, new CompoundTag());
                saved.putInt("charge", 0);
                io.github.genichimaruo.singulo.test.harness.TestNbt.load(a, saved);
            } else if (!seen[0] && a.stall() == RuinAndroid.STALL_NO_POWER) {
                seen[0] = true;
                s.energy().setEnergy(AndroidStationBlockEntity.CAPACITY);     // 電力を戻す
            }
        });
        helper.succeedWhen(() -> {
            List<RuinAndroid> list = androids(helper);
            helper.assertTrue(seen[0], "電力のないステーションで、止まっている理由が出ない: "
                    + list.stream().map(a -> "state=" + a.state() + " stall=" + a.stall() + " charge=" + a.charge()).toList());
            RuinAndroid a = list.get(0);
            helper.assertTrue(a.charge() > 0 && a.stall() == RuinAndroid.STALL_NONE, "電力が戻っても理由が消えない: " + a.stall()
                    + " charge=" + a.charge() + " state=" + a.state());
            list.forEach(RuinAndroid::discard);
        });
    }

    /**
     * 計画の持ち物の見積もり: 副産物も記録した数ずつ数え、1回ずつ作るあいだ一度も枠を超えない一番多い回数を選ぶ（決まった数の枠を
     * 空けておかない。1回多くすると、途中のどこかであふれる）。
     */
    @GameTest(template = EMPTY)
    public static void planCountsByproductsExactly(GameTestHelper helper) throws Exception {
        java.util.List<ItemStack> grid = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        grid.set(0, new ItemStack(net.minecraft.world.item.Items.RAW_IRON));
        var recipe = new io.github.genichimaruo.singulo.android.work.RecipeData(
                io.github.genichimaruo.singulo.android.work.RecipeData.MODE_PROCESSING, grid,
                new ItemStack(net.minecraft.world.item.Items.IRON_INGOT), List.of(new ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 3)));
        var max = io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity.class.getDeclaredMethod("maxCrafts",
                io.github.genichimaruo.singulo.android.work.RecipeData.class, int.class, long.class);
        max.setAccessible(true);
        int slots = 5;
        long k = (long) max.invoke(null, recipe, slots, 10_000L);
        java.util.function.LongUnaryOperator peak = n -> {
            long worst = 0;
            for (long d = 0; d <= n; d++) {
                worst = Math.max(worst, (n - d + 63) / 64 + (d + 63) / 64 + (3 * d + 63) / 64);   // 原鉄の残り・インゴット・丸石
            }
            return worst;
        };
        helper.assertTrue(k > 0 && peak.applyAsLong(k) <= slots, "選んだ回数で途中にあふれる: " + k + " 回で " + peak.applyAsLong(k));
        helper.assertTrue(peak.applyAsLong(k + 1) > slots, "枠を使い切っていない（あと1回作れる）: " + k);
        helper.succeed();
    }

    /**
     * 採掘で一緒に出る物（前もって分からない）で持ち物がいっぱいになっても、足元に落とさない: 掘る前に収まるかを確かめ、
     * 収まらなければ置きに戻ってから続ける。
     */
    @GameTest(template = EMPTY, timeoutTicks = 3600)
    public static void miningNeverDropsWhenFull(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var level = helper.getLevel();
        // 上の段は花崗岩（目当てではない物が出る）、下の段は石（丸石が出る）
        for (int x = 0; x <= 1; x++) {
            helper.setBlock(new BlockPos(x, 2, 5), net.minecraft.world.level.block.Blocks.GRANITE);
            helper.setBlock(new BlockPos(x, 1, 5), net.minecraft.world.level.block.Blocks.STONE);
        }
        var step = new io.github.genichimaruo.singulo.android.work.ProcedureStep(io.github.genichimaruo.singulo.android.work.ProcedureStep.MINE,
                helper.absolutePos(new BlockPos(0, 1, 5)), helper.absolutePos(new BlockPos(1, 2, 5)), ItemStack.EMPTY);
        ItemStack card = new ItemStack(item("procedure_card"));
        io.github.genichimaruo.singulo.android.work.RecipeData.procedure(List.of(step.recordedIn(level)), new ItemStack(net.minecraft.world.item.Items.COBBLESTONE))
                .write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS * 2 + 1, card);
        BladeAndroid a = worker(helper, true);
        // 持ち物5つのうち4つは私物でふさがっている（作業に使えるのは1つ）
        for (int i = 0; i < 4; i++) {
            a.inventory().setItem(RuinAndroid.CARRY_START + i, new ItemStack(net.minecraft.world.item.Items.DIRT, 64));
        }
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.COBBLESTONE), 2,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        boolean[] dropped = {false};
        helper.onEachTick(() -> dropped[0] |= !level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                helper.getBounds()).isEmpty());
        helper.succeedWhen(() -> {
            helper.assertFalse(dropped[0], "持ち物からあふれた物が足元に落ちた");
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.COBBLESTONE) == 2, "丸石が2つ届かない");
            a.discard();
        });
    }

    /** 加工のバッチ投入では、充電10で原鉄を1個だけ投入し、その場で止まる。 */
    @GameTest(template = EMPTY)
    public static void processingStopsWhenChargeRunsOut(GameTestHelper helper) throws Exception {
        var console = workshop(helper, 0);
        var level = helper.getLevel();
        BlockPos furnacePos = new BlockPos(0, 1, 3);
        helper.setBlock(furnacePos, net.minecraft.world.level.block.Blocks.FURNACE);
        BladeAndroid a = worker(helper, false);
        a.setNoAi(true);
        CompoundTag saved = io.github.genichimaruo.singulo.test.harness.TestNbt.save(a, new CompoundTag());
        saved.putInt("charge", 10);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(a, saved);
        a.addToCarry(new ItemStack(net.minecraft.world.item.Items.RAW_IRON, 3));
        java.util.List<ItemStack> grid = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        grid.set(0, new ItemStack(net.minecraft.world.item.Items.RAW_IRON));
        var recipe = new io.github.genichimaruo.singulo.android.work.RecipeData(
                io.github.genichimaruo.singulo.android.work.RecipeData.MODE_PROCESSING, grid,
                new ItemStack(net.minecraft.world.item.Items.IRON_INGOT), List.of());
        var batch = new io.github.genichimaruo.singulo.android.work.WorkJob.Batch(0, 3, helper.absolutePos(furnacePos), recipe);
        var job = new io.github.genichimaruo.singulo.android.work.WorkJob(
                io.github.genichimaruo.singulo.android.work.WorkJob.Type.CRAFT, 0, 1, 0, List.of(), List.of(batch), true);
        Class<?> goalType = Class.forName("io.github.genichimaruo.singulo.android.AndroidWorkGoal");
        var constructor = goalType.getDeclaredConstructor(RuinAndroid.class);
        constructor.setAccessible(true);
        Object goal = constructor.newInstance(a);
        var process = goalType.getDeclaredMethod("process", net.minecraft.server.level.ServerLevel.class,
                io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity.class,
                io.github.genichimaruo.singulo.android.work.WorkJob.class, io.github.genichimaruo.singulo.android.work.WorkJob.Batch.class);
        process.setAccessible(true);
        for (int i = 0; i < 10; i++) {
            process.invoke(goal, level, console, job, batch);
        }
        net.minecraft.world.level.block.entity.FurnaceBlockEntity furnace = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, furnacePos);
        helper.assertTrue(furnace.getItem(0).getCount() == 1, "充電切れのあとも投入を続けた");
        helper.assertTrue(a.charge() == 0 && !a.active(), "充電切れで止まらない");
        int raw = 0;
        for (int slot : a.carrySlots()) {
            if (a.inventory().getItem(slot).is(net.minecraft.world.item.Items.RAW_IRON)) {
                raw += a.inventory().getItem(slot).getCount();
            }
        }
        helper.assertTrue(raw == 2, "未投入の原鉄が残らない");
        a.discard();
        helper.succeed();
    }


    /** 一部製作済みで指令台と個体を再読込しても、最初の素材を二重に要求しない。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidResumesCraftAfterReload(GameTestHelper helper) {
        var console = workshop(helper, 1);
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.STICK), 8,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(a.saveWorkState().getLongOr("crafted", 0L) > 0, "一部製作済みになるのを待つ"))
                .thenExecute(() -> {
                    CompoundTag saved = io.github.genichimaruo.singulo.test.harness.TestNbt.save(a, new CompoundTag());
                    CompoundTag controller = console.saveWithFullMetadata(helper.getLevel().registryAccess());
                    io.github.genichimaruo.singulo.test.harness.TestNbt.load(console, controller, helper.getLevel().registryAccess());
                    io.github.genichimaruo.singulo.test.harness.TestNbt.load(a, saved);
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.STICK) == 8, "再読込後に棒8本が届かない");
                    helper.assertTrue(console.orders().isEmpty(), "再読込後に注文が終わらない");
                })
                .thenExecute(a::discard)
                .thenSucceed();
    }

    /** 転送後も、持ち主の物を資材として戻さず、作業用の物とタンクを引き継ぐ。 */
    @GameTest(template = EMPTY)
    public static void transferredWorkKeepsPersonalSlotsAndFluids(GameTestHelper helper) {
        var level = helper.getLevel();
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        a.inventory().setItem(RuinAndroid.CARRY_START, new ItemStack(net.minecraft.world.item.Items.EMERALD));
        a.inventory().setItem(RuinAndroid.SLOT_TANK, new ItemStack(item("android_tank_upgrade")));
        a.assignWork(helper.absolutePos(CONSOLE), 1);
        a.addToCarry(new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 4));
        var water = new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1000);
        a.fillTanks(water, false);
        CompoundTag work = a.saveWorkState();
        BladeAndroid b = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        for (int i = 0; i < RuinAndroid.INVENTORY_SIZE; i++) {
            b.inventory().setItem(i, a.inventory().getItem(i).copy());
        }
        b.assignWork(helper.absolutePos(CONSOLE), 1);
        b.restoreWorkState(work);
        boolean personalExcluded = true, cargoIncluded = false;
        for (int slot : b.carrySlots()) {
            personalExcluded &= slot != RuinAndroid.CARRY_START;
            cargoIncluded |= b.inventory().getItem(slot).is(net.minecraft.world.item.Items.OAK_PLANKS);
        }
        helper.assertTrue(personalExcluded && cargoIncluded, "転送後に持ち主の物と作業用の物が混ざった");
        helper.assertTrue(b.tankAmount(water) == 1000, "転送後に流体を失った");
        a.discard();
        b.discard();
        helper.succeed();
    }


    /** 1枠に2種類を投入できたと誤認せず、途中の再読込後は未投入の材料だけを入れる。 */
    @GameTest(template = EMPTY)
    public static void processingRemembersPartialInputs(GameTestHelper helper) throws Exception {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        a.inventory().setItem(RuinAndroid.CARRY_START, new ItemStack(net.minecraft.world.item.Items.OAK_LOG));
        a.inventory().setItem(RuinAndroid.CARRY_START + 1, new ItemStack(net.minecraft.world.item.Items.COBBLESTONE));
        java.util.List<ItemStack> grid = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        grid.set(0, new ItemStack(net.minecraft.world.item.Items.OAK_LOG));
        grid.set(1, new ItemStack(net.minecraft.world.item.Items.COBBLESTONE));
        var recipe = new io.github.genichimaruo.singulo.android.work.RecipeData(
                io.github.genichimaruo.singulo.android.work.RecipeData.MODE_PROCESSING, grid,
                new ItemStack(net.minecraft.world.item.Items.STICK), List.of());
        var handler = new net.neoforged.neoforge.items.ItemStackHandler(1);
        var goalField = RuinAndroid.class.getDeclaredField("workGoal");
        goalField.setAccessible(true);
        Object goal = goalField.get(a);
        var insert = goal.getClass().getDeclaredMethod("insertOnce", java.util.function.Function.class, java.util.function.Function.class,
                io.github.genichimaruo.singulo.android.work.RecipeData.class);
        java.util.function.Function<ItemStack, Object> toHandler = item -> handler, noFluid = item -> null;
        insert.setAccessible(true);
        int initialCharge = a.charge();
        helper.assertFalse((Boolean) insert.invoke(goal, toHandler, noFluid, recipe), "2種類とも入ったことになった");
        helper.assertTrue(handler.getStackInSlot(0).is(net.minecraft.world.item.Items.OAK_LOG), "最初の材料が入らない");
        helper.assertTrue(a.inventory().getItem(RuinAndroid.CARRY_START + 1).getCount() == 1, "未投入の材料を失った");
        handler.extractItem(0, 64, false);       // 装置が最初の材料を消費した
        CompoundTag checkpoint = a.saveWorkState();
        a.restoreWorkState(checkpoint);
        helper.assertTrue((Boolean) insert.invoke(goal, toHandler, noFluid, recipe), "未投入の材料から再開できない");
        helper.assertTrue(handler.getStackInSlot(0).is(net.minecraft.world.item.Items.COBBLESTONE), "最初の材料を再投入した");
        helper.assertTrue(a.carryEmpty(), "材料が持ち物に残った");
        helper.assertTrue(a.charge() == initialCharge - 10, "1回分の加工で充電を二重に使った");
        a.discard();
        helper.succeed();
    }


    /** 許可証から外された人の棚・納品口を閉じ、他人の指令台への付け替えも拒否する。 */
    @GameTest(template = EMPTY)
    public static void workLinksEnforcePermissionChanges(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var level = helper.getLevel();
        var owner = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var friend = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var stranger = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        friend.snapTo(Vec3.atCenterOf(helper.absolutePos(SUPPLY)));
        console.setOwner(owner.getUUID());
        ItemStack permit = new ItemStack(item("shield_permit"));
        io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, owner);
        io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, friend);
        console.permit().setStackInSlot(0, permit);
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        io.github.genichimaruo.singulo.android.work.DeliveryPortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, DELIVERY);
        var rackMenu = new io.github.genichimaruo.singulo.android.work.RecipeRackMenu(1, friend.getInventory(), helper.absolutePos(RACK), rack.items());
        var portMenu = new io.github.genichimaruo.singulo.android.work.DeliveryPortMenu(2, friend.getInventory(), helper.absolutePos(DELIVERY),
                new net.minecraft.world.SimpleContainer(io.github.genichimaruo.singulo.android.work.DeliveryPortBlockEntity.SLOTS));
        helper.assertTrue(rackMenu.stillValid(friend) && portMenu.stillValid(friend), "登録者が棚・納品口を使えない");
        BlockPos other = new BlockPos(5, 1, 5);
        helper.setBlock(other, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity otherConsole = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, other);
        otherConsole.setOwner(stranger.getUUID());
        ItemStack link = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(link, level, helper.absolutePos(other),
                SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        rack.useItem(stranger, link, net.minecraft.world.InteractionHand.MAIN_HAND);
        helper.assertTrue(helper.absolutePos(CONSOLE).equals(rack.console()), "他人の棚を自分の指令台につなぎ替えた");
        ItemStack ownerOnly = new ItemStack(item("shield_permit"));
        io.github.genichimaruo.singulo.item.ShieldPermitItem.add(ownerOnly, owner);
        console.permit().setStackInSlot(0, ownerOnly);
        helper.assertFalse(rackMenu.stillValid(friend), "権限を外された後も棚が使える");
        helper.assertFalse(portMenu.stillValid(friend), "権限を外された後も納品口が使える");
        portMenu.rename(friend, "not allowed");
        helper.assertTrue(port.name().isEmpty(), "権限を外された後も納品口の名前を変えられる");
        CompoundTag linkedSave = rack.saveWithFullMetadata(level.registryAccess());
        helper.setBlock(CONSOLE, net.minecraft.world.level.block.Blocks.AIR);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(rack, linkedSave, level.registryAccess()); // 棚が未読込の間に指令台が壊された場合
        helper.assertTrue(rack.mayOperate(stranger) && rack.console() == null, "壊れた指令台へのリンクで締め出された");
        helper.succeed();
    }

    /** 遮断ガラスはアンドロイドだけを止め、透過ガラスはアンドロイドだけを通す。 */
    @GameTest(template = EMPTY)
    public static void androidGlassFiltersAndroids(GameTestHelper helper) {
        BladeAndroid android = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        var pig = EntityType.PIG.create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        var barrier = SinguloBlocks.ANDROID_BARRIER_GLASS.get().defaultBlockState();
        var gate = SinguloBlocks.ANDROID_GATE_GLASS_PATTERNED.get().defaultBlockState();
        var level = helper.getLevel();
        helper.assertFalse(barrier.getCollisionShape(level, at, CollisionContext.of(android)).isEmpty(), "遮断ガラスをアンドロイドが通れる");
        helper.assertTrue(barrier.getCollisionShape(level, at, CollisionContext.of(pig)).isEmpty(), "遮断ガラスをほかの生き物が通れない");
        helper.assertTrue(gate.getCollisionShape(level, at, CollisionContext.of(android)).isEmpty(), "透過ガラスをアンドロイドが通れない");
        helper.assertFalse(gate.getCollisionShape(level, at, CollisionContext.of(pig)).isEmpty(), "透過ガラスをほかの生き物が通れる");
        android.discard();
        pig.discard();
        helper.succeed();
    }

    /** 副産物で満杯でも目的の品を持ち、私物・後続材料は守る。満杯の装置出力は抜き捨てない。 */
    @GameTest(template = EMPTY)
    public static void workOutputSurvivesFullCargo(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        a.snapTo(Vec3.atCenterOf(helper.absolutePos(STATION)));
        a.inventory().setItem(RuinAndroid.CARRY_START, new ItemStack(net.minecraft.world.item.Items.EMERALD));
        a.assignWork(helper.absolutePos(CONSOLE), 1);
        var target = new ItemStack(net.minecraft.world.item.Items.DIAMOND);
        var input = new ItemStack(net.minecraft.world.item.Items.OAK_LOG);
        var job = new io.github.genichimaruo.singulo.android.work.WorkJob(
                io.github.genichimaruo.singulo.android.work.WorkJob.Type.CRAFT, 1, 1, 0,
                List.of(new io.github.genichimaruo.singulo.android.work.ItemCount(input, 1)), List.of(), true);
        var jobField = RuinAndroid.class.getDeclaredField("workJob");
        jobField.setAccessible(true);
        jobField.set(a, job);
        int[] slots = a.carrySlots();
        a.inventory().setItem(slots[0], input.copy());
        for (int i = 1; i < slots.length; i++) {
            a.inventory().setItem(slots[i], new ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
        }
        var goalField = RuinAndroid.class.getDeclaredField("workGoal");
        goalField.setAccessible(true);
        Object goal = goalField.get(a);
        var collect = goal.getClass().getDeclaredMethod("collect", List.class, ItemStack.class);
        collect.setAccessible(true);
        collect.invoke(goal, List.of(target.copy()), target);
        helper.assertTrue(a.inventory().getItem(RuinAndroid.CARRY_START).is(net.minecraft.world.item.Items.EMERALD), "私物を捨てた");
        helper.assertTrue(a.inventory().getItem(slots[0]).is(net.minecraft.world.item.Items.OAK_LOG), "後続材料を捨てた");
        boolean kept = false;
        for (int slot : slots) {
            kept |= a.inventory().getItem(slot).is(net.minecraft.world.item.Items.DIAMOND);
        }
        helper.assertTrue(kept && a.saveWorkState().getLongOr("progress", 0L) == 1, "目的の品を持たずに進捗を数えた");
        // 全枠が必要な材料で埋まるときは、装置に残して待つ。
        for (int slot : slots) {
            a.inventory().setItem(slot, input.copyWithCount(64));
        }
        var handler = new net.neoforged.neoforge.items.ItemStackHandler(1);
        handler.setStackInSlot(0, target.copy());
        var extract = goal.getClass().getDeclaredMethod("extractToCarry",
                net.neoforged.neoforge.items.IItemHandler.class, ItemStack.class, long.class);
        extract.setAccessible(true);
        long moved = (Long) extract.invoke(goal, handler, target, 1L);
        helper.assertTrue(moved == 0 && handler.getStackInSlot(0).getCount() == 1, "持てない完成品を装置から抜き捨てた");
        collect.invoke(goal, List.of(target.copy()), target);
        helper.assertTrue(a.saveWorkState().getLongOr("progress", 0L) == 1, "足元に落ちた品を取得済みと数えた");
        a.discard();
        helper.succeed();
    }
    /** A full nearby chest must not mask another storage that can accept the cargo. */
    @GameTest(template = EMPTY)
    public static void stashSkipsFullStorage(GameTestHelper helper) throws Exception {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        a.makeGuard(null, helper.absolutePos(STATION), RuinAndroid.MODE_GUARD, 30);
        a.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2))));
        a.inventory().setItem(RuinAndroid.CARRY_START, new ItemStack(Items.STICK, 12));
        BlockPos full = new BlockPos(3, 1, 2), empty = new BlockPos(6, 1, 2);
        helper.setBlock(full, net.minecraft.world.level.block.Blocks.CHEST);
        helper.setBlock(empty, net.minecraft.world.level.block.Blocks.CHEST);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, full);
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

    /** Loot functions may return one stack whose count exceeds its item stack limit. */
    @GameTest(template = EMPTY)
    public static void miningCapacitySplitsOversizedLoot(GameTestHelper helper) throws Exception {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        for (int i = 0; i < 4; i++) a.inventory().setItem(RuinAndroid.CARRY_START + i, new ItemStack(Items.DIRT, 64));
        helper.assertTrue(a.fitsInCarry(List.of(new ItemStack(Items.COBBLESTONE, 64))), "One stack should fit");
        helper.assertFalse(a.fitsInCarry(List.of(new ItemStack(Items.COBBLESTONE, 128))), "Oversized loot was counted as one slot");
        a.inventory().setItem(RuinAndroid.CARRY_START + 3, ItemStack.EMPTY);
        helper.assertTrue(a.fitsInCarry(List.of(new ItemStack(Items.COBBLESTONE, 128))), "Two stacks should fit in two slots");
        a.discard();
        helper.succeed();
    }

    /** Supply ports route cargo to adjacent storage instead of exposing their own inventory. */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void androidStashesViaSupplyPort(GameTestHelper helper) throws Exception {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        a.makeGuard(null, helper.absolutePos(STATION), RuinAndroid.MODE_GUARD, 30);
        a.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 1, 2))));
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
            net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, box);
            helper.assertTrue(chest.getItem(0).is(Items.STICK) && chest.getItem(0).getCount() == 12, "Cargo did not arrive via supply port");
            helper.assertTrue(a.inventory().getItem(RuinAndroid.CARRY_START).isEmpty(), "Stashed cargo remained in inventory");
            a.discard();
        });
    }

    /**
     * 技の光が本体から離れて届く個体は、技の間だけ描画の箱が広がる（本体が画面の外でも、画面に入った技の光が描かれる）。
     * 斬撃の軌跡・鞭と叩きつけの衝撃波・突き・斧の衝撃波の先まで入り、ふだんは広がらない。
     */
    @GameTest(template = EMPTY)
    public static void attackEffectsWidenTheRenderBox(GameTestHelper helper) throws ReflectiveOperationException {
        var level = helper.getLevel();
        java.lang.reflect.Method setState = io.github.genichimaruo.singulo.android.RuinAndroid.class.getDeclaredMethod("setState", int.class);
        setState.setAccessible(true);
        record Move(net.minecraft.world.entity.EntityType<? extends io.github.genichimaruo.singulo.android.RuinAndroid> type, int state, double reach) {}
        for (Move m : List.of(
                new Move(SinguloEntities.BLADE_ANDROID.get(), BladeAndroid.STATE_SLASH, 4),
                new Move(SinguloEntities.WHIP_ANDROID.get(), io.github.genichimaruo.singulo.android.WhipAndroid.STATE_SLAM, io.github.genichimaruo.singulo.android.WhipAndroid.WAVE_RANGE),
                new Move(SinguloEntities.SABER_ANDROID.get(), io.github.genichimaruo.singulo.android.SaberAndroid.STATE_THRUST, io.github.genichimaruo.singulo.android.SaberAndroid.THRUST_REACH),
                new Move(SinguloEntities.AXE_ANDROID.get(), io.github.genichimaruo.singulo.android.AxeAndroid.STATE_SLAM, io.github.genichimaruo.singulo.android.AxeAndroid.SHOCKWAVE_LENGTH))) {
            var a = m.type().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
            a.snapTo(100.5, 64, 100.5, 0, 0);
            var far = new net.minecraft.world.phys.Vec3(100.5 + m.reach(), 65, 100.5);
            helper.assertFalse(a.getBoundingBoxForCulling().contains(far), m.type().getDescriptionId() + ": ふだんから描画の箱が広い");
            setState.invoke(a, m.state());
            helper.assertTrue(a.getBoundingBoxForCulling().contains(far), m.type().getDescriptionId() + ": 技の先まで描画の箱が届かない");
            a.discard();
        }
        helper.succeed();
    }

    /** 測量メガネの掛ける高さは範囲に収まり、絵の切り替えの値になる（装飾のメガネは androidWearsSixAccessoriesAtOnce）。 */
    @GameTest(template = EMPTY)
    public static void surveyGlassesKeepTheirHeight(GameTestHelper helper) {
        ItemStack survey = new ItemStack(item("survey_glasses"));
        helper.assertTrue(io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.height(survey) == 0, "新しいメガネの高さが0でない");
        io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.setHeight(survey, 3);
        helper.assertTrue(io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.height(survey) == 3, "高さが残らない");
        io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.setHeight(survey, 99);
        helper.assertTrue(io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.height(survey)
                == io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.MAX_HEIGHT, "高さが上限に収まらない");
        helper.assertTrue(io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.heightPredicate(survey) == 1F, "上限の絵の値が1でない");
        io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.setHeight(survey, 0);
        helper.assertTrue(survey.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA) == null
                || !survey.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA).copyTag().contains("glasses_height"),
                "高さ0のメガネに値が残り、高さ0の新品と重ならない");
        helper.succeed();
    }

    /**
     * 組立ステーションは電力がある間、作業台や資材口などはアンドロイドが使っている間だけ、正面の顔が目を開ける（LIT）。
     * 作業台などは電力を使わない（電源を隣に置いても目を開けない）。使われなくなると、しばらくして目を閉じる。
     */
    @GameTest(template = EMPTY, timeoutTicks = 160)
    public static void androidBlocksOpenEyesWhenUsed(GameTestHelper helper) {
        var lit = io.github.genichimaruo.singulo.machine.AbstractMachineBlock.LIT;
        var used = java.util.List.of(SinguloBlocks.ANDROID_SUPPLY_PORT.get(), SinguloBlocks.ANDROID_WORKBENCH.get(),
                SinguloBlocks.ANDROID_WORK_CONSOLE.get(), SinguloBlocks.ANDROID_DELIVERY_PORT.get(), SinguloBlocks.ANDROID_RECIPE_RACK.get());
        for (int i = 0; i < used.size(); i++) {
            helper.setBlock(new BlockPos(1 + i, 1, 1), used.get(i));
            helper.setBlock(new BlockPos(1 + i, 1, 2), SinguloBlocks.CREATIVE_ENERGY_SOURCE.get());
        }
        BlockPos station = new BlockPos(1, 1, 4), plain = new BlockPos(3, 1, 4);
        helper.setBlock(station, SinguloBlocks.ANDROID_STATION.get());
        helper.setBlock(station.south(), SinguloBlocks.CREATIVE_ENERGY_SOURCE.get());
        helper.setBlock(plain, SinguloBlocks.ANDROID_STATION.get());
        helper.runAtTickTime(20, () -> {
            for (int i = 0; i < used.size(); i++) {
                helper.assertFalse(helper.getBlockState(new BlockPos(1 + i, 1, 1)).getValue(lit), "使われていないのに目を開けている: " + used.get(i));
                helper.assertTrue(helper.getLevel().getCapability(net.neoforged.neoforge.capabilities.Capabilities.Energy.BLOCK,
                        helper.absolutePos(new BlockPos(1 + i, 1, 1)), null) == null, "電力を受け取る: " + used.get(i));
                io.github.genichimaruo.singulo.android.work.AndroidEyes.wake(helper.getLevel(), helper.absolutePos(new BlockPos(1 + i, 1, 1)));
            }
            helper.assertTrue(helper.getBlockState(station).getValue(lit), "電力があるのにステーションが目を閉じている");
            helper.assertFalse(helper.getBlockState(plain).getValue(lit), "電力がないのにステーションが目を開けている");
        });
        helper.runAtTickTime(30, () -> {
            for (int i = 0; i < used.size(); i++) {
                helper.assertTrue(helper.getBlockState(new BlockPos(1 + i, 1, 1)).getValue(lit), "使われたのに目を開けない: " + used.get(i));
            }
        });
        helper.runAtTickTime(20 + io.github.genichimaruo.singulo.android.work.AndroidEyes.AWAKE + 10, () -> {
            for (int i = 0; i < used.size(); i++) {
                helper.assertFalse(helper.getBlockState(new BlockPos(1 + i, 1, 1)).getValue(lit), "使われなくなっても目を開けている: " + used.get(i));
            }
            helper.succeed();
        });
    }

    /** Actual AI crafts and delivers 4096 items while the destination is emptied as a hopper would. */
    @GameTest(template = EMPTY, timeoutTicks = 18000, batch = "scaling_delivery")
    public static void fourThousandPlanksCraftAndDeliverExactly(GameTestHelper helper) {
        floor(helper);
        var console = workshop(helper, 64);
        var level = helper.getLevel();
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        for (int i = 0; i < 16; i++) chest.setItem(i, new ItemStack(net.minecraft.world.item.Items.OAK_LOG, 64));
        helper.setBlock(TABLE, SinguloBlocks.QUANTUM_ANDROID_WORKBENCH.get());
        var rack = (io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, RACK);
        ItemStack loc = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(loc, level, helper.absolutePos(TABLE),
                SinguloBlocks.QUANTUM_ANDROID_WORKBENCH.get());
        rack.items().setStackInSlot(0, loc);
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS),
                4096, List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        if (error != null) {
            var planks = new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS);
            var actor = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(
                    console.owner() == null ? java.util.UUID.nameUUIDFromBytes(new byte[0]) : console.owner(), "[Singulo]"));
            var chestPos = helper.absolutePos(CHEST);
            helper.assertTrue(false, "Bulk order was rejected: " + error + "; links=" + console.links()
                    + "; shielded chest=" + io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity.locked(level, chestPos, actor)
                    + "; chest capability=" + (level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.Item.BLOCK,
                            chestPos, net.minecraft.core.Direction.NORTH) != null)
                    + "; planks recipe=" + console.recipes().stream().anyMatch(e -> e.recipe().output().is(planks.getItem()))
                    + "; linked stock=" + console.stock()
                    + "; chest logs=" + countIn(helper, CHEST, net.minecraft.world.item.Items.OAK_LOG)
                    + "; fixture chunks loaded=" + List.of(CONSOLE, SUPPLY, CHEST, DELIVERY, RACK, TABLE).stream()
                    .map(p -> level.isLoaded(helper.absolutePos(p))).toList());
        }
        var port = (io.github.genichimaruo.singulo.android.work.DeliveryPortBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, DELIVERY);
        int[] delivered = {0};
        boolean[] buffered = {false};
        var bench = (io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, TABLE);
        helper.onEachTick(() -> {
            buffered[0] |= !bench.bufferEmpty();
            for (int slot = 0; slot < port.handler().getSlots(); slot++) {
                ItemStack result = port.handler().extractItem(slot, 64, false);
                helper.assertTrue(result.isEmpty() || result.is(net.minecraft.world.item.Items.OAK_PLANKS), "Unexpected delivery");
                delivered[0] += result.getCount();
            }
            helper.assertTrue(delivered[0] <= 4096, "Bulk delivery duplicated output");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered[0] == 4096 && console.orders().isEmpty(),
                    "Bulk job incomplete: delivered=" + delivered[0] + " orders=" + console.orders().size() + " activity=" + a.activity());
            helper.assertTrue(buffered[0] && bench.bufferEmpty(), "Workbench storage was not used and drained");
            helper.assertTrue(chest.isEmpty(), "Bulk job left reserved raw materials behind");
            helper.assertTrue(level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new AABB(helper.absolutePos(TABLE)).inflate(8)).isEmpty(), "Bulk crafting dropped inventory overflow");
            a.discard();
        });
    }

    /** Full carry and full bench must not consume ingredients or drop products; freeing storage resumes crafting. */
    @GameTest(template = EMPTY)
    public static void workbenchCraftIsAtomicWhenStorageFills(GameTestHelper helper) throws Exception {
        var console = workshop(helper, 0);
        helper.setBlock(TABLE, SinguloBlocks.ANDROID_WORKBENCH.get());
        var bench = (io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, TABLE);
        BladeAndroid a = worker(helper, false);
        a.setNoAi(true);
        for (int slot : a.carrySlots()) a.inventory().setItem(slot, new ItemStack(net.minecraft.world.item.Items.DIRT, 64));
        int input = a.carrySlots()[0];
        a.inventory().setItem(input, new ItemStack(net.minecraft.world.item.Items.OAK_LOG, 64));
        for (int slot = 0; slot < bench.buffer().getSlots(); slot++) bench.buffer().setStackInSlot(slot, new ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
        var grid = new java.util.ArrayList<ItemStack>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        grid.set(0, new ItemStack(net.minecraft.world.item.Items.OAK_LOG));
        var recipe = new io.github.genichimaruo.singulo.android.work.RecipeData(grid, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 4));
        var order = new io.github.genichimaruo.singulo.android.work.WorkOrder(900, recipe.output(), 4, null);
        console.orders().add(order);
        var job = new io.github.genichimaruo.singulo.android.work.WorkJob(
                io.github.genichimaruo.singulo.android.work.WorkJob.Type.CRAFT, 900, 1, 0, List.of(), List.of(), true);
        Class<?> type = Class.forName("io.github.genichimaruo.singulo.android.AndroidWorkGoal");
        var constructor = type.getDeclaredConstructor(RuinAndroid.class); constructor.setAccessible(true);
        var goal = constructor.newInstance(a);
        var craft = type.getDeclaredMethod("craftOnce", net.minecraft.server.level.ServerLevel.class,
                io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity.class,
                io.github.genichimaruo.singulo.android.work.WorkJob.class, BlockPos.class,
                io.github.genichimaruo.singulo.android.work.RecipeData.class);
        craft.setAccessible(true);
        helper.assertFalse((Boolean) craft.invoke(goal, helper.getLevel(), console, job, helper.absolutePos(TABLE), recipe), "Craft succeeded without output space");
        helper.assertTrue(a.inventory().getItem(input).getCount() == 64 && order.held.isEmpty(), "Full storage consumed materials or created a reservation");
        bench.buffer().setStackInSlot(0, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 60));
        helper.assertTrue((Boolean) craft.invoke(goal, helper.getLevel(), console, job, helper.absolutePos(TABLE), recipe), "Craft did not resume into a partial stack");
        helper.assertTrue(a.inventory().getItem(input).getCount() == 63 && bench.buffer().getStackInSlot(0).getCount() == 64,
                "Craft did not conserve materials and output");
        helper.assertTrue(order.held(helper.absolutePos(TABLE), recipe.output()) == 4, "Craft claimed someone else's stored products");
        helper.assertTrue(helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new AABB(helper.absolutePos(TABLE)).inflate(8)).isEmpty(), "Craft overflow dropped an item");
        a.discard(); helper.succeed();
    }

    /** Products and crafting remainders are checked together, including alternate ingredient cards. */
    @GameTest(template = EMPTY)
    public static void workbenchReservesSpaceForEveryReturnedBottle(GameTestHelper helper) throws Exception {
        var console = workshop(helper, 0);
        helper.setBlock(TABLE, SinguloBlocks.ANDROID_WORKBENCH.get());
        var bench = (io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, TABLE);
        BladeAndroid a = worker(helper, false); a.setNoAi(true);
        var grid = new java.util.ArrayList<ItemStack>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        for (int i : new int[] {0, 1, 3, 4}) grid.set(i, new ItemStack(net.minecraft.world.item.Items.HONEY_BOTTLE));
        Class<?> type = Class.forName("io.github.genichimaruo.singulo.android.AndroidWorkGoal");
        var constructor = type.getDeclaredConstructor(RuinAndroid.class); constructor.setAccessible(true);
        var goal = constructor.newInstance(a);
        var craft = type.getDeclaredMethod("craftOnce", net.minecraft.server.level.ServerLevel.class,
                io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity.class,
                io.github.genichimaruo.singulo.android.work.WorkJob.class, BlockPos.class,
                io.github.genichimaruo.singulo.android.work.RecipeData.class); craft.setAccessible(true);
        var job = new io.github.genichimaruo.singulo.android.work.WorkJob(
                io.github.genichimaruo.singulo.android.work.WorkJob.Type.CRAFT, 901, 1, 0, List.of(), List.of(), true);
        for (boolean variants : new boolean[] {false, true}) {
            for (int slot : a.carrySlots()) a.inventory().setItem(slot, new ItemStack(net.minecraft.world.item.Items.DIRT, 64));
            int input = a.carrySlots()[0];
            a.inventory().setItem(input, new ItemStack(net.minecraft.world.item.Items.HONEY_BOTTLE, 16));
            for (int slot = 0; slot < bench.buffer().getSlots(); slot++) bench.buffer().setStackInSlot(slot, new ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
            bench.buffer().setStackInSlot(0, ItemStack.EMPTY);
            var alts = new java.util.ArrayList<String>(java.util.Collections.nCopies(9, ""));
            if (variants) for (int n : new int[] {0, 1, 3, 4}) alts.set(n,
                    io.github.genichimaruo.singulo.android.work.ItemCount.key(net.minecraft.world.item.crafting.Ingredient.of(net.minecraft.world.item.Items.HONEY_BOTTLE)));
            var recipe = io.github.genichimaruo.singulo.android.work.RecipeData.crafting(grid,
                    new ItemStack(net.minecraft.world.item.Items.HONEY_BLOCK), alts);
            helper.assertFalse((Boolean) craft.invoke(goal, helper.getLevel(), console, job, helper.absolutePos(TABLE), recipe), "Returned bottles overflowed storage");
            helper.assertTrue(a.inventory().getItem(input).getCount() == 16 && bench.buffer().getStackInSlot(0).isEmpty(), "Rejected craft changed inventory");
            bench.buffer().setStackInSlot(1, ItemStack.EMPTY);
            helper.assertTrue((Boolean) craft.invoke(goal, helper.getLevel(), console, job, helper.absolutePos(TABLE), recipe), "Craft did not resume with remainder space");
            helper.assertTrue(a.inventory().getItem(input).getCount() == 12
                    && bench.buffer().getStackInSlot(0).is(net.minecraft.world.item.Items.HONEY_BLOCK)
                    && bench.buffer().getStackInSlot(1).is(net.minecraft.world.item.Items.GLASS_BOTTLE)
                    && bench.buffer().getStackInSlot(1).getCount() == 4, "Products or returned bottles were lost");
        }
        a.discard(); helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void partialWorkbenchBatchIsCountedOnlyOnce(GameTestHelper helper) {
        var console = workshop(helper, 64);
        BladeAndroid a = worker(helper, false); a.setNoAi(true);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS),
                256, List.of(a.getUUID()), null);
        helper.assertTrue(error == null, "Could not start partial-batch fixture");
        var job = console.requestJob(a);
        var order = console.orders().getFirst();
        helper.assertTrue(job.type() == io.github.genichimaruo.singulo.android.work.WorkJob.Type.CRAFT, "No crafting lease");
        console.completePartialCraft(job, 0, 5);
        console.completePartialCraft(job, 0, 5);
        helper.assertTrue(order.steps.getFirst().done == 5 && order.steps.getFirst().inProgress == 0
                && order.steps.getFirst().remaining() == order.steps.getFirst().total - 5, "Partial completion duplicated progress or kept the lease");
        a.discard(); helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void workbenchBufferExpandsBatchWithoutExpandingCarry(GameTestHelper helper) {
        var console = workshop(helper, 64);
        helper.setBlock(TABLE, SinguloBlocks.ANDROID_WORKBENCH.get());
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        for (int i = 0; i < 5; i++) chest.setItem(i, new ItemStack(net.minecraft.world.item.Items.OAK_LOG, 64));
        BladeAndroid a = worker(helper, false); a.setNoAi(true);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS),
                1280, List.of(a.getUUID()), null);
        helper.assertTrue(error == null, "Could not plan buffered crafting");
        var job = console.requestJob(a);
        helper.assertTrue(a.carryCapacity() == 5 && job.batch().size() == 1 && job.batch().getFirst().crafts() == 320,
                "Workbench storage did not expand the batch while retaining five carry slots: " + job);
        helper.assertTrue(job.fetch().size() == 1 && job.fetch().getFirst().count == 320, "Material pickup exceeds carry capacity");
        a.discard(); helper.succeed();
    }
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "android_drone_crafting")
    public static void androidCraftsFromDroneArrivalsWithoutStealingCargo(GameTestHelper helper) {
        var console = workshop(helper, 0);
        helper.setBlock(CHEST, SinguloBlocks.DRONE_PORT.get());
        io.github.genichimaruo.singulo.drone.DronePortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, CHEST);
        port.items().setStackInSlot(io.github.genichimaruo.singulo.drone.DronePortBlockEntity.SLOT_RECEIVE,
                new ItemStack(net.minecraft.world.item.Items.OAK_LOG, 2));
        port.items().setStackInSlot(io.github.genichimaruo.singulo.drone.DronePortBlockEntity.SLOT_CARGO,
                new ItemStack(net.minecraft.world.item.Items.OAK_LOG, 64));
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper),
                new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS), 8, List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "Could not plan crafting from drone arrivals");
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.OAK_PLANKS) == 8, "Arrivals did not become delivered products");
            helper.assertTrue(port.items().getStackInSlot(io.github.genichimaruo.singulo.drone.DronePortBlockEntity.SLOT_CARGO).getCount() == 64,
                    "Android consumed outbound cargo");
            a.discard();
        });
    }


    @GameTest(template = EMPTY)
    public static void externalBackpackStoresAndSuppliesWorkCargo(GameTestHelper helper) {
        BladeAndroid android = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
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


    @GameTest(template = EMPTY, timeoutTicks = 240)
    public static void interceptGuardReturnsFromAdjacentPlatform(GameTestHelper helper) {
        floor(helper);
        station(helper, 1);
        Vec3 dock = Vec3.atBottomCenterOf(helper.absolutePos(STATION).above());
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 30, () -> {
            RuinAndroid guard = androids(helper).getFirst();
            helper.setBlock(STATION.east(), net.minecraft.world.level.block.Blocks.STONE);
            guard.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(STATION.east().above())));
            guard.setDeltaMovement(Vec3.ZERO);
            guard.getNavigation().stop();
            helper.runAfterDelay(90, () -> {
                helper.assertTrue(guard.position().distanceToSqr(dock) < 0.1 && guard.onGround(),
                        "迎撃待機中の護衛が台の上に戻らない: " + guard.position().subtract(dock));
                guard.discard();
                helper.succeed();
            });
        });
    }


    @GameTest(template = EMPTY, timeoutTicks = 1300)
    public static void interceptGuardsPassInNarrowAisle(GameTestHelper helper) {
        floor(helper);
        BlockPos other = STATION.east(4);
        station(helper, 1);
        station(helper, other, 1);
        for (int z : new int[]{STATION.getZ() - 1, STATION.getZ() + 1}) {
            for (BlockPos p : BlockPos.betweenClosed(0, 1, z, 7, 4, z)) {
                helper.setBlock(p, net.minecraft.world.level.block.Blocks.STONE);
            }
        }
        BlockPos first = helper.absolutePos(STATION), second = helper.absolutePos(other);
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 30, () -> {
            RuinAndroid a = androids(helper).getFirst();
            RuinAndroid b = helper.getLevel().getEntitiesOfClass(RuinAndroid.class, new AABB(second).inflate(3),
                    peer -> second.equals(peer.home())).getFirst();
            a.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(other.west())));
            b.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(STATION.east())));
            // 低速では正面からの押し返しが歩く速度に勝つ。
            for (RuinAndroid guard : List.of(a, b)) {
                guard.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0.08);
            }
            a.setDeltaMovement(Vec3.ZERO);
            b.setDeltaMovement(Vec3.ZERO);
            helper.succeedWhen(() -> {
                helper.assertTrue(a.blockPosition().equals(first.above()) && b.blockPosition().equals(second.above()),
                        "狭い通路ですれ違って各自の台に戻れない: " + a.position() + ", " + b.position());
                a.discard();
                b.discard();
            });
        });
    }


    @GameTest(template = EMPTY, timeoutTicks = 360)
    public static void returningGuardWalksAroundStationaryAlly(GameTestHelper helper) {
        floor(helper);
        station(helper, 1);
        Vec3 dock = Vec3.atBottomCenterOf(helper.absolutePos(STATION).above());
        Vec3 middle = Vec3.atBottomCenterOf(helper.absolutePos(STATION.east(2)));
        Vec3 sideways = Vec3.atBottomCenterOf(helper.absolutePos(STATION.east(2).south())).subtract(middle);
        RuinAndroid obstacle = worker(helper, false);
        obstacle.setNoAi(true);
        obstacle.snapTo(middle);
        RuinAndroid[] walker = {null};
        boolean[] detoured = {false};
        helper.onEachTick(() -> {
            if (walker[0] != null && Math.abs(walker[0].position().subtract(middle).dot(sideways)) > 0.5) detoured[0] = true;
        });
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 30, () -> {
            RuinAndroid guard = androids(helper).getFirst();
            guard.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(STATION.east(4))));
            walker[0] = guard;
            helper.succeedWhen(() -> {
                helper.assertTrue(detoured[0] && guard.position().distanceToSqr(dock) < 0.1,
                        "止まった仲間の横を回って帰還しない");
                helper.assertTrue(obstacle.position().distanceToSqr(middle) < 0.01, "止まった仲間が押し出された");
                guard.discard();
                obstacle.discard();
            });
        });
    }


    @GameTest(template = EMPTY)
    public static void stockOnlyDeliveryRecruitsWorkerWithAnEmptySlot(GameTestHelper helper) {
        var console = workshop(helper, 1);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var full = worker(helper, false);
        var free = worker(helper, false);
        full.snapTo(Vec3.atCenterOf(console.getBlockPos()));
        for (int slot : full.carrySlots()) full.inventory().setItem(slot, new ItemStack(Items.DIRT, 64));
        var target = new ItemStack(Items.OAK_LOG);
        var port = helper.absolutePos(DELIVERY);
        var view = WorkConsoleView.plan(console, console.preview(player, target, 1, false), helper.getLevel().registryAccess());
        helper.assertTrue(full.freeCarry() == 0 && view.getIntOr("steps", 0) == 0
                && view.getListOrEmpty("requirements").getCompoundOrEmpty(0).getIntOr("slots", 0) == 1,
                "A stock-only physical delivery must require one item slot");
        helper.assertTrue(console.start(player, target, 1, List.of(full.getUUID()), false, port) != null,
                "An android with no free slots took a stock delivery");
        helper.assertTrue(console.start(player, target, 1, List.of(full.getUUID(), free.getUUID()), true, port) == null
                && console.orders().getFirst().workers.equals(java.util.Set.of(free.getUUID())), "The only capable courier was not chosen");
        full.discard();
        free.discard();
        helper.succeed();
    }


    @GameTest(template = EMPTY)
    public static void workCrewCoversSeparateStepsButCannotSplitOneStep(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var reg = helper.getLevel().registryAccess();
        var miner = worker(helper, true);
        var feller = worker(helper, false);
        feller.inventory().setItem(RuinAndroid.SLOT_FELLING, new ItemStack(item("android_felling_upgrade")));
        var ids = List.of(miner.getUUID(), feller.getUUID());
        var cobble = new ItemStack(Items.COBBLESTONE);
        var target = new ItemStack(Items.OAK_LOG);
        var pos = helper.absolutePos(TABLE);
        var mine = new ProcedureStep(ProcedureStep.MINE, pos, pos, ItemStack.EMPTY);
        var fell = new ProcedureStep(ProcedureStep.FELL, pos, pos, ItemStack.EMPTY);
        var insert = new ProcedureStep(ProcedureStep.INSERT, pos, null, cobble);
        RecipeRackBlockEntity rack = helper.getBlockEntity(RACK, RecipeRackBlockEntity.class);
        int cardSlot = RecipeRackBlockEntity.COLS * 3 + 1;
        procedureCard(helper, List.of(mine), cobble);
        rack.items().setStackInSlot(cardSlot + 1, rack.items().extractItem(cardSlot, 1, false));
        procedureCard(helper, List.of(insert, fell), target);

        var plan = WorkConsoleView.plan(console, console.preview(player, target, 1, true), reg);
        var view = WorkConsoleView.build(console, player, plan);
        var workers = view.getListOrEmpty("androids").stream().map(t -> (CompoundTag) t)
                .filter(t -> ids.contains(t.read("id", net.minecraft.core.UUIDUtil.CODEC).orElse(null))).map(WorkCapacity::load).toList();
        var steps = plan.getListOrEmpty("requirements").stream()
                .map(t -> WorkCapacity.load((CompoundTag) t)).toList();
        helper.assertTrue(workers.size() == 2 && steps.size() == 2 && WorkCapacity.coversSteps(workers, steps)
                && workers.stream().noneMatch(w -> WorkCapacity.coversSteps(List.of(w), steps)), "Preview lost the division of work");
        helper.assertTrue(console.start(player, target, 1, ids, true, pos, true) == null
                && console.orders().getFirst().workers.containsAll(ids), "Automatic recruitment dropped a required specialist");
        console.cancel(console.orders().getFirst().id, null);

        procedureCard(helper, List.of(mine, fell), target);
        var combined = WorkConsoleView.plan(console, console.preview(player, target, 1, true), reg)
                .getListOrEmpty("requirements");
        helper.assertTrue(combined.size() == 1 && !WorkCapacity.coversSteps(workers, List.of(WorkCapacity.load(combined.getCompoundOrEmpty(0))))
                && console.start(player, target, 1, ids, false, pos, true) != null, "Two workers split a single procedure");
        feller.inventory().setItem(RuinAndroid.SLOT_MINING, new ItemStack(item("android_mining_upgrade")));
        helper.assertTrue(console.start(player, target, 1, List.of(feller.getUUID()), false, pos, true) == null,
                "One worker with both upgrades could not take the combined procedure");
        miner.discard();
        feller.discard();
        helper.succeed();
    }


    @GameTest(template = EMPTY)
    public static void invalidWorkCursorReleasesSavedJob(GameTestHelper helper) {
        var android = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        android.assignWork(helper.absolutePos(CONSOLE), 1);
        android.inventory().setItem(RuinAndroid.CARRY_START, new ItemStack(Items.OAK_LOG, 2));
        var grid = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        grid.set(0, new ItemStack(Items.OAK_LOG));
        var recipe = new RecipeData(grid, new ItemStack(Items.OAK_PLANKS, 4));
        var batch = new WorkJob.Batch(0, 1, helper.absolutePos(CONSOLE), recipe);
        var job = new WorkJob(WorkJob.Type.CRAFT, 1, 1, 1, List.of(), List.of(batch), true);
        var saved = android.saveWorkState();
        saved.put("job", job.save(helper.getLevel().registryAccess()));
        for (String index : List.of("batch", "procedure")) {
            var broken = saved.copy();
            broken.putInt(index, -1);
            android.restoreWorkState(broken);
            helper.assertFalse(android.saveWorkState().contains("job"), "Retained job with invalid " + index);
            helper.assertTrue(android.inventory().getItem(RuinAndroid.CARRY_START).getCount() == 2, "Lost carried inputs");
        }
        saved.putInt("batch", 1);
        android.restoreWorkState(saved);
        helper.assertTrue(android.saveWorkState().contains("job"), "Valid end-of-batch checkpoint was discarded");
        android.discard();
        helper.succeed();
    }


    @GameTest(template = EMPTY)
    public static void workTankSnapshotReplacesSavedTanks(GameTestHelper helper) {
        BladeAndroid android = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        android.inventory().setItem(RuinAndroid.SLOT_TANK, new ItemStack(item("android_tank_upgrade")));
        android.assignWork(helper.absolutePos(CONSOLE), 1);
        var water = new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1000);
        var lava = new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.LAVA, 500);
        android.fillTanks(water, false);
        android.fillTanks(lava, false);
        CompoundTag saved = io.github.genichimaruo.singulo.test.harness.TestNbt.save(android);
        CompoundTag chemical = saved.getListOrEmpty("chem_tanks").getCompoundOrEmpty(1);
        chemical.putString("id", "mekanism:oxygen");
        chemical.putLong("amount", 725);

        CompoundTag work = saved.getCompoundOrEmpty("work_state");
        saved.remove("work_state");
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(android, saved);
        helper.assertTrue(android.tankAmount(water) == 1000 && android.tankAmount(lava) == 500
                && android.chemAmount("mekanism:oxygen") == 725, "作業スナップショットがないセーブからタンクを復元できない");

        work.getListOrEmpty("tanks").remove(1);
        work.remove("chem_tanks");
        saved.put("work_state", work);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(android, saved);
        helper.assertTrue(android.tankAmount(water) == 1000 && android.tankAmount(lava) == 0
                && android.chemAmount("mekanism:oxygen") == 0, "作業スナップショットにないタンクに以前の中身が残った");
        android.discard();
        helper.succeed();
    }

}
