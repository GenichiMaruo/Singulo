package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/** Shared registry entries for the loader, client renderers and isolated progression tests. */
public record RuinAndroidRegistration(EntityType<BladeAndroid> blade, EntityType<WhipAndroid> whip,
                                      EntityType<SaberAndroid> saber, AndroidFabricatorBlock fabricator) {
    public static RuinAndroidRegistration registered() {
        return Entries.INSTANCE;
    }

    // Fabric entrypoint ordering can differ when fixture mods are installed.
    // Class initialization makes every entrypoint use the same registry objects.
    private static final class Entries {
        private static final RuinAndroidRegistration INSTANCE = register();
    }

    private static RuinAndroidRegistration register() {
        for (RuinAndroidKind kind : RuinAndroidKind.values()) {
            if (BuiltInRegistries.ENTITY_TYPE.containsKey(kind.entityId)) throw new IllegalStateException("Duplicate ruin Android " + kind.entityId);
        }
        var blade = entity(RuinAndroidKind.BLADE, BladeAndroid::new);
        var whip = entity(RuinAndroidKind.WHIP, WhipAndroid::new);
        var saber = entity(RuinAndroidKind.SABER, SaberAndroid::new);
        var fabricator = new RegisteredFabricator(BlockBehaviour.Properties.of().mapColor(MapColor.SAND)
                .strength(-1, 3_600_000).noLootTable().sound(net.minecraft.world.level.block.SoundType.STONE).lightLevel(s -> 7));
        var id = SinguloFabric.id("ruin_android_fabricator");
        Registry.register(BuiltInRegistries.BLOCK, id, fabricator);
        fabricator.type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.create((pos, state) -> new AndroidFabricatorBlockEntity(fabricator.type, pos, state), fabricator).build());
        return new RuinAndroidRegistration(blade, whip, saber, fabricator);
    }

    private static <T extends RuinAndroid> EntityType<T> entity(RuinAndroidKind kind, EntityType.EntityFactory<T> create) {
        var type = Registry.register(BuiltInRegistries.ENTITY_TYPE, kind.entityId,
                EntityType.Builder.of(create, MobCategory.MONSTER).sized(RuinAndroidKind.WIDTH, RuinAndroidKind.HEIGHT)
                        .eyeHeight(RuinAndroidKind.EYE_HEIGHT).clientTrackingRange(RuinAndroidKind.TRACKING_RANGE).build(null));
        FabricDefaultAttributeRegistry.register(type, RuinAndroid.createAttributes());
        return type;
    }

    private static final class RegisteredFabricator extends AndroidFabricatorBlock {
        private BlockEntityType<AndroidFabricatorBlockEntity> type;
        RegisteredFabricator(Properties properties) { super(properties); }
        @Override protected BlockEntityType<AndroidFabricatorBlockEntity> fabricatorType() { return type; }
    }
}
