package io.github.genichimaruo.singulo.compat.jei;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.recipe.MachineRecipe;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloRecipes;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Block;

/**
 * JEI との連携。装置ごとのレシピの分類（入力・液体・質量・触媒の使用回数・時間・電力）と、
 * レシピのないアイテム（遺構の回収物など）の説明ページを出す。
 */
@JeiPlugin
public class SinguloJeiPlugin implements IModPlugin {
    static final Map<MachineType, RecipeType<MachineRecipe>> TYPES = new EnumMap<>(MachineType.class);
    static final Map<MachineRecipe, Identifier> RECIPE_IDS = new java.util.IdentityHashMap<>();
    /** 降着ジェット鍛造炉のレシピ（同じ singulo:machine のレシピで、station が accretion_jet_forge のもの）。 */
    static final RecipeType<MachineRecipe> JET_FORGE = RecipeType.create(Singulo.MODID, "accretion_jet_forge", MachineRecipe.class);
    static final RecipeType<MachineRecipe> TIDAL_SPINDLE = RecipeType.create(Singulo.MODID, "tidal_spindle", MachineRecipe.class);

    static {
        for (MachineType t : MachineType.values()) {
            TYPES.put(t, RecipeType.create(Singulo.MODID, t.id(), MachineRecipe.class));
        }
    }

    @Override
    public Identifier getPluginUid() {
        return Singulo.id("jei");
    }

    /** 装置のブロック（1マスの装置かマルチブロックのコントローラ）。 */
    static Block machineBlock(MachineType t) {
        return t.isMultiblock() ? SinguloBlocks.CONTROLLERS.get(t).get() : SinguloBlocks.MACHINES.get(t).get();
    }

    /** 枠の外の右レールに JEI の一覧が重ならないようにする。 */
    @Override
    public void registerGuiHandlers(mezz.jei.api.registration.IGuiHandlerRegistration registration) {
        registration.addGenericGuiContainerHandler(io.github.genichimaruo.singulo.client.FramedScreen.class,
                new mezz.jei.api.gui.handlers.IGuiContainerHandler<io.github.genichimaruo.singulo.client.FramedScreen<?>>() {
                    @Override
                    public java.util.List<net.minecraft.client.renderer.Rect2i> getGuiExtraAreas(
                            io.github.genichimaruo.singulo.client.FramedScreen<?> screen) {
                        return screen.extraAreas();
                    }
                });
        // 廃棄フィルターの一覧へ、JEI からアイテムをドラッグして足す
        registration.addGhostIngredientHandler(io.github.genichimaruo.singulo.client.DiscardFilterScreen.class,
                new mezz.jei.api.gui.handlers.IGhostIngredientHandler<io.github.genichimaruo.singulo.client.DiscardFilterScreen>() {
                    @Override
                    public <I> List<Target<I>> getTargetsTyped(io.github.genichimaruo.singulo.client.DiscardFilterScreen screen,
                                                               mezz.jei.api.ingredients.ITypedIngredient<I> ingredient, boolean doStart) {
                        if (ingredient.getItemStack().isEmpty()) {
                            return List.of();
                        }
                        ItemStack stack = ingredient.getItemStack().get();
                        return List.of(new Target<>() {
                            @Override
                            public net.minecraft.client.renderer.Rect2i getArea() {
                                return screen.listArea();
                            }

                            @Override
                            public void accept(I dropped) {
                                screen.add(stack);
                            }
                        });
                    }

                    @Override
                    public void onComplete() {}
                });
        // 装置の画面の進捗の矢印をクリックすると、その装置で作れるものを JEI で出す
        registration.addGuiContainerHandler(io.github.genichimaruo.singulo.client.MachineScreen.class,
                new mezz.jei.api.gui.handlers.IGuiContainerHandler<io.github.genichimaruo.singulo.client.MachineScreen>() {
                    @Override
                    public java.util.Collection<mezz.jei.api.gui.handlers.IGuiClickableArea> getGuiClickableAreas(
                            io.github.genichimaruo.singulo.client.MachineScreen screen, double mouseX, double mouseY) {
                        if (screen.popupBlocksGuiInput(mouseX, mouseY)) {
                            return List.of();
                        }
                        net.minecraft.client.renderer.Rect2i a = screen.arrowArea();
                        return List.of(mezz.jei.api.gui.handlers.IGuiClickableArea.createBasic(a.getX(), a.getY(),
                                a.getWidth(), a.getHeight(), TYPES.get(screen.machineType())));
                    }
                });
    }

