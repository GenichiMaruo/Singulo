package io.github.genichimaruo.singulo.registry;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.ruin.HorizonBolt;
import io.github.genichimaruo.singulo.ruin.HorizonWarden;
import io.github.genichimaruo.singulo.ruin.SecurityDrone;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class SinguloEntities {
    public static final DeferredRegister<EntityType<?>> REGISTER = DeferredRegister.create(Registries.ENTITY_TYPE, Singulo.MODID);

    public static final Supplier<EntityType<SecurityDrone>> SECURITY_DRONE = REGISTER.register("security_drone",
            () -> EntityType.Builder.of(SecurityDrone::new, MobCategory.MONSTER).notInPeaceful()
                    .sized(0.6F, 0.6F).clientTrackingRange(8).build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("security_drone"))));

    /** 輸送ドローン（ドローン・ステーションが印刷する）。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.drone.CargoDrone>> CARGO_DRONE = REGISTER.register("cargo_drone",
            () -> EntityType.Builder.of(io.github.genichimaruo.singulo.drone.CargoDrone::new, MobCategory.MISC)
                    .sized(0.75F, 1.0F).clientTrackingRange(10).updateInterval(2).fireImmune().build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("cargo_drone"))));

    /** 地面に置いた携帯型アンドロイド印刷機（開いて印刷し、閉じて持ち物へ戻る）。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.android.PortablePrinterEntity>> PORTABLE_PRINTER = REGISTER.register(
            "portable_printer", () -> EntityType.Builder.<io.github.genichimaruo.singulo.android.PortablePrinterEntity>of(
                    io.github.genichimaruo.singulo.android.PortablePrinterEntity::new, MobCategory.MISC)
                    .sized(0.875F, 0.25F).clientTrackingRange(8).fireImmune().build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("portable_printer"))));

    public static final Supplier<EntityType<HorizonWarden>> HORIZON_WARDEN = REGISTER.register("horizon_warden",
            () -> EntityType.Builder.of(HorizonWarden::new, MobCategory.MONSTER).notInPeaceful()
                    .sized(1.4F, 3.2F).clientTrackingRange(10).fireImmune().build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("horizon_warden"))));

    public static final Supplier<EntityType<HorizonBolt>> HORIZON_BOLT = REGISTER.register("horizon_bolt",
            () -> EntityType.Builder.<HorizonBolt>of(HorizonBolt::new, MobCategory.MISC)
                    .sized(0.3F, 0.3F).clientTrackingRange(6).updateInterval(2).build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("horizon_bolt"))));

    /** 投げたブラックホール爆弾。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.reactor.BlackHoleBomb>> BLACK_HOLE_BOMB = REGISTER.register(
            "black_hole_bomb", () -> EntityType.Builder.<io.github.genichimaruo.singulo.reactor.BlackHoleBomb>of(
                    io.github.genichimaruo.singulo.reactor.BlackHoleBomb::new, MobCategory.MISC)
                    .sized(0.3F, 0.3F).clientTrackingRange(6).updateInterval(2).build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("black_hole_bomb"))));
    /** ブラックホール爆弾が開いた小さなブラックホール（保存しない）。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.reactor.MicroBlackHole>> MICRO_BLACK_HOLE = REGISTER.register(
            "micro_black_hole_entity", () -> EntityType.Builder.<io.github.genichimaruo.singulo.reactor.MicroBlackHole>of(
                    io.github.genichimaruo.singulo.reactor.MicroBlackHole::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F).clientTrackingRange(8).updateInterval(20).noSave().fireImmune()
                    .build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("micro_black_hole_entity"))));

    /** 設置型ブラックホール爆弾が開いたブラックホール（保存しない。大きく、飛ばされることもあるので遠くまで見せる）。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.reactor.ChargeBlackHole>> CHARGE_BLACK_HOLE = REGISTER.register(
            "charge_black_hole", () -> EntityType.Builder.<io.github.genichimaruo.singulo.reactor.ChargeBlackHole>of(
                    io.github.genichimaruo.singulo.reactor.ChargeBlackHole::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F).clientTrackingRange(12).updateInterval(20).noSave().fireImmune()
                    .build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("charge_black_hole"))));

    /** ホライズン・ウォーデンの小型の特異点（保存しない）。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.ruin.WardenSingularity>> WARDEN_SINGULARITY = REGISTER.register(
            "warden_singularity", () -> EntityType.Builder.<io.github.genichimaruo.singulo.ruin.WardenSingularity>of(
                    io.github.genichimaruo.singulo.ruin.WardenSingularity::new, MobCategory.MISC)
                    .sized(1.0F, 1.0F).clientTrackingRange(8).updateInterval(10).noSave().fireImmune()
                    .build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("warden_singularity"))));

    /** 研究棟のボス部屋の番人。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.ruin.EchoSentinel>> ECHO_SENTINEL = REGISTER.register(
            "echo_sentinel", () -> EntityType.Builder.of(io.github.genichimaruo.singulo.ruin.EchoSentinel::new, MobCategory.MONSTER).notInPeaceful()
                    .sized(0.9F, 2.4F).clientTrackingRange(10).fireImmune().build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("echo_sentinel"))));
    /** 封鎖培養施設のボス部屋の番人。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.ruin.GravityRemnant>> GRAVITY_REMNANT = REGISTER.register(
            "gravity_remnant", () -> EntityType.Builder.of(io.github.genichimaruo.singulo.ruin.GravityRemnant::new, MobCategory.MONSTER).notInPeaceful()
                    .sized(1.8F, 1.8F).clientTrackingRange(10).fireImmune().build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("gravity_remnant"))));
    /** 重力の澱が撃ち出す瓦礫。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.ruin.GravityDebris>> GRAVITY_DEBRIS = REGISTER.register(
            "gravity_debris", () -> EntityType.Builder.<io.github.genichimaruo.singulo.ruin.GravityDebris>of(
                    io.github.genichimaruo.singulo.ruin.GravityDebris::new, MobCategory.MISC)
                    .sized(0.6F, 0.6F).clientTrackingRange(6).updateInterval(2).build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("gravity_debris"))));

    /** リアクターの炉心に崩されて吸い込まれていくブロック（見た目だけ）。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.reactor.InfallingBlock>> INFALLING_BLOCK = REGISTER.register(
            "infalling_block", () -> EntityType.Builder.<io.github.genichimaruo.singulo.reactor.InfallingBlock>of(
                    io.github.genichimaruo.singulo.reactor.InfallingBlock::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F).clientTrackingRange(8).updateInterval(1).noSave().noSummon()
                    .build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("infalling_block"))));

    /** 沈んだ炉心区画のボス（体は部位 LeviathanSegment に分かれる）。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.ruin.ErgosphereLeviathan>> ERGOSPHERE_LEVIATHAN = REGISTER.register(
            "ergosphere_leviathan", () -> EntityType.Builder.of(io.github.genichimaruo.singulo.ruin.ErgosphereLeviathan::new, MobCategory.MONSTER).notInPeaceful()
                    .sized(2.2F, 2.2F).clientTrackingRange(12).updateInterval(1).fireImmune()
                    .build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("ergosphere_leviathan"))));
    /** 廃アンドロイド工場のボス部屋の番人。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.ruin.FoundryOverseer>> FOUNDRY_OVERSEER = REGISTER.register(
            "foundry_overseer", () -> EntityType.Builder.of(io.github.genichimaruo.singulo.ruin.FoundryOverseer::new, MobCategory.MONSTER).notInPeaceful()
                    .sized(2.4F, 2.4F).clientTrackingRange(12).fireImmune().build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("foundry_overseer"))));
    /** 前室の中ボス: 封じ込め搬送機（最終実験施設の格納庫）と、暴走した炉殻修理機（沈んだ炉心区画の整備場）。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.ruin.ContainmentHauler>> CONTAINMENT_HAULER = REGISTER.register(
            "containment_hauler", () -> EntityType.Builder.of(io.github.genichimaruo.singulo.ruin.ContainmentHauler::new, MobCategory.MONSTER).notInPeaceful()
                    .sized(2.2F, 1.9F).clientTrackingRange(10).fireImmune().build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("containment_hauler"))));
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.ruin.NineTails>> NINE_TAILS = REGISTER.register(
            "nine_tails", () -> EntityType.Builder.of(io.github.genichimaruo.singulo.ruin.NineTails::new, MobCategory.MONSTER)
                    .sized(io.github.genichimaruo.singulo.ruin.NineTails.WIDTH, io.github.genichimaruo.singulo.ruin.NineTails.HEIGHT)
                    .clientTrackingRange(12).updateInterval(1).fireImmune().build(net.minecraft.resources.ResourceKey.create(Registries.ENTITY_TYPE, Singulo.id("nine_tails"))));
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.ruin.HullRepairer>> HULL_REPAIRER = REGISTER.register(
            "hull_repairer", () -> EntityType.Builder.of(io.github.genichimaruo.singulo.ruin.HullRepairer::new, MobCategory.MONSTER).notInPeaceful()
                    .sized(1.6F, 1.4F).clientTrackingRange(10).fireImmune().build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("hull_repairer"))));
    /** 隠しボス（最終実験施設の封印コンソールで、終焉の記録を使うと目覚める）。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.ruin.LastArchivist>> LAST_ARCHIVIST = REGISTER.register(
            "last_archivist", () -> EntityType.Builder.of(io.github.genichimaruo.singulo.ruin.LastArchivist::new, MobCategory.MONSTER).notInPeaceful()
                    .sized(1.2F, 3.4F).clientTrackingRange(12).fireImmune().build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("last_archivist"))));

    /** 光刃型アンドロイド「ルミナ」（プレイヤーより少し小さい）。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.android.BladeAndroid>> BLADE_ANDROID = REGISTER.register(
            "blade_android", () -> EntityType.Builder.of(io.github.genichimaruo.singulo.android.BladeAndroid::new, MobCategory.MONSTER)
                    .sized(0.55F, 1.65F).eyeHeight(1.46F).clientTrackingRange(10).build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("blade_android"))));
    /** 鞭型アンドロイド「ヴェルナ」。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.android.WhipAndroid>> WHIP_ANDROID = REGISTER.register(
            "whip_android", () -> EntityType.Builder.of(io.github.genichimaruo.singulo.android.WhipAndroid::new, MobCategory.MONSTER)
                    .sized(0.55F, 1.65F).eyeHeight(1.46F).clientTrackingRange(10).build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("whip_android"))));
    /** 光剣型アンドロイド「ソレイユ」。 */
    /** 斧型アンドロイド「アルマ」とビット型アンドロイド「ノクス」（地下アンドロイド研究所の試作機）。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.android.AxeAndroid>> AXE_ANDROID = REGISTER.register(
            "axe_android", () -> EntityType.Builder.of(io.github.genichimaruo.singulo.android.AxeAndroid::new, MobCategory.MONSTER)
                    .sized(0.55F, 1.65F).eyeHeight(1.46F).clientTrackingRange(10).build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("axe_android"))));
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.android.BitAndroid>> BIT_ANDROID = REGISTER.register(
            "bit_android", () -> EntityType.Builder.of(io.github.genichimaruo.singulo.android.BitAndroid::new, MobCategory.MONSTER)
                    .sized(0.55F, 1.65F).eyeHeight(1.46F).clientTrackingRange(10).build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("bit_android"))));
    /** 射撃型アンドロイド「シエル」（まだクリエイティブでだけ出す）。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.android.GunnerAndroid>> GUNNER_ANDROID = REGISTER.register(
            "gunner_android", () -> EntityType.Builder.of(io.github.genichimaruo.singulo.android.GunnerAndroid::new, MobCategory.MONSTER)
                    .sized(0.55F, 1.65F).eyeHeight(1.46F).clientTrackingRange(10).build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("gunner_android"))));
    /** 刀型アンドロイド「ルージュ」（まだクリエイティブでだけ出す）。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.android.KatanaAndroid>> KATANA_ANDROID = REGISTER.register(
            "katana_android", () -> EntityType.Builder.of(io.github.genichimaruo.singulo.android.KatanaAndroid::new, MobCategory.MONSTER)
                    .sized(0.55F, 1.65F).eyeHeight(1.46F).clientTrackingRange(10).build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("katana_android"))));
    /** 放電型アンドロイド「エクレール」（覚醒したエルゴ球の大蛇の隠し報酬のメモリから印刷する）。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.android.SparkAndroid>> SPARK_ANDROID = REGISTER.register(
            "spark_android", () -> EntityType.Builder.of(io.github.genichimaruo.singulo.android.SparkAndroid::new, MobCategory.MONSTER)
                    .sized(0.55F, 1.65F).eyeHeight(1.46F).clientTrackingRange(10).build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("spark_android"))));
    /** 換装型アンドロイド「ルナール」（機体格納庫の九尾の報酬のメモリから印刷する）。 */
    /** 支援型アンドロイド「メリス」（0.26.0。拠点防衛戦の報酬のメモリから印刷する）。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.android.MedicAndroid>> MEDIC_ANDROID = REGISTER.register(
            "medic_android", () -> EntityType.Builder.of(io.github.genichimaruo.singulo.android.MedicAndroid::new, MobCategory.MONSTER)
                    .sized(0.55F, 1.65F).eyeHeight(1.46F).clientTrackingRange(10).build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("medic_android"))));
    /** 大鎌型アンドロイド「エクリプス」（最後の記録者の光輪から作るメモリで印刷する）。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.android.ScytheAndroid>> SCYTHE_ANDROID = REGISTER.register(
            "scythe_android", () -> EntityType.Builder.of(io.github.genichimaruo.singulo.android.ScytheAndroid::new, MobCategory.MONSTER)
                    .sized(0.55F, 1.65F).eyeHeight(1.46F).clientTrackingRange(10).build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("scythe_android"))));
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.android.SaberAndroid>> SABER_ANDROID = REGISTER.register(
            "saber_android", () -> EntityType.Builder.of(io.github.genichimaruo.singulo.android.SaberAndroid::new, MobCategory.MONSTER)
                    .sized(0.55F, 1.65F).eyeHeight(1.46F).clientTrackingRange(10).build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("saber_android"))));
    /** 光剣型の斬撃波。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.android.ShiftAndroid>> SHIFT_ANDROID = REGISTER.register(
            "shift_android", () -> EntityType.Builder.of(io.github.genichimaruo.singulo.android.ShiftAndroid::new, MobCategory.MONSTER)
                    .sized(0.55F, 1.65F).eyeHeight(1.46F).clientTrackingRange(10).build(net.minecraft.resources.ResourceKey.create(Registries.ENTITY_TYPE, Singulo.id("shift_android"))));
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.android.AndroidCrescent>> ANDROID_CRESCENT = REGISTER.register(
            "android_crescent", () -> EntityType.Builder.<io.github.genichimaruo.singulo.android.AndroidCrescent>of(
                    io.github.genichimaruo.singulo.android.AndroidCrescent::new, MobCategory.MISC)
                    .sized(0.8F, 0.4F).clientTrackingRange(8).updateInterval(1).build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("android_crescent"))));
    /** アンドロイドが床から立てる光の柱。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.android.AndroidLaser>> ANDROID_LASER = REGISTER.register(
            "android_laser", () -> EntityType.Builder.<io.github.genichimaruo.singulo.android.AndroidLaser>of(
                    io.github.genichimaruo.singulo.android.AndroidLaser::new, MobCategory.MISC)
                    .sized(1.8F, 4.0F).clientTrackingRange(8).updateInterval(10).build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Singulo.id("android_laser"))));

    /** 実体として作っているが見た目は現象なので、Jade・WTHIT で名前を出さないもの。 */
    /** 九尾の飛び道具（尾の砲の弾・狐火・曲射の砲弾）。保存しない。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.ruin.NineTailsOrb>> NINE_TAILS_ORB = REGISTER.register(
            "nine_tails_orb", () -> EntityType.Builder.<io.github.genichimaruo.singulo.ruin.NineTailsOrb>of(
                    io.github.genichimaruo.singulo.ruin.NineTailsOrb::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F).clientTrackingRange(10).updateInterval(1).noSave().fireImmune()
                    .build(net.minecraft.resources.ResourceKey.create(Registries.ENTITY_TYPE, Singulo.id("nine_tails_orb"))));

    /** 防衛戦の降下ポッド（0.25.0。見た目だけ。保存しない）。 */
    public static final Supplier<EntityType<io.github.genichimaruo.singulo.raid.DropPod>> DROP_POD = REGISTER.register(
            "drop_pod", () -> EntityType.Builder.<io.github.genichimaruo.singulo.raid.DropPod>of(
                    io.github.genichimaruo.singulo.raid.DropPod::new, MobCategory.MISC)
                    .sized(1.1F, 1.8F).clientTrackingRange(10).updateInterval(1).noSave().noSummon().fireImmune()
                    .build(net.minecraft.resources.ResourceKey.create(Registries.ENTITY_TYPE, Singulo.id("drop_pod"))));

    public static java.util.List<EntityType<?>> hiddenFromTooltips() {
        return java.util.List.of(MICRO_BLACK_HOLE.get(), CHARGE_BLACK_HOLE.get(), WARDEN_SINGULARITY.get(), INFALLING_BLOCK.get(),
                ANDROID_CRESCENT.get(), ANDROID_LASER.get(), NINE_TAILS_ORB.get(), DROP_POD.get());
    }

    public static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(BLADE_ANDROID.get(), io.github.genichimaruo.singulo.android.RuinAndroid.createAttributes().build());
        event.put(WHIP_ANDROID.get(), io.github.genichimaruo.singulo.android.RuinAndroid.createAttributes().build());
        event.put(SABER_ANDROID.get(), io.github.genichimaruo.singulo.android.RuinAndroid.createAttributes().build());
        event.put(AXE_ANDROID.get(), io.github.genichimaruo.singulo.android.AxeAndroid.createAttributes().build());
        event.put(BIT_ANDROID.get(), io.github.genichimaruo.singulo.android.BitAndroid.createAttributes().build());
        event.put(GUNNER_ANDROID.get(), io.github.genichimaruo.singulo.android.GunnerAndroid.createAttributes().build());
        event.put(KATANA_ANDROID.get(), io.github.genichimaruo.singulo.android.KatanaAndroid.createAttributes().build());
        event.put(SPARK_ANDROID.get(), io.github.genichimaruo.singulo.android.SparkAndroid.createAttributes().build());
        event.put(SHIFT_ANDROID.get(), io.github.genichimaruo.singulo.android.ShiftAndroid.createAttributes().build());
        event.put(SCYTHE_ANDROID.get(), io.github.genichimaruo.singulo.android.ScytheAndroid.createAttributes().build());
        event.put(MEDIC_ANDROID.get(), io.github.genichimaruo.singulo.android.MedicAndroid.createAttributes().build());
        event.put(SECURITY_DRONE.get(), SecurityDrone.createAttributes().build());
        event.put(CARGO_DRONE.get(), io.github.genichimaruo.singulo.drone.CargoDrone.createAttributes().build());
        event.put(HORIZON_WARDEN.get(), HorizonWarden.createAttributes().build());
        event.put(CONTAINMENT_HAULER.get(), io.github.genichimaruo.singulo.ruin.ContainmentHauler.createAttributes().build());
        event.put(HULL_REPAIRER.get(), io.github.genichimaruo.singulo.ruin.HullRepairer.createAttributes().build());
        event.put(ECHO_SENTINEL.get(), io.github.genichimaruo.singulo.ruin.EchoSentinel.createAttributes().build());
        event.put(GRAVITY_REMNANT.get(), io.github.genichimaruo.singulo.ruin.GravityRemnant.createAttributes().build());
        event.put(ERGOSPHERE_LEVIATHAN.get(), io.github.genichimaruo.singulo.ruin.ErgosphereLeviathan.createAttributes().build());
        event.put(LAST_ARCHIVIST.get(), io.github.genichimaruo.singulo.ruin.LastArchivist.createAttributes().build());
        event.put(FOUNDRY_OVERSEER.get(), io.github.genichimaruo.singulo.ruin.FoundryOverseer.createAttributes().build());
        event.put(NINE_TAILS.get(), io.github.genichimaruo.singulo.ruin.NineTails.createAttributes().build());
    }

    private SinguloEntities() {}
}
