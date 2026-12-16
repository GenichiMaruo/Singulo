package io.github.genichimaruo.singulo.android;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/** Original print and ownership persistence, independent of a variant's combat and renderer. */
final class AndroidLifecycle {
    static final int PRINT_TICKS = 60;
    static final int HOME_RADIUS = 18;
    static final int DEFAULT_CHARGE = 2800;

    private int print = PRINT_TICKS;
    private int charge;
    private boolean facilitySpawned;
    private boolean guard;
    private UUID owner;
    private boolean factoryMade;
    private boolean prototype;
    private boolean dismantling;
    private UUID jammedBy;
    private int jamTicks;
    private int jamMissing;
    private GlobalPos address;
    private BlockPos unresolvedHome;

    AndroidLifecycle(int chargeCapacity) {
        charge = chargeCapacity;
    }

    int print() { return print; }
    int charge() { return charge; }
    boolean printed() { return print == PRINT_TICKS; }
    boolean guard() { return guard; }
    UUID owner() { return owner; }
    boolean facilitySpawned() { return facilitySpawned; }
    boolean factoryMade() { return factoryMade; }
    boolean prototype() { return prototype; }
    boolean dismantling() { return dismantling; }
    UUID jammedBy() { return jammedBy; }
    boolean jammed() { return jammedBy != null || jamTicks > 0; }
    GlobalPos address() { return address; }
    BlockPos unresolvedHome() { return unresolvedHome; }

    void startPrinting() { print = 0; }

    void skipPrinting(int ticks) {
        print = (int) Mth.clamp((long) print + ticks, 0, PRINT_TICKS - 1L);
    }

    /** Returns true exactly on the tick printing completes. */
    boolean advancePrinting() {
        return print < PRINT_TICKS && ++print == PRINT_TICKS;
    }

    void setCharge(int value, int capacity) {
        charge = Mth.clamp(value, 0, Math.max(0, capacity));
    }

    void setHome(GlobalPos address) {
        this.address = address;
        unresolvedHome = null;
    }

    BlockPos localHome(ResourceKey<Level> dimension) {
        return address != null && address.dimension().equals(dimension) ? address.pos() : null;
    }

    void startFacilityPrint(GlobalPos home) {
        facilitySpawned = true;
        setHome(home);
        startPrinting();
    }

    void assignOwner(UUID id, GlobalPos home) {
        guard = true;
        owner = id;
        setHome(home);
    }

    void markFactory(boolean prototype) {
        factoryMade = true;
        this.prototype = prototype;
    }

    void jamFor(int ticks) { jamTicks = Math.max(jamTicks, ticks); }

    void jam(UUID source) {
        jammedBy = source;
        jamMissing = 0;
    }

    void unjam() {
        jammedBy = null;
        jamMissing = 0;
    }

    void advanceJam(int tickCount, boolean sourcePresent) {
        if (jamTicks > 0) --jamTicks;
        if (jammedBy != null && tickCount % 20 == 0) {
            jamMissing = sourcePresent ? 0 : jamMissing + 1;
            if (jamMissing >= 3) unjam();
        }
    }

    void save(CompoundTag tag) {
        tag.putBoolean("facility_spawned", facilitySpawned);
        tag.putInt("print", print);
        tag.putInt("charge", charge);
        if (address != null || unresolvedHome != null) {
            tag.put("home", NbtUtils.writeBlockPos(address != null ? address.pos() : unresolvedHome));
            if (address != null) tag.putString("home_dimension", address.dimension().location().toString());
        }
        if (factoryMade) {
            tag.putBoolean("factory_made", true);
            tag.putBoolean("prototype", prototype);
        }
        if (jammedBy != null) tag.putUUID("jammed_by", jammedBy);
        if (jamTicks > 0) tag.putInt("jam_ticks", jamTicks);
        if (guard) {
            tag.putBoolean("guard", true);
            tag.putBoolean("dismantling", dismantling);
            if (owner != null) tag.putUUID("owner", owner);
        }
    }

    void load(CompoundTag tag, ResourceKey<Level> dimension, int capacity) {
        facilitySpawned = tag.getBoolean("facility_spawned");
        print = tag.contains("print", Tag.TAG_ANY_NUMERIC) ? Mth.clamp(tag.getInt("print"), 0, PRINT_TICKS) : PRINT_TICKS;
        setCharge(tag.contains("charge", Tag.TAG_ANY_NUMERIC) ? tag.getInt("charge") : capacity, capacity);
        guard = tag.getBoolean("guard");
        owner = guard && tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        dismantling = tag.getBoolean("dismantling");
        factoryMade = tag.getBoolean("factory_made");
        prototype = tag.getBoolean("prototype");
        jammedBy = tag.hasUUID("jammed_by") ? tag.getUUID("jammed_by") : null;
        jamTicks = Math.max(0, tag.getInt("jam_ticks"));
        jamMissing = 0;
        setHome(null);
        NbtUtils.readBlockPos(tag, "home").ifPresent(pos -> {
            var id = ResourceLocation.tryParse(tag.getString("home_dimension"));
            if (id != null && tag.contains("home_dimension", Tag.TAG_STRING)) {
                setHome(GlobalPos.of(ResourceKey.create(Registries.DIMENSION, id), pos));
            } else if (guard) {
                // Only the actual station can prove an older owner's UUID link.
                unresolvedHome = pos;
            } else {
                setHome(GlobalPos.of(dimension, pos));
            }
        });
    }
}
