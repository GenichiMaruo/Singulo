package io.github.genichimaruo.singulo.platform.fluids;

import io.github.genichimaruo.singulo.item.FluidCanisterItem;
import io.github.genichimaruo.singulo.machine.CoolantCartridges;
import io.github.genichimaruo.singulo.machine.ShieldPermits;
import io.github.genichimaruo.singulo.platform.capabilities.Capabilities;
import io.github.genichimaruo.singulo.platform.capabilities.FluidBridge;
import io.github.genichimaruo.singulo.platform.capabilities.TransferScope;
import io.github.genichimaruo.singulo.platform.fluids.capability.IFluidHandler;
import io.github.genichimaruo.singulo.platform.fluids.capability.IFluidHandlerItem;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.CauldronFluidContent;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.PlayerInventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.storage.base.FilteringStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

public final class FluidUtil {
    private FluidUtil() {}

    public static Optional<IFluidHandlerItem> getFluidHandler(ItemStack stack) {
        return Optional.ofNullable(Capabilities.get(stack, Capabilities.FluidHandler.ITEM));
    }

    public static Optional<FluidStack> getFluidContained(ItemStack stack) {
        return getFluidHandler(stack.copyWithCount(1))
                .map(handler -> handler.drain(Integer.MAX_VALUE, IFluidHandler.FluidAction.SIMULATE))
                .filter(fluid -> !fluid.isEmpty());
    }

    public record ContainerResult(boolean isSuccess, ItemStack getResult) {}

    public static ContainerResult tryFillContainer(ItemStack stack, IFluidHandler source, int limit,
                                                   Player player, boolean execute) {
        return container(stack, source, limit, player, execute, true);
    }

    public static ContainerResult tryEmptyContainer(ItemStack stack, IFluidHandler target, int limit,
                                                    Player player, boolean execute) {
        return container(stack, target, limit, player, execute, false);
    }

    /** Return the exchanged copy even during a simulation. The supplied stack remains owned by its caller. */
    private static ContainerResult container(ItemStack stack, IFluidHandler handler, int limit, Player player,
                                             boolean execute, boolean fill) {
        if (stack.isEmpty() || limit <= 0 || TransferScope.closing()) return new ContainerResult(false, ItemStack.EMPTY);
        var slot = new SimpleContainer(stack.copyWithCount(1));
        var context = ContainerItemContext.ofSingleSlot(InventoryStorage.of(slot, null).getSlot(0));
        var item = context.find(FluidStorage.ITEM);
        if (item == null) return new ContainerResult(false, ItemStack.EMPTY);
        var tank = new FluidBridge(() -> handler);
        var from = fill ? tank : item;
        var to = fill ? item : tank;
        try (var tx = TransferScope.open()) {
            var fluid = move(from, to, limit * FluidStack.MB, tx);
            if (fluid.isBlank()) return new ContainerResult(false, ItemStack.EMPTY);
            var result = slot.getItem(0).copy();
            if (execute) {
                if (player != null) playOnCommit(tx, player, fluid, fill);
                tx.commit();
            }
            return new ContainerResult(true, result);
        }
    }

    /** Keep Fabric's direct tank interaction for portable containers. Singulo blocks handle their own menus. */
    public static InteractionResult useExternalTank(ItemStack held, UseOnContext context) {
        if (!(held.getItem() instanceof FluidCanisterItem) && !CoolantCartridges.isEmptyCartridge(held)
                && !CoolantCartridges.isFilled(held) && !held.is(CoolantCartridges.helium())) return InteractionResult.PASS;
        var player = context.getPlayer();
        var level = context.getLevel();
        var pos = context.getClickedPos();
        if (player == null || player.isSpectator() || !level.mayInteract(player, pos)) return InteractionResult.PASS;
        var target = LoadedChunks.target(level, pos);
        if (target == null || Capabilities.FluidHandler.BLOCK.lookup().getProvider(target.state().getBlock()) != null)
            return InteractionResult.PASS;
        var port = interactionTarget(target, context.getClickedFace());
        // Fabric also exposes storage on blocks without a block entity, e.g. cauldrons.
        if (port != null && ShieldPermits.deny(level, pos, player)) return InteractionResult.FAIL;
        return port != null && target.connected() && interact(player, context.getHand(), port, target)
                ? InteractionResult.sidedSuccess(level.isClientSide) : InteractionResult.PASS;
    }

