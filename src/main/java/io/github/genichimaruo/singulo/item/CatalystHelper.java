package io.github.genichimaruo.singulo.item;

import io.github.genichimaruo.singulo.api.item.CatalystItem;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

/**
 * 触媒の規則（設計書「設計の柱」2・3）。
 * <ul>
 *   <li>装置ティアNに上位の触媒: 1段ごとに速度+25%・消費−20%（2段まで）</li>
 *   <li>同じティア: 標準</li>
 *   <li>1段下: 速度×lowerTierSpeed、消費×lowerTierConsumption</li>
 *   <li>2段以上下: 使えない</li>
 *   <li>残量が減るほど必要電力が増え（×1.0〜×1.6）、供給率が underpowerThreshold を下回るほど触媒の消耗が速くなる</li>
 * </ul>
 */
public final class CatalystHelper {
    private CatalystHelper() {}

    /** 触媒の効き方。usable が false なら装置は動かない。 */
    public record Effect(boolean usable, double speed, double consumption) {
        public static final Effect NONE = new Effect(false, 0, 0);
    }

    /** 触媒のティア（段階と同じ）。触媒でなければ 0。 */
    public static int tierOf(ItemStack stack) {
        if (stack.getItem() instanceof CatalystItem addon) return addon.stage();
        if (!(stack.getItem() instanceof UsesItem uses) || !uses.isCatalyst()) {
            return 0;
        }
        if (stack.getItem() instanceof CreativeCatalystItem) {
            return CreativeCatalystItem.tier(stack);
        }
        return switch (BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath()) {
            case "muon_catalyst" -> 2;
            case "bose_condensate_catalyst" -> 3;
            case "time_crystal_catalyst" -> 4;
            case "singularity_core" -> 5;
            default -> 0;
        };
    }

    public static Effect effect(int machineTier, ItemStack catalyst) {
        int tier = tierOf(catalyst);
        if (tier == 0 || UsesHelper.remaining(catalyst) <= 0) {
            return Effect.NONE;
        }
        int diff = tier - machineTier;
        if (diff >= 1) {
            return new Effect(true, higherSpeed(diff), higherConsumption(diff));
        }
        if (diff == 0) {
            return new Effect(true, 1, 1);
        }
        if (diff == -1) {
            return new Effect(true, lowerTierSpeed(), lowerTierConsumption());
        }
        return Effect.NONE;
    }

    /** steps 段上の触媒の速度倍率（1段ごとに+25%、2段まで）。 */
    public static double higherSpeed(int steps) {
        return 1 + 0.25 * Math.min(Math.max(steps, 0), 2);
    }

    /** steps 段上の触媒の消費倍率（1段ごとに−20%、2段まで）。 */
    public static double higherConsumption(int steps) {
        return 1 - 0.2 * Math.min(Math.max(steps, 0), 2);
    }

    /** レシピが求める使用回数 uses を steps 段上の触媒で払うときの使用回数。 */
    public static int higherUses(int uses, int steps) {
        return Math.max(1, (int) Math.ceil(uses * higherConsumption(steps)));
    }

    /**
     * 発電機の出力倍率。上位・同じティアの触媒は速度倍率どおり（最大+50%）、1段下の触媒は generatorLowerTierOutput
     * （既定は定格の25%）。下位の触媒は「次の触媒を作るまでのつなぎ」の出力にとどめ、上位の触媒を作る意味を残す。
     * 加工装置やアンカーの lowerTierSpeed とは別の値。
     */
    public static double generatorOutput(int machineTier, ItemStack catalyst, Effect effect) {
        if (!effect.usable()) {
            return 0;
        }
        if (tierOf(catalyst) < machineTier) {
            return ServerConfig.SPEC.isLoaded() ? ServerConfig.GENERATOR_LOWER_TIER_OUTPUT.get() : 0.25;
        }
        return effect.speed();
    }

    /** 残量による必要電力の倍率。100〜51%で×1.0〜1.25、50〜11%で×1.25〜1.6、10%以下で×1.6。 */
    public static double powerMultiplier(ItemStack catalyst) {
        UsesData data = UsesHelper.get(catalyst);
        if (data.max() <= 0) {
            return 1;
        }
        double r = (double) data.remaining() / data.max();
        if (r > 0.5) {
            return 1.0 + 0.25 * (1.0 - r) / 0.5;
        }
        if (r > 0.1) {
            return 1.25 + 0.35 * (0.5 - r) / 0.4;
        }
        return 1.6;
    }

    /** 供給率がしきい値からその半分まで落ちる間、触媒消費を等倍から設定上限まで線形に増やす。 */
    public static double underpowerFactor(double suppliedFraction) {
        double threshold = ServerConfig.SPEC.isLoaded() ? ServerConfig.UNDERPOWER_THRESHOLD.get() : 0.8;
        if (threshold <= 0 || suppliedFraction >= threshold) return 1;
        double factor = ServerConfig.SPEC.isLoaded() ? ServerConfig.UNDERPOWER_CONSUMPTION.get() : 1.5;
        double half = threshold * 0.5;
        if (suppliedFraction <= half) return factor;
        return 1 + (factor - 1) * (threshold - suppliedFraction) / half;
    }

    private static double lowerTierSpeed() {
        return ServerConfig.SPEC.isLoaded() ? ServerConfig.LOWER_TIER_SPEED.get() : 0.5;
    }

    private static double lowerTierConsumption() {
        return ServerConfig.SPEC.isLoaded() ? ServerConfig.LOWER_TIER_CONSUMPTION.get() : 2.0;
    }
}
