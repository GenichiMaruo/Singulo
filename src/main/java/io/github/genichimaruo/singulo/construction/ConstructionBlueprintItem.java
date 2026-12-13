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

/** 設計図台で機械を登録するか、スキャナーで建物を記録する。範囲の選択だけでは白紙のまま。 */
public class ConstructionBlueprintItem extends SinguloItem {
    private static final String RECORDED = "recorded";
    private static final String BLANK = "item.singulo.empty_construction_blueprint";
    private static final String MESSAGE = "message.singulo.construction.";
    private static final String TIP = "tooltip.singulo.construction.";
    public ConstructionBlueprintItem(Properties properties) {
        super(properties.stacksTo(1), 3, false);
    }

    @Nullable
    public static Blueprints.Kind kind(ItemStack stack) {
        var id = SinguloComponents.get(stack, SinguloComponents.CONSTRUCTION_KIND.get());
        return id == null ? null : Blueprints.Kind.byId(id);
    }

    @Nullable
    public static RecordedStructure recording(ItemStack stack) {
        return RECORDED.equals(SinguloComponents.get(stack, SinguloComponents.CONSTRUCTION_KIND.get()))
                ? SinguloComponents.get(stack, SinguloComponents.CONSTRUCTION_RECORD.get()) : null;
    }

    public static boolean isBlank(ItemStack stack) {
        return recording(stack) == null && kind(stack) == null;
    }

    @Override
    public Component getName(ItemStack stack) {
        return isBlank(stack) ? Component.translatable(BLANK) : super.getName(stack);
    }

    public static int turns(ItemStack stack) {
        // 機械を選択中の HOLO_SIZE は寸法番号。以前の建築を復元する時は回転なしで始める。
        return recording(stack) == null ? 0 : Math.floorMod(HoloProjectorItem.sizeIndex(stack), 4);
    }

    public static int size(ItemStack stack, Blueprints.Kind kind) {
        var exact = SinguloComponents.get(stack, SinguloComponents.CONSTRUCTION_SIZE.get());
        if (exact != null && kind.validSize(exact) && kind.id().equals(SinguloComponents.get(stack, SinguloComponents.CONSTRUCTION_KIND.get()))) {
            return exact;
        }
        return HoloProjectorItem.size(stack, kind);
    }

    /** 旧形式との互換性のため、プリセットと一致しない寸法だけを別途保存する。 */
    static void design(ItemStack stack, Blueprints.Kind kind, int size) {
        if (!kind.validSize(size)) throw new IllegalArgumentException("Invalid blueprint size for " + kind);
        int[] presets = kind.sizes();
        int index = 0;
        while (index + 1 < presets.length && presets[index + 1] <= size) index++;
        SinguloComponents.set(stack, SinguloComponents.CONSTRUCTION_KIND.get(), kind.id());
        SinguloComponents.remove(stack, SinguloComponents.CONSTRUCTION_TRANSFORM.get());
        SinguloComponents.set(stack, SinguloComponents.HOLO_SIZE.get(), index);
        if (presets[index] == size) SinguloComponents.remove(stack, SinguloComponents.CONSTRUCTION_SIZE.get());
        else SinguloComponents.set(stack, SinguloComponents.CONSTRUCTION_SIZE.get(), size);
    }

    public static Component description(ItemStack stack) {
        var recorded = recording(stack);
        if (recorded != null) return Component.translatable(TIP + "recorded",
                recorded.width(), recorded.height(), recorded.depth());
        var kind = kind(stack);
        if (kind == null) return Component.translatable(BLANK);
        return Component.translatable("multiblock.singulo." + kind.id()).append(" · " + size(stack, kind));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (level.isClientSide || player.isSpectator()) return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        if ((SinguloComponents.get(stack, SinguloComponents.CONSTRUCTION_CORNER.get()) != null)) {
            if (player.isShiftKeyDown()) {
                clearCorner(stack);
                player.displayClientMessage(Component.translatable(MESSAGE + "cancel_corner"), true);
            } else player.displayClientMessage(selectionHint(stack), true);
            return InteractionResultHolder.consume(stack);
        }
        if (!player.isShiftKeyDown() && kind(stack) != null && (SinguloComponents.get(stack, SinguloComponents.CONSTRUCTION_RECORD.get()) != null)) {
            // 以前にスキャンした建物を残したまま機械を登録した場合だけ、その記録に戻せる。
            showRecording(stack);
            player.displayClientMessage(description(stack), true);
        } else if (player.isShiftKeyDown() && recording(stack) != null) {
            int next = (turns(stack) + 1) % 4;
            SinguloComponents.set(stack, SinguloComponents.HOLO_SIZE.get(), next);
            player.displayClientMessage(Component.translatable(MESSAGE + "rotate", 90 * next), true);
        } else {
            player.displayClientMessage(isBlank(stack) ? Component.translatable(TIP + "controller_hint") : description(stack), true);
        }
        return InteractionResultHolder.consume(stack);
    }

    private static void clearCorner(ItemStack stack) {
        SinguloComponents.remove(stack, SinguloComponents.CONSTRUCTION_CORNER.get());
        SinguloComponents.remove(stack, SinguloComponents.CONSTRUCTION_END.get());
        SinguloComponents.remove(stack, SinguloComponents.CONSTRUCTION_BACK.get());
    }

    private static Component selectionHint(ItemStack stack) {
        return Component.translatable(TIP + ((SinguloComponents.get(stack, SinguloComponents.CONSTRUCTION_END.get()) != null) ? "scan_hint" : "select_hint"));
    }

