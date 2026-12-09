package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.energy.SinguloEnergyStorage;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * アンドロイドメモリ改良台（0.24.0）。小型クリスタルメモリと材料と電力で、メモリの改良（{@link AndroidUpgrades}）を1段上げる。
 * 画面で項目（体力・基礎攻撃力・走りの速さ・武器の改造）を選んで「改良」を押すと、{@link #DURATION} tick かけて電力を使い、
 * 終わったときに材料を使ってメモリに記録する。途中でメモリや材料を抜くと、それまでの進みは消える（材料は減らない）。
 * <p>
 * 材料: 1〜3段目は融合回路と精密アクチュエーター、4〜6段目はそれにコラプサー・インゴットを足す（{@link #cost}）。
 */
public class AndroidUpgradeBenchBlockEntity extends BlockEntity implements AbstractMachineBlock.MenuOpener, AbstractMachineBlock.BreakListener {
    public static final int CAPACITY = 2_000_000;
    public static final int MAX_RECEIVE = 20_000;
    /** 1段の改良にかかる時間（tick）。 */
    public static final int DURATION = 100;
    /** 枠: メモリ・融合回路・精密アクチュエーター・コラプサー・インゴット。 */
    public static final int SLOT_MEMORY = 0, SLOT_CIRCUIT = 1, SLOT_ACTUATOR = 2, SLOT_COLLAPSAR = 3, SLOTS = 4, MATERIALS = 3;
    /** 材料の枠のアイテムID（SLOT_CIRCUIT から順）。 */
    public static final String[] MATERIAL_IDS = {"fusion_circuit", "precision_actuator", "collapsar_ingot"};
    /** 画面に送る値。 */
    public static final int D_ENERGY = 0, D_CAPACITY = 1, D_SELECTED = 2, D_PROGRESS = 3, D_WORKING = 4, COUNT = 5;
    /** ボタン: 項目を選ぶ（SELECT + 項目の番号）・始める・やめる。 */
    public static final int BUTTON_SELECT = 0, BUTTON_START = 10, BUTTON_STOP = 11;

    private final SinguloEnergyStorage energy = new SinguloEnergyStorage(CAPACITY, MAX_RECEIVE, 0, this::setChanged);
    private final ItemStackHandler items = new ItemStackHandler(SLOTS) {
        @Override
        protected void onContentsChanged(int slot) {
            if (slot == SLOT_MEMORY && working) {
                stop();                                   // メモリを替えたら、進みは消える（1回の操作での入れ替えも）
            }
            setChanged();
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return accepts(slot, stack);
        }

        @Override
        public int getSlotLimit(int slot) {
            return slot == SLOT_MEMORY ? 1 : 64;
        }
    };
    /** 選んでいる項目（{@link AndroidUpgrades#HEALTH} など。-1 は選んでいない）。 */
    private int selected = -1;
    private int progress;
    private boolean working;

    private final SyncedInts data = SyncedInts.server(COUNT, i -> switch (i) {
        case D_ENERGY -> energy.getEnergyStored();
        case D_CAPACITY -> energy.getMaxEnergyStored();
        case D_SELECTED -> selected;
        case D_PROGRESS -> progress;
        case D_WORKING -> working ? 1 : 0;
        default -> 0;
    });

    public AndroidUpgradeBenchBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.ANDROID_UPGRADE_BENCH.get(), pos, state);
    }

    // ------------------------------------------------------------------ 決まり

    /** 枠に入れられる物か。 */
    public static boolean accepts(int slot, ItemStack stack) {
        if (slot == SLOT_MEMORY) {
            return AndroidStationBlockEntity.memoryKind(stack) != null;
        }
        return slot > SLOT_MEMORY && slot < SLOTS && is(stack, MATERIAL_IDS[slot - SLOT_CIRCUIT]);
    }

    private static boolean is(ItemStack stack, String id) {
        return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(Singulo.id(id));
    }

    /** 材料の枠のアイテム（画面の見本と、表示の名前に使う）。 */
    public static Item material(int index) {
        return BuiltInRegistries.ITEM.get(Singulo.id(MATERIAL_IDS[index]));
    }

    /** next 段目の改良に使う材料の数（融合回路・精密アクチュエーター・コラプサー・インゴット）。 */
    public static int[] cost(int next) {
        return next <= 3 ? new int[] {2, 1, 0} : new int[] {3, 1, 1};
    }

    /** next 段目の改良に使う電力。 */
    public static int fe(int next) {
        return next <= 3 ? 200_000 : 1_000_000;
    }

    /** 今の項目で改良できないわけ（できるなら null）。翻訳キーの末尾。 */
    @Nullable
    public static String problem(ItemStack memory, int item, ItemStack[] materials) {
        AndroidKind kind = AndroidStationBlockEntity.memoryKind(memory);
        if (kind == null) {
            return "no_memory";
        }
        AndroidUpgrades up = AndroidUpgrades.of(memory);
        if (up.tier() >= AndroidUpgrades.MAX_TIER) {
            return "max_tier";
        }
        if (item < 0 || item >= AndroidUpgrades.ITEMS) {
            return "no_item";
        }
        if (!up.canRaise(item, kind)) {
            return "item_max";
        }
        int[] need = cost(up.tier() + 1);
        for (int i = 0; i < MATERIALS; i++) {
            if (materials[i].getCount() < need[i]) {
                return "no_material";
            }
        }
        return null;
    }

    @Nullable
    private String problem() {
        return problem(items.getStackInSlot(SLOT_MEMORY), selected, materials());
    }

    private ItemStack[] materials() {
        ItemStack[] out = new ItemStack[MATERIALS];
        for (int i = 0; i < MATERIALS; i++) {
            out[i] = items.getStackInSlot(SLOT_CIRCUIT + i);
        }
        return out;
    }

    // ------------------------------------------------------------------ 毎 tick

    public static void serverTick(Level level, BlockPos pos, BlockState state, AndroidUpgradeBenchBlockEntity be) {
        be.tick((ServerLevel) level, state);
    }

    private void tick(ServerLevel level, BlockState state) {
        boolean lit = false;
        if (working) {
            if (problem() != null) {
                stop();                                   // メモリか材料を抜いた・足りなくなった
            } else {
                int next = AndroidUpgrades.of(items.getStackInSlot(SLOT_MEMORY)).tier() + 1;
                int perTick = Mth.ceil(fe(next) / (double) DURATION);
                if (energy.consume(perTick)) {
                    lit = true;
                    if (++progress >= DURATION) {
                        finish(level);
                    } else if (progress % 10 == 0) {
                        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, worldPosition.getX() + 0.5, worldPosition.getY() + 1.05,
                                worldPosition.getZ() + 0.5, 2, 0.2, 0.02, 0.2, 0.01);
                    }
                    setChanged();
                }
            }
        }
        if (state.hasProperty(AbstractMachineBlock.LIT) && state.getValue(AbstractMachineBlock.LIT) != lit) {
            level.setBlock(worldPosition, state.setValue(AbstractMachineBlock.LIT, lit), 3);
        }
    }

    /** 進みがいっぱいになった: 材料を使い、メモリに1段の改良を記録する。 */
    private void finish(ServerLevel level) {
        ItemStack memory = items.getStackInSlot(SLOT_MEMORY).copy();
        AndroidUpgrades up = AndroidUpgrades.of(memory);
        int[] need = cost(up.tier() + 1);
        for (int i = 0; i < MATERIALS; i++) {
            if (need[i] > 0) {
                items.extractItem(SLOT_CIRCUIT + i, need[i], false);
            }
        }
        AndroidUpgrades.set(memory, up.raise(selected));
        items.setStackInSlot(SLOT_MEMORY, memory);
        progress = 0;
        working = false;
        level.playSound(null, worldPosition, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.8F, 1.4F);
        level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0F, 1.2F);
        level.sendParticles(ParticleTypes.END_ROD, worldPosition.getX() + 0.5, worldPosition.getY() + 1.1, worldPosition.getZ() + 0.5,
                12, 0.25, 0.15, 0.25, 0.02);
        setChanged();
    }

    private void stop() {
        working = false;
        progress = 0;
        setChanged();
    }

    // ------------------------------------------------------------------ 画面

    /** 画面のボタン。 */
    public void press(int id) {
        if (id >= BUTTON_SELECT && id < BUTTON_SELECT + AndroidUpgrades.ITEMS) {
            if (selected != id - BUTTON_SELECT) {
                selected = id - BUTTON_SELECT;
                stop();                                   // 項目を変えたら、始め直す
            }
        } else if (id == BUTTON_START && problem() == null) {
            working = true;
            setChanged();
        } else if (id == BUTTON_STOP) {
            stop();
        }
    }

    @Override
    public void openMenu(ServerPlayer player) {
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> new AndroidUpgradeBenchMenu(id, inv, worldPosition, items, data),
                Component.translatable(getBlockState().getBlock().getDescriptionId())), buf -> buf.writeBlockPos(worldPosition));
    }

    public SinguloEnergyStorage energy() {
        return energy;
    }

    public ItemStackHandler items() {
        return items;
    }

    /** 外（ホッパー・パイプ）から: 材料とメモリを入れられる。取り出せるのは、改良していない時のメモリだけ。 */
    public IItemHandler automationItems() {
        return new IItemHandler() {
            @Override
            public int getSlots() {
                return SLOTS;
            }

            @Override
            public ItemStack getStackInSlot(int slot) {
                return items.getStackInSlot(slot);
            }

            @Override
            public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return items.insertItem(slot, stack, simulate);
            }

            @Override
            public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return slot == SLOT_MEMORY && !working ? items.extractItem(slot, amount, simulate) : ItemStack.EMPTY;
            }

            @Override
            public int getSlotLimit(int slot) {
                return items.getSlotLimit(slot);
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return items.isItemValid(slot, stack);
            }
        };
    }

    public int selected() {
        return selected;
    }

    public int progress() {
        return progress;
    }

    public boolean working() {
        return working;
    }

    @Override
    public void onBroken(Level level) {
        for (int i = 0; i < SLOTS; i++) {
            Block.popResource(level, worldPosition, items.getStackInSlot(i));
            items.setStackInSlot(i, ItemStack.EMPTY);
        }
    }

    // ------------------------------------------------------------------ 保存

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("energy", energy.getEnergyStored());
        tag.put("items", items.serializeNBT(registries));
        tag.putInt("selected", selected);
        tag.putInt("progress", progress);
        tag.putBoolean("working", working);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        energy.setEnergy(tag.getInt("energy"));
        CompoundTag inv = tag.getCompound("items");
        inv.putInt("Size", SLOTS);
        items.deserializeNBT(registries, inv);
        selected = tag.contains("selected") ? Mth.clamp(tag.getInt("selected"), -1, AndroidUpgrades.ITEMS - 1) : -1;
        progress = Mth.clamp(tag.getInt("progress"), 0, DURATION);
        working = tag.getBoolean("working");
    }
}
