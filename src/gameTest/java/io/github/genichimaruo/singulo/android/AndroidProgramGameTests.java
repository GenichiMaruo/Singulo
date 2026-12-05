package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.program.ProgramCardItem;
import io.github.genichimaruo.singulo.android.work.WorkLocationCardItem;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 動き方「プログラム」（0.24.0）: 入れ物の間で運ぶ・名前の場所・範囲の外・掘る・守られた入れ物・ステーションの場所。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidProgramGameTests {
    private static final String EMPTY = "empty";

    private AndroidProgramGameTests() {}

    private static RuinAndroid android(GameTestHelper h, BlockPos at, String source, List<AndroidProgram.Point> points) {
        var level = h.getLevel();
        h.setBlock(at.below(), SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity station = h.getBlockEntity(at.below());
        RuinAndroid a = SinguloEntities.BLADE_ANDROID.get().create(level);
        UUID owner = UUID.randomUUID();
        // Load the same guard registration the station persists after printing.
        var saved = station.saveWithoutMetadata(level.registryAccess());
        saved.putUUID("android0", a.getUUID());
        station.loadWithComponents(saved, level.registryAccess());
        station.setOwner(owner);
        ItemStack card = new ItemStack(SinguloItems.PROGRAM_CARD.get());
        ProgramCardItem.setSource(card, source);
        station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_PROGRAM, card);
        for (int i = 0; i < points.size(); i++) {
            AndroidProgram.Point point = points.get(i);
            ItemStack location = new ItemStack(SinguloItems.WORK_LOCATION_CARD.get());
            WorkLocationCardItem.record(location, level, point.pos(), level.getBlockState(point.pos()).getBlock());
            location.set(DataComponents.CUSTOM_NAME, Component.literal(point.name()));
            station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_ROUTE + i, location);
        }
        station.press(AndroidStationBlockEntity.BUTTON_MODE_PROGRAM);
        a.moveTo(Vec3.atBottomCenterOf(h.absolutePos(at)), 0, 0);
        a.makeGuard(owner, station.getBlockPos(), RuinAndroid.MODE_PROGRAM, 0);
        a.setCharge(a.maxCharge());
        level.addFreshEntity(a);
        return a;
    }

    private static ChestBlockEntity chest(GameTestHelper h, BlockPos at) {
        h.setBlock(at, Blocks.CHEST);
        return h.getBlockEntity(at);
    }

    private static int count(ChestBlockEntity c, net.minecraft.world.item.Item item) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) {
            if (c.getItem(i).is(item)) {
                n += c.getItem(i).getCount();
            }
        }
        return n;
    }

    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void programStopsOnDirtPath(GameTestHelper h) {
        programStopsOnFooting(h, Blocks.DIRT_PATH, 15.0 / 16.0);
    }

    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void programStopsOnFarmland(GameTestHelper h) {
        programStopsOnFooting(h, Blocks.FARMLAND, 15.0 / 16.0);
    }

    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void programStopsOnBottomSlab(GameTestHelper h) {
        programStopsOnFooting(h, Blocks.STONE_SLAB, 0.5);
    }

    private static void programStopsOnFooting(GameTestHelper h, net.minecraft.world.level.block.Block floor, double height) {
        BlockPos target = new BlockPos(4, 2, 2);
        for (int x = 1; x <= 5; x++) {
            for (int z = 1; z <= 3; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            }
        }
        // The road/farmland cases arrive from the same lowered surface. The slab case checks stepping down from full blocks.
        h.setBlock(target.below(), floor);
        if (height > 0.5) {
            h.setBlock(target.west().below(), floor);
        }
        BlockPos p = h.absolutePos(target);
        Vec3 center = Vec3.atBottomCenterOf(p.below()).add(0, height, 0);
        RuinAndroid a = android(h, new BlockPos(2, 2, 2),
                "say(go(pos(" + p.getX() + ", " + p.getY() + ", " + p.getZ() + ")))\nwait(2)", List.of());
        h.startSequence().thenWaitUntil(() -> {
            h.assertTrue(a.programStatus() == AndroidProgram.P_WAITING && a.programLog().contains("True"),
                    "go() did not complete on " + floor + ": " + a.position() + ", target " + center);
        }).thenIdle(10).thenExecute(() -> {
            h.assertTrue(a.onGround() && a.position().distanceToSqr(center) < 0.09 && Math.abs(a.getY() - center.y) < 1e-3,
                    "Android did not stay on the intended surface: " + a.position() + ", target " + center);
            a.discard();
        }).thenSucceed();
    }


    /** 名前の場所の入れ物から決めた数だけ取り、別の入れ物へ入れて終わる。 */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void programCarriesItemsBetweenNamedChests(GameTestHelper h) {
        ChestBlockEntity from = chest(h, new BlockPos(3, 1, 2));
        ChestBlockEntity to = chest(h, new BlockPos(1, 1, 2));
        from.setItem(0, new ItemStack(Items.IRON_INGOT, 10));
        RuinAndroid a = android(h, new BlockPos(2, 1, 2), """
                # 鉄を6つ運ぶ
                n = take("source", "iron_ingot", 6)
                if n == 6:
                    put("p2", None, None)
                """, List.of(new AndroidProgram.Point("source", h.absolutePos(new BlockPos(3, 1, 2))),
                new AndroidProgram.Point("box", h.absolutePos(new BlockPos(1, 1, 2)))));
        h.succeedWhen(() -> {
            h.assertTrue(a.programStatus() == AndroidProgram.P_DONE, "終わらない: " + a.programStatus() + " " + a.programMessage());
            h.assertTrue(count(to, Items.IRON_INGOT) == 6 && count(from, Items.IRON_INGOT) == 4,
                    "運んだ数が違う: " + count(from, Items.IRON_INGOT) + " / " + count(to, Items.IRON_INGOT));
            a.discard();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void programSplitsBulkCargoAcrossAvailableSlots(GameTestHelper h) {
        BlockPos stock = new BlockPos(3, 1, 2);
        ChestBlockEntity from = chest(h, stock);
        from.setItem(0, new ItemStack(Items.IRON_INGOT));
        // Expose one large stack through the real block capability, as bulk storage can do.
        from.getItem(0).setCount(150);
        RuinAndroid a = android(h, new BlockPos(2, 1, 2), "say(take('source', 'iron_ingot', 128))",
                List.of(new AndroidProgram.Point("source", h.absolutePos(stock))));
        int[] slots = a.carrySlots();
        for (int i = 2; i < slots.length; i++) a.inventory().setItem(slots[i], new ItemStack(Items.STONE, 64));
        h.assertTrue(a.fitsInCarry(List.of(new ItemStack(Items.IRON_INGOT, 128)))
                && !a.fitsInCarry(List.of(new ItemStack(Items.IRON_INGOT, 120), new ItemStack(Items.IRON_INGOT, 9))),
                "収納の見積もりが2枠の合計と違う");
        h.succeedWhen(() -> {
            h.assertTrue(a.programStatus() == AndroidProgram.P_DONE, "取り出しの途中");
            h.assertTrue(from.getItem(0).getCount() == 22 && a.programLog().contains("128"), "取り出し数が違う");
            for (int i = 0; i < 2; i++) {
                ItemStack stack = a.inventory().getItem(slots[i]);
                h.assertTrue(stack.is(Items.IRON_INGOT) && stack.getCount() == 64, "取り出した鉄が荷物から消えた");
            }
            a.discard();
        });
    }

    @GameTest(template = EMPTY)
    public static void cargoMergeKeepsPickupProvenanceAndOverflow(GameTestHelper h) {
        AndroidCargoInventory bag = new AndroidCargoInventory();
        int[] slots = {RuinAndroid.CARRY_START, RuinAndroid.CARRY_START + 1};
        bag.insertCargo(slots, new ItemStack(Items.ENDER_PEARL, 5), false);
        ItemStack source = new ItemStack(Items.ENDER_PEARL, 35);
        ItemStack rest = bag.insertCargo(slots, source, true);
        h.assertTrue(source.getCount() == 35 && rest.getCount() == 8, "16個上限の荷物の余りが違う");
        h.assertTrue(bag.pickups(slots[0]) == 11 && bag.pickups(slots[1]) == 16, "プレイヤーの物と拾得物が混ざった");
        bag.removeItem(slots[0], 7);
        bag.insertCargo(slots, new ItemStack(Items.ENDER_PEARL, 7), false);
        h.assertTrue(bag.pickups(slots[0]) == 4, "一部の取り出し・補充で拾得数が変わった");
        h.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void programMiningCannotClaimAReplacedBlock(GameTestHelper h) {
        BlockPos target = new BlockPos(3, 1, 2);
        BlockPos absolute = h.absolutePos(target);
        h.setBlock(target, Blocks.STONE);
        Consumer<BlockEvent.BreakEvent> replace = event -> {
            if (event.getLevel() == h.getLevel() && event.getPos().equals(absolute)) h.setBlock(target, Blocks.BEDROCK);
        };
        NeoForge.EVENT_BUS.addListener(replace);
        TestScope.of(h).defer(() -> NeoForge.EVENT_BUS.unregister(replace));
        RuinAndroid a = android(h, new BlockPos(2, 1, 2), "say(mine(point('target')), count('cobblestone'))",
                List.of(new AndroidProgram.Point("target", absolute)));
        a.inventory().setItem(RuinAndroid.SLOT_MINING, new ItemStack(SinguloItems.ANDROID_MINING_UPGRADE.get()));
        h.succeedWhen(() -> {
            h.assertTrue(a.programStatus() == AndroidProgram.P_DONE, "採掘の途中");
            h.assertBlockPresent(Blocks.BEDROCK, target);
            h.assertTrue(a.programLog().contains("False 0"), "壊せなかった石を取得した: " + a.programLog());
            a.discard();
        });
    }

    /** ステーションから遠すぎる場所・ない場所の名前は、その行の誤りで止まる。 */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void programStopsOnFarOrUnknownPlaces(GameTestHelper h) {
        BlockPos far = h.absolutePos(new BlockPos(2, 1, 2)).offset(200, 0, 0);
        RuinAndroid a = android(h, new BlockPos(2, 1, 2),
                "say('start')\ngo(pos(" + far.getX() + ", " + far.getY() + ", " + far.getZ() + "))\n", List.of());
        RuinAndroid b = android(h, new BlockPos(4, 1, 4), "x = 1\n\nuse('lever')\n", List.of());
        h.succeedWhen(() -> {
            h.assertTrue(a.programStatus() == AndroidProgram.P_ERROR && a.programLine() == 2 && a.programMessage().contains("too_far"),
                    "遠い場所で止まらない: " + a.programStatus() + " " + a.programLine() + " " + a.programMessage());
            h.assertTrue(b.programStatus() == AndroidProgram.P_ERROR && b.programLine() == 3 && b.programMessage().contains("no_point"),
                    "ない場所で止まらない: " + b.programStatus() + " " + b.programLine() + " " + b.programMessage());
            a.discard();
            b.discard();
        });
    }

    /** 掘るには採掘アップグレードが要る。積めば、隣のブロックを掘って持ち物に入れる。 */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void programMinesWithTheUpgrade(GameTestHelper h) {
        BlockPos stone = new BlockPos(3, 1, 2);
        h.setBlock(stone, Blocks.STONE);
        BlockPos at = new BlockPos(2, 1, 2);
        RuinAndroid guard = android(h, at, "say(mine('stone'), count('cobblestone'))",
                List.of(new AndroidProgram.Point("stone", h.absolutePos(stone))));
        AndroidStationBlockEntity station = h.getBlockEntity(at.below());
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(guard.programStatus() == AndroidProgram.P_ERROR,
                        "採掘アップグレードなしの実行が停止しない: " + guard.programMessage()))
                .thenIdle(20) // The guard must keep its station and program across the periodic registration check.
                .thenExecute(() -> {
                    h.assertTrue(guard.programMessage().contains("needs_mining_upgrade"), "停止理由が違う: " + guard.programMessage());
                    h.assertBlockPresent(Blocks.STONE, stone);
                    guard.inventory().setItem(RuinAndroid.SLOT_MINING, new ItemStack(SinguloItems.ANDROID_MINING_UPGRADE.get()));
                    station.press(AndroidStationBlockEntity.BUTTON_PROGRAM_RESTART);
                })
                .thenWaitUntil(() -> h.assertTrue(guard.programStatus() == AndroidProgram.P_DONE,
                        "採掘が完了しない: " + guard.programStatus() + " " + guard.programMessage()))
                .thenExecute(() -> {
                    h.assertBlockNotPresent(Blocks.STONE, stone);
                    h.assertTrue(guard.programMessage().equals("s\u0001True 1"), "掘った結果が違う: " + guard.programMessage());
                    guard.discard();
                })
                .thenSucceed();
    }

    /** ほかの mod の守り（右クリックの取り消し）がある入れ物からは取らない。 */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void programRespectsContainerProtection(GameTestHelper h) {
        ChestBlockEntity from = chest(h, new BlockPos(3, 1, 2));
        from.setItem(0, new ItemStack(Items.DIAMOND, 5));
        BlockPos guarded = h.absolutePos(new BlockPos(3, 1, 2));
        BlockPos lockedPos = new BlockPos(1, 1, 2);
        ChestBlockEntity locked = chest(h, lockedPos);
        locked.setItem(0, new ItemStack(Items.IRON_INGOT, 2));
        var access = h.getLevel().registryAccess();
        var lockedData = locked.saveWithoutMetadata(access);
        lockedData.putString("Lock", "station key");
        locked.loadWithComponents(lockedData, access);
        Consumer<PlayerInteractEvent.RightClickBlock> deny = e -> {
            if (e.getPos().equals(guarded)) {
                e.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(deny);
        TestScope.of(h).defer(() -> NeoForge.EVENT_BUS.unregister(deny));
        RuinAndroid a = android(h, new BlockPos(2, 1, 2), "n = count_at('chest')\nsay(count_at('locked'), n, take('chest'))\n",
                List.of(new AndroidProgram.Point("chest", guarded), new AndroidProgram.Point("locked", h.absolutePos(lockedPos))));
        h.succeedWhen(() -> {
            h.assertTrue(a.programStatus() == AndroidProgram.P_DONE, "終わらない: " + a.programStatus());
            h.assertTrue(a.programMessage().equals("s\u00010 0 0") && count(from, Items.DIAMOND) == 5, "守られた入れ物を読み書きした: " + a.programMessage());
            a.discard();
        });
    }

    /** ステーションの場所: 巡回路の欄の作業位置カード。金床の名前があればその名前、なければ p と欄の番号。 */
    @GameTest(template = EMPTY)
    public static void stationNamesProgramPointsFromCards(GameTestHelper h) {
        BlockPos at = new BlockPos(2, 1, 2);
        h.setBlock(at, SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity station = h.getBlockEntity(at);
        ItemStack named = new ItemStack(SinguloItems.WORK_LOCATION_CARD.get());
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(named, h.getLevel(), h.absolutePos(new BlockPos(4, 1, 2)), Blocks.CHEST);
        named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal(" furnace "));
        ItemStack plain = new ItemStack(SinguloItems.WORK_LOCATION_CARD.get());
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(plain, h.getLevel(), h.absolutePos(new BlockPos(0, 1, 2)), Blocks.CHEST);
        var items = station.items();
        items.setStackInSlot(AndroidStationBlockEntity.SLOT_ROUTE, named);
        items.setStackInSlot(AndroidStationBlockEntity.SLOT_ROUTE + 2, plain);
        List<AndroidProgram.Point> points = station.points();
        h.assertTrue(points.size() == 2 && points.get(0).name().equals("furnace") && points.get(1).name().equals("p3")
                        && points.get(0).pos().equals(h.absolutePos(new BlockPos(4, 1, 2))),
                "場所の名前が違う: " + points);
        ItemStack card = new ItemStack(SinguloItems.PROGRAM_CARD.get());
        h.assertTrue(station.items().isItemValid(AndroidStationBlockEntity.SLOT_PROGRAM, card), "プログラムカードを入れられない");
        h.succeed();
    }

    /**
     * 知らせの写しは、同じリストを何重にも並べても、写す数の上限で止まる（0.24.0 のレビュー）。
     * いっぱいのリストは送れる。
     */
    @GameTest(template = EMPTY)
    public static void messageCopyStopsAtItsItemLimit(GameTestHelper h) {
        var full = new io.github.genichimaruo.singulo.android.program.Values.PList(new java.util.ArrayList<>(java.util.Collections.nCopies(io.github.genichimaruo.singulo.android.program.Values.MAX_LIST, (Object) 0L)));
        h.assertTrue(AndroidProgram.copy(full) instanceof io.github.genichimaruo.singulo.android.program.Values.PList, "いっぱいのリストが送れない");
        Object nested = full;
        for (int i = 0; i < 3; i++) {
            nested = new io.github.genichimaruo.singulo.android.program.Values.PList(new java.util.ArrayList<>(java.util.Collections.nCopies(io.github.genichimaruo.singulo.android.program.Values.MAX_LIST, nested)));
        }
        long started = System.nanoTime();
        try {
            AndroidProgram.copy(nested);
            h.fail("同じリストを重ねた知らせを、上限を超えて写した");
        } catch (io.github.genichimaruo.singulo.android.program.ProgramError e) {
            h.assertTrue("too_big".equals(e.key()), "誤りが違う: " + e.key());
        }
        h.assertTrue(System.nanoTime() - started < 1_000_000_000L, "写すのに時間がかかりすぎる");
        String text = "x".repeat(io.github.genichimaruo.singulo.android.program.Values.MAX_STRING);
        var texts = new java.util.ArrayList<Object>(java.util.Collections.nCopies(AndroidProgram.MAX_MESSAGE_CHARS / text.length(), text));
        var fullText = new io.github.genichimaruo.singulo.android.program.Values.PList(texts);
        h.assertTrue(fullText.equals(AndroidProgram.copy(fullText)), "文字数上限ぴったりの知らせが届かない");
        texts.add("x");
        try {
            AndroidProgram.copy(new io.github.genichimaruo.singulo.android.program.Values.PList(texts));
            h.fail("知らせの文字数上限を超えた");
        } catch (io.github.genichimaruo.singulo.android.program.ProgramError e) {
            h.assertTrue("too_big".equals(e.key()), "誤りが違う: " + e.key());
        }
        h.succeed();
    }
}
