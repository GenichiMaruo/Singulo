package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.cable.CableBlock;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.TickEvent;
import org.lwjgl.opengl.GL11;

/** ワールドの状態を変えず、BlockRenderDispatcher が描く静的部分を、同じ光源・縮尺で比較する開発用の画面。 */
@EventBusSubscriber(modid = "singulo", value = Dist.CLIENT)
public final class BlockAtlas extends Screen {
    private static final int TILE = 112, PER_PAGE = 16;
    private static final int[] YAW = {180, 215, 305, 0, 35, 125};
    private static final int[] PITCH = {0, 30, -32, 0, 30, -32};
    private final List<BlockState> rows = new ArrayList<>();
    private final Path output;
    private int page;

    BlockAtlas(Path output) throws IOException {
        super(Component.literal("Singulo block atlas"));
        this.output = output;
        Files.createDirectories(output);
        var only = System.getProperty("singulo.atlasIds", "");
        var selected = only.isBlank() ? Set.of() : Set.of(only.split(","));
        var ids = BuiltInRegistries.BLOCK.keySet().stream()
                .filter(id -> id.getNamespace().equals(Singulo.MODID) && (selected.isEmpty() || selected.contains(id.getPath())))
                .sorted(Comparator.comparing(id -> id.getPath())).toList();
        if (ids.isEmpty() || (!selected.isEmpty() && ids.size() != selected.size())) throw new IllegalStateException("Unknown atlas block");
        var inventory = new StringBuilder("page\tslot\tid\tname\tstate\tdefault\tshape\n");
        for (var id : ids) {
            var block = BuiltInRegistries.BLOCK.get(id);
            var initial = block.defaultBlockState();
            var states = new ArrayList<>(block.getStateDefinition().getPossibleStates());
            states.remove(initial);
            states.addFirst(initial);
            for (var state : states) {
                // 水面は別パス。直線の向きは接続から算出するので、設置で生じない組合せは除く。
                if (state != initial && (state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)
                        || state.hasProperty(CableBlock.STRAIGHT) && CableBlock.withStraight(state) != state)) continue;
                String desc = state.toString();
                int bracket = desc.indexOf('[');
                String props = bracket < 0 ? "" : desc.substring(bracket + 1, desc.length() - 1);
                inventory.append(rows.size() / PER_PAGE).append('\t').append(rows.size() % PER_PAGE).append('\t')
                        .append(id.getPath()).append('\t').append(block.getName().getString()).append('\t')
                        .append(props).append('\t').append(state == initial).append('\t').append(state.getRenderShape()).append('\n');
                rows.add(state);
            }
        }
        Files.writeString(output.resolve("states.tsv"), inventory);
        Singulo.LOGGER.info("BLOCK_ATLAS start blocks={} states={} pages={}", ids.size(), rows.size(), io.github.genichimaruo.singulo.compat.Legacy.ceilDiv(rows.size(), PER_PAGE));
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) throws IOException {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        // 自動作成した GameTest ワールドのコピーに限り、初回のバックアップ確認を進める。
        if (mc.screen instanceof BackupConfirmScreen && Files.isRegularFile(mc.gameDirectory.toPath().resolve(".block-atlas-copy"))) {
            for (var child : mc.screen.children()) {
                if (child instanceof Button button && button.isActive() && button.getMessage().getContents() instanceof TranslatableContents label
                        && label.getKey().equals("selectWorld.backupJoinSkipButton")) {
                    button.onPress();
                    return;
                }
            }
        }
        if (Boolean.getBoolean("singulo.worldStage")) return;
        if (mc.level != null && mc.player != null && mc.getOverlay() == null && mc.screen == null) {
            mc.setScreen(new BlockAtlas(Path.of(System.getProperty("singulo.atlasOutput"))));
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (page * PER_PAGE >= rows.size()) return;
        if (width != TILE * 12 || height != TILE * 8 || minecraft.getWindow().getGuiScale() != 1) {
            throw new IllegalStateException("Expected 1344x896, GUI scale 1. Got " + width + "x" + height);
        }
        g.flush();
        RenderSystem.clearColor(0.10588F, 0.1451F, 0.2F, 1);
        RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.enableDepthTest();
        Lighting.setupFor3DItems();
        var pose = g.pose();
        for (int i = 0; i < PER_PAGE && page * PER_PAGE + i < rows.size(); i++) {
            BlockState state = rows.get(page * PER_PAGE + i);
            for (int view = 0; view < YAW.length; view++) {
                pose.pushPose();
                pose.translate((i % 2 * 6 + view + 0.5) * TILE, (i / 2 + 0.5) * TILE, 200);
                pose.scale(60, -60, 60);
                pose.mulPose(Axis.XP.rotationDegrees(PITCH[view]));
                pose.mulPose(Axis.YP.rotationDegrees(YAW[view]));
                pose.translate(-0.5, -0.5, -0.5);
                minecraft.getBlockRenderer().renderSingleBlock(state, pose, g.bufferSource(), LightTexture.FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY);
                pose.popPose();
            }
        }
        g.bufferSource().endBatch();
        try (var image = Screenshot.takeScreenshot(minecraft.getMainRenderTarget())) {
            image.writeToFile(output.resolve("sheet-%04d.png".formatted(page)));
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        if (++page % 25 == 0) Singulo.LOGGER.info("BLOCK_ATLAS pages={}", page);
        if (page * PER_PAGE >= rows.size()) {
            Singulo.LOGGER.info("BLOCK_ATLAS PASS states={} views={}", rows.size(), rows.size() * YAW.length);
            minecraft.stop();
        }
    }
}
