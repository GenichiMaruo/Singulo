package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;
import net.minecraft.gametest.framework.GameTestHelper;

/** 表裏の両方の向きで積んだ光の面が、2重に描かれてちらつかないか（1.0.1 で修正）。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidWeaponLightGameTests {
    private AndroidWeaponLightGameTests() {}

    @GameTest(template = "empty")
    public static void weaponGlowDrawsEachFaceOnce(GameTestHelper h) {
        h.assertTrue(AndroidWeaponLight.cullsGlow(), "A weapon glow draws both copies of each face");
        h.succeed();
    }
}
