package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.*;
import io.github.genichimaruo.singulo.android.work.*;
import io.github.genichimaruo.singulo.registry.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.advancements.Advancement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.client.event.ToastAddEvent;

/** Development-only GUI smoke harness. Included only through tools/review/gui.gradle. */
@EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
public final class GuiReviewHarness {
    private static final BlockPos STATION = new BlockPos(0, 80, 0), CONSOLE = new BlockPos(3, 80, 0),
            RACK = new BlockPos(4, 80, 0), DELIVERY = new BlockPos(5, 80, 0), CHEST = new BlockPos(3, 80, 1);
    private static int ticks, phase;
    private static UUID androidId;
    private static volatile boolean prepared;
    private static int ready;
    private static int lookupChapter, lookupPage;
    private static String bootScreen = "";
    private static String externalSort;
    private static int reloadBaseline, reloadWait;
    private static ItemStack item(String name) {
        return new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id(name)));
    }

    @EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ConfigReloadReview {
        private static int reloads;
        private static volatile boolean uiActive;

        @SubscribeEvent
        public static void reloaded(net.minecraftforge.fml.event.config.ModConfigEvent.Reloading event) {
            if (event.getConfig().getSpec() != io.github.genichimaruo.singulo.generated.ClientConfig.SPEC) return;
            // Forge may finish an initial file-correction callback before the UI exists.
            // The runtime watcher must serialize every reload once GUI inspection starts.
            if (!uiActive) return;
            if (!Minecraft.getInstance().isSameThread()) {
                throw new IllegalStateException("Client config reload raced the render thread");
            }
            reloads++;
        }
    }

    // 小さい画面では進捗の達成通知が装置の状態アイコンを覆う。撮影用クライアントでのみ除外する。
    @SubscribeEvent
    public static void skipAdvancementToast(ToastAddEvent event) {
        if (event.getToast() instanceof AdvancementToast) event.setCanceled(true);
    }

    // 通信やリサイズの途中で撮らない。1フレームで複数のtickが進むこともある。
    private static int rendered;

    @SubscribeEvent
    public static void rendered(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (phase < 2 || phase == 29 || phase == 99) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.getOverlay() != null || !readyForFrame(mc)) {
            rendered = 0;
        } else {
            rendered++;
        }
    }

    private static boolean readyForFrame(Minecraft mc) {
        var menu = mc.player.containerMenu;
        return switch (phase) {
            case 2, 3, 4, 19, 20, 24, 25 -> mc.screen instanceof AndroidScreen;
            case 5, 16, 18, 21 -> mc.screen instanceof AndroidStationScreen;
            case 6, 13 -> mc.screen instanceof WorkConsoleScreen && menu instanceof WorkConsoleMenu c && c.view() != null;
            case 8 -> menu instanceof WorkConsoleMenu c && (assemblyShown ? c.processing() : c.assembly());
            case 9 -> menu instanceof WorkConsoleMenu c && c.mode() == WorkConsoleBlockEntity.MODE_PROCEDURE;
            case 11 -> mc.screen instanceof RecipeRackScreen;
            case 12 -> mc.screen instanceof DeliveryPortScreen;
            case 17 -> mc.getWindow().getWidth() == 854 && mc.getWindow().getHeight() == 480;
            case 22 -> menu instanceof AndroidStationMenu station && station.patrolling();
            case 23 -> menu instanceof AndroidStationMenu station && station.ruleView();
            case 26 -> menu instanceof AndroidStationMenu station && !station.patrolling();
            case 28 -> mc.getWindow().getWidth() == 1280 && mc.getWindow().getHeight() == 800;
            default -> true;
        };
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) throws Exception {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (++ticks > 20 * 180) {
            capture(mc, "diagnostic-timeout");
            throw new IllegalStateException("GUI review timed out: phase=" + phase + " screen=" + mc.screen + " overlay=" + mc.getOverlay());
        }
        if (phase == 0 && mc.getOverlay() == null && mc.screen != null) {
            String screen = mc.screen.getClass().getName();
            if (!screen.equals(bootScreen)) {
                bootScreen = screen;
                Singulo.LOGGER.info("SINGULO_GUI_BOOT {} {}", screen, mc.screen.getTitle().getString());
            }
            // The disposable GameTest save enables experimental feature packs.
            // Forge asks for confirmation; accept only this specific review prompt.
            if (mc.screen instanceof net.minecraft.client.gui.screens.BackupConfirmScreen
                    && mc.screen.getTitle().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents title
                    && "selectWorld.backupQuestion.experimental".equals(title.getKey())) {
                for (var child : mc.screen.children()) {
                    if (child instanceof net.minecraft.client.gui.components.Button button
                            && button.getMessage().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents label
                            && "selectWorld.backupJoinSkipButton".equals(label.getKey()) && button.active) {
                        button.onPress();
                        return;
                    }
                }
            }
        }
        if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) {
            return;
        }
        if (phase == 29 && Boolean.getBoolean("singulo.machineGuiReview")) {
            MachineGuiReviewHarness.tick(mc);
            return;
        }
        // Opening menus and resizing can move the real cursor back onto a tooltip.
        org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 20, 20);
        if (phase == 0) {
            ConfigReloadReview.uiActive = true;
            // プレイヤーに進捗を付与せず、通知が撮影用の画面に残らないことを確かめる。
            var probe = new AdvancementToast(Advancement.Builder.advancement().build(Singulo.id("gui_review")));
            mc.getToasts().addToast(probe);
            if (mc.getToasts().getToast(AdvancementToast.class, probe.getToken()) != null) {
                throw new IllegalStateException("Advancement toast can cover the GUI review");
            }
            phase = 1;
            mc.getSingleplayerServer().execute(() -> prepare(mc));
            return;
        }
        if (!prepared || mc.getOverlay() != null || phase == 99) return;
        ready++;
        if (phase == 1) {
            // サーバーで用意した個体と設備をクライアントが受け取ってから最初のメニューを開く。
            if (ready < 30) return;
        } else if (rendered < 2) {
            return;
        }
        rendered = 0;
        switch (phase) {
            case 1 -> {
                org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 20, 20);
                openAndroid(mc);
                phase++;
            }
            case 2 -> {
                require(mc, AndroidScreen.class);
                capture(mc, "android-status");
                ((AndroidMenu) mc.player.containerMenu).setPage(AndroidMenu.PAGE_GEAR);
                phase++;
            }
            case 3 -> {
                capture(mc, "android-gear");
                ((AndroidMenu) mc.player.containerMenu).setPage(AndroidMenu.PAGE_DECOR);
                phase++;
            }
            case 4 -> { capture(mc, "android-decor"); openBlock(mc, STATION); phase++; }
            case 5 -> {
                require(mc, AndroidStationScreen.class);
                capture(mc, "station");
                openBlock(mc, CONSOLE);
                phase++;
            }
            case 6 -> {
                require(mc, WorkConsoleScreen.class);
                verifySearch(mc);
                capture(mc, "console-orders");
                ((WorkConsoleScreen) mc.screen).showRecordTab();
                phase++;
            }
            case 7 -> {
                capture(mc, "console-record-crafting");
                recordCorner(mc);
                mc.gameMode.handleInventoryButtonClick(mc.player.containerMenu.containerId, WorkConsoleMenu.BUTTON_MODE);
                phase++;
            }
            case 8 -> {
                if (!assemblyShown) {
                    assemblyShown = true;                 // 作業台の次は精密組立台。もう一度押すと加工
                    capture(mc, "console-record-assembly");
                    recordCorner(mc);
                    mc.gameMode.handleInventoryButtonClick(mc.player.containerMenu.containerId, WorkConsoleMenu.BUTTON_MODE);
                    return;
                }
                capture(mc, "console-record-processing");
                recordCorner(mc);
                mc.gameMode.handleInventoryButtonClick(mc.player.containerMenu.containerId, WorkConsoleMenu.BUTTON_MODE);
                phase++;
            }
            case 9 -> {
                capture(mc, "console-record-procedure");
                recordCorner(mc);
                var method = WorkConsoleScreen.class.getDeclaredMethod("openPicking", ItemStack.class);
                method.setAccessible(true);
                ((Popup) field(mc.screen, "recordPop")).open = false;
                method.invoke(mc.screen, new ItemStack(Items.OAK_PLANKS));
                int[] fresh = ((WorkConsoleScreen) mc.screen).freshButton();
                mc.screen.mouseClicked(fresh[0] + fresh[2] / 2, fresh[1] + fresh[3] / 2, 0);
                if (!(Boolean) field(mc.screen, "fresh")) throw new IllegalStateException("New order toggle did not enable");
                fresh = ((WorkConsoleScreen) mc.screen).freshButton();
                mc.screen.mouseClicked(fresh[0] + fresh[2] / 2, fresh[1] + fresh[3] / 2, 0);
                if ((Boolean) field(mc.screen, "fresh")) throw new IllegalStateException("New order toggle did not disable");
                phase++;
            }
            case 10 -> {
                capture(mc, "console-order-confirmation");
                verifyCrewSelection((WorkConsoleScreen) mc.screen);
                openBlock(mc, RACK);
                phase++;
            }
            case 11 -> {
                require(mc, RecipeRackScreen.class);
                capture(mc, "recipe-rack");
                openBlock(mc, DELIVERY);
                phase++;
            }
            case 12 -> {
                require(mc, DeliveryPortScreen.class);
                capture(mc, "delivery-port");
                mc.getSingleplayerServer().execute(() -> detailFixture(mc));
                openBlock(mc, CONSOLE);
                phase++;
            }
            case 13 -> {
                require(mc, WorkConsoleScreen.class);
                setField(mc.screen, "tab", 1);
                setField(mc.screen, "detail", 999);
                phase++;
            }
            case 14 -> {
                capture(mc, "console-detail");
                int[] cols = ((WorkConsoleScreen) mc.screen).detailColumns();
                mc.screen.mouseScrolled(cols[0], cols[1], -1);
                mc.screen.mouseScrolled(cols[2], cols[3], -1);
                phase++;
            }
            case 15 -> {
                capture(mc, "console-detail-scrolled");
                if ((Integer) field(mc.screen, "detailScroll") != 1 || (Integer) field(mc.screen, "workerScroll") != 1) {
                    throw new IllegalStateException("Detail columns did not scroll independently");
                }
                openBlock(mc, STATION);
                phase++;
            }
            case 16 -> {
                require(mc, AndroidStationScreen.class);
                mc.getWindow().setWindowed(854, 480);
                phase++;
            }
            case 17 -> {
                capture(mc, "station-ja-854x480");
                openAndroid(mc);
                phase = 19;
            }
            case 19 -> {
                require(mc, AndroidScreen.class);
                ((AndroidMenu) mc.player.containerMenu).setPage(AndroidMenu.PAGE_LOG);
                phase++;
            }
            case 20 -> {
                capture(mc, "android-log-ja-854x480");
                openBlock(mc, STATION);
                phase++;
            }
            case 21 -> {
                require(mc, AndroidStationScreen.class);
                mc.gameMode.handleInventoryButtonClick(mc.player.containerMenu.containerId, AndroidStationBlockEntity.BUTTON_MODE_PATROL);
                phase++;
            }
            case 22 -> {
                if (!((AndroidStationMenu) mc.player.containerMenu).patrolling()) {
                    throw new IllegalStateException("Patrol button did not reach server");
                }
                capture(mc, "station-patrol-ja-854x480");
                // 経路のページは右レールの設定の段で開く
                mc.screen.mouseClicked((mc.getWindow().getGuiScaledWidth() - AndroidStationMenu.WIDTH) / 2
                                + io.github.genichimaruo.singulo.machine.GuiFrame.railX(AndroidStationMenu.WIDTH) + 8,
                        (mc.getWindow().getGuiScaledHeight() - AndroidStationMenu.HEIGHT) / 2
                                + io.github.genichimaruo.singulo.machine.GuiFrame.railY(io.github.genichimaruo.singulo.machine.GuiFrame.RAIL_SETTINGS) + 8, 0);
                phase++;
            }
            case 23 -> {
                if (!((AndroidStationMenu) mc.player.containerMenu).ruleView()) {
                    throw new IllegalStateException("Route page button did not open route slots");
                }
                capture(mc, "station-rules-ja-854x480");
                ((AndroidStationMenu) mc.player.containerMenu).setRuleView(false);
                phase = 99;
                mc.getLanguageManager().setSelected("en_us");
                mc.reloadResourcePacks().thenRun(() -> mc.execute(() -> {
                    ready = 0;
                    phase = 18;
                }));
            }
            case 18 -> {
                require(mc, AndroidStationScreen.class);
                capture(mc, "station-patrol-en-854x480");
                mc.gameMode.handleInventoryButtonClick(mc.player.containerMenu.containerId, AndroidStationBlockEntity.BUTTON_MODE_GUARD);
                phase = 26;
            }
            case 26 -> {
                if (((AndroidStationMenu) mc.player.containerMenu).patrolling()) {
                    throw new IllegalStateException("Return from patrol did not reach server");
                }
                capture(mc, "station-en-854x480");
                openAndroid(mc);
                phase = 24;
            }
            case 24 -> {
                require(mc, AndroidScreen.class);
                ((AndroidMenu) mc.player.containerMenu).setPage(AndroidMenu.PAGE_LOG);
                phase++;
            }
            case 25 -> {
                capture(mc, "android-log-en-854x480");
                setHandbookDiscovery(mc, true);
                ready = 0;
                phase = 31;
            }
            case 31 -> {
                if (!mc.player.getInventory().getItem(30).is(item("android_station").getItem())
                        || !mc.player.getInventory().getItem(31).is(item("android_work_console").getItem())) {
                    if (ready >= 300) throw new IllegalStateException("Handbook discovery equipment did not sync");
                    return;
                }
                verifyHandbookGoals();
                require(mc, AndroidScreen.class);
                var parent = mc.screen;
                var menu = mc.player.containerMenu;
                verifyItemLookup(mc, "thermocouple_module");
                mc.screen.keyPressed(256, 0, 0);
                if (mc.screen != parent || mc.player.containerMenu != menu || menu == mc.player.inventoryMenu) {
                    throw new IllegalStateException("Handbook lookup closed or replaced the underlying container");
                }
                verifyItemLookup(mc, "android_backpack_upgrade");
                phase = 27;
            }
            case 27 -> {
                require(mc, HandbookScreen.class);
                lookupChapter = (Integer) field(mc.screen, "chapter");
                lookupPage = (Integer) field(mc.screen, "page");
                if (lookupChapter == 0 && lookupPage == 0) {
                    throw new IllegalStateException("Item lookup stayed on the default page");
                }
                capture(mc, "handbook-item-lookup-en-854x480");
                mc.getWindow().setWindowed(1280, 800);
                phase = 28;
            }
            case 28 -> {
                require(mc, HandbookScreen.class);
                if ((Integer) field(mc.screen, "chapter") != lookupChapter || (Integer) field(mc.screen, "page") != lookupPage) {
                    throw new IllegalStateException("Handbook item lookup was lost after window resize");
                }
                var box = (net.minecraft.client.gui.components.EditBox) field(mc.screen, "searchBox");
                box.setValue("zzzz_singulo_no_matching_page");
                if (!((List<?>) field(mc.screen, "results")).isEmpty()) {
                    throw new IllegalStateException("Handbook no-results search failed");
                }
                box.setValue(item("android_backpack_upgrade").getHoverName().getString());
                if (((List<?>) field(mc.screen, "results")).isEmpty()) {
                    throw new IllegalStateException("Handbook did not find the backpack page");
                }
                box.setValue("singulo:android_backpack_upgrade");
                if (((List<?>) field(mc.screen, "results")).size() < 2) {
                    throw new IllegalStateException("Handbook did not find both the item sheet and the guide by item ID");
                }
                box.setValue(item("android_backpack_upgrade").getHoverName().getString());
                box.setFocused(true);
                mc.screen.setFocused(box);
                mc.screen.keyPressed(262, 0, 0);
                if ((Integer) field(mc.screen, "page") != lookupPage) {
                    throw new IllegalStateException("Typing in handbook search turned the page");
                }
                capture(mc, "handbook-search-en-1280x800");
                mc.screen.keyPressed(256, 0, 0);
                require(mc, AndroidScreen.class);
                mc.pushGuiLayer(new HandbookScreen());
                phase = 32;
            }
            case 32 -> {
                followHandbookLink(mc, "stage1.flow");
                phase++;
            }
            case 33 -> {
                followHandbookLink(mc, "stage1.supplies");
                phase++;
            }
            case 34 -> {
                verifyHandbookText(mc, "stage1.supplies");
                int x = (int) field(mc.screen, "left") + (int) field(mc.screen, "listWidth") + 18;
                int y = (int) field(mc.screen, "top") + (int) field(mc.screen, "bookHeight") - 12;
                mc.screen.mouseScrolled(x, y - 30, -1);
                mc.screen.mouseClicked(x, y, 0);
                if ((boolean) field(mc.screen, "details") || (int) field(mc.screen, "scroll") != 0) {
                    throw new IllegalStateException("Handbook overview did not reopen at the top");
                }
                phase++;
            }
            case 35 -> {
                followHandbookLink(mc, "stage1.materials");
                verifyHandbookText(mc, "stage1.materials");
                for (String topic : List.of("stage1.parts", "stage1.devices", "stage1.expedition", "stage1.power")) {
                    mc.screen.keyPressed(262, 0, 0);
                    verifyHandbookText(mc, topic);
                }
                mc.screen.keyPressed(256, 0, 0);
                require(mc, AndroidScreen.class);
                mc.pushGuiLayer(new HandbookScreen());
                phase++;
            }
            case 36 -> {
                verifyHandbookText(mc, "stage1.power");
                mc.screen.keyPressed(256, 0, 0);
                require(mc, AndroidScreen.class);
                mc.player.closeContainer();
                Singulo.LOGGER.info("SINGULO_HANDBOOK_TUTORIAL_COMPLETE");
                Singulo.LOGGER.info("SINGULO_HANDBOOK_SEARCH_COMPLETE");
                var savedConfig = new com.electronwill.nightconfig.toml.TomlParser().parse(Files.readString(
                        net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get().resolve("singulo-client.toml")));
                if (!java.util.Objects.equals(savedConfig.get("gui.workOrderSort"),
                        io.github.genichimaruo.singulo.generated.ClientConfig.WORK_ORDER_SORT.get())) {
                    throw new IllegalStateException("Persisted sort mode differs from the reloaded setting");
                }
                // A full sort cycle restores the original bytes. Watch services may coalesce
                // those writes, so require a distinct external edit before testing reload.
                externalSort = "name".equals(savedConfig.get("gui.workOrderSort")) ? "count" : "name";
                savedConfig.set("gui.workOrderSort", externalSort);
                reloadBaseline = ConfigReloadReview.reloads;
                Files.writeString(net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get().resolve("singulo-client.toml"),
                        new com.electronwill.nightconfig.toml.TomlWriter().writeToString(savedConfig));
                setHandbookDiscovery(mc, false);
                ready = 0;
                phase = 30;
            }
            case 30 -> {
                if (!mc.player.getInventory().getItem(30).isEmpty() || !mc.player.getInventory().getItem(31).isEmpty()) {
                    if (ready >= 300) throw new IllegalStateException("Handbook discovery equipment was not cleared");
                    return;
                }
                if (ConfigReloadReview.reloads <= reloadBaseline) {
                    if (++reloadWait > 300) throw new IllegalStateException("Client config watcher did not reload an external edit");
                    return;
                }
                if (!externalSort.equals(io.github.genichimaruo.singulo.generated.ClientConfig.WORK_ORDER_SORT.get())) {
                    throw new IllegalStateException("External sort edit was not applied");
                }
                Singulo.LOGGER.info("SINGULO_CONFIG_FILE_RELOAD_COMPLETE");
                Singulo.LOGGER.info("SINGULO_GUI_COMPLETE 22");
                phase = 29;
                if (Boolean.getBoolean("singulo.machineGuiReview")) MachineGuiReviewHarness.start(mc);
                else mc.stop();
            }
            default -> {}
        }
    }

    private static void setHandbookDiscovery(Minecraft mc, boolean discovered) {
        // Seed ordinary discovery after the Android inventory screenshots, and clear it
        // before the machine inventory screenshots. Neither pixel fixture is changed.
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(id);
            player.getInventory().setItem(30, discovered ? item("android_station") : ItemStack.EMPTY);
            player.getInventory().setItem(31, discovered ? item("android_work_console") : ItemStack.EMPTY);
            player.getInventory().setChanged();
        });
    }

    private static void followHandbookLink(Minecraft mc, String topic) throws Exception {
        require(mc, HandbookScreen.class);
        Object target = ((java.util.Map<?, ?>) field(mc.screen, "targets")).get(topic);
        for (Object area : (List<?>) field(mc.screen, "linkAreas")) {
            if (field(area, "target") == target) {
                mc.screen.mouseClicked((int) field(area, "x") + 4, (int) field(area, "y") + 4, 0);
                return;
            }
        }
        throw new IllegalStateException("Missing visible handbook link: " + topic);
    }

    private static void verifyHandbookText(Minecraft mc, String topic) throws Exception {
        require(mc, HandbookScreen.class);
        Object chapter = ((List<?>) field(mc.screen, "chapters")).get((int) field(mc.screen, "chapter"));
        Object page = ((List<?>) field(chapter, "pages")).get((int) field(mc.screen, "page"));
        if (!Component.translatable("guide.singulo." + topic + ".title").equals(field(page, "title"))
                || !(boolean) field(mc.screen, "details") || (boolean) field(mc.screen, "contents")
                || (int) field(mc.screen, "scroll") != 0 || ((List<?>) field(page, "lines")).isEmpty()) {
            throw new IllegalStateException("Handbook did not open on the first paragraph: " + topic);
        }
    }

    /** Check the item sheet both with and without a matching authored topic. */
    private static void verifyItemLookup(Minecraft mc, String id) throws Exception {
        if (!HandbookScreen.lookup(item(id))) throw new IllegalStateException("Handbook lookup failed: " + id);
        require(mc, HandbookScreen.class);
        var chapter = ((List<?>) field(mc.screen, "chapters")).get((Integer) field(mc.screen, "chapter"));
        var page = ((List<?>) field(chapter, "pages")).get((Integer) field(mc.screen, "page"));
        var lines = (List<?>) field(page, "lines");
        for (String prefix : List.of("desc", "howto", "uses")) {
            String key = prefix + ".singulo." + id;
            String text = Component.translatable(key).getString();
            boolean found = false;
            for (Object line : lines) {
                if (((Component) field(line, "text")).getString().contains(text)) found = true;
            }
            if (key.equals(text) || !found) throw new IllegalStateException("Missing lookup text: " + key);
        }
    }

    private static void verifyHandbookGoals() {
        if (!"steel".equals(HandbookScreen.nextGoal(1, Set.of()))
                || !"ruin_observation".equals(HandbookScreen.nextGoal(1, Set.of(
                        "steel", "ceramic", "circuit", "thermo", "compressor", "projector", "archive", "compass")))
                || !"ruin_research".equals(HandbookScreen.nextGoal(2, Set.of(
                        "ruin_observation", "coil", "assembler", "accelerator", "muon")))
                || !"bose".equals(HandbookScreen.nextGoal(3, Set.of("ruin_research", "entangled")))
                || !"ruin_final".equals(HandbookScreen.nextGoal(4, Set.of(
                        "ruin_culture", "compactor", "crystal", "cavity", "exotic")))
                || !"ruin_sunken".equals(HandbookScreen.nextGoal(5, Set.of("core", "star_core")))
                || !"genesis_formed".equals(HandbookScreen.nextGoal(5, Set.of("core", "star_core", "ruin_sunken")))
                || !"genesis_birth".equals(HandbookScreen.nextGoal(5, Set.of("genesis_formed")))
                || !"synth_legendary".equals(HandbookScreen.nextGoal(5, Set.of("genesis_birth")))) {
            throw new IllegalStateException("Handbook next objective is out of order");
        }
    }

    private static Object field(Object target, String name) throws Exception {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    /** Exercise the real search widget, inventory hotkey guard and sort buttons on both loaders. */
    private static void verifySearch(Minecraft mc) throws Exception {
        WorkConsoleScreen screen = (WorkConsoleScreen) mc.screen;
        var box = (net.minecraft.client.gui.components.EditBox) field(screen, "searchBox");
        var entries = WorkConsoleScreen.class.getDeclaredMethod("visibleEntries");
        entries.setAccessible(true);
        box.setValue("");
        int initial = ((List<?>) entries.invoke(screen)).size();
        if (initial == 0) throw new IllegalStateException("Search fixture has no entries");
        box.setValue("singulo_review_no_matching_item_9823");
        if (!((List<?>) entries.invoke(screen)).isEmpty()) throw new IllegalStateException("Search did not filter entries");
        box.setValue("@minecraft");
        if (((List<?>) entries.invoke(screen)).isEmpty()) throw new IllegalStateException("Mod search removed vanilla stock");
        box.setFocused(true);
        screen.keyPressed(69, 0, 0);
        if (mc.screen != screen) throw new IllegalStateException("Inventory hotkey closed a focused search");
        box.setFocused(false);
        box.setValue("");
        int[] sort = screen.sortButton();
        for (int i = 0; i < 5; i++) {
            screen.mouseClicked(sort[0] + sort[2] / 2, sort[1] + sort[3] / 2, 0);
            if (((List<?>) entries.invoke(screen)).size() != initial) throw new IllegalStateException("Sort lost entries");
        }
        if (net.minecraftforge.fml.ModList.get().isLoaded("jei")) {
            String previous = io.github.genichimaruo.singulo.compat.jei.JeiSearch.get();
            if (previous == null) throw new IllegalStateException("JEI runtime unavailable in search review");
            boolean sync = io.github.genichimaruo.singulo.generated.ClientConfig.WORK_ORDER_JEI_SYNC.get();
            try {
                io.github.genichimaruo.singulo.generated.ClientConfig.WORK_ORDER_JEI_SYNC.set(true);
                box.setValue("@minecraft oak");
                if (!box.getValue().equals(io.github.genichimaruo.singulo.compat.jei.JeiSearch.get())) {
                    throw new IllegalStateException("Console search did not update JEI");
                }
                io.github.genichimaruo.singulo.compat.jei.JeiSearch.set("minecraft:oak_log");
                screen.containerTick();
                if (!"minecraft:oak_log".equals(box.getValue())) throw new IllegalStateException("JEI search did not update console");
            } finally {
                io.github.genichimaruo.singulo.generated.ClientConfig.WORK_ORDER_JEI_SYNC.set(sync);
                io.github.genichimaruo.singulo.compat.jei.JeiSearch.set(previous);
                box.setValue("");
            }
            Singulo.LOGGER.info("SINGULO_JEI_SYNC_COMPLETE");
        }
        // Forge 47 reloads config caches on a file-watcher thread after saving.
        // Read the real UI concurrently with cache invalidation to cover that race.
        var reloading = new java.util.concurrent.atomic.AtomicBoolean(true);
        Thread watcher = new Thread(() -> {
            while (reloading.get()) {
                io.github.genichimaruo.singulo.generated.ClientConfig.WORK_ORDER_SORT.clearCache();
                io.github.genichimaruo.singulo.generated.ClientConfig.WORK_ORDER_SORT_REVERSED.clearCache();
                Thread.yield();
            }
        }, "singulo-review-config-reload");
        watcher.setDaemon(true);
        watcher.start();
        try {
            for (int i = 0; i < 10000; i++) {
                if (((List<?>) entries.invoke(screen)).size() != initial) {
                    throw new IllegalStateException("Config reload changed the unfiltered stock list");
                }
            }
        } finally {
            reloading.set(false);
            watcher.join();
        }
        Singulo.LOGGER.info("SINGULO_CONFIG_RELOAD_COMPLETE");
        Singulo.LOGGER.info("SINGULO_SEARCH_COMPLETE");
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    /** Feed preview snapshots to the open confirmation screen, then select workers through their real rows. */
    private static void verifyCrewSelection(WorkConsoleScreen screen) throws Exception {
        var mining = new CompoundTag();
        mining.putInt("skills", 1);
        var felling = new CompoundTag();
        felling.putInt("skills", 2);
        var requirements = new ListTag();
        requirements.add(mining);
        requirements.add(felling);
        var workers = new ListTag();
        for (var skill : List.of(mining, felling)) {
            var worker = skill.copy();
            worker.putUUID("id", new UUID(0, workers.size() + 1));
            workers.add(worker);
        }
        var plan = new CompoundTag();
        plan.putBoolean("ok", true);
        plan.put("target", new ItemStack(Items.OAK_PLANKS).save(new CompoundTag()));
        plan.putLong("count", 1);
        plan.put("requirements", requirements);
        var view = new CompoundTag();
        view.put("plan", plan);
        view.put("androids", workers);
        var receive = WorkConsoleMenu.class.getDeclaredMethod("receive", CompoundTag.class);
        receive.setAccessible(true);
        receive.invoke(screen.getMenu(), view);
        screen.containerTick();

        var canStart = WorkConsoleScreen.class.getDeclaredMethod("canStart");
        canStart.setAccessible(true);
        if (!(boolean) canStart.invoke(screen)) throw new IllegalStateException("Automatic crew could not split two steps");
        var popup = (Popup) field(screen, "orderPop");
        int rowX = popup.x + 140, firstY = popup.bodyY() + 44, secondY = firstY + 16;
        screen.mouseClicked(rowX, firstY, 0);
        if ((boolean) canStart.invoke(screen)) throw new IllegalStateException("Selecting only the miner covered felling");
        screen.mouseClicked(rowX, secondY, 0);
        if (!(boolean) canStart.invoke(screen)) throw new IllegalStateException("Selecting both specialists did not cover both steps");
        screen.mouseClicked(rowX, firstY, 0);
        if ((boolean) canStart.invoke(screen)) throw new IllegalStateException("Selecting only the feller covered mining");
        screen.mouseClicked(rowX, secondY, 0);

        var combined = new CompoundTag();
        combined.putInt("skills", mining.getInt("skills") | felling.getInt("skills"));
        requirements.clear();
        requirements.add(combined);
        receive.invoke(screen.getMenu(), view);
        screen.containerTick();
        if ((boolean) canStart.invoke(screen)) throw new IllegalStateException("Two specialists could split a single step");
        Singulo.LOGGER.info("SINGULO_CREW_SELECTION_COMPLETE");
    }

    /** Controlled UI fixture: six steps and six worker rows, including unloaded workers. */
    private static void detailFixture(Minecraft mc) {
        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        var level = player.serverLevel();
        var t = new net.minecraft.nbt.CompoundTag();
        t.putInt("id", 999);
        t.put("target", new ItemStack(Items.OAK_PLANKS).save(new net.minecraft.nbt.CompoundTag()));
        t.putLong("count", 24);
        var steps = new net.minecraft.nbt.ListTag();
        var grid = new java.util.ArrayList<ItemStack>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        grid.set(0, new ItemStack(Items.OAK_LOG));
        var recipe = new RecipeData(grid, new ItemStack(Items.OAK_PLANKS, 4));
        for (int i = 0; i < 6; i++) {
            var step = new net.minecraft.nbt.CompoundTag();
            step.put("recipe", recipe.save(level.registryAccess()));
            step.put("location", net.minecraft.nbt.NbtUtils.writeBlockPos(CONSOLE));
            step.putString("block", "minecraft:crafting_table");
            step.putLong("total", i + 1);
            step.putLong("done", i);
            steps.add(step);
        }
        t.put("steps", steps);
        var order = WorkOrder.load(t, level.registryAccess());
        order.workers.add(androidId);
        for (int i = 0; i < 5; i++) {
            order.workers.add(new UUID(0, i + 1));
        }
        ((WorkConsoleBlockEntity) level.getBlockEntity(CONSOLE)).orders().add(order);
    }

    private static void require(Minecraft mc, Class<?> type) {
        if (!type.isInstance(mc.screen)) {
            throw new IllegalStateException("Expected " + type.getSimpleName() + ", got " + mc.screen);
        }
    }

    private static void capture(Minecraft mc, String name) throws Exception {
        if (mc.getOverlay() != null) {
            throw new IllegalStateException("Capture obscured by loading overlay: " + name);
        }
        if (mc.screen instanceof AndroidStationScreen
                && (AndroidStationMenu.WIDTH > mc.getWindow().getGuiScaledWidth()
                || AndroidStationMenu.HEIGHT > mc.getWindow().getGuiScaledHeight())) {
            throw new IllegalStateException("Station exceeds GUI viewport: " + name);
        }
        Path dir = Path.of(System.getProperty("singulo.guiReviewOutput"));
        Files.createDirectories(dir);
        org.lwjgl.opengl.GL11.glFinish();
        try (var screenshot = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            screenshot.writeToFile(dir.resolve(name + ".png"));
            if (name.startsWith("android-")) {
                var slot = mc.player.containerMenu.getSlot(RuinAndroid.INVENTORY_SIZE);
                double scale = mc.getWindow().getGuiScale();
                int left = (mc.getWindow().getGuiScaledWidth() - AndroidMenu.WIDTH) / 2;
                int top = (mc.getWindow().getGuiScaledHeight() - AndroidMenu.HEIGHT) / 2;
                if (slot.x != AndroidMenu.INV_X || slot.y != AndroidMenu.INV_Y) {
                    throw new IllegalStateException("Unexpected first inventory slot: " + slot.x + "," + slot.y);
                }
                int pixel = screenshot.getPixelRGBA((int) ((left + AndroidMenu.INV_X + 8) * scale),
                        (int) ((top + AndroidMenu.INV_Y + 8) * scale));
                for (int i = RuinAndroid.INVENTORY_SIZE; i < mc.player.containerMenu.slots.size(); i++) {
                    if (!mc.player.containerMenu.getSlot(i).isActive()) {
                        throw new IllegalStateException("Inactive player inventory slot in " + name);
                    }
                }
                long active = mc.player.containerMenu.slots.stream().filter(net.minecraft.world.inventory.Slot::isActive).count();
                Singulo.LOGGER.info("SINGULO_GUI_INVENTORY {} active={} pixel={}", name, active, Integer.toHexString(pixel));
                // スロットの中はアンドロイドのスキンの色（その子のアクセントで少し染まる）。NativeImage は ABGR
                var android = ((AndroidMenu) mc.player.containerMenu).android();
                int fill = GuiSkin.android(android == null ? 0x78E1FF : android.accent()).fill();
                int expected = 0xFF000000 | (fill & 0xFF) << 16 | (fill & 0xFF00) | (fill >> 16 & 0xFF);
                if (pixel != expected) {
                    throw new IllegalStateException("Player inventory background missing in " + name);
                }
            }
        }
        Singulo.LOGGER.info("SINGULO_GUI_CAPTURE {}", name);
    }

    private static int[] recordCorner;
    private static boolean assemblyShown;

    /** レシピ登録の窓は、モードで大きさが変わっても右上（切り替えボタンの場所）が動かない。 */
    private static void recordCorner(Minecraft mc) throws Exception {
        var pop = (Popup) field(mc.screen, "recordPop");
        int[] corner = {pop.x + pop.w, pop.y};
        if (recordCorner != null && !java.util.Arrays.equals(corner, recordCorner)) {
            throw new IllegalStateException("Record window moved from " + java.util.Arrays.toString(recordCorner) + " to " + java.util.Arrays.toString(corner));
        }
        recordCorner = corner;
        Singulo.LOGGER.info("SINGULO_GUI_RECORD_WINDOW {}x{}", pop.w, pop.h);
    }

    private static void openAndroid(Minecraft mc) {
        UUID playerId = mc.player.getUUID();
        mc.getSingleplayerServer().execute(() -> {
            ServerPlayer player = mc.getSingleplayerServer().getPlayerList().getPlayer(playerId);
            RuinAndroid android = (RuinAndroid) player.serverLevel().getEntity(androidId);
            net.minecraftforge.network.NetworkHooks.openScreen(player, new SimpleMenuProvider((id, inv, p) -> new AndroidMenu(id, inv, android),
                    android.nickname()), buf -> buf.writeVarInt(android.getId()));
        });
    }

    private static void openBlock(Minecraft mc, BlockPos pos) {
        UUID id = mc.player.getUUID();
        mc.getSingleplayerServer().execute(() -> {
            ServerPlayer player = mc.getSingleplayerServer().getPlayerList().getPlayer(id);
            var be = player.serverLevel().getBlockEntity(pos);
            ((io.github.genichimaruo.singulo.machine.AbstractMachineBlock.MenuOpener) be).openMenu(player);
        });
    }

    private static void prepare(Minecraft mc) {
        ServerPlayer player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        var level = player.serverLevel();
        player.setGameMode(GameType.CREATIVE);
        player.teleportTo(2.5, 80, 2.5);
        // The copied GameTest world has an arbitrary seed and terrain height.
        // Build a closed, empty review room before placing the preview entities.
        for (BlockPos p : BlockPos.betweenClosed(-3, 80, -3, 9, 85, 6)) {
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
        }
        for (BlockPos p : BlockPos.betweenClosed(-3, 86, -3, 9, 86, 6)) {
            level.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
        }
        for (BlockPos p : BlockPos.betweenClosed(-2, 79, -2, 8, 79, 5)) {
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        }
        level.setBlockAndUpdate(STATION, SinguloBlocks.ANDROID_STATION.get().defaultBlockState());
        level.setBlockAndUpdate(CONSOLE, SinguloBlocks.ANDROID_WORK_CONSOLE.get().defaultBlockState());
        level.setBlockAndUpdate(RACK, SinguloBlocks.ANDROID_RECIPE_RACK.get().defaultBlockState());
        level.setBlockAndUpdate(DELIVERY, SinguloBlocks.ANDROID_DELIVERY_PORT.get().defaultBlockState());
        level.setBlockAndUpdate(CHEST, Blocks.CHEST.defaultBlockState());
        AndroidStationBlockEntity station = (AndroidStationBlockEntity) level.getBlockEntity(STATION);
        station.setOwner(player.getUUID());
        station.energy().setEnergy(AndroidStationBlockEntity.CAPACITY);
        station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_MEMORY, item(AndroidKind.BLADE.memoryId()));
        station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_PRODUCTION, item("android_production_upgrade"));
        BladeAndroid android = SinguloEntities.BLADE_ANDROID.get().create(level);
        android.makeGuard(player.getUUID(), STATION, RuinAndroid.MODE_GUARD, 30);
        android.setNoAi(true);
        android.setInvulnerable(true); // GUI preview must survive unrelated world hazards.
        android.moveTo(1.5, 80, 1.5);
        android.inventory().setItem(RuinAndroid.SLOT_BATTERY, item("android_battery_upgrade").copyWithCount(2));
        android.inventory().setItem(RuinAndroid.SLOT_BACKPACK, item("android_backpack_upgrade"));
        android.inventory().setItem(RuinAndroid.SLOT_MINING, item("android_mining_upgrade"));
        android.inventory().setItem(RuinAndroid.SLOT_FELLING, item("android_felling_upgrade"));
        android.inventory().setItem(RuinAndroid.SLOT_TANK, item("android_tank_upgrade"));
        android.inventory().setItem(RuinAndroid.SLOT_DECOR, item("android_ribbon"));
        android.inventory().setItem(RuinAndroid.SLOT_DECOR + 1, item("android_cape"));
        android.inventory().setItem(RuinAndroid.SLOT_DECOR + 2, item("android_book"));
        android.fillTanks(new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 24000), false);
        android.fillTanks(new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.LAVA, 16000), false);
        level.addFreshEntity(android);
        androidId = android.getUUID();
        try {
            var patrolField = RuinAndroid.class.getDeclaredField("patrol");
            patrolField.setAccessible(true);
            Object patrol = patrolField.get(android);
            var onKill = patrol.getClass().getDeclaredMethod("onKill", net.minecraft.server.level.ServerLevel.class,
                    net.minecraft.world.entity.LivingEntity.class);
            onKill.setAccessible(true);
            var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
            zombie.setPos(android.position());
            onKill.invoke(patrol, level, zombie);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not populate review patrol log", e);
        }
        var console = (WorkConsoleBlockEntity) level.getBlockEntity(CONSOLE);
        console.setOwner(player.getUUID());
        ItemStack link = item("work_location_card");
        WorkLocationCardItem.record(link, level, CONSOLE, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        ((WorkLinkedBlockEntity) level.getBlockEntity(RACK)).useItem(player, link, net.minecraft.world.InteractionHand.MAIN_HAND);
        ((WorkLinkedBlockEntity) level.getBlockEntity(DELIVERY)).useItem(player, link, net.minecraft.world.InteractionHand.MAIN_HAND);
        ((net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(CHEST)).setItem(0, new ItemStack(Items.OAK_LOG, 32));
        var grid = new java.util.ArrayList<ItemStack>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        grid.set(0, new ItemStack(Items.OAK_LOG));
        ItemStack card = item("recipe_card");
        new RecipeData(grid, new ItemStack(Items.OAK_PLANKS, 4)).write(card, level.registryAccess());
        ItemStack table = item("work_location_card");
        WorkLocationCardItem.record(table, level, new BlockPos(6, 80, 0), Blocks.CRAFTING_TABLE);
        level.setBlockAndUpdate(new BlockPos(6, 80, 0), Blocks.CRAFTING_TABLE.defaultBlockState());
        var rack = (RecipeRackBlockEntity) level.getBlockEntity(RACK);
        rack.items().setStackInSlot(0, table);
        rack.items().setStackInSlot(1, card);
        var module = io.github.genichimaruo.singulo.machine.MachineBlockEntity.stationRecipes(level,
                io.github.genichimaruo.singulo.machine.MachineType.PRECISION_ASSEMBLER).stream().map(r -> r.value())
                .filter(r -> r.hasAssemblyShape() && r.ingredients().stream().anyMatch(r::assemblyCatalyst)).findFirst().orElseThrow();
        console.setMachineProcess(module, java.util.List.of());
        console.setGrid(grid);
        console.encoder().setItem(WorkConsoleBlockEntity.STOCK, item("recipe_card").copyWithCount(4));
        prepared = true;
    }
}
