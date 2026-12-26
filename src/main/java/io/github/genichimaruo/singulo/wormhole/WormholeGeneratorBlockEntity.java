package io.github.genichimaruo.singulo.wormhole;

import io.github.genichimaruo.singulo.storage.FixedInventory;
import io.github.genichimaruo.singulo.storage.ItemOutlet;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.Shapes;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * ワームホール生成器（段階5、5×5×5 の球のマルチブロック。コアは下から2段目の手前の中央）。毎tick requiredPerTick()（設定 wormholeGeneratorPower、既定 100 MFE）を
 * GENERATE_TICKS（10秒）続けて受けると、一対の不安定な口を作る。途中で足りない tick があるとやり直し。
 * 口は出力に置かれ、空の手で右クリックするか搬出して受け取る。60秒以内に固定化しないと消える。
 * 外殻の代わりに置いた搬入出ポート（マルチブロック搬入出ポートか、ワームホール生成器ポート）から電力を入れ、できた口を押し出す。
 */
public class WormholeGeneratorBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity implements AbstractMachineBlock.MenuOpener,
        AbstractMachineBlock.BreakListener, io.github.genichimaruo.singulo.multiblock.MultiblockPortBlockEntity.Outputs,
        io.github.genichimaruo.singulo.machine.MachineReport.Source {
    /** 毎tick必要な電力の既定値（設定 wormholeGeneratorPower）。 */
    public static final int DEFAULT_REQUIRED_PER_TICK = 100_000_000;

    /** 毎tick必要な電力（設定 wormholeGeneratorPower、既定 100 MFE/t）。 */
    public static int requiredPerTick() {
        return io.github.genichimaruo.singulo.generated.ServerConfig.SPEC.isLoaded()
                ? io.github.genichimaruo.singulo.generated.ServerConfig.WORMHOLE_GENERATOR_POWER.get() : DEFAULT_REQUIRED_PER_TICK;
    }
    public static final int GENERATE_TICKS = 200;
    static final int CHECK_INTERVAL = 40;

    private final ItemOutlet.Inventory output = new ItemOutlet.Inventory(this, 2) {
        @Override
        protected void onContentsChanged(int s) {
            setChanged();
        }
    };
    private final IItemHandler automation = new MouthOutput();

    private final class MouthOutput extends net.neoforged.neoforge.items.wrapper.RangedWrapper implements ItemOutlet {
        MouthOutput() {
            super(output, 0, 2);
        }

        @Override
        public void deliver(int slot, ItemStack offer, ItemOutlet.Target dest) {
            output.deliver(slot, offer, dest);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return stack;
        }
    }
    private final io.github.genichimaruo.singulo.energy.LongEnergyHandler energy = new Energy();
    private final class Energy extends net.neoforged.neoforge.transfer.transaction.SnapshotJournal<Integer> implements io.github.genichimaruo.singulo.energy.LongEnergyHandler {
        protected Integer createSnapshot(){return received;}
        protected void revertToSnapshot(Integer previous){received=previous;}
        protected void onRootCommit(Integer previous){if(received!=previous && level!=null)level.blockEntityChanged(worldPosition);}
        public long insertLong(long amount,net.neoforged.neoforge.transfer.transaction.TransactionContext tx){
            if(amount<0)throw new IllegalArgumentException("Negative energy insertion");
            if(!canReceive())return 0;
            int take=(int)Math.max(0,Math.min(amount,requiredPerTick()-received));
            if(take>0){updateSnapshots(tx);received+=take;}return take;
        }
        public long extractLong(long amount,net.neoforged.neoforge.transfer.transaction.TransactionContext tx){if(amount<0)throw new IllegalArgumentException("Negative energy extraction");return 0;}
        public long getAmountAsLong(){return received;}
        public long getCapacityAsLong(){return requiredPerTick();}
        public boolean canExtract(){return false;}
        public boolean canReceive(){return !isRemoved()&&formed&&outputEmpty();}
    }
    /** 前の tick の処理のあとに受け取った電力。 */
    private int received;
    /** 直前の tick に受け取った電力（画面に出す）。 */
    private int lastReceived;
    private int progress;
    private boolean formed;
    /** 進行中に外殻だけ未読込になったとき、壊れたのかを判定できるまで待つための向き。 */
    private Direction back;
    /** 保存データから読み込んだ直後の最初の判定か（そのときは形成の演出を出さない。新しく置いたコントローラでは出す）。 */
    private boolean firstCheck;
    private long nextCheck;

    public WormholeGeneratorBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.WORMHOLE_GENERATOR.get(), pos, state);
    }

    public io.github.genichimaruo.singulo.energy.LongEnergyHandler energy() {
        return energy;
    }

    public IItemHandler automationItems() {
        return automation;
    }

    public ItemStackHandler output() {
        return output;
    }

    public int progress() {
        return progress;
    }

    public boolean formed() {
        return formed;
    }

    /** 装置の様子（Jade・WTHIT・工場モニター）。画面のヘッダーと同じ分け方。 */
    @Override
    public io.github.genichimaruo.singulo.machine.MachineReport report() {
        var e = energy();
        boolean done = false;
        for (int i = 0; i < output.getSlots(); i++) {
            done |= !output.getStackInSlot(i).isEmpty();
        }
        if (!formed) {
            return io.github.genichimaruo.singulo.machine.MachineReport.simple(io.github.genichimaruo.singulo.machine.MachineReport.State.BROKEN, Component.translatable("gui.singulo.device.not_formed"),
                    e.getEnergyStored(), e.getMaxEnergyStored());
        }
        if (done) {
            return io.github.genichimaruo.singulo.machine.MachineReport.simple(io.github.genichimaruo.singulo.machine.MachineReport.State.RUN, Component.translatable("gui.singulo.device.generator.done"),
                    e.getEnergyStored(), e.getMaxEnergyStored());
        }
        if (progress > 0) {
            return new io.github.genichimaruo.singulo.machine.MachineReport(io.github.genichimaruo.singulo.machine.MachineReport.State.RUN, Component.translatable("gui.singulo.device.generator.working", progress / 20, 10),
                    java.util.List.of(), 0, 0, e.getEnergyStored(), e.getMaxEnergyStored(), requiredPerTick(), 0, ItemStack.EMPTY, 0,
                    java.util.List.of(), 0);
        }
        return io.github.genichimaruo.singulo.machine.MachineReport.simple(io.github.genichimaruo.singulo.machine.MachineReport.State.IDLE, Component.translatable("gui.singulo.device.generator.idle"),
                e.getEnergyStored(), e.getMaxEnergyStored());
    }

    /** マルチブロック搬入出ポート（外殻の代わりに置いたもの）。電力を入れ、できた口を押し出す。 */
    private final io.github.genichimaruo.singulo.multiblock.PortLinks ports = new io.github.genichimaruo.singulo.multiblock.PortLinks();
    /** 球の中心（口が生まれる所）。形成したときに決まる。 */
    private BlockPos core;

    /** 球の中心。形がわからないうちはコントローラの1つ上。 */
    public BlockPos core() {
        return core != null ? core : worldPosition.above();
    }

    @Override
    public IItemHandler ejectItems() {
        return automation;
    }

    @Override
    public IItemHandler ejectItems(BlockPos port) {
        return outputEmpty() ? null : ejectItems();
    }

    @Override
    public void onChunkUnloaded() {
        ports.onChunkUnloaded();
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        ports.onRemoved(level);
        super.setRemoved();
    }

    private boolean outputEmpty() {
        return output.getStackInSlot(0).isEmpty() && output.getStackInSlot(1).isEmpty();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, WormholeGeneratorBlockEntity be) {
        be.tick((ServerLevel) level, pos, state);
    }

    private void tick(ServerLevel level, BlockPos pos, BlockState state) {
        if (isRemoved()) return;
        if (back != null && (progress > 0 || received > 0) && !Shapes.WORMHOLE_GENERATOR.chunksLoaded(level, pos, back)) {
            formed = false;
            nextCheck = 0;
            firstCheck = true;
            return;
        }
        boolean resuming = firstCheck;
        if (level.getGameTime() >= nextCheck) {
            nextCheck = level.getGameTime() + CHECK_INTERVAL;
            boolean was = formed;
            var found = Shapes.find(Blueprints.Kind.WORMHOLE_GENERATOR, level, pos);
            back = found == null ? null : found.back();
            formed = found != null;
            core = found == null ? null : found.pos(pos, 2, 2, 2);
            ports.update(level, pos, found == null ? java.util.List.of() : found.ports());
            if (isRemoved()) return;
            io.github.genichimaruo.singulo.multiblock.FormationEffect.onChange(level, pos, was, formed, firstCheck, 4, 1, 4);
            firstCheck = false;
        }
        // 出力の口は時間がたつと消える
        for (int i = 0; i < 2; i++) {
            if (UnstableMouthItem.expired(output.getStackInSlot(i), level)) {
                output.setStackInSlot(i, ItemStack.EMPTY);
            }
        }
        int previous = progress;
        if (formed && outputEmpty() && received >= requiredPerTick()) {
            progress++;
            if (progress % 10 == 0) {
                BlockPos c = core();
                level.sendParticles(ParticleTypes.REVERSE_PORTAL, c.getX() + 0.5, c.getY() + 0.5, c.getZ() + 0.5,
                        8, 0.3, 0.3, 0.3, 0.05);
            }
            // 渦の育ち具合を描くので、こまめに送る
            if (progress % 5 == 0) {
                level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
            }
            if (progress >= GENERATE_TICKS) {
                generate(level);
            }
        } else if (!formed || !outputEmpty() || !resuming || received != 0) {
            // 再形成するまで受電できない。未受電ならこの1回だけ進めずに待つ。受電済みの不足は従来どおり中断。
            progress = 0;
        }
        // 渦が消えた・口を取り出したときもクライアントに知らせる
        boolean shown = progress > 0 || !outputEmpty();
        if (shown != sentShown) {
            sentShown = shown;
            level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
        }
        lastReceived = received;
        received = 0;
        if (lastReceived != 0 || progress != previous) level.blockEntityChanged(pos);
        boolean lit = progress > 0;
        AbstractMachineBlock.updateLit(this, lit, Block.UPDATE_ALL);
    }

    /** 一対の口を作る。 */
    public void generate(Level level) {
        ItemStack[] pair = UnstableMouthItem.createPair(level);
        output.setStackInSlot(0, pair[0]);
        output.setStackInSlot(1, pair[1]);
        progress = 0;
        io.github.genichimaruo.singulo.registry.SinguloSounds.playAt(level, core(), "wormhole_generator_open", 2.0F, 1.0F);
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    public void openMenu(ServerPlayer player) {
        io.github.genichimaruo.singulo.machine.DeviceMenu.open(player, this, io.github.genichimaruo.singulo.machine.DeviceMenu.Kind.WORMHOLE_GENERATOR, output, i -> switch (i) {
            case io.github.genichimaruo.singulo.machine.DeviceMenu.Gen.PROGRESS -> progress;
            case io.github.genichimaruo.singulo.machine.DeviceMenu.Gen.FORMED -> formed ? 1 : 0;
            case io.github.genichimaruo.singulo.machine.DeviceMenu.Gen.RECEIVED -> lastReceived;
            case io.github.genichimaruo.singulo.machine.DeviceMenu.Gen.REQUIRED -> requiredPerTick();
            case io.github.genichimaruo.singulo.machine.DeviceMenu.Gen.REMAIN_0, io.github.genichimaruo.singulo.machine.DeviceMenu.Gen.REMAIN_1 -> (int) Math.max(0,
                    UnstableMouthItem.remaining(output.getStackInSlot(i - io.github.genichimaruo.singulo.machine.DeviceMenu.Gen.REMAIN_0), level));
            default -> 0;
        }, (p, id) -> false);
    }

    @Override
    public void onBroken(Level level) {
        // 不安定な口は装置の外では保てないので、壊すと消える
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("output", io.github.genichimaruo.singulo.compat.NbtCompat.serialize(output, registries));
        if (progress > 0 || received > 0) {
            tag.putInt("generation_ticks", progress);
            tag.putInt("received", received);
            if (back != null) tag.putInt("back", back.get3DDataValue());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        firstCheck = true;
        if (tag.contains("output")) {
            FixedInventory.load(output, registries, tag.getCompoundOrEmpty("output"));
            progress = Math.clamp(tag.getIntOr("generation_ticks", 0), 0, GENERATE_TICKS - 1);
            received = Math.clamp(tag.getIntOr("received", 0), 0, requiredPerTick());
            int direction = tag.getIntOr("back", 0);
            back = direction >= 2 && direction < 6 ? Direction.from3DDataValue(direction) : null;
        }
        if (tag.contains("core")) {
            core = BlockPos.of(tag.getLongOr("core", 0L));
            clientProgress = tag.getIntOr("progress", 0);
            clientReady = tag.getBooleanOr("ready", false);
        }
    }

    // ------------------------------------------------------------------ 見た目（クライアント）

    private int clientProgress;
    private double lastRender = Double.NaN;
    private float armAngle;

    /** クライアント描画用。進捗や完成状態が変わっても、直前の角度から速度だけを変える。 */
    public float armAngle(double now, float speed) {
        if (!Double.isNaN(lastRender)) {
            armAngle = (armAngle + (float) Math.clamp(now - lastRender, 0, 5) * speed) % 360;
        }
        lastRender = now;
        return armAngle;
    }
    /** 最後にクライアントへ送った「渦が見えているか」。 */
    private boolean sentShown;
    private boolean clientReady;

    /** 口ができるまでの進み（0〜1。クライアントでは同期された値）。 */
    public float shownProgress() {
        int p = level != null && level.isClientSide() ? clientProgress : progress;
        return Math.min(1F, p / (float) GENERATE_TICKS);
    }

    /** できた口が出力に入っているか（渦が開いたまま待つ）。 */
    public boolean shownReady() {
        return level != null && level.isClientSide() ? clientReady : !outputEmpty();
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putLong("core", core().asLong());
        tag.putInt("progress", progress);
        tag.putBoolean("ready", !outputEmpty());
        return tag;
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    public net.neoforged.neoforge.transfer.ResourceHandler<net.neoforged.neoforge.transfer.item.ItemResource> transferItems() {
        return new io.github.genichimaruo.singulo.compat.ItemTransferView(output, (slot, resource) -> false, (slot, resource) -> true);
    }
}
