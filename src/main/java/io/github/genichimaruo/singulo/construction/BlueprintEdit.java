package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** 編集する内容だけを送る。設計図・原本・複製先はいずれもサーバーの現物を使う。 */
public record BlueprintEdit(int containerId, int action, String name) {
    public static final int RENAME = 0, COPY = 1, ROTATE = 2, MIRROR = 3, NAME_LIMIT = 32;
    private static final int FLIPPED = 4;
    public static void encode(BlueprintEdit edit, FriendlyByteBuf buf) {
        buf.writeVarInt(edit.containerId());
        buf.writeVarInt(edit.action());
        buf.writeUtf(edit.name(), NAME_LIMIT);
    }

    public static BlueprintEdit decode(FriendlyByteBuf buf) {
        return new BlueprintEdit(buf.readVarInt(), buf.readVarInt(), buf.readUtf(NAME_LIMIT));
    }

    public static void handle(BlueprintEdit edit, NetworkEvent.Context context) {
        var player = context.getSender();
        if (player != null && !player.isSpectator() && player.containerMenu instanceof ConstructionMenu menu
                && menu.containerId == edit.containerId && menu.stillValid(player)) {
            menu.edit(player, edit.action, edit.name);
        }
    }

    public static int turns(ItemStack card) {
        return ConstructionBlueprintItem.recording(card) != null ? ConstructionBlueprintItem.turns(card)
                : SinguloComponents.getOrDefault(card, SinguloComponents.CONSTRUCTION_TRANSFORM.get(), 0) & 3;
    }

    public static boolean canMirror(ItemStack card) {
        // 固定形状の機械は左右で部材指定が異なる場合があり、裏返した形では形成できない。
        return ConstructionBlueprintItem.recording(card) != null
                || ConstructionBlueprintItem.kind(card) == Blueprints.Kind.PARTICLE_ACCELERATOR;
    }

    public static boolean mirrored(ItemStack card) {
        return canMirror(card) && (SinguloComponents.getOrDefault(card, SinguloComponents.CONSTRUCTION_TRANSFORM.get(), 0) & FLIPPED) != 0;
    }

    /** 反転はステーションから見た左右。図面の座標系で先に反転するので、既存の回転を逆にする。 */
    static ItemStack transform(ItemStack card, boolean flip) {
        var changed = card.copy();
        if (ConstructionBlueprintItem.isBlank(card)) return changed;
        int turns = Math.floorMod(flip ? -turns(card) : turns(card) + 1, 4);
        int transform = flip != mirrored(card) ? FLIPPED : 0;
        if (ConstructionBlueprintItem.recording(card) != null) SinguloComponents.set(changed, SinguloComponents.HOLO_SIZE.get(), turns);
        else transform |= turns;
        if (transform == 0) SinguloComponents.remove(changed, SinguloComponents.CONSTRUCTION_TRANSFORM.get());
        else SinguloComponents.set(changed, SinguloComponents.CONSTRUCTION_TRANSFORM.get(), transform);
        return changed;
    }

    public static int blankSlot(Inventory inventory) {
        for (int i = 0; i < inventory.items.size(); i++) {
            var card = inventory.getItem(i);
            if (card.is(SinguloItems.CONSTRUCTION_BLUEPRINT.get()) && card.getCount() == 1
                    && card.getTag() == null) return i;
        }
        return -1;
    }

    /** 座標選択の途中経過や、設計図に関係しない追加データを複製しない。 */
    static ItemStack duplicate(ItemStack original) {
        var copy = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        if (original.hasCustomHoverName()) copy.setHoverName(original.getHoverName());
        transfer(original, copy, SinguloComponents.CONSTRUCTION_KIND.get());
        transfer(original, copy, SinguloComponents.CONSTRUCTION_SIZE.get());
        transfer(original, copy, SinguloComponents.HOLO_SIZE.get());
        transfer(original, copy, SinguloComponents.CONSTRUCTION_TRANSFORM.get());
        transfer(original, copy, SinguloComponents.CONSTRUCTION_RECORD.get());
        return copy;
    }

    private static <T> void transfer(ItemStack source, ItemStack dest, SinguloComponents.Key<T> type) {
        T value = SinguloComponents.get(source, type);
        if (value != null) SinguloComponents.set(dest, type, value);
    }
}
