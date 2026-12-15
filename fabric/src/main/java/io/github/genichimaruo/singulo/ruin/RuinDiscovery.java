package io.github.genichimaruo.singulo.ruin;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** Records manually discovered ruins in the original logical format, using Fabric player attachments. */
public final class RuinDiscovery {
    public record Discovered(String ruin, BlockPos pos) {
        public static final Codec<Discovered> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("ruin").forGetter(Discovered::ruin),
                BlockPos.CODEC.fieldOf("pos").forGetter(Discovered::pos)
        ).apply(i, Discovered::new));
    }

    private static final AttachmentType<List<Discovered>> DISCOVERED = AttachmentRegistry.create(
            SinguloFabric.id("discovered_ruins"), builder -> builder
                    .persistent(Discovered.CODEC.listOf()).copyOnDeath());

    private RuinDiscovery() {}

    /** Initialize on startup so the codec is present even before any chest is opened. */
    public static void register() {}

    public static void record(Player player, String ruin, BlockPos pos) {
        if (!(player instanceof ServerPlayer) || ruin.isEmpty()) return;
        var current = discovered(player);
        var entry = new Discovered(ruin, pos.immutable());
        if (current.contains(entry)) return;
        var updated = new ArrayList<>(current);
        updated.add(entry);
        player.setAttached(DISCOVERED, List.copyOf(updated));
    }

    public static List<Discovered> discovered(Player player) {
        return player.getAttachedOrElse(DISCOVERED, List.of());
    }
}
