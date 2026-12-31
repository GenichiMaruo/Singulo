package io.github.genichimaruo.singulo.tailor;

import io.github.genichimaruo.singulo.compat.LegacyBlockEntity;
import io.github.genichimaruo.singulo.compat.NbtCompat;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.recipe.AttireRecipe;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * アンドロイド仕立て台。アンドロイドの装飾と服を作る（{@link AttireRecipe}）。電力は使わない。
 * 並べた材料は台に残り（画面を閉じても、再読込しても消えない）、壊すと落とす。完成品は画面ごとに計算するだけで、保存しない。
 */
public class TailoringTableBlockEntity extends LegacyBlockEntity implements AbstractMachineBlock.MenuOpener, AbstractMachineBlock.BreakListener {
    public static final int SLOTS = AttireRecipe.GRID * AttireRecipe.GRID;

    private final SimpleContainer items = new SimpleContainer(SLOTS) {
        @Override
        public void setChanged() {
            super.setChanged();
            version++;
            TailoringTableBlockEntity.this.setChanged();
        }
    };
    /** 中身が変わるたびに増える（開いている画面が、完成品を計算し直すかどうかを決める）。 */
    private int version;
    private long lastSound = Long.MIN_VALUE;

    public TailoringTableBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.ANDROID_TAILORING_TABLE.get(), pos, state);
    }

    public SimpleContainer items() {
        return items;
    }

    int version() {
        return version;
    }

    /** できた物を取ったときの音（まとめて取っても、1 tick に1回だけ）。 */
    void playCrafted() {
        if (level != null && level.getGameTime() != lastSound) {
            lastSound = level.getGameTime();
            level.playSound(null, worldPosition, SoundEvents.UI_LOOM_TAKE_RESULT, SoundSource.BLOCKS, 1, 1);
        }
    }

    @Override
    public void openMenu(ServerPlayer player) {
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> new TailoringTableMenu(id, inv, worldPosition, items),
                Component.translatable(getBlockState().getBlock().getDescriptionId())), buf -> buf.writeBlockPos(worldPosition));
    }

    @Override
    public void onBroken(Level level) {
        for (int i = 0; i < SLOTS; i++) {
            Block.popResource(level, worldPosition, items.removeItemNoUpdate(i));
        }
    }

    public boolean stillValid(Player player) {
        return level != null && level.getBlockEntity(worldPosition) == this && player.distanceToSqr(worldPosition.getCenter()) < 8 * 8;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        NonNullList<ItemStack> list = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
        for (int i = 0; i < SLOTS; i++) {
            list.set(i, items.getItem(i));
        }
        tag.put("items", NbtCompat.saveAllItems(new CompoundTag(), list, registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        NonNullList<ItemStack> list = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
        NbtCompat.loadAllItems(tag.getCompoundOrEmpty("items"), list, registries);
        for (int i = 0; i < SLOTS; i++) {
            items.setItem(i, list.get(i));
        }
    }
}
