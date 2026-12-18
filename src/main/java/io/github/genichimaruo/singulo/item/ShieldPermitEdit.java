package io.github.genichimaruo.singulo.item;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.item.ShieldPermitItem.Member;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 画面で選んだ人とコピー先だけを受け取り、名前もコピーの内容もサーバーで確定する。 */
public record ShieldPermitEdit(int slot, long fingerprint, List<UUID> members, int copySlot,
                               long copyFingerprint) implements CustomPacketPayload {
    public static final int MAX_MEMBERS = 2048;
    public static final Type<ShieldPermitEdit> TYPE = new Type<>(Singulo.id("shield_permit_edit"));
    public static final StreamCodec<FriendlyByteBuf, ShieldPermitEdit> STREAM_CODEC =
            StreamCodec.ofMember(ShieldPermitEdit::encode, ShieldPermitEdit::decode);

    @Override public Type<ShieldPermitEdit> type() { return TYPE; }

    private void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(slot);
        buf.writeLong(fingerprint);
        buf.writeCollection(members, (out, id) -> out.writeUUID(id));
        buf.writeVarInt(copySlot);
        buf.writeLong(copyFingerprint);
    }

    private static ShieldPermitEdit decode(FriendlyByteBuf buf) {
        return new ShieldPermitEdit(buf.readVarInt(), buf.readLong(),
                buf.readCollection(FriendlyByteBuf.limitValue(ArrayList<UUID>::new, MAX_MEMBERS), in -> in.readUUID()),
                buf.readVarInt(), buf.readLong());
    }

    public static void handle(ShieldPermitEdit edit, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            boolean ok = edit.apply(player);
            String key = !ok ? "rejected" : edit.copySlot == -1 ? "saved" : "copied";
            player.sendOverlayMessage(Component.translatable("item.singulo.shield_permit." + key, edit.members.size()));
        });
    }

    public boolean apply(ServerPlayer player) {
        if (player.isSpectator() || !player.isAlive() || player.containerMenu != player.inventoryMenu
                || slot != player.getInventory().getSelectedSlot() && slot != Inventory.SLOT_OFFHAND
                || members.size() > MAX_MEMBERS || !members.contains(player.getUUID())) return false;
        ItemStack source = ShieldPermitItem.slot(player, slot);
        if (source.isEmpty() || ShieldPermitItem.fingerprint(source) != fingerprint) return false;
        ItemStack copy = ShieldPermitItem.slot(player, copySlot);
        if (copySlot != -1 && (copy.isEmpty() || copy == source || !ShieldPermitItem.members(copy).isEmpty()
                || ShieldPermitItem.fingerprint(copy) != copyFingerprint)) return false;

        var known = new HashMap<UUID, Member>();
        for (Member member : ShieldPermitItem.members(source)) known.put(member.id(), member);
        var seen = new HashSet<UUID>();
        var list = new ArrayList<Member>();
        for (UUID id : members) {
            if (!seen.add(id)) return false;
            var online = player.level().getServer().getPlayerList().getPlayer(id);
            // オフラインの登録者も残せる。新規登録はオンラインのプレイヤーに限る。
            Member member = online == null ? known.get(id) : new Member(id, online.getGameProfile().name());
            if (member == null) return false;
            list.add(member);
        }
        ShieldPermitItem.write(source, list);
        if (!copy.isEmpty()) ShieldPermitItem.write(copy, list);
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
        return true;
    }
}
