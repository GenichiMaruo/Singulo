package io.github.genichimaruo.singulo.construction;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.PendingConstructionCargo;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.multiblock.AcceleratorControllerBlockEntity;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.CoolingTowerControllerBlockEntity;
import io.github.genichimaruo.singulo.multiblock.GlassPartBlock;
import io.github.genichimaruo.singulo.multiblock.MultiblockPart;
import io.github.genichimaruo.singulo.multiblock.PartBlock;
import io.github.genichimaruo.singulo.multiblock.Shapes;
import io.github.genichimaruo.singulo.multiblock.Structures;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Fallable;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.items.ItemStackHandler;

/** 整地は通常の建材をそのまま1個回収する。鉱石の採掘や容器の移動には使わない。 */
final class ConstructionRemoval {
    enum Result { REMOVED, BLOCKED, PROTECTED, FULL }

    private ConstructionRemoval() {}

    private static boolean vegetation(BlockState state) {
        return state.is(Blocks.SHORT_GRASS) || state.is(Blocks.FERN) || state.is(Blocks.DEAD_BUSH);
    }

    static boolean track(BlockState state) {
        return state.is(SinguloBlocks.ACCELERATOR_TUBE.get()) || state.is(SinguloBlocks.FOCUSING_MAGNET.get());
    }

    static boolean accelerator(BlockState state) {
        return track(state) || state.is(Blueprints.controllerBlock(Blueprints.Kind.PARTICLE_ACCELERATOR));
    }

    /** 空の冷却塔・加速器だけは、状態を持たない通常の部品として戻せるか、保存対象全体で照合する。 */
    private static boolean pristineController(ServerLevel level, BlockPos pos, BlockState state) {
        boolean tower = state.is(Blueprints.controllerBlock(Blueprints.Kind.COOLING_TOWER));
        if (!tower && !state.is(Blueprints.controllerBlock(Blueprints.Kind.PARTICLE_ACCELERATOR))) return false;
        if (state.getValue(AbstractMachineBlock.LIT) || state.getValue(AbstractMachineBlock.BOOSTED)
                || !(level.getBlockEntity(pos) instanceof MachineBlockEntity machine)
                || machine.isRemoved() || machine.status() == MachineBlockEntity.Status.RUNNING) return false;
        MachineBlockEntity fresh = tower ? new CoolingTowerControllerBlockEntity(pos, state)
                : new AcceleratorControllerBlockEntity(pos, state);
        if (machine.getClass() != fresh.getClass()) return false;
        var registries = level.registryAccess();
        var saved = machine.saveWithoutMetadata(registries);
        // 初期設定でも形成直後に材料不要の液体窒素が自動選択される。進捗や手動設定は比較から外さない。
        if (tower && "singulo:cryogenic_cooling_tower/liquid_nitrogen".equals(saved.getString("recipe"))) saved.remove("recipe");
        var initial = fresh.saveWithoutMetadata(registries);
        // 材料を取り出して空に戻しても最終搬入出時刻だけは残る。中身自体は両方の保存データで照合する。
        saved.remove("inputs_changed_at");
        initial.remove("inputs_changed_at");
        return saved.equals(initial);
    }

    /** 仮設床や先に外した部品で未形成になっても、元のコントローラーが残っていれば保護する。 */
    static boolean towerSafe(ServerLevel level, BlockPos controller) {
        if (!level.isLoaded(controller)) return false;
        var state = level.getBlockState(controller);
        if (!state.is(Blueprints.controllerBlock(Blueprints.Kind.COOLING_TOWER))
                && !state.is(Blueprints.controllerBlock(Blueprints.Kind.PARTICLE_ACCELERATOR))) return true;
        return pristineController(level, controller, state);
    }

    /** 追加動作を持つ派生ブロック・ポート・特殊な役割の部品を除く。 */
    private static boolean structurePart(BlockState state) {
        var block = state.getBlock();
        return block instanceof MultiblockPart part && part.role() == MultiblockPart.Role.STRUCTURE
                && (block.getClass() == PartBlock.class || block.getClass() == GlassPartBlock.class)
                && state.getProperties().isEmpty() && Blueprints.isPartBlock(block);
    }

    static boolean eligible(ServerLevel level, BlockPos pos, BlockState state) {
        return eligible(level, pos, state, null);
    }

