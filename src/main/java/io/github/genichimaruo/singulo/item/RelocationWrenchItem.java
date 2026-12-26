package io.github.genichimaruo.singulo.item;

import io.github.genichimaruo.singulo.cable.ConduitCover;
import io.github.genichimaruo.singulo.machine.*;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.CommonHooks;

/**
 * Relocates processing machines whose complete state is saved by MachineBlockEntity.
 *
 * <p>Two modes, switched by sneak-using the wrench in the air: relocation (sneak-use a device to pack it) and
 * cable removal (use a cable to take it back at once, sneak-use to take the whole connected run of that cable,
 * and left-click breaks cables instantly).
 */
public final class RelocationWrenchItem extends SinguloItem {
    public static final int MODE_RELOCATE = 0, MODE_CABLE = 1;
    private static final Direction[] SIDES = Direction.values();
    private static final String MODE_KEY = "wrench_mode";
    /** Upper bound for one sneak-use in cable mode, so a huge grid is not removed by accident. */
    public static final int MAX_CABLE_RUN = 64;
    // Explicitly audited save/load pairs. Do not infer support from arbitrary block inheritance.
    private static final java.util.Set<Class<?>> DEVICES = java.util.Set.of(
            ThermoelectricGeneratorBlockEntity.class, SmesCellBlockEntity.class, SmesCellBlockEntity.Module.class,
            HydrogenFuelCellBlockEntity.class, CryogenicTurbineBlockEntity.class, MuonFusionReactorBlockEntity.class,
            CosmicMuonCollectorBlockEntity.class, ProbeStationBlockEntity.class, DegenerateFurnaceBlockEntity.class,
            io.github.genichimaruo.singulo.multiblock.StrangeMatterCollectorBlockEntity.class,
            QuantumHeatEngineBlockEntity.class, InertialStabilizerBlockEntity.class,
            ShieldTowerBlockEntity.class, TiplerCylinderBlockEntity.class,
            WorldlineAnchorBlockEntity.class, AdvancedWorldlineAnchorBlockEntity.class,
            io.github.genichimaruo.singulo.cosmic.CosmicChamberBlockEntity.class);

    public RelocationWrenchItem(Properties properties, int stage) {
        super(properties.stacksTo(1), stage, false);
    }

    public static int mode(ItemStack wrench) {
        var data = wrench.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getIntOr(MODE_KEY, 0) == MODE_CABLE ? MODE_CABLE : MODE_RELOCATE;
    }

