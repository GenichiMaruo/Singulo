package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.item.SinguloItem;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;

/** Real Echo encounter pieces, registered only in the isolated development profile. */
final class EchoEncounter {
    static EntityType<EchoSentinel> TYPE;
    static EchoProjectorBlock PROJECTOR;
    static BlockEntityType<EchoProjectorBlockEntity> PROJECTOR_ENTITY;
    private static final Map<String, SoundEvent> SOUNDS = new HashMap<>();

    private EchoEncounter() {}

    static void registerIsolated() {
        var id = SinguloFabric.id("echo_sentinel");
        TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, id, EntityType.Builder.of(EchoSentinel::new, MobCategory.MONSTER)
                .sized(0.9F, 2.4F).clientTrackingRange(10).fireImmune().build(id.toString()));
        FabricDefaultAttributeRegistry.register(TYPE, EchoSentinel.createAttributes());
        var projectorId = SinguloFabric.id("echo_projector");
        PROJECTOR = Registry.register(BuiltInRegistries.BLOCK, projectorId, new EchoProjectorBlock(
                BlockBehaviour.Properties.of().mapColor(MapColor.DIAMOND).strength(1.5F, 6)
                        .sound(SoundType.AMETHYST).lightLevel(s -> 8).noOcclusion()));
        PROJECTOR_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, projectorId,
                FabricBlockEntityTypeBuilder.create(EchoProjectorBlockEntity::new, PROJECTOR).build());
        Registry.register(BuiltInRegistries.ITEM, projectorId, new BlockItem(PROJECTOR, new Item.Properties()));
        material("sentinel_core", 3);
        material("awakening_echo_core", 5);
        material("echo_chapter", 5);
        for (String cue : List.of("echo_sentinel.emerge", "echo_sentinel.awake", "echo_sentinel.summon",
                "echo_sentinel.blink", "echo_sentinel.bolt", "echo_sentinel.strike_windup", "echo_sentinel.strike",
                "echo_sentinel.lance_aim", "echo_sentinel.lance_fire", "echo_sentinel.circle_cast", "echo_sentinel.circle_erupt",
                "echo_sentinel.echo_vanish", "echo_sentinel.death_unravel", "echo_sentinel.death_shatter", "echo_sentinel.hurt",
                "echo_projector.power_down", "guardian_core.awaken", "vault.unseal", "android.katana_iai_release")) {
            var soundId = SinguloFabric.id(cue);
            SOUNDS.put(cue, BuiltInRegistries.SOUND_EVENT.getOptional(soundId).orElseGet(() ->
                    Registry.register(BuiltInRegistries.SOUND_EVENT, soundId, SoundEvent.createVariableRangeEvent(soundId))));
        }
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, entity) ->
                !state.is(PROJECTOR) || !RuinBoss.emergingNear(world, pos));
    }

    private static void material(String id, int stage) {
        Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(id), new SinguloItem(new Item.Properties(), stage, false));
    }

    static SoundEvent sound(String id) { return SOUNDS.get(id); }

    static Item awakeningCore(EntityType<?> type) {
        return type == TYPE ? BuiltInRegistries.ITEM.getOptional(SinguloFabric.id("awakening_echo_core")).orElse(null) : null;
    }

    static ItemStack hiddenMemory() {
        return BuiltInRegistries.ITEM.getOptional(SinguloFabric.id("android_memory_katana"))
                .map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    /** Isolated ordinary arena entry. The real vault and guardian-core trigger are not registered in this slice. */
    static EchoSentinel begin(ServerLevel level, BlockPos home, List<BlockPos> projectors, ServerPlayer entrant) {
        if (TYPE == null || entrant.level() != level || !RuinBoss.challenger(entrant)
                || !RuinGuards.canSummon(level, entrant) || !level.isLoaded(home)
                || Math.abs(entrant.getX() - (home.getX() + 0.5)) > 9
                || Math.abs(entrant.getZ() - (home.getZ() + 0.5)) > 9
                || Math.abs(entrant.getY() - home.getY()) > 8) return null;
        if (!level.getEntitiesOfClass(EchoSentinel.class, new AABB(home).inflate(24),
                boss -> !boss.isMinion() && !boss.isRemoved() && home.equals(boss.home())).isEmpty()) return null;
        var boss = TYPE.create(level);
        if (boss == null) return null;
        boss.moveTo(home.getX() + 0.5, home.getY() + 1.0 + boss.spawnHeight(), home.getZ() + 0.5, 0, 0);
        boss.awaken(home);
        boss.setProjectors(projectors.stream().filter(p -> level.isLoaded(p) && level.getBlockState(p).is(PROJECTOR)
                && p.distSqr(home) <= 16 * 16).toList());
        boss.startEmerging();
        if (!level.addFreshEntity(boss)) return null;
        level.playSound(null, home, sound("guardian_core.awaken"), net.minecraft.sounds.SoundSource.HOSTILE, 2, 1);
        return boss;
    }
}
