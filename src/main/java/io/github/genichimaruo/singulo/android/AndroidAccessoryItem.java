package io.github.genichimaruo.singulo.android;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;


/**
 * アンドロイドの装飾。装備のページのとなりの「装飾」のページで、頭・顔・首/背中・腰・手・服の6つの枠に1つずつ着ける。戦い・作業には影響しない。
 * 染料と一緒に作業台で染められる（革の防具と同じ。タグ minecraft:dyeable）。手に持つ物は、待機している間だけ持つ。
 */
public class AndroidAccessoryItem extends Item implements net.minecraft.world.item.DyeableLeatherItem {
    /**
     * 着ける所（装飾の枠の番号。持ち物の中の位置は {@link RuinAndroid#decorSlot}）。0.17 までの3枠（頭・背中/腰・手）の番号は変えず、
     * 顔と腰、服（1.0.0。制服の上に着る・着替える）をうしろに足した。
     */
    public static final int HEAD = 0, BACK = 1, HAND = 2, FACE = 3, WAIST = 4, OUTFIT = 5, PARTS = 6;

    private final int part;
    private final String style;
    private final int defaultColor;

    public AndroidAccessoryItem(Properties properties, int part, String style, int defaultColor) {
        super(properties.stacksTo(1));
        this.part = part;
        this.style = style;
        this.defaultColor = defaultColor;
    }

    public int part() {
        return part;
    }

    /** 見た目の種類（描き方を決める名前。リボン、ベレー帽 など）。 */
    public String style() {
        return style;
    }

    /** 染めた色（染めていなければ、もとの色）。 */
    public int color(ItemStack stack) {
        return (hasCustomColor(stack) ? getColor(stack) : defaultColor) & 0xFFFFFF;
    }

    /** ティーカップは右クリックで、受け皿にのったカップのブロックとして置ける（染めた色のまま）。 */
    @Override
    public net.minecraft.world.InteractionResult useOn(net.minecraft.world.item.context.UseOnContext context) {
        if (!"teacup".equals(style)) {
            return super.useOn(context);
        }
        net.minecraft.world.item.context.BlockPlaceContext place = new net.minecraft.world.item.context.BlockPlaceContext(context);
        if (!place.canPlace()) {
            return net.minecraft.world.InteractionResult.FAIL;
        }
        net.minecraft.world.level.Level level = context.getLevel();
        net.minecraft.core.BlockPos pos = place.getClickedPos();
        net.minecraft.world.level.block.Block block = io.github.genichimaruo.singulo.registry.SinguloBlocks.TEACUP.get();
        net.minecraft.world.level.block.state.BlockState state = block.getStateForPlacement(place);
        if (state == null || !state.canSurvive(level, pos)) {
            return net.minecraft.world.InteractionResult.FAIL;
        }
        if (!level.isClientSide) {
            level.setBlock(pos, state, net.minecraft.world.level.block.Block.UPDATE_ALL_IMMEDIATE);
            ItemStack stack = context.getItemInHand();
            if (level.getBlockEntity(pos) instanceof TeacupBlockEntity cup) {
                cup.setColor(color(stack));
            }
            var sound = state.getSoundType(level, pos, context.getPlayer());
            level.playSound(null, pos, sound.getPlaceSound(), net.minecraft.sounds.SoundSource.BLOCKS,
                    (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
            if (context.getPlayer() == null || !context.getPlayer().getAbilities().instabuild) stack.shrink(1);
        }
        return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> consumer) {
        consumer.accept(new net.minecraftforge.client.extensions.common.IClientItemExtensions() {
            @Override
            public net.minecraft.client.model.HumanoidModel.ArmPose getArmPose(net.minecraft.world.entity.LivingEntity entity,
                    net.minecraft.world.InteractionHand hand, ItemStack stack) {
                return "umbrella".equals(style) ? io.github.genichimaruo.singulo.client.UmbrellaArmPose.UMBRELLA : null;
            }
        });
    }

    public static boolean isAccessory(ItemStack stack, int part) {
        return stack.getItem() instanceof AndroidAccessoryItem a && a.part == part;
    }

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.level.Level context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.singulo.android_accessory." + part).withStyle(ChatFormatting.GRAY));
    }
}
