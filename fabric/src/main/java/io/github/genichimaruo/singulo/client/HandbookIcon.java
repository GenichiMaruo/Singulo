package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.platform.Lighting;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.client.model.loading.v1.FabricBakedModelManager;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.item.CompassItemPropertyFunction;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** Missing equipment may illustrate a guide heading, never a recipe, discovery or inventory slot. */
public record HandbookIcon(ItemStack stack, @Nullable ResourceLocation art) {
    private static final ResourceLocation PROJECTOR = SinguloFabric.id("item/holo_projector");
    private static final ResourceLocation PORT = SinguloFabric.id("item/multiblock_port");
    private static final List<ResourceLocation> COMPASS = IntStream.range(0, 16)
            .mapToObj(i -> SinguloFabric.id(String.format(Locale.ROOT, "item/explorer_compass_%02d", i))).toList();
    // The original default explorer compass has no lodestone tracker or destination.
    private static final CompassItemPropertyFunction ANGLE = new CompassItemPropertyFunction((level, stack, entity) -> null);

    public static void registerModels() {
        ModelLoadingPlugin.register(context -> {
            context.addModels(PROJECTOR, PORT);
            context.addModels(COMPASS);
        });
    }

    static HandbookIcon of(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        if (key != null) {
            var item = BuiltInRegistries.ITEM.getOptional(key);
            if (item.isPresent()) return new HandbookIcon(item.get().getDefaultInstance(), null);
        }
        ResourceLocation art = switch (id) {
            case "singulo:holo_projector" -> PROJECTOR;
            case "singulo:multiblock_port" -> PORT;
            case "singulo:explorer_compass" -> COMPASS.getFirst();
            default -> null;
        };
        return new HandbookIcon(new ItemStack(Items.BOOK), art);
    }

    // Keep the existing lookup score. The artwork has no item or searchable alias.
    Component getHoverName() {
        return stack.getHoverName();
    }

    void draw(GuiGraphics g, int x, int y) {
        if (art == null) {
            g.renderItem(stack, x, y);
            return;
        }
        var mc = Minecraft.getInstance();
        var key = art;
        if (key.equals(COMPASS.getFirst())) {
            // v0.30.1's 16 angle overrides, including the final wrap at 31/32.
            float angle = ANGLE.call(stack, mc.level, mc.player, 0);
            key = COMPASS.get((int) (angle * 16 + 0.5D) % 16);
        }
        var models = mc.getModelManager();
        var model = ((FabricBakedModelManager) models).getModel(key);
        if (model == null || model == models.getMissingModel() || model.isCustomRenderer()) {
            g.renderItem(stack, x, y);
            return;
        }
        // GuiGraphics.renderItem transform and lighting, with an explicit model.
        // The plain book supplies an untinted, non-foil context only.
        boolean flat = !model.usesBlockLight();
        g.pose().pushPose();
        try {
            g.pose().translate(x + 8, y + 8, 150);
            g.pose().scale(16, -16, 16);
            if (flat) Lighting.setupForFlatItems();
            mc.getItemRenderer().render(stack, ItemDisplayContext.GUI, false, g.pose(), g.bufferSource(),
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, model);
            g.flush();
        } finally {
            g.pose().popPose();
            if (flat) Lighting.setupFor3DItems();
        }
    }
}