    private static void showRecording(ItemStack stack) {
        SinguloComponents.set(stack, SinguloComponents.CONSTRUCTION_KIND.get(), RECORDED);
        SinguloComponents.remove(stack, SinguloComponents.CONSTRUCTION_TRANSFORM.get());
        SinguloComponents.remove(stack, SinguloComponents.CONSTRUCTION_SIZE.get());
        SinguloComponents.set(stack, SinguloComponents.HOLO_SIZE.get(), 0);
    }

    static void mark(ServerLevel level, Player player, ItemStack stack, BlockPos pos) {
        var first = SinguloComponents.get(stack, SinguloComponents.CONSTRUCTION_CORNER.get());
        if (first == null) {
            SinguloComponents.remove(stack, SinguloComponents.CONSTRUCTION_END.get());
            SinguloComponents.set(stack, SinguloComponents.CONSTRUCTION_CORNER.get(), GlobalPos.of(level.dimension(), pos.immutable()));
            SinguloComponents.set(stack, SinguloComponents.CONSTRUCTION_BACK.get(), player.getDirection());
            player.displayClientMessage(Component.translatable(MESSAGE + "corner", pos.getX(), pos.getY(), pos.getZ()), true);
            return;
        }
        if (!level.dimension().equals(first.dimension())) {
            player.displayClientMessage(Component.translatable(MESSAGE + "dimension").withStyle(ChatFormatting.RED), true);
            return;
        }
        try {
            RecordedStructure.validateBounds(first.pos(), pos);
            SinguloComponents.set(stack, SinguloComponents.CONSTRUCTION_END.get(), GlobalPos.of(level.dimension(), pos.immutable()));
            var span = first.pos().subtract(pos);
            player.displayClientMessage(Component.translatable(MESSAGE + "selected", Math.abs(span.getX()) + 1,
                    Math.abs(span.getY()) + 1, Math.abs(span.getZ()) + 1).withStyle(ChatFormatting.AQUA), true);
        } catch (RecordedStructure.Invalid error) {
            reportError(level, player, error);
        }
    }

    static void complete(Player player, ItemStack stack, RecordedStructure data) {
        SinguloComponents.set(stack, SinguloComponents.CONSTRUCTION_RECORD.get(), data);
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
        boolean writer = state.getBlock() instanceof ConstructionScannerBlock || state.getBlock() instanceof BlueprintTableBlock;
        boolean device = writer || state.getBlock() instanceof ConstructionStationBlock;
        if (context.isSecondaryUseActive() && context.getPlayer() != null
                && (!device || context.getHand() == InteractionHand.OFF_HAND && context.getPlayer().getMainHandItem().isEmpty())) {
            if (level instanceof ServerLevel server && !context.getPlayer().isSpectator()) {
                mark(server, context.getPlayer(), stack, context.getClickedPos());
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (writer) {
            if (level instanceof ServerLevel server && context.getPlayer() != null) {
                var blockEntity = server.getBlockEntity(context.getClickedPos());
                if (blockEntity instanceof ConstructionScannerBlockEntity scanner) scanner.open(context.getPlayer());
                else if (blockEntity instanceof BlueprintTableBlockEntity table) table.open(context.getPlayer());
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (state.getBlock() instanceof ConstructionStationBlock && context.isSecondaryUseActive()) {
            if (isBlank(stack)) {
                if (!level.isClientSide && context.getPlayer() != null) {
                    context.getPlayer().displayClientMessage(Component.translatable(TIP + "controller_hint"), true);
                }
            } else if (level.isClientSide) {
                int offset = level.getBlockEntity(context.getClickedPos()) instanceof ConstructionStationBlockEntity station
                        ? station.offset() : 0;
                io.github.genichimaruo.singulo.client.HologramRenderer.preview(context.getClickedPos(), stack, offset, false);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        boolean blank = isBlank(stack);
        if (!blank) tooltip.add(description(stack).copy().withStyle(ChatFormatting.AQUA));
        var saved = recording(stack);
        if (saved != null) {
            tooltip.add(Component.translatable(TIP + "record_info", saved.blocks().size(), turns(stack) * 90).withStyle(ChatFormatting.GRAY));
        } else if (!blank && BlueprintEdit.turns(stack) != 0) {
            tooltip.add(Component.literal(BlueprintEdit.turns(stack) * 90 + "°").withStyle(ChatFormatting.GRAY));
        }
        if (BlueprintEdit.mirrored(stack)) tooltip.add(Component.translatable("gui.singulo.construction.mirror").withStyle(ChatFormatting.GRAY));
        var first = SinguloComponents.get(stack, SinguloComponents.CONSTRUCTION_CORNER.get());
        if (first != null) {
            tooltip.add(Component.translatable(MESSAGE + "corner", first.pos().getX(), first.pos().getY(), first.pos().getZ())
                    .withStyle(ChatFormatting.YELLOW));
            tooltip.add(selectionHint(stack).copy().withStyle(ChatFormatting.GRAY));
        } else {
            if (!blank) {
                tooltip.add(Component.translatable(TIP + (saved != null ? "rotate_hint" : "hint")).withStyle(ChatFormatting.GRAY));
                if (saved == null && (SinguloComponents.get(stack, SinguloComponents.CONSTRUCTION_RECORD.get()) != null)) {
                    tooltip.add(Component.translatable(TIP + "restore_hint").withStyle(ChatFormatting.GRAY));
                }
            }
            tooltip.add(Component.translatable(TIP + "controller_hint").withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable(TIP + "record_hint").withStyle(ChatFormatting.GRAY));
        }
        if (flag.isAdvanced() || first != null) {
            tooltip.add(Component.translatable(TIP + "endpoint_hint").withStyle(ChatFormatting.GRAY));
        }
    }
}
