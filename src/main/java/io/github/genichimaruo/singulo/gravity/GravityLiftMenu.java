package io.github.genichimaruo.singulo.gravity;

import io.github.genichimaruo.singulo.machine.BlockEntityMenu;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * 重力リフトの画面（0.26.0）。物の欄はなく、流れの向き・斜め・道の高さ・運ぶ速さ・光の見た目を変えるボタンと、様子（道の長さ・蓄電・運搬中）だけ。
 * 値は {@link SyncedInts} で1つの int を2つの枠に分けて送るので、読むときは {@link SyncedInts#getInt} で組み立て直す
 * （枠をそのまま読むと、高さが 1・旗が 0 に見えて、使えるボタンが灰色になる）。
 * ボタンは {@link #clickMenuButton} で受け、開いたときのブロックエンティティと距離・観戦者・守られた場所を確かめてから変える。
 */
public class GravityLiftMenu extends BlockEntityMenu {
    public static final int BUTTON_FLOW = 0, BUTTON_ANGLE = 1, BUTTON_LOWER = 2, BUTTON_RAISE = 3, BUTTON_LOWER_4 = 4, BUTTON_RAISE_4 = 5,
            BUTTON_SLOWER = 6, BUTTON_FASTER = 7, BUTTON_STYLE = 8;
    /** 画面を開いていられる距離（ブロック）。 */
    public static final double REACH = 8;

    private final BlockPos pos;
    private final SyncedInts data;

    public GravityLiftMenu(int containerId, Inventory inventory, BlockPos pos, SyncedInts data) {
        super(SinguloMenus.GRAVITY_LIFT.get(), containerId, inventory, pos);
        this.pos = pos;
        this.data = data;
        checkContainerDataCount(data, GravityLiftBlockEntity.COUNT);
        addDataSlots(data);
    }

    public static GravityLiftMenu client(int containerId, Inventory inventory, RegistryFriendlyByteBuf buf) {
        return new GravityLiftMenu(containerId, inventory, buf.readBlockPos(), SyncedInts.client(GravityLiftBlockEntity.COUNT));
    }

    public BlockPos pos() {
        return pos;
    }

    public int value(int index) {
        return data.getInt(index);
    }

    public boolean flag(int bit) {
        return (data.getInt(GravityLiftBlockEntity.D_FLAGS) & bit) != 0;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!(player instanceof ServerPlayer sp) || !(player.level() instanceof ServerLevel level) || !stillValid(player)
                || !(ownerEntity() instanceof GravityLiftBlockEntity lift)) {
            return false;
        }
        return GravityLiftBlock.press(level, lift.getBlockPos(), sp, lift, id);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return super.stillValid(player) && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= REACH * REACH;
    }
}
