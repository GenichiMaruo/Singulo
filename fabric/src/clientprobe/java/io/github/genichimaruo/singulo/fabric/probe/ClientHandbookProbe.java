package io.github.genichimaruo.singulo.fabric.probe;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.genichimaruo.singulo.client.HandbookScreen;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.item.HandbookItem;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.lwjgl.glfw.GLFW;
import org.slf4j.LoggerFactory;

/** Exercise real first join, right-click, navigation, key mapping and disk persistence. */
final class ClientHandbookProbe {
    private static final net.minecraft.world.level.block.Block GENERATOR = SinguloFabric.GENERATOR;
    private static final String WORLD = "singulo-handbook-probe";
    private static final String FULL = WORLD + "-full";
    private static final String BOOK = "singulo-handbook-ja.png", SEARCH = "singulo-handbook-search-ja.png";
    private enum Step { TITLE, JOIN, BOOK_OPEN, REPLACE, LOOKUP, SEARCH_OPEN, REOPEN, CHECK, FULL_JOIN, FULL_CHECK }
    private Step step = Step.TITLE;
    private boolean fullWorld, reopened;
    private int age;
    private String captured = "";
    private CompletableFuture<Void> task;

    private final FullInventoryCheck full = new FullInventoryCheck();

    /** A separate, fresh save. Only the first connection is seeded, before the actual JOIN callback. */
    private static final class FullInventoryCheck {
        private List<ItemStack> original;

        void install() {
            var phase = SinguloFabric.id("probe_before_handbook");
            ServerPlayConnectionEvents.JOIN.addPhaseOrdering(phase, Event.DEFAULT_PHASE);
            ServerPlayConnectionEvents.JOIN.register(phase, (handler, sender, server) -> {
                if (original != null || !FULL.equals(server.getWorldData().getLevelName())) return;
                var inventory = handler.player.getInventory();
                for (int slot = 0; slot < inventory.items.size(); slot++) {
                    require(inventory.getItem(slot).isEmpty(), "Expected fresh slot " + slot);
                    inventory.setItem(slot, new ItemStack(Items.COBBLESTONE, slot + 1));
                }
                inventory.offhand.set(0, new ItemStack(Items.SHIELD));
                original = java.util.stream.IntStream.range(0, inventory.getContainerSize())
                        .mapToObj(i -> inventory.getItem(i).copy()).toList();
                handler.player.inventoryMenu.broadcastChanges();
            });
        }

