package io.github.genichimaruo.singulo.reactor;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.registry.SinguloSounds;
import io.github.genichimaruo.singulo.ruin.BombDeflector;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Clearable;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.wrapper.RangedWrapper;

/**
 * 設置型ブラックホール爆弾の中身。質量ペレット（{@link ChargeYield}）と、起爆までの秒数を持つ。
 * 画面のボタンか、レッドストーン信号が入った瞬間に秒読みを始め、0 になるとブロックごと消えて {@link ChargeBlackHole} を開く。
 * 秒読みは保存し、チャンクを読み込み直しても続きから進む。壊して回収すると、ペレットと設定はアイテムに残り、秒読みは止まる。
 * <ul>
 *   <li>silent（警告を隠す）: 起爆・解除・秒読みの音と、ブロックの外に出る光（範囲の表示など）を出さない。本体の光と表示器はそのまま出す</li>
 *   <li>guarded（持ち主専用）: 持ち主（置いた人）だけが操作でき、持ち主のほかが取り除くと、その場で開く</li>
 * </ul>
 */
public class BlackHoleChargeBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity implements MenuProvider, Clearable {
    public static final int DEFAULT_SECONDS = 10, MAX_SECONDS = 300;
    /** 秒読みをしていないときの {@link #fuse}。 */
    private static final int IDLE = -1;
    /** 起爆のこれだけ前（tick）から、近くのボスがブラックホールを飛ばす。 */
    private static final int BOSS_NOTICE = 20;

