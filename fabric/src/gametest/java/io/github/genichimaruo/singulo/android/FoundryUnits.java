package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

/** Test-only station and encounter dispatch. Never append these prototypes to the ordinary fabricator enum. */
public enum FoundryUnits {
    BLADE("blade"), WHIP("whip"), SABER("saber"), AXE("axe"), BIT("bit"),
    GUNNER("gunner", 3, 2), KATANA("katana", 3, 2), SPARK("spark", 3, 2),
    SHIFT("shift", 3, 3), MEDIC("medic", 2, 2), SCYTHE("scythe", 3, 2);

    public final String id;
    final int printMultiplier, weaponLevels;
    FoundryUnits(String id) { this(id, 1, 2); }
    FoundryUnits(String id, int printMultiplier, int weaponLevels) {
        this.id = id;
        this.printMultiplier = printMultiplier;
        this.weaponLevels = weaponLevels;
    }
    public String memoryId() { return "android_memory_" + id; }
    public static FoundryUnits[] ruinKinds() { return new FoundryUnits[]{BLADE, WHIP, SABER}; }
    public static FoundryUnits[] prototypes() { return new FoundryUnits[]{AXE, BIT}; }

    public RuinAndroid create(ServerLevel level) {
        if (printMultiplier != 1) throw new IllegalStateException("Not a factory pattern: " + id);
        var key = SinguloFabric.id(id + "_android");
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(key).orElseThrow();
        if (!(type.create(level) instanceof RuinAndroid unit)
                || (unit instanceof FactoryPrototype p ? p.pattern() != this : !id.equals(unit.kind().id)))
            throw new IllegalStateException("Wrong foundry unit " + key);
        return unit;
    }

    public static void mark(RuinAndroid unit, boolean prototype) {
        if (prototype != (unit instanceof FactoryPrototype)) throw new IllegalArgumentException("Wrong line output");
        unit.makeFactoryMade(prototype);
    }

    // Occasional encounter queries only. Keep the existing lifecycle as the sole source of truth.
    public static boolean factoryMade(RuinAndroid unit) {
        return !unit.isGuard() && unit.saveWithoutId(new CompoundTag()).getBoolean("factory_made");
    }
    public static boolean prototype(RuinAndroid unit) {
        return unit instanceof FactoryPrototype && unit.saveWithoutId(new CompoundTag()).getBoolean("prototype");
    }
}
