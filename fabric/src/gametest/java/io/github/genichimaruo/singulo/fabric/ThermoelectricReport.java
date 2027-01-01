package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.machine.MachineReport.State;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** ThermoelectricGeneratorBlockEntity.report() over the live server getters, without opening a menu. */
public record ThermoelectricReport(ThermoelectricGenerator generator) implements MachineReport.Source {
    @Override
    public MachineReport report() {
        var data = generator.syncData();
        boolean noSource = data.getInt(ThermoelectricGenerator.D_HOT) <= 0 || data.getInt(ThermoelectricGenerator.D_COLD) <= 0;
        boolean melting = data.getInt(ThermoelectricGenerator.D_MELTING) != 0;
        double rate = data.getDouble(ThermoelectricGenerator.D_RATE);
        State state = noSource || melting ? State.WARN : rate > 0 ? State.RUN : State.IDLE;
        var label = noSource ? Component.translatable("gui.singulo.thermo.none")
                : melting ? Component.translatable("gui.singulo.thermo.melting", data.getInt(ThermoelectricGenerator.D_TOLERANCE))
                : Component.translatable(rate > 0 ? "gui.singulo.status.running" : "gui.singulo.status.idle");
        return new MachineReport(state, label, List.of(), 0, 0, data.getInt(ThermoelectricGenerator.D_ENERGY),
                data.getInt(ThermoelectricGenerator.D_CAPACITY), 0, (int) Math.round(rate), ItemStack.EMPTY, 0, List.of(), 0);
    }
}
