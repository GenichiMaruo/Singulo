package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.ruin.RuinBoss;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/** Server GameTest only. The station supplies a charged body; its type is never a random ruin print. */
abstract class AdvancedAndroid extends FactoryPrototype {
    static final int GUARD_RANGE = 14, STATE_CHARGING_FOLLOW = 6, STATE_CRAFTING = 8, STATE_MINING = 9;
    static final int GESTURE_NONE = 0, GESTURE_NOD = 2;
    private static final EntityDataAccessor<Integer> GESTURE = SynchedEntityData.defineId(AdvancedAndroid.class, EntityDataSerializers.INT);
    private static final TagKey<EntityType<?>> BOSSES = TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath("c", "bosses"));
    private Entity gestureLook;
    private int gestureTicks;
    private boolean heldDecor;

    AdvancedAndroid(EntityType<? extends AdvancedAndroid> type, Level level) { super(type, level); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(GESTURE, GESTURE_NONE);
    }

    @Override protected int savedWeaponLimit() { return weaponLevelLimit(); }
    public abstract boolean builtInPack();
    public int builtInBatteries() { return 0; }
    @Override public int maxCharge() { return (int) ((long) super.maxCharge() * (2 + builtInBatteries()) / 2); }
    public float stateTime(float partialTick) { return visibleStateTicks() + partialTick; }
    boolean guardTargets(LivingEntity e) { return targetPolicy(e); }
    public boolean weaponStowed() { return state() == STATE_CRAFTING; }
    public boolean napping() { return isSleeping(); }
    public boolean dozing() { return napping(); }
    public static boolean lifeState(int state) { return state >= 90 && state <= 93; }
    public static boolean charging(int state) {
        return state == STATE_CHARGING || state == STATE_SOLAR || state == STATE_RESTING
                || state == STATE_CHARGING_FOLLOW || state == STATE_FLOAT_REST || state == STATE_SEABED_REST;
    }

    static boolean isBoss(Entity e) {
        return e instanceof RuinBoss || e != null && SinguloFabric.id("horizon_warden").equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()));
    }
    static boolean taggedBoss(Entity e) {
        return e.getType().is(BOSSES) || e.getType() == EntityType.ENDER_DRAGON || e.getType() == EntityType.WITHER;
    }

    public int gesture() { return entityData.get(GESTURE); }
    public void gesture(int kind, Entity look) { gesture(kind, look, 30); }
    void gesture(int kind, Entity look, int duration) {
        entityData.set(GESTURE, GESTURE_NONE);
        entityData.set(GESTURE, kind);
        gestureTicks = kind == GESTURE_NONE ? 0 : duration;
        gestureLook = look;
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide || gestureTicks <= 0) return;
        if (gestureLook != null && gestureLook.isAlive()) getLookControl().setLookAt(gestureLook, 60, 60);
        if (--gestureTicks == 0) gesture(GESTURE_NONE, null);
    }

    // The hand decor belongs to upstream inventory slot 36 + HAND (2). Leave legacy custody intact.
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        heldDecor = false;
        for (var entry : tag.getCompound("items").getList("Items", Tag.TAG_COMPOUND)) {
            if (((CompoundTag) entry).getByte("Slot") == 38) heldDecor = true;
        }
    }

    boolean showsHeldDecor() {
        return printed() && (state() == STATE_IDLE || state() == 90 || state() == 91) && !napping()
                && !isWorking() && getTarget() == null && gesture() == GESTURE_NONE && heldDecor;
    }
}
