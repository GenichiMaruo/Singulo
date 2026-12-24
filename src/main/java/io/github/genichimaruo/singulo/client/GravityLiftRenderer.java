package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.gravity.GravityLiftBlock;
import io.github.genichimaruo.singulo.gravity.GravityLiftBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 重力リフトの光の昇降路（0.26.0）。どれも台の面（{@link GravityLiftBlockEntity#start}）から始まり、出口へ向かって薄くなる。
 * 見た目はリフトごとに画面で選ぶ3種類（{@link GravityLiftBlockEntity#style}。描き方は {@link LiftFx}）: 光の筒（初め）・環の列・
 * 六角の導管。模様の流れる速さは運ぶ速さに合わせる（3段目を 1 として）。流れが台へ向かうときは菫色。
 * 光は加算の光（{@link JetForgeRenderTypes#GLOW}）で、{@link GlowDepth#additive} を通して雲・天気まで描き終えてから、固体の奥行きと
 * 比べて足す。道の光はほとんどが淡く深度を書かないので、ブロックエンティティの時点で描くと、あとから描く雲が道の奥にあっても
 * 手前に重なって見える。
 */
public class GravityLiftRenderer implements BlockEntityRenderer<GravityLiftBlockEntity> {
    private static final int LIGHT = 0x8FD4FF, CORE = 0xE6F7FF;
    private static final int REVERSE_LIGHT = 0xC4A0FF, REVERSE_CORE = 0xF2E8FF;

    public GravityLiftRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(GravityLiftBlockEntity be, float pt, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (be.getLevel() == null || be.length() <= 0 || !state.hasProperty(GravityLiftBlock.LIT) || !state.getValue(GravityLiftBlock.LIT)) {
            return;
        }
        Vec3 u = GravityLiftBlockEntity.axis(state);
        float start = (float) GravityLiftBlockEntity.start(state) + 0.004F;
        float end = (float) GravityLiftBlockEntity.reach(state, be.length());
        boolean reverse = state.getValue(GravityLiftBlock.REVERSE);
        int color = reverse ? REVERSE_LIGHT : LIGHT, core = reverse ? REVERSE_CORE : CORE;
        double time = AnimationTime.at(be.getLevel().getGameTime(), pt);
        VertexConsumer vc = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 1, 0), new Vector3f((float) u.x, (float) u.y, (float) u.z)));
        LiftFx.render(be.style(), pose, vc, start, end, color, core, reverse ? -1 : 1, time,
                (float) (be.topSpeed() / GravityLiftBlockEntity.SPEEDS[GravityLiftBlockEntity.DEFAULT_SPEED]), be.getBlockPos().asLong());
        pose.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(GravityLiftBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 64;
    }

    @Override
    public AABB getRenderBoundingBox(GravityLiftBlockEntity be) {
        Vec3 u = GravityLiftBlockEntity.axis(be.getBlockState());
        Vec3 c = Vec3.atCenterOf(be.getBlockPos());
        return new AABB(c, c.add(u.scale(GravityLiftBlockEntity.reach(be.getBlockState(), be.length())))).inflate(1);
    }
}
