package io.github.genichimaruo.singulo.fabric.probe;

import io.github.genichimaruo.singulo.fabric.ClientPumpProbe;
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

/** Test-only: prove that the real client can render a title screen, not that a world or menu works. */
public final class ClientLaunchProbe implements ClientModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger(ClientLaunchProbe.class);
    private static final String SCREENSHOT = "singulo-title.png";
    private int stableTicks;
    private boolean requested;

    @Override public void onInitializeClient() {
        if (Boolean.getBoolean("singulo.fabric.probePump")) {
            var probe = new ClientPumpProbe();
            ClientTickEvents.END_CLIENT_TICK.register(probe::tick);
            return;
        }
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (!(client.screen instanceof TitleScreen) || client.getOverlay() != null) {
                stableTicks = 0;
                return;
            }
            if (++stableTicks < 40) return;
            Path image = client.gameDirectory.toPath().resolve("screenshots").resolve(SCREENSHOT);
            if (!requested) {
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
                client.stop();
            } catch (IOException incomplete) {
                // A permanently invalid file fails the bounded CI run.
            }
        });
    }
}
