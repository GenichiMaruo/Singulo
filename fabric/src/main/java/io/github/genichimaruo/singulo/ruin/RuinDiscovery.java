package io.github.genichimaruo.singulo.ruin;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.advancements.critereon.EntityPredicate;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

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

    private static final Milestone MILESTONE = new Milestone();

    public static void register() {
        Registry.register(BuiltInRegistries.TRIGGER_TYPES, SinguloFabric.id("milestone"), MILESTONE);
    }

    static void recordsComplete(ServerPlayer player) {
        MILESTONE.trigger(player, "records_all");
    }

    // RC1 SinguloTriggers.Milestone, shared by discovery and archive completion.
    private static final class Milestone extends SimpleCriterionTrigger<Milestone.Instance> {
        @Override
        public Codec<Instance> codec() {
            return Instance.CODEC;
        }

        public void trigger(ServerPlayer player, String id) {
            trigger(player, i -> i.id.equals(id));
        }

        public record Instance(Optional<ContextAwarePredicate> player, String id) implements SimpleInstance {
            public static final Codec<Instance> CODEC = RecordCodecBuilder.create(i -> i.group(
                    EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("player").forGetter(Instance::player),
                    Codec.STRING.fieldOf("id").forGetter(Instance::id)
            ).apply(i, Instance::new));
        }
    }

    public static void record(Player player, String ruin, BlockPos pos) {
        if (!(player instanceof ServerPlayer serverPlayer) || ruin.isEmpty()) return;
        // Notify on a real opening even for an existing discovery, never by replaying saved entries.
        if ("observation_post".equals(ruin)) MILESTONE.trigger(serverPlayer, "discover/observation_post");
        var current = discovered(player);
        var entry = new Discovered(ruin, pos.immutable());
        if (current.contains(entry)) return;
        var updated = new ArrayList<>(current);
        updated.add(entry);
        player.setAttached(DISCOVERED, List.copyOf(updated));
    }

    // RC2 FormationEffect.onChange and SinguloTriggers.milestoneNear share the registered
    // milestone trigger. The first successful check after load also counts, even without FX.
    public static void coolingTowerFormed(Level level, BlockPos controller) {
        if (level instanceof ServerLevel server) {
            for (ServerPlayer player : server.getEntitiesOfClass(ServerPlayer.class, new AABB(controller).inflate(32))) {
                MILESTONE.trigger(player, "formed/cooling_tower");
            }
        }
    }

    public static List<Discovered> discovered(Player player) {
        return player.getAttachedOrElse(DISCOVERED, List.of());
    }
}