        void verify(ServerPlayer player, boolean reopened) {
            var inventory = player.getInventory();
            require(original != null && inventory.getFreeSlot() == -1, "Full fixture was not preserved");
            for (int i = 0; i < original.size(); i++) {
                require(ItemStack.matches(original.get(i), inventory.getItem(i)), "Changed slot " + i);
            }
            var drops = player.serverLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(16));
            require(drops.size() == (reopened ? 0 : 1), "Unexpected drops on "
                    + (reopened ? "reopen" : "first join") + ": " + drops.size());
            if (!reopened) {
                var stack = drops.getFirst().getItem();
                require(stack.getItem() instanceof HandbookItem && stack.getCount() == 1, "Expected only one Handbook");
                // Simulate losing the dropped book. Reopening must not create a replacement.
                drops.getFirst().discard();
            }
        }
    }

    ClientHandbookProbe() {
        full.install();
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof HandbookScreen)) return;
            ScreenEvents.afterRender(screen).register((s, graphics, x, y, tickDelta) -> {
                String name = step == Step.BOOK_OPEN ? BOOK : step == Step.SEARCH_OPEN ? SEARCH : null;
                if (name == null || age < 12 || name.equals(captured) || client.getOverlay() != null) return;
                captured = name;
                graphics.flush();
                Screenshot.grab(client.gameDirectory, name, client.getMainRenderTarget(),
                        status -> LoggerFactory.getLogger(ClientHandbookProbe.class).info("{}", status.getString()));
            });
        });
    }

    private void next(Step target) {
        step = target;
        age = 0;
    }

    void tick(Minecraft client) {
        require(++age < 1800, "Timed out in " + step);
        var player = client.player;
        boolean playing = client.level != null && player != null && client.getSingleplayerServer() != null
                && client.gameMode != null && client.screen == null && client.getOverlay() == null;
        switch (step) {
            case TITLE -> {
                if (!(client.screen instanceof TitleScreen title) || client.getOverlay() != null || age < 50) return;
                require("Singuloハンドブック".equals(Component.translatable("item.singulo.handbook").getString()),
                        "Japanese Handbook translation is not active");
                create(client, title, fullWorld ? FULL : WORLD);
                next(fullWorld ? Step.FULL_JOIN : Step.JOIN);
            }
            case JOIN -> {
                if (!playing || age < 40 || !(player.getMainHandItem().getItem() instanceof HandbookItem)) return;
                var book = player.getMainHandItem();
                require(!player.isCreative() && book.getMaxStackSize() == 1
                        && player.getInventory().countItem(book.getItem()) == 1, "Expected one ordinary survival book");
                var input = CraftingInput.of(2, 1, java.util.List.of(new ItemStack(Items.BOOK), new ItemStack(Items.COPPER_INGOT)));
                var recipe = client.level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, client.level);
                require(recipe.isPresent() && recipe.get().value().assemble(input, client.level.registryAccess())
                        .is(book.getItem()), "Original book and copper recipe did not resolve");
                next(Step.BOOK_OPEN);
                client.gameMode.useItem(player, InteractionHand.MAIN_HAND);
            }
            case BOOK_OPEN -> {
                if (!(client.screen instanceof HandbookScreen book) || !ready(client, BOOK)) return;
                require(book.keyPressed(GLFW.GLFW_KEY_RIGHT, 0, 0) && book.keyPressed(GLFW.GLFW_KEY_LEFT, 0, 0),
                        "Original page navigation unavailable");
                int left = (book.width - Math.min(424, book.width - 8)) / 2;
                int top = (book.height - Math.min(260, book.height - 8)) / 2;
                book.mouseClicked(left + 12, top + 24, 0);
                require(book.charTyped('h', 0) && search(book).getValue().equals("h"), "Search input failed");
                book.onClose();
                var server = client.getSingleplayerServer();
                var uuid = player.getUUID();
                task = server.submit(() -> {
                    var owner = server.getPlayerList().getPlayer(uuid);
                    require(owner.getMainHandItem().getItem() instanceof HandbookItem, "Use consumed the Handbook");
                    // Remove the sole book so rejoining proves the flag, not a duplicate inventory check.
                    owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(GENERATOR));
                    owner.inventoryMenu.broadcastChanges();
                });
                next(Step.REPLACE);
            }
            case REPLACE -> {
                if (!task.isDone()) return;
                task.join();
                if (!playing || !player.getMainHandItem().is(GENERATOR.asItem())) return;
                KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_H));
                next(Step.LOOKUP);
            }
            case LOOKUP -> {
                if (!(client.screen instanceof HandbookScreen book)) return;
                require(search(book).getValue().equals("熱電発電機")
                        && search(book).getValue().equals(player.getMainHandItem().getHoverName().getString()),
                        "H did not search for the localized held item");
                next(Step.SEARCH_OPEN);
            }
            case SEARCH_OPEN -> {
                if (!ready(client, SEARCH)) return;
                leave(client);
                next(Step.REOPEN);
            }
            case REOPEN -> {
                if (age != 20) return;
                client.createWorldOpenFlows().openWorld(fullWorld ? FULL : WORLD,
                        () -> { throw new IllegalStateException("Cannot reopen Handbook probe world"); });
                next(fullWorld ? Step.FULL_JOIN : Step.CHECK);
            }
            case CHECK -> {
                if (!playing || age < 80 || !player.getMainHandItem().is(GENERATOR.asItem())) return;
                require(player.getInventory().items.stream().noneMatch(s -> s.getItem() instanceof HandbookItem),
                        "A second Handbook was granted on rejoin");
                leave(client);
                fullWorld = true;
                next(Step.TITLE);
            }
            case FULL_JOIN -> {
                if (!playing || age < 60) return;
                var server = client.getSingleplayerServer();
                var uuid = player.getUUID();
                task = server.submit(() -> full.verify(server.getPlayerList().getPlayer(uuid), reopened));
                next(Step.FULL_CHECK);
            }
            case FULL_CHECK -> {
                if (!task.isDone()) return;
                task.join();
                if (!reopened) {
                    reopened = true;
                    leave(client);
                    next(Step.REOPEN);
                    return;
                }
                LoggerFactory.getLogger(ClientHandbookProbe.class).info("SINGULO_FABRIC_HANDBOOK_FULL_OK");
                LoggerFactory.getLogger(ClientHandbookProbe.class).info("SINGULO_FABRIC_HANDBOOK_OK");
                client.stop();
            }
        }
    }

    private static void leave(Minecraft client) {
        client.level.disconnect();
        client.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")));
        client.setScreen(new TitleScreen());
    }

    private static void create(Minecraft client, TitleScreen title, String world) {
        require(!client.getLevelSource().levelExists(world), "Use a fresh Handbook probe directory");
        client.createWorldOpenFlows().createFreshLevel(world,
                new LevelSettings(world, GameType.SURVIVAL, false, Difficulty.PEACEFUL,
                        false, new GameRules(), WorldDataConfiguration.DEFAULT),
                new WorldOptions(123L, false, false),
                r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), title);
    }

    private static EditBox search(HandbookScreen book) {
        return book.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow();
    }

    private boolean ready(Minecraft client, String name) {
        var path = client.gameDirectory.toPath().resolve("screenshots").resolve(name);
        if (!captured.equals(name) || !Files.isRegularFile(path)) return false;
        try {
            var image = ImageIO.read(path.toFile());
            return image != null && image.getWidth() >= 640 && image.getHeight() >= 360;
        } catch (IOException unfinished) {
            return false;
        }
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
