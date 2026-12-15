package io.github.genichimaruo.singulo.fabric;

import java.math.BigInteger;

/** Activation and linear/fixed flow quotes, preserving exact Fabric droplet accounting. */
record PumpTariff(long activation, long included, long credit, long numerator, long denominator) {
    static final long DROPLETS_PER_MB = FluidPipeNetwork.DROPLETS_PER_MB;
    static final long FLOW_DENOMINATOR = (2_100_000_000L - 1) * DROPLETS_PER_MB;
    static final long FIXED_DENOMINATOR = 1_000 * DROPLETS_PER_MB;
    static final long MAX_OFFER = (long) Integer.MAX_VALUE * DROPLETS_PER_MB;

    static PumpTariff fromCredit(long credit) {
        return PumpBalance.DEFAULT.quote(credit, 0);
    }

    boolean fixed() { return denominator == FIXED_DENOMINATOR; }

    long affordable(long energy) {
        if (energy < activation) return 0;
        if (numerator == 0 || energy >= charge(MAX_OFFER)) return MAX_OFFER;
        try {
            return included + Math.addExact(Math.multiplyExact(energy - activation, denominator), credit) / numerator;
        } catch (ArithmeticException overflow) {
            return included + BigInteger.valueOf(energy - activation).multiply(BigInteger.valueOf(denominator))
                    .add(BigInteger.valueOf(credit)).divide(BigInteger.valueOf(numerator)).longValueExact();
        }
    }

    long charge(long volume) {
        if (volume == 0) return 0;
        try {
            long due = Math.subtractExact(Math.multiplyExact(volume - included, numerator), credit);
            return activation + Math.max(0, Math.ceilDiv(due, denominator));
        } catch (ArithmeticException overflow) {
            BigInteger due = BigInteger.valueOf(volume - included).multiply(BigInteger.valueOf(numerator))
                    .subtract(BigInteger.valueOf(credit));
            if (due.signum() <= 0) return activation;
            return activation + due.add(BigInteger.valueOf(denominator - 1))
                    .divide(BigInteger.valueOf(denominator)).longValueExact();
        }
    }

    long remainingCredit(long volume, long paid) {
        try {
            return Math.subtractExact(Math.addExact(credit, Math.multiplyExact(paid - activation, denominator)),
                    Math.multiplyExact(volume - included, numerator));
        } catch (ArithmeticException overflow) {
            return BigInteger.valueOf(paid - activation).multiply(BigInteger.valueOf(denominator))
                    .add(BigInteger.valueOf(credit)).subtract(BigInteger.valueOf(volume - included)
                            .multiply(BigInteger.valueOf(numerator))).longValueExact();
        }
    }
}