    private final io.github.genichimaruo.singulo.compat.TransactionalItemStackHandler items = new io.github.genichimaruo.singulo.compat.TransactionalItemStackHandler(1) {
        @Override
        public int getSlotLimit(int slot) {
            return ChargeYield.MAX_PELLETS;
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return !armed() && isPellet(stack);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return armed() ? stack : super.insertItem(slot, stack, simulate);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return armed() ? ItemStack.EMPTY : super.extractItem(slot, amount, simulate);
        }

        @Override
        protected void onContentsChanged(int slot) {
            sync();
        }
    };
    /** ホッパーやパイプから触れる枠。持ち主専用の間は、ペレットを抜いて弱められないようにする。 */
    private final IItemHandler pipes = new RangedWrapper(items, 0, 1) {
        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return guarded() ? ItemStack.EMPTY : super.extractItem(slot, amount, simulate);
        }
    };
    private int seconds = DEFAULT_SECONDS;
    private boolean silent, guarded;
    /** 置いた人。0.29.0 の開発中に置いた爆弾などでは null で、最初に持ち主専用にした人が持ち主になる。 */
    @Nullable
    private UUID owner;
    /** 持ち主が壊したか、コマンドで置き換えられるところか、もう開いたので、取り除かれても開かない。 */
    private boolean released;
    /** 起爆までの残り（tick）。 */
    private int fuse = IDLE;
    /** 前に見たときに信号が入っていたか。 */
    private boolean powered;
    /** 描画の輪の角度（度）と、前に描いた時刻（クライアント）。 */
    private float spin;
    private double spunAt = Double.NaN;

    public BlackHoleChargeBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.BLACK_HOLE_CHARGE.get(), pos, state);
    }

    public static boolean isPellet(ItemStack stack) {
        return stack.is(BuiltInRegistries.ITEM.getValue(Singulo.id("mass_pellet")));
    }

    public ItemStackHandler items() {
        return items;
    }

    public net.neoforged.neoforge.transfer.ResourceHandler<net.neoforged.neoforge.transfer.item.ItemResource> transferItems() {
        return new io.github.genichimaruo.singulo.compat.ItemTransferView(items, (slot, resource) -> !armed() && pipes.isItemValid(slot, resource.toStack()), (slot, resource) -> !armed() && !guarded());
    }
    public IItemHandler pipes() {
        return pipes;
    }

    public int pellets() {
        return Math.min(ChargeYield.MAX_PELLETS, items.getStackInSlot(0).getCount());
    }

    public int seconds() {
        return seconds;
    }

    public int fuse() {
        return fuse;
    }

    public boolean armed() {
        return fuse > IDLE;
    }

    public void setSeconds(int value) {
        int next = Math.clamp(value, 0, MAX_SECONDS);
        if (!armed() && next != seconds) {
            seconds = next;
            sync();
        }
    }

    // ------------------------------------------------------------------ 設定と持ち主

    public boolean silent() {
        return silent;
    }

    public boolean guarded() {
        return guarded && owner != null;
    }

    void setOwner(@Nullable UUID id) {
        owner = id;
        setChanged();
    }

    /** 画面を開く・設定を変える・解除するなどの操作ができるか。 */
    public boolean mayUse(Player player) {
        return !guarded() || player.getUUID().equals(owner);
    }

    /** 持ち主専用の設定を変えられるか。持ち主専用でなくても、ほかの人には変えさせない（置いた人が締め出される）。 */
    public boolean mayGuard(Player player) {
        return owner == null || player.getUUID().equals(owner);
    }

    void toggleSilent() {
        if (!armed()) {
            silent = !silent;
            sync();
        }
    }

    void toggleGuarded(Player player) {
        if (!armed() && mayGuard(player)) {
            guarded = !guarded();
            owner = player.getUUID();
            sync();
        }
    }

    /** このあと取り除かれても開かないようにする。 */
    public void release() {
        released = true;
    }

    /** 取り除かれたら開くか。 */
    boolean trapped() {
        return guarded() && !released;
    }

    /** /setblock・/fill・/clone などのコマンドは、取り除く前に中身を空にする。このときは開かない。 */
    @Override
    public void clearContent() {
        release();
        fuse = IDLE;
        items.setStackInSlot(0, ItemStack.EMPTY);
    }

    // ------------------------------------------------------------------ 秒読み

    public void arm() {
        if (armed() || !(level instanceof ServerLevel)) {
            return;
        }
        fuse = seconds * 20;
        changeArmed(SoundEvents.BEACON_ACTIVATE, 1.4F);
    }

    public void disarm() {
        if (armed()) {
            fuse = IDLE;
            changeArmed(SoundEvents.BEACON_DEACTIVATE, 1.4F);
        }
    }

    private void changeArmed(SoundEvent sound, float pitch) {
        level.setBlock(worldPosition, getBlockState().setValue(BlackHoleChargeBlock.LIT, armed()), Block.UPDATE_ALL);
        if (!silent) {
            level.playSound(null, worldPosition, sound, SoundSource.BLOCKS, 1.5F, pitch);
        }
        sync();
    }

    void setPowered(boolean signal) {
        powered = signal;
        setChanged();
    }

    /** 信号が入った瞬間だけ秒読みを始める。解除したあと信号が出たままでも、もう一度は始めない。 */
    void onSignal(boolean signal) {
        if (signal == powered) {
            return;
        }
        setPowered(signal);
        if (signal) {
            arm();
        }
    }

    static void clientTick(Level level, BlockPos pos, BlockState state, BlackHoleChargeBlockEntity be) {
        if (be.fuse > 0) {
            be.fuse--;
        }
    }

    static void serverTick(Level level, BlockPos pos, BlockState state, BlackHoleChargeBlockEntity be) {
        if (be.armed() && level instanceof ServerLevel server) {
            be.count(server);
        }
    }

    private void count(ServerLevel server) {
        if (fuse == 0 || fuse <= BOSS_NOTICE && boss(server) != null) {
            release();
            server.removeBlock(worldPosition, false);
            open(server);
            return;
        }
        if (!silent && fuse % (fuse <= 40 ? 4 : fuse <= 100 ? 10 : 20) == 0) {
            float near = 1 - Math.min(1, fuse / 200F);
            server.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 1.6F, 0.9F + 1.1F * near);
        }
        if (!silent && fuse == 40) {
            server.playSound(null, worldPosition, SinguloSounds.BLACK_HOLE_FORMATION.get(), SoundSource.BLOCKS, 2.5F, 1.1F);
        }
        fuse--;
        setChanged();
    }

    private Vec3 center() {
        return Vec3.atCenterOf(worldPosition);
    }

    @Nullable
    private LivingEntity boss(ServerLevel server) {
        return BombDeflector.nearest(server, center(), ChargeYield.harmRadius(pellets()));
    }

    /** ブロックが消えたあとに、ブラックホールを開く。ボスがいれば、開く前に影響の届かない所へ飛ばされる。 */
    void open(ServerLevel server) {
        LivingEntity boss = boss(server);
        Vec3 at = center();
        var hole = new ChargeBlackHole(server, at, pellets());
        if (boss != null) {
            hole.fling(ChargeBlackHole.landing(server, boss, at, pellets()));
            ((BombDeflector) boss).onFlingHole(server);
            server.sendParticles(ParticleTypes.SONIC_BOOM, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            server.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 30, 0.3, 0.3, 0.3, 0.35);
        }
        server.addFreshEntity(hole);
    }

    /** 輪の角度を speed（度/tick）で進める。速さが変わっても角度は飛ばない。 */
    public float spin(double time, float speed) {
        if (!Double.isNaN(spunAt)) {
            // 外輪の二軸は 1 倍・0.7 倍、内輪は -1.6 倍・-1.12 倍。4軸とも元の角度に戻る50周で折り返す。
            spin = (spin + speed * (float) Math.clamp(time - spunAt, 0, 5)) % 18_000;
        }
        spunAt = time;
        return spin;
    }

    // ------------------------------------------------------------------ 画面

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new BlackHoleChargeMenu(id, inventory, worldPosition, items, SyncedInts.server(BlackHoleChargeMenu.DATA,
                index -> switch (index) {
                    case BlackHoleChargeMenu.SECONDS -> seconds;
                    case BlackHoleChargeMenu.FUSE -> fuse;
                    default -> (silent ? BlackHoleChargeMenu.SILENT_ON : 0) | (guarded() ? BlackHoleChargeMenu.GUARD_ON : 0)
                            | (mayGuard(player) ? BlackHoleChargeMenu.GUARD_MINE : 0);
                }));
    }

    // ------------------------------------------------------------------ 保存と同期

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private void saveContents(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("pellets", pellets());
        // 個数は従来の形式とツールチップに使い、名前などが付いた場合だけスタックも残す。
        ItemStack stack = items.getStackInSlot(0);
        if (!stack.isEmpty() && !stack.getComponentsPatch().isEmpty()) {
            tag.put("pelletStack", io.github.genichimaruo.singulo.compat.NbtCompat.save(stack, registries));
        }
        tag.putInt("seconds", seconds);
        tag.putBoolean("silent", silent);
        tag.putBoolean("guarded", guarded);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveContents(tag, registries);
        tag.putInt("fuse", fuse);
        tag.putBoolean("powered", powered);
        if (owner != null) {
            tag.store("owner", net.minecraft.core.UUIDUtil.CODEC, owner);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        int pellets = Math.clamp(tag.getIntOr("pellets", 0), 0, ChargeYield.MAX_PELLETS);
        ItemStack stack = ItemStack.EMPTY;
        if (pellets > 0) {
            stack = io.github.genichimaruo.singulo.compat.NbtCompat.parseOptional(registries, tag.getCompoundOrEmpty("pelletStack"));
            if (!isPellet(stack)) stack = new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id("mass_pellet")));
            stack.setCount(pellets);
        }
        items.setStackInSlot(0, stack);
        seconds = tag.contains("seconds") ? Math.clamp(tag.getIntOr("seconds", 0), 0, MAX_SECONDS) : DEFAULT_SECONDS;
        fuse = tag.contains("fuse") ? Math.clamp(tag.getIntOr("fuse", 0), IDLE, MAX_SECONDS * 20) : IDLE;
        powered = tag.getBooleanOr("powered", false);
        silent = tag.getBooleanOr("silent", false);
        guarded = tag.getBooleanOr("guarded", false);
        owner = tag.read("owner", net.minecraft.core.UUIDUtil.CODEC).orElse(null);
    }

    /** 回収したアイテムには、ペレットと設定だけを残す（持ち主は、次に置いた人になる）。初めのままなら何も付けず、新品と重ねられるようにする。 */
    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (level == null || pellets() == 0 && seconds == DEFAULT_SECONDS && !silent && !guarded) {
            return;
        }
        var tag = new CompoundTag();
        saveContents(tag, level.registryAccess());
        components.set(DataComponents.BLOCK_ENTITY_DATA, net.minecraft.world.item.component.TypedEntityData.of(getType(), tag));
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
