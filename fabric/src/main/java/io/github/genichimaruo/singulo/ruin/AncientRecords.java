package io.github.genichimaruo.singulo.ruin;

import com.mojang.serialization.Codec;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;

/** Ordered, personal archive records. The handbook view is integrated separately. */
public final class AncientRecords {
    private static final List<String> RECORDS = IntStream.rangeClosed(1, 20)
            .mapToObj(i -> String.format(Locale.ROOT, "r%02d", i)).toList();
    private static final AttachmentType<List<String>> DECODED = AttachmentRegistry.create(SinguloFabric.id("records"),
            builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath()
                    .syncWith(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(64)), AttachmentSyncPredicate.targetOnly()));

    private AncientRecords() {}
    public static void register() {}

    public static String learnNext(ServerPlayer player) {
        String learned = learnNext(player, RECORDS);
        // Hidden entries share the history but do not count towards the public archive.
        if (learned != null && decoded(player).containsAll(RECORDS)) {
            RuinDiscovery.recordsComplete(player);
        }
        return learned;
    }

    public static List<String> decoded(net.minecraft.world.entity.player.Player player) {
        return player == null ? List.of() : List.copyOf(player.getAttachedOrElse(DECODED, List.of()));
    }

    // Independent reading orders append to the same owner-synced, persistent list.
    static String learnNext(ServerPlayer player, List<String> order) {
        List<String> have = decoded(player);
        for (String id : order) {
            if (!have.contains(id)) {
                List<String> updated = new ArrayList<>(have);
                updated.add(id);
                player.setAttached(DECODED, List.copyOf(updated));
                return id;
            }
        }
        return null;
    }
}
