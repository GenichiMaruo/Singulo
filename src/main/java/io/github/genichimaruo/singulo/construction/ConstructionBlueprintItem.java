package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.item.HoloProjectorItem;
import io.github.genichimaruo.singulo.item.SinguloItem;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** 装置の一覧に記録した建物を1件追加できる。再選択中は前の図面を残す。 */
public class ConstructionBlueprintItem extends SinguloItem {
    private static final String RECORDED = "recorded";
    private static final String MESSAGE = "message.singulo.construction.";
    private static final String TIP = "tooltip.singulo.construction.";
    public ConstructionBlueprintItem(Properties properties) {
        super(properties.stacksTo(1), 3, false);
    }

    public static Blueprints.Kind kind(ItemStack stack) {
        var kind = Blueprints.Kind.byId(stack.getOrDefault(SinguloComponents.CONSTRUCTION_KIND.get(), ""));
        return kind == null ? Blueprints.Kind.COOLING_TOWER : kind;
    }

    @Nullable
    public static RecordedStructure recording(ItemStack stack) {
        return RECORDED.equals(stack.get(SinguloComponents.CONSTRUCTION_KIND.get()))
                ? stack.get(SinguloComponents.CONSTRUCTION_RECORD.get()) : null;
    }

    public static int turns(ItemStack stack) {
        return Math.floorMod(HoloProjectorItem.sizeIndex(stack), 4);
    }

    public static int size(ItemStack stack, Blueprints.Kind kind) {
        var exact = stack.get(SinguloComponents.CONSTRUCTION_SIZE.get());
        if (exact != null && kind.validSize(exact) && kind.id().equals(stack.get(SinguloComponents.CONSTRUCTION_KIND.get()))) {
            return exact;
        }
        return HoloProjectorItem.size(stack, kind);
    }

    /** 以前の選択肢と合う場合は従来と同じデータにする。中間の寸法からは次のプリセットへ進める。 */
    static void design(ItemStack stack, Blueprints.Kind kind, int size) {
        if (!kind.validSize(size)) throw new IllegalArgumentException("Invalid blueprint size for " + kind);
        int[] presets = kind.sizes();
        int index = 0;
        while (index + 1 < presets.length && presets[index + 1] <= size) index++;
        stack.set(SinguloComponents.CONSTRUCTION_KIND.get(), kind.id());
        stack.remove(SinguloComponents.CONSTRUCTION_TRANSFORM.get());
        stack.set(SinguloComponents.HOLO_SIZE.get(), index);
        if (presets[index] == size) stack.remove(SinguloComponents.CONSTRUCTION_SIZE.get());
        else stack.set(SinguloComponents.CONSTRUCTION_SIZE.get(), size);
    }

    public static Component description(ItemStack stack) {
        var recorded = recording(stack);
        if (recorded != null) return Component.translatable(TIP + "recorded",
                recorded.width(), recorded.height(), recorded.depth());
        var kind = kind(stack);
        return Component.translatable("multiblock.singulo." + kind.id()).append(" · " + size(stack, kind));
    }

