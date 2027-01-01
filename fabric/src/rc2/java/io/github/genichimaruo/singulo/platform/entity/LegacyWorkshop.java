package io.github.genichimaruo.singulo.platform.entity;

import io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/** The experimental FieldWorkshop linked one rack and one port by position and UUID. */
public record LegacyWorkshop(UUID owner, UUID identity, CompoundTag links) {
    private static final String PENDING = "fabric_workshop_links";

    /** Unlinked Fabric racks and delivery ports still belonged to the player who placed them. */
    @Nullable
    public static LegacyWorkshop read(CompoundTag tag) {
        if (tag.contains(PENDING, Tag.TAG_COMPOUND)) tag = tag.getCompound(PENDING);
        if (!tag.contains("links", Tag.TAG_COMPOUND) || !tag.hasUUID("owner")
                || !tag.hasUUID("escrow_console_identity")) return null;
        return new LegacyWorkshop(tag.getUUID("owner"),
                tag.getUUID("escrow_console_identity"), tag.getCompound("links").copy());
    }

    /** Keep both identities until the other end is loaded. Never request its chunk. */
    public void save(CompoundTag tag) {
        var pending = new CompoundTag();
        pending.putUUID("owner", owner);
        pending.putUUID("escrow_console_identity", identity);
        pending.put("links", links.copy());
        tag.put(PENDING, pending);
    }

    @Nullable
    private BlockPos destination(String key, BlockPos here) {
        if (!links.contains(key, Tag.TAG_LONG) || !links.hasUUID(key + "_id")) return null;
        var target = BlockPos.of(links.getLong(key));
        return !target.equals(here) && target.closerThan(here, WorkConsoleBlockEntity.LINK_RANGE) ? target : null;
    }

    public void includeEndpoints(BlockPos here, Set<BlockPos> positions) {
        for (var key : List.of("rack", "port")) {
            var destination = destination(key, here);
            if (destination != null) positions.add(destination);
        }
    }

    @Nullable
    public BlockPos console(ServerLevel level, BlockPos here) {
        var pos = destination("console", here);
        if (pos == null || !(LoadedChunks.blockEntity(level, pos) instanceof WorkConsoleBlockEntity controller)
                || !matchesController(controller, here)
                || !controller.acceptLegacyEndpoint(here, identity)) return null;
        return pos;
    }

    /** A restored private endpoint must never follow a replacement at the same coordinates. */
    public boolean matchesController(WorkConsoleBlockEntity controller, BlockPos here) {
        return !controller.isRemoved() && controller.getBlockPos().equals(destination("console", here))
                && owner.equals(controller.owner()) && links.getUUID("console_id").equals(controller.escrowConsoleIdentity());
    }

    /** Detaching an endpoint preserves the original owner's private standalone device. */
    public LegacyWorkshop withController(@Nullable WorkConsoleBlockEntity controller) {
        var link = new CompoundTag();
        if (controller != null) {
            link.putLong("console", controller.getBlockPos().asLong());
            link.putUUID("console_id", controller.escrowConsoleIdentity());
        }
        return new LegacyWorkshop(owner, identity, link);
    }

    public boolean consume(BlockPos here, BlockPos target, UUID id) {
        for (var key : List.of("rack", "port")) {
            if (!target.equals(destination(key, here)) || !id.equals(links.getUUID(key + "_id"))) continue;
            links.remove(key);
            links.remove(key + "_id");
            return true;
        }
        return false;
    }

    public static boolean oldMiningOrder(CompoundTag tag) {
        if (!tag.contains("work_state", Tag.TAG_COMPOUND)) return false;
        var state = tag.getCompound("work_state");
        return state.contains("cargo_slot", Tag.TAG_INT) && state.hasUUID("work_console_identity")
                && state.contains("dimension", Tag.TAG_STRING) && !state.contains("job");
    }
}
