package io.github.genichimaruo.singulo.fabric;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.genichimaruo.singulo.dev.ItemSupply;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;

/** Integrated development world only. No new item, recipe type, inventory or tick path. */
public final class DevelopmentBoards implements ModInitializer {
    private record Board(Item output, int count, int stage, int time, int energy,
                         List<String> shape, List<ProcessingMachineRecipe.Part> parts) {
        boolean accepts(ProcessingMachineRecipe r) {
            return r.station().equals("precision_assembler") && r.result().is(output)
                    && r.result().getCount() == count && r.result().getComponentsPatch().isEmpty()
                    && r.stage() == stage && r.time() == time && r.energy() == energy
                    && r.priority() == 0 && r.minSize() == 0 && r.byproduct().isEmpty()
                    && shape.equals(r.shape()) && parts.equals(r.ingredients());
        }
    }

    private static Item resolve(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id))
                .orElseThrow(() -> new IllegalStateException("Missing board item " + id));
    }

    private static Board board(JsonObject spec) {
        var shape = new ArrayList<String>();
        spec.getAsJsonArray("shape").forEach(row -> shape.add(row.getAsString()));
        var parts = new ArrayList<ProcessingMachineRecipe.Part>();
        for (var element : spec.getAsJsonArray("ingredients")) {
            var part = element.getAsJsonObject();
            var atom = part.getAsJsonObject("ingredient");
            Ingredient ingredient = atom.has("tag")
                    ? Ingredient.of(TagKey.create(Registries.ITEM, ResourceLocation.parse(atom.get("tag").getAsString())))
                    : Ingredient.of(resolve(atom.get("item").getAsString()));
            parts.add(new ProcessingMachineRecipe.Part(ingredient, part.get("count").getAsInt(), 0));
        }
        var result = spec.getAsJsonObject("result");
        return new Board(resolve(result.get("id").getAsString()), result.get("count").getAsInt(),
                spec.get("stage").getAsInt(), spec.get("time").getAsInt(), spec.get("energy").getAsInt(),
                List.copyOf(shape), List.copyOf(parts));
    }

    @Override public void onInitialize() {
        var stream = Objects.requireNonNull(DevelopmentBoards.class.getResourceAsStream("/singulo-dev-boards.json"));
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            var index = JsonParser.parseReader(reader).getAsJsonObject();
            for (var id : index.getAsJsonArray("required")) {
                var path = id.getAsString();
                var material = ItemSupply.Material.valueOf(path.toUpperCase(Locale.ROOT));
                if (material.item() != resolve("singulo:" + path)) throw new IllegalStateException(path);
            }
            var boards = new ArrayList<Board>();
            index.getAsJsonArray("boards").forEach(el -> boards.add(board(el.getAsJsonObject())));
            if (boards.size() != 13) throw new IllegalStateException("Incomplete development board catalog");
            // Keep all original checks after this extension point, including the 21-cell payment plan.
            ProcessingMachineRecipe.acceptsForgeBoard = ProcessingMachineRecipe.acceptsForgeBoard.or(
                    recipe -> boards.stream().anyMatch(b -> b.accepts(recipe)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