    public static boolean interactWithFluidHandler(Player player, InteractionHand hand, Level level, BlockPos pos, Direction side) {
        var target = LoadedChunks.target(level, pos);
        if (target == null || !level.mayInteract(player, pos)) return false;
        var tank = interactionTarget(target, side);
        return tank != null && target.connected() && interact(player, hand, tank, target);
    }

    private static Storage<FluidVariant> interactionTarget(LoadedChunks.Target target, Direction side) {
        var tank = FluidStorage.SIDED.find(target.level(), target.pos(), target.state(), target.entity(), side);
        if (tank == null || CauldronFluidContent.getForBlock(target.state().getBlock()) == null) return tank;
        // A cauldron represents only fluid type and level. The Fabric implementation
        // would otherwise silently discard a full canister's fluid components.
        return new FilteringStorage<>(tank) {
            @Override protected boolean canInsert(FluidVariant resource) { return resource.getComponents().isEmpty(); }
        };
    }

    public static boolean interactWithFluidHandler(Player player, InteractionHand hand, IFluidHandler handler) {
        return interact(player, hand, new FluidBridge(() -> handler), null);
    }

    /** A changed canister needs a real inventory slot. Never drop the overflow. */
    private static ContainerItemContext context(Player player, InteractionHand hand) {
        // Creative interactions move the tank's fluid without replacing or duplicating the held item.
        if (player.getAbilities().instabuild) {
            var copy = new SimpleContainer(player.getItemInHand(hand).copyWithCount(1));
            return ContainerItemContext.ofSingleSlot(InventoryStorage.of(copy, null).getSlot(0));
        }
        var inventory = PlayerInventoryStorage.of(player);
        return new ContainerItemContext() {
            @Override public SingleSlotStorage<ItemVariant> getMainSlot() { return inventory.getHandSlot(hand); }
            @Override public List<SingleSlotStorage<ItemVariant>> getAdditionalSlots() { return inventory.getSlots(); }
            @Override public long insertOverflow(ItemVariant item, long amount, TransactionContext tx) {
                return inventory.offer(item, amount, tx);
            }
        };
    }

    private static boolean interact(Player player, InteractionHand hand, Storage<FluidVariant> tank,
                                    LoadedChunks.Target owner) {
        if (player.isSpectator() || player.getItemInHand(hand).isEmpty() || TransferScope.closing()) return false;
        var item = context(player, hand).find(FluidStorage.ITEM);
        if (item == null) return false;
        if (player.level().isClientSide) return true;
        try (var tx = TransferScope.open()) {
            var fluid = move(tank, item, Long.MAX_VALUE, tx);
            boolean fill = !fluid.isBlank();
            if (!fill) fluid = move(item, tank, Long.MAX_VALUE, tx);
            if (fluid.isBlank() || owner != null && !FluidBridge.connected(owner)) return false;
            playOnCommit(tx, player, fluid, fill);
            tx.commit();
            return true;
        }
    }

    private static FluidVariant move(Storage<FluidVariant> from, Storage<FluidVariant> to,
                                     long limit, TransactionContext parent) {
        for (var view : from.nonEmptyViews()) {
            var fluid = view.getResource();
            // A container draws from the whole output port. Wormholes may span several smaller tanks.
            long offered = StorageUtil.simulateExtract(from, fluid, limit, parent);
            // A partially filled canister may have e.g. 82 droplets free, while a machine
            // can only supply 81. Undo that exchange and retry the exact common amount.
            for (int attempt = 0; attempt < 2 && offered > 0; attempt++) {
                try (var tx = parent.openNested()) {
                    long accepted = to.insert(fluid, offered, tx);
                    if (accepted <= 0 || accepted > offered) break;
                    long extracted = from.extract(fluid, accepted, tx);
                    if (extracted == accepted) {
                        tx.commit();
                        return fluid;
                    }
                    if (extracted <= 0 || extracted > accepted) break;
                    offered = extracted;
                }
            }
        }
        return FluidVariant.blank();
    }

    private static void playOnCommit(TransactionContext tx, Player player, FluidVariant fluid, boolean fill) {
        var sound = fill ? FluidVariantAttributes.getFillSound(fluid) : FluidVariantAttributes.getEmptySound(fluid);
        if (sound != null) TransferScope.committed(tx, () -> player.level().playSound(
                null, player.getX(), player.getY() + 0.5, player.getZ(), sound, SoundSource.BLOCKS, 1, 1));
    }
}
