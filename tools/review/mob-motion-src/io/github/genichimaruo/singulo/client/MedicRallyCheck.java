package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.genichimaruo.singulo.android.MedicAndroid;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** 支援型の鼓舞を振り上げから下ろすまで調べる。頭を左右に向けても癒しの立方体が頭部に入らないこと。 */
final class MedicRallyCheck {
    static void check() throws ReflectiveOperationException {
        checkDroneOrbit();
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

    /** 1/8 tick の進みと半径を測る。描画の基準点は同じ時刻のプレイヤーに固定する。 */
    private static void checkDroneOrbit() {
        var target = Minecraft.getInstance().player;
        double radius = Math.max(0.45, target.getBbWidth() * 0.8);
        for (long tick : new long[]{24_000, 24_000_000}) {
            var a = MedicAndroid.hover(target, 0, tick + 0.25, 0);
            var b = MedicAndroid.hover(target, 0, tick + 0.375, 0);
            var center = target.getPosition(0);
            double r = Math.hypot(a.x - center.x, a.z - center.z);
            double step = Math.hypot(a.x - b.x, a.z - b.z);
            if (!(Math.abs(r - radius) < 1e-6 && Math.abs(step - 2 * radius * Math.sin(0.12 / 16)) < 1e-6)) {
                throw new AssertionError("修理ドローンの公転 tick=" + tick + " radius=" + r + " step=" + step);
            }
        }
    }

    private static float gear(String name) throws ReflectiveOperationException {
        var dimension = MedicGear.class.getDeclaredField(name);
        dimension.setAccessible(true);
        return dimension.getFloat(null);
    }
}
