package io.github.genichimaruo.singulo.test.android;

import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.STATION;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.item;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.worker;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.CHEST;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.CONSOLE;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.DELIVERY;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.RACK;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.delivered;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.workshop;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 加工機への材料・燃料の搬入と、完成品・使用済み触媒の回収。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidProcessingGameTests {
    private static final String EMPTY = "empty";

    private AndroidProcessingGameTests() {}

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

    /** 加工モード: かまどに原鉄を上から入れ、焼けた鉄インゴットを下から取り出して、納品口へ届ける。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidSmeltsInFurnace(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var level = helper.getLevel();
        BlockPos furnacePos = new BlockPos(0, 1, 3);
        helper.setBlock(furnacePos, net.minecraft.world.level.block.Blocks.FURNACE);
        net.minecraft.world.level.block.entity.FurnaceBlockEntity furnace = helper.getBlockEntity(furnacePos);
        furnace.setItem(1, new ItemStack(net.minecraft.world.item.Items.COAL, 4));
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(CHEST);
        chest.setItem(1, new ItemStack(net.minecraft.world.item.Items.RAW_IRON, 2));
        ItemStack loc = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(loc, level, helper.absolutePos(furnacePos),
                net.minecraft.world.level.block.Blocks.FURNACE);
        java.util.List<ItemStack> in = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        in.set(0, new ItemStack(net.minecraft.world.item.Items.RAW_IRON));
        ItemStack card = new ItemStack(item("recipe_card"));
        new io.github.genichimaruo.singulo.android.work.RecipeData(io.github.genichimaruo.singulo.android.work.RecipeData.MODE_PROCESSING, in,
                new ItemStack(net.minecraft.world.item.Items.IRON_INGOT), List.of()).write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = helper.getBlockEntity(RACK);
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
        io.github.genichimaruo.singulo.machine.MachineBlockEntity m = helper.getBlockEntity(at);
        helper.onEachTick(() -> m.energy().setEnergy(m.energy().getMaxEnergyStored()));
        m.items().insertItem(m.type().catalystSlot(), new ItemStack(item("time_crystal_catalyst"), 2), false);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(CHEST);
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
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = helper.getBlockEntity(RACK);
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
        io.github.genichimaruo.singulo.machine.MachineBlockEntity m = helper.getBlockEntity(at);
        helper.onEachTick(() -> m.energy().setEnergy(m.energy().getMaxEnergyStored()));
        ItemStack fresh = new ItemStack(item("time_crystal_catalyst"));
        int max = io.github.genichimaruo.singulo.item.UsesHelper.get(fresh).max();
        ItemStack worn = new ItemStack(item("time_crystal_catalyst"));
        worn.set(io.github.genichimaruo.singulo.registry.SinguloComponents.USES.get(),
                new io.github.genichimaruo.singulo.item.UsesData(max - 40_000, max, 0));       // 残り 40,000（モジュール1個ぶん）
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(CHEST);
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
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = helper.getBlockEntity(RACK);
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
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(CHEST);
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
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = helper.getBlockEntity(RACK);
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
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(CHEST);
        chest.setItem(1, new ItemStack(net.minecraft.world.item.Items.RAW_IRON, 2));
        ItemStack loc = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(loc, level, helper.absolutePos(furnacePos),
                net.minecraft.world.level.block.Blocks.FURNACE);
        java.util.List<ItemStack> in = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        in.set(0, new ItemStack(net.minecraft.world.item.Items.RAW_IRON));
        ItemStack card = new ItemStack(item("recipe_card"));
        io.github.genichimaruo.singulo.android.work.RecipeData.processing(in, new ItemStack(net.minecraft.world.item.Items.IRON_INGOT), List.of(),
                new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 2)).write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = helper.getBlockEntity(RACK);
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
        net.minecraft.world.level.block.entity.FurnaceBlockEntity furnace = helper.getBlockEntity(furnacePos);
        furnace.setItem(1, new ItemStack(net.minecraft.world.item.Items.OAK_LOG, 4));   // 下の面にも見える燃料の欄が埋まっていても見分ける
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(CHEST);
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
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = helper.getBlockEntity(RACK);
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
        net.minecraft.world.level.block.entity.FurnaceBlockEntity furnace = helper.getBlockEntity(furnacePos);
        furnace.setItem(1, new ItemStack(net.minecraft.world.item.Items.COAL, 4));
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(CHEST);
        chest.setItem(1, new ItemStack(net.minecraft.world.item.Items.RAW_IRON, 4));
        ItemStack loc = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(loc, level, helper.absolutePos(furnacePos),
                net.minecraft.world.level.block.Blocks.FURNACE);
        java.util.List<ItemStack> in = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        in.set(0, new ItemStack(net.minecraft.world.item.Items.RAW_IRON));
        ItemStack card = new ItemStack(item("recipe_card"));
        new io.github.genichimaruo.singulo.android.work.RecipeData(io.github.genichimaruo.singulo.android.work.RecipeData.MODE_PROCESSING, in,
                new ItemStack(net.minecraft.world.item.Items.IRON_INGOT), List.of()).write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = helper.getBlockEntity(RACK);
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

    /** 加工モードの燃料: かまどの燃料が切れていれば、素材置き場から記録した燃料（石炭）を取ってきて入れる。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidFetchesFuel(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var level = helper.getLevel();
        BlockPos furnacePos = new BlockPos(0, 1, 3);
        helper.setBlock(furnacePos, net.minecraft.world.level.block.Blocks.FURNACE);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(CHEST);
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
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = helper.getBlockEntity(RACK);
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

    /** 加工のバッチ投入では、充電10で原鉄を1個だけ投入し、その場で止まる。 */
    @GameTest(template = EMPTY)
    public static void processingStopsWhenChargeRunsOut(GameTestHelper helper) throws Exception {
        var console = workshop(helper, 0);
        var level = helper.getLevel();
        BlockPos furnacePos = new BlockPos(0, 1, 3);
        helper.setBlock(furnacePos, net.minecraft.world.level.block.Blocks.FURNACE);
        BladeAndroid a = worker(helper, false);
        a.setNoAi(true);
        CompoundTag saved = a.saveWithoutId(new CompoundTag());
        saved.putInt("charge", 10);
        a.load(saved);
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
        net.minecraft.world.level.block.entity.FurnaceBlockEntity furnace = helper.getBlockEntity(furnacePos);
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

    /** 副産物で満杯でも目的の品を持ち、私物・後続材料は守る。満杯の装置出力は抜き捨てない。 */
    @GameTest(template = EMPTY)
    public static void workOutputSurvivesFullCargo(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(level);
        a.moveTo(Vec3.atCenterOf(helper.absolutePos(STATION)));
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
        helper.assertTrue(kept && a.saveWorkState().getLong("progress") == 1, "目的の品を持たずに進捗を数えた");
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
        helper.assertTrue(a.saveWorkState().getLong("progress") == 1, "足元に落ちた品を取得済みと数えた");
        a.discard();
        helper.succeed();
    }
}
