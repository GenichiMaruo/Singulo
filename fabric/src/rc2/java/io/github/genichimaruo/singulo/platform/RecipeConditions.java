package io.github.genichimaruo.singulo.platform;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import io.github.genichimaruo.singulo.Singulo;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceCondition;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditions;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;

/** Preserve conditions in existing Singulo pack overrides and in patches to a lower pack.
 * Fabric evaluates the merged resource after prepare(), with the real tag/registry lookup. */
public final class RecipeConditions {
    private static final String LEGACY = "neoforge:conditions";
    private static final List<String> INPUTS = List.of("ingredients", "ingredient", "restore", "key", "base",
            "addition", "template");

    private RecipeConditions() {}

    /** Include addon recipes using a Singulo serializer outside the mod's own namespace. */
    public static boolean needsConversion(ResourceLocation id, JsonObject recipe) {
        if (!Singulo.MODID.equals(id.getNamespace()) && (!GsonHelper.isStringValue(recipe, "type")
                || !recipe.get("type").getAsString().startsWith("singulo:"))) {
            return false;
        }
        if (recipe.has(LEGACY)) return true;
        for (String field : INPUTS) if (components(recipe.get(field), false)) return true;
        return false;
    }

    private static boolean components(JsonElement element, boolean convert) {
        if (element == null) return false;
        boolean found = false;
        if (element.isJsonArray()) {
            for (var child : element.getAsJsonArray()) found |= components(child, convert);
        } else if (element.isJsonObject()) {
            var obj = element.getAsJsonObject();
            if (GsonHelper.isStringValue(obj, "type") && "neoforge:components".equals(obj.get("type").getAsString())) {
                if (convert) {
                    obj.remove("type");
                    obj.addProperty("fabric:type", ComponentIngredient.ID.toString());
                }
                return true;
            }
            for (var entry : obj.entrySet()) found |= components(entry.getValue(), convert);
        }
        return found;
    }

    public static JsonObject translate(JsonObject recipe) {
        var translated = recipe.deepCopy();
        for (String field : INPUTS) components(translated.get(field), true);
        if (!recipe.has(LEGACY)) return translated;
        var conditions = new JsonArray();
        var nativeConditions = translated.get(ResourceConditions.CONDITIONS_KEY);
        if (nativeConditions != null) {
            if (nativeConditions.isJsonArray()) conditions.addAll(nativeConditions.getAsJsonArray());
            else conditions.add(nativeConditions);
        }
        for (var old : GsonHelper.getAsJsonArray(recipe, LEGACY)) {
            var condition = convert(GsonHelper.convertToJsonObject(old, "condition"));
            conditions.add(ResourceCondition.CODEC.encodeStart(JsonOps.INSTANCE, condition)
                    .getOrThrow(IllegalArgumentException::new));
        }
        translated.remove(LEGACY);
        translated.add(ResourceConditions.CONDITIONS_KEY, conditions);
        return translated;
    }

    private static ResourceCondition convert(JsonObject obj) {
        String type = GsonHelper.getAsString(obj, "type");
        return switch (type) {
            case "neoforge:true" -> ResourceConditions.alwaysTrue();
            case "neoforge:false" -> ResourceConditions.alwaysFalse();
            case "neoforge:mod_loaded" -> ResourceConditions.allModsLoaded(GsonHelper.getAsString(obj, "modid"));
            case "neoforge:item_exists" -> ResourceConditions.registryContains(Registries.ITEM, id(obj, "item"));
            case "neoforge:tag_empty" -> ResourceConditions.not(ResourceConditions.tagsPopulated(
                    TagKey.create(Registries.ITEM, id(obj, "tag"))));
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

    private static ResourceLocation id(JsonObject obj, String key) {
        var name = GsonHelper.getAsString(obj, key);
        var id = ResourceLocation.tryParse(name);
        if (id == null) throw new IllegalArgumentException("Invalid " + key + " ID " + name);
        return id;
    }
}
