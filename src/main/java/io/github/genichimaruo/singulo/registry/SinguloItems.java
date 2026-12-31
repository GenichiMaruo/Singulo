package io.github.genichimaruo.singulo.registry;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.generated.GeneratedContent;
import io.github.genichimaruo.singulo.generated.GeneratedContent.BlockDef;
import io.github.genichimaruo.singulo.generated.GeneratedContent.ItemDef;
import io.github.genichimaruo.singulo.item.GravityGauntletItem;
import io.github.genichimaruo.singulo.item.GravitonManipulatorItem;
import io.github.genichimaruo.singulo.item.MetricDriveItem;
import io.github.genichimaruo.singulo.item.SinguloBlockItem;
import io.github.genichimaruo.singulo.item.SinguloItem;
import io.github.genichimaruo.singulo.item.UsesItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.SpawnEggItem;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class SinguloItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Singulo.MODID);

    /** 手持ちの道具（生成表ではなく専用クラスで作る）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.program.ProgramCardItem> PROGRAM_CARD = ITEMS.register(
            "program_card", registryId -> new io.github.genichimaruo.singulo.android.program.ProgramCardItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).stacksTo(1)));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.PortableJammerItem> PORTABLE_JAMMER = ITEMS.register(
            "portable_jammer", registryId -> new io.github.genichimaruo.singulo.item.PortableJammerItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.RARE), 4));
    public static final DeferredItem<GravityGauntletItem> INERTIAL_CONTROL_GAUNTLET = ITEMS.register(
            "inertial_control_gauntlet", registryId -> new GravityGauntletItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.UNCOMMON), 3));
    public static final DeferredItem<GravitonManipulatorItem> GRAVITON_MANIPULATOR = ITEMS.register(
            "graviton_manipulator", registryId -> new GravitonManipulatorItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.EPIC), 5));
    public static final DeferredItem<MetricDriveItem> METRIC_DRIVE = ITEMS.register(
            "metric_drive", registryId -> new MetricDriveItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.EPIC), 5));
    public static final DeferredItem<io.github.genichimaruo.singulo.wormhole.UnstableMouthItem> UNSTABLE_WORMHOLE_MOUTH = ITEMS.register(
            "unstable_wormhole_mouth", registryId -> new io.github.genichimaruo.singulo.wormhole.UnstableMouthItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.EPIC), 5));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.BlackHoleBombItem> BLACK_HOLE_BOMB = ITEMS.register(
            "black_hole_bomb", registryId -> new io.github.genichimaruo.singulo.item.BlackHoleBombItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.EPIC), 5));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.RelocationWrenchItem> RELOCATION_WRENCH = ITEMS.register(
            "relocation_wrench", registryId -> new io.github.genichimaruo.singulo.item.RelocationWrenchItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 1));
    /** 施設の建材の設計図（作業台で素材と並べると建材ができ、設計図は残る）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.item.BlueprintItem> BLUEPRINT_RUIN_PANELS = ITEMS.register(
            "blueprint_ruin_panels", registryId -> new io.github.genichimaruo.singulo.item.BlueprintItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 1));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.BlueprintItem> BLUEPRINT_PRISTINE_RUIN = ITEMS.register(
            "blueprint_pristine_ruin", registryId -> new io.github.genichimaruo.singulo.item.BlueprintItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 1));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.BlueprintItem> BLUEPRINT_RUIN_GLASS = ITEMS.register(
            "blueprint_ruin_glass", registryId -> new io.github.genichimaruo.singulo.item.BlueprintItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 1));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.BlueprintItem> BLUEPRINT_LIGHTING = ITEMS.register(
            "blueprint_lighting", registryId -> new io.github.genichimaruo.singulo.item.BlueprintItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 1));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.BlueprintItem> BLUEPRINT_LAB_BUILDING = ITEMS.register(
            "blueprint_lab_building", registryId -> new io.github.genichimaruo.singulo.item.BlueprintItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 1));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.BlueprintItem> BLUEPRINT_LAB_FURNITURE = ITEMS.register(
            "blueprint_lab_furniture", registryId -> new io.github.genichimaruo.singulo.item.BlueprintItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 1));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.BlueprintItem> BLUEPRINT_RAYLEIGH = ITEMS.register(
            "blueprint_rayleigh", registryId -> new io.github.genichimaruo.singulo.item.BlueprintItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 1));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.SettingsCardItem> SETTINGS_CARD = ITEMS.register(
            "settings_card", registryId -> new io.github.genichimaruo.singulo.item.SettingsCardItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 1));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.ShieldPermitItem> SHIELD_PERMIT = ITEMS.register(
            "shield_permit", registryId -> new io.github.genichimaruo.singulo.item.ShieldPermitItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.RARE), 5));
    public static final DeferredItem<io.github.genichimaruo.singulo.camera.PortableMonitorItem> PORTABLE_MONITOR = ITEMS.register(
            "portable_monitor", registryId -> new io.github.genichimaruo.singulo.camera.PortableMonitorItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).stacksTo(1), 1));
    public static final DeferredItem<io.github.genichimaruo.singulo.construction.ConstructionBlueprintItem> CONSTRUCTION_BLUEPRINT = ITEMS.register(
            "construction_blueprint", registryId -> new io.github.genichimaruo.singulo.construction.ConstructionBlueprintItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    /** 建設ステーションと露天採掘ステーションに積むモジュール（0.29.0）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.construction.StationModuleItem> WIRELESS_POWER_MODULE = ITEMS.register(
            "wireless_power_module", registryId -> new io.github.genichimaruo.singulo.construction.StationModuleItem(io.github.genichimaruo.singulo.construction.StationModuleItem.Kind.WIRELESS_POWER, new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<io.github.genichimaruo.singulo.construction.StationModuleItem> MINING_SPEED_MODULE = ITEMS.register(
            "mining_speed_module", registryId -> new io.github.genichimaruo.singulo.construction.StationModuleItem(io.github.genichimaruo.singulo.construction.StationModuleItem.Kind.MINING_SPEED, new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<io.github.genichimaruo.singulo.construction.StationModuleItem> ANTIGRAVITY_MODULE = ITEMS.register(
            "antigravity_module", registryId -> new io.github.genichimaruo.singulo.construction.StationModuleItem(io.github.genichimaruo.singulo.construction.StationModuleItem.Kind.ANTIGRAVITY, new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<io.github.genichimaruo.singulo.construction.StationModuleItem> DISCARD_FILTER_MODULE = ITEMS.register(
            "discard_filter_module", registryId -> new io.github.genichimaruo.singulo.construction.StationModuleItem(io.github.genichimaruo.singulo.construction.StationModuleItem.Kind.DISCARD_FILTER, new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).stacksTo(1)));
    public static final DeferredItem<io.github.genichimaruo.singulo.construction.StationModuleItem> ORE_EXTRACTION_MODULE = ITEMS.register(
            "ore_extraction_module", registryId -> new io.github.genichimaruo.singulo.construction.StationModuleItem(io.github.genichimaruo.singulo.construction.StationModuleItem.Kind.ORE_EXTRACTION, new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<io.github.genichimaruo.singulo.construction.StationModuleItem> MASS_PELLET_MODULE = ITEMS.register(
            "mass_pellet_module", registryId -> new io.github.genichimaruo.singulo.construction.StationModuleItem(io.github.genichimaruo.singulo.construction.StationModuleItem.Kind.MASS_PELLET, new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).stacksTo(1)));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.HoloProjectorItem> HOLO_PROJECTOR = ITEMS.register(
            "holo_projector", registryId -> new io.github.genichimaruo.singulo.item.HoloProjectorItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 1));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.HandbookItem> HANDBOOK = ITEMS.register(
            "handbook", registryId -> new io.github.genichimaruo.singulo.item.HandbookItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 1));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.DecodedRecordItem> DECODED_RECORD = ITEMS.register(
            "decoded_record", registryId -> new io.github.genichimaruo.singulo.item.DecodedRecordItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 1));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.FluidCanisterItem> FLUID_CANISTER = ITEMS.register(
            "fluid_canister", registryId -> new io.github.genichimaruo.singulo.item.FluidCanisterItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 1));
    public static final DeferredItem<io.github.genichimaruo.singulo.food.FoodCartridgeItem> FOOD_CARTRIDGE = ITEMS.register(
            "food_cartridge", registryId -> new io.github.genichimaruo.singulo.food.FoodCartridgeItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 1));
    /** カバーの枠（ケーブル・パイプに取り付けて、ブロックをはめ込む）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.cable.CoverFrameItem> COVER_FRAME = ITEMS.register(
            "cover_frame", registryId -> new io.github.genichimaruo.singulo.cable.CoverFrameItem(SinguloBlocks.COVER_FRAME.get(), new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 1));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.MagneticBottleItem> MAGNETIC_BOTTLE = ITEMS.register(
            "magnetic_bottle", registryId -> new io.github.genichimaruo.singulo.item.MagneticBottleItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.RARE), 4));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.NeutrinoScannerItem> NEUTRINO_SCANNER = ITEMS.register(
            "neutrino_scanner", registryId -> new io.github.genichimaruo.singulo.item.NeutrinoScannerItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.RARE), 3));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.ExplorerCompassItem> EXPLORER_COMPASS = ITEMS.register(
            "explorer_compass", registryId -> new io.github.genichimaruo.singulo.item.ExplorerCompassItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 1));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.FacilityReconstructorItem> FACILITY_RECONSTRUCTOR = ITEMS.register(
            "facility_reconstructor", registryId -> new io.github.genichimaruo.singulo.item.FacilityReconstructorItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.EPIC)));
    /** 施設転写機（0.27.0）: 古い版のチャンクで生まれなかった遺構を、本来の場所に一度だけ生む。段階ごと（2〜5）。 */
    public static final java.util.List<DeferredItem<io.github.genichimaruo.singulo.item.FacilityImprinterItem>> FACILITY_IMPRINTERS =
            java.util.stream.IntStream.rangeClosed(2, 5).mapToObj(t -> ITEMS.register("facility_imprinter_" + t,
                    registryId -> new io.github.genichimaruo.singulo.item.FacilityImprinterItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.EPIC), t))).toList();
    public static final DeferredItem<io.github.genichimaruo.singulo.item.MeteorCompassItem> METEOR_COMPASS = ITEMS.register(
            "meteor_compass", registryId -> new io.github.genichimaruo.singulo.item.MeteorCompassItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 2));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.CreativeCatalystItem> CREATIVE_CATALYST = ITEMS.register(
            "creative_catalyst", registryId -> new io.github.genichimaruo.singulo.item.CreativeCatalystItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.EPIC)));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.BuilderWandItem> BUILDER_WAND = ITEMS.register(
            "builder_wand", registryId -> new io.github.genichimaruo.singulo.item.BuilderWandItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    /** 梱包箱（3段階。段階が上がるほど遠くへ送れる）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.drone.DroneCrateItem> PACKING_CRATE = ITEMS.register(
            "packing_crate", registryId -> new io.github.genichimaruo.singulo.drone.DroneCrateItem(1, new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<io.github.genichimaruo.singulo.drone.DroneCrateItem> BATTERY_PACKING_CRATE = ITEMS.register(
            "battery_packing_crate", registryId -> new io.github.genichimaruo.singulo.drone.DroneCrateItem(2, new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<io.github.genichimaruo.singulo.drone.DroneCrateItem> LARGE_BATTERY_PACKING_CRATE = ITEMS.register(
            "large_battery_packing_crate", registryId -> new io.github.genichimaruo.singulo.drone.DroneCrateItem(3, new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<io.github.genichimaruo.singulo.drone.FluidCapsuleItem> FLUID_CAPSULE = ITEMS.register(
            "fluid_capsule", registryId -> new io.github.genichimaruo.singulo.drone.FluidCapsuleItem(1, new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<io.github.genichimaruo.singulo.drone.FluidCapsuleItem> BATTERY_FLUID_CAPSULE = ITEMS.register(
            "battery_fluid_capsule", registryId -> new io.github.genichimaruo.singulo.drone.FluidCapsuleItem(2, new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<io.github.genichimaruo.singulo.drone.FluidCapsuleItem> LARGE_BATTERY_FLUID_CAPSULE = ITEMS.register(
            "large_battery_fluid_capsule", registryId -> new io.github.genichimaruo.singulo.drone.FluidCapsuleItem(3, new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    /** アンドロイド用の無線充電器。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidChargerItem> ANDROID_CHARGER = ITEMS.register(
            "android_charger", registryId -> new io.github.genichimaruo.singulo.android.AndroidChargerItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    /** 無線充電器の上位版（Mk2: 量子の段階、Mk3: コラプサーの段階）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidChargerItem> ANDROID_CHARGER_2 = ITEMS.register(
            "android_charger_2", registryId -> new io.github.genichimaruo.singulo.android.AndroidChargerItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.RARE),
                    io.github.genichimaruo.singulo.android.AndroidChargerItem.Tier.MK2));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidChargerItem> ANDROID_CHARGER_3 = ITEMS.register(
            "android_charger_3", registryId -> new io.github.genichimaruo.singulo.android.AndroidChargerItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.EPIC),
                    io.github.genichimaruo.singulo.android.AndroidChargerItem.Tier.MK3));
    /** 携帯型アンドロイド印刷機（0.21.0。外出先でアンドロイドを1体ずつ印刷する、カバン型の印刷機）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.PortableAndroidPrinterItem> PORTABLE_ANDROID_PRINTER = ITEMS.register(
            "portable_android_printer", registryId -> new io.github.genichimaruo.singulo.android.PortableAndroidPrinterItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 1));
    /** 携帯型アンドロイド印刷機（Mk2）: 3組（型の違う3体）を積み、印刷するたびに次の組で1体ずつ印刷する。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.PortableAndroidPrinterItem> PORTABLE_ANDROID_PRINTER_2 = ITEMS.register(
            "portable_android_printer_2", registryId -> new io.github.genichimaruo.singulo.android.PortableAndroidPrinterItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 3));
    /** アンドロイド用装甲板（護衛のアンドロイドに積む防具）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidArmorPlateItem> ANDROID_ARMOR_PLATE = ITEMS.register(
            "android_armor_plate", registryId -> new io.github.genichimaruo.singulo.android.AndroidArmorPlateItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    /** 武装モジュール（0.23.0）: 出力増幅器 Mk1〜Mk3 と、6つの特化モジュール。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem> ANDROID_WEAPON_MODULE = ITEMS.register(
            "android_weapon_module", registryId -> new io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.COMMON),
                    io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem.Kind.AMP_1));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem> ANDROID_WEAPON_MODULE_2 = ITEMS.register(
            "android_weapon_module_2", registryId -> new io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.RARE),
                    io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem.Kind.AMP_2));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem> ANDROID_WEAPON_MODULE_3 = ITEMS.register(
            "android_weapon_module_3", registryId -> new io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.EPIC).fireResistant(),
                    io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem.Kind.AMP_3));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem> HEAVY_STRIKE_MODULE = ITEMS.register(
            "heavy_strike_module", registryId -> new io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.RARE),
                    io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem.Kind.HEAVY));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem> RAPID_STRIKE_MODULE = ITEMS.register(
            "rapid_strike_module", registryId -> new io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.RARE),
                    io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem.Kind.RAPID));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem> DRAIN_MODULE = ITEMS.register(
            "drain_module", registryId -> new io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.RARE),
                    io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem.Kind.DRAIN));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem> PIERCING_MODULE = ITEMS.register(
            "piercing_module", registryId -> new io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.RARE),
                    io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem.Kind.PIERCE));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem> FROST_MODULE = ITEMS.register(
            "frost_module", registryId -> new io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.RARE),
                    io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem.Kind.FROST));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem> WARDEN_BREAKER_MODULE = ITEMS.register(
            "warden_breaker_module", registryId -> new io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.RARE),
                    io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem.Kind.WARDEN));
    /** 装甲板の上位版（Mk2: ニホニウム、Mk3: コラプサー）。前の世代から作り、エンチャントを引き継ぐ。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidArmorPlateItem> ANDROID_ARMOR_PLATE_2 = ITEMS.register(
            "android_armor_plate_2", registryId -> new io.github.genichimaruo.singulo.android.AndroidArmorPlateItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.RARE),
                    io.github.genichimaruo.singulo.android.AndroidArmorPlateItem.Tier.MK2));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidArmorPlateItem> ANDROID_ARMOR_PLATE_3 = ITEMS.register(
            "android_armor_plate_3", registryId -> new io.github.genichimaruo.singulo.android.AndroidArmorPlateItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.EPIC)
                    .fireResistant(), io.github.genichimaruo.singulo.android.AndroidArmorPlateItem.Tier.MK3));
    /** 採掘アップグレード（ツルハシのエンチャントを付けられる）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidMiningUpgradeItem> ANDROID_MINING_UPGRADE = ITEMS.register(
            "android_mining_upgrade", registryId -> new io.github.genichimaruo.singulo.android.AndroidMiningUpgradeItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidFellingUpgradeItem> ANDROID_FELLING_UPGRADE = ITEMS.register(
            "android_felling_upgrade", registryId -> new io.github.genichimaruo.singulo.android.AndroidFellingUpgradeItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    /** 釣りアップグレード（釣り竿のエンチャントを付けられる）と農業アップグレード（0.20.0）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidFishingUpgradeItem> ANDROID_FISHING_UPGRADE = ITEMS.register(
            "android_fishing_upgrade", registryId -> new io.github.genichimaruo.singulo.android.AndroidFishingUpgradeItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidFarmingUpgradeItem> ANDROID_FARMING_UPGRADE = ITEMS.register(
            "android_farming_upgrade", registryId -> new io.github.genichimaruo.singulo.android.AndroidFarmingUpgradeItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    /** 作業位置カードとレシピカード（アンドロイドの作業）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.work.WorkLocationCardItem> WORK_LOCATION_CARD = ITEMS.register(
            "work_location_card", registryId -> new io.github.genichimaruo.singulo.android.work.WorkLocationCardItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    /** 範囲カード（2つの角で囲った範囲）と、記録した場所を見せる測量メガネ。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.work.AreaCardItem> AREA_CARD = ITEMS.register(
            "area_card", registryId -> new io.github.genichimaruo.singulo.android.work.AreaCardItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.work.SurveyGlassesItem> SURVEY_GLASSES = ITEMS.register(
            "survey_glasses", registryId -> new io.github.genichimaruo.singulo.android.work.SurveyGlassesItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.work.RecipeCardItem> RECIPE_CARD = ITEMS.register(
            "recipe_card", registryId -> new io.github.genichimaruo.singulo.android.work.RecipeCardItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    /** アンドロイドの装飾（頭・顔・首/背中・腰・手）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_RIBBON = ITEMS.register(
            "android_ribbon", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "ribbon", 0xE0607E));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_HAIR_FLOWER = ITEMS.register(
            "android_hair_flower", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "hair_flower", 0xF2C94C));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_BERET = ITEMS.register(
            "android_beret", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "beret", 0x34406E));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_HEADDRESS = ITEMS.register(
            "android_headdress", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "headdress", 0xF5F5F5));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_GLASSES = ITEMS.register(
            "android_glasses", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.FACE, "glasses", 0x3A3F4A));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_CAPE = ITEMS.register(
            "android_cape", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.BACK, "cape", 0x8E2F3F));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_SCARF = ITEMS.register(
            "android_scarf", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.BACK, "scarf", 0xC84E4E));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_WAIST_RIBBON = ITEMS.register(
            "android_waist_ribbon", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST, "waist_ribbon", 0x5A8ED6));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_BOOK = ITEMS.register(
            "android_book", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HAND, "book", 0x6B4A3A));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_BOUQUET = ITEMS.register(
            "android_bouquet", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HAND, "bouquet", 0xF0E2C0));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_TEACUP = ITEMS.register(
            "android_teacup", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HAND, "teacup", 0xFFFFFF));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_UMBRELLA = ITEMS.register(
            "android_umbrella", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HAND, "umbrella", 0x4A78C8));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_CAT_EARS = ITEMS.register(
            "android_cat_ears", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "cat_ears", 0x3A3440));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_WITCH_HAT = ITEMS.register(
            "android_witch_hat", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "witch_hat", 0x3C2E5E));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_STRAW_HAT = ITEMS.register(
            "android_straw_hat", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "straw_hat", 0xD8454A));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_PONYTAIL = ITEMS.register(
            "android_ponytail", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "ponytail", 0xE0607E));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_TWIN_TAILS = ITEMS.register(
            "android_twin_tails", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "twin_tails", 0x5A8ED6));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_MONOCLE = ITEMS.register(
            "android_monocle", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.FACE, "monocle", 0xE0B850));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_FAIRY_WINGS = ITEMS.register(
            "android_fairy_wings", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.BACK, "fairy_wings", 0xA8E8F0));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_APRON = ITEMS.register(
            "android_apron", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST, "apron", 0xF5F5F5));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_LANTERN = ITEMS.register(
            "android_lantern", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HAND, "lantern", 0x3A3A40));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_BROOM = ITEMS.register(
            "android_broom", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HAND, "broom", 0x8E2F3F));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_NECKTIE = ITEMS.register(
            "android_necktie", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.BACK, "necktie", 0x2E3E8C));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_DIAMOND_NECKLACE = ITEMS.register(
            "android_diamond_necklace", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.BACK, "diamond_necklace", 0xE0B850));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_DIAMOND_EARRINGS = ITEMS.register(
            "android_diamond_earrings", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.FACE, "diamond_earrings", 0xE0B850));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_DIAMOND_TIARA = ITEMS.register(
            "android_diamond_tiara", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "diamond_tiara", 0xE0B850));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_DIAMOND_BROOCH = ITEMS.register(
            "android_diamond_brooch", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST, "diamond_brooch", 0xE0B850));
    /** 猫のしっぽ（0.20.0。腰の後ろで揺れる。猫耳カチューシャと同じ色）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_CAT_TAIL = ITEMS.register(
            "android_cat_tail", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST, "cat_tail", 0x3A3440));
    /** ヘッドホン（1.0.0。耳当ての灯りはいつも水色）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_HEADPHONES = ITEMS.register(
            "android_headphones", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "headphones", 0xF0F2F6));
    /** 光るバイザー（1.0.0。染めた色に光る）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_VISOR = ITEMS.register(
            "android_visor", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.FACE, "visor", 0x3FD8FF));
    /** 機械の翼（1.0.0。背中から離れて浮く）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_MECH_WINGS = ITEMS.register(
            "android_mech_wings", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.BACK, "mech_wings", 0xE4E8F0));
    /** 工具ポーチ（1.0.0。腰のベルトに提げる）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_TOOL_POUCH = ITEMS.register(
            "android_tool_pouch", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST, "tool_pouch", 0x9A6A3C));
    /** うさ耳カチューシャ（1.0.0。片方の耳は途中で折れて垂れる）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_BUNNY_EARS = ITEMS.register(
            "android_bunny_ears", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "bunny_ears", 0xF4EEF2));
    /** ハートのメガネ（1.0.0。縁もレンズも染めた色）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_HEART_GLASSES = ITEMS.register(
            "android_heart_glasses", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.FACE, "heart_glasses", 0xFF5F96));
    /** 鈴のチョーカー（1.0.0。鈴はいつも金色で、音は鳴らない）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_BELL_CHOKER = ITEMS.register(
            "android_bell_choker", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.BACK, "bell_choker", 0xE0405E));
    /** くまのぬいぐるみ（1.0.0。待機している間、手に抱える）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_TEDDY_BEAR = ITEMS.register(
            "android_teddy_bear", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HAND, "teddy_bear", 0xB07A4A));
    /** うさぎのしっぽ（1.0.0）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_BUNNY_TAIL = ITEMS.register(
            "android_bunny_tail", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST, "bunny_tail", 0xF4EEF2));
    /** 軌道リング（1.0.0。頭上に浮く傾いた輪を、小さな惑星が回る）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_ORBIT_RING = ITEMS.register(
            "android_orbit_ring", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "orbit_ring", 0xF2C14E));
    /** 宇宙飛行士のヘルメット（1.0.0。透明な丸い窓の中に顔が見える）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_SPACE_HELMET = ITEMS.register(
            "android_space_helmet", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "space_helmet", 0xF0F3F8));
    /** ミニシルクハット（1.0.0。頭の横に斜めに載せる。染まるのはリボン）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_MINI_TOP_HAT = ITEMS.register(
            "android_mini_top_hat", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "mini_top_hat", 0xC2334D));
    /** キャスケット（1.0.0）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_CASQUETTE = ITEMS.register(
            "android_casquette", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "casquette", 0x8A6A4C));
    /** 鹿のつのカチューシャ（1.0.0。染まるのは耳とカチューシャ。つのは茶色のまま）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_DEER_ANTLERS = ITEMS.register(
            "android_deer_antlers", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "deer_antlers", 0xC08A58));
    /** 垂れ犬耳カチューシャ（1.0.0）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_DOG_EARS = ITEMS.register(
            "android_dog_ears", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "dog_ears", 0xC79A62));
    /** くま耳カチューシャ（1.0.0）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_BEAR_EARS = ITEMS.register(
            "android_bear_ears", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "bear_ears", 0x8A5A3A));
    /** 狐のお面（1.0.0。頭の横に掛ける。染まるのは隈取り）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_FOX_MASK = ITEMS.register(
            "android_fox_mask", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.FACE, "fox_mask", 0xD6303C));
    /** 棒付きキャンディー（1.0.0）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_LOLLIPOP = ITEMS.register(
            "android_lollipop", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.FACE, "lollipop", 0xFF6E9C));
    /** ゼンマイ（1.0.0。背中で回る大きな巻き鍵）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_WINDUP_KEY = ITEMS.register(
            "android_windup_key", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.BACK, "windup_key", 0xE8B84A));
    /** 肩乗りひよこ（1.0.0）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_SHOULDER_CHICK = ITEMS.register(
            "android_shoulder_chick", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.BACK, "shoulder_chick", 0xFFD84E));
    /** 星空のケープ（1.0.0。肩と胸の前だけを覆う）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_STARRY_CAPELET = ITEMS.register(
            "android_starry_capelet", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.BACK, "starry_capelet", 0x2E3A78));
    /** フリルの付け襟（1.0.0。染まるのは前のリボン）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_RUFFLE_COLLAR = ITEMS.register(
            "android_ruffle_collar", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.BACK, "ruffle_collar", 0x3A3F5C));
    /** 試験管ベルト（1.0.0。染まるのは光る液体）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_TEST_TUBE_BELT = ITEMS.register(
            "android_test_tube_belt", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST, "test_tube_belt", 0x5CF0A0));
    /** いちごのポシェット（1.0.0。見た目だけで、物は入らない）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_STRAWBERRY_POCHETTE = ITEMS.register(
            "android_strawberry_pochette", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST, "strawberry_pochette", 0xE8384E));
    /** ブラックホールの小瓶（1.0.0。染まるのは降着円盤）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_BLACK_HOLE_BOTTLE = ITEMS.register(
            "android_black_hole_bottle", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HAND, "black_hole_bottle", 0xFF9A3C));
    /** ひつじの抱き枕（1.0.0。待機している間、両腕で抱える）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_SHEEP_PILLOW = ITEMS.register(
            "android_sheep_pillow", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HAND, "sheep_pillow", 0xF6F1E6));
    /** 服: ロングスカート（1.0.0。制服の上着はそのまま）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_LONG_SKIRT = ITEMS.register(
            "android_long_skirt", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT, "long_skirt", 0xF2F4F8));
    /** 服: クラシックメイド服（1.0.0。染まるのはワンピース）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_MAID_DRESS = ITEMS.register(
            "android_maid_dress", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT, "maid_dress", 0x2C2B36));
    /** 服: セーラー服（1.0.0。染まるのは襟とスカート）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_SAILOR_UNIFORM = ITEMS.register(
            "android_sailor_uniform", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT, "sailor_uniform", 0x2E4272));
    /** 服: 袴（1.0.0。染まるのは袴）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_HAKAMA = ITEMS.register(
            "android_hakama", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT, "hakama", 0x7A2F4A));
    /** 服: 白衣（1.0.0。制服の上に羽織る。染まるのは裏地と襟の縁）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_LAB_COAT = ITEMS.register(
            "android_lab_coat", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT, "lab_coat", 0x4AA3B8));
    /** 服: 整備士のつなぎ（1.0.0。上半身を腰で結ぶ）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_MECHANIC_OVERALLS = ITEMS.register(
            "android_mechanic_overalls", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT, "mechanic_overalls", 0x4E6A8A));
    /** 服: パーカーとショートパンツ（1.0.0。染まるのはパーカー）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_HOODIE_OUTFIT = ITEMS.register(
            "android_hoodie_outfit", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT, "hoodie_outfit", 0xE7B7C6));
    /** 服: 星空のドレス（1.0.0。染まるのは上半身）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_STARRY_DRESS = ITEMS.register(
            "android_starry_dress", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT, "starry_dress", 0x6F7FC8));
    /** 服: ステージ衣装（1.0.0。左右で長さの違うスカート。染まるのはフリル以外）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_STAGE_OUTFIT = ITEMS.register(
            "android_stage_outfit", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT, "stage_outfit", 0xE8648E));
    /** 服: 道化師のドール服（1.0.0。左右で柄の違う服。染まるのは無地の側と模様）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_HARLEQUIN_DRESS = ITEMS.register(
            "android_harlequin_dress", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT, "harlequin_dress", 0x7F5CBC));
    /** 狐のしっぽ（1.0.0）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_FOX_TAIL = ITEMS.register(
            "android_fox_tail", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST, "fox_tail", 0xE08A3C));
    /** 犬のしっぽ（1.0.0）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_DOG_TAIL = ITEMS.register(
            "android_dog_tail", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST, "dog_tail", 0xD09A5E));
    /** 小悪魔のしっぽ（1.0.0）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_IMP_TAIL = ITEMS.register(
            "android_imp_tail", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST, "imp_tail", 0xA8324E));
    /** ドラゴンのしっぽ（1.0.0）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_DRAGON_TAIL = ITEMS.register(
            "android_dragon_tail", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST, "dragon_tail", 0x3F9484));
    /** 狐耳カチューシャ（1.0.0）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_FOX_EARS = ITEMS.register(
            "android_fox_ears", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "fox_ears", 0xE08A3C));
    /** 小悪魔のつののカチューシャ（1.0.0）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_IMP_HORNS = ITEMS.register(
            "android_imp_horns", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "imp_horns", 0xA8324E));
    /** ドラゴンのつののカチューシャ（1.0.0）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_DRAGON_HORNS = ITEMS.register(
            "android_dragon_horns", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "dragon_horns", 0x3F9484));
    /** 服: もこもこの冬コート（1.0.0。毛皮で縁取ったコート。染まるのはコートの布）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_WINTER_COAT = ITEMS.register(
            "android_winter_coat", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT, "winter_coat", 0xC9485C));
    /** 服: もこもこルームウェア（1.0.0。縞のセーターとショートパンツ。染まるのは縞とショートパンツ）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_FLUFFY_LOUNGEWEAR = ITEMS.register(
            "android_fluffy_loungewear", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT, "fluffy_loungewear", 0xD2C2F8));
    /** 服: ダウンジャケットとデニムのショートパンツ（1.0.0。染まるのはダウンとブーツ）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_DOWN_JACKET = ITEMS.register(
            "android_down_jacket", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT, "down_jacket", 0xFFE08C));
    /** 服: カーディガンとチェックのミニスカート（1.0.0。染まるのはスカートとリボン）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_PLAID_MINISKIRT = ITEMS.register(
            "android_plaid_miniskirt", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT, "plaid_miniskirt", 0xB6F6DE));
    /** 服: ゆったりしたケーブル編みのセーターと細身のズボン（1.0.0。染まるのはセーターとスニーカー）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem> ANDROID_SLOUCHY_SWEATER = ITEMS.register(
            "android_slouchy_sweater", registryId -> new io.github.genichimaruo.singulo.android.AndroidAccessoryItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)),
                    io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT, "slouchy_sweater", 0xC2DFFA));
    /** アンドロイドの装飾の一覧（染めた色の付け方・描き方で使う）。 */
    public static final java.util.List<DeferredItem<io.github.genichimaruo.singulo.android.AndroidAccessoryItem>> ACCESSORIES = java.util.List.of(
            ANDROID_RIBBON, ANDROID_HAIR_FLOWER, ANDROID_BERET, ANDROID_HEADDRESS, ANDROID_GLASSES, ANDROID_CAPE, ANDROID_SCARF, ANDROID_WAIST_RIBBON, ANDROID_BOOK, ANDROID_BOUQUET, ANDROID_TEACUP, ANDROID_UMBRELLA,
            ANDROID_CAT_EARS, ANDROID_WITCH_HAT, ANDROID_STRAW_HAT, ANDROID_PONYTAIL, ANDROID_TWIN_TAILS, ANDROID_MONOCLE, ANDROID_FAIRY_WINGS, ANDROID_APRON, ANDROID_LANTERN, ANDROID_BROOM,
            ANDROID_NECKTIE, ANDROID_DIAMOND_NECKLACE, ANDROID_DIAMOND_EARRINGS, ANDROID_DIAMOND_TIARA, ANDROID_DIAMOND_BROOCH,
            ANDROID_CAT_TAIL, ANDROID_HEADPHONES, ANDROID_VISOR, ANDROID_MECH_WINGS, ANDROID_TOOL_POUCH,
            ANDROID_BUNNY_EARS, ANDROID_HEART_GLASSES, ANDROID_BELL_CHOKER, ANDROID_TEDDY_BEAR, ANDROID_BUNNY_TAIL,
            ANDROID_ORBIT_RING, ANDROID_SPACE_HELMET, ANDROID_MINI_TOP_HAT, ANDROID_CASQUETTE, ANDROID_DEER_ANTLERS,
            ANDROID_DOG_EARS, ANDROID_BEAR_EARS, ANDROID_FOX_MASK, ANDROID_LOLLIPOP, ANDROID_WINDUP_KEY,
            ANDROID_SHOULDER_CHICK, ANDROID_STARRY_CAPELET, ANDROID_RUFFLE_COLLAR, ANDROID_TEST_TUBE_BELT, ANDROID_STRAWBERRY_POCHETTE,
            ANDROID_BLACK_HOLE_BOTTLE, ANDROID_SHEEP_PILLOW, ANDROID_LONG_SKIRT, ANDROID_MAID_DRESS, ANDROID_SAILOR_UNIFORM,
            ANDROID_HAKAMA, ANDROID_LAB_COAT, ANDROID_MECHANIC_OVERALLS, ANDROID_HOODIE_OUTFIT, ANDROID_STARRY_DRESS,
            ANDROID_STAGE_OUTFIT, ANDROID_HARLEQUIN_DRESS,
            ANDROID_FOX_TAIL, ANDROID_DOG_TAIL, ANDROID_IMP_TAIL, ANDROID_DRAGON_TAIL, ANDROID_FOX_EARS, ANDROID_IMP_HORNS, ANDROID_DRAGON_HORNS,
            ANDROID_WINTER_COAT, ANDROID_FLUFFY_LOUNGEWEAR, ANDROID_DOWN_JACKET,
            ANDROID_PLAID_MINISKIRT, ANDROID_SLOUCHY_SWEATER);
    /** 流体の見本（作業の自動化の内部の目印。手に入れる物ではない）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.work.FluidSampleItem> FLUID_SAMPLE = ITEMS.register(
            "fluid_sample", registryId -> new io.github.genichimaruo.singulo.android.work.FluidSampleItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    /** 化学物質の見本（Mekanism の化学物質。作業の自動化の内部の目印。手に入れる物ではない）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.android.work.ChemicalSampleItem> CHEMICAL_SAMPLE = ITEMS.register(
            "chemical_sample", registryId -> new io.github.genichimaruo.singulo.android.work.ChemicalSampleItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<io.github.genichimaruo.singulo.android.work.ProcedureCardItem> PROCEDURE_CARD = ITEMS.register(
            "procedure_card", registryId -> new io.github.genichimaruo.singulo.android.work.ProcedureCardItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<SpawnEggItem> SECURITY_DRONE_SPAWN_EGG = ITEMS.register("security_drone_spawn_egg",
            registryId -> new SpawnEggItem(new Item.Properties().spawnEgg(SinguloEntities.SECURITY_DRONE.get()).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<SpawnEggItem> BLADE_ANDROID_SPAWN_EGG = ITEMS.register("blade_android_spawn_egg",
            registryId -> new SpawnEggItem(new Item.Properties().spawnEgg(SinguloEntities.BLADE_ANDROID.get()).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<SpawnEggItem> WHIP_ANDROID_SPAWN_EGG = ITEMS.register("whip_android_spawn_egg",
            registryId -> new SpawnEggItem(new Item.Properties().spawnEgg(SinguloEntities.WHIP_ANDROID.get()).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<SpawnEggItem> SABER_ANDROID_SPAWN_EGG = ITEMS.register("saber_android_spawn_egg",
            registryId -> new SpawnEggItem(new Item.Properties().spawnEgg(SinguloEntities.SABER_ANDROID.get()).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<SpawnEggItem> AXE_ANDROID_SPAWN_EGG = ITEMS.register("axe_android_spawn_egg",
            registryId -> new SpawnEggItem(new Item.Properties().spawnEgg(SinguloEntities.AXE_ANDROID.get()).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<SpawnEggItem> BIT_ANDROID_SPAWN_EGG = ITEMS.register("bit_android_spawn_egg",
            registryId -> new SpawnEggItem(new Item.Properties().spawnEgg(SinguloEntities.BIT_ANDROID.get()).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    /** 射撃型のスポーンエッグ（まだクリエイティブでだけ。クリエイティブタブにも JEI にも出さない。/give で取る）。 */
    public static final DeferredItem<SpawnEggItem> GUNNER_ANDROID_SPAWN_EGG = ITEMS.register("gunner_android_spawn_egg",
            registryId -> new SpawnEggItem(new Item.Properties().spawnEgg(SinguloEntities.GUNNER_ANDROID.get()).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<SpawnEggItem> HORIZON_WARDEN_SPAWN_EGG = ITEMS.register("horizon_warden_spawn_egg",
            registryId -> new SpawnEggItem(new Item.Properties().spawnEgg(SinguloEntities.HORIZON_WARDEN.get()).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<SpawnEggItem> ECHO_SENTINEL_SPAWN_EGG = ITEMS.register("echo_sentinel_spawn_egg",
            registryId -> new SpawnEggItem(new Item.Properties().spawnEgg(SinguloEntities.ECHO_SENTINEL.get()).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<SpawnEggItem> GRAVITY_REMNANT_SPAWN_EGG = ITEMS.register("gravity_remnant_spawn_egg",
            registryId -> new SpawnEggItem(new Item.Properties().spawnEgg(SinguloEntities.GRAVITY_REMNANT.get()).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<SpawnEggItem> ERGOSPHERE_LEVIATHAN_SPAWN_EGG = ITEMS.register("ergosphere_leviathan_spawn_egg",
            registryId -> new SpawnEggItem(new Item.Properties().spawnEgg(SinguloEntities.ERGOSPHERE_LEVIATHAN.get()).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<SpawnEggItem> LAST_ARCHIVIST_SPAWN_EGG = ITEMS.register("last_archivist_spawn_egg",
            registryId -> new SpawnEggItem(new Item.Properties().spawnEgg(SinguloEntities.LAST_ARCHIVIST.get()).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<SpawnEggItem> FOUNDRY_OVERSEER_SPAWN_EGG = ITEMS.register("foundry_overseer_spawn_egg",
            registryId -> new SpawnEggItem(new Item.Properties().spawnEgg(SinguloEntities.FOUNDRY_OVERSEER.get()).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    /** 刀型のスポーンエッグ（射撃型と同じく、まだクリエイティブでだけ。一覧には出さない。/give で取る）。 */
    public static final DeferredItem<SpawnEggItem> KATANA_ANDROID_SPAWN_EGG = ITEMS.register("katana_android_spawn_egg",
            registryId -> new SpawnEggItem(new Item.Properties().spawnEgg(SinguloEntities.KATANA_ANDROID.get()).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    /** 放電型のスポーンエッグ（隠し型。一覧には出さない。/give で取る）。 */
    public static final DeferredItem<SpawnEggItem> SPARK_ANDROID_SPAWN_EGG = ITEMS.register("spark_android_spawn_egg",
            registryId -> new SpawnEggItem(new Item.Properties().spawnEgg(SinguloEntities.SPARK_ANDROID.get()).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    /** 換装型のスポーンエッグ（隠し型。一覧には出さない。/give で取る）。 */
    public static final DeferredItem<SpawnEggItem> SHIFT_ANDROID_SPAWN_EGG = ITEMS.register("shift_android_spawn_egg",
            registryId -> new SpawnEggItem(new Item.Properties().spawnEgg(SinguloEntities.SHIFT_ANDROID.get())
                    .setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    /** 大鎌型のスポーンエッグ（一覧には出さない。/give で取る）。 */
    public static final DeferredItem<SpawnEggItem> SCYTHE_ANDROID_SPAWN_EGG = ITEMS.register("scythe_android_spawn_egg",
            registryId -> new SpawnEggItem(new Item.Properties().spawnEgg(SinguloEntities.SCYTHE_ANDROID.get())
                    .setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    /** 支援型のスポーンエッグ（0.26.0）。 */
    public static final DeferredItem<SpawnEggItem> MEDIC_ANDROID_SPAWN_EGG = ITEMS.register("medic_android_spawn_egg",
            registryId -> new SpawnEggItem(new Item.Properties().spawnEgg(SinguloEntities.MEDIC_ANDROID.get())
                    .setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    public static final DeferredItem<SpawnEggItem> NINE_TAILS_SPAWN_EGG = ITEMS.register("nine_tails_spawn_egg",
            registryId -> new SpawnEggItem(new Item.Properties().spawnEgg(SinguloEntities.NINE_TAILS.get())
                    .setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId))));
    /** 封印コンテナからしか出ない道具。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.item.GravityBootsItem> GRAVITY_BOOTS = ITEMS.register(
            "gravity_boots", registryId -> new io.github.genichimaruo.singulo.item.GravityBootsItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.RARE), 3));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.CatalystStabilizerItem> CATALYST_STABILIZER = ITEMS.register(
            "catalyst_stabilizer", registryId -> new io.github.genichimaruo.singulo.item.CatalystStabilizerItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.RARE), 4));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.DimensionalPocketItem> DIMENSIONAL_POCKET = ITEMS.register(
            "dimensional_pocket", registryId -> new io.github.genichimaruo.singulo.item.DimensionalPocketItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.EPIC), 5));
    /** 残光の翼（最後の記録者が落とす。クリエイティブのタブにも JEI にも出さない）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.item.AfterglowWingsItem> AFTERGLOW_WINGS = ITEMS.register(
            "afterglow_wings", registryId -> new io.github.genichimaruo.singulo.item.AfterglowWingsItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.EPIC)));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.SealedRecordItem> SEALED_RECORD = ITEMS.register(
            "sealed_record", registryId -> new io.github.genichimaruo.singulo.item.SealedRecordItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.EPIC), 5));
    /** ニュートリノ感度モジュール（スキャナーと観測所の感度を上げる）。 */
    public static final DeferredItem<io.github.genichimaruo.singulo.item.ScannerModuleItem> SCANNER_MODULE_2 = ITEMS.register(
            "neutrino_scanner_module_2", registryId -> new io.github.genichimaruo.singulo.item.ScannerModuleItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.RARE), 4, 2));
    public static final DeferredItem<io.github.genichimaruo.singulo.item.ScannerModuleItem> SCANNER_MODULE_3 = ITEMS.register(
            "neutrino_scanner_module_3", registryId -> new io.github.genichimaruo.singulo.item.ScannerModuleItem(new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).rarity(Rarity.EPIC), 5, 3));
    private static final Map<String, Integer> TOOL_STAGES = Map.ofEntries(
            Map.entry("neutrino_scanner_module_2", 4),
            Map.entry("neutrino_scanner_module_3", 5),
            Map.entry("gravity_boots", 3),
            Map.entry("catalyst_stabilizer", 4),
            Map.entry("dimensional_pocket", 5),
            Map.entry("portable_jammer", 4),
            Map.entry("sealed_record", 5),
            Map.entry("inertial_control_gauntlet", 3),
            Map.entry("graviton_manipulator", 5),
            Map.entry("shield_permit", 5),
            Map.entry("portable_monitor", 1),
            Map.entry("black_hole_bomb", 5),
            Map.entry("settings_card", 1),
            Map.entry("relocation_wrench", 1),
            Map.entry("blueprint_ruin_panels", 1),
            Map.entry("blueprint_pristine_ruin", 1),
            Map.entry("blueprint_ruin_glass", 1),
            Map.entry("blueprint_lighting", 1),
            Map.entry("blueprint_lab_building", 1),
            Map.entry("blueprint_lab_furniture", 1),
            Map.entry("blueprint_rayleigh", 1),
            Map.entry("metric_drive", 5),
            Map.entry("unstable_wormhole_mouth", 5),
            Map.entry("holo_projector", 1),
            Map.entry("handbook", 1),
            Map.entry("decoded_record", 1),
            Map.entry("magnetic_bottle", 4),
            Map.entry("neutrino_scanner", 3),
            Map.entry("android_charger", 2),
            Map.entry("android_charger_2", 3),
            Map.entry("android_charger_3", 5),
            Map.entry("packing_crate", 2),
            Map.entry("battery_packing_crate", 2),
            Map.entry("large_battery_packing_crate", 3),
            Map.entry("fluid_capsule", 2),
            Map.entry("battery_fluid_capsule", 2),
            Map.entry("large_battery_fluid_capsule", 3),
            Map.entry("android_armor_plate", 2),
            Map.entry("android_armor_plate_2", 3),
            Map.entry("android_armor_plate_3", 5),
            Map.entry("android_weapon_module", 2),
            Map.entry("android_weapon_module_2", 3),
            Map.entry("android_weapon_module_3", 5),
            Map.entry("heavy_strike_module", 4),
            Map.entry("rapid_strike_module", 4),
            Map.entry("drain_module", 3),
            Map.entry("piercing_module", 3),
            Map.entry("frost_module", 3),
            Map.entry("warden_breaker_module", 4),
            Map.entry("android_mining_upgrade", 2),
            Map.entry("android_felling_upgrade", 2),
            Map.entry("android_fishing_upgrade", 2),
            Map.entry("android_farming_upgrade", 2),
            Map.entry("android_ribbon", 1),
            Map.entry("android_hair_flower", 1),
            Map.entry("android_beret", 1),
            Map.entry("android_glasses", 1),
            Map.entry("android_headdress", 1),
            Map.entry("android_cape", 1),
            Map.entry("android_scarf", 1),
            Map.entry("android_waist_ribbon", 1),
            Map.entry("android_book", 1),
            Map.entry("android_bouquet", 1),
            Map.entry("android_teacup", 1),
            Map.entry("android_umbrella", 1),
            Map.entry("work_location_card", 2),
            Map.entry("area_card", 2),
            Map.entry("survey_glasses", 2),
            Map.entry("recipe_card", 2),
            Map.entry("procedure_card", 2),
            Map.entry("program_card", 2),
            Map.entry("explorer_compass", 1),
            Map.entry("creative_catalyst", 6),
            Map.entry("builder_wand", 6),
            Map.entry("creative_energy_source", 6));

    /** クリエイティブタブの並び順（用途ごと、その中は段階順）。 */
    public static final List<DeferredItem<? extends Item>> TAB_ORDER = new ArrayList<>();
    /** 隠し型（射撃型・刀型・放電型・換装型・大鎌型）とボスのスポーンエッグ、隠し型のメモリと残光の翼は、クリエイティブタブと JEI の一覧から隠す。 */
    public static final java.util.Set<String> HIDDEN = java.util.Set.of("gunner_android_spawn_egg", "android_memory_gunner", "afterglow_wings",
            "katana_android_spawn_egg", "android_memory_katana", "spark_android_spawn_egg", "android_memory_spark",
            "horizon_warden_spawn_egg", "echo_sentinel_spawn_egg", "gravity_remnant_spawn_egg", "ergosphere_leviathan_spawn_egg",
            "last_archivist_spawn_egg", "foundry_overseer_spawn_egg", "nine_tails_spawn_egg",
            "shift_android_spawn_egg", "android_memory_shift", "scythe_android_spawn_egg", "android_memory_scythe");
    /** 段階に関係なく、名前を紫（エピック）にするアイテム（とても珍しい物）。 */
    private static final java.util.Set<String> EPIC = java.util.Set.of("android_memory_gunner", "android_memory_katana", "android_memory_spark",
            "android_memory_shift", "android_memory_scythe");

    static {
        // 装置ブロック
        for (var entry : SinguloBlocks.MACHINES.entrySet()) {
            block(entry.getValue(), entry.getKey().stage());
        }
        for (var entry : SinguloBlocks.CONTROLLERS.entrySet()) {
            block(entry.getValue(), entry.getKey().stage());
        }
        block(SinguloBlocks.COSMIC_FRAME,3);
        block(SinguloBlocks.PASTA_LAMINATE,5);
        block(SinguloBlocks.SUSPENSION_CROWN,3);
        block(SinguloBlocks.SUSPENSION_STRUT,3);
        block(SinguloBlocks.PASTA_CONDUCTOR,5);
        block(SinguloBlocks.TIDAL_DRAW_RING,5);
        block(SinguloBlocks.SPINDLE_CRADLE,5);
        block(SinguloBlocks.SUSPENSION_RESERVOIR,3);
        block(SinguloBlocks.PASTA_ACCUMULATOR,5);
        block(SinguloBlocks.TIDAL_SPINDLE,5);
        TAB_ORDER.add(HANDBOOK);
        TAB_ORDER.add(SETTINGS_CARD);
        TAB_ORDER.add(RELOCATION_WRENCH);
        TAB_ORDER.add(HOLO_PROJECTOR);
        TAB_ORDER.add(EXPLORER_COMPASS);
        TAB_ORDER.add(METEOR_COMPASS);
        TAB_ORDER.add(FACILITY_RECONSTRUCTOR);
        TAB_ORDER.addAll(FACILITY_IMPRINTERS);
        TAB_ORDER.add(DECODED_RECORD);
        TAB_ORDER.add(FLUID_CANISTER);
        TAB_ORDER.addAll(java.util.List.of(BLUEPRINT_RUIN_PANELS, BLUEPRINT_PRISTINE_RUIN, BLUEPRINT_RUIN_GLASS,
                BLUEPRINT_LIGHTING, BLUEPRINT_LAB_BUILDING, BLUEPRINT_LAB_FURNITURE, BLUEPRINT_RAYLEIGH));
        block(SinguloBlocks.THERMOELECTRIC_GENERATOR, 1);
        block(SinguloBlocks.COPPER_WIRE, 1);
        block(SinguloBlocks.FLUID_PIPE, 1);
        block(SinguloBlocks.FLUID_PUMP, 1);
        TAB_ORDER.add(COVER_FRAME);
        block(SinguloBlocks.MULTIBLOCK_PORT, 2);
        block(SinguloBlocks.COOLING_TOWER_BASE, 2);
        block(SinguloBlocks.COOLING_TOWER_CASING, 2);
        block(SinguloBlocks.COOLING_TOWER_GLASS, 2);
        block(SinguloBlocks.COOLING_TOWER_COOLANT_BAND, 2);
        block(SinguloBlocks.COOLING_TOWER_RIM, 2);
        block(SinguloBlocks.COOLING_TOWER_GRATE, 2);
        block(SinguloBlocks.HEAT_EXCHANGE_CORE, 2);
        block(SinguloBlocks.DEGENERATE_COMPACTOR_FRAME, 4);
        block(SinguloBlocks.DEGENERATE_COMPACTOR_PLATE, 4);
        block(SinguloBlocks.DEGENERATE_COMPACTOR_RAM, 4);
        block(SinguloBlocks.DEGENERATE_COMPACTOR_ANVIL, 4);
        block(SinguloBlocks.DEGENERATE_COMPACTOR_VENT, 4);
        block(SinguloBlocks.DEGENERATE_COMPACTOR_WINDOW, 4);
        block(SinguloBlocks.CASIMIR_CAVITY_FRAME, 4);
        block(SinguloBlocks.CASIMIR_CAVITY_PUMP, 4);
        block(SinguloBlocks.MIRROR_PLATE, 4);
        block(SinguloBlocks.CASIMIR_CAVITY_WALL, 4);
        block(SinguloBlocks.CASIMIR_CAVITY_SHIELD, 4);
        block(SinguloBlocks.CASIMIR_CAVITY_WINDOW, 4);
        block(SinguloBlocks.DEGENERATE_FURNACE_FRAME, 4);
        block(SinguloBlocks.DEGENERATE_FURNACE_SHELL, 4);
        block(SinguloBlocks.DEGENERATE_FURNACE_PISTON, 4);
        block(SinguloBlocks.DEGENERATE_FURNACE_FIN, 4);
        block(SinguloBlocks.DEGENERATE_FURNACE_TUBE, 4);
        block(SinguloBlocks.DEGENERATE_FURNACE_WINDOW, 4);
        block(SinguloBlocks.SHIELD_TOWER_PLINTH, 5);
        block(SinguloBlocks.SHIELD_TOWER_COIL, 5);
        block(SinguloBlocks.SHIELD_TOWER_BODY, 5);
        block(SinguloBlocks.SHIELD_TOWER_WAVEGUIDE, 5);
        block(SinguloBlocks.SHIELD_TOWER_CROWN, 5);
        block(SinguloBlocks.TIPLER_FRAME, 5);
        block(SinguloBlocks.TIPLER_HOUSING, 5);
        block(SinguloBlocks.TIPLER_BEARING, 5);
        block(SinguloBlocks.TIPLER_WINDOW, 5);
        block(SinguloBlocks.TIPLER_HOLDER, 5);
        block(SinguloBlocks.WORMHOLE_GENERATOR_SHELL, 5);
        block(SinguloBlocks.WORMHOLE_GENERATOR_COIL, 5);
        block(SinguloBlocks.WORMHOLE_GENERATOR_FOCUSER, 5);
        block(SinguloBlocks.WORMHOLE_GENERATOR_WINDOW, 5);
        block(SinguloBlocks.WORMHOLE_GENERATOR_PORT, 5);
        block(SinguloBlocks.JET_FORGE_FOUNDATION, 5);
        block(SinguloBlocks.JET_FORGE_CONFINEMENT_COIL, 5);
        block(SinguloBlocks.JET_FORGE_COLLIMATOR, 5);
        block(SinguloBlocks.JET_FORGE_HEAT_SINK, 5);
        block(SinguloBlocks.JET_FORGE_TRUSS, 5);
        block(SinguloBlocks.JET_FORGE_LEVITATOR, 5);
        block(SinguloBlocks.JET_FORGE_COLLECTOR, 5);
        block(SinguloBlocks.ACCELERATOR_TUBE, 2);
        block(SinguloBlocks.FOCUSING_MAGNET, 2);
        block(SinguloBlocks.DEGENERATE_FURNACE_CONTROLLER, 4);
        block(SinguloBlocks.PROBE_STATION, 4);
        block(SinguloBlocks.ANDROID_STATION, 2);
        block(SinguloBlocks.STANDBY_DOCK, 2);
        block(SinguloBlocks.ANDROID_UPGRADE_BENCH, 4);
        block(SinguloBlocks.LURE_BEACON, 2);
        block(SinguloBlocks.BEAM_TURRET, 2);
        block(SinguloBlocks.JAMMER_TOWER, 2);
        block(SinguloBlocks.ANTI_AIR_LASER_TOWER, 3);
        block(SinguloBlocks.REGENERATING_ARMOR_WALL, 2);
        block(SinguloBlocks.GRAVITY_WELL_TRAP, 2);
        block(SinguloBlocks.DRONE_STATION, 2);
        block(SinguloBlocks.DRONE_PORT, 2);
        block(SinguloBlocks.FLUID_DRONE_PORT, 2);
        TAB_ORDER.add(PACKING_CRATE);
        TAB_ORDER.add(BATTERY_PACKING_CRATE);
        TAB_ORDER.add(LARGE_BATTERY_PACKING_CRATE);
        TAB_ORDER.add(FLUID_CAPSULE);
        TAB_ORDER.add(BATTERY_FLUID_CAPSULE);
        TAB_ORDER.add(LARGE_BATTERY_FLUID_CAPSULE);
        block(SinguloBlocks.ANDROID_WORK_CONSOLE, 2);
        block(SinguloBlocks.ANDROID_SUPPLY_PORT, 2);
        block(SinguloBlocks.ANDROID_DELIVERY_PORT, 2);
        block(SinguloBlocks.ANDROID_TAILORING_TABLE, 1);
        block(SinguloBlocks.RGB_DYE_STATION, 1);
        block(SinguloBlocks.FOOD_PRINTER, 1);
        TAB_ORDER.add(FOOD_CARTRIDGE);
        block(SinguloBlocks.ANDROID_RECIPE_RACK, 2);
        block(SinguloBlocks.ANDROID_WORKBENCH, 2);
        block(SinguloBlocks.ADVANCED_ANDROID_WORKBENCH, 3);
        block(SinguloBlocks.QUANTUM_ANDROID_WORKBENCH, 4);
        TAB_ORDER.add(ANDROID_CHARGER);
        TAB_ORDER.add(ANDROID_CHARGER_2);
        TAB_ORDER.add(ANDROID_CHARGER_3);
        TAB_ORDER.add(PORTABLE_ANDROID_PRINTER);
        TAB_ORDER.add(PORTABLE_ANDROID_PRINTER_2);
        TAB_ORDER.add(ANDROID_ARMOR_PLATE);
        TAB_ORDER.add(ANDROID_ARMOR_PLATE_2);
        TAB_ORDER.add(ANDROID_ARMOR_PLATE_3);
        TAB_ORDER.add(ANDROID_WEAPON_MODULE);
        TAB_ORDER.add(ANDROID_WEAPON_MODULE_2);
        TAB_ORDER.add(ANDROID_WEAPON_MODULE_3);
        TAB_ORDER.add(HEAVY_STRIKE_MODULE);
        TAB_ORDER.add(RAPID_STRIKE_MODULE);
        TAB_ORDER.add(DRAIN_MODULE);
        TAB_ORDER.add(PIERCING_MODULE);
        TAB_ORDER.add(FROST_MODULE);
        TAB_ORDER.add(WARDEN_BREAKER_MODULE);
        TAB_ORDER.add(ANDROID_MINING_UPGRADE);
        TAB_ORDER.add(ANDROID_FELLING_UPGRADE);
        TAB_ORDER.add(ANDROID_FISHING_UPGRADE);
        TAB_ORDER.add(ANDROID_FARMING_UPGRADE);
        TAB_ORDER.add(WORK_LOCATION_CARD);
        TAB_ORDER.add(AREA_CARD);
        TAB_ORDER.add(SURVEY_GLASSES);
        TAB_ORDER.add(RECIPE_CARD);
        TAB_ORDER.add(PROCEDURE_CARD);
        TAB_ORDER.add(PROGRAM_CARD);
        block(SinguloBlocks.FACTORY_CONTROLLER, 3);
        TAB_ORDER.addAll(ACCESSORIES);
        block(SinguloBlocks.SMES_MODULE, 4);
        block(SinguloBlocks.TOPOLOGICAL_WIRE, 4);
        block(SinguloBlocks.SUPERFLUID_CONDUIT, 4);
        block(SinguloBlocks.REACTOR_SHELL, 5);
        block(SinguloBlocks.GYRO_DRIVE, 5);
        block(SinguloBlocks.EXTRACTION_PORT, 5);
        block(SinguloBlocks.REACTOR_STABILIZER, 5);
        block(SinguloBlocks.REACTOR_MASS_ALARM, 5);
        block(SinguloBlocks.CORE_CONTROLLER, 5);
        block(SinguloBlocks.HORIZON_BUS, 5);
        block(SinguloBlocks.HORIZON_DUCT, 5);
        block(SinguloBlocks.COLLAPSAR_LINING, 5);
        block(SinguloBlocks.HORIZON_VAULT, 5);
        block(SinguloBlocks.WORMHOLE_DRONE_BEACON, 5);
        block(SinguloBlocks.WORLDLINE_ANCHOR_ADVANCED, 5);
        block(SinguloBlocks.SHIELD_TOWER_CORE, 5);
        TAB_ORDER.add(SHIELD_PERMIT);
        TAB_ORDER.add(BLACK_HOLE_BOMB);
        block(SinguloBlocks.TIPLER_CORE, 5);
        TAB_ORDER.add(GRAVITON_MANIPULATOR);
        TAB_ORDER.add(METRIC_DRIVE);
        block(SinguloBlocks.HALO_COLLECTOR, 5);
        block(SinguloBlocks.CONTAINMENT_TANK, 5);
        block(SinguloBlocks.WORMHOLE_GENERATOR_CORE, 5);
        // 不安定なワームホールの口はタブに出さない（取り出すとすぐ消え、生成器が作る対でないと使えない）
        block(SinguloBlocks.WORMHOLE_STABILIZER, 5);
        TAB_ORDER.add(ITEMS.register("wormhole_mouth", registryId -> new SinguloBlockItem(SinguloBlocks.WORMHOLE_MOUTH.get(),
                new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)).stacksTo(1).rarity(Rarity.EPIC), 5)));
        block(SinguloBlocks.WORMHOLE_PORT, 5);
        block(SinguloBlocks.JET_FORGE_CORE, 5);
        block(SinguloBlocks.GENESIS_CORE, 5);
        block(SinguloBlocks.GALAXY_PROJECTOR, 5);
        block(SinguloBlocks.GRAND_GALAXY_PROJECTOR, 5);
        block(SinguloBlocks.OBSERVATORY_CORE, 5);
        block(SinguloBlocks.OBSERVATORY_DECK, 5);
        block(SinguloBlocks.INTERFEROMETER_ARM, 5);
        block(SinguloBlocks.TELESCOPE_MOUNT, 5);
        block(SinguloBlocks.TELESCOPE_TUBE, 5);
        block(SinguloBlocks.TELESCOPE_OBJECTIVE, 5);
        block(SinguloBlocks.CRYOGENIC_TURBINE, 2);
        block(SinguloBlocks.MUON_FUSION_REACTOR, 2);
        block(SinguloBlocks.HYDROGEN_FUEL_CELL, 1);
        block(SinguloBlocks.SMES_CELL, 2);
        block(SinguloBlocks.COSMIC_MUON_COLLECTOR, 2);
        block(SinguloBlocks.STRANGE_MATTER_COLLECTOR, 4);
        block(SinguloBlocks.WORLDLINE_ANCHOR_SMALL, 2);
        block(SinguloBlocks.SUPERCONDUCTING_CABLE, 2);
        block(SinguloBlocks.VACUUM_JACKETED_PIPE, 2);
        block(SinguloBlocks.QUANTUM_HEAT_ENGINE, 3);
        block(SinguloBlocks.INERTIAL_STABILIZER, 3);
        block(SinguloBlocks.LOW_GRAVITY_PANEL, 3);
        block(SinguloBlocks.HIGH_GRAVITY_PANEL, 3);
        block(SinguloBlocks.GRAVITY_PANEL_RECEIVER, 3);
        block(SinguloBlocks.ZERO_GRAVITY_BLOCK, 3);
        block(SinguloBlocks.ZERO_GRAVITY_CONTROLLER, 3);
        block(SinguloBlocks.GRAVITY_LIFT, 3);
        block(SinguloBlocks.CONSTRUCTION_STATION, 3);
        block(SinguloBlocks.OPEN_PIT_STATION, 3);
        TAB_ORDER.add(ITEMS.register("black_hole_charge", registryId -> new SinguloBlockItem(
                SinguloBlocks.BLACK_HOLE_CHARGE.get(), new Item.Properties().setId(
                        net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), 5) {
            @Override public void appendHoverText(ItemStack stack, TooltipContext context, java.util.List<net.minecraft.network.chat.Component> lines,
                                                 net.minecraft.world.item.TooltipFlag flag) {
                super.appendHoverText(stack, context, lines, flag);
                io.github.genichimaruo.singulo.reactor.BlackHoleChargeBlock.appendChargeHoverText(stack, lines);
            }
        }));
        TAB_ORDER.add(WIRELESS_POWER_MODULE);
        TAB_ORDER.add(MINING_SPEED_MODULE);
        TAB_ORDER.add(ANTIGRAVITY_MODULE);
        TAB_ORDER.add(DISCARD_FILTER_MODULE);
        TAB_ORDER.add(MASS_PELLET_MODULE);
        TAB_ORDER.add(ORE_EXTRACTION_MODULE);
        block(SinguloBlocks.CONSTRUCTION_SCANNER, 3);
        block(SinguloBlocks.BLUEPRINT_TABLE, 3);
        TAB_ORDER.add(CONSTRUCTION_BLUEPRINT);
        block(SinguloBlocks.IMPACT_GENERATOR, 3);
        block(SinguloBlocks.KERAUNOS_TOWER, 3);
        block(SinguloBlocks.DEEP_SEA_COLLECTOR, 3);
        block(SinguloBlocks.VOID_COLLECTOR, 4);
        block(SinguloBlocks.METEORITE_CRUST, 2);
        block(SinguloBlocks.METEORIC_IRON_CHUNK, 2);
        block(SinguloBlocks.STARDUST_CLUSTER, 2);
        block(SinguloBlocks.METEORITE_CORE, 2);
        block(SinguloBlocks.FULGURITE_BLOCK, 2);
        TAB_ORDER.add(INERTIAL_CONTROL_GAUNTLET);
        TAB_ORDER.add(NEUTRINO_SCANNER);
        TAB_ORDER.add(SCANNER_MODULE_2);
        TAB_ORDER.add(SCANNER_MODULE_3);
        TAB_ORDER.add(MAGNETIC_BOTTLE);
        block(SinguloBlocks.GRAVITATIONAL_WAVE_DETECTOR, 3);
        block(SinguloBlocks.NEUTRINO_OBSERVATORY, 3);
        for (var ruin : java.util.List.of(SinguloBlocks.RUIN_PANEL, SinguloBlocks.CRACKED_RUIN_PANEL, SinguloBlocks.MOSSY_RUIN_PANEL,
                SinguloBlocks.RUIN_LAMP)) {
            block(ruin, 1);
        }
        for (var ruin : java.util.List.of(SinguloBlocks.TILED_RUIN_PANEL, SinguloBlocks.VENTED_RUIN_PANEL,
                SinguloBlocks.STRIPED_RUIN_PANEL, SinguloBlocks.SCORCHED_RUIN_PANEL, SinguloBlocks.PRISTINE_RUIN_PANEL,
                SinguloBlocks.PRISTINE_RUIN_TILES, SinguloBlocks.PRISTINE_RUIN_PILLAR, SinguloBlocks.PRISTINE_RUIN_LIGHT)) {
            block(ruin, 1);
        }
        block(SinguloBlocks.WHITE_PANEL, 1);
        block(SinguloBlocks.WHITE_SLIDING_DOOR, 1);
        block(SinguloBlocks.WHITE_LIGHT_PANEL, 1);
        block(SinguloBlocks.BISMUTH_CRYSTAL_BLOCK, 2);
        block(SinguloBlocks.GLOWING_BISMUTH_CRYSTAL, 2);
        block(SinguloBlocks.BLACK_REINFORCED_PANEL, 1);
        block(SinguloBlocks.BLACK_REINFORCED_LIGHT_PANEL, 1);
        block(SinguloBlocks.COLLAPSAR_REINFORCED_PANEL, 5);
        block(SinguloBlocks.COLLAPSAR_REINFORCED_LIGHT_PANEL, 5);
        block(SinguloBlocks.WHITE_GLASS_PANEL, 1);
        block(SinguloBlocks.WHITE_STAR_GLASS_PANEL, 1);
        block(SinguloBlocks.BLACK_REINFORCED_GLASS, 1);
        block(SinguloBlocks.BLACK_STAR_GLASS, 1);
        block(SinguloBlocks.COLLAPSAR_REINFORCED_GLASS, 5);
        block(SinguloBlocks.COLLAPSAR_STAR_GLASS, 5);
        block(SinguloBlocks.ANDROID_BARRIER_GLASS, 2);
        block(SinguloBlocks.ANDROID_BARRIER_GLASS_PATTERNED, 2);
        block(SinguloBlocks.ANDROID_GATE_GLASS, 2);
        block(SinguloBlocks.ANDROID_GATE_GLASS_PATTERNED, 2);
        block(SinguloBlocks.RUIN_GLASS, 1);
        block(SinguloBlocks.INTACT_RUIN_GLASS, 1);
        block(SinguloBlocks.REINFORCED_RUIN_GLASS, 5);
        block(SinguloBlocks.RUIN_CACHE, 1);
        block(SinguloBlocks.RUIN_GUARD_DOCK, 1);
        block(SinguloBlocks.RUIN_ANDROID_FABRICATOR, 1);
        block(SinguloBlocks.SEAL_CONSOLE, 1);
        block(SinguloBlocks.GUARDIAN_CORE, 1);
        block(SinguloBlocks.ECHO_PROJECTOR, 1);
        block(SinguloBlocks.FACTORY_LINE, 1);
        block(SinguloBlocks.FACTORY_CONVEYOR, 1);
        block(SinguloBlocks.RUIN_RELAY, 1);
        block(SinguloBlocks.ANOMALY_EMITTER, 1);
        block(SinguloBlocks.FRAME_DRAG_FLOOR, 1);
        block(SinguloBlocks.DRAG_BRAKE, 1);
        block(SinguloBlocks.LAB_PANEL, 1);
        block(SinguloBlocks.LAB_PANEL_LINED, 1);
        block(SinguloBlocks.LAB_TILES, 1);
        block(SinguloBlocks.CONTROL_CABINET, 1);
        block(SinguloBlocks.COOLANT_CLADDING, 1);
        block(SinguloBlocks.DIAL_PANEL, 1);
        block(SinguloBlocks.MIMIC_PANEL, 1);
        block(SinguloBlocks.ANNUNCIATOR_PANEL, 1);
        block(SinguloBlocks.OPERATOR_DESK, 1);
        block(SinguloBlocks.OPERATOR_CHAIR, 1);
        block(SinguloBlocks.LAB_FRAME, 1);
        block(SinguloBlocks.LAB_GLASS, 1);
        block(SinguloBlocks.FACILITY_LIGHT, 1);
        block(SinguloBlocks.EMERGENCY_LIGHT, 1);
        block(SinguloBlocks.ROOM_LIGHT, 1);
        block(SinguloBlocks.REACTOR_CORE, 1);
        block(SinguloBlocks.POWER_CONDUIT, 1);
        block(SinguloBlocks.PRESSURE_HULL, 1);
        block(SinguloBlocks.PRESSURE_GLASS, 1);
        block(SinguloBlocks.WELDED_HATCH, 1);
        block(SinguloBlocks.LAB_DOOR, 1);
        block(SinguloBlocks.BULKHEAD, 1);
        block(SinguloBlocks.REACTOR_CONSOLE, 1);
        block(SinguloBlocks.SERVER_RACK, 1);
        block(SinguloBlocks.LAB_TERMINAL, 1);
        block(SinguloBlocks.ANDROID_CAPSULE, 1);
        block(SinguloBlocks.DESK_MONITOR, 1);
        block(SinguloBlocks.STATUS_LAMP, 1);
        block(SinguloBlocks.HOLO_SIGN, 1);
        block(SinguloBlocks.COFFEE_MAKER, 1);
        block(SinguloBlocks.VENDING_MACHINE, 1);
        block(SinguloBlocks.PAPER_STACK, 1);
        block(SinguloBlocks.TRASH_BIN, 1);
        block(SinguloBlocks.LAB_RAYLEIGH_PANEL, 1);
        block(SinguloBlocks.RAYLEIGH_PANEL, 1);
        block(SinguloBlocks.ARTIFICIAL_SKY_PANEL, 1);
        block(SinguloBlocks.SKY_PANEL_CABLE, 1);
        block(SinguloBlocks.SOUNDPROOF_PANEL, 1);
        block(SinguloBlocks.SECURITY_CAMERA, 1);
        block(SinguloBlocks.CAMERA_CONTROLLER, 1);
        block(SinguloBlocks.CAMERA_MONITOR, 1);
        block(SinguloBlocks.PANORAMIC_CAMERA, 1);
        block(SinguloBlocks.SKY_PANEL_CONTROLLER, 1);
        block(SinguloBlocks.CAMERA_REPEATER, 1);
        block(SinguloBlocks.VIDEO_CABLE, 1);
        block(SinguloBlocks.SURVEILLANCE_SERVER, 1);
        block(SinguloBlocks.SPLIT_MONITOR, 1);
        TAB_ORDER.add(PORTABLE_MONITOR);
        block(SinguloBlocks.MOTION_CAMERA, 1);
        TAB_ORDER.add(SECURITY_DRONE_SPAWN_EGG);
        TAB_ORDER.add(BLADE_ANDROID_SPAWN_EGG);
        TAB_ORDER.add(WHIP_ANDROID_SPAWN_EGG);
        TAB_ORDER.add(SABER_ANDROID_SPAWN_EGG);
        TAB_ORDER.add(AXE_ANDROID_SPAWN_EGG);
        TAB_ORDER.add(BIT_ANDROID_SPAWN_EGG);
        TAB_ORDER.add(MEDIC_ANDROID_SPAWN_EGG);
        for (var lamp : java.util.List.of(SinguloBlocks.RUIN_LAMP_AMBER, SinguloBlocks.RUIN_LAMP_VERDANT, SinguloBlocks.RUIN_LAMP_VIOLET,
                SinguloBlocks.RUIN_LAMP_CRIMSON)) {
            block(lamp, 1);
        }
        for (int i = 0; i < SinguloBlocks.SEALED_CONTAINERS.size(); i++) {
            block(SinguloBlocks.SEALED_CONTAINERS.get(i), i + 2);
        }
        TAB_ORDER.add(GRAVITY_BOOTS);
        TAB_ORDER.add(CATALYST_STABILIZER);
        TAB_ORDER.add(DIMENSIONAL_POCKET);
        TAB_ORDER.add(PORTABLE_JAMMER);
        TAB_ORDER.add(SEALED_RECORD);
        // クリエイティブ専用（並びの最後）
        block(SinguloBlocks.CREATIVE_ENERGY_SOURCE, 6);
        TAB_ORDER.add(ITEMS.register("creative_fluid_trash", registryId -> new io.github.genichimaruo.singulo.item.CreativeFluidTrashItem(
                SinguloBlocks.CREATIVE_FLUID_TRASH.get(), new Item.Properties().rarity(Rarity.EPIC).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)))));
        TAB_ORDER.add(CREATIVE_CATALYST);
        TAB_ORDER.add(BUILDER_WAND);
        // ボスのスポーンエッグはタブにも JEI にも出さない（/give でだけ渡す。HIDDEN を参照）
        for (BlockDef def : GeneratedContent.BLOCKS) {
            block(SinguloBlocks.SIMPLE.get(def.id()), def.stage());
        }
        // 建材の階段・ハーフブロック・塀
        for (GeneratedContent.BlockVariant v : GeneratedContent.BLOCK_VARIANTS) {
            block(SinguloBlocks.VARIANTS.get(v.id()), v.stage());
        }
        // 素材・部品・回収物（生成表から）
        for (ItemDef def : GeneratedContent.ITEMS) {
            DeferredItem<Item> item = ITEMS.register(def.id(), registryId -> create(def, registryId));
            if (!HIDDEN.contains(def.id())) {
                TAB_ORDER.add(item);
            }
        }
        // 用途ごとのまとまり（GeneratedContent.TAB_ORDER の順）。そこにないものは最後に段階順で
        TAB_ORDER.sort(java.util.Comparator.comparingInt((DeferredItem<? extends Item> item) -> tabIndex(item))
                .thenComparingInt(SinguloItems::stageOf));
    }

    private static Item create(ItemDef def, net.minecraft.resources.Identifier registryId) {
        Item.Properties props = new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId));
        if (EPIC.contains(def.id())) {
            props.rarity(Rarity.EPIC);
        } else if (def.stage() >= 5) {
            props.rarity(Rarity.EPIC);
        } else if (def.stage() >= 4) {
            props.rarity(Rarity.RARE);
        }
        io.github.genichimaruo.singulo.food.PrintedFood printed = io.github.genichimaruo.singulo.food.PrintedFood.byId(def.id());
        if (printed != null) {
            return new io.github.genichimaruo.singulo.food.PrintedFoodItem(props, def.stage(), printed);    // 印刷した宇宙食
        }
        if (io.github.genichimaruo.singulo.item.DrinkItem.DRINKS.containsKey(def.id())) {
            return new io.github.genichimaruo.singulo.item.DrinkItem(props, def.stage(), def.id());   // 自販機の缶・コーヒー
        }
        return switch (def.kind()) {
            case "uses" -> new UsesItem(props, def.stage(), def.maxUses(), false);
            case "catalyst" -> new UsesItem(props, def.stage(), def.maxUses(), true);
            case "planned" -> new SinguloItem(props, def.stage(), true);
            default -> new SinguloItem(props, def.stage(), false);
        };
    }

    private static void block(DeferredBlock<? extends Block> block, int stage) {
        TAB_ORDER.add(ITEMS.register(block.getId().getPath(),
                registryId -> new SinguloBlockItem(block.get(), new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, registryId)), stage)));
    }

    private static int tabIndex(DeferredItem<? extends Item> item) {
        int i = GeneratedContent.TAB_ORDER.indexOf(item.getId().getPath());
        return i < 0 ? Integer.MAX_VALUE : i;
    }

    private static int stageOf(DeferredItem<? extends Item> item) {
        String id = item.getId().getPath();
        for (ItemDef def : GeneratedContent.ITEMS) {
            if (def.id().equals(id)) {
                return def.stage();
            }
        }
        for (BlockDef def : GeneratedContent.BLOCKS) {
            if (def.id().equals(id)) {
                return def.stage();
            }
        }
        if (TOOL_STAGES.containsKey(id)) {
            return TOOL_STAGES.get(id);
        }
        return GeneratedContent.BLOCK_STAGES.getOrDefault(id, 1);
    }

    private SinguloItems() {}
}
