package io.github.genichimaruo.singulo.machine;

import io.github.genichimaruo.singulo.storage.FixedInventory;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.item.CatalystHelper;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;

/**
 * 縮退熱炉のコントローラ（ティア4の発電機、5×5×7 のマルチブロック）。上下のピストンで圧縮ブロックLv2 を押しつぶし、
 * 縮退圧の熱で degenerateFurnaceOutput（既定 5 MFE/t）を出す。燃料は Lv2 1個で BURN_TICKS 燃え、時間結晶触媒を消費する。
 * 出力は触媒の速度倍率に比例し、1段下のBE凝縮触媒では generatorLowerTierOutput（既定25%）の仮運転になる。
 * 蓄電がいっぱいの間は待機し、燃料も触媒も減らさない。電力はマルチブロック搬入出ポート（とコントローラ自身）から押し出す。
 * ピストンは STROKE_TICKS ごとに1回打ち込む（描画と音はゲーム時刻で合わせる）。
 */
public class DegenerateFurnaceBlockEntity extends CatalystDeviceBlockEntity {
    public static final int MACHINE_TIER = 4;
    public static final int BURN_TICKS = 200;
    public static final int PUSH_PER_TICK = 100_000_000;
    /** ピストンの1往復（tick）。SLAM_TICK で打ち込む。 */
    public static final int STROKE_TICKS = 60;
    public static final int SLAM_TICK = 8;
    static final int CHECK_INTERVAL = 40;

    private final io.github.genichimaruo.singulo.compat.TransactionalItemStackHandler fuel = new io.github.genichimaruo.singulo.compat.TransactionalItemStackHandler(1) {
        @Override
        public boolean isItemValid(int s, ItemStack stack) {
            return isFuel(stack);
        }

        @Override
        protected void onContentsChanged(int s) {
            setChanged();
        }
    };
    private final IItemHandler automation = new CombinedInvWrapper(slot, fuel);
    private final IItemHandler pipes = new CombinedInvWrapper(slot, fuel, spentOut());
    private int burn;
    private int output;
    private int formed;
    private final io.github.genichimaruo.singulo.multiblock.PortLinks ports = new io.github.genichimaruo.singulo.multiblock.PortLinks();
    /** 保存データから読み込んだ直後の最初の判定か（そのときは形成の演出を出さない。新しく置いたコントローラでは出す）。 */
    private boolean firstCheck;
    private long nextCheck;

    public DegenerateFurnaceBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.DEGENERATE_FURNACE.get(), pos, state, 200_000_000, 0, PUSH_PER_TICK);
    }

    public static boolean isFuel(ItemStack stack) {
        return stack.is(BuiltInRegistries.ITEM.getValue(Singulo.id("compressed_block_2")));
    }

    public ItemStackHandler fuel() {
        return fuel;
    }

    public int structureSize() {
        return formed;
    }

    @Override
    public Kind kind() {
        return Kind.DEGENERATE_FURNACE;
    }

    @Override
    protected int machineTier() {
        return MACHINE_TIER;
    }

    @Override
    protected boolean isGenerator() {
        return true;
    }

    @Override
    protected int baseUsage(ItemStack catalyst) {
        return 0;
    }

    @Override
    protected Status readiness(ServerLevel level) {
        if (level.getGameTime() >= nextCheck) {
            nextCheck = level.getGameTime() + CHECK_INTERVAL;
            int was = formed;
            var found = io.github.genichimaruo.singulo.multiblock.Shapes.find(
                    io.github.genichimaruo.singulo.multiblock.Blueprints.Kind.DEGENERATE_FURNACE, level, worldPosition);
            formed = found == null ? 0 : found.size();
            ports.update(level, worldPosition, found == null ? java.util.List.of() : found.ports());
            io.github.genichimaruo.singulo.multiblock.FormationEffect.onChange(level, worldPosition, was > 0, formed > 0, firstCheck, 4, 1, 6);
            firstCheck = false;
        }
        if (formed == 0) {
            return Status.NOT_FORMED;
        }
        if (burn <= 0 && fuel.getStackInSlot(0).isEmpty()) {
            return Status.NO_FUEL;
        }
        return null;
    }

    @Override
    protected void apply(ServerLevel level, CatalystHelper.Effect effect, boolean active) {
        output = 0;
        if (active) {
            if (burn <= 0) {
                fuel.extractItem(0, 1, false);
                burn = BURN_TICKS;
            }
            // 上下のピストンが打ち込む音（描画の打ち込みと同じ時刻）
            if (level.getGameTime() % STROKE_TICKS == SLAM_TICK) {
                io.github.genichimaruo.singulo.registry.SinguloSounds.playAt(level, worldPosition.above(2), "degenerate_furnace_press", 1.2F,
                        0.9F + level.getRandom().nextFloat() * 0.2F);
            }
            burn--;
            output = energy.generateRate(energy.prepareGeneration(ServerConfig.DEGENERATE_FURNACE_OUTPUT.get()
                    * CatalystHelper.generatorOutput(MACHINE_TIER, catalyst(), effect)
                    * ServerConfig.GENERATOR_OUTPUT_MULTIPLIER.get()));
        }
        pushEnergy(level, energy.exportLimit());
    }

    @Override
    protected int displayValue() {
        return output;
    }

    @Override
    protected int extraValue() {
        return fuel.getStackInSlot(0).getCount();
    }

    @Override
    public IItemHandler automationItems() {
        return pipes;
    }

    @Override
    public IItemHandler menuItems() {
        return automation;
    }

    /** 燃料（圧縮ブロックLv2）と触媒は手に持って右クリックでも入れられる。 */
    @Override
    public boolean useItem(ServerPlayer player, ItemStack stack, InteractionHand hand) {
        if (isFuel(stack)) {
            ItemStack rest = fuel.insertItem(0, stack.copy(), false);
            stack.setCount(rest.getCount());
            return true;
        }
        return false;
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

    @Override
    public void onBroken(Level level) {
        super.onBroken(level);
        Block.popResource(level, worldPosition, fuel.getStackInSlot(0));
        fuel.setStackInSlot(0, ItemStack.EMPTY);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("fuel", io.github.genichimaruo.singulo.compat.NbtCompat.serialize(fuel, registries));
        tag.putInt("burn", burn);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        firstCheck = true;
        io.github.genichimaruo.singulo.storage.FixedInventory.load(fuel, registries, tag.getCompoundOrEmpty("fuel"));
        burn = tag.getIntOr("burn", 0);
    }

    public net.neoforged.neoforge.transfer.ResourceHandler<net.neoforged.neoforge.transfer.item.ItemResource> transferItems() {
        return io.github.genichimaruo.singulo.compat.ItemTransferView.combined(slot, fuel, new io.github.genichimaruo.singulo.compat.ItemTransferView(spent, (s,r) -> false, (s,r) -> true));
    }
}
