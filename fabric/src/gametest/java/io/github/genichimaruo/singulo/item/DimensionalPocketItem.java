package io.github.genichimaruo.singulo.item;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;

/** v0.30.1 pocket, registered only by the isolated server tests. */
final class DimensionalPocketItem extends SinguloItem {
    private static final SoundEvent OPEN = sound("dimensional_pocket.open");
    static final SoundEvent CLOSE = sound("dimensional_pocket.close");

    private DimensionalPocketItem() {
        super(new Properties().rarity(Rarity.EPIC).stacksTo(1), 5, false);
    }

    static void register() {
        Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("dimensional_pocket"), new DimensionalPocketItem());
    }

    private static SoundEvent sound(String path) {
        var id = SinguloFabric.id(path);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer sp) {
            // Take the snapshot after openMenu has closed and flushed the previous container.
            sp.openMenu(new SimpleMenuProvider((id, inv, p) -> ChestMenu.threeRows(id, inv, new DimensionalPocket(sp)),
                    Component.translatable("container.singulo.dimensional_pocket")));
            level.playSound(null, sp.blockPosition(), OPEN, SoundSource.PLAYERS, 0.8F, 1.0F);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
