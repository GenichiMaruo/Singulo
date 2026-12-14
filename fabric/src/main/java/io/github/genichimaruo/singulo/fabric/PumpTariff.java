package io.github.genichimaruo.singulo.fabric;

/** 0.28.0's default activation + linear flow quote, with exact Fabric droplet accounting. */
record PumpTariff(long activation, long included, long credit) {
    static final long START_FE = 100;
    static final long RATE_NUMERATOR = 10_000_000 - START_FE;
    static final long RATE_DENOMINATOR = (2_100_000_000L - 1) * FluidPipeNetwork.DROPLETS_PER_MB;
    // Keep the original maximum amount of one fluid operation, but use long for native Fabric units.
    static final long MAX_OFFER = (long) Integer.MAX_VALUE * FluidPipeNetwork.DROPLETS_PER_MB;

    static PumpTariff fromCredit(long credit) {
        return credit < 0 ? new PumpTariff(START_FE, FluidPipeNetwork.DROPLETS_PER_MB, 0)
                : new PumpTariff(0, 0, credit);
    }

    long affordable(long energy) {
        if (energy < activation) return 0;
        if (energy >= charge(MAX_OFFER)) return MAX_OFFER;
        // The cap above keeps the product below MAX_OFFER * RATE_NUMERATOR + RATE_DENOMINATOR.
        return included + ((energy - activation) * RATE_DENOMINATOR + credit) / RATE_NUMERATOR;
    }

    long charge(long volume) {
        if (volume == 0) return 0;
        return activation + Math.max(0L, Math.ceilDiv((volume - included) * RATE_NUMERATOR - credit, RATE_DENOMINATOR));
    }

    long remainingCredit(long volume, long paid) {
        return credit + (paid - activation) * RATE_DENOMINATOR - (volume - included) * RATE_NUMERATOR;
    }
}
