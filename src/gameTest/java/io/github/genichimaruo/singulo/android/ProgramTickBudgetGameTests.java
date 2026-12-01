package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ProgramTickBudgetGameTests {
    private ProgramTickBudgetGameTests() {}

    @GameTest(template = "empty")
    public static void programTickBudgetRotatesAndResetsAfterIdle(GameTestHelper h) {
        int limit = 2;
        var budget = new ProgramServerBudget.Turns(limit);
        int[] visits = new int[5];
        for (int tick = 0; tick < visits.length; tick++) {
            int admitted = 0;
            for (int i = 0; i < visits.length; i++) {
                if (budget.tryAcquire(tick)) {
                    visits[i]++;
                    admitted++;
                }
            }
            h.assertTrue(admitted == limit, "1 tick の実行枠が違う");
        }
        for (int n : visits) {
            h.assertTrue(n == limit, "後から処理される個体にも順番が来る");
        }
        h.assertTrue(budget.tryAcquire(visits.length + 5), "休止後の1台目はすぐ動ける");
        h.succeed();
    }
}