    private static void select(Player player, ItemStack stack, Blueprints.Kind kind) {
        if (player.level().isClientSide || player.isSpectator()) return;
        int index = player.isShiftKeyDown() && kind(stack) == kind
                ? Math.floorMod(HoloProjectorItem.sizeIndex(stack) + 1, kind.sizes().length) : 0;
        design(stack, kind, kind.sizes()[index]);
        player.displayClientMessage(description(stack), true);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (level.isClientSide || player.isSpectator()) return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        if (stack.has(SinguloComponents.CONSTRUCTION_CORNER.get())) {
            if (player.isShiftKeyDown()) {
                clearCorner(stack);
                player.displayClientMessage(Component.translatable(MESSAGE + "cancel_corner"), true);
            } else player.displayClientMessage(selectionHint(stack), true);
            return InteractionResultHolder.consume(stack);
        }
        var kind = kind(stack);
        var kinds = Blueprints.Kind.values();
        if (recording(stack) != null) {
            if (player.isShiftKeyDown()) {
                int next = (turns(stack) + 1) % 4;
                stack.set(SinguloComponents.HOLO_SIZE.get(), next);
                player.displayClientMessage(Component.translatable(MESSAGE + "rotate", 90 * next), true);
            } else select(player, stack, kinds[0]);
        } else if (!player.isShiftKeyDown() && kind.ordinal() == kinds.length - 1
                && stack.has(SinguloComponents.CONSTRUCTION_RECORD.get())) {
            showRecording(stack);
            player.displayClientMessage(description(stack), true);
        } else select(player, stack, player.isShiftKeyDown() ? kind : kinds[(kind.ordinal() + 1) % kinds.length]);
        return InteractionResultHolder.consume(stack);
    }

    private static void clearCorner(ItemStack stack) {
        stack.remove(SinguloComponents.CONSTRUCTION_CORNER.get());
        stack.remove(SinguloComponents.CONSTRUCTION_END.get());
        stack.remove(SinguloComponents.CONSTRUCTION_BACK.get());
    }

    private static Component selectionHint(ItemStack stack) {
        return Component.translatable(TIP + (stack.has(SinguloComponents.CONSTRUCTION_END.get()) ? "scan_hint" : "select_hint"));
    }

    private static void showRecording(ItemStack stack) {
        stack.set(SinguloComponents.CONSTRUCTION_KIND.get(), RECORDED);
        stack.remove(SinguloComponents.CONSTRUCTION_TRANSFORM.get());
        stack.remove(SinguloComponents.CONSTRUCTION_SIZE.get());
        stack.set(SinguloComponents.HOLO_SIZE.get(), 0);
    }

    static void mark(ServerLevel level, Player player, ItemStack stack, BlockPos pos) {
        var first = stack.get(SinguloComponents.CONSTRUCTION_CORNER.get());
        if (first == null) {
            stack.remove(SinguloComponents.CONSTRUCTION_END.get());
            stack.set(SinguloComponents.CONSTRUCTION_CORNER.get(), GlobalPos.of(level.dimension(), pos.immutable()));
            stack.set(SinguloComponents.CONSTRUCTION_BACK.get(), player.getDirection());
            player.displayClientMessage(Component.translatable(MESSAGE + "corner", pos.getX(), pos.getY(), pos.getZ()), true);
            return;
        }
        if (!level.dimension().equals(first.dimension())) {
            player.displayClientMessage(Component.translatable(MESSAGE + "dimension").withStyle(ChatFormatting.RED), true);
            return;
        }
        try {
            RecordedStructure.validateBounds(first.pos(), pos);
            stack.set(SinguloComponents.CONSTRUCTION_END.get(), GlobalPos.of(level.dimension(), pos.immutable()));
            var span = first.pos().subtract(pos);
            player.displayClientMessage(Component.translatable(MESSAGE + "selected", Math.abs(span.getX()) + 1,
                    Math.abs(span.getY()) + 1, Math.abs(span.getZ()) + 1).withStyle(ChatFormatting.AQUA), true);
        } catch (RecordedStructure.Invalid error) {
            reportError(level, player, error);
        }
    }

    static void complete(Player player, ItemStack stack, RecordedStructure data) {
        stack.set(SinguloComponents.CONSTRUCTION_RECORD.get(), data);
        clearCorner(stack);
        showRecording(stack);
        player.displayClientMessage(Component.translatable(MESSAGE + "captured",
                data.width(), data.height(), data.depth(), data.blocks().size()).withStyle(ChatFormatting.AQUA), true);
    }