    /** 機械には実物の素材を転送し、作業指令台にはレシピの見本を記録する。 */
    @Override
    public void registerRecipeTransferHandlers(mezz.jei.api.registration.IRecipeTransferRegistration registration) {
        registration.addUniversalRecipeTransferHandler(new WorkConsoleTransferHandler(registration.getTransferHelper()));
        registration.addRecipeTransferHandler(new AttireTransferHandler(registration.getTransferHelper()), AttireRecipeCategory.TYPE);
        for (MachineType type : MachineType.values()) {
            registration.addRecipeTransferHandler(new MachineTransferHandler(type, registration.getTransferHelper()), TYPES.get(type));
        }
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        for (MachineType t : MachineType.values()) {
            registration.addRecipeCategories(new MachineRecipeCategory(registration.getJeiHelpers().getGuiHelper(), t, TYPES.get(t)));
        }
        registration.addRecipeCategories(new AttireRecipeCategory(registration.getJeiHelpers().getGuiHelper()));
        registration.addRecipeCategories(new MultiblockInfoCategory(registration.getJeiHelpers().getGuiHelper()));
        // 鍛造炉: 材料3枠と冷媒1つ、完成品1つ。電力は鍛造炉そのものが大きく受け取るので、容量アップグレードの案内は出さない
        registration.addRecipeCategories(new MachineRecipeCategory(registration.getJeiHelpers().getGuiHelper(),
                new MachineRecipeCategory.Station(io.github.genichimaruo.singulo.forge.JetForgeBlockEntity.INPUTS, 1, 1, 0, false, Long.MAX_VALUE,
                        SinguloBlocks.JET_FORGE_CORE.get()), JET_FORGE));
        registration.addRecipeCategories(new MachineRecipeCategory(registration.getJeiHelpers().getGuiHelper(),
                new MachineRecipeCategory.Station(2,1,1,0,false,
                        io.github.genichimaruo.singulo.cosmic.CosmicChamberBlockEntity.SPINDLE_CAPACITY,
                        SinguloBlocks.TIDAL_SPINDLE.get()),TIDAL_SPINDLE));
    }

