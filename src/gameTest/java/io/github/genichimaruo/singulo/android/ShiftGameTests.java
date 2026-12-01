package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.ruin.NineTails;
import io.github.genichimaruo.singulo.ruin.RuinCacheBlockEntity;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/** 換装型アンドロイド「ルナール」（0.24.0）: 型の扱い・強み・3つの道具の技・大技「三変」・設計メモリの入手。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ShiftGameTests {
    private static final String HUGE = "huge";

    private ShiftGameTests() {}

    private static void floor(GameTestHelper helper) {
        for (BlockPos p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) {
            helper.setBlock(p, Blocks.STONE);
        }
    }

    /** 動かない的（倒れにくいハスク）。 */
    private static Zombie dummy(GameTestHelper helper, BlockPos at) {
        Zombie z = helper.spawn(EntityType.HUSK, at);
        z.setNoAi(true);
        z.setPersistenceRequired();
        z.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
        z.setHealth(200);
        z.getAttribute(Attributes.ARMOR).setBaseValue(0);
        return z;
    }

    /** 南（+Z）を向いた、動かない換装型。 */
    private static ShiftAndroid shift(GameTestHelper helper, BlockPos at) {
        ShiftAndroid s = SinguloEntities.SHIFT_ANDROID.get().create(helper.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        s.setNoAi(true);
        s.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(at)), 0, 0);
        s.yBodyRot = 0;
        helper.getLevel().addFreshEntity(s);
        return s;
    }

    /**
     * 換装型は遺構の印刷台にも研究所にも出ない（保管庫と覚醒した九尾から）。隠し型なので、スポーンエッグと設計メモリは
     * 一覧に出さない。メモリの名前は紫。珍しい型の強み（バックパック内蔵・満タン1.5倍・作業1.5倍速）を持つ。
     */
    @GameTest(template = "empty")
    public static void shiftKindAndStrengths(GameTestHelper helper) {
        helper.assertFalse(Set.of(AndroidKind.ruinKinds()).contains(AndroidKind.SHIFT), "換装型が遺構の印刷台の型に入っている");
        helper.assertFalse(Set.of(AndroidKind.prototypes()).contains(AndroidKind.SHIFT), "換装型が研究所の試作機の型に入っている");
        for (String id : Set.of("shift_android_spawn_egg", AndroidKind.SHIFT.memoryId())) {
            helper.assertTrue(BuiltInRegistries.ITEM.getValue(Singulo.id(id)) != Items.AIR, "アイテムが登録されていない: " + id);
            helper.assertTrue(SinguloItems.HIDDEN.contains(id), "一覧に出さないアイテムに入っていない: " + id);
        }
        ItemStack memory = new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id(AndroidKind.SHIFT.memoryId())));
        helper.assertTrue(memory.getRarity() == Rarity.EPIC, "設計メモリの名前が紫（エピック）でない");
        helper.assertTrue(AndroidStationBlockEntity.memoryKind(memory) == AndroidKind.SHIFT, "組立ステーションが換装型と認識しない");
        ShiftAndroid s = shift(helper, new BlockPos(2, 1, 2));
        // The curled tail remains visible at the screen edge, including while a weapon folds back into it.
        Vec3 plume = s.position().add(0, 1, -1.2);
        helper.assertTrue(s.getBoundingBoxForCulling().contains(plume) && !s.getBoundingBox().contains(plume),
                "尾の表示範囲と機体の当たり判定が正しくない");
        RuinAndroid blade = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        helper.assertTrue(s.builtInPack(), "バックパックを内蔵していない");
        helper.assertTrue(s.maxCharge() * 2 == blade.maxCharge() * 3, "充電の満タンが1.5倍でない");
        helper.assertTrue(s.workTicks(30) == 20, "作業が1.5倍速でない");
        s.discard();
        helper.succeed();
    }

    /** 間合いで道具を選ぶ: 近いと刃、中くらいで槍、遠いと砲。道具は保存して読み込み直しても残る。 */
    @GameTest(template = "empty")
    public static void formFollowsRange(GameTestHelper helper) {
        helper.assertTrue(ShiftAndroid.formFor(2) == ShiftAndroid.FORM_BLADE, "近くで刃を選ばない");
        helper.assertTrue(ShiftAndroid.formFor(5) == ShiftAndroid.FORM_LANCE, "中くらいで槍を選ばない");
        helper.assertTrue(ShiftAndroid.formFor(10) == ShiftAndroid.FORM_CANNON, "遠くで砲を選ばない");
        ShiftAndroid s = SinguloEntities.SHIFT_ANDROID.get().create(helper.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        s.setForm(ShiftAndroid.FORM_CANNON);
        var tag = new net.minecraft.nbt.CompoundTag();
        io.github.genichimaruo.singulo.test.harness.TestNbt.save(s, tag);
        ShiftAndroid copy = SinguloEntities.SHIFT_ANDROID.get().create(helper.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(copy, tag);
        helper.assertTrue(copy.form() == ShiftAndroid.FORM_CANNON, "読み込み直すと道具が戻った");
        helper.succeed();
    }

    /** 刃: 前の広い扇（前と横）に当たり、真後ろには当たらない。 */
    @GameTest(template = HUGE, batch = "shift_moves")
    public static void slashSweepsTheFront(GameTestHelper helper) {
        floor(helper);
        ShiftAndroid s = shift(helper, new BlockPos(7, 1, 5));
        Zombie front = dummy(helper, new BlockPos(7, 1, 7));
        Zombie side = dummy(helper, new BlockPos(9, 1, 5));
        Zombie behind = dummy(helper, new BlockPos(7, 1, 2));
        helper.runAfterDelay(2, () -> {
            int hits = s.slash(ShiftAndroid.SLASH_DAMAGE);
            helper.assertTrue(front.getHealth() < 200 && side.getHealth() < 200, "前と横に当たらない");
            helper.assertTrue(behind.getHealth() == 200, "真後ろに当たった");
            helper.assertTrue(hits == 2, "当たった数が違う: " + hits);
            helper.succeed();
        });
    }

    /** 槍: 一直線の上の相手すべてを貫き、線から外れた相手と、壁の向こうには届かない。 */
    @GameTest(template = HUGE, batch = "shift_moves")
    public static void thrustPiercesALine(GameTestHelper helper) {
        floor(helper);
        ShiftAndroid s = shift(helper, new BlockPos(7, 1, 1));
        Zombie near = dummy(helper, new BlockPos(7, 1, 4));
        Zombie far = dummy(helper, new BlockPos(7, 1, 7));
        Zombie off = dummy(helper, new BlockPos(11, 1, 5));
        Zombie walled = dummy(helper, new BlockPos(4, 1, 7));
        for (int y = 1; y <= 3; y++) helper.setBlock(new BlockPos(5, y, 5), Blocks.STONE);
        helper.runAfterDelay(2, () -> {
            s.thrust(helper.getLevel(), far, ShiftAndroid.THRUST_DAMAGE);
            helper.assertTrue(near.getHealth() < 200 && far.getHealth() < 200, "線の上の相手を貫かない");
            helper.assertTrue(off.getHealth() == 200, "線から外れた相手に当たった");
            helper.assertTrue(s.lineFlash() > 0 && s.lineLance(), "槍の光の筋が出ない");
            s.thrust(helper.getLevel(), walled, ShiftAndroid.THRUST_DAMAGE);
            helper.assertTrue(walled.getHealth() == 200, "壁の向こうに届いた");
            helper.succeed();
        });
    }

    /** 砲: 見えている相手に当たり、壁の向こうには当たらない。 */
    @GameTest(template = HUGE, batch = "shift_moves")
    public static void shotNeedsAClearLine(GameTestHelper helper) {
        floor(helper);
        ShiftAndroid s = shift(helper, new BlockPos(7, 1, 1));
        Zombie open = dummy(helper, new BlockPos(7, 1, 12));
        Zombie walled = dummy(helper, new BlockPos(2, 1, 12));
        for (int y = 1; y <= 4; y++) {
            for (int x = 2; x <= 4; x++) helper.setBlock(new BlockPos(x, y, 9), Blocks.STONE);
        }
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(s.shoot(helper.getLevel(), open, ShiftAndroid.SHOT_DAMAGE) && open.getHealth() < 200, "見えている相手に当たらない");
            helper.assertTrue(s.lineFlash() > 0 && !s.lineLance(), "砲の光の筋が出ない");
            helper.assertFalse(s.shoot(helper.getLevel(), walled, ShiftAndroid.SHOT_DAMAGE), "壁の向こうに当たった");
            helper.assertTrue(walled.getHealth() == 200, "壁の向こうの相手が傷ついた");
            helper.succeed();
        });
    }

    /** AI つきで、大技「三変」で刃 → 槍 → 砲と道具を変え、そのあと間合いに合わせて道具を変えて技を出す。 */
    @GameTest(template = HUGE, batch = "shift_ai", timeoutTicks = 400)
    public static void combatShiftsFormsAndReachesSanpen(GameTestHelper helper) {
        floor(helper);
        ShiftAndroid s = shift(helper, new BlockPos(7, 1, 2));
        Zombie a = dummy(helper, new BlockPos(7, 1, 7));
        s.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        s.setTarget(a);
        s.setNoAi(false);
        s.readyAllMovesForTest();
        boolean[] seen = new boolean[4];
        helper.onEachTick(() -> {
            if (s.state() == ShiftAndroid.STATE_SANPEN) {
                seen[0] = true;
                if (s.form() == ShiftAndroid.FORM_LANCE) seen[1] = true;
                if (s.form() == ShiftAndroid.FORM_CANNON) seen[2] = true;
            }
            if (seen[2] && s.state() == ShiftAndroid.STATE_SHIFT) seen[3] = true;
            if (s.getTarget() == null && a.isAlive()) s.setTarget(a);
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(seen[0] && seen[1] && seen[2], "三変で刃 → 槍 → 砲と変わらない"))
                .thenWaitUntil(() -> helper.assertTrue(seen[3], "三変のあと、間合いに合わせて道具を変えない"))
                .thenWaitUntil(() -> helper.assertTrue(s.state() != ShiftAndroid.STATE_SHIFT && ShiftAndroid.combat(s.state()),
                        "道具を変えたあと技に移らない"))
                .thenSucceed();
    }

    @GameTest(template = HUGE, batch = "shift_low_charge", timeoutTicks = 180)
    public static void approachesForTheLastAffordableSlash(GameTestHelper h) {
        floor(h);
        ShiftAndroid s = shift(h, new BlockPos(7, 1, 2));
        Zombie target = dummy(h, new BlockPos(7, 1, 7));
        s.setForm(ShiftAndroid.FORM_CANNON);
        s.setCharge(ShiftAndroid.COST_SLASH);
        s.readyAllMovesForTest();
        s.setTarget(target);
        s.setNoAi(false);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(target.getHealth() < 200 && s.form() == ShiftAndroid.FORM_BLADE,
                        "大技に足りないときも、接近して最後の一撃を当てる"))
                .thenWaitUntil(() -> h.assertTrue(!s.active(), "最後の一撃の後に充電へ移る"))
                .thenSucceed();
    }

    @GameTest(template = HUGE, batch = "shift_last_volley", timeoutTicks = 150)
    public static void holdsCannonUntilLastFlashExpires(GameTestHelper h) {
        floor(h);
        ShiftAndroid s = shift(h, new BlockPos(7, 1, 2));
        Zombie target = dummy(h, new BlockPos(7, 1, 12));
        s.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        s.applyUpgrades(new AndroidUpgrades(0, 0, 0, 3));
        s.setCharge(ShiftAndroid.COST_SHOT);
        s.readyAllMovesForTest();
        s.setTarget(target);
        s.setNoAi(false);
        h.onEachTick(() -> {
            if (s.lineFlash() > 0) {
                h.assertTrue(s.state() == ShiftAndroid.STATE_SHOT && s.form() == ShiftAndroid.FORM_CANNON,
                        "光弾が残っている間に砲を収納した");
                h.assertTrue(Math.abs(s.lineFrom().y - s.getY() - .99) < .01, "砲撃が腰の高さから出ていない");
            }
        });
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(target.getHealth() <= 200 - 3 * ShiftAndroid.SHOT_DAMAGE, "最後の電力で3発撃ち切る"))
                .thenWaitUntil(() -> h.assertTrue(s.lineFlash() == 0 && !s.active(), "光が消えてから充電へ移る"))
                .thenSucceed();
    }

    /** 機体格納庫の保管庫を初めて開けると、換装型の設計メモリが必ず1つ入る。 */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void hangarFirstCacheHoldsTheShiftMemory(GameTestHelper helper) {
        BlockPos cachePos = new BlockPos(1, 1, 2);
        BlockPos stationPos = new BlockPos(3, 1, 2);
        helper.setBlock(cachePos, SinguloBlocks.RUIN_CACHE.get());
        RuinCacheBlockEntity cache = helper.getBlockEntity(cachePos, RuinCacheBlockEntity.class);
        cache.setRuin("hangar");
        var level = helper.getLevel();
        cache.refillIfDue(level, level.getGameTime());

        ItemStack memory = ItemStack.EMPTY;
        ItemStack kit = ItemStack.EMPTY;
        int memoryCount = 0;
        for (int i = 0; i < cache.getContainerSize(); i++) {
            ItemStack item = cache.getItem(i);
            if (AndroidStationBlockEntity.memoryKind(item) == AndroidKind.SHIFT) {
                memoryCount += item.getCount();
                memory = item.copyWithCount(1);
            } else if (AndroidStationBlockEntity.isKit(item)) {
                kit = item.copyWithCount(1);
            }
        }
        helper.assertTrue(memoryCount == 1 && !kit.isEmpty(), "First hangar cache must provide one Shift memory and a kit");
        helper.assertTrue(AndroidUpgrades.kitFits(memory, kit), "The first cache kit must work with its memory");

        helper.setBlock(stationPos, SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity station = helper.getBlockEntity(stationPos, AndroidStationBlockEntity.class);
        station.setOwner(java.util.UUID.randomUUID());
        station.energy().setEnergy(AndroidStationBlockEntity.CAPACITY);
        station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_MEMORY, memory);
        station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_KIT, kit);
        BlockPos home = helper.absolutePos(stationPos);
        helper.succeedWhen(() -> {
            var units = level.getEntitiesOfClass(ShiftAndroid.class, new AABB(home).inflate(8),
                    unit -> home.equals(unit.home()) && unit.printed());
            helper.assertTrue(units.size() == 1, "The station did not complete a Shift android using the cache reward");
            helper.assertTrue(station.items().getStackInSlot(AndroidStationBlockEntity.SLOT_KIT).isEmpty(),
                    "Printing must consume the survival kit");
            units.getFirst().discard();
        });
    }

    /** 覚醒した九尾は、撃破ごとに20%で換装型の設計メモリを残す（境界を含まない）。 */
    @GameTest(template = "empty")
    public static void awakenedNineTailsSometimesLeavesTheMemory(GameTestHelper helper) {
        NineTails boss = SinguloEntities.NINE_TAILS.get().create(helper.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        boss.snapTo(Vec3.atCenterOf(helper.absolutePos(new BlockPos(3, 2, 3))));
        helper.assertFalse(boss.dropShiftMemory(NineTails.SHIFT_MEMORY_CHANCE), "20%ちょうどで当たった");
        helper.assertTrue(boss.dropShiftMemory(NineTails.SHIFT_MEMORY_CHANCE - 0.0001F), "20%未満で当たらない");
        var drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(boss.blockPosition()).inflate(3),
                e -> AndroidStationBlockEntity.memoryKind(e.getItem()) == AndroidKind.SHIFT);
        helper.assertTrue(drops.size() == 1 && drops.get(0).getItem().getCount() == 1, "メモリが1個残らない");
        drops.forEach(ItemEntity::discard);
        helper.succeed();
    }
}
