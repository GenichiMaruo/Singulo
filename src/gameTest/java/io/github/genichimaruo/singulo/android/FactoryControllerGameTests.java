package io.github.genichimaruo.singulo.android;

import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.CONSOLE;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.staffedWorkshop;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.program.ProgramCardItem;
import io.github.genichimaruo.singulo.android.program.ProgramError;
import io.github.genichimaruo.singulo.android.program.Values;
import io.github.genichimaruo.singulo.android.work.WorkLocationCardItem;
import io.github.genichimaruo.singulo.control.FactoryControllerBlock;
import io.github.genichimaruo.singulo.control.FactoryControllerBlockEntity;
import io.github.genichimaruo.singulo.control.FactoryControllerMenu;
import io.github.genichimaruo.singulo.drone.DroneStationBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.monitor.FactoryMonitor;
import io.github.genichimaruo.singulo.monitor.HoloSignBlock;
import io.github.genichimaruo.singulo.monitor.HoloSignBlockEntity;
import io.github.genichimaruo.singulo.monitor.StatusLampBlock;
import io.github.genichimaruo.singulo.monitor.StatusProbe;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/**
 * 制御ターミナル（0.26.0）: 範囲の装置と電力を読む・面の信号・守られた装置の電源・範囲の外と読み込まれていない場所・作業指令台への注文・
 * 自分のアンドロイドへの一斉の知らせ・アンドロイドとターミナルの関数の分け方・画面の持ち主・壊すと落とす・保存と読み込み・変数の見張り・
 * プログラムカードの写し・2ブロックの形と電力。
 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class FactoryControllerGameTests {
    private static final String EMPTY = "empty";

    private FactoryControllerGameTests() {}

    private record Named(String name, BlockPos pos) {}

    /** ターミナル（下の段と上の段）を置いて満タンにし、カード（source。空なら白紙）と場所の作業位置カードを入れ、設定を読ませる。 */
    private static FactoryControllerBlockEntity controller(GameTestHelper h, BlockPos at, UUID owner, String source, List<Named> points) {
        var level = h.getLevel();
        BlockState lower = SinguloBlocks.FACTORY_CONTROLLER.get().defaultBlockState();
        h.setBlock(at, lower);
        h.setBlock(at.above(), lower.setValue(FactoryControllerBlock.HALF, DoubleBlockHalf.UPPER));
        FactoryControllerBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, at);
        be.setOwner(owner);
        be.setStoredForTest(FactoryControllerBlockEntity.CAPACITY);
        ItemStack card = new ItemStack(SinguloItems.PROGRAM_CARD.get());
        if (!source.isEmpty()) ProgramCardItem.setSource(card, source);
        be.items().setStackInSlot(FactoryControllerBlockEntity.SLOT_PROGRAM, card);
        for (int i = 0; i < points.size(); i++) {
            Named p = points.get(i);
            ItemStack location = new ItemStack(SinguloItems.WORK_LOCATION_CARD.get());
            WorkLocationCardItem.record(location, level, p.pos(), level.getBlockState(p.pos()).getBlock());
            location.set(DataComponents.CUSTOM_NAME, Component.literal(p.name()));
            be.items().setStackInSlot(1 + i, location);
        }
        be.configureForTest();
        return be;
    }

    private static String errorKey(Runnable r) {
        try {
            r.run();
            return "";
        } catch (ProgramError e) {
            return e.key();
        }
    }

    private static Object field(Object info, String name) {
        return ((Values.Info) info).fields().get(name);
    }

    /** machines・machine・power: 範囲のドローンステーションの蓄電を数え、1台を属性で読む。 */
    @GameTest(template = EMPTY)
    public static void controllerReadsMachinesAndPower(GameTestHelper h) {
        BlockPos stationPos = new BlockPos(3, 1, 1);
        h.setBlock(stationPos, SinguloBlocks.DRONE_STATION.get());
        DroneStationBlockEntity station = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, stationPos);
        station.energy().setEnergy(100_000);
        BlockPos stationAbs = h.absolutePos(stationPos);
        var be = controller(h, new BlockPos(1, 1, 1), UUID.randomUUID(), "", List.of(new Named("station", stationAbs)));
        Object power = be.call("power", List.of());
        h.assertTrue(power instanceof Values.Info i && i.type().equals("power"), "power() が電力のまとめでない: " + power);
        h.assertTrue((Long) field(power, "machines") >= 1 && (Long) field(power, "stored") >= 100_000
                        && ((Long) field(power, "range")).intValue() == FactoryMonitor.BASE_RANGE,
                "電力のまとめにドローンステーションの蓄電がない: " + Values.repr(power));
        Object one = be.call("machine", List.of("station"));
        h.assertTrue(one instanceof Values.Info && "singulo:drone_station".equals(field(one, "id"))
                && Long.valueOf(100_000).equals(field(one, "energy")) && field(one, "pos").equals(Values.Pos.of(stationAbs)),
                "machine() の属性が違う: " + Values.repr(one));
        Object list = be.call("machines", List.of());
        h.assertTrue(list instanceof Values.PList l && l.items().stream().anyMatch(o -> field(o, "pos").equals(Values.Pos.of(stationAbs))),
                "machines() にドローンステーションがない");
        h.assertTrue(be.call("machine", List.of(Values.Pos.of(h.absolutePos(new BlockPos(4, 1, 4))))) == null, "空気が装置として読めた");
        h.succeed();
    }

    /** 範囲の外は out_of_range、作業位置カードのない名前は no_point。読み込まれていない（作れる高さの外の）場所は None・0・False。 */
    @GameTest(template = EMPTY)
    public static void controllerRefusesFarAndUnloadedPlaces(GameTestHelper h) {
        BlockPos at = new BlockPos(1, 1, 1);
        BlockPos abs = h.absolutePos(at);
        BlockPos far = abs.east(FactoryMonitor.BASE_RANGE + 1);
        var be = controller(h, at, UUID.randomUUID(), "", List.of(new Named("far", far)));
        h.assertTrue(errorKey(() -> be.call("machine", List.of("far"))).equals("out_of_range"), "範囲の外の装置を読めた");
        h.assertTrue(errorKey(() -> be.call("set_power", List.of("far", false))).equals("out_of_range"), "範囲の外の装置を切れた");
        h.assertTrue(errorKey(() -> be.call("count_at", List.of("nowhere"))).equals("no_point"), "知らない場所の名前が通った");
        // サーバーラック4台で範囲を48に広げ、作れる高さのすぐ下（読み込まれない場所）を読む
        for (BlockPos rack : List.of(new BlockPos(0, 1, 0), new BlockPos(2, 1, 0), new BlockPos(0, 1, 2), new BlockPos(2, 1, 2))) {
            h.setBlock(rack, SinguloBlocks.SERVER_RACK.get());
        }
        be.recountRacksForTest(h.getLevel());
        h.assertTrue(be.range() == FactoryMonitor.BASE_RANGE + FactoryMonitor.MAX_RACKS * FactoryMonitor.RACK_RANGE, "サーバーラックで広がらない");
        BlockPos below = new BlockPos(abs.getX(), h.getLevel().getMinY() - 1, abs.getZ());
        if (Math.abs(below.getY() - abs.getY()) <= be.range()) {
            Values.Pos p = Values.Pos.of(below);
            h.assertTrue(be.call("machine", List.of(p)) == null && Long.valueOf(0).equals(be.call("count_at", List.of(p)))
                    && Boolean.FALSE.equals(be.call("set_power", List.of(p, false))) && be.call("reactor", List.of(p)) == null
                    && be.call("block", List.of(p)) == null, "読み込まれていない場所に触れた");
        }
        h.succeed();
    }

    /** emit: 前の面（北向きなら北）と下の面へ信号を出し、隣のランプが点く。面の名前と強さを確かめ、上の面（画面に覆われている）は断る。 */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void controllerEmitsRedstonePerFace(GameTestHelper h) {
        BlockPos at = new BlockPos(2, 1, 2);
        var be = controller(h, at, UUID.randomUUID(), "", List.of());
        BlockPos lamp = at.north();
        h.setBlock(lamp, Blocks.REDSTONE_LAMP);
        Direction front = h.getBlockState(at).getValue(io.github.genichimaruo.singulo.machine.AbstractMachineBlock.FACING);
        h.assertTrue(errorKey(() -> be.call("emit", List.of("sideways", 3L))).equals("bad_side"), "知らない面が通った");
        h.assertTrue(errorKey(() -> be.call("emit", List.of("down", 16L))).equals("bad_value"), "16の信号が通った");
        h.assertTrue(errorKey(() -> be.call("emit", List.of("up", 3L))).equals("top_covered")
                && errorKey(() -> be.call("emit", List.of("UP", 3L))).equals("top_covered"), "上の面へ出せた");
        be.call("emit", List.of("front", 15L));
        be.call("emit", List.of("down", 7L));
        h.assertTrue(be.output(front) == 15 && be.output(Direction.DOWN) == 7 && be.output(Direction.SOUTH) == 0
                && be.output(Direction.UP) == 0, "面の出力が違う");
        h.assertTrue(h.getLevel().getSignal(h.absolutePos(at), Direction.SOUTH) == 15, "北の隣へ信号が届かない");
        h.succeedWhen(() -> h.assertBlockProperty(lamp, RedstoneLampBlock.LIT, true));
    }

    /** set_power: 持ち主として装置を切る。ほかの mod の守り（右クリックの取り消し）のある装置は切らない。 */
    @GameTest(template = EMPTY)
    public static void controllerSwitchesMachinesUnlessProtected(GameTestHelper h) {
        BlockPos open = new BlockPos(3, 1, 1), guarded = new BlockPos(3, 1, 3);
        h.setBlock(open, SinguloBlocks.MACHINES.get(MachineType.PRECISION_ASSEMBLER).get());
        h.setBlock(guarded, SinguloBlocks.MACHINES.get(MachineType.PRECISION_ASSEMBLER).get());
        MachineBlockEntity a = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, open), b = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, guarded);
        BlockPos guardedAbs = h.absolutePos(guarded);
        Consumer<PlayerInteractEvent.RightClickBlock> deny = e -> {
            if (e.getPos().equals(guardedAbs)) e.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(deny);
        TestScope.of(h).defer(() -> NeoForge.EVENT_BUS.unregister(deny));
        var be = controller(h, new BlockPos(1, 1, 1), UUID.randomUUID(), "",
                List.of(new Named("a", h.absolutePos(open)), new Named("b", guardedAbs)));
        h.assertTrue(Boolean.TRUE.equals(be.call("set_power", List.of("a", false))) && !a.enabled(), "持ち主として装置を切れない");
        h.assertTrue(Boolean.FALSE.equals(be.call("set_power", List.of("b", false))) && b.enabled(), "守られた装置を切った");
        h.assertTrue(Boolean.TRUE.equals(be.call("set_power", List.of("a", true))) && a.enabled(), "装置を入れ直せない");
        Object info = be.call("machine", List.of("a"));
        h.assertTrue(Boolean.TRUE.equals(field(info, "on")), "装置の .on が違う");
        // 持ち主のいないターミナルは、だれの名義でも触れない
        be.setOwner(null);
        h.assertTrue(Boolean.FALSE.equals(be.call("set_power", List.of("a", false))) && a.enabled(), "持ち主のいないターミナルが装置を切った");
        h.succeed();
    }

    /**
     * set_lamp（0.27.0）: 付けた先に装置のない状態表示灯の色を決め、1秒ごとの読み直しでも消えない。"auto" と素手のスニークで自動に戻る。
     * 守られた灯・灯でない所は False、知らない状態は bad_status、範囲の外は out_of_range。
     */
    @GameTest(template = EMPTY)
    public static void controllerSetsStandaloneLamps(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos lamp = new BlockPos(3, 1, 1), guarded = new BlockPos(3, 1, 3);
        BlockState up = SinguloBlocks.STATUS_LAMP.get().defaultBlockState().setValue(StatusLampBlock.FACING, Direction.UP);
        h.setBlock(lamp, up);
        h.setBlock(guarded, up);
        BlockPos lampAbs = h.absolutePos(lamp), guardedAbs = h.absolutePos(guarded);
        Consumer<PlayerInteractEvent.RightClickBlock> deny = e -> {
            if (e.getPos().equals(guardedAbs)) e.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(deny);
        TestScope.of(h).defer(() -> NeoForge.EVENT_BUS.unregister(deny));
        var be = controller(h, new BlockPos(1, 1, 1), UUID.randomUUID(), "", List.of(new Named("lamp", lampAbs),
                new Named("guarded", guardedAbs), new Named("air", h.absolutePos(new BlockPos(4, 1, 4))),
                new Named("far", lampAbs.east(FactoryMonitor.BASE_RANGE + 2))));
        h.assertTrue(Boolean.TRUE.equals(be.call("set_lamp", List.of("lamp", "warn"))), "set_lamp が灯を書けない");
        BlockState s = level.getBlockState(lampAbs);
        h.assertTrue(s.getValue(StatusLampBlock.MANUAL) && s.getValue(StatusLampBlock.STATUS) == StatusProbe.Status.WARN
                && s.getAnalogOutputSignal(level, lampAbs, net.minecraft.core.Direction.NORTH) == 4, "手動の警告にならない: " + s);
        s.tick(level, lampAbs, level.getRandom());       // 1秒ごとの読み直し（付けた先に装置はない）
        h.assertTrue(level.getBlockState(lampAbs).getValue(StatusLampBlock.STATUS) == StatusProbe.Status.WARN, "読み直しで手動の色が消えた");
        h.assertTrue(Boolean.TRUE.equals(be.call("set_lamp", List.of("lamp", "OFF")))
                && level.getBlockState(lampAbs).getValue(StatusLampBlock.STATUS) == StatusProbe.Status.NONE, "\"off\" で消えない");
        h.assertTrue(errorKey(() -> be.call("set_lamp", List.of("lamp", "purple"))).equals("bad_status"), "知らない状態が通った");
        h.assertTrue(errorKey(() -> be.call("set_lamp", List.of("far", "run"))).equals("out_of_range"), "範囲の外の灯を書けた");
        h.assertTrue(Boolean.FALSE.equals(be.call("set_lamp", List.of("guarded", "run")))
                && !level.getBlockState(guardedAbs).getValue(StatusLampBlock.MANUAL), "守られた灯を書いた");
        h.assertTrue(Boolean.FALSE.equals(be.call("set_lamp", List.of("air", "run"))), "灯でない所が True");
        h.assertTrue(Boolean.TRUE.equals(be.call("set_lamp", List.of("lamp", "auto")))
                && !level.getBlockState(lampAbs).getValue(StatusLampBlock.MANUAL), "\"auto\" で自動に戻らない");
        // 素手でスニークして使っても自動に戻る
        be.call("set_lamp", List.of("lamp", "run"));
        var player = TestScope.loggedInPlayer(h, "lamp_user");
        player.teleportTo(lampAbs.getX() + 0.5, lampAbs.getY(), lampAbs.getZ() - 1.5);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);   // 参加のときに渡るハンドブックを持たない
        player.setShiftKeyDown(true);
        var hit = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(lampAbs), Direction.UP, lampAbs, false);
        var used = level.getBlockState(lampAbs).useWithoutItem(level, player, hit);
        h.assertTrue(!level.getBlockState(lampAbs).getValue(StatusLampBlock.MANUAL), "スニークで自動に戻らない: " + used);
        h.succeed();
    }

    /**
     * set_sign（0.27.0）: 付けた先に装置のない看板に名前・状態・補足の行を書く。制御文字を除き、行は48文字まで。読み直しでも残り、
     * 保存して読める。"auto"・set_sign(p, None) で自動に戻る。名前が None なら名前は変えない。
     */
    @GameTest(template = EMPTY)
    public static void controllerWritesStandaloneSigns(GameTestHelper h) {
        BlockPos signPos = new BlockPos(3, 1, 3);
        h.setBlock(signPos, SinguloBlocks.HOLO_SIGN.get().defaultBlockState().setValue(HoloSignBlock.FACING, Direction.NORTH));
        HoloSignBlockEntity sign = h.getBlockEntity(signPos, HoloSignBlockEntity.class);
        BlockPos abs = h.absolutePos(signPos);
        var be = controller(h, new BlockPos(1, 1, 1), UUID.randomUUID(), "", List.of(new Named("sign", abs)));
        h.assertTrue(Boolean.TRUE.equals(be.call("set_sign", List.of("sign", "Gate\u0007 B", "run", "x".repeat(60)))), "set_sign が看板を書けない");
        h.assertTrue(sign.text().equals("Gate B") && sign.manual() && sign.status() == StatusProbe.Status.RUN
                && sign.line().getString().length() == HoloSignBlockEntity.MAX_LINE, "書いた中身が違う: " + sign.text() + " / " + sign.line().getString());
        sign.refresh();
        h.assertTrue(sign.status() == StatusProbe.Status.RUN, "読み直しで手動の表示が消えた");
        CompoundTag saved = sign.saveWithFullMetadata(h.getLevel().registryAccess());
        var loaded = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(abs, h.getBlockState(signPos), saved, h.getLevel().registryAccess());
        h.assertTrue(loaded instanceof HoloSignBlockEntity hs && hs.manual() && hs.text().equals("Gate B"), "手動の表示が保存されない");
        h.assertTrue(Boolean.TRUE.equals(be.call("set_sign", java.util.Arrays.asList("sign", null, "auto")))
                && !sign.manual() && sign.status() == StatusProbe.Status.NONE && sign.text().equals("Gate B"), "\"auto\" で自動に戻らない");
        be.call("set_sign", java.util.Arrays.asList("sign", null, null, "note"));
        h.assertTrue(sign.manual() && sign.status() == StatusProbe.Status.NONE && sign.line().getString().equals("note"),
                "状態のない補足の行を書けない");
        h.assertTrue(Boolean.TRUE.equals(be.call("set_sign", java.util.Arrays.asList("sign", null))) && !sign.manual(),
                "set_sign(p, None) で自動に戻らない");
        h.assertTrue(errorKey(() -> be.call("set_sign", java.util.Arrays.asList("sign", null, "auto", "x"))).equals("bad_value"),
                "\"auto\" と補足の行を一緒に渡せた");
        h.assertTrue(errorKey(() -> be.call("set_sign", List.of("sign", 5))).equals("not_text"), "数を名前にできた");
        h.succeed();
    }

    /** order: 作業指令台の持ち主の名義で注文し、1秒に1つまで。ほかの人のターミナルの注文は断られる。 */
    @GameTest(template = EMPTY)
    public static void controllerOrdersFromWorkConsoleAsOwner(GameTestHelper h) {
        var c = staffedWorkshop(h, false).console();
        BlockPos consoleAbs = h.absolutePos(CONSOLE);
        var be = controller(h, new BlockPos(6, 1, 6), c.owner(), "", List.of(new Named("console", consoleAbs)));
        // An older controller already tracks order #1 at another console when this one issues its own #1.
        var registries = h.getLevel().registryAccess();
        var saved = be.saveWithoutMetadata(registries);
        saved.remove("next_ticket");
        var previous = new CompoundTag();
        previous.store("request", net.minecraft.core.UUIDUtil.CODEC, UUID.randomUUID());
        previous.putInt("order", 1);
        previous.putLong("console", h.absolutePos(new BlockPos(6, 1, 5)).asLong());
        var pending = new ListTag();
        pending.add(previous);
        saved.put("orders", pending);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(be, saved, registries);
        be.configureForTest();
        Object id = be.call("order", List.of("console", "stick", 8L));
        h.assertTrue(id instanceof Long && !id.equals(1L), "Missing or colliding controller ticket: " + id);
        h.assertTrue("running".equals(be.call("order_status", List.of(id))), "注文の様子が running でない: " + be.call("order_status", List.of(id)));
        h.assertTrue(be.call("order", List.of("console", "stick", 8L)) == null, "1秒のうちに2つ目の注文が通った");
        h.assertTrue(be.call("order_status", List.of(9999L)) == null, "知らない番号に様子があった");
        h.assertTrue(errorKey(() -> be.call("order", List.of("console", "no_such_item_x", 1L))).equals("bad_item"), "知らない物が通った");
        h.assertTrue(c.orders().size() == 1, "作業指令台の注文の数が違う: " + c.orders().size());
        // 保存して読み込んでも、受付は残る（新しいターミナルに読む）
        var tag = be.saveWithoutMetadata(h.getLevel().registryAccess());
        h.assertTrue(tag.getListOrEmpty("orders").size() == 2, "受付が保存されない");
        var other = controller(h, new BlockPos(6, 1, 4), UUID.randomUUID(), "", List.of(new Named("console", consoleAbs)));
        h.assertTrue(other.call("order", List.of("console", "stick", 8L)) == null && c.orders().size() == 1, "ほかの人のターミナルの注文が通った");
        var protectedRequester = controller(h, new BlockPos(6, 1, 2), c.owner(), "", List.of(new Named("console", consoleAbs)));
        Consumer<PlayerInteractEvent.RightClickBlock> deny = event -> {
            if (event.getPos().equals(consoleAbs)) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(deny);
        try {
            h.assertTrue(protectedRequester.call("order", List.of("console", "stick", 8L)) == null && c.orders().size() == 1,
                    "A protected console accepted a remote order");
        } finally {
            NeoForge.EVENT_BUS.unregister(deny);
        }
        h.succeed();
    }

    /** 組立ステーションにつながった、コードで動くアンドロイド。 */
    private static RuinAndroid programAndroid(GameTestHelper h, UUID owner, BlockPos post, BlockPos home) {
        h.setBlock(home, SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity station = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, home);
        station.setOwner(owner);
        station.press(AndroidStationBlockEntity.BUTTON_MODE_PROGRAM);
        RuinAndroid a = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        a.snapTo(Vec3.atBottomCenterOf(h.absolutePos(post)), 0, 0);
        a.setNoAi(true);
        h.getLevel().addFreshEntity(a);
        a.makeGuard(owner, h.absolutePos(home), RuinAndroid.MODE_PROGRAM, 0);
        a.setCharge(a.maxCharge());
        a.program.configure("wait(1)", List.of());
        return a;
    }

    /** broadcast: 範囲の自分のアンドロイド（コードで動くもの）にだけ届く。アンドロイドからターミナルの関数は使えない。 */
    @GameTest(template = EMPTY)
    public static void controllerBroadcastReachesOnlyOwnProgramAndroids(GameTestHelper h) {
        UUID owner = UUID.randomUUID();
        var mine = programAndroid(h, owner, new BlockPos(1, 1, 4), new BlockPos(1, 1, 6));
        var stranger = programAndroid(h, UUID.randomUUID(), new BlockPos(3, 1, 4), new BlockPos(3, 1, 6));
        var be = controller(h, new BlockPos(2, 1, 1), owner, "", List.of());
        Object sent = be.call("broadcast", List.of("defend", Values.Pos.of(h.absolutePos(new BlockPos(2, 1, 2)))));
        h.assertTrue(Long.valueOf(1).equals(sent), "届いた数が違う: " + sent);
        Object got = mine.program.call("receive", List.of("defend"));
        h.assertTrue(got instanceof Values.Message m && m.data().equals(Values.Pos.of(h.absolutePos(new BlockPos(2, 1, 2)))),
                "自分のアンドロイドに届かない: " + got);
        h.assertTrue(stranger.program.call("receive", List.of()) == null, "ほかの人のアンドロイドに届いた");
        h.assertTrue(errorKey(() -> be.call("broadcast", List.of("defend", 1L, (double) be.range() + 1))).equals("bad_radius"),
                "範囲より遠くへ送れた");
        // 関数の分け方: アンドロイドの machines()、ターミナルの go() は not_here
        h.assertTrue(errorKey(() -> mine.program.call("machines", List.of())).equals("not_here"), "アンドロイドが machines() を使えた");
        h.assertTrue(errorKey(() -> be.call("go", List.of("p1"))).equals("not_here"), "ターミナルが go() を使えた");
        h.assertTrue(errorKey(() -> be.call("no_such_fn", List.of())).equals("unknown_function"), "知らない関数が not_here になった");
        mine.discard();
        stranger.discard();
        h.succeed();
    }

    /** 動かす: 本物の tick で訳して動かし、変数を見張れ、言葉と面の信号が残る。保存して読み込むと、信号と持ち主は残る。 */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void controllerRunsProgramAndKeepsSignalsAcrossReload(GameTestHelper h) {
        UUID owner = UUID.randomUUID();
        var be = controller(h, new BlockPos(2, 1, 2), owner, "x = 5\nname = 'hi'\nemit('down', 9)\nsay('ready', x)\nwait(100)\n", List.of());
        h.succeedWhen(() -> {
            h.assertTrue(be.status() == FactoryControllerBlockEntity.S_WAITING, "待ちに入らない: " + be.status() + " " + be.message());
            List<String> vars = be.watch();
            h.assertTrue(vars.contains("x = 5") && vars.contains("name = 'hi'"), "変数が見えない: " + vars);
            h.assertTrue(be.message().equals("s\u0001ready 5") && be.output(Direction.DOWN) == 9, "言葉か信号が違う: " + be.message());
            h.assertTrue(h.getBlockState(new BlockPos(2, 1, 2)).getValue(io.github.genichimaruo.singulo.machine.AbstractMachineBlock.LIT),
                    "動いているのに灯が点かない");
            var tag = be.saveWithoutMetadata(h.getLevel().registryAccess());
            var fresh = new FactoryControllerBlockEntity(be.getBlockPos(), be.getBlockState());
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(fresh, tag, h.getLevel().registryAccess());
            h.assertTrue(fresh.output(Direction.DOWN) == 9 && owner.equals(fresh.owner()) && fresh.enabled()
                    && fresh.stored() == be.stored()
                    && ProgramCardItem.source(fresh.items().getStackInSlot(FactoryControllerBlockEntity.SLOT_PROGRAM)).contains("emit"),
                    "読み込みで信号・持ち主・電力・カードが変わった");
        });
    }

    /** 書く画面のひな形（client/ProgramHelp.SNIPPETS）を読む。クライアントの画面のクラスは読まない（記録と文字列だけ）。 */
    private static List<String[]> snippets() {
        try {
            Class<?> help = Class.forName("io.github.genichimaruo.singulo.client.ProgramHelp");
            var field = help.getDeclaredField("SNIPPETS");
            field.setAccessible(true);
            List<String[]> out = new ArrayList<>();
            for (Object s : (List<?>) field.get(null)) {
                var id = s.getClass().getDeclaredMethod("id");
                var code = s.getClass().getDeclaredMethod("code");
                id.setAccessible(true);
                code.setAccessible(true);
                out.add(new String[] {(String) id.invoke(s), (String) code.invoke(s)});
            }
            return out;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** ひな形はどれも誤りなく訳せる（0.27.0 で工場ダッシュボードを足した）。 */
    @GameTest(template = EMPTY)
    public static void everySnippetCompiles(GameTestHelper h) {
        var all = snippets();
        h.assertTrue(all.stream().anyMatch(s -> s[0].equals("dashboard")), "工場ダッシュボードのひな形がない");
        for (String[] s : all) {
            var error = io.github.genichimaruo.singulo.android.program.Program.check(s[1]);
            h.assertTrue(error == null, "ひな形 " + s[0] + " が訳せない: " + (error == null ? "" : error.key()));
        }
        h.succeed();
    }

    /** 工場ダッシュボードのひな形を本物の tick で動かすと、p1 の看板と p2 の表示灯を手動で書く。 */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void dashboardSnippetDrivesSignAndLamp(GameTestHelper h) {
        BlockPos signPos = new BlockPos(3, 1, 3), lampPos = new BlockPos(4, 1, 1);
        h.setBlock(signPos, SinguloBlocks.HOLO_SIGN.get().defaultBlockState().setValue(HoloSignBlock.FACING, Direction.NORTH));
        h.setBlock(lampPos, SinguloBlocks.STATUS_LAMP.get().defaultBlockState().setValue(StatusLampBlock.FACING, Direction.UP));
        HoloSignBlockEntity sign = h.getBlockEntity(signPos, HoloSignBlockEntity.class);
        String code = snippets().stream().filter(s -> s[0].equals("dashboard")).findFirst().orElseThrow()[1];
        controller(h, new BlockPos(1, 1, 1), UUID.randomUUID(), code,
                List.of(new Named("p1", h.absolutePos(signPos)), new Named("p2", h.absolutePos(lampPos))));
        h.succeedWhen(() -> {
            BlockState lamp = h.getBlockState(lampPos);
            h.assertTrue(sign.manual() && sign.text().equals("Factory") && sign.status() != StatusProbe.Status.NONE,
                    "看板を書いていない: " + sign.text() + " " + sign.status());
            h.assertTrue(lamp.getValue(StatusLampBlock.MANUAL) && lamp.getValue(StatusLampBlock.STATUS) == sign.status(),
                    "表示灯が看板と同じ色でない: " + lamp);
        });
    }

    /** サーバー全体の実行の枠で順番が回ってこなかった tick は、動いていないので電力を使わない。動いた tick には使う。 */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void controllerUsesNoPowerOnTicksWithoutATurn(GameTestHelper h) {
        BlockPos at = new BlockPos(2, 1, 2);
        var be = controller(h, at, UUID.randomUUID(), "wait(1000)\n", List.of());
        h.succeedWhen(() -> {
            h.assertTrue(be.status() == FactoryControllerBlockEntity.S_WAITING, "待ちに入らない: " + be.status() + " " + be.message());
            var server = h.getLevel().getServer();
            int tick = server.getTickCount();
            ProgramServerBudget budget = ProgramServerBudget.get(server);
            while (budget.tryExecute(tick)) { }                       // この tick の枠を使い切る
            long before = be.stored();
            FactoryControllerBlockEntity.serverTick(h.getLevel(), h.absolutePos(at), h.getBlockState(at), be);
            h.assertTrue(be.stored() == before, "順番が来なかったのに電力を使った: " + before + " -> " + be.stored());
            h.assertTrue(be.stored() < FactoryControllerBlockEntity.CAPACITY, "動いた tick に電力を使っていない");
        });
    }

    /** 誤り: 行と鍵を覚え、灯を消す。止める（電源）と信号も消える。 */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void controllerStopsOnErrorAndPowerOff(GameTestHelper h) {
        BlockPos at = new BlockPos(2, 1, 2);
        var be = controller(h, at, UUID.randomUUID(), "emit('all', 4)\nmine('p1')\n", List.of());
        h.succeedWhen(() -> {
            h.assertTrue(be.status() == FactoryControllerBlockEntity.S_ERROR && be.failure() != null
                    && be.failure().key().equals("not_here") && be.line() == 2, "2行目の not_here で止まらない: " + be.message());
            h.assertTrue(be.output(Direction.EAST) == 4, "誤りの前の信号が消えた");
            h.assertTrue(!h.getBlockState(at).getValue(io.github.genichimaruo.singulo.machine.AbstractMachineBlock.LIT), "止まったのに灯が点いている");
        });
    }

    /** 画面: 持ち主は開け、ほかの人は開けず（ボタンも効かない）、離れると閉じる。壊すとカードを落として中を空ける。 */
    @GameTest(template = EMPTY)
    public static void controllerMenuChecksOwnerAndBreakDropsCards(GameTestHelper h) {
        var owner = TestScope.player(h);
        var stranger = TestScope.player(h);
        BlockPos at = new BlockPos(2, 1, 2);
        var be = controller(h, at, owner.getUUID(), "say(1)", List.of(new Named("here", h.absolutePos(at.east()))));
        owner.setPos(Vec3.atCenterOf(be.getBlockPos()));
        stranger.setPos(Vec3.atCenterOf(be.getBlockPos()));
        var menu = new FactoryControllerMenu(1, owner.getInventory(), be.getBlockPos(), be.items(), be.data());
        owner.containerMenu = menu;
        h.assertTrue(menu.stillValid(owner) && menu.clickMenuButton(owner, FactoryControllerBlockEntity.BUTTON_WATCH_ON), "持ち主が使えない");
        h.assertTrue(menu.clickMenuButton(owner, FactoryControllerBlockEntity.BUTTON_TOGGLE) && !be.enabled()
                && !menu.clickMenuButton(owner, FactoryControllerBlockEntity.BUTTON_TOGGLE) && !be.enabled(), "電源のボタンが効かないか、続けて押せた");
        h.assertTrue(be.status() == FactoryControllerBlockEntity.S_OFF, "止めたのに止まっていない");
        var other = new FactoryControllerMenu(2, stranger.getInventory(), be.getBlockPos(), be.items(), be.data());
        h.assertTrue(!other.stillValid(stranger) && !other.clickMenuButton(stranger, FactoryControllerBlockEntity.BUTTON_RESTART)
                && !be.enabled(), "ほかの人がボタンを押せた");
        other.saveProgram(stranger, "emit('all', 15)");
        h.assertTrue(ProgramCardItem.source(be.items().getStackInSlot(FactoryControllerBlockEntity.SLOT_PROGRAM)).equals("say(1)"),
                "ほかの人がカードを書き換えた");
        menu.saveProgram(owner, "say(2)");
        h.assertTrue(ProgramCardItem.source(be.items().getStackInSlot(FactoryControllerBlockEntity.SLOT_PROGRAM)).equals("say(2)"),
                "持ち主の保存が効かない");
        owner.setPos(Vec3.atCenterOf(be.getBlockPos()).add(40, 0, 0));
        h.assertTrue(!menu.stillValid(owner), "離れても画面が開いたまま");
        owner.setPos(Vec3.atCenterOf(be.getBlockPos()));
        h.getLevel().destroyBlock(h.absolutePos(at), false);
        h.assertTrue(!menu.stillValid(owner), "壊したあとも画面が開いたまま");
        h.assertTrue(h.getBlockState(at.above()).isAir(), "下の段を壊しても上の段が残った");
        boolean empty = true;
        for (int i = 0; i < FactoryControllerBlockEntity.SLOTS; i++) empty &= be.items().getStackInSlot(i).isEmpty();
        var drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(at)).inflate(2));
        h.assertTrue(empty && drops.stream().anyMatch(e -> e.getItem().is(SinguloItems.PROGRAM_CARD.get()))
                && drops.stream().anyMatch(e -> e.getItem().is(SinguloItems.WORK_LOCATION_CARD.get())), "壊してもカードを落とさないか、中に残った");
        owner.containerMenu = owner.inventoryMenu;
        h.succeed();
    }

    /** プログラムカードの写し: 書いたカードと白紙で、同じプログラムのカードが2枚。2枚とも書いた・2枚とも白紙なら合わない。 */
    @GameTest(template = EMPTY)
    public static void programCardCopyNeedsOneWrittenAndOneBlank(GameTestHelper h) {
        var level = h.getLevel();
        var recipe = level.recipeAccess().byKey(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, Singulo.id("crafting/program_card_copy"))).orElseThrow();
        CraftingRecipe r = (CraftingRecipe) recipe.value();
        ItemStack written = new ItemStack(SinguloItems.PROGRAM_CARD.get());
        ProgramCardItem.setSource(written, "say('copy')");
        ItemStack blank = new ItemStack(SinguloItems.PROGRAM_CARD.get());
        var ok = CraftingInput.of(2, 1, List.of(blank, written));
        h.assertTrue(r.matches(ok, level), "書いたカードと白紙で合わない");
        ItemStack out = r.assemble(ok);
        h.assertTrue(out.getCount() == 1 && ProgramCardItem.source(out).equals("say('copy')"), "写しが違う: " + out);
        var left = r.getRemainingItems(ok);
        h.assertTrue(left.get(0).isEmpty() && ProgramCardItem.source(left.get(1)).equals("say('copy')"), "もとのカードが残らない: " + left);
        h.assertTrue(!r.matches(CraftingInput.of(2, 1, List.of(blank, blank.copy())), level), "白紙2枚で合った");
        h.assertTrue(!r.matches(CraftingInput.of(2, 1, List.of(written, written.copy())), level), "書いたカード2枚で合った");
        var plain = level.recipeAccess().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING,
                CraftingInput.of(2, 1, List.of(written, written.copy())), level);
        h.assertTrue(plain.isEmpty(), "ほかのレシピで写せた");
        h.succeed();
    }

    /**
     * 2ブロックの形と電力: 上の段にはブロックエンティティも電力の口もなく、信号も出さない。電力がなければ「電力がない」で止まって待ち、
     * 下の段の横から入れると動き出して電力を使う。上の段を壊すと両方が消え、アイテムは1つだけ落ちる。
     */
    @GameTest(template = EMPTY, timeoutTicks = 80)
    public static void controllerIsTwoBlocksTallAndNeedsPower(GameTestHelper h) {
        BlockPos at = new BlockPos(2, 1, 2), top = at.above();
        var be = controller(h, at, UUID.randomUUID(), "emit('all', 5)\nwait(1000)\n", List.of());
        be.setStoredForTest(0);
        var level = h.getLevel();
        h.assertTrue(h.getBlockState(top).is(SinguloBlocks.FACTORY_CONTROLLER.get())
                && h.getBlockState(top).getValue(FactoryControllerBlock.HALF) == DoubleBlockHalf.UPPER
                && level.getBlockEntity(h.absolutePos(top)) == null, "上の段がないか、ブロックエンティティを持つ");
        h.assertTrue(io.github.genichimaruo.singulo.test.harness.TestEnergy.find(level, h.absolutePos(top), Direction.EAST) == null,
                "上の段から電力が入る");
        h.assertTrue(be.status() == FactoryControllerBlockEntity.S_NO_POWER, "電力がないのに止まらない: " + be.status());
        BlockPos lower = h.absolutePos(at), upper = h.absolutePos(top);
        h.startSequence()
                .thenExecuteAfter(10, () -> {
                    h.assertTrue(be.status() == FactoryControllerBlockEntity.S_NO_POWER && be.output(Direction.DOWN) == 0
                            && !h.getBlockState(at).getValue(io.github.genichimaruo.singulo.machine.AbstractMachineBlock.LIT), "電力がないのに動いた");
                    var energy = io.github.genichimaruo.singulo.test.harness.TestEnergy.find(level, lower, Direction.EAST);
                    h.assertTrue(energy != null && energy.receiveEnergy(5_000, false) == FactoryControllerBlockEntity.MAX_INTAKE
                            && energy.extractEnergy(10, false) == 0, "下の段の横から電力が入らないか、取り出せた");
                })
                .thenWaitUntil(() -> h.assertTrue(be.output(Direction.DOWN) == 5,
                        "電力を入れても動かない: " + be.status() + " " + be.stored() + " " + be.message()))
                .thenExecute(() -> {
                    h.assertTrue(be.output(Direction.EAST) == 5 && be.output(Direction.UP) == 0, "all の面が違う");
                    h.assertTrue(be.stored() < FactoryControllerBlockEntity.MAX_INTAKE, "動いても電力を使わない: " + be.stored());
                    h.assertTrue(level.getSignal(lower, Direction.UP) == 5 && level.getSignal(lower, Direction.DOWN) == 0,
                            "下の段の面の信号が違う: " + level.getSignal(lower, Direction.UP) + " " + level.getSignal(lower, Direction.DOWN));
                    for (Direction d : Direction.values()) h.assertTrue(level.getSignal(upper, d) == 0, "上の段が信号を出した: " + d);
                    level.destroyBlock(upper, true);
                    h.assertTrue(h.getBlockState(at).isAir() && h.getBlockState(top).isAir(), "上の段を壊しても下の段が残った");
                    long items = level.getEntitiesOfClass(ItemEntity.class, new AABB(lower).inflate(3)).stream()
                            .filter(e -> e.getItem().is(SinguloBlocks.FACTORY_CONTROLLER.get().asItem())).mapToInt(e -> e.getItem().getCount()).sum();
                    h.assertTrue(items == 1, "落ちたターミナルの数が違う: " + items);
                    controller(h, at, UUID.randomUUID(), "", List.of());
                    var player = TestScope.player(h);
                    player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                    player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    player.gameMode.destroyBlock(upper);
                    h.assertTrue(h.getBlockState(at).isAir() && h.getBlockState(top).isAir(), "Bare-hand removal left half of the terminal");
                    long after = level.getEntitiesOfClass(ItemEntity.class, new AABB(lower).inflate(3)).stream()
                            .filter(e -> e.getItem().is(SinguloBlocks.FACTORY_CONTROLLER.get().asItem())).mapToInt(e -> e.getItem().getCount()).sum();
                    h.assertTrue(after == items, "Breaking the screen without a pickaxe dropped the controller");
                })
                .thenSucceed();
    }

    /** 範囲の装置の数は 128 台まで（近い順）。 */
    @GameTest(template = EMPTY)
    public static void controllerListsAtMostTheNearestMachines(GameTestHelper h) {
        List<BlockPos> sites = new ArrayList<>();
        for (int i = 0; i < FactoryControllerBlockEntity.MAX_MACHINES + 8; i++) sites.add(new BlockPos(1 + i % 7, 1 + i / 49, 1 + i / 7 % 7));
        for (BlockPos p : sites) h.setBlock(p, SinguloBlocks.DRONE_STATION.get());
        var be = controller(h, new BlockPos(0, 1, 0), UUID.randomUUID(), "", List.of());
        Object list = be.call("machines", List.of());
        Object power = be.call("power", List.of());
        h.assertTrue(((Values.PList) list).items().size() == FactoryControllerBlockEntity.MAX_MACHINES
                && (Long) field(power, "machines") >= sites.size(), "一覧の上限か数が違う");
        var center = be.getBlockPos();
        var order = java.util.Comparator.comparingDouble((BlockPos pos) -> pos.distSqr(center)).thenComparing(BlockPos::compareTo);
        var positions = ((Values.PList) list).items().stream().map(entry -> ((Values.Pos) field(entry, "pos")).block()).toList();
        h.assertTrue(positions.equals(positions.stream().distinct().sorted(order).toList()), "同じ距離の装置の順か重複が違う");
        for (BlockPos p : sites) {
            var pos = h.absolutePos(p);
            h.assertTrue(positions.contains(pos) || order.compare(pos, positions.getLast()) > 0, "近い装置が一覧から漏れた " + pos);
            h.setBlock(p, Blocks.AIR);
        }
        h.succeed();
    }
}
