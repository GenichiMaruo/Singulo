package io.github.genichimaruo.singulo.platform.event;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.genichimaruo.singulo.machine.ShieldPermits;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableBlock;
import org.jetbrains.annotations.Nullable;

/**
 * Tools such as fire charges, axes and hoes write directly to the level. Check the first
 * actual edit just like the primary snapshot of a multi-place event. The clicked face is
 * not necessarily the destination. Block items and buckets have their own earlier checks.
 */
public final class ShieldedItemUse {
    public interface Holder {
        @Nullable ShieldedItemUse singulo$swapItemUse(@Nullable ShieldedItemUse use);
    }

    private final ServerLevel level;
    private final Player player;
    private boolean checked;
    private boolean denied;

    private ShieldedItemUse(ServerLevel level, Player player) {
        this.level = level;
        this.player = player;
    }

    public boolean denyEdit(BlockPos pos) {
        if (!level.getServer().isSameThread()) return false;
        if (!checked) {
            checked = true;
            denied = ShieldPermits.deny(level, pos, player);
        }
        return denied;
    }

    public static InteractionResult use(Item item, UseOnContext context, Operation<InteractionResult> action) {
        Player actor = context.getPlayer();
        if (actor == null || actor.isSpectator() || item instanceof BlockItem || item instanceof BucketItem
                || !(context.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || !ShieldTowerBlockEntity.hasActiveShield(level)) {
            return action.call(item, context);
        }
        var held = context.getItemInHand();
        // These vanilla actions can create a second item or grow a structure before
        // checking a setBlock result. Reject them before any drops can be created.
        if (item instanceof HoeItem || item instanceof PotionItem || item instanceof BoneMealItem) {
            var pos = context.getClickedPos();
            var state = level.getBlockState(pos);
            var potion = held.get(DataComponents.POTION_CONTENTS);
            boolean edits = item instanceof HoeItem && state.is(Blocks.ROOTED_DIRT)
                    || item instanceof PotionItem && context.getClickedFace() != Direction.DOWN
                    && state.is(BlockTags.CONVERTABLE_TO_MUD) && potion != null && potion.is(Potions.WATER)
                    || item instanceof BoneMealItem && state.getBlock() instanceof BonemealableBlock crop
                    && crop.isValidBonemealTarget(level, pos, state);
            if (edits && ShieldPermits.deny(level, pos, actor)) return InteractionResult.FAIL;
        }
        boolean inHand = held == actor.getItemInHand(context.getHand());
        var before = held.copy();
        var scope = new ShieldedItemUse(level, actor);
        var holder = (Holder) level;
        var previous = holder.singulo$swapItemUse(scope);
        try {
            var result = action.call(item, context);
            if (!scope.denied) return result;
            // Several vanilla tools consume durability even when setBlock returns false.
            if (inHand) actor.setItemInHand(context.getHand(), before);
            else {
                held.setCount(before.getCount());
                held.applyComponents(before.getComponents());
            }
            return InteractionResult.FAIL;
        } finally {
            holder.singulo$swapItemUse(previous);
        }
    }
}
