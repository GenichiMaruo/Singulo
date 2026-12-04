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
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** 作業途中の再読み込みと、作業者の引き継ぎ。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidWorkRecoveryGameTests {
    private static final String EMPTY = "empty";

    private AndroidWorkRecoveryGameTests() {}

    /** 一部製作済みで指令台と個体を再読込しても、最初の素材を二重に要求しない。 */

    /** 転送後も、持ち主の物を資材として戻さず、作業用の物とタンクを引き継ぐ。 */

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
        var water = new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1000);
        var lava = new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.LAVA, 500);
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
}
