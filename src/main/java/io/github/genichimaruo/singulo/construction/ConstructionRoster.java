package io.github.genichimaruo.singulo.construction;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.network.NetworkEvent;

public record ConstructionRoster(int containerId, boolean automatic, List<Worker> workers,
                                 int page, int pages, List<Material> materials) {
    public static final int PAGE_SIZE = 6;
    private static final int MAX_SYNC_WORKERS = 4096;

    public record Material(int item, int required, int available, int missing, int installed) {}
    public record Worker(UUID id, Component name, int accent, boolean selected, boolean assigned, int action) {}

    public static void encode(ConstructionRoster view, FriendlyByteBuf buf) {
        buf.writeVarInt(view.containerId).writeBoolean(view.automatic);
        int count = Math.min(view.workers.size(), MAX_SYNC_WORKERS);
        buf.writeVarInt(count);
        for (int i = 0; i < count; ++i) {
            var worker = view.workers.get(i);
            buf.writeUUID(worker.id).writeComponent(worker.name).writeInt(worker.accent)
                    .writeBoolean(worker.selected).writeBoolean(worker.assigned);
            buf.writeVarInt(worker.action);
        }
        buf.writeVarInt(view.page).writeVarInt(view.pages);
        int items = Math.min(view.materials.size(), PAGE_SIZE);
        buf.writeVarInt(items);
        for (int i = 0; i < items; ++i) {
            var item = view.materials.get(i);
            buf.writeVarInt(item.item).writeVarInt(item.required).writeVarInt(item.available)
                    .writeVarInt(item.missing).writeVarInt(item.installed);
        }
    }

    public static ConstructionRoster decode(FriendlyByteBuf buf) {
        int menu = buf.readVarInt();
        boolean automatic = buf.readBoolean();
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_SYNC_WORKERS) throw new IllegalArgumentException("Invalid construction roster size");
        List<Worker> workers = new ArrayList<>(count);
        for (int i = 0; i < count; ++i) {
            workers.add(new Worker(buf.readUUID(), buf.readComponent(), buf.readInt(), buf.readBoolean(), buf.readBoolean(), buf.readVarInt()));
        }
        int page = buf.readVarInt(), pages = buf.readVarInt(), items = buf.readVarInt();
        if (items < 0 || items > PAGE_SIZE) throw new IllegalArgumentException("Invalid construction materials page length");
        List<Material> materials = new ArrayList<>(items);
        for (int i = 0; i < items; ++i) {
            materials.add(new Material(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));
        }
        return new ConstructionRoster(menu, automatic, workers, page, pages, materials);
    }

    public static void handle(ConstructionRoster view) {
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> {
                    var player = net.minecraft.client.Minecraft.getInstance().player;
                    if (player != null && player.containerMenu instanceof ConstructionMenu menu
                            && menu.containerId == view.containerId) menu.receive(view);
                });
    }

    public record Pick(int containerId, UUID id) {
        public static void encode(Pick pick, FriendlyByteBuf buf) {
            buf.writeVarInt(pick.containerId).writeUUID(pick.id);
        }

        public static Pick decode(FriendlyByteBuf buf) {
            return new Pick(buf.readVarInt(), buf.readUUID());
        }

        public static void handle(Pick pick, NetworkEvent.Context context) {
            var player = context.getSender();
            if (player != null && !player.isSpectator() && player.containerMenu instanceof ConstructionMenu menu
                    && menu.containerId == pick.containerId && menu.stillValid(player)) menu.pick(player, pick.id);
        }
    }
}
