package io.github.genichimaruo.singulo.test.android;

import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.androids;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.floor;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.item;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.station;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.worker;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.CHEST;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.DELIVERY;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.RACK;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.TABLE;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.delivered;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.recipeCard;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.workshop;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.AndroidStationBlockEntity;
import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.android.work.RecipeData;
import io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 作業台での製作、納品、材料と副産物の保管。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidWorkshopGameTests {
    private static final String EMPTY = "empty";

    private AndroidWorkshopGameTests() {}

    /** 標準の持ち物5枠で、板材タグを使う3工程の注文を完了しても、あふれた素材や完成品を落とさない。 */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void fiftyFencesNeverDrop(GameTestHelper helper) {
        var console = workshop(helper, 22);
        installFenceRecipes(helper);
        BladeAndroid android = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(Items.OAK_FENCE), 50,
                List.of(android.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.onEachTick(() -> {
            var drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds());
            helper.assertTrue(drops.isEmpty(), "地面に落とした: " + drops);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, Items.OAK_FENCE) >= 50, "フェンスが50個届かない");
            android.discard();
        });
    }

    /** 射撃型（シエル）は内蔵のバックパックも作業に使う: 持ち物の5枠に収まらない量（板材640個 = 10スタック）を作るとき、バックパックの枠にも入れる。 */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void gunnerUsesBuiltInPackForCrafting(GameTestHelper helper) {
        var console = workshop(helper, 64);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(CHEST);
        chest.setItem(1, new ItemStack(net.minecraft.world.item.Items.OAK_LOG, 64));
        chest.setItem(2, new ItemStack(net.minecraft.world.item.Items.OAK_LOG, 32));
        var g = SinguloEntities.GUNNER_ANDROID.get().create(helper.getLevel());
        g.makeGuard(null, helper.absolutePos(new BlockPos(2, 1, 4)), RuinAndroid.MODE_GUARD, 30);
        g.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2))));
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
        installFenceRecipes(helper);
        var g = SinguloEntities.GUNNER_ANDROID.get().create(helper.getLevel());
        g.makeGuard(null, helper.absolutePos(new BlockPos(2, 1, 4)), RuinAndroid.MODE_GUARD, 30);
        g.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2))));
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

    private static void installTaggedStickRecipe(GameTestHelper helper) {
        var grid = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        var alternatives = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ""));
        String planks = io.github.genichimaruo.singulo.android.work.ItemCount.key(
                net.minecraft.world.item.crafting.Ingredient.of(net.minecraft.tags.ItemTags.PLANKS));
        for (int slot : new int[]{0, 3}) {
            grid.set(slot, new ItemStack(Items.OAK_PLANKS));
            alternatives.set(slot, planks);
        }
        var card = new ItemStack(item("recipe_card"));
        RecipeData.crafting(grid, new ItemStack(Items.STICK, 4), alternatives).write(card, helper.getLevel().registryAccess());
        RecipeRackBlockEntity rack = helper.getBlockEntity(RACK);
        rack.items().setStackInSlot(2, card);
    }

    private static void installFenceRecipes(GameTestHelper helper) {
        installTaggedStickRecipe(helper);
        var fence = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        for (int slot : new int[]{0, 2, 3, 5}) {
            fence.set(slot, new ItemStack(Items.OAK_PLANKS));
        }
        fence.set(1, new ItemStack(Items.STICK));
        fence.set(4, new ItemStack(Items.STICK));
        RecipeRackBlockEntity rack = helper.getBlockEntity(RACK);
        rack.items().setStackInSlot(3, recipeCard(helper, fence, new ItemStack(Items.OAK_FENCE, 3)));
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
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = helper.getBlockEntity(RACK);
        rack.items().setStackInSlot(0, bench);
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.STICK), 8,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity wb = helper.getBlockEntity(TABLE);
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
            io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity wb = helper.getBlockEntity(at);
            helper.assertTrue(wb.buffer().getSlots() == slots[i], "預かり箱の枠の数が違う: " + wb.buffer().getSlots());
        }
        var console = workshop(helper, 2);
        helper.setBlock(TABLE, SinguloBlocks.QUANTUM_ANDROID_WORKBENCH.get());
        ItemStack bench = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(bench, level, helper.absolutePos(TABLE),
                SinguloBlocks.QUANTUM_ANDROID_WORKBENCH.get());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = helper.getBlockEntity(RACK);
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

    /** 預かり箱の物は、右クリックで受け取れ（取りに来られなくなったとき）、壊すと落ちる。保存しても消えない。 */
    @GameTest(template = EMPTY)
    public static void workbenchBufferIsKept(GameTestHelper helper) {
        helper.setBlock(TABLE, SinguloBlocks.ANDROID_WORKBENCH.get());
        io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity wb = helper.getBlockEntity(TABLE);
        wb.buffer().insertItem(0, new ItemStack(net.minecraft.world.item.Items.OAK_FENCE, 10), false);
        CompoundTag tag = wb.saveWithoutMetadata(helper.getLevel().registryAccess());
        var copy = new io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity(helper.absolutePos(TABLE),
                helper.getBlockState(TABLE));
        copy.loadWithComponents(tag, helper.getLevel().registryAccess());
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
                CompoundTag saved = a.saveWithoutId(new CompoundTag());
                saved.putInt("charge", 25);                        // 2回作ると切れる
                a.load(saved);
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

    /** アンドロイドが資材口から原木を取り、作業台で板材と棒を作って、納品口へ棒を届ける。作業中は持ち物を取り出せない。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidCraftsAndDelivers(GameTestHelper helper) {
        var console = workshop(helper, 2);
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        a.makeGuard(null, helper.absolutePos(new BlockPos(2, 1, 4)), RuinAndroid.MODE_GUARD, 30);
        a.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2))));
        helper.getLevel().addFreshEntity(a);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var error = console.start(player, new ItemStack(net.minecraft.world.item.Items.STICK), 8, List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.assertTrue(a.isWorking(), "アンドロイドが作業中にならない");
        long making = io.github.genichimaruo.singulo.android.work.WorkConsoleView.making(console, new ItemStack(net.minecraft.world.item.Items.STICK));
        helper.assertTrue(making == 8, "作っている最中の数（画面の枠）が注文の数でない: " + making);
        io.github.genichimaruo.singulo.android.work.DeliveryPortBlockEntity port = helper.getBlockEntity(DELIVERY);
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
            net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(CHEST);
            for (int i = 0; i < chest.getContainerSize(); i++) {
                helper.assertFalse(chest.getItem(i).is(net.minecraft.world.item.Items.OAK_PLANKS), "作った板材を資材置き場へ戻した");
            }
            a.discard();
        });
    }

    /** 同じ種類の別の物も使うレシピ: 見本は樫の板材でも、素材置き場の白樺の板材から棒を作る。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidCraftsWithVariants(GameTestHelper helper) {
        var console = workshop(helper, 0);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(CHEST);
        chest.setItem(1, new ItemStack(Items.BIRCH_PLANKS, 2));
        installTaggedStickRecipe(helper);
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.STICK), 4,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "白樺の板材で棒を注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.STICK) == 4, "棒が4本届かない");
            helper.assertTrue(chest.getItem(1).isEmpty(), "見本の樫に代わる素材の白樺2枚を使っていない");
            a.discard();
        });
    }

    /** Actual AI crafts and delivers 4096 items while the destination is emptied as a hopper would. */
    @GameTest(template = EMPTY, timeoutTicks = 18000, batch = "scaling_delivery")
    public static void fourThousandPlanksCraftAndDeliverExactly(GameTestHelper helper) {
        floor(helper);
        var console = workshop(helper, 64);
        var level = helper.getLevel();
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(CHEST);
        for (int i = 0; i < 16; i++) chest.setItem(i, new ItemStack(net.minecraft.world.item.Items.OAK_LOG, 64));
        helper.setBlock(TABLE, SinguloBlocks.QUANTUM_ANDROID_WORKBENCH.get());
        var rack = (io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity) helper.getBlockEntity(RACK);
        ItemStack loc = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(loc, level, helper.absolutePos(TABLE),
                SinguloBlocks.QUANTUM_ANDROID_WORKBENCH.get());
        rack.items().setStackInSlot(0, loc);
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS),
                4096, List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "Bulk order was rejected: " + error);
        var port = (io.github.genichimaruo.singulo.android.work.DeliveryPortBlockEntity) helper.getBlockEntity(DELIVERY);
        int[] delivered = {0};
        boolean[] buffered = {false};
        var bench = (io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity) helper.getBlockEntity(TABLE);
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
        var bench = (io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity) helper.getBlockEntity(TABLE);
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
        var bench = (io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity) helper.getBlockEntity(TABLE);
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
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(CHEST);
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
        io.github.genichimaruo.singulo.drone.DronePortBlockEntity port = helper.getBlockEntity(CHEST);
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
}
