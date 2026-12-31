package io.github.genichimaruo.singulo.registry;

import io.github.genichimaruo.singulo.Singulo;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

public final class SinguloDamageTypes {
    /** 潮汐力。防具を無視する（タグ minecraft:bypasses_armor）。 */
    public static final ResourceKey<DamageType> TIDAL = ResourceKey.create(Registries.DAMAGE_TYPE, Singulo.id("tidal"));

    /** 事象の地平線。無敵・防具・耐性・効果・エンチャント・盾・不死のトーテムをすべて無視する（タグ）。 */
    public static final ResourceKey<DamageType> EVENT_HORIZON = ResourceKey.create(Registries.DAMAGE_TYPE, Singulo.id("event_horizon"));

    /** 降着ジェット鍛造炉のジェットとビーム。防具を無視する（タグ minecraft:bypasses_armor）。 */
    public static final ResourceKey<DamageType> JET_BEAM = ResourceKey.create(Registries.DAMAGE_TYPE, Singulo.id("jet_beam"));

    /**
     * 九尾の光砲。強さと守り方はふつうのモブの攻撃と同じで、押さない・勢いを止めない（タグ no_knockback・no_impact）。
     * 続けて当たるので、当たるたびに動きを上書きすると、歩いて抜け出せない。
     */
    public static final ResourceKey<DamageType> TAIL_RAY = ResourceKey.create(Registries.DAMAGE_TYPE, Singulo.id("tail_ray"));

    /** 当たっても押さないダメージ。1.20.1 のゲーム本体にはないタグで、NoKnockbackDamageMixin が効かせる。 */
    public static final TagKey<DamageType> NO_KNOCKBACK = TagKey.create(Registries.DAMAGE_TYPE, new ResourceLocation("no_knockback"));

    private SinguloDamageTypes() {}

    public static DamageSource tailRay(Level level, Entity attacker) {
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(TAIL_RAY), attacker);
    }

    public static DamageSource jetBeam(Level level) {
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(JET_BEAM));
    }

    public static DamageSource eventHorizon(Level level) {
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(EVENT_HORIZON));
    }

    public static DamageSource tidal(Level level, @Nullable Entity attacker) {
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(TIDAL), attacker);
    }
}
