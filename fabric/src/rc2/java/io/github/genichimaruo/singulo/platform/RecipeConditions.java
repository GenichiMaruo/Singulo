package io.github.genichimaruo.singulo.platform;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import io.github.genichimaruo.singulo.Singulo;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceCondition;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditionType;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditions;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagManager;
import net.minecraft.util.GsonHelper;

/** Preserve conditions in existing Singulo pack overrides and in patches to a lower pack.
 * Fabric evaluates the merged resource after prepare(), with the real tag/registry lookup. */
public final class RecipeConditions {
    private static final String LEGACY = "neoforge:conditions";
    private static final String VALUE = "neoforge:value";
    private static final ThreadLocal<Set<ResourceLocation>> LOADING_ITEMS = new ThreadLocal<>();

    private RecipeConditions() {}

    public static void register() {
        ResourceConditions.register(TagEmpty.TYPE);
        CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> LOADING_ITEMS.remove());
    }

    // Fabric's tags_populated tests the presence of a key, including a tag with values: [].
    // At condition evaluation time the live registry still contains the previous reload's tags.
    public static void loadingTags(TagManager manager) {
        var populated = new HashSet<ResourceLocation>();
        for (var result : manager.getResult()) {
            if (result.key().equals(Registries.ITEM)) {
                result.tags().forEach((name, entries) -> {
                    if (!entries.isEmpty()) populated.add(name);
                });
                break;
            }
        }
        LOADING_ITEMS.set(populated);
    }

    private record TagEmpty(ResourceLocation tag) implements ResourceCondition {
        private static final ResourceConditionType<TagEmpty> TYPE = ResourceConditionType.create(
                Singulo.id("tag_empty"), ResourceLocation.CODEC.fieldOf("tag").xmap(TagEmpty::new, TagEmpty::tag));

        @Override public ResourceConditionType<?> getType() { return TYPE; }

        @Override public boolean test(HolderLookup.Provider registries) {
            var populated = LOADING_ITEMS.get();
            if (populated != null) return !populated.contains(tag);
            var key = TagKey.create(Registries.ITEM, tag);
            return registries == null || registries.lookup(Registries.ITEM).flatMap(items -> items.get(key))
                    .map(entries -> entries.size() == 0).orElse(true);
        }
    }

    private static boolean usesSingulo(ResourceLocation id, JsonObject recipe) {
        var value = recipe.has(LEGACY) && GsonHelper.isObjectNode(recipe, VALUE) ? recipe.getAsJsonObject(VALUE) : recipe;
        return Singulo.MODID.equals(id.getNamespace()) || GsonHelper.isStringValue(value, "type")
                && value.get("type").getAsString().startsWith("singulo:");
    }

    /** NeoForge reserves leading underscores for metadata. Other Fabric mods can still use them. */
    public static boolean isMetadata(ResourceLocation id, JsonElement json) {
        return id.getPath().startsWith("_") && (Singulo.MODID.equals(id.getNamespace())
                || json.isJsonObject() && usesSingulo(id, json.getAsJsonObject()));
    }

    /** Include addon recipes using a Singulo serializer outside the mod's own namespace. */
    public static boolean needsConversion(ResourceLocation id, JsonObject recipe) {
        return usesSingulo(id, recipe) && (recipe.has(LEGACY) || RecipeIngredients.process(recipe, false));
    }

    public static JsonObject translate(JsonObject recipe) {
        // ConditionalOps accepts a recipe inline or as the payload of neoforge:value.
        // Unwrap after merging patches, so a patch can still address the original fields.
        boolean wrapped = recipe.has(LEGACY) && recipe.has(VALUE);
        var translated = (wrapped ? GsonHelper.getAsJsonObject(recipe, VALUE) : recipe).deepCopy();
        RecipeIngredients.process(translated, true);
        if (!recipe.has(LEGACY)) return translated;
        var conditions = new JsonArray();
        if (wrapped) appendFabric(conditions, recipe);
        appendFabric(conditions, translated);
        for (var old : GsonHelper.getAsJsonArray(recipe, LEGACY)) {
            var condition = convert(GsonHelper.convertToJsonObject(old, "condition"));
            conditions.add(ResourceCondition.CODEC.encodeStart(JsonOps.INSTANCE, condition)
                    .getOrThrow(IllegalArgumentException::new));
        }
        // Fabric 0.116 accepts the whole resource when decoding a load condition fails.
        // Validate even addon conditions, to prevent one malformed entry bypassing all
        // the others. The actual tag and registry tests still run at apply time.
        ResourceCondition.LIST_CODEC.parse(JsonOps.INSTANCE, conditions).getOrThrow(IllegalArgumentException::new);
        translated.remove(LEGACY);
        translated.add(ResourceConditions.CONDITIONS_KEY, conditions);
        return translated;
    }

    private static void appendFabric(JsonArray target, JsonObject source) {
        var conditions = source.get(ResourceConditions.CONDITIONS_KEY);
        if (conditions == null) return;
        if (conditions.isJsonArray()) target.addAll(conditions.getAsJsonArray().deepCopy());
        else target.add(conditions.deepCopy());
    }

    private static ResourceCondition convert(JsonObject obj) {
        String type = string(obj, "type");
        return switch (type) {
            case "neoforge:true" -> ResourceConditions.alwaysTrue();
            case "neoforge:false" -> ResourceConditions.alwaysFalse();
            case "neoforge:mod_loaded" -> ResourceConditions.allModsLoaded(string(obj, "modid"));
            case "neoforge:item_exists" -> ResourceConditions.registryContains(Registries.ITEM, id(obj, "item"));
            case "neoforge:tag_empty" -> new TagEmpty(id(obj, "tag"));
            case "neoforge:not" -> ResourceConditions.not(convert(GsonHelper.getAsJsonObject(obj, "value")));
            case "neoforge:and", "neoforge:or" -> {
                var values = new ArrayList<ResourceCondition>();
                for (var value : GsonHelper.getAsJsonArray(obj, "values")) {
                    values.add(convert(GsonHelper.convertToJsonObject(value, "condition")));
                }
                ResourceCondition[] children = values.toArray(ResourceCondition[]::new);
                yield type.equals("neoforge:and") ? ResourceConditions.and(children) : ResourceConditions.or(children);
            }
            default -> throw new IllegalArgumentException("Unsupported recipe condition " + type);
        };
    }

    // NeoForge's Codec.STRING and ResourceLocation.CODEC reject numbers and booleans.
    // Coercing them to a missing ID could make a negation or tag_empty pass.
    private static String string(JsonObject obj, String key) {
        if (!GsonHelper.isStringValue(obj, key)) throw new IllegalArgumentException("Expected a string for " + key);
        return obj.get(key).getAsString();
    }

    private static ResourceLocation id(JsonObject obj, String key) {
        var name = string(obj, key);
        var id = ResourceLocation.tryParse(name);
        if (id == null) throw new IllegalArgumentException("Invalid " + key + " ID " + name);
        return id;
    }
}