    static void reportError(ServerLevel level, Player player, RecordedStructure.Invalid error) {
        var at = error.pos() == null ? player.blockPosition() : error.pos();
        var message = switch (error.reason()) {
            case "unsupported" -> Component.translatable(MESSAGE + "unsupported",
                    level.getBlockState(at).getBlock().getName(), at.getX(), at.getY(), at.getZ());
            case "unloaded" -> Component.translatable(MESSAGE + "unloaded", at.getX(), at.getY(), at.getZ());
            case "large" -> Component.translatable(MESSAGE + "large", RecordedStructure.MAX_SIDE);
            case "data_limit" -> Component.translatable(MESSAGE + "data_limit");
            default -> Component.translatable(MESSAGE + "empty");
        };
        player.displayClientMessage(message.withStyle(ChatFormatting.RED), true);
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        var level = context.getLevel();
        var state = level.getBlockState(context.getClickedPos());
        // 主手の設計図は従来どおり投影・画面操作に使える。逆手に移したときだけ装置も角として選ぶ。
        boolean device = state.getBlock() instanceof ConstructionScannerBlock || state.getBlock() instanceof ConstructionStationBlock;
        if (context.isSecondaryUseActive() && context.getPlayer() != null
                && (!device || context.getHand() == InteractionHand.OFF_HAND && context.getPlayer().getMainHandItem().isEmpty())) {
            if (level instanceof ServerLevel server && !context.getPlayer().isSpectator()) {
                mark(server, context.getPlayer(), stack, context.getClickedPos());
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (state.getBlock() instanceof ConstructionScannerBlock) {
            if (level instanceof ServerLevel server && context.getPlayer() != null
                    && server.getBlockEntity(context.getClickedPos()) instanceof ConstructionScannerBlockEntity scanner) {
                if (context.isSecondaryUseActive() || scanner.busy() || !stack.has(SinguloComponents.CONSTRUCTION_END.get())) {
                    scanner.open(context.getPlayer());
                } else scanner.start(server, context.getPlayer(), context.getHand());
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        var kind = Blueprints.kindOf(state.getBlock());
        if (kind != null && context.getPlayer() != null) {
            ConstructionScannerMenu.openController(context.getPlayer(), context.getClickedPos(), context.getHand(), kind);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (state.getBlock() instanceof ConstructionStationBlock && context.isSecondaryUseActive()) {
            if (level.isClientSide) {
                int offset = level.getBlockEntity(context.getClickedPos()) instanceof ConstructionStationBlockEntity station
                        ? station.offset() : 0;
                io.github.genichimaruo.singulo.client.HologramRenderer.preview(context.getClickedPos(), stack, offset, false);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(description(stack).copy().withStyle(ChatFormatting.AQUA));
        var saved = recording(stack);
        if (saved != null) {
            tooltip.add(Component.translatable(TIP + "record_info", saved.blocks().size(), turns(stack) * 90).withStyle(ChatFormatting.GRAY));
        } else if (BlueprintEdit.turns(stack) != 0) {
            tooltip.add(Component.literal(BlueprintEdit.turns(stack) * 90 + "°").withStyle(ChatFormatting.GRAY));
        }
        if (BlueprintEdit.mirrored(stack)) tooltip.add(Component.translatable("gui.singulo.construction.mirror").withStyle(ChatFormatting.GRAY));
        var first = stack.get(SinguloComponents.CONSTRUCTION_CORNER.get());
        if (first != null) {
            tooltip.add(Component.translatable(MESSAGE + "corner", first.pos().getX(), first.pos().getY(), first.pos().getZ())
                    .withStyle(ChatFormatting.YELLOW));
            tooltip.add(selectionHint(stack).copy().withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable(TIP + (saved != null ? "rotate_hint" : "hint")).withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable(TIP + "controller_hint").withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable(TIP + "record_hint").withStyle(ChatFormatting.GRAY));
        }
        if (flag.isAdvanced() || first != null) {
            tooltip.add(Component.translatable(TIP + "endpoint_hint").withStyle(ChatFormatting.GRAY));
        }
    }
}
