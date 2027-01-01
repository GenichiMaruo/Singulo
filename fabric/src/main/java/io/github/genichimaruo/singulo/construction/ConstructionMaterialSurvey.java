package io.github.genichimaruo.singulo.construction;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;

/** Original required/installed/remaining counts before nearby stock and worker reservations. No world writes. */
public final class ConstructionMaterialSurvey {
    private ConstructionMaterialSurvey() { }

    public record Counts(Map<Block, Integer> required, Map<Block, Integer> installed,
                         Map<Block, Integer> remaining, int completeCells) { }

    public static Counts estimate(ConstructionPlan plan, Level level, boolean repairOnly) {
        if (!plan.loaded(level)) throw new IllegalArgumentException("Cannot survey unloaded construction chunks");
        var required = new LinkedHashMap<Block, Integer>();
        var installed = new LinkedHashMap<Block, Integer>();
        var remaining = new LinkedHashMap<Block, Integer>();
        int complete = 0;
        for (var row : plan.layers) for (var pos : row) {
            var state = plan.part(pos);
            var block = RecordedPlacement.material(state);
            int quantity = RecordedPlacement.cost(state);
            boolean logged = RecordedWater.logged(state);
            required.merge(block, quantity, Integer::sum);
            if (logged) required.merge(Blocks.WATER, 1, Integer::sum);
            if (plan.matches(level, pos)) {
                installed.merge(block, quantity, Integer::sum);
                if (logged) installed.merge(Blocks.WATER, 1, Integer::sum);
                complete++;
            } else if (!repairOnly || plan.available(level, pos)) {
                if (logged && plan.partial(level, pos)) installed.merge(block, quantity, Integer::sum);
                else remaining.merge(block, quantity, Integer::sum);
                if (logged) {
                    if (plan.buildingInWater(level, pos) && level.getFluidState(pos).isSource()) installed.merge(Blocks.WATER, 1, Integer::sum);
                    else remaining.merge(Blocks.WATER, 1, Integer::sum);
                }
            }
        }
        return new Counts(Collections.unmodifiableMap(required), Collections.unmodifiableMap(installed),
                Collections.unmodifiableMap(remaining), complete);
    }

    /** Conservative preflight only. Execution must recheck every operation and loader/region hook at commit time. */
    public static @Nullable BlockPos firstUnavailable(ConstructionPlan plan, Level level, Predicate<BlockPos> permitted) {
        java.util.Objects.requireNonNull(permitted);
        for (var row : plan.layers) for (var pos : row) {
            if (!accessible(level, pos, permitted)) return pos;
            var want = plan.part(pos);
            if (RecordedPlacement.paired(want)) {
                var other = RecordedPlacement.other(pos, want);
                if (!accessible(level, other, permitted)) return other;
            }
            if (!plan.matches(level, pos) && !plan.available(level, pos)) return pos;
        }
        return null;
    }

    private static boolean accessible(Level level, BlockPos pos, Predicate<BlockPos> permitted) {
        return level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos) && level.isLoaded(pos) && permitted.test(pos);
    }
}
