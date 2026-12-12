package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 編集する内容だけを送る。設計図・原本・複製先はいずれもサーバーの現物を使う。 */
public record BlueprintEdit(int containerId, int action, String name) implements CustomPacketPayload {
    public static final int RENAME = 0, COPY = 1, ROTATE = 2, MIRROR = 3, NAME_LIMIT = 32;
    private static final int FLIPPED = 4;
    public static final Type<BlueprintEdit> TYPE = new Type<>(Singulo.id("construction_edit"));
    public static final StreamCodec<ByteBuf, BlueprintEdit> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BlueprintEdit::containerId, ByteBufCodecs.VAR_INT, BlueprintEdit::action,
            ByteBufCodecs.stringUtf8(NAME_LIMIT), BlueprintEdit::name, BlueprintEdit::new);

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(BlueprintEdit edit, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player().containerMenu instanceof ConstructionMenu menu && menu.containerId == edit.containerId) {
                menu.edit(context.player(), edit.action, edit.name);
            }
        });
    }

    public static int turns(ItemStack card) {
        return ConstructionBlueprintItem.recording(card) != null ? ConstructionBlueprintItem.turns(card)
                : card.getOrDefault(SinguloComponents.CONSTRUCTION_TRANSFORM.get(), 0) & 3;
    }

    public static boolean canMirror(ItemStack card) {
        // 固定形状の機械は左右で部材指定が異なる場合があり、裏返した形では形成できない。
        return ConstructionBlueprintItem.recording(card) != null
                || ConstructionBlueprintItem.kind(card) == Blueprints.Kind.PARTICLE_ACCELERATOR;
    }

    public static boolean mirrored(ItemStack card) {
        return canMirror(card) && (card.getOrDefault(SinguloComponents.CONSTRUCTION_TRANSFORM.get(), 0) & FLIPPED) != 0;
    }

    /** 反転はステーションから見た左右。図面の座標系で先に反転するので、既存の回転を逆にする。 */
    static ItemStack transform(ItemStack card, boolean flip) {
        var changed = card.copy();
        int turns = Math.floorMod(flip ? -turns(card) : turns(card) + 1, 4);
        int transform = flip != mirrored(card) ? FLIPPED : 0;
        if (ConstructionBlueprintItem.recording(card) != null) changed.set(SinguloComponents.HOLO_SIZE.get(), turns);
        else transform |= turns;
        if (transform == 0) changed.remove(SinguloComponents.CONSTRUCTION_TRANSFORM.get());
        else changed.set(SinguloComponents.CONSTRUCTION_TRANSFORM.get(), transform);
        return changed;
    }

    public static int blankSlot(Inventory inventory) {
        for (int i = 0; i < inventory.items.size(); i++) {
            var card = inventory.getItem(i);
            if (card.is(SinguloItems.CONSTRUCTION_BLUEPRINT.get()) && card.getCount() == 1
                    && card.getComponentsPatch().isEmpty()) return i;
        }
        return -1;
    }

    /** 座標選択の途中経過や、設計図に関係しない追加データを複製しない。 */
    static ItemStack duplicate(ItemStack original) {
        var copy = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        transfer(original, copy, DataComponents.CUSTOM_NAME);
        // 無記入の設計図も既定の冷却塔として使える。複製後は再び白紙として上書きされないよう種類を明記する。
        copy.set(SinguloComponents.CONSTRUCTION_KIND.get(),
                original.getOrDefault(SinguloComponents.CONSTRUCTION_KIND.get(), ConstructionBlueprintItem.kind(original).id()));
        transfer(original, copy, SinguloComponents.CONSTRUCTION_SIZE.get());
        transfer(original, copy, SinguloComponents.HOLO_SIZE.get());
        transfer(original, copy, SinguloComponents.CONSTRUCTION_TRANSFORM.get());
        transfer(original, copy, SinguloComponents.CONSTRUCTION_RECORD.get());
        return copy;
    }

    private static <T> void transfer(ItemStack source, ItemStack dest, DataComponentType<T> type) {
        T value = source.get(type);
        if (value != null) dest.set(type, value);
    }
}
