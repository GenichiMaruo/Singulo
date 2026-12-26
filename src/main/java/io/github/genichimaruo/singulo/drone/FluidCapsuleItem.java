package io.github.genichimaruo.singulo.drone;

import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.data.PackBalance;

import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import io.github.genichimaruo.singulo.compat.Capabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;

/**
 * 液体カプセル（3段階）。液体のドローン発着ポートで液体を詰めて送る、液体用の梱包。段階とバッテリー（射程）は梱包箱と同じ。
 * 空のカプセルは重なり、詰めると1個だけの梱包済みになる。中身は1種類の液体か気体で、最大 {@link #CAPACITY} mB。
 * <p>
 * 見た目は立体の耐圧容器（両端の鏡板・ガラスの胴・保護の枠と脚・上の弁）で、胴の中に液体がたまって見える（FluidCapsuleRenderer）。
 * 梱包済みのカプセルを液体のタンクなどに使うと、入るだけ注ぐ。
 */
public class FluidCapsuleItem extends DroneCrateItem {
    public static final int CAPACITY = 64_000;
    // タンクの問い合わせや注入が別の物の操作を呼び返しても、同じカプセルだけは二度注げない。
    private static final ThreadLocal<Set<ItemStack>> POURING =
            ThreadLocal.withInitial(() -> Collections.newSetFromMap(new IdentityHashMap<>(2)));

    public static int capacityMb() {
        return PackBalance.value(ServerConfig.FLUID_CAPSULE_CAPACITY);
    }

    public FluidCapsuleItem(int tier, Properties properties) {
        super(tier, properties);
    }

    @Override
    public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> consumer) {
        consumer.accept(new net.minecraftforge.client.extensions.common.IClientItemExtensions() {
            @Override public net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return io.github.genichimaruo.singulo.client.FluidCapsuleRenderer.get();
            }
        });
    }

    /** 中身（空なら EMPTY）。 */
    public static FluidStack fluid(ItemStack stack) {
        return SinguloComponents.getOrDefault(stack, SinguloComponents.CAPSULE_FLUID.get(), FluidStack.EMPTY).copy();
    }

    /** 空のカプセル1個に液体を詰めたもの。 */
    public static ItemStack pack(ItemStack capsule, FluidStack fluid) {
        ItemStack out = capsule.copyWithCount(1);
        setFluid(out, io.github.genichimaruo.singulo.compat.Legacy.copyWithAmount(fluid, Math.min(capacityMb(), fluid.getAmount())));
        return out;
    }

    /** 中身を入れ替える。空になったら、ほかの空のカプセルと重なるように部品を外す。 */
    public static void setFluid(ItemStack stack, FluidStack fluid) {
        if (fluid.isEmpty()) {
            SinguloComponents.remove(stack, SinguloComponents.CAPSULE_FLUID.get());
            return;
        }
        FluidStack old = fluid(stack);
        int limit = io.github.genichimaruo.singulo.compat.Legacy.sameFluid(fluid, old) ? Math.max(capacityMb(), old.getAmount()) : capacityMb();
        SinguloComponents.set(stack, SinguloComponents.CAPSULE_FLUID.get(), io.github.genichimaruo.singulo.compat.Legacy.copyWithAmount(fluid, Math.min(limit, fluid.getAmount())));
    }

    @Override
    public int getMaxStackSize(ItemStack stack) {
        return fluid(stack).isEmpty() ? super.getMaxStackSize(stack) : 1;
    }

    /** 梱包済みのカプセルの中身は、手に持って開けられない（タンクなどに使って注ぐ）。 */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return InteractionResultHolder.pass(player.getItemInHand(hand));
    }

    /** タンクの画面を開くブロック操作より先に注ぐ（スニークを要求しない）。 */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        return stack == context.getItemInHand() ? useOn(context) : InteractionResult.FAIL;
    }

    /** 液体を受けるブロック（タンク・装置）に使うと、入るだけ注ぐ。残りはカプセルに残る。 */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        ItemStack stack = context.getItemInHand();
        FluidStack content = fluid(stack);
        if (content.isEmpty()) return InteractionResult.PASS;
        if (!held(context, stack)) return InteractionResult.FAIL;
        var active = POURING.get();
        if (!active.add(stack)) return InteractionResult.FAIL;
        try {
            Level level = context.getLevel();
            var pos = context.getClickedPos();
            var state = LoadedChunks.state(level, pos);
            if (state == null) return InteractionResult.PASS;
            var block = state.hasBlockEntity() ? LoadedChunks.blockEntity(level, pos) : null;
            IFluidHandler target = io.github.genichimaruo.singulo.compat.Capabilities.get(level, Capabilities.FluidHandler.BLOCK, pos, state, block, context.getClickedFace());
            if (target == null || target.fill(content.copy(), IFluidHandler.FluidAction.SIMULATE) <= 0) {
                return InteractionResult.PASS;
            }
            if (level.isClientSide) return InteractionResult.SUCCESS;
            if (!held(context, stack) || !content.isFluidStackIdentical(fluid(stack))
                    || state != LoadedChunks.state(level, pos) || state.hasBlockEntity() && block != LoadedChunks.blockEntity(level, pos)) {
                return InteractionResult.FAIL;
            }
            FluidStack inside = content.copy();
            int filled = target.fill(inside, IFluidHandler.FluidAction.EXECUTE);
            if (filled > 0) {
                // UseOnContext は操作開始時の実物を保持する。手が交代していても、注いだ元の1個からだけ引く。
                setFluid(stack, io.github.genichimaruo.singulo.compat.Legacy.copyWithAmount(inside, content.getAmount() - filled));
                level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.8F, 0.9F);
            }
            return InteractionResult.CONSUME;
        } finally {
            active.remove(stack);
            if (active.isEmpty()) POURING.remove();
        }
    }

    private boolean held(UseOnContext context, ItemStack stack) {
        Player player = context.getPlayer();
        return stack.is(this) && stack.getCount() == 1 && (player == null || player.getItemInHand(context.getHand()) == stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.level.Level context, List<Component> lines, TooltipFlag flag) {
        lines.add(rangeTooltip(tier(stack)));
        FluidStack inside = fluid(stack);
        if (inside.isEmpty()) {
            lines.add(Component.translatable("tooltip.singulo.fluid_capsule.empty", capacityMb()).withStyle(ChatFormatting.GRAY));
            return;
        }
        lines.add(Component.translatable("tooltip.singulo.fluid_capsule.contents", inside.getDisplayName(), inside.getAmount(), capacityMb())
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.singulo.fluid_capsule.pour").withStyle(ChatFormatting.DARK_GRAY));
    }
}
