package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.genichimaruo.singulo.android.MedicAndroid;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** 支援型の鼓舞を振り上げから下ろすまで調べる。頭を左右に向けても癒しの立方体が頭部に入らないこと。 */
final class MedicRallyCheck {
    static void check() throws ReflectiveOperationException {
        var model = new AndroidModel(AndroidModel.createLayer(AndroidRenderer.Variant.MEDIC).bakeRoot());
        var rally = AndroidModel.class.getDeclaredMethod("medicRally", float.class);
        rally.setAccessible(true);
        var center = new Vector3f(gear("CX"), gear("CY"), gear("CZ")).div(16);
        float half = gear("HALF");
        for (int i = 0; i <= MedicAndroid.RALLY_POSE * 4; i++) {
            float t = i / 4F;
            for (int yaw = -45; yaw <= 45; yaw += 15) {
                model.root().getAllParts().forEach(p -> p.resetPose());
                model.head.yRot = (float) Math.toRadians(yaw);
                model.head.zRot = 0.06F;
                model.forearmR.xRot = -0.3F;
                rally.invoke(model, t);
                var head = new PoseStack();
                var hand = new PoseStack();
                model.toHead(head);
                model.toRightForearm(hand);
                var relative = new Matrix4f(head.last().pose()).invert().mul(hand.last().pose());
                var p = relative.transformPosition(new Vector3f(center)).mul(16);
                // 頭を覆う髪は8×8×7を各面0.45ずつ拡張した箱。外接球の半径は√3×半辺。球ごとこの箱の外なら角も入らない。
                float dx = Math.max(0, Math.abs(p.x) - 4.45F);
                float dy = Math.max(0, Math.abs(p.y + 4) - 4.45F);
                float dz = Math.max(0, Math.abs(p.z) - 3.95F);
                if (!(dx * dx + dy * dy + dz * dz > 3 * half * half)) {
                    throw new AssertionError("癒しの立方体の外接球が頭に重なる tick=" + t + " yaw=" + yaw + " center=" + p);
                }
            }
        }
    }

    private static float gear(String name) throws ReflectiveOperationException {
        var dimension = MedicGear.class.getDeclaredField(name);
        dimension.setAccessible(true);
        return dimension.getFloat(null);
    }
}
