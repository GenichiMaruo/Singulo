package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.genesis.GalaxyBirths;
import java.util.List;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class GalaxyBirthGameTests {
    @GameTest(template = "empty")
    public static void galaxyBirthWaitsForVisibleNightAndPauses(GameTestHelper h) {
        var births = new GalaxyBirths();
        births.sync(List.of(7L, 0L), true);
        for (int i = 0; i < 700; i++) {
            births.tick(false, 0.5F); // 晴れた夜のオーバーワールドを見ていない
            births.tick(true, 0);     // 星空を回転させると地平線より下
        }
        h.assertTrue(births.progress(7, 1) == 1 && births.progress(0, 1) == 0, "The birth ran before the first visible night");
        for (int i = 0; i < 300; i++) births.tick(true, 0.5F);
        h.assertTrue(births.progress(0, 0.5F) == 299.5F / 600, "The partial tick must interpolate the last step");
        births.tick(false, 0.5F);
        births.sync(List.of(7L, 0L), false);
        births.sync(List.of(7L, 0L), true);
        h.assertTrue(births.progress(0, 0) == 0.5F && births.progress(0, 1) == 0.5F, "Pause or resync changed the birth");
        for (int i = 0; i < 300; i++) births.tick(true, 0.5F);
        h.assertTrue(!births.pending() && births.progress(0, 1) == 1, "Birth took longer than 600 visible ticks");
        births.sync(List.of(7L, 0L), true);
        h.assertTrue(!births.pending(), "A duplicate packet replayed a completed birth");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void galaxyBirthQueueSurvivesSlotChangesAndClearsOnLogout(GameTestHelper h) {
        var births = new GalaxyBirths();
        births.sync(List.of(7L, 11L), true);
        for (int i = 0; i < 120; i++) births.tick(true, 0.5F);
        births.sync(List.of(11L, 19L), true); // 最古の銀河が外れて席を詰め直す
        h.assertTrue(births.progress(11, 1) == 0.2F && births.progress(19, 1) == 0, "Lost a birth when slots changed");
        for (int i = 0; i < 480; i++) births.tick(true, 0.5F);
        h.assertTrue(births.progress(11, 1) == 1 && births.progress(19, 1) == 0, "The two births ran together");
        births.tick(true, 0.5F);
        h.assertTrue(births.progress(19, 1) > 0, "The next birth did not start");
        births.sync(List.of(), false);
        births.sync(List.of(11L, 19L), false);
        h.assertTrue(!births.pending() && births.progress(19, 1) == 1, "Births carried across sessions");
        h.succeed();
    }
}
