package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

/** Opening canary, only initialized by isolated GameTests. */
final class LeviathanEncounter {
    static EntityType<ErgosphereLeviathan> TYPE;
    private static final Map<String, SoundEvent> SOUNDS = new HashMap<>();
    static SoundEvent sound(String key) { return SOUNDS.get(key); }
    // Original, unrotated station positions relative to the bottom centre of the gate.
    // Only the full antechamber profile has a template. No world positions or progress are cached.
    private static Map<String, BlockPos> stations = Map.of();
    static Map<String, BlockPos> stations() { return stations; }

    static void registerIsolated(Map<String, BlockPos> offsets) {
        if (!offsets.keySet().equals(java.util.Set.of("drain", "guarded", "plain", "extract"))
                || java.util.Set.copyOf(offsets.values()).size() != PressureRoomSeal.Room.SPHERE.relays) {
            throw new IllegalArgumentException("Incomplete Sunken station layout");
        }
        stations = Map.copyOf(offsets);
        registerIsolated();
    }

    static void registerIsolated() {
        var id = SinguloFabric.id("ergosphere_leviathan");
        TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, id, EntityType.Builder.of(ErgosphereLeviathan::new, MobCategory.MONSTER)
                .sized(2.2F, 2.2F).clientTrackingRange(12).updateInterval(1).fireImmune().build(id.toString()));
        FabricDefaultAttributeRegistry.register(TYPE, ErgosphereLeviathan.attributes());
        for (String cue : List.of("emerge", "hatchling", "burst", "roar", "swallow", "rise", "dive")) {
            String key = "ergosphere_leviathan." + cue;
            var soundId = SinguloFabric.id(key);
            SOUNDS.put(key, Registry.register(BuiltInRegistries.SOUND_EVENT, soundId, SoundEvent.createVariableRangeEvent(soundId)));
        }
    }
    private LeviathanEncounter() {}
}
