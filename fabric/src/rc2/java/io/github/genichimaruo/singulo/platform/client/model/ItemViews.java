package io.github.genichimaruo.singulo.platform.client.model;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.work.SurveyGlassesItem;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** RC2's umbrella opens only in third person. The equipped glasses have nine height variants. */
public final class ItemViews {
    private static final ResourceLocation FLAT_UMBRELLA = Singulo.id("item/android_umbrella_flat");

    private ItemViews() {}

    private static ResourceLocation glasses(int height) {
        String offset = height == 0 ? "" : (height > 0 ? "_up" : "_down") + Math.abs(height);
        return Singulo.id("item/survey_glasses_worn" + offset);
    }

    public static void register(ModelLoadingPlugin.Context context) {
        context.addModels(FLAT_UMBRELLA);
        for (int h = SurveyGlassesItem.MIN_HEIGHT; h <= SurveyGlassesItem.MAX_HEIGHT; h++) {
            context.addModels(glasses(h));
        }
    }

    public static BakedModel select(BakedModel model, ItemStack stack, ItemDisplayContext display) {
        if (display == ItemDisplayContext.HEAD && stack.is(SinguloItems.SURVEY_GLASSES.get())) {
            return Minecraft.getInstance().getModelManager().getModel(glasses(SurveyGlassesItem.height(stack)));
        }
        if (stack.is(SinguloItems.ANDROID_UMBRELLA.get()) && display != ItemDisplayContext.NONE
                && display != ItemDisplayContext.THIRD_PERSON_RIGHT_HAND && display != ItemDisplayContext.THIRD_PERSON_LEFT_HAND) {
            return Minecraft.getInstance().getModelManager().getModel(FLAT_UMBRELLA);
        }
        return model;
    }
}
