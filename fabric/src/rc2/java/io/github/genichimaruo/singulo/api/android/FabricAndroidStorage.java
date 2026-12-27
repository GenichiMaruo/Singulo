package io.github.genichimaruo.singulo.api.android;

import io.github.genichimaruo.singulo.Singulo;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.lookup.v1.block.BlockApiLookup;
import net.fabricmc.fabric.api.lookup.v1.item.ItemApiLookup;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * Optional Fabric providers for the RC2 Android workshop. Loading these lookups does not
 * require Mekanism. Chemical amounts are the API's whole mB, separate from Fabric fluids.
 */
public final class FabricAndroidStorage {
    public static final BlockApiLookup<Storage<ResourceLocation>, Direction> CHEMICAL_BLOCK =
            BlockApiLookup.get(Singulo.id("chemical_storage"), Storage.asClass(), Direction.class);
    public static final ItemApiLookup<Storage<ResourceLocation>, ContainerItemContext> CHEMICAL_ITEM =
            ItemApiLookup.get(Singulo.id("chemical_storage"), Storage.asClass(), ContainerItemContext.class);
    public static final BlockApiLookup<Dashboard, Direction> DASHBOARD =
            BlockApiLookup.get(Singulo.id("qio_dashboard"), Dashboard.class, Direction.class);

    private static final Map<ResourceLocation, Chemical> CHEMICALS = new ConcurrentHashMap<>();

    private FabricAndroidStorage() {}

    /** Register the same IDs on client and server during mod initialization. Icons use the block atlas. */
    public static void registerChemical(ResourceLocation id, Chemical info) {
        if (CHEMICALS.putIfAbsent(id, info) != null) throw new IllegalArgumentException("Duplicate chemical " + id);
    }

    public static boolean hasChemicals() { return !CHEMICALS.isEmpty(); }

    @Nullable
    public static Chemical chemical(ResourceLocation id) { return CHEMICALS.get(id); }

    public record Chemical(Component name, int tint, @Nullable ResourceLocation icon, boolean gaseous) {
        public Chemical {
            Objects.requireNonNull(name);
            tint &= 0xFFFFFF;
        }
    }

    /** Return a stable frequency instance shared by all dashboards connected to the same network. */
    public interface Dashboard {
        Direction facing();
        /** Check the effective block permissions including owner overrides. No actor is impersonated. */
        boolean allowsPublicAutomation();
        @Nullable Frequency frequency();
    }

    /** The security domain, owner and name identify stock claims across server restarts. */
    public interface Frequency {
        String security();
        /** Public, unowned frequencies use the null owner in their persistent identity. */
        @Nullable UUID owner();
        String name();
        Storage<ItemVariant> items();
    }
}
