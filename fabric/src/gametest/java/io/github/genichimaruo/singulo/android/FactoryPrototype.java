package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.ruin.RuinGuards;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Same actor data for foundry combat and station printing; only owner assignment creates a guard. */
public abstract class FactoryPrototype extends RuinAndroid {
    private static final EntityDataAccessor<Integer> UPGRADE_TIER =
            SynchedEntityData.defineId(FactoryPrototype.class, EntityDataSerializers.INT);

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(UPGRADE_TIER, 0);
    }

    public final int upgradeTier() { return entityData.get(UPGRADE_TIER); }

    @Override protected final void syncStationUpgrades(AndroidUpgrades value) {
        super.syncStationUpgrades(value);
        entityData.set(UPGRADE_TIER, value.tier());
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        // The base already restored the weapon cap and persistent attribute modifiers.
        entityData.set(UPGRADE_TIER, AndroidUpgrades.load(tag.getCompound("upgrades")).tier());
    }

    protected FactoryPrototype(EntityType<? extends RuinAndroid> type, Level level) { super(type, level); }
    public abstract FoundryUnits pattern();
    @Nullable @Override public final RuinAndroidKind kind() { return RuinAndroidKind.byId(pattern().id); }
    @Override protected final int weaponLevelLimit() { return pattern().weaponLevels; }

    @Override protected final boolean validChargeDock(ServerLevel level, BlockPos pos) {
        return isGuard() && super.validChargeDock(level, pos);
    }

    @Override boolean canHit(LivingEntity target) {
        return target != null && (isGuard() || !RuinGuards.isGuard(target)) && super.canHit(target);
    }
    protected final boolean floating() { return isNoGravity(); }
}
