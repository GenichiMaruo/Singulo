package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.work.SurveyGlassesItem;
import io.github.genichimaruo.singulo.generated.GeneratedContent;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.genesis.GalaxyTraits;
import io.github.genichimaruo.singulo.genesis.GenesisGalaxies;
import io.github.genichimaruo.singulo.network.GlassesModePayload;
import io.github.genichimaruo.singulo.recipe.SecretRecipes;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.ruin.AncientRecords;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Verify the values observed by the handbook, JEI and sky renderer after a real server update. */
public final class Rc2ClientState {
    private static final String RECIPE = "android_memory_scythe";
    private static final long GALAXY = 0x53494E47554C4FL;

    private Rc2ClientState() {}

    public static void unlock(ServerPlayer player) {
        AncientRecords.learnNext(player);
        AncientRecords.learnNextHidden(player);
        GenesisGalaxies.add(player.server, GALAXY, GalaxyTraits.RING);
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(SinguloItems.SURVEY_GLASSES.get()));
        // Trigger the hidden inventory_changed advancement, including the normal progress hook.
        player.addItem(new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("archivist_halo"))));
        player.inventoryMenu.broadcastChanges();
        if (!SecretRecipes.revealed(player).contains(RECIPE)) {
            throw new IllegalStateException("Archivist halo did not reveal the secret recipe on the server");
        }
    }

    public static List<String> pending(Player player) {
        var missing = new java.util.ArrayList<String>();
        if (!ClientRecords.decoded().equals(List.of(GeneratedContent.RECORDS.getFirst(), GeneratedContent.HIDDEN_RECORDS.getFirst()))) {
            missing.add("records");
        }
        if (!ClientSecretRecipes.revealed(RECIPE)) missing.add("secret_recipes");
        if (ClientGalaxies.latest() != GALAXY || ClientGalaxies.latestTraits() != GalaxyTraits.RING) missing.add("galaxies");
        if (!player.getItemBySlot(EquipmentSlot.HEAD).is(SinguloItems.SURVEY_GLASSES.get())) missing.add("glasses");
        return missing;
    }

    /** Exercise the transformed HumanoidModel rather than only the item model lookup. */
    public static void verifyUmbrellaPose(Minecraft client) {
        var model = new HumanoidModel<LivingEntity>(client.getEntityModels().bakeLayer(ModelLayers.PLAYER));
        var player = new RemotePlayer(client.level, client.player.getGameProfile());
        var umbrella = new ItemStack(SinguloItems.ANDROID_UMBRELLA.get());
        for (var main : HumanoidArm.values()) {
            player.setMainArm(main);
            for (var hand : InteractionHand.values()) {
                boolean right = (main == HumanoidArm.RIGHT) == (hand == InteractionHand.MAIN_HAND);
                player.setItemInHand(hand, umbrella);
                model.rightArmPose = right ? HumanoidModel.ArmPose.ITEM : HumanoidModel.ArmPose.EMPTY;
                model.leftArmPose = right ? HumanoidModel.ArmPose.EMPTY : HumanoidModel.ArmPose.ITEM;
                model.setupAnim(player, 0, 0, 0, 0, 0);
                var part = right ? model.rightArm : model.leftArm;
                if (Math.abs(part.xRot - UmbrellaArmPose.RAISE) > 0.001F
                        || Math.abs(part.yRot - (right ? -1 : 1) * UmbrellaArmPose.INWARD) > 0.001F) {
                    throw new IllegalStateException("Umbrella grip not applied for " + main + " " + hand);
                }
                player.setItemInHand(hand, ItemStack.EMPTY);
            }
        }
        var zombie = new Zombie(client.level);
        zombie.setItemInHand(InteractionHand.MAIN_HAND, umbrella);
        model.leftArmPose = model.rightArmPose = HumanoidModel.ArmPose.ITEM;
        model.setupAnim(zombie, 0, 0, 0, 0, 0);
        if (model.leftArm.yRot != 0 || model.rightArm.yRot != 0) {
            throw new IllegalStateException("Player umbrella grip applied to a mob");
        }
    }

    public static List<String> remaining() {
        var state = new java.util.ArrayList<String>();
        if (!ClientRecords.decoded().isEmpty()) state.add("records");
        if (ClientSecretRecipes.revealed(RECIPE)) state.add("secret_recipes");
        if (!ClientGalaxies.seeds().isEmpty()) state.add("galaxies");
        if (ServerConfig.SPEC.isLoaded()) state.add("server_config");
        return state;
    }

    public static void changeGlassesMode() {
        // Do not predict the change locally. A successful check needs the server's slot update.
        ClientPlayNetworking.send(new GlassesModePayload(GlassesModePayload.HEAD, SurveyGlassesItem.MODE_PIPES));
    }

    public static boolean changed(Player player) {
        return SurveyGlassesItem.mode(player.getItemBySlot(EquipmentSlot.HEAD)) == SurveyGlassesItem.MODE_PIPES;
    }
}
