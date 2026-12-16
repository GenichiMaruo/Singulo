package io.github.genichimaruo.singulo.registry;

import com.mojang.serialization.Codec;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.construction.RecordedStructure;
import io.github.genichimaruo.singulo.item.UsesData;
import java.util.function.Supplier;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class SinguloComponents {
    public static final DeferredRegister.DataComponents REGISTER = DeferredRegister.createDataComponents(net.minecraft.core.registries.Registries.DATA_COMPONENT_TYPE, Singulo.MODID);

    /** 使用回数（遺構回収物・復元品・触媒・型の欠片）。 */
    public static final Supplier<DataComponentType<UsesData>> USES = REGISTER.registerComponentType("uses",
            b -> b.persistent(UsesData.CODEC).networkSynchronized(UsesData.STREAM_CODEC));

    /** 道具に蓄えた電力（FE）。 */
    public static final Supplier<DataComponentType<Integer>> ENERGY = REGISTER.registerComponentType("energy",
            b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));

    /** 携帯型アンドロイド印刷機（Mk2）が次に印刷する組の番号（0.21.0）。 */
    public static final Supplier<DataComponentType<Integer>> PRINTER_NEXT = REGISTER.registerComponentType("printer_next",
            b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));

    /** 設計メモリに記録したアンドロイドの改良（0.24.0。改良台で上げる）。 */
    public static final Supplier<DataComponentType<io.github.genichimaruo.singulo.android.AndroidUpgrades>> ANDROID_UPGRADES =
            REGISTER.registerComponentType("android_upgrades", b -> b.persistent(io.github.genichimaruo.singulo.android.AndroidUpgrades.CODEC)
                    .networkSynchronized(io.github.genichimaruo.singulo.android.AndroidUpgrades.STREAM_CODEC));

    /** 3種類以上の元ブロックから作った圧縮ブロックLv1（混成ボーナスの対象）。 */
    public static final Supplier<DataComponentType<Boolean>> MIXED_SOURCE = REGISTER.registerComponentType("mixed_source",
            b -> b.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));

    /** 重力操作道具のモード（GravityMode の番号）。 */
    public static final Supplier<DataComponentType<Integer>> GRAVITY_MODE = REGISTER.registerComponentType("gravity_mode",
            b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));

    /** エキゾチック物質を使う道具の残量（tick）。 */
    public static final Supplier<DataComponentType<Integer>> EXOTIC_CHARGE = REGISTER.registerComponentType("exotic_charge",
            b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));

    /** 重力閉じ込めタンクに入っているダークマター（mB）。 */
    public static final Supplier<DataComponentType<Integer>> DARK_MATTER = REGISTER.registerComponentType("dark_matter",
            b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));

    /** ワームホールの口の対と生まれた時刻。 */
    public static final Supplier<DataComponentType<io.github.genichimaruo.singulo.wormhole.WormholeData>> WORMHOLE =
            REGISTER.registerComponentType("wormhole", b -> b.persistent(io.github.genichimaruo.singulo.wormhole.WormholeData.CODEC)
                    .networkSynchronized(io.github.genichimaruo.singulo.wormhole.WormholeData.STREAM_CODEC));

    /** 重力操作道具の範囲（true なら前方の円錐、false なら視線上の1体）。 */
    public static final Supplier<DataComponentType<Boolean>> CONE = REGISTER.registerComponentType("cone",
            b -> b.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));

    /** 流体の見本（作業の自動化で、液体・ガスを物のように扱う目印）の、流体の種類と量。 */
    public static final Supplier<DataComponentType<net.neoforged.neoforge.fluids.SimpleFluidContent>> FLUID_SAMPLE =
            REGISTER.registerComponentType("fluid_sample", b -> b.persistent(net.neoforged.neoforge.fluids.SimpleFluidContent.CODEC)
                    .networkSynchronized(net.neoforged.neoforge.fluids.SimpleFluidContent.STREAM_CODEC));

    /** 液体のドローン発着ポートを壊したときに、アイテムへ写す送るタンク・受け取りのタンクの中身（置き直すと戻る）。 */
    public static final Supplier<DataComponentType<net.neoforged.neoforge.fluids.SimpleFluidContent>> PORT_SEND_FLUID =
            REGISTER.registerComponentType("port_send_fluid", b -> b.persistent(net.neoforged.neoforge.fluids.SimpleFluidContent.CODEC)
                    .networkSynchronized(net.neoforged.neoforge.fluids.SimpleFluidContent.STREAM_CODEC));
    public static final Supplier<DataComponentType<net.neoforged.neoforge.fluids.SimpleFluidContent>> PORT_RECEIVE_FLUID =
            REGISTER.registerComponentType("port_receive_fluid", b -> b.persistent(net.neoforged.neoforge.fluids.SimpleFluidContent.CODEC)
                    .networkSynchronized(net.neoforged.neoforge.fluids.SimpleFluidContent.STREAM_CODEC));

    /** 事象の地平線倉庫の中身（1種類の物の見本と、個数）。壊したときにアイテムへ写し、置き直すと戻る。 */
    public static final Supplier<DataComponentType<net.minecraft.world.item.component.ItemContainerContents>> VAULT_ITEM =
            REGISTER.registerComponentType("vault_item", b -> b.persistent(net.minecraft.world.item.component.ItemContainerContents.CODEC)
                    .networkSynchronized(net.minecraft.world.item.component.ItemContainerContents.STREAM_CODEC));
    public static final Supplier<DataComponentType<Long>> VAULT_COUNT =
            REGISTER.registerComponentType("vault_count", b -> b.persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG));

    /** 液体カプセル（ドローンで液体を運ぶ梱包）の中身。 */
    public static final Supplier<DataComponentType<net.neoforged.neoforge.fluids.SimpleFluidContent>> CAPSULE_FLUID =
            REGISTER.registerComponentType("capsule_fluid", b -> b.persistent(net.neoforged.neoforge.fluids.SimpleFluidContent.CODEC)
                    .networkSynchronized(net.neoforged.neoforge.fluids.SimpleFluidContent.STREAM_CODEC));

    /** 液体キャニスターの中身。 */
    public static final Supplier<DataComponentType<net.neoforged.neoforge.fluids.SimpleFluidContent>> CANISTER_FLUID =
            REGISTER.registerComponentType("canister_fluid", b -> b.persistent(net.neoforged.neoforge.fluids.SimpleFluidContent.CODEC)
                    .networkSynchronized(net.neoforged.neoforge.fluids.SimpleFluidContent.STREAM_CODEC));

    /** 化学物質の見本（Mekanism の化学物質を、作業の自動化で物のように扱う目印）の、化学物質の ID と量。 */
    public static final Supplier<DataComponentType<io.github.genichimaruo.singulo.android.work.ChemicalSamples.Content>> CHEMICAL_SAMPLE =
            REGISTER.registerComponentType("chemical_sample", b -> b.persistent(io.github.genichimaruo.singulo.android.work.ChemicalSamples.Content.CODEC)
                    .networkSynchronized(io.github.genichimaruo.singulo.android.work.ChemicalSamples.Content.STREAM_CODEC));

    public static final Supplier<DataComponentType<String>> CONSTRUCTION_KIND = REGISTER.registerComponentType("construction_kind",
            b -> b.persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8));
    /** プリセットにない機械の設計寸法。既存の設計図の holo_size は引き続き選択肢の番号。 */
    public static final Supplier<DataComponentType<Integer>> CONSTRUCTION_SIZE = REGISTER.registerComponentType("construction_size",
            b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));
    /** 下位2ビットは機械図の回転、ビット2は左右反転。自由建築の回転は従来どおり holo_size。 */
    public static final Supplier<DataComponentType<Integer>> CONSTRUCTION_TRANSFORM = REGISTER.registerComponentType("construction_transform",
            b -> b.persistent(Codec.intRange(0, 7)).networkSynchronized(ByteBufCodecs.VAR_INT));
    /** 自由建築の選択中の始点・奥行き方向と、記録し終えた設計図。 */
    public static final Supplier<DataComponentType<GlobalPos>> CONSTRUCTION_CORNER = REGISTER.registerComponentType("construction_corner",
            b -> b.persistent(GlobalPos.CODEC).networkSynchronized(GlobalPos.STREAM_CODEC));
    public static final Supplier<DataComponentType<GlobalPos>> CONSTRUCTION_END = REGISTER.registerComponentType("construction_end",
            b -> b.persistent(GlobalPos.CODEC).networkSynchronized(GlobalPos.STREAM_CODEC));
    public static final Supplier<DataComponentType<Direction>> CONSTRUCTION_BACK = REGISTER.registerComponentType("construction_back",
            b -> b.persistent(Direction.CODEC).networkSynchronized(Direction.STREAM_CODEC));
    public static final Supplier<DataComponentType<RecordedStructure>> CONSTRUCTION_RECORD = REGISTER.registerComponentType("construction_record",
            b -> b.persistent(RecordedStructure.CODEC).networkSynchronized(RecordedStructure.STREAM_CODEC));
    /** ホロ投影機で選んでいる大きさ（選択肢の番号）。 */
    public static final Supplier<DataComponentType<Integer>> HOLO_SIZE = REGISTER.registerComponentType("holo_size",
            b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));

    /** 探索コンパスの調整段階（探せる遺構の数、1〜4）。 */
    public static final Supplier<DataComponentType<Integer>> COMPASS_LEVEL = REGISTER.registerComponentType("compass_level",
            b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));

    /** 探索コンパスを地下アンドロイド研究所の保管庫で調整したか（機体格納庫も探せる）。 */
    public static final Supplier<DataComponentType<Boolean>> COMPASS_HANGAR = REGISTER.registerComponentType("compass_hangar",
            b -> b.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));

    /** ニュートリノ・スキャナーの感度の段階（1〜3）。 */
    public static final Supplier<DataComponentType<Integer>> SCANNER_TIER = REGISTER.registerComponentType("scanner_tier",
            b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));

    /** 触媒安定化剤を使った触媒（もう使えない）。 */
    public static final Supplier<DataComponentType<Boolean>> STABILIZED = REGISTER.registerComponentType("stabilized",
            b -> b.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));

    /** 無限の触媒のティア。 */
    public static final Supplier<DataComponentType<Integer>> CATALYST_TIER = REGISTER.registerComponentType("catalyst_tier",
            b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));

    /** フードカートリッジのペースト（種類と量）。 */
    public static final Supplier<DataComponentType<io.github.genichimaruo.singulo.food.FoodPaste.Content>> FOOD_PASTE =
            REGISTER.registerComponentType("food_paste", b -> b.persistent(io.github.genichimaruo.singulo.food.FoodPaste.Content.CODEC)
                    .networkSynchronized(io.github.genichimaruo.singulo.food.FoodPaste.Content.STREAM_CODEC));

    /** プログラムカードに書いたプログラムの文（0.24.0）。 */
    public static final Supplier<DataComponentType<String>> PROGRAM = REGISTER.registerComponentType("program",
            b -> b.persistent(Codec.string(0, io.github.genichimaruo.singulo.android.program.Program.MAX_SOURCE))
                    .networkSynchronized(ByteBufCodecs.stringUtf8(io.github.genichimaruo.singulo.android.program.Program.MAX_SOURCE)));

    /** 廃棄フィルターモジュールの設定。モードと、モードごとの一覧（0.29.0）。 */
    public static final Supplier<DataComponentType<io.github.genichimaruo.singulo.construction.DiscardFilter>> DISCARD_FILTER =
            REGISTER.registerComponentType("discard_filter", b -> b.persistent(io.github.genichimaruo.singulo.construction.DiscardFilter.CODEC)
                    .networkSynchronized(io.github.genichimaruo.singulo.construction.DiscardFilter.STREAM_CODEC));

    private SinguloComponents() {}
}
