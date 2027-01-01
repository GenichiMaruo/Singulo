package io.github.genichimaruo.singulo.machine;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** v0.30.1 report value and source contract only. No multiblock discovery, UI or wire format. */
public record MachineReport(State state, Component label, List<Component> details, int progress, int maxProgress,
                            long energy, long capacity, int consume, int produce, ItemStack catalyst, float catalystFill,
                            List<ItemStack> missing, int blocking) {
    public MachineReport {
        details = List.copyOf(details);
        catalyst = catalyst.copy();
        missing = missing.stream().map(ItemStack::copy).toList();
    }
    @Override public ItemStack catalyst() { return catalyst.copy(); }
    @Override public List<ItemStack> missing() { return missing.stream().map(ItemStack::copy).toList(); }
    /** 状態（画面の状態の記号 Panel.Status と同じ並び）。 */
    public enum State {
        RUN(ChatFormatting.GREEN), IDLE(ChatFormatting.GRAY), WARN(ChatFormatting.YELLOW), NO_POWER(ChatFormatting.GOLD),
        FULL(ChatFormatting.YELLOW), BROKEN(ChatFormatting.RED), OFF(ChatFormatting.DARK_GRAY);

        public final ChatFormatting color;

        State(ChatFormatting color) {
            this.color = color;
        }

        /** 止まっていて、手を入れたほうがよい状態か（工場モニターの一覧に出す）。待機・電源を切った装置は入れない。 */
        public boolean stalled() {
            return this == WARN || this == NO_POWER || this == FULL || this == BROKEN;
        }
    }

    /** 報告を出せるブロックエンティティ。 */
    public interface Source {
        MachineReport report();
        /** Estimated processing ticks for android pickup. Zero means idle, -1 means unknown. */
        default int remainingTicks() { return -1; }
    }
}
