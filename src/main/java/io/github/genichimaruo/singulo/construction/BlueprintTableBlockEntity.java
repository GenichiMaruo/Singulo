package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.ItemStackHandler;

public class BlueprintTableBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity implements MenuProvider {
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
        if (allowed(player)) sp.openMenu(this, worldPosition);
        else sp.sendOverlayMessage(Component.translatable("item.singulo.facility_imprinter.protected"));
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (level == null || inventory.getStackInSlot(0).isEmpty()) return;
        var tag = new CompoundTag();
        tag.put("inventory", io.github.genichimaruo.singulo.compat.NbtCompat.serialize(inventory, level.registryAccess()));

        components.set(DataComponents.BLOCK_ENTITY_DATA, net.minecraft.world.item.component.TypedEntityData.of(getType(), tag));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("inventory", io.github.genichimaruo.singulo.compat.NbtCompat.serialize(inventory, registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("inventory")) io.github.genichimaruo.singulo.storage.FixedInventory.load(inventory, registries, tag.getCompoundOrEmpty("inventory"));
    }
}
