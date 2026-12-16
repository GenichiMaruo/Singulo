package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.construction.StationModuleItem.Kind;
import io.github.genichimaruo.singulo.data.PackBalance;
import io.github.genichimaruo.singulo.energy.SinguloEnergyStorage;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import java.util.function.BooleanSupplier;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

/** 作業ステーションのモジュール欄。資材や回収品の枠とは別に持ち、自動搬出入の対象にしない。 */
public final class StationModules extends ItemStackHandler {
    public static final int SLOTS = 6, COLUMNS = 3;
    /** 採掘速度強化1つごとに増える、1ブロックあたりの電力（%）。 */
    public static final int SPEED_FE_PERCENT = 25;
    /** 鉱石を1個抜き取る時間と電力。1ブロックを掘るときの何倍か。 */
    public static final int ORE_TICKS = 4, ORE_FE = 10;
    /** 充電をまとめて渡す間隔（tick）。 */
    static final int CHARGE_INTERVAL = 10;
    private final boolean pit;
    private final Runnable changed;

    /** pit: 露天採掘ステーションか。採掘専用のモジュールは、そこにだけ入る。 */
    public StationModules(boolean pit, Runnable changed) {
        super(SLOTS);
        this.pit = pit;
        this.changed = changed;
    }

    /** "modules" キーから読む。枠数が違う・キーがない保存データでも、今の枠数にそろえる。 */
    void load(HolderLookup.Provider registries, CompoundTag tag) {
        var items = tag.getCompoundOrEmpty("modules").copy();
        items.putInt("Size", SLOTS);
        io.github.genichimaruo.singulo.compat.NbtCompat.deserialize(this, registries, items);
    }

    SlotItemHandler slot(int index, int x, int y) {
        return slot(index, x, y, () -> false);
    }

    /** locked の間は、積んだモジュールを外すことも入れ替えることもできない。空いた枠には足せる。 */
    SlotItemHandler slot(int index, int x, int y, BooleanSupplier locked) {
        return new SlotItemHandler(this, index, x + index % COLUMNS * 18, y + index / COLUMNS * 18) {
            @Override
            public boolean mayPickup(Player player) {
                return !locked.getAsBoolean() && super.mayPickup(player);
            }
        };
    }

    /** 積んだままのモジュールの設定を書き換えた。 */
    void edited() { changed.run(); }

    static int speedBonus() {
        return Math.clamp(PackBalance.value(ServerConfig.MINING_SPEED_MODULE_PERCENT), 0, 1000);
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        if (!(stack.getItem() instanceof StationModuleItem module) || module.kind.pitOnly && !pit) return false;
        int others = 0;
        for (int i = 0; i < getSlots(); i++) {
            if (i != slot && getStackInSlot(i).getItem() instanceof StationModuleItem m && m.kind.rivals(module.kind)) others++;
        }
        return others < module.kind.limit;
    }

    @Override
    public int getSlotLimit(int slot) {
        return 1;
    }

    @Override
    protected void onContentsChanged(int slot) {
        changed.run();
    }

    public int count(Kind kind) {
        int count = 0;
        for (int i = 0; i < getSlots(); i++) {
            if (getStackInSlot(i).getItem() instanceof StationModuleItem m && m.kind == kind) count++;
        }
        return Math.min(count, kind.limit);
    }

    public boolean wireless() { return count(Kind.WIRELESS_POWER) > 0; }
    /** アンドロイドが浮いて掘るか。なければ足場を組む。 */
    public boolean antigravity() { return count(Kind.ANTIGRAVITY) > 0; }
    /** 鉱石だけを抜き取るか。 */
    public boolean oresOnly() { return count(Kind.ORE_EXTRACTION) > 0; }

    /** 積んである、要らない物を選ぶモジュール（なければ空）。 */
    ItemStack filter() {
        for (int i = 0; i < getSlots(); i++) {
            if (getStackInSlot(i).getItem() instanceof StationModuleItem m && m.kind.filters()) return getStackInSlot(i);
        }
        return ItemStack.EMPTY;
    }

    /** 要らない物を、捨てずに質量ペレットへ変えるか。 */
    boolean converts() { return count(Kind.MASS_PELLET) > 0; }

    /** 収納へ入れない物か。 */
    boolean discards(ItemStack stack) {
        var module = filter();
        return !module.isEmpty() && DiscardFilter.of(module).discards(stack);
    }

    /** 採掘・撤去が1 tick に進む量（%）。1ブロックは、作業時間×100 で終わる。端数を次へ繰り越すので、何個目でも効く。 */
    public int speedPercent() {
        return 100 + count(Kind.MINING_SPEED) * speedBonus();
    }

    /** 1ブロックの採掘・撤去に使う電力。 */
    int miningFe(int fe) {
        return (int) Math.min(Integer.MAX_VALUE, (long) fe * (100 + count(Kind.MINING_SPEED) * SPEED_FE_PERCENT) / 100);
    }

    /** 担当中のアンドロイドへ順に配る。作業1回分の電力は残し、充電だけで現場を止めない。 */
    void charge(Iterable<RuinAndroid> crew, SinguloEnergyStorage energy, int reserve) {
        if (!wireless()) return;
        for (var worker : crew) {
            int used = worker.receiveSiteCharge(energy.getEnergyStored() - reserve, CHARGE_INTERVAL);
            if (used > 0) energy.consume(used);
        }
    }
}
