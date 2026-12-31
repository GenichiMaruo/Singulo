package io.github.genichimaruo.singulo.registry;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.machine.CatalystDeviceMenu;
import io.github.genichimaruo.singulo.machine.MachineMenu;
import io.github.genichimaruo.singulo.machine.ThermoelectricGeneratorMenu;
import io.github.genichimaruo.singulo.reactor.PenroseReactorMenu;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.registries.DeferredRegister;

public final class SinguloMenus {
    public static final DeferredRegister<MenuType<?>> REGISTER = DeferredRegister.create(Registries.MENU, Singulo.MODID);
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.cosmic.CosmicMenu>> COSMIC = REGISTER.register(
            "cosmic", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.cosmic.CosmicMenu::client));

    public static final Supplier<MenuType<MachineMenu>> MACHINE = REGISTER.register("machine",
            () -> IForgeMenuType.create(MachineMenu::client));

    public static final Supplier<MenuType<ThermoelectricGeneratorMenu>> THERMOELECTRIC_GENERATOR = REGISTER.register(
            "thermoelectric_generator", () -> IForgeMenuType.create(ThermoelectricGeneratorMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.construction.ConstructionMenu>> CONSTRUCTION_STATION = REGISTER.register(
            "construction_station", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.construction.ConstructionMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.construction.OpenPitMenu>> OPEN_PIT_STATION = REGISTER.register(
            "open_pit_station", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.construction.OpenPitMenu::client));
    /** 設置型ブラックホール爆弾（0.29.0）。 */
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.reactor.BlackHoleChargeMenu>> BLACK_HOLE_CHARGE = REGISTER.register(
            "black_hole_charge", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.reactor.BlackHoleChargeMenu::client));
    /** 廃棄フィルターモジュールの設定（0.29.0）。 */
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.construction.DiscardFilterMenu>> DISCARD_FILTER = REGISTER.register(
            "discard_filter", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.construction.DiscardFilterMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.construction.ConstructionScannerMenu>> CONSTRUCTION_SCANNER = REGISTER.register(
            "construction_scanner", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.construction.ConstructionScannerMenu::client));
    /** 重力リフト（0.26.0。流れの向き・斜め・道の高さ）。 */
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.gravity.GravityLiftMenu>> GRAVITY_LIFT = REGISTER.register(
            "gravity_lift", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.gravity.GravityLiftMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.machine.GeneratorSlotsMenu>> GENERATOR_SLOTS = REGISTER.register(
            "generator_slots", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.machine.GeneratorSlotsMenu::client));

    public static final Supplier<MenuType<CatalystDeviceMenu>> CATALYST_DEVICE = REGISTER.register(
            "catalyst_device", () -> IForgeMenuType.create(CatalystDeviceMenu::client));

    public static final Supplier<MenuType<PenroseReactorMenu>> PENROSE_REACTOR = REGISTER.register(
            "penrose_reactor", () -> IForgeMenuType.create(PenroseReactorMenu::client));

    public static final Supplier<MenuType<io.github.genichimaruo.singulo.machine.SmesMenu>> SMES = REGISTER.register(
            "smes", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.machine.SmesMenu::client));

    public static final Supplier<MenuType<io.github.genichimaruo.singulo.wormhole.WormholeStabilizerMenu>> WORMHOLE_STABILIZER =
            REGISTER.register("wormhole_stabilizer",
                    () -> IForgeMenuType.create(io.github.genichimaruo.singulo.wormhole.WormholeStabilizerMenu::client));

    public static final Supplier<MenuType<io.github.genichimaruo.singulo.machine.DeviceMenu>> DEVICE = REGISTER.register("device",
            () -> IForgeMenuType.create(io.github.genichimaruo.singulo.machine.DeviceMenu::client));

    public static final Supplier<MenuType<io.github.genichimaruo.singulo.android.AndroidMenu>> ANDROID = REGISTER.register(
            "android", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.android.AndroidMenu::client));

    public static final Supplier<MenuType<io.github.genichimaruo.singulo.android.work.WorkConsoleMenu>> ANDROID_WORK_CONSOLE = REGISTER.register(
            "android_work_console", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.android.work.WorkConsoleMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.dye.RgbDyeStationMenu>> RGB_DYE_STATION = REGISTER.register(
            "rgb_dye_station", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.dye.RgbDyeStationMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.tailor.TailoringTableMenu>> ANDROID_TAILORING_TABLE = REGISTER.register(
            "android_tailoring_table", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.tailor.TailoringTableMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.android.AndroidUpgradeBenchMenu>> ANDROID_UPGRADE_BENCH = REGISTER.register(
            "android_upgrade_bench", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.android.AndroidUpgradeBenchMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.food.FoodPrinterMenu>> FOOD_PRINTER = REGISTER.register(
            "food_printer", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.food.FoodPrinterMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.android.work.DeliveryPortMenu>> ANDROID_DELIVERY_PORT = REGISTER.register(
            "android_delivery_port", () -> net.minecraftforge.common.extensions.IForgeMenuType.create(io.github.genichimaruo.singulo.android.work.DeliveryPortMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.android.PortablePrinterMenu>> PORTABLE_PRINTER = REGISTER.register(
            "portable_printer", () -> net.minecraftforge.common.extensions.IForgeMenuType.create(io.github.genichimaruo.singulo.android.PortablePrinterMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.android.work.SupplyPortMenu>> ANDROID_SUPPLY_PORT = REGISTER.register(
            "android_supply_port", () -> net.minecraftforge.common.extensions.IForgeMenuType.create(io.github.genichimaruo.singulo.android.work.SupplyPortMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.android.work.RecipeRackMenu>> ANDROID_RECIPE_RACK = REGISTER.register(
            "android_recipe_rack", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.android.work.RecipeRackMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.astro.ObservatoryMenu>> OBSERVATORY = REGISTER.register(
            "observatory", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.astro.ObservatoryMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.control.FactoryControllerMenu>> FACTORY_CONTROLLER = REGISTER.register(
            "factory_controller", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.control.FactoryControllerMenu::client));

    public static final Supplier<MenuType<io.github.genichimaruo.singulo.android.AndroidStationMenu>> ANDROID_STATION = REGISTER.register(
            "android_station", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.android.AndroidStationMenu::client));

    public static final Supplier<MenuType<io.github.genichimaruo.singulo.drone.DroneStationMenu>> DRONE_STATION = REGISTER.register(
            "drone_station", () -> net.minecraftforge.common.extensions.IForgeMenuType.create(io.github.genichimaruo.singulo.drone.DroneStationMenu::client));
    public static final Supplier<MenuType<io.github.genichimaruo.singulo.drone.DronePortMenu>> DRONE_PORT = REGISTER.register(
            "drone_port", () -> net.minecraftforge.common.extensions.IForgeMenuType.create(io.github.genichimaruo.singulo.drone.DronePortMenu::client));

    public static final Supplier<MenuType<io.github.genichimaruo.singulo.genesis.GenesisCoreMenu>> GENESIS_CORE = REGISTER.register(
            "genesis_core", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.genesis.GenesisCoreMenu::client));

    public static final Supplier<MenuType<io.github.genichimaruo.singulo.raid.LureBeaconMenu>> LURE_BEACON =
            REGISTER.register("lure_beacon", () -> IForgeMenuType.create(io.github.genichimaruo.singulo.raid.LureBeaconMenu::client));

    private SinguloMenus() {}
}
