package io.github.genichimaruo.singulo.compat.jei;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.client.ClientSecretRecipes;
import io.github.genichimaruo.singulo.data.ConfigMigration;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.machine.MachineRecipeIndex;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.recipe.MachineRecipe;
import io.github.genichimaruo.singulo.recipe.SecretRecipes;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IJeiRuntime;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.storage.LevelResource;

/** Exercise the TOML watcher, datapack reload and JEI index in the disposable integrated world. */
public final class Rc2JeiReloadCheck {
    public static final ResourceLocation CRAFTING_TABLE = ResourceLocation.withDefaultNamespace("crafting_table");
    private static final String SECRET = "android_memory_scythe";
    private static final String PACK = "rc2-probe-secret";
    private record Settings(int time, int buffer, int energy, int cable) {}
    private static final List<Settings> SETTINGS = List.of(
            new Settings(1, 1, 1, 2000), new Settings(1, 1, 1, 2100),
            new Settings(1, 2, 1, 2100), new Settings(1, 2, 2, 2100),
            new Settings(2, 2, 1, 2100), new Settings(1, 1, 1, 2000));
    private static int index;
    private static IJeiRuntime previous;
    private static CompletableFuture<Map<ResourceLocation, Integer>> serverTimes;
    private static CompletableFuture<Void> reloading;

    private Rc2JeiReloadCheck() {}

    public static void prepare(String world) {
        var phase = Singulo.id("probe_world_config");
        var event = ServerLifecycleEvents.SERVER_STARTING;
        event.addPhaseOrdering(phase, Event.DEFAULT_PHASE);
        event.register(phase, server -> {
            if (server.getWorldData().getLevelName().equals(world)) write(server, StandardOpenOption.CREATE_NEW);
        });
    }

    // Never edit the instance's config/singulo-server.toml.
    private static void write(MinecraftServer server, StandardOpenOption action) {
        var path = server.getWorldPath(LevelResource.ROOT).resolve("serverconfig/singulo-server.toml");
        var settings = SETTINGS.get(index);
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, "[general]\nsettingsVersion = " + ConfigMigration.CURRENT
                    + "\n[stages]\nstage1TimeMultiplier = " + settings.time + ".0"
                    + "\n[power]\nmachineBufferMultiplier = " + settings.buffer + ".0"
                    + "\nmachineEnergyMultiplier = " + settings.energy + ".0"
                    + "\n[transport]\ncopperCableRate = " + settings.cable + "\n",
                    StandardOpenOption.WRITE, action);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean knowsCraftingTable() {
        return Minecraft.getInstance().player.getRecipeBook().getCollections().stream().anyMatch(group ->
                group.hasKnownRecipes() && group.getRecipes().stream().anyMatch(h -> h.id().equals(CRAFTING_TABLE)));
    }

    // The key needs 200 kFE. A standard precision assembler holds 100 kFE.
    @SuppressWarnings("removal")
    private static void checkUpgrade(IJeiRuntime runtime, Settings settings) {
        var manager = runtime.getRecipeManager();
        var type = SinguloJeiPlugin.TYPES.get(MachineType.PRECISION_ASSEMBLER);
        var id = Singulo.id("precision_assembler/singularity_key");
        var key = manager.createRecipeLookup(type).includeHidden().get()
                .filter(r -> id.equals(SinguloJeiPlugin.RECIPE_IDS.get(r))).findFirst().orElseThrow();
        var layout = manager.createRecipeLayoutDrawable(manager.getRecipeCategory(type), key,
                runtime.getJeiHelpers().getFocusFactory().getEmptyFocusGroup()).orElseThrow();
        var slots = layout.getRecipeSlotsView().getSlotViews(RecipeIngredientRole.CATALYST);
        boolean required = 200_000 * settings.energy > 100_000 * settings.buffer;
        if (slots.size() != (required ? 1 : 0)) {
            throw new IllegalStateException("JEI capacity upgrade mismatch for " + settings + ", slots=" + slots.size());
        }
    }

