package io.github.genichimaruo.singulo.fabric.probe;

import io.github.genichimaruo.singulo.fabric.ClientAcceleratorProbe;
import io.github.genichimaruo.singulo.fabric.ClientAndroidStationProbe;
import io.github.genichimaruo.singulo.fabric.ClientCameraControllerProbe;
import io.github.genichimaruo.singulo.fabric.ClientFoodPrinterProbe;
import io.github.genichimaruo.singulo.fabric.ClientPumpProbe;
import io.github.genichimaruo.singulo.fabric.ClientRuinProbe;
import io.github.genichimaruo.singulo.client.BladeModel;
import io.github.genichimaruo.singulo.client.DirectionalCaptureProbe;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Isolated launch and title proof, followed by the accelerator smoke in the default probe only. */
public final class ClientLaunchProbe implements ClientModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger(ClientLaunchProbe.class);
    private static final String SCREENSHOT = "singulo-title.png";
    private int stableTicks;
    private boolean requested;
    private boolean titleVerified;

    @Override public void onInitializeClient() {
        if (Boolean.getBoolean("singulo.fabric.probeHandbook")) {
            var probe = new ClientHandbookProbe();
            ClientTickEvents.END_CLIENT_TICK.register(probe::tick);
            return;
        }
        if (Boolean.getBoolean("singulo.fabric.probeDirectionalCapture")) {
            var probe = new DirectionalCaptureProbe();
            ClientTickEvents.END_CLIENT_TICK.register(probe::tick);
            return;
        }
        if (Boolean.getBoolean("singulo.fabric.probeCameraController")) {
            var probe = new ClientCameraControllerProbe();
            ClientTickEvents.END_CLIENT_TICK.register(probe::tick);
            return;
        }
        if (Boolean.getBoolean("singulo.fabric.probeAndroidStation")) {
            var probe = new ClientAndroidStationProbe();
            ClientTickEvents.END_CLIENT_TICK.register(probe::tick);
            return;
        }
        if (Boolean.getBoolean("singulo.fabric.probeFoodPrinter")) {
            var probe = new ClientFoodPrinterProbe();
            ClientTickEvents.END_CLIENT_TICK.register(probe::tick);
            return;
        }
        if (Boolean.getBoolean("singulo.fabric.probePump")) {
            var probe = new ClientPumpProbe();
            ClientTickEvents.END_CLIENT_TICK.register(probe::tick);
            return;
        }
        if (Boolean.getBoolean("singulo.fabric.probeRuin")) {
            var probe = new ClientRuinProbe();
            ClientTickEvents.END_CLIENT_TICK.register(probe::tick);
            return;
        }
        var accelerator = Boolean.getBoolean("singulo.fabric.probeAccelerator") ? new ClientAcceleratorProbe() : null;
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (titleVerified) {
                if (accelerator != null) accelerator.tick(client);
                return;
            }
            if (!(client.screen instanceof TitleScreen) || client.getOverlay() != null) {
                stableTicks = 0;
                return;
            }
            if (++stableTicks < 40) return;
            Path image = client.gameDirectory.toPath().resolve("screenshots").resolve(SCREENSHOT);
            if (!requested) {
                var root = client.getEntityModels().bakeLayer(BladeModel.LAYER);
                var model = new BladeModel<>(root);
                var blade = model.root().getChild("hips").getChild("torso").getChild("arm_r").getChild("forearm_r").getChild("blade");
                if (!blade.hasChild("blade_tip") || root.getAllParts().count() < 30)
                    throw new IllegalStateException("Blade's original body layer did not bake completely");
                LOG.info("SINGULO_FABRIC_BLADE_MESH_OK {} parts", root.getAllParts().count());
                var saber = client.getEntityModels().bakeLayer(BladeModel.SABER_LAYER);
                var whip = client.getEntityModels().bakeLayer(BladeModel.WHIP_LAYER);
                var hilt = saber.getChild("hips").getChild("torso").getChild("arm_r").getChild("forearm_r").getChild("hilt");
                var handle = whip.getChild("hips").getChild("torso").getChild("arm_r").getChild("forearm_r").getChild("whip_handle");
                var whipHair = whip.getChild("hips").getChild("torso").getChild("head").getChild("ponytail");
                if (!hilt.hasChild("guard") || handle.getInitialPose().y != 4.2F || whipHair.getInitialPose().x >= 0)
                    throw new IllegalStateException("Original ruin Android variant parts did not bake");
                LOG.info("SINGULO_FABRIC_RUIN_MESHES_OK Saber {} Whip {}", saber.getAllParts().count(), whip.getAllParts().count());
                try {
                    Files.deleteIfExists(image);
                } catch (IOException e) {
                    throw new IllegalStateException("Could not clean the isolated probe output", e);
                }
                requested = true;
                Screenshot.grab(client.gameDirectory, SCREENSHOT, client.getMainRenderTarget(),
                        status -> LOG.info("Screenshot: {}", status.getString()));
                return;
            }
            if (!Files.isRegularFile(image)) return;
            try {
                // Screenshot I/O is asynchronous, so an incomplete file is not evidence.
                var frame = ImageIO.read(image.toFile());
                if (frame == null || frame.getWidth() < 640 || frame.getHeight() < 360) return;
                LOG.info("SINGULO_FABRIC_CLIENT_TITLE_OK {}x{}", frame.getWidth(), frame.getHeight());
                titleVerified = true;
                if (accelerator == null) client.stop();
                else accelerator.begin(client);
            } catch (IOException incomplete) {
                // A permanently invalid file fails the bounded CI run.
            }
        });
    }
}
