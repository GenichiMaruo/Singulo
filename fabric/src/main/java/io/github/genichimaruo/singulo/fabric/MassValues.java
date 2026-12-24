package io.github.genichimaruo.singulo.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.resource.IdentifiableResourceReloadListener;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.tags.TagKey;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Per-item values override tags; otherwise the last tag in datapack order wins. */
final class MassValues extends SimpleJsonResourceReloadListener implements IdentifiableResourceReloadListener {
    static final MassValues INSTANCE = new MassValues();
    static final TagKey<Item> METAL_CORE = TagKey.create(Registries.ITEM, SinguloFabric.id("metal_core"));
    private record Tagged(TagKey<Item> tag, double mass) {}
    private record Table(Map<Item, Double> items, List<Tagged> tags) {}
    private volatile Table table = new Table(Map.of(), List.of());

    private MassValues() { super(new Gson(), "mass_values"); }
    @Override public ResourceLocation getFabricId() { return SinguloFabric.id("mass_values"); }

    @Override protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Map<Item, Double> items = new HashMap<>();
        List<Tagged> tags = new ArrayList<>();
        files.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(file -> {
            try {
                Map<Item, Double> localItems = new HashMap<>();
                List<Tagged> localTags = new ArrayList<>();
                for (var entry : file.getValue().getAsJsonObject().getAsJsonArray("entries")) {
                    var obj = entry.getAsJsonObject();
                    double mass = obj.get("mass").getAsDouble();
                    if (!Double.isFinite(mass) || mass < 0 || mass > 1e9 || obj.has("item") == obj.has("tag")) {
                        throw new IllegalArgumentException("Invalid mass entry");
                    }
                    if (obj.has("item")) {
                        BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(obj.get("item").getAsString()))
                                .ifPresent(item -> localItems.put(item, mass));
                    } else {
                        localTags.add(new Tagged(TagKey.create(Registries.ITEM,
                                ResourceLocation.parse(obj.get("tag").getAsString())), mass));
                    }
                }
                items.putAll(localItems);
                tags.addAll(localTags);
            } catch (RuntimeException ex) {
                SinguloFabric.LOGGER.warn("Ignoring invalid Singulo mass table {}", file.getKey(), ex);
            }
        });
        table = new Table(Map.copyOf(items), List.copyOf(tags));
    }

    double massOf(ItemStack stack) {
        Table snapshot = table;
        Double direct = snapshot.items().get(stack.getItem());
        if (direct != null) return direct;
        for (var entry : snapshot.tags().reversed()) {
            if (stack.is(entry.tag())) return entry.mass();
        }
        return 0;
    }
}
