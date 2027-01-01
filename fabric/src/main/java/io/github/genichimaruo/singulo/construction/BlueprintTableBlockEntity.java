package io.github.genichimaruo.singulo.construction;

import java.util.function.BiPredicate;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

final class BlueprintTableBlockEntity extends BlockEntity implements ExtendedScreenHandlerFactory<BlockPos> {
    private final BiPredicate<ServerLevel, Player> permission;
    private final MenuType<ConstructionScannerMenu> menu;
    private ItemStack card = ItemStack.EMPTY;

    BlueprintTableBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state,
                             BiPredicate<ServerLevel, Player> permission, MenuType<ConstructionScannerMenu> menu) {
        super(type, pos, state);
        this.permission = permission;
        this.menu = menu;
    }

    boolean allowed(Player actor) {
        return level instanceof ServerLevel server && actor.level() == server && !isRemoved() && actor.isAlive()
                && !actor.isSpectator() && actor.distanceToSqr(worldPosition.getCenter()) <= 64
                && server.getPlayerByUUID(actor.getUUID()) == actor && server.isLoaded(worldPosition)
                && server.getBlockEntity(worldPosition) == this && server.mayInteract(actor, worldPosition)
                && permission.test(server, actor);
    }

    ItemStack menuCard() { return card; }
    void setMenuCard(Player actor, ItemStack stack) {
        if (!allowed(actor) || !BlueprintCardNbt.accepts(stack)) return;
        card = stack.isEmpty() ? ItemStack.EMPTY : stack;
        setChanged();
    }

    ItemStack take(Player actor) {
        if (!allowed(actor)) return ItemStack.EMPTY;
        var output = card;
        card = ItemStack.EMPTY;
        setChanged();
        return output;
    }

    void open(Player player) {
        if (player instanceof ServerPlayer sp && allowed(player)) sp.openMenu(this);
    }

    @Override public BlockPos getScreenOpeningData(ServerPlayer player) { return worldPosition; }
    @Override public Component getDisplayName() { return getBlockState().getBlock().getName(); }
    @Override public ConstructionScannerMenu createMenu(int id, Inventory inv, Player player) {
        return allowed(player) ? new ConstructionScannerMenu(menu, id, inv, this) : null;
    }

    @Override protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (level == null || card.isEmpty()) return;
        var tag = new CompoundTag();
        tag.put("inventory", BlueprintCardNbt.write(card, level.registryAccess()));
        BlockEntity.addEntityType(tag, getType());
        components.set(DataComponents.BLOCK_ENTITY_DATA, CustomData.of(tag));
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("inventory", BlueprintCardNbt.write(card, registries));
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        card = BlueprintCardNbt.read(tag.getCompound("inventory"), registries);
    }
}
