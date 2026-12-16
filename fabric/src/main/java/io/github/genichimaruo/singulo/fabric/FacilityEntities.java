package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.android.AndroidLaser;
import io.github.genichimaruo.singulo.android.AndroidCrescent;
import io.github.genichimaruo.singulo.ruin.HorizonBolt;
import io.github.genichimaruo.singulo.ruin.SecurityDrone;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;

public final class FacilityEntities {
    private static final ResourceKey<DamageType> TIDAL = ResourceKey.create(Registries.DAMAGE_TYPE, SinguloFabric.id("tidal"));
    // Null opts out of vanilla DFU, matching Fabric’s entity builder; registry IDs above remain explicit.
    public static final EntityType<SecurityDrone> SECURITY_DRONE = Registry.register(BuiltInRegistries.ENTITY_TYPE,
            SinguloFabric.id("security_drone"), EntityType.Builder.of(SecurityDrone::new, MobCategory.MONSTER)
                    .sized(0.6F, 0.6F).clientTrackingRange(8).build(null));
    public static final EntityType<HorizonBolt> HORIZON_BOLT = Registry.register(BuiltInRegistries.ENTITY_TYPE,
            SinguloFabric.id("horizon_bolt"), EntityType.Builder.<HorizonBolt>of(HorizonBolt::new, MobCategory.MISC)
                    .sized(0.3F, 0.3F).clientTrackingRange(6).updateInterval(2).build(null));
    public static final EntityType<AndroidLaser> ANDROID_LASER = Registry.register(BuiltInRegistries.ENTITY_TYPE,
            SinguloFabric.id("android_laser"), EntityType.Builder.<AndroidLaser>of(AndroidLaser::new, MobCategory.MISC)
                    .sized(1.8F, 4.0F).clientTrackingRange(8).updateInterval(10).build(null));
    public static final EntityType<AndroidCrescent> ANDROID_CRESCENT = Registry.register(BuiltInRegistries.ENTITY_TYPE,
            SinguloFabric.id("android_crescent"), EntityType.Builder.<AndroidCrescent>of(AndroidCrescent::new, MobCategory.MISC)
                    .sized(0.8F, 0.4F).clientTrackingRange(8).updateInterval(1).build(null));
    public static final SoundEvent SPUTTER = sound("security_drone.sputter");
    public static final SoundEvent BOLT_HIT = sound("horizon_warden.bolt_hit");

    public static final SoundEvent ANDROID_POWER_DOWN = sound("android.power_down");
    public static final SoundEvent ANDROID_CHARGE_START = sound("android.charge_start");
    public static final SoundEvent ANDROID_CHARGED = sound("android.charged");
    public static final SoundEvent ANDROID_BLADE_CAST = sound("android.blade_cast");

    private FacilityEntities() {}

    static void register(List<Item> tab) {
        FabricDefaultAttributeRegistry.register(SECURITY_DRONE, SecurityDrone.createAttributes());
        tab.add(Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("security_drone_spawn_egg"),
                new SpawnEggItem(SECURITY_DRONE, 0xECEEF0, 0x78D2F0, new Item.Properties())));
    }

    private static SoundEvent sound(String name) {
        var id = SinguloFabric.id(name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    public static DamageSource tidal(Level level, Entity attacker) {
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(TIDAL), attacker);
    }
}
