package io.github.genichimaruo.singulo.gravity;

import io.github.genichimaruo.singulo.fabric.ShieldTower;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

import static io.github.genichimaruo.singulo.gravity.FabricGravityLift.*;
import static io.github.genichimaruo.singulo.gravity.FabricGravityLiftBlock.*;

public final class GravityLiftMenu extends AbstractContainerMenu {
    public static final int BUTTON_FLOW = 0, BUTTON_ANGLE = 1, BUTTON_LOWER = 2, BUTTON_RAISE = 3,
            BUTTON_LOWER_4 = 4, BUTTON_RAISE_4 = 5, BUTTON_SLOWER = 6, BUTTON_FASTER = 7, BUTTON_STYLE = 8;
    public static MenuType<GravityLiftMenu> TYPE;
    private final BlockPos pos;
    private final FabricGravityLift lift;
    private final SyncedInts data;

    static void register() {
        TYPE = Registry.register(BuiltInRegistries.MENU, SinguloFabric.id("gravity_lift"),
                new ExtendedScreenHandlerType<>((id, inv, pos) -> new GravityLiftMenu(id, pos, null), BlockPos.STREAM_CODEC));
    }

    GravityLiftMenu(int id, BlockPos pos, FabricGravityLift lift) {
        super(TYPE, id);
        this.pos = pos;
        this.lift = lift;
        data = lift == null ? SyncedInts.client(COUNT) : SyncedInts.server(COUNT, index -> switch (index) {
            case D_ENERGY -> (int) lift.energy.amount;
            case D_CAPACITY -> CAPACITY;
            case D_LENGTH -> lift.length;
            case D_LIMIT -> lift.limit;
            case D_CARRIED -> lift.carried;
            case D_SPEED -> lift.speed;
            case D_STYLE -> lift.style;
            case D_FLAGS -> {
                var state = lift.getBlockState();
                yield (state.getValue(REVERSE) ? F_REVERSE : 0) | (state.getValue(ANGLED) ? F_ANGLED : 0)
                        | (state.getValue(FACING).getAxis().isHorizontal() ? F_SIDEWAYS : 0)
                        | (state.getValue(POWERED) ? F_POWERED : 0) | (state.getValue(LIT) ? F_LIT : 0);
            }
            default -> 0;
        });
        addDataSlots(data);
    }

    public int value(int index) { return data.getInt(index); }
    public boolean flag(int bit) { return (value(D_FLAGS) & bit) != 0; }
    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }

    static boolean allowed(ServerPlayer player, FabricGravityLift lift) {
        var level = player.serverLevel();
        var pos = lift.getBlockPos();
        return !player.isSpectator() && player.isAlive() && !lift.isRemoved() && level.getBlockEntity(pos) == lift
                && player.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) <= 64
                && level.mayInteract(player, pos) && !ShieldTower.locked(level, pos, player);
    }

    @Override public boolean stillValid(Player player) {
        return lift == null ? player.level().isClientSide : player instanceof ServerPlayer sp && allowed(sp, lift);
    }

    @Override public boolean clickMenuButton(Player player, int id) {
        if (!(player instanceof ServerPlayer sp) || !stillValid(sp) || sp.containerMenu != this) return false;
        var level = sp.serverLevel();
        var state = lift.getBlockState();
        long now = level.getGameTime();
        if (lift.lastPress == now) return false;
        switch (id) {
            case BUTTON_FLOW -> level.setBlock(pos, state.cycle(REVERSE), Block.UPDATE_ALL);
            case BUTTON_ANGLE -> {
                if (state.getValue(FACING).getAxis().isVertical()) return false;
                level.setBlock(pos, state.cycle(ANGLED), Block.UPDATE_ALL);
            }
            case BUTTON_LOWER, BUTTON_RAISE, BUTTON_LOWER_4, BUTTON_RAISE_4 -> {
                int by = switch (id) { case BUTTON_LOWER -> -1; case BUTTON_RAISE -> 1; case BUTTON_LOWER_4 -> -4; default -> 4; };
                int next = Mth.clamp(lift.limit + by, 1, MAX_LENGTH);
                if (next == lift.limit) return false;
                lift.limit = next;
            }
            case BUTTON_SLOWER, BUTTON_FASTER -> {
                int next = Mth.clamp(lift.speed + (id == BUTTON_FASTER ? 1 : -1), 0, SPEEDS.length - 1);
                if (next == lift.speed) return false;
                lift.speed = next;
                level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
            }
            case BUTTON_STYLE -> {
                lift.style = (lift.style + 1) % STYLES;
                level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
            }
            default -> { return false; }
        }
        lift.lastPress = now;
        lift.setChanged();
        lift.rescanSoon();
        level.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, .35F, 1.5F);
        return true;
    }
}
