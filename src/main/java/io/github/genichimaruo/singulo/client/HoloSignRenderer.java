package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.monitor.HoloSignBlock;
import io.github.genichimaruo.singulo.monitor.HoloSignBlockEntity;
import io.github.genichimaruo.singulo.monitor.StatusProbe.Status;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

/**
 * ホログラム看板の空間表示（0.26.0）。壁の板の少し前に、状態の色に合わせた半透明の光の板と、
 * 名前・装置の様子・数値（蓄電・進み具合）を浮かべて描く。
 */
public class HoloSignRenderer extends SnapshotBlockRenderer<HoloSignBlockEntity> {
    private static final float PANEL_W = 0.84F;
    private static final float PANEL_H = 0.64F;

    private final Font font;

    public HoloSignRenderer(BlockEntityRendererProvider.Context context) {
        this.font = context.font();
    }

    @Override
    public void render(HoloSignBlockEntity be, float pt, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getLevel() == null) return;
        Direction facing = be.getBlockState().getValue(HoloSignBlock.FACING);
        Status status = be.status();
        double time = AnimationTime.at(be.getLevel().getGameTime(), pt);
        int rgb = colorOf(status);
        float pulse = switch (status) {
            case WARN -> 0.55F + 0.45F * AnimationTime.sin(time * 0.45);
            case IDLE -> 0.78F + 0.22F * AnimationTime.sin(time * 0.12);
            default -> 0.92F + 0.08F * AnimationTime.sin(time * 0.08);
        };

        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
        // 板（z = 0.375..0.5）の前、z = 0.28 に光の板を浮かべる
        pose.translate(0, 0, 0.28);
        pose.mulPose(Axis.YP.rotationDegrees(180));

        VertexConsumer vc = GlowDepth.of(buffers, FxDraw.WHITE);
        float hw = PANEL_W / 2F, hh = PANEL_H / 2F;
        // 半透明の背景と、上下の明るい縁
        FxDraw.box(pose, vc, -hw, -hh, -0.004F, hw, hh, 0.004F, LightCoordsUtil.FULL_BRIGHT, rgb, (int) (46 * pulse));
        int border = (int) (175 * pulse);
        FxDraw.box(pose, vc, -hw, hh - 0.018F, -0.006F, hw, hh, 0.006F, LightCoordsUtil.FULL_BRIGHT, rgb, border);
        FxDraw.box(pose, vc, -hw, -hh, -0.006F, hw, -hh + 0.018F, 0.006F, LightCoordsUtil.FULL_BRIGHT, rgb, border);

        List<Line> lines = buildLines(be, rgb);
        if (!lines.isEmpty()) {
            pose.translate(0, 0, 0.014);
            float baseScale = 1F / 92F;
            float step = 0.16F;
            float startY = (lines.size() - 1) * step * 0.5F;
            for (int i = 0; i < lines.size(); i++) {
                Line line = lines.get(i);
                int w = Math.max(1, font.width(line.text));
                float maxW = PANEL_W - 0.08F;
                float s = Math.min(baseScale, maxW / w);
                pose.pushPose();
                pose.translate(0, startY - i * step, 0);
                pose.scale(s, -s, s);
                font.drawInBatch(line.text, -w / 2F, -4F, line.argb, false, pose.last().pose(), buffers,
                        Font.DisplayMode.NORMAL, 0, LightCoordsUtil.FULL_BRIGHT);
                pose.popPose();
            }
        }
        pose.popPose();
    }

    private static List<Line> buildLines(HoloSignBlockEntity be, int statusRgb) {
        List<Line> out = new ArrayList<>(3);
        if (!be.text().isEmpty()) {
            out.add(new Line(Component.literal(be.text()), 0xFFF0FBFF));
        }
        // 制御ターミナルが書いた表示（0.27.0）は、表示が「名前だけ」でも、状態がなくても補足の行があれば出す
        boolean shown = be.manual() ? be.status() != Status.NONE || !be.line().getString().isEmpty()
                : be.mode() != HoloSignBlockEntity.MODE_LABEL && be.status() != Status.NONE;
        if (shown && be.status() == Status.NONE) {
            out.add(new Line(be.line(), 0xFF000000 | statusRgb));
        } else if (shown) {
            Component label = be.line().getString().isEmpty()
                    ? Component.translatable("gui.singulo.status_lamp." + be.status().getSerializedName())
                    : be.line();
            out.add(new Line(Component.literal("● ").append(label), 0xFF000000 | statusRgb));
            if (be.mode() == HoloSignBlockEntity.MODE_DETAIL) {
                int e = be.energyPercent(), p = be.progressPercent();
                if (e >= 0 || p >= 0) {
                    StringBuilder sb = new StringBuilder();
                    if (e >= 0) sb.append("FE ").append(e).append('%');
                    if (p >= 0) {
                        if (!sb.isEmpty()) sb.append("  ");
                        sb.append(p).append('%');
                    }
                    out.add(new Line(Component.literal(sb.toString()), 0xFFC8E4F8));
                }
            }
        }
        return out;
    }

    private static int colorOf(Status status) {
        return switch (status) {
            case RUN -> 0x52F092;
            case IDLE -> 0xF5BE48;
            case STOP -> 0xB84E54;
            case WARN -> 0xFF4848;
            case NONE -> 0x70D8FF;
        };
    }

    @Override
    public int getViewDistance() {
        return 48;
    }

    private record Line(Component text, int argb) {}
}
