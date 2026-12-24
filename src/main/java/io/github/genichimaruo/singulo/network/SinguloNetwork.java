package io.github.genichimaruo.singulo.network;

import io.github.genichimaruo.singulo.camera.CameraPreviewPayload;
import io.github.genichimaruo.singulo.camera.CameraAccess;
import io.github.genichimaruo.singulo.camera.CameraPermitGrant;
import io.github.genichimaruo.singulo.camera.SplitMonitorPayload;
import io.github.genichimaruo.singulo.camera.CameraSettingsPayload;
import io.github.genichimaruo.singulo.construction.BlueprintEdit;
import io.github.genichimaruo.singulo.construction.ConstructionRoster;
import io.github.genichimaruo.singulo.item.ShieldPermitEdit;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** 通信の登録。 */
public final class SinguloNetwork {
    private SinguloNetwork() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        // The assembler menu indices and synchronized machine recipe format changed with the manual board.
        r.versioned("2").playToServer(MachineRecipeTransferPayload.TYPE, MachineRecipeTransferPayload.STREAM_CODEC, MachineRecipeTransferPayload::handle);
        r.playToServer(ToggleAreaPayload.TYPE, ToggleAreaPayload.STREAM_CODEC, ToggleAreaPayload::handle);
        r.playToServer(GlassesHeightPayload.TYPE, GlassesHeightPayload.STREAM_CODEC, GlassesHeightPayload::handle);
        r.playToServer(GlassesModePayload.TYPE, GlassesModePayload.STREAM_CODEC, GlassesModePayload::handle);
        r.playToClient(RecordsPayload.TYPE, RecordsPayload.STREAM_CODEC, RecordsPayload::handle);
        r.playToClient(SecretRecipesPayload.TYPE, SecretRecipesPayload.STREAM_CODEC, SecretRecipesPayload::handle);
        r.playToClient(GalaxyPayload.TYPE, GalaxyPayload.STREAM_CODEC, GalaxyPayload::handle);
        r.playToClient(RaidLogPayload.TYPE, RaidLogPayload.STREAM_CODEC, RaidLogPayload::handle);
        r.playToClient(RaidNoticePayload.TYPE, RaidNoticePayload.STREAM_CODEC, RaidNoticePayload::handle);
        r.playToClient(ProgramWatchPayload.TYPE, ProgramWatchPayload.STREAM_CODEC, ProgramWatchPayload::handle);
        r.versioned("2").playToClient(MonitorPayload.TYPE, MonitorPayload.STREAM_CODEC, MonitorPayload::handle);
        r.playToServer(MonitorRequestPayload.TYPE, MonitorRequestPayload.STREAM_CODEC, MonitorRequestPayload::handle);
        r.playToClient(EndingPayload.TYPE, EndingPayload.STREAM_CODEC, EndingPayload::handle);
        r.playToClient(ScanPayload.TYPE, ScanPayload.STREAM_CODEC, ScanPayload::handle);
        r.playToServer(SideConfigPayload.TYPE, SideConfigPayload.STREAM_CODEC, SideConfigPayload::handle);
        r.playToServer(ManipulatorInputPayload.TYPE, ManipulatorInputPayload.STREAM_CODEC, ManipulatorInputPayload::handle);
        r.playToServer(RenameAndroidPayload.TYPE, RenameAndroidPayload.STREAM_CODEC, RenameAndroidPayload::handle);
        r.playToServer(HoloSignPayload.TYPE, HoloSignPayload.STREAM_CODEC, HoloSignPayload::handle);
        r.playToServer(CameraSettingsPayload.TYPE, CameraSettingsPayload.STREAM_CODEC, CameraSettingsPayload::handle);
        r.playToServer(CameraPreviewPayload.TYPE, CameraPreviewPayload.STREAM_CODEC, CameraPreviewPayload::handle);
        r.playToServer(ShieldPermitEdit.TYPE, ShieldPermitEdit.STREAM_CODEC, ShieldPermitEdit::handle);
        r.versioned("2").playToServer(CameraAccess.TYPE, CameraAccess.STREAM_CODEC, CameraAccess::handle);
        r.playToClient(CameraPermitGrant.TYPE, CameraPermitGrant.STREAM_CODEC, CameraPermitGrant::handle);
        r.playToServer(SplitMonitorPayload.TYPE, SplitMonitorPayload.STREAM_CODEC, SplitMonitorPayload::handle);
        r.playToServer(io.github.genichimaruo.singulo.android.work.WorkConsoleActionPayload.TYPE, io.github.genichimaruo.singulo.android.work.WorkConsoleActionPayload.STREAM_CODEC,
                io.github.genichimaruo.singulo.android.work.WorkConsoleActionPayload::handle);
        r.playToClient(io.github.genichimaruo.singulo.android.work.WorkConsoleViewPayload.TYPE, io.github.genichimaruo.singulo.android.work.WorkConsoleViewPayload.STREAM_CODEC,
                io.github.genichimaruo.singulo.android.work.WorkConsoleViewPayload::handle);
        r.playToClient(ConstructionRoster.TYPE, ConstructionRoster.STREAM_CODEC, ConstructionRoster::handle);
        r.playToServer(ConstructionRoster.Pick.TYPE, ConstructionRoster.Pick.STREAM_CODEC, ConstructionRoster.Pick::handle);
        r.playToServer(BlueprintEdit.TYPE, BlueprintEdit.STREAM_CODEC, BlueprintEdit::handle);
        r.playToServer(SaveProgramPayload.TYPE, SaveProgramPayload.STREAM_CODEC, SaveProgramPayload::handle);
    }
}
