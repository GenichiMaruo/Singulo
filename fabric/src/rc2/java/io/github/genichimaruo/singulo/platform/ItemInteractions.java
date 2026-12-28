package io.github.genichimaruo.singulo.platform;

import io.github.genichimaruo.singulo.android.AndroidStationBlock;
import io.github.genichimaruo.singulo.construction.ConstructionBlueprintItem;
import io.github.genichimaruo.singulo.drone.FluidCapsuleItem;
import io.github.genichimaruo.singulo.item.CreativeFluidTrashItem;
import io.github.genichimaruo.singulo.item.HoloProjectorItem;
import io.github.genichimaruo.singulo.item.RelocationWrenchItem;
import io.github.genichimaruo.singulo.item.ShieldPermitItem;
import io.github.genichimaruo.singulo.multiblock.MultiblockInteraction;
import io.github.genichimaruo.singulo.platform.event.Automation;
import io.github.genichimaruo.singulo.platform.fluids.FluidUtil;
import io.github.genichimaruo.singulo.ruin.SealedContainerBlock;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.pattern.BlockInWorld;
import net.minecraft.world.phys.BlockHitResult;

public final class ItemInteractions {
    private ItemInteractions() {}

    /** Run after Fabric's cancellable use event and before vanilla's block and item actions. */
    public static InteractionResult beforeBlock(Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.isSpectator() || Automation.checking()) return InteractionResult.PASS;
        var level = player.level();
        var pos = hit.getBlockPos();
        // RC2 cancels the right-click on a formed part before any item-first hook.
        // Honour the controller's own shield and menu even when the port accepts fluids.
        var part = MultiblockInteraction.use(player, level, hand, pos);
        if (part != InteractionResult.PASS) return part;
        var held = player.getItemInHand(hand);
        // Early item use skips ItemStack.useOn. Apply its adventure predicate and
        // credit the original item even if using it empties or replaces the stack.
        var item = held.getItem();
        if (!held.isEmpty() && !player.getCooldowns().isOnCooldown(item) && item.isEnabled(level.enabledFeatures())
                && (player.getAbilities().mayBuild || held.canPlaceOnBlockInAdventureMode(new BlockInWorld(level, pos, false)))) {
            var result = useFirst(held, new UseOnContext(player, hand, hit));
            if (result.indicateItemUse()) player.awardStat(Stats.ITEM_USED.get(item));
            if (result != InteractionResult.PASS) return result;
        }
        return InteractionResult.PASS;
    }

    private static InteractionResult useFirst(ItemStack held, UseOnContext context) {
        return switch (held.getItem()) {
            case ConstructionBlueprintItem blueprint -> blueprint.onItemUseFirst(held, context);
            case FluidCapsuleItem capsule -> capsule.onItemUseFirst(held, context);
            case CreativeFluidTrashItem bin -> bin.onItemUseFirst(held, context);
            case RelocationWrenchItem wrench -> wrench.onItemUseFirst(held, context);
            case HoloProjectorItem projector -> projector.onItemUseFirst(held, context);
            default -> FluidUtil.useExternalTank(held, context);
        };
    }

    /** Keep vanilla's block interaction, including its pre-use stack for item_used_on_block. */
    public static boolean secondaryUse(boolean vanilla, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!vanilla) return false;
        var level = player.level();
        var pos = hit.getBlockPos();
        var state = level.getBlockState(pos);
        var held = player.getItemInHand(hand);
        if (AndroidStationBlock.canQuickInsert(state, held) || SealedContainerBlock.canReseal(state, level, pos, held)) {
            return false;
        }
        // An offhand permit lets an empty main hand operate a camera while crouching.
        var offhand = player.getOffhandItem();
        return !(offhand.getItem() instanceof ShieldPermitItem permit
                && permit.doesSneakBypassUse(offhand, level, pos, player));
    }
}
