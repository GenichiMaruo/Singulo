package io.github.genichimaruo.singulo.client;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/** Paired ritual bells. Each open mouth exposes a swinging, counterweighted clapper. */
final class NineTailsBells {
    private static final int[] BRASS = {16, 48}, BRONZE = {48, 48}, LACQUER = {112, 48};

    private NineTailsBells() {}

    static void add(PartDefinition root, String name) {
        PartDefinition bell = root.addOrReplaceChild(name, box(NineTailsRenderer.RED)
                .addBox(-0.7F, -0.6F, -2.1F, 1.4F, 1.2F, 4.2F), PartPose.ZERO);
        // A wrapped cross-grip passes through the fist. Its stirrup supports the crown below.
        for (int end : new int[] {-1, 1}) {
            bell.addOrReplaceChild("yoke_" + end, box(BRASS).addBox(-0.55F, -0.5F, -0.45F, 1.1F, 3.1F, 0.9F),
                    PartPose.offsetAndRotation(0, 0, end * 2, -end * 0.45F, 0, 0));
        }
        bell.addOrReplaceChild("crown", box(BRONZE).addBox(-1.15F, 2, -1.15F, 2.3F, 1.3F, 2.3F)
                .texOffs(BRASS[0], BRASS[1]).addBox(-1.55F, 2.8F, -1.55F, 3.1F, 0.7F, 3.1F), PartPose.ZERO);
        for (int i = 0; i < 8; i++) {
            PartDefinition face = bell.addOrReplaceChild("facet_" + i, CubeListBuilder.create(),
                    PartPose.rotation(0, i * Mth.PI / 4, 0));
            plate(face, "shoulder", BRONZE, 1.60F, 2.32F, 3.2F, 4.9F);
            plate(face, "mantle", BRASS, 2.32F, 2.68F, 4.85F, 7.05F);
            plate(face, "flare", BRONZE, 2.68F, 3.48F, 7, 8.75F);
            plate(face, "lip", BRASS, 3.5F, 3.57F, 8.56F, 9.27F);
            face.addOrReplaceChild("groove", box(LACQUER).addBox(-1, 0, -0.15F, 2, 0.35F, 0.3F),
                    PartPose.offset(0, 6.96F, -2.73F));
            if ((i & 1) == 0) {
                face.addOrReplaceChild("seal", box(NineTailsRenderer.RED).addBox(-0.48F, -0.48F, -0.2F, 0.96F, 0.96F, 0.4F),
                        PartPose.offsetAndRotation(0, 5.92F, -2.57F, -0.15F, 0, Mth.PI / 4));
            }
        }
        PartDefinition clapper = bell.addOrReplaceChild("clapper", box(LACQUER).addBox(-0.30F, 0, -0.30F, 0.6F, 6.2F, 0.6F),
                PartPose.offset(0, 3.15F, 0));
        clapper.addOrReplaceChild("weight", box(LACQUER).addBox(-1.05F, -1.05F, -1.05F, 2.1F, 2.1F, 2.1F)
                .texOffs(NineTailsRenderer.GLOW_TILE[0], 0).addBox(-0.68F, 0.68F, -0.68F, 1.36F, 0.65F, 1.36F),
                PartPose.offsetAndRotation(0, 6.9F, 0, 0.5F, Mth.PI / 4, 0.35F));
        // A red braid and two cut paper streamers are attached to the back of the handle.
        PartDefinition cord = bell.addOrReplaceChild("cord", box(NineTailsRenderer.RED)
                .addBox(-0.44F, 0, -0.42F, 0.88F, 3.6F, 0.84F), PartPose.offsetAndRotation(0, 0, 2.1F, 0.56F, 0, 0.27F));
        cord.addOrReplaceChild("paper", box(NineTailsRenderer.MASK).addBox(-0.85F, 3.4F, -0.15F, 1.7F, 2.7F, 0.3F)
                .addBox(-0.95F, 6, -0.12F, 0.7F, 1.65F, 0.24F)
                .texOffs(NineTailsRenderer.RED[0], NineTailsRenderer.RED[1]).addBox(0.12F, 5.96F, -0.16F, 0.65F, 1.1F, 0.32F),
                PartPose.ZERO);
    }

    private static void plate(PartDefinition face, String name, int[] material, float topRadius, float bottomRadius,
                              float top, float bottom) {
        float height = bottom - top;
        float flare = bottomRadius - topRadius;
        float halfWidth = bottomRadius * 0.414214F;
        face.addOrReplaceChild(name, box(material).addBox(-halfWidth, 0, -0.15F,
                        halfWidth * 2, Mth.sqrt(height * height + flare * flare), 0.48F),
                PartPose.offsetAndRotation(0, top, -topRadius, -(float) Math.atan2(flare, height), 0, 0));
    }

    private static CubeListBuilder box(int[] uv) {
        return CubeListBuilder.create().texOffs(uv[0], uv[1]);
    }
}
