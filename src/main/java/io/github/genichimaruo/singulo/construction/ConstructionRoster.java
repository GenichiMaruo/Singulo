package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.Singulo;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 作業員の一覧は名前と個体IDをまとめて同期する。行が入れ替わっても選択は同じ個体に届く。 */
public record ConstructionRoster(int containerId, boolean automatic, List<Worker> workers,
                                 int page, int pages, List<Material> materials) implements CustomPacketPayload {
    public static final int PAGE_SIZE = 6;

    /** 数量はスタック数ではなく、設置に使う現物の個数。開いているページだけを送信する。 */
    public record Material(int item, int required, int available, int missing, int installed) {
        static final StreamCodec<RegistryFriendlyByteBuf, Material> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Material::item, ByteBufCodecs.VAR_INT, Material::required,
                ByteBufCodecs.VAR_INT, Material::available, ByteBufCodecs.VAR_INT, Material::missing,
                ByteBufCodecs.VAR_INT, Material::installed, Material::new);
    }
    private static final StreamCodec<RegistryFriendlyByteBuf, UUID> ID = StreamCodec.of(
            (buf, id) -> buf.writeUUID(id), buf -> buf.readUUID());

    public record Worker(UUID id, Component name, int accent, boolean selected, boolean assigned, int action) {
        static final StreamCodec<RegistryFriendlyByteBuf, Worker> CODEC = StreamCodec.composite(
                ID, Worker::id, ComponentSerialization.TRUSTED_STREAM_CODEC, Worker::name,
                ByteBufCodecs.INT, Worker::accent, ByteBufCodecs.BOOL, Worker::selected, ByteBufCodecs.BOOL, Worker::assigned,
                ByteBufCodecs.VAR_INT, Worker::action, Worker::new);
    }

    public static final Type<ConstructionRoster> TYPE = new Type<>(Singulo.id("construction_roster"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ConstructionRoster> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ConstructionRoster::containerId, ByteBufCodecs.BOOL, ConstructionRoster::automatic,
            Worker.CODEC.apply(ByteBufCodecs.list()), ConstructionRoster::workers,
            ByteBufCodecs.VAR_INT, ConstructionRoster::page, ByteBufCodecs.VAR_INT, ConstructionRoster::pages,
            Material.CODEC.apply(ByteBufCodecs.list(PAGE_SIZE)), ConstructionRoster::materials, ConstructionRoster::new);

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ConstructionRoster view, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player().containerMenu instanceof ConstructionMenu menu && menu.containerId == view.containerId) {
                menu.receive(view);
            }
        });
    }

    public record Pick(int containerId, UUID id) implements CustomPacketPayload {
        public static final Type<Pick> TYPE = new Type<>(Singulo.id("construction_pick"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Pick> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Pick::containerId, ID, Pick::id, Pick::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

        public static void handle(Pick pick, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (context.player().containerMenu instanceof ConstructionMenu menu && menu.containerId == pick.containerId) {
                    menu.pick(context.player(), pick.id);
                }
            });
        }
    }
}