    /**
     * レシピの材料ではなく、装置の枠に入れたり装置に使ったりする物。作り方のレシピがあっても、説明のページを出す
     * （JEI の「使い道」がレシピしか出さないので、説明がないと使い方が分からない）。
     */
    static final java.util.Set<String> MACHINE_USES = java.util.Set.of(
            "singularity_seed", "mass_pellet", "jet_collector", "hawking_collector", "ergosphere_ring",
            "helium_cartridge", "coolant_cartridge", "empty_coolant_cartridge", "collapsar_parallel_cassette",
            "wormhole_seam_upgrade", "shield_permit", "monopole_upgrade", "overclock_chip",
            "capacity_upgrade_1", "capacity_upgrade_2", "capacity_upgrade_3");

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        RECIPE_IDS.clear();
        SECRET.clear();
        // マルチブロック装置の組み立てと動かし方
        List<MultiblockInfoCategory.Info> infos = new ArrayList<>();
        for (io.github.genichimaruo.singulo.multiblock.Blueprints.Kind k : io.github.genichimaruo.singulo.multiblock.Blueprints.Kind.values()) {
            infos.add(MultiblockInfoCategory.Info.of(k));
        }
        registration.addRecipes(MultiblockInfoCategory.TYPE, infos);
        if (Minecraft.getInstance().level == null) {
            return;
        }
        Map<MachineType, List<MachineRecipe>> byType = new EnumMap<>(MachineType.class);
        List<MachineRecipe> forge = new ArrayList<>();
        List<MachineRecipe> spindle = new ArrayList<>();
        // 装置と同じく、サーバー設定（プリセット・殻の材料・育成時間など）を当てはめたレシピを見せる
        for (RecipeHolder<MachineRecipe> h : io.github.genichimaruo.singulo.recipe.RecipeTweaks.adjustAll(
                io.github.genichimaruo.singulo.client.ClientRecipes.recipes().byType(SinguloRecipes.MACHINE.get()))) {
            RECIPE_IDS.put(h.value(), h.id().identifier());
            for (MachineType t : MachineType.values()) {
                if (t.id().equals(h.value().station())) {
                    byType.computeIfAbsent(t, k -> new ArrayList<>()).add(h.value());
                    Identifier result = BuiltInRegistries.ITEM.getKey(h.value().result().getItem());
                    if (Singulo.MODID.equals(result.getNamespace())
                            && io.github.genichimaruo.singulo.recipe.SecretRecipes.RESULTS.contains(result.getPath())) {
                        SECRET.add(new Secret(TYPES.get(t), h.value(), result.getPath()));
                    }
                }
            }
            if (io.github.genichimaruo.singulo.forge.JetForgeBlockEntity.STATION.equals(h.value().station())) {
                forge.add(h.value());
            }
            if("tidal_spindle".equals(h.value().station()))spindle.add(h.value());
        }
        byType.forEach((t, list) -> registration.addRecipes(TYPES.get(t), list));
        registration.addRecipes(JET_FORGE, forge);
        registration.addRecipes(TIDAL_SPINDLE, spindle);
        registration.addRecipes(AttireRecipeCategory.TYPE,
                io.github.genichimaruo.singulo.recipe.AttireRecipe.all(Minecraft.getInstance().level));
        // JEI のレシピで作れないアイテムには説明と入手方法（遺構の回収物・粒子加速器の副産物・Pリアクターの運転で生まれる物・
        // 専用の処理で作る物・クリエイティブ専用など）
        var registries = Minecraft.getInstance().level.registryAccess();
        java.util.Set<Item> made = new java.util.HashSet<>();
        for (RecipeHolder<?> h : io.github.genichimaruo.singulo.client.ClientRecipes.recipes().values()) {
            for (var display : h.value().display()) {
                for (ItemStack result : display.result().resolveForStacks(registration.getContextMap())) {
                    if (!result.isEmpty()) made.add(result.getItem());
                }
            }
        }
        for (Item item : BuiltInRegistries.ITEM) {
            Identifier id = BuiltInRegistries.ITEM.getKey(item);
            if (!Singulo.MODID.equals(id.getNamespace())) {
                continue;
            }
            String howto = "howto.singulo." + id.getPath();
            String desc = "desc.singulo." + id.getPath();
            if (I18n.exists(desc) && (!I18n.exists(howto) || !made.contains(item) || MACHINE_USES.contains(id.getPath())
                    || I18n.get(howto).startsWith(I18n.get("jei.singulo.found_prefix")))) {
                List<Component> lines = new ArrayList<>();
                lines.add(io.github.genichimaruo.singulo.client.SinguloClient.itemDescription(item, desc));
                if (I18n.exists(howto)) {
                    lines.add(Component.translatable(howto));
                }
                registration.addItemStackInfo(new ItemStack(item), lines.toArray(new Component[0]));
            }
        }
    }

    /** 隠しボスの報酬（残光の翼）と、作業の内部の目印（流体・化学物質の見本）、まだ表に出さないアイテムは、JEI の一覧に出さない。 */
    @Override
    public void onRuntimeAvailable(mezz.jei.api.runtime.IJeiRuntime runtime) {
        JeiSearch.runtime = runtime;
        List<ItemStack> hidden = new ArrayList<>(List.of(new ItemStack(io.github.genichimaruo.singulo.registry.SinguloItems.AFTERGLOW_WINGS.get()),
                new ItemStack(io.github.genichimaruo.singulo.registry.SinguloItems.FLUID_SAMPLE.get()),
                new ItemStack(io.github.genichimaruo.singulo.registry.SinguloItems.CHEMICAL_SAMPLE.get())));
        for (String id : io.github.genichimaruo.singulo.registry.SinguloItems.HIDDEN) {
            hidden.add(new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(Singulo.id(id))));
        }
        runtime.getIngredientManager().removeIngredientsAtRuntime(mezz.jei.api.constants.VanillaTypes.ITEM_STACK, hidden);
        io.github.genichimaruo.singulo.client.ClientSecretRecipes.onChange = SinguloJeiPlugin::refreshSecrets;
        refreshSecrets();
    }

    /** 鍵の素材を手に入れるまで出さないレシピ。 */
    record Secret(RecipeType<MachineRecipe> type, MachineRecipe recipe, String result) {}

    static final List<Secret> SECRET = new ArrayList<>();

    /** 鍵の素材を手に入れたものは見せ、まだのものは隠す（どちらも繰り返してよい）。 */
    private static void refreshSecrets() {
        if (JeiSearch.runtime == null) {
            return;
        }
        var recipes = JeiSearch.runtime.getRecipeManager();
        for (Secret s : SECRET) {
            if (io.github.genichimaruo.singulo.client.ClientSecretRecipes.revealed(s.result())) {
                recipes.unhideRecipes(s.type(), List.of(s.recipe()));
            } else {
                recipes.hideRecipes(s.type(), List.of(s.recipe()));
            }
        }
    }

    @Override
    public void onRuntimeUnavailable() {
        JeiSearch.runtime = null;
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        for (MachineType t : MachineType.values()) {
            registration.addRecipeCatalyst(new ItemStack(machineBlock(t)), TYPES.get(t));
        }
        registration.addRecipeCatalyst(new ItemStack(io.github.genichimaruo.singulo.registry.SinguloItems.HOLO_PROJECTOR.get()), MultiblockInfoCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(SinguloBlocks.JET_FORGE_CORE.get()), JET_FORGE);
        registration.addRecipeCatalyst(new ItemStack(SinguloBlocks.TIDAL_SPINDLE.get()), TIDAL_SPINDLE);
        registration.addRecipeCatalyst(new ItemStack(SinguloBlocks.ANDROID_TAILORING_TABLE.get()), AttireRecipeCategory.TYPE);
    }
}
