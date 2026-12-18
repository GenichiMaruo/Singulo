package io.github.genichimaruo.singulo.item;

import com.google.common.hash.Hashing;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

/**
 * シールド許可証。イベントホライズン・シールド発生塔の許可証スロットに入れると、守りの中で設置・破壊・物の取り出しができるのは
 * 登録された人だけになる（放射冠だけは誰でも壊せる）。
 * 右クリックで名簿の編集画面を開く。保存するまでは元の名簿を変更しない。
 */
public class ShieldPermitItem extends SinguloItem {
    private static final String KEY = "permit_members";
    private static final int SHOWN = 8;

    public record Member(UUID id, String name) {}

    public ShieldPermitItem(Properties properties, int stage) {
        super(properties.stacksTo(1), stage, false);
    }

    /** 登録された人。 */
    public static List<Member> members(ItemStack stack) {
        List<Member> out = new ArrayList<>();
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return out;
        }
        ListTag list = data.copyTag().getListOrEmpty(KEY);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompoundOrEmpty(i);
            if (t.read("id", net.minecraft.core.UUIDUtil.CODEC).isPresent()) {
                out.add(new Member(t.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(), t.getStringOr("name", "")));
            }
        }
        return out;
    }

    /** この人が登録されているか。 */
    public static boolean allows(ItemStack stack, Player player) {
        UUID id = player.getUUID();
        for (Member m : members(stack)) {
            if (m.id().equals(id)) {
                return true;
            }
        }
        return false;
    }

    /** 通常の持ち物とオフハンドだけを選べる。防具や開いているチェストの番号は受け付けない。 */
    public static ItemStack slot(Player player, int index) {
        if (index < 0 || index >= Inventory.INVENTORY_SIZE && index != Inventory.SLOT_OFFHAND) return ItemStack.EMPTY;
        ItemStack stack = player.getInventory().getItem(index);
        return stack.getCount() == 1 && stack.getItem() instanceof ShieldPermitItem ? stack : ItemStack.EMPTY;
    }

    /** 選択後に別の名簿・別名の許可証に入れ替わった場合は、再選択まで保存しない。 */
    public static long fingerprint(ItemStack stack) {
        var hash = Hashing.sha256().newHasher();
        var name = stack.get(DataComponents.CUSTOM_NAME);
        if (name != null) hash.putUnencodedChars(name.getString());
        for (Member member : members(stack)) {
            hash.putLong(member.id().getMostSignificantBits()).putLong(member.id().getLeastSignificantBits());
            hash.putInt(member.name().length()).putUnencodedChars(member.name());
        }
        return hash.hash().asLong();
    }

    static void write(ItemStack stack, List<Member> members) {
        ListTag list = new ListTag();
        for (Member m : members) {
            CompoundTag t = new CompoundTag();
            t.store("id", net.minecraft.core.UUIDUtil.CODEC, m.id());
            t.putString("name", m.name());
            list.add(t);
        }
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.put(KEY, list));
    }

    /** 登録する（もう入っていれば名前だけ新しくする）。新しく入ったら true。 */
    public static boolean add(ItemStack stack, Player player) {
        List<Member> members = members(stack);
        String name = player.getGameProfile().name();
        for (int i = 0; i < members.size(); i++) {
            if (members.get(i).id().equals(player.getUUID())) {
                members.set(i, new Member(player.getUUID(), name));
                write(stack, members);
                return false;
            }
        }
        members.add(new Member(player.getUUID(), name));
        write(stack, members);
        return true;
    }

    @Override
    public boolean doesSneakBypassUse(ItemStack stack, net.minecraft.world.level.LevelReader level,
                                      net.minecraft.core.BlockPos pos, Player player) {
        return player.getMainHandItem().isEmpty()
                && level.getBlockEntity(pos) instanceof io.github.genichimaruo.singulo.camera.CameraSettingsBlockEntity;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide() && !player.isSpectator()) {
            io.github.genichimaruo.singulo.client.ShieldPermitScreen.open(hand, null);
        }
        return io.github.genichimaruo.singulo.compat.Interactions.sidedSuccess(player.getItemInHand(hand), level.isClientSide());
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (!(target instanceof Player other)) return InteractionResult.PASS;
        if (player.level().isClientSide() && !player.isSpectator()) {
            io.github.genichimaruo.singulo.client.ShieldPermitScreen.open(hand, other);
        }
        return io.github.genichimaruo.singulo.compat.Interactions.sidedSuccess(player.level().isClientSide());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        List<Member> members = members(stack);
        if (members.isEmpty()) {
            tooltip.add(Component.translatable("item.singulo.shield_permit.empty").withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable("item.singulo.shield_permit.members", members.size()).withStyle(ChatFormatting.AQUA));
            for (int i = 0; i < Math.min(SHOWN, members.size()); i++) {
                tooltip.add(Component.literal(" ・" + members.get(i).name()).withStyle(ChatFormatting.WHITE));
            }
            if (members.size() > SHOWN) {
                tooltip.add(Component.translatable("item.singulo.shield_permit.more", members.size() - SHOWN).withStyle(ChatFormatting.GRAY));
            }
        }
        tooltip.add(Component.translatable("item.singulo.shield_permit.hint").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.singulo.shield_permit.copy_hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
