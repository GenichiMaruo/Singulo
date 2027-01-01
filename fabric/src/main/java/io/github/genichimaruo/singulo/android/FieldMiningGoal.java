package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.fabric.ShieldTower;
import java.util.EnumSet;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** One unenchanted mining upgrade, plain stone and a dedicated base carry slot. */
final class FieldMiningGoal extends Goal {
    private final RuinAndroid unit;
    private FieldWorkshop console;
    private CompoundTag order;
    private BlockPos target, rescued;
    private int travel, digging;
    private static final int COST = 6;
    private final ItemStack tool = new ItemStack(Items.DIAMOND_PICKAXE);

    FieldMiningGoal(RuinAndroid unit) {
        this.unit = unit;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    static ListTag inventory(RuinAndroid unit) {
        return unit.work.assignment().getCompound("items").getList("Items", Tag.TAG_COMPOUND);
    }

    static boolean miningTool(ItemStack stack) {
        return stack.getItem() instanceof AndroidMiningUpgradeItem && !stack.isEnchanted() && stack.getCount() == 1;
    }

    static boolean equipped(RuinAndroid unit) {
        for (var entry : inventory(unit)) {
            var slot = (CompoundTag) entry;
            int id = slot.getByte("Slot");
            if (id != 4 && id != 34) continue;
            var item = ItemStack.parse(unit.registryAccess(), slot).orElse(ItemStack.EMPTY);
            if (miningTool(item)) return true;
        }
        return false;
    }

    private static CompoundTag lease(RuinAndroid unit) {
        return unit.work.assignment().getCompound("work_state");
    }

    // Fail closed if the reserved slot is occupied by anything except exactly this order's cargo.
    static ItemStack cargo(RuinAndroid unit) {
        int slot = lease(unit).getInt("cargo_slot");
        if (slot < 5 || slot >= 10) return null;
        ItemStack stack = ItemStack.EMPTY;
        for (var entry : inventory(unit)) {
            var raw = (CompoundTag) entry;
            if (raw.getByte("Slot") != slot) continue;
            if (!stack.isEmpty()) return null;
            stack = ItemStack.parse(unit.registryAccess(), raw).orElse(ItemStack.EMPTY);
            if (!ItemStack.isSameItemSameComponents(stack, new ItemStack(Items.COBBLESTONE))) return null;
        }
        return stack.getCount() == lease(unit).getInt("collected") ? stack : null;
    }

    static boolean releaseCargo(RuinAndroid unit, ItemStack expected) {
        var held = cargo(unit);
        if (held == null || held.isEmpty() || !ItemStack.matches(held, expected)) return false;
        clearLease(unit);
        return true;
    }

    static void clearLease(RuinAndroid unit) {
        int slot = lease(unit).getInt("cargo_slot");
        inventory(unit).removeIf(entry -> ((CompoundTag) entry).getByte("Slot") == slot);
        var data = unit.work.assignment();
        data.remove("work_console");
        data.remove("work_order");
        data.remove("work_state");
    }

    @Override public boolean canUse() {
        if (!(unit.level() instanceof ServerLevel level)) return false;
        var at = NbtUtils.readBlockPos(unit.work.assignment(), "work_console").orElse(null);
        if (at == null || !level.isLoaded(at) || !lease(unit).hasUUID("work_console_identity")
                || !level.dimension().location().toString().equals(lease(unit).getString("dimension"))) return false;
        java.util.UUID identity = lease(unit).getUUID("work_console_identity");
        int id = unit.work.assignment().getInt("work_order");
        if (!(level.getBlockEntity(at) instanceof FieldWorkshop node) || !node.owns(identity, id, unit)) {
            if (unit.tickCount % 20 == 0) FieldMenu.recover(unit, identity, id);
            return false;
        }
        var job = node.job(unit);
        if (job == null) return false;
        console = node;
        order = job;
        return true;
    }

    @Override public boolean canContinueToUse() { return console != null && console.job(unit) == order; }
    @Override public boolean requiresUpdateEveryTick() { return true; }
    @Override public void stop() {
        unit.getNavigation().stop();
        console = null;
        order = null;
        target = rescued = null;
        travel = digging = 0;
    }

    private BlockPos find(ServerLevel level) {
        var step = order.getCompound("mine");
        if (step.getInt("kind") != 2 || !step.contains("pos", Tag.TAG_LONG) || !step.contains("corner", Tag.TAG_LONG)
                || !level.dimension().location().toString().equals(step.getString("dimension"))) return null;
        var a = BlockPos.of(step.getLong("pos"));
        var b = BlockPos.of(step.getLong("corner"));
        if (Math.abs(a.getX()-b.getX()) >= 16 || Math.abs(a.getY()-b.getY()) >= 16 || Math.abs(a.getZ()-b.getZ()) >= 16)
            return null;
        BlockPos best = null;
        for (var pos : BlockPos.betweenClosed(a, b)) {
            if (!level.isLoaded(pos) || !level.getBlockState(pos).is(Blocks.STONE)
                    || pos.equals(unit.blockPosition().below()) || !level.getWorldBorder().isWithinBounds(pos)) continue;
            if (best == null || pos.getY() > best.getY() || pos.getY() == best.getY()
                    && unit.distanceToSqr(pos.getCenter()) < unit.distanceToSqr(best.getCenter())) best = pos.immutable();
        }
        return best;
    }

    private boolean approach(ServerLevel level, BlockPos at, boolean mine) {
        double distance = (mine ? unit.getEyePosition() : unit.position()).distanceToSqr(at.getCenter());
        boolean reach = distance <= 16;
        if (reach && (!mine || distance <= 4 || digging > 0 || travel >= 600
                || (travel > 0 && unit.getNavigation().isDone()))) {
            travel = 0;
            unit.getNavigation().stop();
            return true;
        }
        digging = 0;
        if (++travel > 600) {
            travel = 0;
            if (!at.equals(rescued) && unit.workReturn().rescueWorker(level, unit, console.getBlockPos())) rescued = at;
        } else if (travel % 10 == 1) {
            var path = unit.getNavigation().createPath(at, 1);
            if (path != null) unit.getNavigation().moveTo(path, 1.0);
        }
        return false;
    }

    @Override public void tick() {
        if (!canContinueToUse() || !(unit.level() instanceof ServerLevel level)
                || !(level.getPlayerByUUID(unit.owner()) instanceof ServerPlayer owner)
                || !owner.isAlive() || owner.isSpectator()) return;
        var held = cargo(unit);
        if (held == null || held.getCount() != order.getLong("collected")) return;
        if (held.getCount() == order.getLong("count")) {
            var at = NbtUtils.readBlockPos(order, "destination").orElse(null);
            if (at != null && level.isLoaded(at) && approach(level, at, false)) console.deliver(unit, order, held);
            return;
        }
        if (unit.charge() < COST) return;
        if (target == null) {
            if (unit.tickCount % 5 != 0) return;
            target = find(level);
            if (target == null) return;
            unit.workReturn().departForWork();
        }
        if (!level.isLoaded(target) || !level.getBlockState(target).is(Blocks.STONE)
                || unit.blockPosition().below().equals(target)) {
            target = null;
            digging = travel = 0;
            return;
        }
        if (!approach(level, target, true)) return;
        var state = level.getBlockState(target);
        int ticks = Math.max(2, (int) Math.ceil(state.getDestroySpeed(level, target) * 30 / tool.getDestroySpeed(state)));
        if (++digging < ticks) return;
        digging = 0;
        if (!level.mayInteract(owner, target) || !owner.mayUseItemAt(target, Direction.UP, tool)
                || ShieldTower.locked(level, target, owner)
                || !PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, owner, target, state, null)) return;
        var drops = Block.getDrops(state, level, target, null, unit, tool);
        if (drops.size() != 1 || drops.getFirst().getCount() != 1
                || !ItemStack.isSameItemSameComponents(drops.getFirst(), new ItemStack(Items.COBBLESTONE))) return;
        var fresh = cargo(unit);
        if (fresh == null || !ItemStack.matches(held, fresh) || !canContinueToUse() || unit.charge() < COST
                || level.getBlockState(target) != state || held.getCount() >= drops.getFirst().getMaxStackSize()) return;
        int count = held.getCount() + 1;
        var saved = (CompoundTag) drops.getFirst().copyWithCount(count).save(unit.registryAccess());
        byte slot = (byte) lease(unit).getInt("cargo_slot");
        saved.putByte("Slot", slot);
        if (!level.destroyBlock(target, false, unit)) return;
        var list = inventory(unit);
        list.removeIf(entry -> ((CompoundTag) entry).getByte("Slot") == slot);
        list.add(saved);
        lease(unit).putInt("collected", count);
        order.putLong("collected", count);
        console.setChanged();
        unit.spend(COST);
        target = null;
        rescued = null;
    }
}
