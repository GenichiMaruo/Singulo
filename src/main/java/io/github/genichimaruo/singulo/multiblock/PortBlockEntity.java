package io.github.genichimaruo.singulo.multiblock;

import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapability;

/**
 * 搬入出口。形成したコントローラが自分の位置を書き込み、壊れると消す（保存はせず、読み込み後の判定で付け直す）。
 */
public class PortBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity {
    @Nullable
    private BlockPos controller;

    public PortBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.PORT.get(), pos, state);
    }

    protected PortBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public void link(@Nullable BlockPos controller) {
        if (!java.util.Objects.equals(this.controller, controller)) {
            this.controller = controller == null ? null : controller.immutable();
            if (level != null) {
                level.invalidateCapabilities(worldPosition);
                // 先に敷いてあったケーブルにつなぎ直させる
                level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
                // クライアントにも知らせる（右クリックでコントローラーの画面を開くため）
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            }
        }
    }

    @Override
    public net.minecraft.nbt.CompoundTag getUpdateTag(net.minecraft.core.HolderLookup.Provider registries) {
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        if (controller != null) {
            tag.putLong("controller", controller.asLong());
        }
        return tag;
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void loadAdditional(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        // 同期のときだけ入っている（保存はしない。読み込み後の形の判定で付け直す）
        if (level != null && level.isClientSide()) {
            controller = tag.contains("controller") ? BlockPos.of(tag.getLongOr("controller", 0L)) : null;
        }
    }

    /** つながっているコントローラの位置。未形成なら null。 */
    @Nullable
    public BlockPos controllerPos() {
        return controller;
    }

    /** パイプやケーブルに見せる口（いつも同じ物。中でつながっているコントローラの口へ渡す。{@link PortProxies}）。 */
    private final PortProxies.Energy energyProxy = new PortProxies.Energy(
            () -> delegate(net.neoforged.neoforge.capabilities.Capabilities.Energy.BLOCK));
    private final PortProxies.Items itemProxy = new PortProxies.Items(
            () -> delegate(net.neoforged.neoforge.capabilities.Capabilities.Item.BLOCK));
    private final PortProxies.Fluids fluidProxy = new PortProxies.Fluids(
            () -> delegate(net.neoforged.neoforge.capabilities.Capabilities.Fluid.BLOCK));

    public PortProxies.Energy energyProxy() {
        return energyProxy;
    }

    public PortProxies.Items itemProxy() {
        return itemProxy;
    }

    public PortProxies.Fluids fluidProxy() {
        return fluidProxy;
    }

    /** コントローラの能力をそのまま返す（未形成なら null）。 */
    @Nullable
    public <T> T delegate(BlockCapability<T, Direction> capability) {
        var owner = controllerEntity();
        return owner == null ? null : delegate(owner, capability);
    }

    /** 接続先は呼び出しごとに確かめる。撤去済みの口と、別のポートへ戻る循環には渡さない。 */
    @Nullable
    final BlockEntity controllerEntity() {
        if (isRemoved() || controller == null || level == null || controller.equals(worldPosition)
                || level.isOutsideBuildHeight(controller)) return null;
        var chunk = LoadedChunks.get(level, controller.getX() >> 4, controller.getZ() >> 4);
        if (chunk == null) return null;
        BlockEntity owner = chunk.getBlockEntity(controller);
        return owner == null || owner.isRemoved() || owner instanceof PortBlockEntity ? null : owner;
    }

    @Nullable
    final <T> T delegate(BlockEntity owner, BlockCapability<T, Direction> capability) {
        if (owner instanceof MachineBlockEntity machine && machine.structureSize() <= 0) return null;
        if (owner instanceof PortAccess access) return access.portCapability(worldPosition, capability);
        return level.getCapability(capability, owner.getBlockPos(), owner.getBlockState(), owner, null);
    }
}