    public static boolean tick(MinecraftServer server, int age) {
        var settings = SETTINGS.get(index);
        if (age >= 700) throw new IllegalStateException("JEI reload timeout for " + settings
                + ", loaded=" + ServerConfig.STAGE1_TIME_MULTIPLIER.get() + "/" + ServerConfig.MACHINE_BUFFER_MULTIPLIER.get());
        if (ServerConfig.STAGE1_TIME_MULTIPLIER.get() != settings.time
                || ServerConfig.COPPER_CABLE_RATE.get() != settings.cable
                || ServerConfig.MACHINE_ENERGY_MULTIPLIER.get() != settings.energy
                || ServerConfig.MACHINE_BUFFER_MULTIPLIER.get() != settings.buffer) return false;
        var runtime = JeiSearch.runtime;
        if (runtime == null) return false;
        if (previous != null) {
            var before = SETTINGS.get(index - 1);
            boolean changed = before.time != settings.time || before.energy != settings.energy || before.buffer != settings.buffer;
            if (changed && previous == runtime) return false;
            if (!changed && previous != runtime) throw new IllegalStateException("Cable rate triggered a JEI reload");
        }
        // The knowledge packet can arrive a frame after the new recipe list.
        if (!knowsCraftingTable()) return false;
        if (serverTimes == null) {
            serverTimes = server.submit(() -> MachineRecipeIndex.station(server.overworld(), MachineType.COMPRESSOR)
                    .stream().collect(Collectors.toMap(RecipeHolder::id, h -> h.value().time())));
        }
        if (!serverTimes.isDone()) return false;
        // Include hidden entries so an old recipe hidden instead of being replaced also fails.
        var displayed = runtime.getRecipeManager().createRecipeLookup(SinguloJeiPlugin.TYPES.get(MachineType.COMPRESSOR))
                .includeHidden().get().collect(Collectors.toMap(
                        r -> Objects.requireNonNull(SinguloJeiPlugin.RECIPE_IDS.get(r), "Stale JEI entry"), MachineRecipe::time));
        var gravel = Singulo.id("compressor/gravel_from_cobblestone");
        if (!displayed.equals(serverTimes.join()) || displayed.getOrDefault(gravel, -1) != 20 * settings.time) {
            throw new IllegalStateException("JEI/server recipe mismatch for " + settings
                    + ", JEI=" + displayed + ", server=" + serverTimes.join());
        }
        checkUpgrade(runtime, settings);
        Rc2JeiChecks.verifyRecipes(true);
        serverTimes = null;
        if (++index == SETTINGS.size()) {
            previous = null;
            return true;
        }
        previous = runtime;
        write(server, StandardOpenOption.TRUNCATE_EXISTING);
        return false;
    }

    /** Change requirements without granting or revoking anything. Keep the original earned
     * criterion so removing the extra requirement must reveal the recipe again. */
    private static CompletableFuture<Void> reloadSecret(MinecraftServer server, boolean lock) {
        var packs = server.getPackRepository();
        if (lock) {
            try {
                var root = Files.createDirectory(Files.createDirectories(server.getWorldPath(LevelResource.DATAPACK_DIR))
                        .resolve(PACK));
                Files.writeString(root.resolve("pack.mcmeta"), """
                        {"pack":{"description":"Singulo hidden recipe probe","pack_format":48}}
                        """, StandardOpenOption.CREATE_NEW);
                var dir = Files.createDirectories(root.resolve("data/singulo/advancement/secret_recipe"));
                Files.writeString(dir.resolve(SECRET + ".json"), """
                        {"criteria":{"archivist_halo":{"trigger":"minecraft:impossible"},
                                     "probe_lock":{"trigger":"minecraft:impossible"}}}
                        """, StandardOpenOption.CREATE_NEW);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            packs.reload();
            if (!packs.addPack("file/" + PACK)) throw new IllegalStateException("Secret probe pack not found");
        } else if (!packs.removePack("file/" + PACK)) {
            throw new IllegalStateException("Secret probe pack not active");
        }
        return server.reloadResources(packs.getSelectedIds());
    }

    public static boolean tickSecret(MinecraftServer server, int age, boolean lock) {
        if (age >= 700) throw new IllegalStateException("Secret recipe reload timed out, lock=" + lock);
        if (reloading == null) {
            previous = Objects.requireNonNull(JeiSearch.runtime, "Missing original JEI runtime");
            reloading = server.submit(() -> reloadSecret(server, lock)).thenCompose(f -> f).thenRunAsync(() -> {
                var player = server.overworld().players().getFirst();
                var advancement = Objects.requireNonNull(server.getAdvancements().get(Singulo.id("secret_recipe/" + SECRET)));
                var progress = player.getAdvancements().getOrStartProgress(advancement);
                var earned = progress.getCriterion("archivist_halo");
                if (earned == null || !earned.isDone() || (progress.getCriterion("probe_lock") != null) != lock
                        || SecretRecipes.revealed(player).contains(SECRET) == lock) {
                    throw new IllegalStateException("Unexpected reloaded advancement, lock=" + lock + ": " + progress);
                }
            }, server);
            return false;
        }
        if (!reloading.isDone()) return false;
        reloading.join();
        if (JeiSearch.runtime == null || JeiSearch.runtime == previous || !knowsCraftingTable()) return false;
        if (ClientSecretRecipes.revealed(SECRET) == lock) {
            throw new IllegalStateException("Stale hidden recipe snapshot after datapack reload, lock=" + lock);
        }
        Rc2JeiChecks.verifySecret(!lock);
        previous = null;
        reloading = null;
        return true;
    }
}
