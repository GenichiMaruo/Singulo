package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 作業指令台につなぐブロック（資材口・納品口・レシピ棚）の共通部分。
 * 作業指令台を記録した作業位置カードで右クリックすると、その指令台につながる（同じ指令台なら外れる）。
 * 何も持たずにシフト右クリックすると、どの指令台につながっているかをアクションバーに出す。
 */
public abstract class WorkLinkedBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity implements AbstractMachineBlock.MenuOpener, AbstractMachineBlock.BreakListener,
        AndroidEyes.Holder {
    final AdjacentItemStores adjacentItems = new AdjacentItemStores(this);

    @Override
    public void setRemoved() {
        adjacentItems.clear();
        super.setRemoved();
    }
    @Override
    public void clearRemoved() {
        super.clearRemoved();
        adjacentItems.clear();
    }

    /** 正面の顔（アンドロイドが使っている間は目を開ける）。 */
    protected final AndroidEyes eyes = new AndroidEyes();

    @Override
    public AndroidEyes eyes() {
        return eyes;
    }

    /** つながっている作業指令台（なければ null）。 */
    @Nullable
    private BlockPos console;

    protected WorkLinkedBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Nullable
    public BlockPos console() {
        return console;
    }

    /** つながっている作業指令台（読み込まれていなければ null）。 */
    @Nullable
    public WorkConsoleBlockEntity consoleEntity() {
        return console != null && level != null && LoadedChunks.blockEntity(level, console) instanceof WorkConsoleBlockEntity c
                && !c.isRemoved() ? c : null;
    }

    /** 開いた後の許可証変更と、指令台未読込の間も権限を維持する。 */
    public boolean mayOperate(net.minecraft.world.entity.player.Player player) {
        if (player.level().isClientSide() || console == null) {
            return true;
        }
        // 読み込みの途中で指令台を見失っても、リンクと操作権限は解除しない。
        if (level == null || !LoadedChunks.at(level, console)) return false;
        if (level.getBlockEntity(console) instanceof WorkConsoleBlockEntity linked) {
            return !linked.isRemoved() && linked.mayOperate(player);
        }
        setConsole(null);                       // 破壊を確認できたときだけ単独で使えるように戻す
        return true;
    }

    void setConsole(@Nullable BlockPos console) {
        this.console = console == null ? null : console.immutable();
        setChanged();
    }

    /** 種類（作業指令台の画面の一覧に出す）。 */
    public abstract WorkConsoleBlockEntity.LinkKind linkKind();

    @Override
    public boolean useItem(ServerPlayer player, ItemStack stack, InteractionHand hand) {
        if (!WorkLocationCardItem.isCard(stack)) {
            return false;
        }
        if (!mayOperate(player)) {
            player.sendOverlayMessage(Component.translatable("gui.singulo.work_console.locked"));
            return true;
        }
        BlockPos target = WorkLocationCardItem.pos(stack);
        if (target == null || !WorkLocationCardItem.sameDimension(stack, player.level())
                || !(LoadedChunks.blockEntity(player.level(), target) instanceof WorkConsoleBlockEntity c) || c.isRemoved()) {
            player.sendOverlayMessage(Component.translatable("message.singulo.work_link.not_console"));
            return true;
        }
        if (!c.mayOperate(player)) {
            player.sendOverlayMessage(Component.translatable("gui.singulo.work_console.locked"));
            return true;
        }
        if (target.equals(console)) {
            c.removeLink(worldPosition);
            setConsole(null);
            player.sendOverlayMessage(Component.translatable("message.singulo.work_link.removed"));
            return true;
        }
        if (!target.closerThan(worldPosition, WorkConsoleBlockEntity.LINK_RANGE)) {
            player.sendOverlayMessage(Component.translatable("message.singulo.work_link.too_far", (int) WorkConsoleBlockEntity.LINK_RANGE));
            return true;
        }
        WorkConsoleBlockEntity old = consoleEntity();
        if (old != null) {
            old.removeLink(worldPosition);
        }
        setConsole(target);
        c.addLink(worldPosition);
        player.sendOverlayMessage(Component.translatable("message.singulo.work_link.added", target.getX(), target.getY(), target.getZ()));
        return true;
    }

    @Override
    public void openMenu(ServerPlayer player) {
        if (player.isShiftKeyDown() || !openScreen(player)) {
            showLink(player);
        }
    }

    /** 画面を開く（画面がなければ false）。 */
    protected boolean openScreen(ServerPlayer player) {
        return false;
    }

    protected void showLink(ServerPlayer player) {
        player.sendOverlayMessage(console == null ? Component.translatable("message.singulo.work_link.none")
                : Component.translatable("message.singulo.work_link.info", console.getX(), console.getY(), console.getZ()));
    }

    /** 壊されたら、指令台の一覧から外れる。 */
    @Override
    public void onBroken(Level level) {
        WorkConsoleBlockEntity c = consoleEntity();
        if (c != null) {
            c.removeLink(worldPosition);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (console != null) {
            tag.put("console", io.github.genichimaruo.singulo.compat.NbtCompat.writeBlockPos(console));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        console = io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(tag, "console").orElse(null);
    }
}
