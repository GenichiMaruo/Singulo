package io.github.genichimaruo.singulo.test.android;

import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.STATION;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.item;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.worker;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** アンドロイドの装備、持ち物の収納、資材の持ち運び。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidEquipmentGameTests {
    private static final String EMPTY = "empty";

    private AndroidEquipmentGameTests() {}

    /** タンクの画面: 水入りバケツでクリックするとタンクに入り（空のバケツが残る）、空のバケツで汲み、捨てるボタンで空になる。 */

    /** バッテリーアップグレード1個につき充電の満タンが50%増え、外すと満タンに合わせて減る。 */

    /**
     * バックパックのティア: 12・18・24 の枠が作業で使える。ティアより後ろの枠（旧版の24枠で入れた物）は消さず、作業には使わない。
     * 中身が入ったままでも、中身が収まるバックパックへは付け替えられ、収まらないものへは付け替えられない。
     */

    /** 持ち物は位置ごと保存する（空きスロットがあってもずれない）。0.6.0 の保存も、装甲板を装甲板の場所へ戻す。 */

    /** 通常の持ち物が満杯のとき、作業物資は外付けバックパックに収まり、後続の工程で取り出せる。 */
    @GameTest(template = EMPTY)
    public static void externalBackpackStoresAndSuppliesWorkCargo(GameTestHelper helper) {
        BladeAndroid android = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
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

    /** 作業の持ち物: 同じ物は1つのスタックにまとまる（半端なスタックに分かれたままにしない）。入れるときも、使ったあとも。 */

    /** 持ち物とバックパックの中の並べ替え: 同じ物はまとめ、物の ID の順に前から詰める。 */

    /**
     * 「預ける」: 近くのチェストまで行って、持ち物を入れる。近くに箱がなければ行かない。
     * 箱を探す範囲（横12・縦4）には、となりのテストの場所のチェストも入りうるので、「箱がない」場合は、どのテストの場所の
     * 高さよりも上（30ブロック上の宙）で確かめてから、テストの場所に戻して、置いたチェストへ預けに行かせる。
     */

    /** A full nearby chest must not mask another storage that can accept the cargo. */

    /** Supply ports route cargo to adjacent storage instead of exposing their own inventory. */
}