    public static void setMode(ItemStack wrench, int mode) {
        net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA, wrench, t -> t.putInt(MODE_KEY, mode));
    }

    /** Sneak-use in the air switches the mode. */
    @Override
    public net.minecraft.world.InteractionResult use(net.minecraft.world.level.Level level,
            net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand) {
        ItemStack wrench = player.getItemInHand(hand);
        if (!player.isSecondaryUseActive()) return io.github.genichimaruo.singulo.compat.Interactions.pass(wrench);
        if (!level.isClientSide()) {
            int next = mode(wrench) == MODE_CABLE ? MODE_RELOCATE : MODE_CABLE;
            setMode(wrench, next);
            player.sendOverlayMessage(Component.translatable("item.singulo.relocation_wrench.mode." + next));
            level.playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(),
                    net.minecraft.sounds.SoundSource.PLAYERS, 0.4F, next == MODE_CABLE ? 1.4F : 1.0F);
        }
        return io.github.genichimaruo.singulo.compat.Interactions.sidedSuccess(wrench, level.isClientSide());
    }

    /** Cable mode breaks cables instantly with a left click. */
    @Override
    public float getDestroySpeed(ItemStack wrench, net.minecraft.world.level.block.state.BlockState state) {
        return mode(wrench) == MODE_CABLE && isConduit(state.getBlock())
                ? 1000F : super.getDestroySpeed(wrench, state);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, java.util.List<Component> tooltip,
                                net.minecraft.world.item.TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        int mode = mode(stack);
        tooltip.add(Component.translatable("item.singulo.relocation_wrench.mode." + mode)
                .withStyle(mode == MODE_CABLE ? net.minecraft.ChatFormatting.GOLD : net.minecraft.ChatFormatting.AQUA));
        tooltip.add(Component.translatable("item.singulo.relocation_wrench.hint." + mode).withStyle(net.minecraft.ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.singulo.relocation_wrench.switch").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack wrench, UseOnContext context) {
        var player = context.getPlayer();
        var level = context.getLevel();
        var pos = context.getClickedPos();
        if (player != null && mode(wrench) == MODE_CABLE) return removeCables(wrench, context);
        if (player == null || !player.isSecondaryUseActive()) return InteractionResult.PASS;
        if (isConduit(level.getBlockState(pos).getBlock())) return removeCover(wrench, context);
        var be = level.getBlockEntity(pos);
        if (!(be instanceof MachineBlockEntity) && (be == null || !DEVICES.contains(be.getClass()))) return InteractionResult.PASS;
        var state = level.getBlockState(pos);
        if (state.getDestroySpeed(level, pos) < 0 || !player.mayBuild() || !level.mayInteract(player, pos)
                || !player.mayUseItemAt(pos, context.getClickedFace(), wrench)) return InteractionResult.FAIL;
        ItemStack packed = new ItemStack(state.getBlock());
        if (packed.isEmpty()) return InteractionResult.FAIL;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!mayBreak(level, pos, player, state)) return InteractionResult.FAIL;
        // Close menus before taking the snapshot, including other players viewing the same device.
        for (var viewer : level.players()) {
            var menu = viewer.containerMenu;
            boolean viewing = menu instanceof MachineMenu m0 && m0.pos().equals(pos)
                    || menu instanceof CatalystDeviceMenu m1 && m1.pos().equals(pos)
                    || menu instanceof GeneratorSlotsMenu m2 && m2.pos().equals(pos)
                    || menu instanceof SmesMenu m3 && m3.pos().equals(pos)
                    || menu instanceof ThermoelectricGeneratorMenu m4 && m4.pos().equals(pos)
                    || menu instanceof DeviceMenu m5 && m5.pos().equals(pos)
                    || menu instanceof io.github.genichimaruo.singulo.cosmic.CosmicMenu m6 && m6.pos().equals(pos);
            if (viewing) viewer.closeContainer();
        }
        if (be instanceof io.github.genichimaruo.singulo.cosmic.CosmicChamberBlockEntity chamber) chamber.retireForRemoval();
        var tag = be.saveCustomOnly(level.registryAccess());
        if (be instanceof WorldlineAnchorBlockEntity anchor) {
            // Radius is a ticket cache for the OLD position, rather than a user setting.
            tag.putInt("radius", -1);
            anchor.prepareForRelocation();
        }
        packed.set(DataComponents.BLOCK_ENTITY_DATA, net.minecraft.world.item.component.TypedEntityData.of(be.getType(), tag));
        packed.set(DataComponents.MAX_STACK_SIZE, 1);
        // setRemoved disconnects multiblock ports. Removing the BE before the block prevents
        // AbstractMachineBlock.onRemove from also dropping the serialized inventory.
        level.removeBlockEntity(pos);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        // Inventory.add discards overflow for creative players; preserve filled machines there too.
        int slot = player.getInventory().getFreeSlot();
        if (slot >= 0) {
            player.getInventory().setItem(slot, packed);
            player.getInventory().setChanged();
        } else {
            player.drop(packed, false);
        }
        player.sendOverlayMessage(Component.translatable("item.singulo.relocation_wrench.packed"));
        return InteractionResult.CONSUME;
    }

    /** A break listener can replace the target or its inlay without canceling the event. */
    private static boolean mayBreak(Level level, BlockPos pos, Player player, BlockState state) {
        if (!(player instanceof ServerPlayer serverPlayer)) return false;
        var be = level.getBlockEntity(pos);
        // Uncovered 26.1.2 conduits can have no block entity; recheck null identity too.
        var cover = be instanceof ConduitCover.Holder holder ? holder : null;
        var inlay = cover == null ? null : cover.coverState();
        return !CommonHooks.fireBlockBreak(level, serverPlayer.gameMode.getGameModeForPlayer(), serverPlayer, pos, state).isCanceled()
                && LoadedChunks.state(level, pos) == state && level.getBlockEntity(pos) == be
                && (cover == null || cover.coverState() == inlay);
    }

    /**
     * Cable mode: use takes back the clicked cable, sneak-use the connected run of the same cable (up to
     * {@link #MAX_CABLE_RUN}). The cables go straight into the inventory (dropped at the player when full);
     * creative players get nothing back, as with breaking.
     */
    private static InteractionResult removeCables(ItemStack wrench, UseOnContext context) {
        var player = context.getPlayer();
        var level = context.getLevel();
        var start = context.getClickedPos();
        var state = LoadedChunks.state(level, start);
        if (state == null || !isConduit(state.getBlock())) return InteractionResult.PASS;
        Block cable = state.getBlock();
        if (!player.mayBuild() || !level.mayInteract(player, start)
                || !player.mayUseItemAt(start, context.getClickedFace(), wrench)) return InteractionResult.FAIL;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        List<BlockPos> run = player.isSecondaryUseActive()
                ? connectedRun(level, start, cable) : List.of(start);
        int removed = 0;
        BlockPos locked = null;
        for (var pos : run) {
            var current = LoadedChunks.state(level, pos);
            if (current == null || !current.is(cable) || !level.mayInteract(player, pos)
                    || !player.mayUseItemAt(pos, context.getClickedFace(), wrench)) continue;
            // 掘るのに道具の要るブロックを入れたカバーは、破壊イベントを飛ばさずにスキップする（その道具で先にブロックを外す）
            if (io.github.genichimaruo.singulo.cable.ConduitCover.locked(level, pos, player)) {
                if (locked == null) locked = pos;
                continue;
            }
            if (!mayBreak(level, pos, player, current)) continue;
            // 枠だけのカバーは、ケーブルだけを外して枠を置いたまま残す（枠を置いてからケーブルを入れたのと逆）
            if (io.github.genichimaruo.singulo.cable.ConduitCover.leaveFrame(level, pos)) {
                removed++;
                continue;
            }
            // ブロック入りのカバー（枠とはめ込んだブロック）は、ケーブルと一緒に持ち物へ（創造モードでも返す。ケーブルと違って作った物なので）
            io.github.genichimaruo.singulo.cable.ConduitCover.strip(level, pos).forEach(s -> give(player, s));
            if (level.removeBlock(pos, false)) removed++;
        }
        if (locked != null) io.github.genichimaruo.singulo.cable.ConduitCover.tellLocked(level, locked, player);
        if (removed == 0) return InteractionResult.FAIL;
        level.playSound(null, start, state.getSoundType(level, start, player).getBreakSound(),
                net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.0F);
        if (!player.getAbilities().instabuild) {
            int left = removed;
            while (left > 0) {
                ItemStack back = new ItemStack(cable, Math.min(left, 64));
                left -= back.getCount();
                if (!player.getInventory().add(back) && !back.isEmpty()) player.drop(back, false);
            }
        }
        if (run.size() > 1) {
            player.sendOverlayMessage(Component.translatable("item.singulo.relocation_wrench.cables_removed", removed));
        }
        return InteractionResult.CONSUME;
    }

    /**
     * 移設モードで、ケーブル・パイプをスニークして右クリック: カバーを1つ外す（はめ込んだブロック → 枠の順）。外した物は持ち物へ
     * （いっぱいなら足元へ）。カバーがなければ何もしない。
     */
    private static InteractionResult removeCover(ItemStack wrench, UseOnContext context) {
        var player = context.getPlayer();
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var state = level.getBlockState(pos);
        if (ConduitCover.of(state) == ConduitCover.State.NONE) return InteractionResult.PASS;
        if (!player.mayBuild() || !level.mayInteract(player, pos)
                || !player.mayUseItemAt(pos, context.getClickedFace(), wrench)) return InteractionResult.FAIL;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        // 掘るのに道具の要るブロックは、それを掘れる道具で壊さないと外せない（レンチはその道具ではない）
        if (io.github.genichimaruo.singulo.cable.ConduitCover.locked(level, pos, player)) {
            io.github.genichimaruo.singulo.cable.ConduitCover.tellLocked(level, pos, player);
            return InteractionResult.FAIL;
        }
        if (!mayBreak(level, pos, player, state)) return InteractionResult.FAIL;
        ItemStack back = io.github.genichimaruo.singulo.cable.ConduitCover.takeOne(level, pos);
        if (back.isEmpty()) return InteractionResult.FAIL;
        level.playSound(null, pos, net.minecraft.sounds.SoundEvents.CHAIN_BREAK, net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.1F);
        give(player, back);
        return InteractionResult.CONSUME;
    }

    private static void give(net.minecraft.world.entity.player.Player player, ItemStack stack) {
        if (!player.getInventory().add(stack) && !stack.isEmpty()) player.drop(stack, false);
    }

    /** 撤去モードで外せる電線・液体パイプ・人工空パネル接続ケーブル・映像ケーブル。 */
    static boolean isConduit(Block block) {
        return io.github.genichimaruo.singulo.cable.ConduitCover.isConduit(block);
    }

    /** 同種のケーブルを近い順に最大64本。結果の一覧を探索待ちの列にも使う。 */
    public static List<BlockPos> connectedRun(Level level, BlockPos start, Block cable) {
        var first = LoadedChunks.state(level, start);
        if (first == null || !first.is(cable) || !isConduit(cable)) return List.of();
        var out = new ArrayList<BlockPos>();
        var seen = new LongOpenHashSet();
        var next = new BlockPos.MutableBlockPos();
        out.add(start.immutable());
        seen.add(start.asLong());
        for (int i = 0; i < out.size(); i++) {
            for (var dir : SIDES) {
                next.setWithOffset(out.get(i), dir);
                if (!seen.add(next.asLong())) continue;
                var state = LoadedChunks.state(level, next);
                if (state == null || !state.is(cable)) continue;
                out.add(next.immutable());
                if (out.size() == MAX_CABLE_RUN) return out;
            }
        }
        return out;
    }
}
