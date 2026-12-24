package io.github.genichimaruo.singulo.item;

import com.mojang.serialization.Codec;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Ordinary first-join handbook. The grant belongs to the player, not to a particular stack. */
public final class HandbookItem extends SinguloItem {
    private static final AttachmentType<Boolean> GIVEN = AttachmentRegistry.create(
            SinguloFabric.id("singulo_handbook_given"), builder -> builder.persistent(Codec.BOOL).copyOnDeath());

    private HandbookItem() {
        super(new Properties().stacksTo(1), 1, false);
    }

    public static HandbookItem register() {
        var book = Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("handbook"), new HandbookItem());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            var player = handler.player;
            if (player.getAttachedOrElse(GIVEN, false)) return;
            // Match v0.30.1: even a book dropped by vanilla counts as delivered.
            player.setAttached(GIVEN, true);
            player.getInventory().placeItemBackInInventory(new ItemStack(book));
            player.displayClientMessage(Component.translatable("message.singulo.welcome"), false);
        });
        return book;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide) io.github.genichimaruo.singulo.client.HandbookScreen.open();
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }
}
