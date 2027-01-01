package io.github.genichimaruo.singulo.dev;

import io.github.genichimaruo.singulo.item.SinguloItem;
import java.util.HashSet;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;

/** Original RC2 material identities, never a recipe, equipment implementation or creative tab. */
public final class ItemSupply implements ModInitializer {
    public enum Material {
        ASSEMBLY_STOCK_UPGRADE("assembly_stock_upgrade", 2, Rarity.COMMON),
        CAPACITY_UPGRADE_2("capacity_upgrade_2", 3, Rarity.COMMON),
        CAPACITY_UPGRADE_3("capacity_upgrade_3", 4, Rarity.RARE),
        ANDROID_TRANSFER_UPGRADE("android_transfer_upgrade", 2, Rarity.COMMON),
        ANDROID_FACTORY_PRINT_UNIT("android_factory_print_unit", 4, Rarity.RARE),
        ANDROID_REINFORCED_BACKPACK_UPGRADE("android_reinforced_backpack_upgrade", 3, Rarity.COMMON),
        ANDROID_LARGE_BACKPACK_UPGRADE("android_large_backpack_upgrade", 4, Rarity.RARE),
        ANDROID_GAS_TANK_UPGRADE("android_gas_tank_upgrade", 2, Rarity.COMMON),
        ANDROID_DUAL_TANK_UPGRADE("android_dual_tank_upgrade", 2, Rarity.COMMON),
        DRONE_PHASE_UPGRADE("drone_phase_upgrade", 4, Rarity.RARE),
        PRECISION_ACTUATOR("precision_actuator", 4, Rarity.RARE),
        FUSION_CIRCUIT("fusion_circuit", 4, Rarity.RARE),
        TOROIDAL_MAGNETIC_COIL("toroidal_magnetic_coil", 4, Rarity.RARE),
        ERGOSPHERE_RING("ergosphere_ring", 5, Rarity.EPIC),
        ARTIFICIAL_STAR_CORE("artificial_star_core", 5, Rarity.EPIC),
        WORMHOLE_MOUTH_CASING("wormhole_mouth_casing", 5, Rarity.EPIC),
        ANDROID_MEMORY_AXE("android_memory_axe", 4, Rarity.RARE),
        ANDROID_MEMORY_BIT("android_memory_bit", 4, Rarity.RARE),
        ANDROID_MEMORY_GUNNER("android_memory_gunner", 4, Rarity.EPIC),
        ANDROID_MEMORY_SPARK("android_memory_spark", 5, Rarity.EPIC),
        ANDROID_MEMORY_SHIFT("android_memory_shift", 4, Rarity.EPIC),
        ANDROID_MEMORY_MEDIC("android_memory_medic", 3, Rarity.COMMON),
        TIDAL_FILAMENT("tidal_filament", 5, Rarity.EPIC),
        WORMHOLE_SEAM_UPGRADE("wormhole_seam_upgrade", 5, Rarity.EPIC),
        IMPROVED_ANDROID_KIT("improved_android_kit", 4, Rarity.RARE),
        COLLAPSAR_ANDROID_KIT("collapsar_android_kit", 5, Rarity.EPIC),
        ANDROID_MEMORY_KATANA("android_memory_katana", 1, Rarity.EPIC),
        ANDROID_MEMORY_SCYTHE("android_memory_scythe", 5, Rarity.EPIC),
        ARCHIVIST_HALO("archivist_halo", 5, Rarity.EPIC),
        AWAKENING_ERGOSPHERE_CORE("awakening_ergosphere_core", 5, Rarity.EPIC),
        AWAKENING_FOUNDRY_CORE("awakening_foundry_core", 5, Rarity.EPIC),
        AWAKENING_FUSION_CORE("awakening_fusion_core", 5, Rarity.EPIC),
        AWAKENING_GRAVITY_CORE("awakening_gravity_core", 5, Rarity.EPIC),
        AWAKENING_RECORD_CORE("awakening_record_core", 5, Rarity.EPIC),
        DATA_CARD_CULTURE_DATA("data_card_culture_data", 4, Rarity.RARE),
        DEGRADED_ANOMALY_SAMPLE("degraded_anomaly_sample", 5, Rarity.EPIC),
        DORMANT_SINGULARITY_SEED("dormant_singularity_seed", 5, Rarity.EPIC),
        GRAVITY_CHAPTER("gravity_chapter", 5, Rarity.EPIC),
        HIGH_THREAT_LURE_CATALYST_2("high_threat_lure_catalyst_2", 2, Rarity.COMMON),
        HIGH_THREAT_LURE_CATALYST_3("high_threat_lure_catalyst_3", 3, Rarity.COMMON),
        HIGH_THREAT_LURE_CATALYST_4("high_threat_lure_catalyst_4", 4, Rarity.RARE),
        HIGH_THREAT_LURE_CATALYST_5("high_threat_lure_catalyst_5", 5, Rarity.EPIC),
        HORIZON_CHAPTER("horizon_chapter", 5, Rarity.EPIC),
        LURE_CATALYST_2("lure_catalyst_2", 2, Rarity.COMMON),
        LURE_CATALYST_3("lure_catalyst_3", 3, Rarity.COMMON),
        LURE_CATALYST_4("lure_catalyst_4", 4, Rarity.RARE),
        LURE_CATALYST_5("lure_catalyst_5", 5, Rarity.EPIC),
        STELLAR_LURE_CATALYST("stellar_lure_catalyst", 5, Rarity.EPIC),
        TEMPORAL_KEY("temporal_key", 4, Rarity.RARE),
        TERMINUS_RECORD("terminus_record", 5, Rarity.EPIC);

