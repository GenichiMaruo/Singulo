package io.github.genichimaruo.singulo.platform;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.genichimaruo.singulo.Singulo;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.recipe.v1.ingredient.CustomIngredient;
import net.fabricmc.fabric.api.recipe.v1.ingredient.CustomIngredientSerializer;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

/** NeoForge ingredient syntax in pack recipes and in saved alternative materials for android orders. */
public final class RecipeIngredients {
    private static final List<String> INPUTS = List.of("ingredient", "restore", "base", "addition", "template");
    private static final String FABRIC_TYPE = "fabric:type";
    private static final RegistryOps<JsonElement> BUILT_INS =
            RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY).createSerializationContext(JsonOps.INSTANCE);
    private static volatile RegistryOps<JsonElement> orderOps = BUILT_INS;

    private RecipeIngredients() {}

    public static void register() {
        ComponentIngredient.register();
        CustomIngredientSerializer.register(Difference.SERIALIZER);
        CustomIngredientSerializer.register(Intersection.SERIALIZER);
        CustomIngredientSerializer.register(BlockTag.SERIALIZER);
        // A card stores an ingredient as text. Even an ordinary component ingredient needs an
        // item registry, and enchanted samples need the registries of the world doing the work.
        ServerLifecycleEvents.SERVER_STARTING.register(server ->
                orderOps = server.registryAccess().createSerializationContext(JsonOps.INSTANCE));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> orderOps = BUILT_INS);
    }

    public static RegistryOps<JsonElement> orderOps() {
        return orderOps;
    }

    // Only visit ingredient slots. In particular, a "type" in arbitrary custom data is not a serializer.
    static boolean process(JsonObject recipe, boolean apply) {
        boolean changed = false;
        for (String field : INPUTS) changed |= field(recipe, field, apply);
        if (GsonHelper.isObjectNode(recipe, "key")) {
            var keys = recipe.getAsJsonObject("key");
            for (String key : keys.keySet()) changed |= field(keys, key, apply);
        }
        if (GsonHelper.isArrayNode(recipe, "ingredients")) {
            var inputs = recipe.getAsJsonArray("ingredients");
            for (int i = 0; i < inputs.size(); i++) {
                var input = inputs.get(i);
                if (input.isJsonObject() && input.getAsJsonObject().has("ingredient")) {
                    changed |= field(input.getAsJsonObject(), "ingredient", apply);
                } else if (needsConversion(input)) {
                    if (apply) inputs.set(i, translate(input));
                    changed = true;
                }
            }
        }
        return changed;
    }

    private static boolean field(JsonObject parent, String name, boolean apply) {
        var raw = parent.get(name);
        if (!needsConversion(raw)) return false;
        if (apply) parent.add(name, translate(raw));
        return true;
    }

    private static boolean needsConversion(JsonElement raw) {
        if (raw == null) return false;
        if (raw.isJsonArray()) {
            for (var child : raw.getAsJsonArray()) if (needsConversion(child)) return true;
        } else if (raw.isJsonObject()) {
            var object = raw.getAsJsonObject();
            return GsonHelper.isStringValue(object, "type") && object.get("type").getAsString().startsWith("neoforge:");
        }
        return false;
    }

    /** The input is a private copy of a recipe or a freshly parsed saved ingredient. */
    public static JsonElement translate(JsonElement raw) {
        if (!needsConversion(raw)) return raw;
        if (raw.isJsonArray()) {
            // Vanilla arrays in Fabric accept only item and tag entries. Preserve mixed alternatives.
            var any = new JsonObject();
            any.addProperty(FABRIC_TYPE, "fabric:any");
            any.add("ingredients", children(raw.getAsJsonArray()));
            return any;
        }
        var object = raw.getAsJsonObject();
        String type = object.remove("type").getAsString();
        // A patch may leave the original item or item tag alongside the new type. NeoForge
        // dispatches by type, but Fabric retries vanilla when the custom codec rejects input.
        object.remove("item");
        if (!type.equals("neoforge:block_tag")) object.remove("tag");
        switch (type) {
            case "neoforge:components" -> object.addProperty(FABRIC_TYPE, ComponentIngredient.ID.toString());
            case "neoforge:block_tag" -> {
                // The field name collides with vanilla's tag. Check the block codec first.
                BlockTag.CODEC.codec().parse(JsonOps.INSTANCE, object).getOrThrow(IllegalArgumentException::new);
                object.addProperty(FABRIC_TYPE, BlockTag.ID.toString());
            }
            case "neoforge:compound" -> {
                var list = compoundChildren(object);
                object.remove("children");
                object.addProperty(FABRIC_TYPE, "fabric:any");
                object.add("ingredients", list);
            }
            case "neoforge:intersection" -> {
                object.addProperty(FABRIC_TYPE, Intersection.ID.toString());
                children(GsonHelper.getAsJsonArray(object, "children"));
            }
            case "neoforge:difference" -> {
                object.addProperty(FABRIC_TYPE, Difference.ID.toString());
                field(object, "base", true);
                field(object, "subtracted", true);
            }
            default -> throw new IllegalArgumentException("Unsupported recipe ingredient " + type);
        }
        return object;
    }

    private static JsonArray compoundChildren(JsonObject object) {
        // RC2 accepts the legacy "ingredients" alias if "children" cannot be decoded.
        if (object.has("children")) {
            try {
                return children(GsonHelper.getAsJsonArray(object, "children"));
            } catch (IllegalArgumentException | JsonParseException ex) {
                if (!object.has("ingredients")) throw ex;
            }
        }
        return children(GsonHelper.getAsJsonArray(object, "ingredients"));
    }

    private static JsonArray children(JsonArray list) {
        if (list.isEmpty()) throw new IllegalArgumentException("Expected at least one ingredient");
        // NeoForge's LIST_CODEC uses a map codec per entry. The operands of a
        // difference use the full ingredient codec and may themselves be lists.
        for (int i = 0; i < list.size(); i++) {
            if (!list.get(i).isJsonObject()) throw new IllegalArgumentException("Expected an ingredient object at index " + i);
            list.set(i, translate(list.get(i)));
        }
        return list;
    }

    private record Serializer<T extends CustomIngredient>(ResourceLocation id, MapCodec<T> codec,
            StreamCodec<RegistryFriendlyByteBuf, T> packet) implements CustomIngredientSerializer<T> {
        @Override public ResourceLocation getIdentifier() { return id; }
        @Override public MapCodec<T> getCodec(boolean allowEmpty) { return codec; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, T> getPacketCodec() { return packet; }
    }

    // A required machine ingredient may have an empty exclusion list. The Fabric
    // serializer propagates CODEC_NONEMPTY to both operands, but RC2 accepts [] here.
    private record Difference(Ingredient base, Ingredient subtracted) implements CustomIngredient {
        private static final ResourceLocation ID = Singulo.id("difference");
        private static final Serializer<Difference> SERIALIZER = new Serializer<>(ID,
                RecordCodecBuilder.mapCodec(instance -> instance.group(
                        Ingredient.CODEC.fieldOf("base").forGetter(Difference::base),
                        Ingredient.CODEC.fieldOf("subtracted").forGetter(Difference::subtracted)
                ).apply(instance, Difference::new)),
                StreamCodec.composite(Ingredient.CONTENTS_STREAM_CODEC, Difference::base,
                        Ingredient.CONTENTS_STREAM_CODEC, Difference::subtracted, Difference::new));

        @Override public boolean test(ItemStack stack) { return base.test(stack) && !subtracted.test(stack); }
        @Override public List<ItemStack> getMatchingStacks() {
            return Arrays.stream(base.getItems()).filter(subtracted.negate()).toList();
        }
        @Override public boolean requiresTesting() { return base.requiresTesting() || subtracted.requiresTesting(); }
        @Override public CustomIngredientSerializer<?> getSerializer() { return SERIALIZER; }
    }

    // Fabric's "all" previews only its first child. RC2 also needs components supplied by a later
    // child to generate a usable example stack for android crafting and the recipe browser.
    private record Intersection(List<Ingredient> children) implements CustomIngredient {
        private static final ResourceLocation ID = Singulo.id("intersection");
        private static final Serializer<Intersection> SERIALIZER = new Serializer<>(ID,
                Ingredient.CODEC_NONEMPTY.listOf(1, Integer.MAX_VALUE).fieldOf("children")
                        .xmap(Intersection::new, Intersection::children),
                Ingredient.CONTENTS_STREAM_CODEC.apply(ByteBufCodecs.list()).map(Intersection::new, Intersection::children));

        @Override public boolean test(ItemStack stack) {
            for (var child : children) if (!child.test(stack)) return false;
            return !children.isEmpty();
        }

        @Override public List<ItemStack> getMatchingStacks() {
            return children.stream().flatMap(child -> Arrays.stream(child.getItems())).filter(this::test).toList();
        }

        @Override public boolean requiresTesting() { return true; }
        @Override public CustomIngredientSerializer<?> getSerializer() { return SERIALIZER; }
    }

    private record BlockTag(TagKey<Block> tag, @Nullable HolderSet<Block> syncedBlocks) implements CustomIngredient {
        private static final ResourceLocation ID = Singulo.id("block_tag");
        private static final MapCodec<BlockTag> CODEC = TagKey.codec(Registries.BLOCK)
                .fieldOf("tag").xmap(tag -> new BlockTag(tag, null), BlockTag::tag);
        private static final Serializer<BlockTag> SERIALIZER = new Serializer<>(ID, CODEC,
                StreamCodec.composite(ResourceLocation.STREAM_CODEC, value -> value.tag.location(),
                        ByteBufCodecs.holderSet(Registries.BLOCK), BlockTag::snapshot,
                        (id, blocks) -> new BlockTag(TagKey.create(Registries.BLOCK, id), blocks)));

        // Bind lazily on the server. A reload during login may have changed the
        // tag since configuration, so send its actual members with the recipe.
        private HolderSet<Block> snapshot() {
            return syncedBlocks != null ? syncedBlocks : HolderSet.direct(BuiltInRegistries.BLOCK.getTag(tag)
                    .map(values -> values.stream().toList()).orElseGet(List::of));
        }

        private Iterable<Holder<Block>> blocks() {
            return syncedBlocks != null ? syncedBlocks : BuiltInRegistries.BLOCK.getTagOrEmpty(tag);
        }

        @Override public boolean test(ItemStack stack) {
            boolean empty = true;
            for (var holder : blocks()) {
                var item = holder.value().asItem();
                if (item == Items.AIR) continue;
                if (stack.is(item)) return true;
                empty = false;
            }
            return empty && stack.is(Items.BARRIER);
        }

        @Override public List<ItemStack> getMatchingStacks() {
            var stacks = new ArrayList<ItemStack>();
            for (var holder : blocks()) {
                var stack = new ItemStack(holder.value());
                if (!stack.isEmpty()) stacks.add(stack);
            }
            if (stacks.isEmpty()) {
                var barrier = new ItemStack(Items.BARRIER);
                barrier.set(DataComponents.CUSTOM_NAME, Component.literal("Empty Tag: " + tag.location()));
                stacks.add(barrier);
            }
            return stacks;
        }

        @Override public boolean requiresTesting() { return false; }
        @Override public CustomIngredientSerializer<?> getSerializer() { return SERIALIZER; }
    }
}
