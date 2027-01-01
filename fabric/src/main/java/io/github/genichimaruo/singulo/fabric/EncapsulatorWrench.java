package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.SinguloItem;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Isolated relocation mode only. An Encapsulator is a processing machine, a Penrose controller is not. */
final class EncapsulatorWrench extends SinguloItem {
    EncapsulatorWrench() { super(new Properties().stacksTo(1), 1, false); }

    @Override public InteractionResult useOn(UseOnContext context) {
        var player = context.getPlayer();
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var wrench = context.getItemInHand();
        var data = wrench.get(DataComponents.CUSTOM_DATA);
        if (player == null || !player.isSecondaryUseActive() || !level.isLoaded(pos)
                || data != null && data.copyTag().getInt("wrench_mode") == 1) return InteractionResult.PASS;
        var state = level.getBlockState(pos);
        if (!state.is(VesselAssembly.ENCAPSULATOR) || !(level.getBlockEntity(pos) instanceof ProcessingMachine machine)
                || machine.getType() != VesselAssembly.ENCAPSULATOR_TYPE) return InteractionResult.PASS;
        if (state.getDestroySpeed(level, pos) < 0 || player.isSpectator() || !player.mayBuild()
                || !player.canInteractWithBlock(pos, 1.0) || !level.mayInteract(player, pos)
                || !player.mayUseItemAt(pos, context.getClickedFace(), wrench)) return InteractionResult.FAIL;
        if (level.isClientSide) return InteractionResult.SUCCESS;

        var inventory = player.getInventory();
        if (!(player instanceof ServerPlayer) || inventory.getFreeSlot() < 0
                || !PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, player, pos, state, machine)
                || !level.isLoaded(pos) || level.getBlockState(pos) != state || level.getBlockEntity(pos) != machine
                || machine.isRemoved()) return InteractionResult.FAIL;

        // Recheck after break listeners. A full inventory leaves the entire machine in place.
        int slot = inventory.getFreeSlot();
        if (slot < 0) return InteractionResult.FAIL;
        var packed = new ItemStack(state.getBlock());
        if (packed.isEmpty()) return InteractionResult.FAIL;
        BlockItem.setBlockEntityData(packed, machine.getType(), machine.saveCustomOnly(level.registryAccess()));
        packed.set(DataComponents.MAX_STACK_SIZE, 1);

        // Detach before onRemove so it cannot drop the serialized contents a second time.
        level.removeBlockEntity(pos);
        if (!level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)) {
            machine.clearRemoved();
            level.setBlockEntity(machine);
            return InteractionResult.FAIL;
        }
        machine.inventory().clearContent();
        inventory.setItem(slot, packed);
        inventory.setChanged();
        return InteractionResult.CONSUME;
    }
}
