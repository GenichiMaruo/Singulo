package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.item.SinguloItem;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

/** Server GameTest only. Both entrypoints share exactly one set of items and entity types. */
public final class PrototypePrinting {
    private PrototypePrinting() {}
    public static void initialize() { } // JVM class initialization runs exactly once.

    private static final class Memory extends SinguloItem implements OwnedAndroidStation.StationMemory {
        private final EntityType<? extends FactoryPrototype> type;
        private final FoundryUnits pattern;

        Memory(EntityType<? extends FactoryPrototype> type, FoundryUnits pattern, int stage) {
            super(new Item.Properties().rarity(pattern.printMultiplier == 3 ? Rarity.EPIC
                    : stage >= 4 ? Rarity.RARE : Rarity.COMMON), stage, false);
            this.type = type;
            this.pattern = pattern;
        }

        @Override public EntityType<? extends FactoryPrototype> unitType() { return type; }
        @Override public int printMultiplier() { return pattern.printMultiplier; }
    }

    private static <T extends FactoryPrototype> void bind(FoundryUnits pattern, int stage,
            EntityType.EntityFactory<T> create, AttributeSupplier.Builder attributes) {
        var key = SinguloFabric.id(pattern.id + "_android");
        var type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
                EntityType.Builder.<T>of(create, MobCategory.MONSTER)
                        .sized(0.55F, 1.65F).eyeHeight(1.46F).clientTrackingRange(10).build(key.toString()));
        FabricDefaultAttributeRegistry.register(type, attributes);
        Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(pattern.memoryId()), new Memory(type, pattern, stage));
    }

    static SoundEvent sound(String name) {
        return BuiltInRegistries.SOUND_EVENT.getOptional(SinguloFabric.id(name)).orElseThrow();
    }

    static {
        bind(FoundryUnits.AXE, 4, AxeAndroid::new, AxeAndroid.createAttributes());
        bind(FoundryUnits.BIT, 4, BitAndroid::new, BitAndroid.createAttributes());
        bind(FoundryUnits.GUNNER, 4, GunnerAndroid::new, GunnerAndroid.createAttributes());
        bind(FoundryUnits.KATANA, 1, KatanaAndroid::new, KatanaAndroid.createAttributes());
        bind(FoundryUnits.SPARK, 5, SparkAndroid::new, SparkAndroid.createAttributes());
        bind(FoundryUnits.SHIFT, 4, ShiftAndroid::new, ShiftAndroid.createAttributes());
        bind(FoundryUnits.MEDIC, 3, MedicAndroid::new, MedicAndroid.createAttributes());
        bind(FoundryUnits.SCYTHE, 5, ScytheAndroid::new, ScytheAndroid.createAttributes());
        // Same event keys as RC2. No replacement sound files or client registrations.
        for (var name : java.util.List.of(
                "android.gunner_shot",
                "android.katana_draw",
                "android.katana_iai_charge",
                "android.katana_iai_flash",
                "android.katana_iai_release",
                "android.katana_sheathe",
                "android.katana_step",
                "android.katana_swing",
                "android.medic_barrier",
                "android.medic_drone",
                "android.medic_prod",
                "android.medic_rally",
                "android.medic_repair",
                "android.railgun_assemble",
                "android.railgun_charge",
                "android.railgun_fire",
                "android.scythe_grand",
                "android.scythe_grand_call",
                "android.scythe_grand_cut",
                "android.scythe_hook",
                "android.scythe_play",
                "android.scythe_reap",
                "android.scythe_rings",
                "android.scythe_rise",
                "android.scythe_shadow",
                "android.scythe_shadow_cut",
                "android.scythe_totality",
                "android.scythe_totality_cut",
                "android.shift_change",
                "android.shift_sanpen",
                "android.shift_shot",
                "android.shift_slash",
                "android.shift_tend",
                "android.shift_thrust",
                "android.spark_arc",
                "android.spark_field",
                "android.spark_link",
                "android.spark_palm",
                "android.spark_play",
                "android.spark_supply",
                "android.spark_tenrai_charge",
                "android.spark_tenrai_strike")) {
            var id = SinguloFabric.id(name);
            if (!BuiltInRegistries.SOUND_EVENT.containsKey(id))
                Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
        }
    }
}
