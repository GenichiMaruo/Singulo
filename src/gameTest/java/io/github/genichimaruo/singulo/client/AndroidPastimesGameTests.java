package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;
import net.minecraft.gametest.framework.GameTestHelper;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** ホログラムを読むアンドロイドの指と、画面の流れる向きがそろうか（1.0.1 で修正）。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidPastimesGameTests {
    private AndroidPastimesGameTests() {}

    private static final Vector3f SHOULDER = new Vector3f(4 / 16F, -7.5F / 16, 0);

    /** 画面の座標での、左手の指先（肩とひじの位置は {@code AndroidModel.createLayer} の arm_l・forearm_l）。 */
    private static Vector3f finger(float t) {
        HologramPage.Arm arm = HologramPage.swipe(t);
        Matrix4f hand = new Matrix4f().translate(SHOULDER).rotateZYX(arm.z(), arm.y(), arm.x())
                .translate(0, 4.5F / 16, 0).rotateX(arm.elbow());
        return HologramPage.frame().invert().transformPosition(hand.transformPosition(new Vector3f(0, 5 / 16F, -0.9F / 16)));
    }

    @GameTest(template = "empty")
    public static void hologramPagesFollowTheFinger(GameTestHelper h) {
        Vector3f start = finger(HologramPage.FLIP);
        for (float t = HologramPage.FLIP; t <= HologramPage.FLIP + 7; t += 0.5F) {
            Vector3f now = finger(t);
            float moved = now.x - start.x, slid = HologramPage.SLIDE * HologramPage.flip(t);
            h.assertTrue(Math.abs(moved - slid) < 0.25F, "The finger moved " + moved + " but the page slid " + slid);
            h.assertTrue(now.z > 0.1F && now.z < 1.2F && Math.abs(now.y - start.y) < 0.3F, "The finger left the page: " + now);
        }
        h.succeed();
    }
}
