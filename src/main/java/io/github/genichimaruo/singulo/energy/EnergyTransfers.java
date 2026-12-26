package io.github.genichimaruo.singulo.energy;

import java.util.function.BooleanSupplier;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** All-or-nothing source/target transfer, never losing energy after a rejected insertion. */
public final class EnergyTransfers {
    private EnergyTransfers() {}
    public static int move(EnergyHandler source, EnergyHandler target, int limit) {
        if (limit <= 0) return 0;
        try (var tx = Transaction.openRoot()) {
            int accepted;
            try (var probe = Transaction.open(tx)) { accepted=target.insert(source.extract(limit,probe),probe); }
            if (accepted <= 0 || source.extract(accepted,tx) != accepted || target.insert(accepted,tx) != accepted) return 0;
            tx.commit();
            return accepted;
        }
    }

    public static long moveLong(EnergyHandler source, EnergyHandler target, long limit) {
        return moveLong(source, target, limit, () -> true);
    }

    /** 見積もりと実送電の間に機械が外れたら、送受信の残量とそのtickの利用枠を同時に戻す。 */
    public static long moveLong(EnergyHandler source, EnergyHandler target, long limit, BooleanSupplier connected) {
        if (limit <= 0 || !connected.getAsBoolean()) return 0;
        try (var tx = Transaction.openRoot()) {
            long accepted;
            try (var probe = Transaction.open(tx)) {
                long offered = LongEnergyHandler.extract(source, limit, probe);
                if (offered <= 0 || !connected.getAsBoolean()) return 0;
                accepted = LongEnergyHandler.insert(target, offered, probe);
                if (accepted <= 0 || accepted > offered) return 0;
            }
            if (!connected.getAsBoolean() || LongEnergyHandler.extract(source, accepted, tx) != accepted) return 0;
            if (!connected.getAsBoolean() || LongEnergyHandler.insert(target, accepted, tx) != accepted) return 0;
            if (!connected.getAsBoolean()) return 0;
            tx.commit();
            return accepted;
        }
    }
}
