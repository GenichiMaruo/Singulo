package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.minecraft.resources.ResourceLocation;

/** The three original fabricator variants, in original order. This does not register entity types. */
public enum RuinAndroidKind {
    BLADE("blade"), WHIP("whip"), SABER("saber");

    public static final float WIDTH = 0.55F;
    public static final float HEIGHT = 1.65F;
    public static final float EYE_HEIGHT = 1.46F;
    public static final int TRACKING_RANGE = 10;
    public final String id;
    public final int weaponLevels = 2; // Original per-type cap for all three ruin variants.
    public final ResourceLocation entityId;
    public final ResourceLocation memoryId;

    RuinAndroidKind(String id) {
        this.id = id;
        entityId = SinguloFabric.id(id + "_android");
        memoryId = SinguloFabric.id("android_memory_" + id);
    }

    public static RuinAndroidKind byId(String id) {
        for (RuinAndroidKind kind : values()) if (kind.id.equals(id)) return kind;
        return null;
    }
}
