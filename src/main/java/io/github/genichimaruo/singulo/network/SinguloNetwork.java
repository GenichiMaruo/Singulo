package io.github.genichimaruo.singulo.network;

import io.github.genichimaruo.singulo.construction.BlueprintEdit;
import io.github.genichimaruo.singulo.construction.ConstructionRoster;
import io.github.genichimaruo.singulo.Singulo;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Versioned Forge 1.20.1 channel; handlers execute on the game thread. */
public final class SinguloNetwork {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(Singulo.id("main"),
            () -> "12", "12"::equals, "12"::equals);
    public static void register() {
        // For these messages, consumerMainThread supplies the only handoff to the game thread.
        CHANNEL.messageBuilder(BlueprintEdit.class, 21, NetworkDirection.PLAY_TO_SERVER)
                .encoder(BlueprintEdit::encode).decoder(BlueprintEdit::decode)
                .consumerMainThread((p, c) -> BlueprintEdit.handle(p, c.get())).add();
        CHANNEL.messageBuilder(ConstructionRoster.Pick.class, 22, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ConstructionRoster.Pick::encode).decoder(ConstructionRoster.Pick::decode)
                .consumerMainThread((p, c) -> ConstructionRoster.Pick.handle(p, c.get())).add();
        CHANNEL.messageBuilder(ConstructionRoster.class, 23, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ConstructionRoster::encode).decoder(ConstructionRoster::decode)
                .consumerMainThread((p, c) -> ConstructionRoster.handle(p)).add();
        CHANNEL.messageBuilder(GlassesModePayload.class, 16, NetworkDirection.PLAY_TO_SERVER)
                .encoder(GlassesModePayload::encode).decoder(GlassesModePayload::decode)
                .consumerMainThread((p, c) -> GlassesModePayload.handle(p, c.get())).add();
        CHANNEL.messageBuilder(HoloSignPayload.class, 17, NetworkDirection.PLAY_TO_SERVER)
                .encoder(HoloSignPayload::encode).decoder(HoloSignPayload::decode)
                .consumerMainThread((p, c) -> HoloSignPayload.handle(p, c.get())).add();
        CHANNEL.messageBuilder(RaidLogPayload.class, 18, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(RaidLogPayload::encode).decoder(RaidLogPayload::decode)
                .consumerMainThread((p, c) -> RaidLogPayload.handle(p)).add();
        CHANNEL.messageBuilder(RaidNoticePayload.class, 20, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(RaidNoticePayload::encode).decoder(RaidNoticePayload::decode)
                .consumerMainThread((p, c) -> RaidNoticePayload.handle(p)).add();
        CHANNEL.messageBuilder(ProgramWatchPayload.class, 19, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ProgramWatchPayload::encode).decoder(ProgramWatchPayload::decode)
                .consumerMainThread((p, c) -> ProgramWatchPayload.handle(p)).add();
        CHANNEL.messageBuilder(SaveProgramPayload.class, 15, NetworkDirection.PLAY_TO_SERVER)
                .encoder(SaveProgramPayload::encode).decoder(SaveProgramPayload::decode)
                .consumerMainThread((p, c) -> SaveProgramPayload.handle(p, c.get())).add();
        CHANNEL.messageBuilder(MonitorPayload.class, 13, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(MonitorPayload::encode).decoder(MonitorPayload::decode)
                .consumerMainThread((p,c) -> MonitorPayload.handle(p,c.get())).add();
        CHANNEL.messageBuilder(MonitorRequestPayload.class, 14, NetworkDirection.PLAY_TO_SERVER)
                .encoder(MonitorRequestPayload::encode).decoder(MonitorRequestPayload::decode)
                .consumerMainThread((p,c) -> MonitorRequestPayload.handle(p,c.get())).add();
        CHANNEL.messageBuilder(LegacyMenuButtonPayload.class, 12, NetworkDirection.PLAY_TO_SERVER)
                .encoder(LegacyMenuButtonPayload::encode).decoder(LegacyMenuButtonPayload::decode)
                .consumerMainThread((p, c) -> LegacyMenuButtonPayload.handle(p, c.get())).add();
        CHANNEL.messageBuilder(MachineRecipeTransferPayload.class, 11, NetworkDirection.PLAY_TO_SERVER)
                .encoder(MachineRecipeTransferPayload::encode).decoder(MachineRecipeTransferPayload::decode)
                .consumerMainThread((p,c) -> MachineRecipeTransferPayload.handle(p,c.get())).add();
        CHANNEL.messageBuilder(ToggleAreaPayload.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ToggleAreaPayload::encode).decoder(ToggleAreaPayload::decode)
                .consumerMainThread((p, c) -> ToggleAreaPayload.handle(p, c.get())).add();
        CHANNEL.messageBuilder(RecordsPayload.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(RecordsPayload::encode).decoder(RecordsPayload::decode)
                .consumerMainThread((p, c) -> RecordsPayload.handle(p, c.get())).add();
        CHANNEL.messageBuilder(ScanPayload.class, 2, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ScanPayload::encode).decoder(ScanPayload::decode)
                .consumerMainThread((p, c) -> ScanPayload.handle(p, c.get())).add();
        CHANNEL.messageBuilder(SideConfigPayload.class, 3, NetworkDirection.PLAY_TO_SERVER)
                .encoder(SideConfigPayload::encode).decoder(SideConfigPayload::decode)
                .consumerMainThread((p, c) -> SideConfigPayload.handle(p, c.get())).add();
        CHANNEL.messageBuilder(ManipulatorInputPayload.class, 4, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ManipulatorInputPayload::encode).decoder(ManipulatorInputPayload::decode)
                .consumerMainThread((p, c) -> ManipulatorInputPayload.handle(p, c.get())).add();
        CHANNEL.messageBuilder(GalaxyPayload.class, 5, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(GalaxyPayload::encode).decoder(GalaxyPayload::decode)
                .consumerMainThread((p, c) -> GalaxyPayload.handle(p, c.get())).add();
        CHANNEL.messageBuilder(EndingPayload.class, 6, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(EndingPayload::encode).decoder(EndingPayload::decode)
                .consumerMainThread((p, c) -> EndingPayload.handle(p, c.get())).add();
        CHANNEL.messageBuilder(RenameAndroidPayload.class, 7, NetworkDirection.PLAY_TO_SERVER)
                .encoder(RenameAndroidPayload::encode).decoder(RenameAndroidPayload::decode)
                .consumerMainThread((p, c) -> RenameAndroidPayload.handle(p, c.get())).add();
        CHANNEL.messageBuilder(io.github.genichimaruo.singulo.android.work.WorkConsoleActionPayload.class, 8, NetworkDirection.PLAY_TO_SERVER)
                .encoder(io.github.genichimaruo.singulo.android.work.WorkConsoleActionPayload::encode).decoder(io.github.genichimaruo.singulo.android.work.WorkConsoleActionPayload::decode)
                .consumerMainThread((p, c) -> io.github.genichimaruo.singulo.android.work.WorkConsoleActionPayload.handle(p, c.get())).add();
        CHANNEL.messageBuilder(io.github.genichimaruo.singulo.android.work.WorkConsoleViewPayload.class, 9, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(io.github.genichimaruo.singulo.android.work.WorkConsoleViewPayload::encode).decoder(io.github.genichimaruo.singulo.android.work.WorkConsoleViewPayload::decode)
                .consumerMainThread((p, c) -> io.github.genichimaruo.singulo.android.work.WorkConsoleViewPayload.handle(p, c.get())).add();
        CHANNEL.messageBuilder(GlassesHeightPayload.class, 10, NetworkDirection.PLAY_TO_SERVER)
                .encoder(GlassesHeightPayload::encode).decoder(GlassesHeightPayload::decode)
                .consumerMainThread((p, c) -> GlassesHeightPayload.handle(p, c.get())).add();
    }
    public static void sendToServer(Object packet) { CHANNEL.sendToServer(packet); }
    public static void sendToPlayer(ServerPlayer player, Object packet) {
        if (player.connection != null && player.connection.connection.channel() != null)
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
    public static void sendToAllPlayers(Object packet) {
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server != null) for (ServerPlayer player : server.getPlayerList().getPlayers()) sendToPlayer(player, packet);
    }
    private SinguloNetwork() {}
}
