package io.github.genichimaruo.singulo.item;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Server storage from v0.30.1 DimensionalPocketItem.Pocket. */
final class DimensionalPocket extends SimpleContainer {
    static final int SIZE = 27;
    private static final AttachmentType<List<ItemStack>> CONTENTS = AttachmentRegistry.create(
            SinguloFabric.id("dimensional_pocket"), builder -> builder
                    .persistent(ItemStack.OPTIONAL_CODEC.listOf().xmap(ArrayList::new, list -> list))
                    .copyOnDeath());

    static void register() {}

    private final ServerPlayer owner;
    private List<ItemStack> snapshot;
    private boolean loading = true;
    private boolean closed;

    DimensionalPocket(ServerPlayer owner) {
        super(SIZE);
        this.owner = owner;
        snapshot = owner.getAttachedOrCreate(CONTENTS, ArrayList::new);
        for (int slot = 0; slot < SIZE && slot < snapshot.size(); slot++) {
            setItem(slot, snapshot.get(slot).copy());
        }
        loading = false;
    }

    @Override
    public boolean stillValid(Player player) {
        // An older view must not restore a stack withdrawn through a newer one.
        return !closed && player == owner && !owner.isRemoved() && owner.getAttached(CONTENTS) == snapshot;
    }

    @Override
    public void setChanged() {
        super.setChanged();
        if (loading || !stillValid(owner)) return;
        // Fabric transfers the attached value by reference on respawn. Never mutate
        // that list or its stacks. Empty slots also occupy a position in the codec.
        List<ItemStack> out = new ArrayList<>(SIZE);
        for (int slot = 0; slot < SIZE; slot++) out.add(getItem(slot).copy());
        owner.setAttached(CONTENTS, out);
        snapshot = out;
    }

    @Override
    public void stopOpen(Player player) {
        if (player != owner || closed) return;
        super.stopOpen(player);
        setChanged();
        closed = true;
        player.level().playSound(null, player.blockPosition(), DimensionalPocketItem.CLOSE, SoundSource.PLAYERS, 0.8F, 1.0F);
    }
}