        public final ResourceLocation id;
        private final int stage;
        private final Rarity rarity;
        private Item item;

        Material(String path, int stage, Rarity rarity) {
            this.id = ResourceLocation.fromNamespaceAndPath("singulo", path);
            this.stage = stage;
            this.rarity = rarity;
        }

        /** Exact namespace and path only. Never register or fall back to air on lookup. */
        public static Material require(ResourceLocation id) {
            for (Material material : values()) {
                if (material.id.equals(id)) return material;
            }
            throw new IllegalArgumentException("Not a supplied development ID: " + id);
        }

        public Item item() {
            if (item == null || BuiltInRegistries.ITEM.getOptional(id).orElse(null) != item) {
                throw new IllegalStateException("Missing development material " + id);
            }
            return item;
        }

        public ItemStack stack(int count) {
            ItemStack stack = new ItemStack(item());
            if (count < 1 || count > stack.getMaxStackSize()) throw new IllegalArgumentException("Invalid count " + count);
            stack.setCount(count);
            return stack;
        }
    }

    @Override public void onInitialize() {
        if (!FabricLoader.getInstance().isDevelopmentEnvironment() || !Boolean.getBoolean("singulo.dev.itemSupply")) {
            throw new IllegalStateException("This mod is only for the disposable item supply profile");
        }
        // EchoEncounter's optional katana memory must not change isolated boss drops.
        if (FabricLoader.getInstance().isModLoaded("singulo-fabric-test")
                || BuiltInRegistries.ENTITY_TYPE.containsKey(ResourceLocation.fromNamespaceAndPath("singulo", "echo_sentinel"))
                || BuiltInRegistries.BLOCK.containsKey(ResourceLocation.fromNamespaceAndPath("singulo", "sealed_container_3"))) {
            throw new IllegalStateException("Keep encounter and sealed reward tests separate from item supply");
        }
        var seen = new HashSet<ResourceLocation>();
        for (Material material : Material.values()) {
            if (!seen.add(material.id) || BuiltInRegistries.ITEM.containsKey(material.id)) {
                throw new IllegalStateException("Remove already owned material from development supply: " + material.id);
            }
        }
        for (Material material : Material.values()) {
            material.item = Registry.register(BuiltInRegistries.ITEM, material.id,
                    new SinguloItem(new Item.Properties().rarity(material.rarity), material.stage, false));
        }
        for (Material material : Material.values()) material.item();
    }
}
