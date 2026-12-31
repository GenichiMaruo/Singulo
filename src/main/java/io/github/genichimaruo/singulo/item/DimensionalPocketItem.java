package io.github.genichimaruo.singulo.item;

import com.mojang.serialization.Codec;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloSounds;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * 次元ポケット（封印コンテナの特異点錠から）。右クリックで、どこからでも自分だけの収納（27枠）を開く。
 * 中身はアイテムではなくプレイヤーに付いている（ポケットを失くしても、死んでも消えない。別のポケットでも同じ中身）。
 */
public class DimensionalPocketItem extends SinguloItem {
    public static final int SIZE = 27;
    public static final DeferredRegister<AttachmentType<?>> REGISTER =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, Singulo.MODID);
    /** 1枠ずつ読む。MODを外すなどして読めない品目は、その枠だけを空にし、ほかの枠は残す。 */
    private static final Codec<ItemStack> SLOT = ItemStack.OPTIONAL_CODEC.orElse(
            (java.util.function.Consumer<String>) error -> Singulo.LOGGER.error("Lost an unreadable item from a dimensional pocket: {}", error), ItemStack.EMPTY);
    public static final Supplier<AttachmentType<List<ItemStack>>> CONTENTS = REGISTER.register("dimensional_pocket",
            () -> AttachmentType.<List<ItemStack>>builder(() -> new ArrayList<>())
                    .serialize(SLOT.listOf().fieldOf("items")).copyOnDeath().build());

    public DimensionalPocketItem(Properties properties, int stage) {
        super(properties.stacksTo(1), stage, false);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer sp) {
            Pocket pocket = new Pocket(sp);
            sp.openMenu(new SimpleMenuProvider((id, inv, p) -> ChestMenu.threeRows(id, inv, pocket),
                    Component.translatable("container.singulo.dimensional_pocket")));
            level.playSound(null, player.blockPosition(), SinguloSounds.get("dimensional_pocket.open"), SoundSource.PLAYERS, 0.8F, 1.0F);
        }
        return io.github.genichimaruo.singulo.compat.Interactions.sidedSuccess(stack, level.isClientSide());
    }

    /** プレイヤーに付いた中身を写した入れ物。変わるたびに書き戻す。 */
    public static final class Pocket extends SimpleContainer {
        private final ServerPlayer player;
        private boolean loading;

        public Pocket(ServerPlayer player) {
            super(SIZE);
            this.player = player;
            loading = true;
            List<ItemStack> saved = player.getData(CONTENTS);
            for (int i = 0; i < SIZE && i < saved.size(); i++) {
                setItem(i, saved.get(i).copy());
            }
            loading = false;
        }

        @Override
        public void setChanged() {
            super.setChanged();
            if (!loading) {
                List<ItemStack> out = new ArrayList<>(SIZE);
                for (int i = 0; i < SIZE; i++) {
                    out.add(getItem(i).copy());
                }
                player.setData(CONTENTS, out);
            }
        }

        @Override
        public void stopOpen(net.minecraft.world.entity.ContainerUser user) {
            super.stopOpen(user);
            Player p = player;
            setChanged();
            p.level().playSound(null, p.blockPosition(), SinguloSounds.get("dimensional_pocket.close"), SoundSource.PLAYERS, 0.8F, 1.0F);
        }
    }
}
