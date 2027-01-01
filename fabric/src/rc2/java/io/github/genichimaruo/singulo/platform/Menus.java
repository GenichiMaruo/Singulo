package io.github.genichimaruo.singulo.platform;

import io.netty.buffer.Unpooled;
import java.util.OptionalInt;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;

/** Retain the exact ordered RC2 open data without retaining Netty buffers beyond the call. */
public final class Menus {
    private static final int MAX_OPEN_BYTES = 1 << 20;

    private Menus() {}

    public interface Factory<T extends AbstractContainerMenu> {
        T create(int id, Inventory inventory, RegistryFriendlyByteBuf data);
    }

    public static <T extends AbstractContainerMenu> MenuType<T> create(Factory<T> factory) {
        return new ExtendedScreenHandlerType<T, byte[]>((id, inventory, bytes) -> {
            var data = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(bytes), inventory.player.registryAccess());
            try {
                return factory.create(id, inventory, data);
            } finally {
                data.release();
            }
        }, ByteBufCodecs.byteArray(MAX_OPEN_BYTES));
    }

    public static OptionalInt open(Player player, MenuProvider provider, BlockPos pos) {
        return open(player, provider, buf -> buf.writeBlockPos(pos));
    }

    public static OptionalInt open(Player player, MenuProvider provider) {
        return player.openMenu(provider);
    }

    public static OptionalInt open(Player player, MenuProvider provider, Consumer<RegistryFriendlyByteBuf> writer) {
        return player.openMenu(new ExtendedScreenHandlerFactory<byte[]>() {
            @Override public Component getDisplayName() { return provider.getDisplayName(); }
            @Override public boolean shouldCloseCurrentScreen() { return provider.shouldCloseCurrentScreen(); }

            @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player owner) {
                return provider.createMenu(id, inventory, owner);
            }

            @Override public byte[] getScreenOpeningData(ServerPlayer owner) {
                var data = new RegistryFriendlyByteBuf(Unpooled.buffer(64, MAX_OPEN_BYTES), owner.registryAccess());
                try {
                    writer.accept(data);
                    byte[] bytes = new byte[data.readableBytes()];
                    data.readBytes(bytes);
                    return bytes;
                } finally {
                    data.release();
                }
            }
        });
    }
}
