package io.github.genichimaruo.singulo.android.work;

import java.util.List;
import org.jspecify.annotations.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * 作業位置カード。未記録のカードは64枚まで重なる。
 * <ul>
 * <li>ブロックをシフト右クリック: その位置（次元・座標・ブロックの種類）を記録する。重なっていれば1枚だけ分けて記録し、記録したカードは重ならない。</li>
 * <li>何もない所でシフト右クリック: 記録を消して、未記録のカードに戻す。</li>
 * </ul>
 * レシピ棚の行の左に置くと、その行のレシピを作る場所になる。作業指令台を記録したカードで資材口・納品口・レシピ棚を
 * 右クリックすると、その指令台につなぐ（もう一度で外す）。
 */
public class WorkLocationCardItem extends io.github.genichimaruo.singulo.compat.LegacyItem {
    private static final String KEY = "work_location";

    public WorkLocationCardItem(Properties properties) {
        super(properties.stacksTo(64));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player != null && !player.isSecondaryUseActive()
                && context.getLevel().getBlockEntity(context.getClickedPos()) instanceof io.github.genichimaruo.singulo.api.android.AndroidWorkEndpoint) {
            if (context.getLevel() instanceof net.minecraft.server.level.ServerLevel server) {
                BlockPos console = pos(context.getItemInHand());
                if (console == null || !sameDimension(context.getItemInHand(), server)) return InteractionResult.PASS;
                var result = io.github.genichimaruo.singulo.api.android.AndroidWorkEndpoints.link(
                        server, console, player.getUUID(), context.getClickedPos());
                player.sendOverlayMessage(Component.translatable("message.singulo.work_link.endpoint_result", result.name()));
            }
            return io.github.genichimaruo.singulo.compat.Interactions.sidedSuccess(context.getLevel().isClientSide());
        }
        if (player == null || !player.isSecondaryUseActive()) {
            return InteractionResult.PASS;
        }
        Level level = context.getLevel();
        if (!level.isClientSide()) {
            BlockPos pos = context.getClickedPos();
            Block block = level.getBlockState(pos).getBlock();
            ItemStack held = context.getItemInHand();
            ItemStack card = held.getCount() > 1 ? held.split(1) : held;
            record(card, level, pos, block);
            if (card != held && !player.getInventory().add(card)) {
                player.drop(card, false);
            }
            player.sendOverlayMessage(Component.translatable("message.singulo.work_location.recorded",
                    block.getName(), pos.getX(), pos.getY(), pos.getZ()));
            level.playSound(null, pos, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, net.minecraft.sounds.SoundSource.PLAYERS, 0.6F, 1.6F);
        }
        return io.github.genichimaruo.singulo.compat.Interactions.sidedSuccess(level.isClientSide());
    }

    /** 何もない所でシフト右クリック: 記録を消す。 */
    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        var custom = stack.get(DataComponents.CUSTOM_DATA);
        if (!player.isSecondaryUseActive() || custom == null || !custom.contains(KEY)) {
            return io.github.genichimaruo.singulo.compat.Interactions.pass(stack);
        }
        if (!level.isClientSide()) {
            clear(stack);
            player.sendOverlayMessage(Component.translatable("message.singulo.work_location.cleared"));
        }
        return io.github.genichimaruo.singulo.compat.Interactions.sidedSuccess(stack, level.isClientSide());
    }

    /** 記録する（記録したカードは重ならない）。 */
    public static void record(ItemStack card, Level level, BlockPos pos, Block block) {
        CompoundTag t = new CompoundTag();
        t.putLong("pos", pos.asLong());
        t.putString("dim", level.dimension().identifier().toString());
        t.putString("block", BuiltInRegistries.BLOCK.getKey(block).toString());
        CustomData.update(DataComponents.CUSTOM_DATA, card, tag -> tag.put(KEY, t));
        card.set(DataComponents.MAX_STACK_SIZE, 1);
    }

    /** 記録を消して、未記録のカード（64枚まで重なる）に戻す。 */
    public static void clear(ItemStack card) {
        CustomData.update(DataComponents.CUSTOM_DATA, card, tag -> tag.remove(KEY));
        CustomData data = card.get(DataComponents.CUSTOM_DATA);
        if (data != null && data.isEmpty()) {
            card.remove(DataComponents.CUSTOM_DATA);
        }
        // 「重ならない」を外す（取り除くのではなく元の値に戻す。取り除くと、新しいカードと違う物になって重ならない）
        card.set(DataComponents.MAX_STACK_SIZE, card.getItem().getDefaultMaxStackSize());
    }

    @Nullable
    private static CompoundTag data(ItemStack card) {
        CustomData data = card.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(KEY)) return null;
        CompoundTag location = data.copyTag().getCompoundOrEmpty(KEY);
        // 欠けた座標を getLong の既定値 0（原点）として使わない。
        return location.contains("pos") ? location : null;
    }

    /** 記録した位置（記録がなければ null）。 */
    @Nullable
    public static BlockPos pos(ItemStack card) {
        CompoundTag t = data(card);
        return t == null ? null : BlockPos.of(t.getLongOr("pos", 0L));
    }

    /** 記録した位置が、この次元のものか。 */
    public static boolean sameDimension(ItemStack card, Level level) {
        CompoundTag t = data(card);
        return t != null && t.getStringOr("dim", "").equals(level.dimension().identifier().toString());
    }

    /** 記録したブロックの種類（記録がなければ空気）。 */
    public static Block block(ItemStack card) {
        CompoundTag t = data(card);
        if (t == null) {
            return Blocks.AIR;
        }
        Identifier id = Identifier.tryParse(t.getStringOr("block", ""));
        return id == null ? Blocks.AIR : BuiltInRegistries.BLOCK.getValue(id);
    }

    public static boolean isCard(ItemStack stack) {
        return stack.getItem() instanceof WorkLocationCardItem;
    }

    /** 記録したワールドを開かずに次元と座標を読み取る。 */
    public static java.util.Optional<net.minecraft.core.GlobalPos> recordedLocation(ItemStack card) {
        CompoundTag t = isCard(card) ? data(card) : null;
        if (t == null || !(t.get("pos") instanceof net.minecraft.nbt.LongTag)) return java.util.Optional.empty();
        var id = Identifier.tryParse(t.getStringOr("dim", ""));
        if (id == null || id.getPath().isEmpty()) return java.util.Optional.empty();
        var dimension = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, id);
        return java.util.Optional.of(net.minecraft.core.GlobalPos.of(dimension, BlockPos.of(t.getLongOr("pos", 0L))));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        BlockPos pos = pos(stack);
        if (pos == null) {
            tooltip.add(Component.translatable("tooltip.singulo.work_location.empty").withStyle(ChatFormatting.GRAY));
            return;
        }
        tooltip.add(Component.translatable("tooltip.singulo.work_location.block", block(stack).getName(), pos.getX(), pos.getY(), pos.getZ())
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.singulo.work_location.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
