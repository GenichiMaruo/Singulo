package io.github.genichimaruo.singulo.test.android;

import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.item;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.worker;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.CONSOLE;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.DELIVERY;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.delivered;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.workshop;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.android.work.RecipeData;
import io.github.genichimaruo.singulo.android.work.WorkJob;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 作業途中の再読み込みと、作業者の引き継ぎ。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidWorkRecoveryGameTests {
    private static final String EMPTY = "empty";

    private AndroidWorkRecoveryGameTests() {}

    /** 一部製作済みで指令台と個体を再読込しても、最初の素材を二重に要求しない。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidResumesCraftAfterReload(GameTestHelper helper) {
        var console = workshop(helper, 1);
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.STICK), 8,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(a.saveWorkState().getLong("crafted") > 0, "一部製作済みになるのを待つ"))
                .thenExecute(() -> {
                    CompoundTag saved = a.saveWithoutId(new CompoundTag());
                    CompoundTag controller = console.saveWithFullMetadata(helper.getLevel().registryAccess());
                    console.loadWithComponents(controller, helper.getLevel().registryAccess());
                    a.load(saved);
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
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(level);
        a.inventory().setItem(RuinAndroid.CARRY_START, new ItemStack(net.minecraft.world.item.Items.EMERALD));
        a.inventory().setItem(RuinAndroid.SLOT_TANK, new ItemStack(item("android_tank_upgrade")));
        a.assignWork(helper.absolutePos(CONSOLE), 1);
        a.addToCarry(new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 4));
        var water = new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1000);
        a.fillTanks(water, false);
        CompoundTag work = a.saveWorkState();
        BladeAndroid b = SinguloEntities.BLADE_ANDROID.get().create(level);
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

    @GameTest(template = EMPTY)
    public static void invalidWorkCursorReleasesSavedJob(GameTestHelper helper) {
        var android = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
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
        BladeAndroid android = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        android.inventory().setItem(RuinAndroid.SLOT_TANK, new ItemStack(item("android_tank_upgrade")));
        android.assignWork(helper.absolutePos(CONSOLE), 1);
        var water = new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1000);
        var lava = new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.LAVA, 500);
        android.fillTanks(water, false);
        android.fillTanks(lava, false);
        CompoundTag saved = android.saveWithoutId(new CompoundTag());
        CompoundTag chemical = saved.getList("chem_tanks", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(1);
        chemical.putString("id", "mekanism:oxygen");
        chemical.putLong("amount", 725);

        CompoundTag work = saved.getCompound("work_state");
        saved.remove("work_state");
        android.load(saved);
        helper.assertTrue(android.tankAmount(water) == 1000 && android.tankAmount(lava) == 500
                && android.chemAmount("mekanism:oxygen") == 725, "作業スナップショットがないセーブからタンクを復元できない");

        work.getList("tanks", net.minecraft.nbt.Tag.TAG_COMPOUND).remove(1);
        work.remove("chem_tanks");
        saved.put("work_state", work);
        android.load(saved);
        helper.assertTrue(android.tankAmount(water) == 1000 && android.tankAmount(lava) == 0
                && android.chemAmount("mekanism:oxygen") == 0, "作業スナップショットにないタンクに以前の中身が残った");
        android.discard();
        helper.succeed();
    }

    /** 1枠に2種類を投入できたと誤認せず、途中の再読込後は未投入の材料だけを入れる。 */
    @GameTest(template = EMPTY)
    public static void processingRemembersPartialInputs(GameTestHelper helper) throws Exception {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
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
}