    /** 承認時に機械と部品との対応を控える。撤去直前は現在の接続先も再確認する。 */
    static boolean eligible(ServerLevel level, BlockPos pos, BlockState state,
                            @Nullable BiConsumer<BlockPos, BlockPos> rememberTower) {
        if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos) || !level.isLoaded(pos)
                || state.isAir() || !state.getFluidState().isEmpty() || level.getBlockState(pos) != state
                || state.getDestroySpeed(level, pos) < 0 || state.is(Tags.Blocks.ORES)
                || state.is(Blocks.ANCIENT_DEBRIS) || state.is(Blocks.GILDED_BLACKSTONE)
                || state.is(Blocks.PETRIFIED_OAK_SLAB)) return false;
        var namespace = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace();
        if (!namespace.equals("minecraft") && !namespace.equals(Singulo.MODID)) return false;
        if (vegetation(state)) return level.getBlockEntity(pos) == null;
        if (!(state.getBlock().asItem() instanceof BlockItem item) || item.getBlock() != state.getBlock()
                || !item.isEnabled(level.enabledFeatures())) return false;
        boolean entity = state.hasBlockEntity() || level.getBlockEntity(pos) != null;
        if (entity || namespace.equals(Singulo.MODID)) {
            BlockPos controller = pos;
            if (!entity) {
                boolean rail = track(state);
                if (!rail && !structurePart(state)) return false;
                // 冷却塔の外壁を共有する別の塔が、未読込のため未形成に見える場合は撤去しない。
                if (!rail && !towerAreaLoaded(level, pos, state)) return false;
                var controls = rail ? Structures.trackControllers(level, pos) : Blueprints.controllersOf(level, pos);
                if (controls == null || controls.size() > 1) return false;
                if (controls.isEmpty()) return true;
                controller = controls.iterator().next();
            }
            if (!pristineController(level, controller, level.getBlockState(controller))) return false;
            if (rememberTower != null) rememberTower.accept(pos, controller);
            return true;
        }
        // 記録可能な状態のうち、整地で回収してよい通常建材と地形だけを扱う。
        return RecordedStructure.ordinaryMaterial(state) || state.is(Blocks.SAND) || state.is(Blocks.RED_SAND)
                || state.is(Blocks.GRAVEL) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.PODZOL)
                || state.is(Blocks.MYCELIUM) || state.is(Blocks.ROOTED_DIRT) || state.is(Blocks.MUD)
                || state.is(Blocks.MOSS_BLOCK) || state.is(Blocks.NETHERRACK) || state.is(Blocks.SOUL_SAND);
    }

    private static boolean towerAreaLoaded(ServerLevel level, BlockPos pos, BlockState state) {
        if (!state.is(SinguloBlocks.COOLING_TOWER_BASE.get()) && !state.is(SinguloBlocks.COOLING_TOWER_CASING.get())
                && !state.is(SinguloBlocks.COOLING_TOWER_GLASS.get()) && !state.is(SinguloBlocks.COOLING_TOWER_COOLANT_BAND.get())
                && !state.is(SinguloBlocks.COOLING_TOWER_RIM.get()) && !state.is(SinguloBlocks.COOLING_TOWER_GRATE.get())
                && !state.is(SinguloBlocks.HEAT_EXCHANGE_CORE.get())) return true;
        int reach = Shapes.tower(Shapes.TOWER_MIN_HEIGHT).width() - 1;
        return level.hasChunksAt(pos.offset(-reach, 0, -reach), pos.offset(reach, 0, reach));
    }

    /** 支えを失う可能性のある付属物は、保護判定を経ずに一緒に壊してしまわないよう残す。 */
    private static boolean safeNeighbors(ServerLevel level, BlockPos pos, BlockState state) {
        if (!level.hasChunksAt(pos.north().west(), pos.south().east())
                || !level.getEntitiesOfClass(BlockAttachedEntity.class, new AABB(pos).inflate(0.125)).isEmpty()) return false;
        for (var direction : Direction.values()) {
            var neighbor = pos.relative(direction);
            var other = level.getBlockState(neighbor);
            // 仮設床は隣のブロックを支えにしない。手すりや接続状態は撤去可否に影響させない。
            if (other.isAir() || other.getBlock() instanceof ConstructionScaffoldBlock) continue;
            if (!other.getFluidState().isEmpty()) return false;
            // コーラスフラワーは当たり判定が立方体でも、下のエンドストーンを失うと次の tick で壊れる。
            if (direction == Direction.UP && (other.getBlock() instanceof Fallable || other.is(Blocks.CHORUS_FLOWER))) return false;
            if (vegetation(other) && direction != Direction.UP) continue;
            if (other.is(Blocks.CHEST) || other.is(Blocks.TRAPPED_CHEST) || other.is(Blocks.ENDER_CHEST)) continue;
            if (other.getBlock() instanceof LeavesBlock && !other.getValue(LeavesBlock.PERSISTENT)
                    && (state.is(BlockTags.LOGS) || state.getBlock() instanceof LeavesBlock
                    && state.getValue(LeavesBlock.DISTANCE) < other.getValue(LeavesBlock.DISTANCE))) return false;
            if (!other.isCollisionShapeFullBlock(level, neighbor) && !RecordedStructure.ordinaryMaterial(other)
                    && !other.is(Blocks.MUD)) return false;
        }
        return true;
    }

    private static boolean allowed(ServerLevel server, Player actor, BlockPos pos) {
        return server.mayInteract(actor, pos) && !ShieldTowerBlockEntity.locked(server, pos, actor)
                && !ShieldTowerBlockEntity.isActiveCrown(server, pos);
    }

    /** 設計図の枠を飛ばし、同種のスタックがあれば空き枠より先に使う。 */
    private static int destination(ItemStackHandler inventory, ItemStack item) {
        int empty = -1;
        int end = Math.min(inventory.getSlots(), ConstructionStationBlockEntity.SLOTS);
        for (int slot = 1; slot < end; slot++) {
            if (!inventory.insertItem(slot, item, true).isEmpty()) continue;
            if (!inventory.getStackInSlot(slot).isEmpty()) return slot;
            if (empty == -1) empty = slot;
        }
        return empty;
    }

    private static ItemStack recovery(BlockState state) {
        return vegetation(state) ? ItemStack.EMPTY : new ItemStack(state.getBlock());
    }

    static boolean hasRoom(ConstructionStorage storage, ItemStackHandler inventory, BlockState state, BooleanSupplier valid) {
        return hasRoom(storage, inventory, recovery(state), valid);
    }

    private static boolean hasRoom(ConstructionStorage storage, ItemStackHandler inventory, ItemStack item, BooleanSupplier valid) {
        return item.isEmpty() || destination(inventory, item) >= 0 || storage.deposit(item, true, valid).isEmpty();
    }

    static Result remove(ConstructionStorage storage, BlockPos pos, BlockState expected,
                         ItemStackHandler inventory, BooleanSupplier valid) {
        pos = pos.immutable();
        var server = storage.level();
        var owner = storage.owner();
        if (owner == null) return Result.PROTECTED;
        if (!valid.getAsBoolean() || !server.isLoaded(pos)) return Result.BLOCKED;
        var actor = FakePlayerFactory.get(server, new GameProfile(owner, "[Singulo]"));
        var item = recovery(expected);
        var original = server.getBlockEntity(pos);
        // 破壊イベントの前後に空きと対象を確認。本体に予備の空きがあれば外部への仮入庫を省ける。
        for (int pass = 0; pass < 2; pass++) {
            if (!valid.getAsBoolean()) return Result.BLOCKED;
            boolean room = hasRoom(storage, inventory, item, valid);
            // 収納の権限確認でも同じ代行プレイヤーが移動する。対象と作業指示も変わり得る。
            actor.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
            if (!valid.getAsBoolean() || server.captureBlockSnapshots || server.restoringBlockSnapshots
                    || !eligible(server, pos, expected) || server.getBlockEntity(pos) != original
                    || !safeNeighbors(server, pos, expected)) return Result.BLOCKED;
            if (!allowed(server, actor, pos)) return Result.PROTECTED;
            if (!room) return Result.FULL;
            if (pass == 0 && NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(server, pos, expected, actor)).isCanceled()) {
                return Result.PROTECTED;
            }
        }
        if (!server.destroyBlock(pos, false, actor) || server.getBlockState(pos).is(expected.getBlock())) return Result.BLOCKED;
        if (!item.isEmpty()) {
            // 実際の入庫は破壊成功後のみ。隣接更新で収納や本体が失われても現物を保存する。
            var rest = storage.deposit(item, false, valid);
            if (!rest.isEmpty() && valid.getAsBoolean()) {
                int slot = destination(inventory, rest);
                if (slot >= 0) rest = inventory.insertItem(slot, rest, false);
            }
            if (!rest.isEmpty()) PendingConstructionCargo.get(server.getServer()).keep(owner, rest);
        }
        return Result.REMOVED;
    }
}
