package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionLargeCrewGameTests {
    private static final int LIMIT = 24;

    private static void maximumCrew(GameTestHelper h) {
        int previous = ServerConfig.CONSTRUCTION_MAX_CREW.get();
        int initial = ServerConfig.CONSTRUCTION_DEFAULT_CREW.get();
        TestScope.of(h).defer(() -> ServerConfig.CONSTRUCTION_MAX_CREW.set(previous));
        TestScope.of(h).defer(() -> ServerConfig.CONSTRUCTION_DEFAULT_CREW.set(initial));
        ServerConfig.CONSTRUCTION_MAX_CREW.set(LIMIT);
        ServerConfig.CONSTRUCTION_DEFAULT_CREW.set(LIMIT);
        h.assertTrue(ConstructionSettings.maxCrew() == LIMIT && ConstructionSettings.defaultCrew() == LIMIT,
                "Server did not accept 24 builders");
    }

    /** 24体を募集しても、1×1の建物では同時に2体以上を受取口へ呼ばない。 */
    @GameTest(template = "accelerator", batch = "construction_large_crew_tower", timeoutTicks = 1000)
    public static void twentyFourBuildersFinishTinyTowerWithoutCrowdingPickup(GameTestHelper h) {
        maximumCrew(h);
        ConstructionCrewGameTests.oneBlockPerLayer(h, LIMIT);
    }

    /** 各階192マスを24体で分け、上階の建材8個ずつを持ったまま全員を保存・再読込する。 */
    @GameTest(template = "accelerator", batch = "construction_large_crew", timeoutTicks = 2400)
    public static void twentyFourBuildersShareBothLayersAndReturnAfterReload(GameTestHelper h) {
        maximumCrew(h);
        ConstructionCrewGameTests.shareBothLayers(h, LIMIT);
    }

    @GameTest(template = "accelerator", batch = "construction_large_recall", timeoutTicks = 2400)
    public static void fullCrewResumesWithinMinimumRecruitRange(GameTestHelper h) {
        maximumCrew(h);
        int previous = ServerConfig.CONSTRUCTION_RECRUIT_RANGE.get();
        TestScope.of(h).defer(() -> ServerConfig.CONSTRUCTION_RECRUIT_RANGE.set(previous));
        ServerConfig.CONSTRUCTION_RECRUIT_RANGE.set(12);
        ConstructionCrewGameTests.resizePausedCrew(h, LIMIT, LIMIT);
    }
}
