package io.github.genichimaruo.singulo.platform;

import com.mojang.serialization.Codec;
import io.github.genichimaruo.singulo.Singulo;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

public final class EntityData {
    private EntityData() {}

    /** Keep the grant on the same player attachment used by the Fabric prototype. */
    public static final AttachmentType<Boolean> HANDBOOK_GIVEN = AttachmentRegistry.create(
            Singulo.id("singulo_handbook_given"), builder -> builder.persistent(Codec.BOOL).copyOnDeath());

    /** Small per-entity flags for camera permits, ruins, loot and raids. */
    public static final AttachmentType<CompoundTag> PERSISTENT = AttachmentRegistry.create(Singulo.id("entity_data"),
            builder -> builder.initializer(CompoundTag::new).persistent(CompoundTag.CODEC).copyOnDeath());

    /** Relinquish only flight granted by the drive. Preserve creative, spectator and pre-existing flight. */
    public static void flight(ServerPlayer player, boolean enabled) {
        var abilities = player.getAbilities();
        var data = player.getAttached(PERSISTENT);
        boolean granted = data != null && data.getBoolean("DriveFlight");
        if (enabled && !abilities.mayfly) {
            player.getAttachedOrCreate(PERSISTENT).putBoolean("DriveFlight", true);
            abilities.mayfly = true;
            player.onUpdateAbilities();
        } else if ((!enabled || player.isCreative() || player.isSpectator()) && granted) {
            data.remove("DriveFlight");
            if (!player.isCreative() && !player.isSpectator()) {
                abilities.mayfly = false;
                abilities.flying = false;
                player.onUpdateAbilities();
            }
        }
    }
}
