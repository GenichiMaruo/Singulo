package io.github.genichimaruo.singulo.platform.entity;

import io.github.genichimaruo.singulo.android.PendingConstructionCargo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.platform.EntityData;
import io.github.genichimaruo.singulo.ruin.AndroidJam;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** The Fabric experiment kept one withdrawn stack outside the Android inventory. */
public record LegacyAndroidData(int origin, @Nullable CompoundTag custody) {
    private static final String CUSTODY = "fabric_construction_custody";

    @Nullable
    public static LegacyAndroidData read(CompoundTag tag) {
        var stage = tag.contains(AndroidJam.ORIGIN_STAGE) ? tag : tag.getCompound("NeoForgeData");
        int origin = Math.clamp(stage.getInt(AndroidJam.ORIGIN_STAGE), 0, 5);
        var custody = tag.contains(CUSTODY, Tag.TAG_COMPOUND) ? tag.getCompound(CUSTODY).copy() : null;
        return origin > 0 || custody != null ? new LegacyAndroidData(origin, custody) : null;
    }

    public static boolean oldAssignment(CompoundTag tag) {
        // The experimental station saved a stopped job. Its reservations are not physical items.
        return tag.hasUUID("fabric_construction_station_id") || tag.contains(CUSTODY);
    }

    public void save(CompoundTag tag) {
        if (origin > 0) tag.putInt(AndroidJam.ORIGIN_STAGE, origin);
        if (custody != null) tag.put(CUSTODY, custody.copy());
    }

    /** Wait until the entity actually joins the world. A preview or rejected spawn must not issue a return. */
    public boolean restore(RuinAndroid android, ServerLevel level) {
        if (origin > 0) android.getAttachedOrCreate(EntityData.PERSISTENT).putInt(AndroidJam.ORIGIN_STAGE, origin);
        if (custody == null) return true;
        // Keep unreadable cargo on the saved entity. Never guess its owner or create a second stack.
        if (!custody.hasUUID("owner")) return false;
        var stack = ItemStack.parseOptional(level.registryAccess(), custody.getCompound("item"));
        if (stack.isEmpty()) return false;
        PendingConstructionCargo.get(level.getServer()).keep(custody.getUUID("owner"), stack);
        return true;
    }
}
