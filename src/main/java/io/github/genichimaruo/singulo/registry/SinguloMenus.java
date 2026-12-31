package io.github.genichimaruo.singulo.registry;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.machine.CatalystDeviceMenu;
import io.github.genichimaruo.singulo.machine.MachineMenu;
import io.github.genichimaruo.singulo.machine.ThermoelectricGeneratorMenu;
import io.github.genichimaruo.singulo.reactor.PenroseReactorMenu;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class SinguloMenus {
    public static final DeferredRegister<MenuType<?>> REGISTER = DeferredRegister.create(Registries.MENU, Singulo.MODID);
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.cosmic.CosmicMenu>> COSMIC = REGISTER.register(
            "cosmic", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.cosmic.CosmicMenu::client));

    public static final Supplier<MenuType<MachineMenu>> MACHINE = REGISTER.register("machine",
            () -> IMenuTypeExtension.create(MachineMenu::client));

    public static final Supplier<MenuType<ThermoelectricGeneratorMenu>> THERMOELECTRIC_GENERATOR = REGISTER.register(
            "thermoelectric_generator", () -> IMenuTypeExtension.create(ThermoelectricGeneratorMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.construction.ConstructionMenu>> CONSTRUCTION_STATION = REGISTER.register(
            "construction_station", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.construction.ConstructionMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.construction.OpenPitMenu>> OPEN_PIT_STATION = REGISTER.register(
            "open_pit_station", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.construction.OpenPitMenu::client));
    /** 設置型ブラックホール爆弾（0.29.0）。 */
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.reactor.BlackHoleChargeMenu>> BLACK_HOLE_CHARGE = REGISTER.register(
            "black_hole_charge", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.reactor.BlackHoleChargeMenu::client));
    /** 廃棄フィルターモジュールの設定（0.29.0）。 */
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.construction.DiscardFilterMenu>> DISCARD_FILTER = REGISTER.register(
            "discard_filter", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.construction.DiscardFilterMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.construction.ConstructionScannerMenu>> CONSTRUCTION_SCANNER = REGISTER.register(
            "construction_scanner", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.construction.ConstructionScannerMenu::client));
    /** 重力リフト（0.26.0。流れの向き・斜め・道の高さ）。 */
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.gravity.GravityLiftMenu>> GRAVITY_LIFT = REGISTER.register(
            "gravity_lift", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.gravity.GravityLiftMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.machine.GeneratorSlotsMenu>> GENERATOR_SLOTS = REGISTER.register(
            "generator_slots", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.machine.GeneratorSlotsMenu::client));

    public static final Supplier<MenuType<CatalystDeviceMenu>> CATALYST_DEVICE = REGISTER.register(
            "catalyst_device", () -> IMenuTypeExtension.create(CatalystDeviceMenu::client));

    public static final Supplier<MenuType<PenroseReactorMenu>> PENROSE_REACTOR = REGISTER.register(
            "penrose_reactor", () -> IMenuTypeExtension.create(PenroseReactorMenu::client));

    public static final Supplier<MenuType<io.github.genichimaruo.singulo.machine.SmesMenu>> SMES = REGISTER.register(
            "smes", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.machine.SmesMenu::client));

    public static final Supplier<MenuType<io.github.genichimaruo.singulo.wormhole.WormholeStabilizerMenu>> WORMHOLE_STABILIZER =
            REGISTER.register("wormhole_stabilizer",
                    () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.wormhole.WormholeStabilizerMenu::client));

    public static final Supplier<MenuType<io.github.genichimaruo.singulo.machine.DeviceMenu>> DEVICE = REGISTER.register("device",
            () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.machine.DeviceMenu::client));

    public static final Supplier<MenuType<io.github.genichimaruo.singulo.android.AndroidMenu>> ANDROID = REGISTER.register(
            "android", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.android.AndroidMenu::client));

    public static final Supplier<MenuType<io.github.genichimaruo.singulo.android.work.WorkConsoleMenu>> ANDROID_WORK_CONSOLE = REGISTER.register(
            "android_work_console", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.android.work.WorkConsoleMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.dye.RgbDyeStationMenu>> RGB_DYE_STATION = REGISTER.register(
            "rgb_dye_station", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.dye.RgbDyeStationMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.tailor.TailoringTableMenu>> ANDROID_TAILORING_TABLE = REGISTER.register(
            "android_tailoring_table", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.tailor.TailoringTableMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.android.AndroidUpgradeBenchMenu>> ANDROID_UPGRADE_BENCH = REGISTER.register(
            "android_upgrade_bench", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.android.AndroidUpgradeBenchMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.food.FoodPrinterMenu>> FOOD_PRINTER = REGISTER.register(
            "food_printer", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.food.FoodPrinterMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.android.work.DeliveryPortMenu>> ANDROID_DELIVERY_PORT = REGISTER.register(
            "android_delivery_port", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.android.work.DeliveryPortMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.android.PortablePrinterMenu>> PORTABLE_PRINTER = REGISTER.register(
            "portable_printer", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.android.PortablePrinterMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.android.work.SupplyPortMenu>> ANDROID_SUPPLY_PORT = REGISTER.register(
            "android_supply_port", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.android.work.SupplyPortMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.android.work.RecipeRackMenu>> ANDROID_RECIPE_RACK = REGISTER.register(
            "android_recipe_rack", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.android.work.RecipeRackMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.astro.ObservatoryMenu>> OBSERVATORY = REGISTER.register(
            "observatory", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.astro.ObservatoryMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.control.FactoryControllerMenu>> FACTORY_CONTROLLER = REGISTER.register(
            "factory_controller", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.control.FactoryControllerMenu::client));

    public static final Supplier<MenuType<io.github.genichimaruo.singulo.android.AndroidStationMenu>> ANDROID_STATION = REGISTER.register(
            "android_station", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.android.AndroidStationMenu::client));

    public static final Supplier<MenuType<io.github.genichimaruo.singulo.drone.DroneStationMenu>> DRONE_STATION = REGISTER.register(
            "drone_station", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.drone.DroneStationMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.drone.DronePortMenu>> DRONE_PORT = REGISTER.register(
            "drone_port", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.drone.DronePortMenu::client));

    public static final Supplier<MenuType<io.github.genichimaruo.singulo.genesis.GenesisCoreMenu>> GENESIS_CORE = REGISTER.register(
            "genesis_core", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.genesis.GenesisCoreMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.raid.LureBeaconMenu>> LURE_BEACON = REGISTER.register(
            "lure_beacon", () -> IMenuTypeExtension.create(io.github.genichimaruo.singulo.raid.LureBeaconMenu::client));

    private SinguloMenus() {}
}
