package io.github.genichimaruo.singulo.construction;

import javax.annotation.Nullable;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.items.ItemStackHandler;

public class BlueprintTableBlockEntity extends BlockEntity implements MenuProvider {
    private final ItemStackHandler inventory = new BlueprintSlot(this::setChanged, () -> false);

    public BlueprintTableBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.BLUEPRINT_TABLE.get(), pos, state);
    }

    public ItemStackHandler inventory() { return inventory; }

    @Override
    public Component getDisplayName() { return getBlockState().getBlock().getName(); }

    @Override
    public ConstructionScannerMenu createMenu(int id, Inventory inv, Player player) {
        return new ConstructionScannerMenu(id, inv, this);
    }

    public boolean allowed(Player player) {
        return !isRemoved() && player.level() == level && ConstructionScannerMenu.allowedAt(player, worldPosition)
                && level.getBlockEntity(worldPosition) == this;
    }

    public void open(Player player) {
        if (!(player instanceof ServerPlayer sp)) return;
        if (allowed(player)) net.minecraftforge.network.NetworkHooks.openScreen(sp, this, worldPosition);
        else sp.displayClientMessage(Component.translatable("item.singulo.facility_imprinter.protected"), true);
    }

    @Nullable
    public CompoundTag packedData() {
        var tag = new CompoundTag();
        if (inventory.getStackInSlot(0).isEmpty()) return null;
        tag.put("inventory", inventory.serializeNBT());
        return tag;
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("inventory", inventory.serializeNBT());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("inventory")) inventory.deserializeNBT(tag.getCompound("inventory"));
    }
}
