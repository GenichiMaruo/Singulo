package io.github.genichimaruo.singulo.cosmic;

import io.github.genichimaruo.singulo.storage.FixedInventory;
import io.github.genichimaruo.singulo.storage.ItemOutlet;
import io.github.genichimaruo.singulo.data.PackBalance;
import io.github.genichimaruo.singulo.data.ConfiguredFluidTank;
import io.github.genichimaruo.singulo.pipe.FluidOutlet;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.energy.LongEnergyStorage;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.MachineRecipeIndex;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.recipe.MachineRecipe;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.registry.SinguloRecipes;
import io.github.genichimaruo.singulo.world.AdjacentPositions;
import io.github.genichimaruo.singulo.energy.AdjacentEnergy;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.ArrayList;
import io.github.genichimaruo.singulo.multiblock.MultiblockPortBlockEntity;
import io.github.genichimaruo.singulo.multiblock.ShapeSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import io.github.genichimaruo.singulo.compat.TransactionalFluidTank;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

/** Finite storage and a reserved-work spindle, with no runtime chunk loading. */
public final class CosmicChamberBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity implements AbstractMachineBlock.MenuOpener, MenuProvider,
        io.github.genichimaruo.singulo.machine.MachineReport.Source,
        io.github.genichimaruo.singulo.multiblock.PortAccess, io.github.genichimaruo.singulo.multiblock.MultiblockPortBlockEntity.Outputs {
    public static final int RESERVOIR=0, ACCUMULATOR=1, SPINDLE=2;
    public static final int FLUID_CAPACITY=16_000_000;
    public static final long PASTA_CAPACITY=8_000_000_000_000L, PASTA_RATE=2_000_000_000L;
    public static final long SPINDLE_CAPACITY=20_000_000_000L, SPINDLE_RATE=200_000_000L, CORE_COST=10_000_000_000L;
    /** ポートの向き。切り替えは 入力 → 出力 → 両方 の順。 */
    public static final int PORT_INPUT=0, PORT_OUTPUT=1, PORT_BOTH=2;
    /** 制御卓の左右のポート（正面から見て 0 が左、1 が右）。はじめは左が入力、右が出力。 */
    private final AdjacentPositions neighbors = new AdjacentPositions(worldPosition);
    private final int[] portModes={PORT_INPUT,PORT_OUTPUT};
    private long stored, budgetTick=Long.MIN_VALUE, tickIn, tickOut;
    private int lastIn, lastOut, progress, duration, cost, status=1;
    private boolean core;
    /** 紡糸が進んでいるか（クライアントの動作音用。同期だけして保存しない）。 */
    private boolean working;
    /** 次の素材へ移る間や電力がぎりぎりのときに、音が途切れないよう working を保つ残り tick。 */
    private int workHold;
    private static final int WORK_HOLD=20;
    private boolean retired;
    /** 充電中の品が出力の口を呼び返しても、まだ差し引いていない電力は渡さない。 */
    private boolean charging;
    private ShapeSpec.Placement structure;
    private ItemStack reserved=ItemStack.EMPTY;
    /**
     * 物の枠。潮汐紡糸機は 0 素材・1 エキゾチック物質・2 種・3 できた物。核パスタ積層蓄電庫は 0 を「充電する物を入れる枠」、
     * 3 を「充電済みの物が出てくる枠」に使う（{@link io.github.genichimaruo.singulo.energy.ItemCharging}）。
     */
    private final ItemOutlet.Inventory items = new ItemOutlet.Inventory(this, 4) {
        @Override public int getSlotLimit(int slot) { return slot==2||kind()==ACCUMULATOR&&slot==0?1:64; }
        @Override protected void onContentsChanged(int slot) { setChanged(); }
        @Override public boolean isItemValid(int slot, ItemStack stack) {
            return kind()==SPINDLE ? acceptsSpindleItem(slot,stack)
                    : kind()==ACCUMULATOR && slot==0 && io.github.genichimaruo.singulo.energy.ItemCharging.chargeable(stack);
        }
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return slot==3 ? stack : super.insertItem(slot,stack,simulate);
        }
    };
    private final ConfiguredFluidTank tank = new ConfiguredFluidTank(this::tankCapacity, f -> true) {
        @Override protected void onContentsChanged() { setChanged(); }
    };
    private final Energy input=new Energy(true,false), output=new Energy(false,true), both=new Energy(true,true);
    private final Fluids fluidInput=new Fluids(true,false), fluidOutput=new Fluids(false,true), fluidBoth=new Fluids(true,true);
    private final IItemHandler automation=new IItemHandler() {
        public int getSlots(){return 4;}
        public ItemStack getStackInSlot(int slot){return items.getStackInSlot(slot);}
        public int getSlotLimit(int slot){return slot==2?1:64;}
        public boolean isItemValid(int slot,ItemStack stack){return items.isItemValid(slot,stack);}
        public ItemStack insertItem(int slot,ItemStack stack,boolean simulate){return ready()?items.insertItem(slot,stack,simulate):stack;}
        public ItemStack extractItem(int slot,int count,boolean simulate){return slot==3&&ready()?items.extractItem(slot,count,simulate):ItemStack.EMPTY;}
    };

    private final IItemHandler itemInput=new ItemsOneWay(true), itemOutput=new ItemsOneWay(false);
    /** ポート用: 入れるだけ、または完成品を出すだけ。 */
    private final class ItemsOneWay implements ItemOutlet {
        @Override public void deliver(int slot, ItemStack offer, ItemOutlet.Target dest) {
            if (!in) items.deliver(slot, offer, dest);
        }

        private final boolean in;
        ItemsOneWay(boolean in){this.in=in;}
        public int getSlots(){return automation.getSlots();}
        public ItemStack getStackInSlot(int slot){return automation.getStackInSlot(slot);}
        public int getSlotLimit(int slot){return automation.getSlotLimit(slot);}
        public boolean isItemValid(int slot,ItemStack stack){return in&&automation.isItemValid(slot,stack);}
        public ItemStack insertItem(int slot,ItemStack stack,boolean simulate){return in?automation.insertItem(slot,stack,simulate):stack;}
        public ItemStack extractItem(int slot,int count,boolean simulate){return in?ItemStack.EMPTY:automation.extractItem(slot,count,simulate);}
    }

    public CosmicChamberBlockEntity(BlockPos pos, BlockState state) { super(SinguloBlockEntities.COSMIC_CHAMBER.get(),pos,state); }
    /** 左の枠に入る素材: コラプサー・ビレットと、潮汐力で引き伸ばすバニラの素材（データパックで足せる）。 */
    public static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> SPINDLE_FEEDSTOCK=
            net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,Singulo.id("tidal_spindle_feedstock"));
    public static boolean acceptsSpindleItem(int slot,ItemStack stack){
        if(slot==0)return stack.is(SPINDLE_FEEDSTOCK)||stack.is(BuiltInRegistries.ITEM.getValue(Singulo.id("collapsar_billet")));
        return (slot==1||slot==2)&&stack.is(BuiltInRegistries.ITEM.getValue(Singulo.id(slot==1?"exotic_matter":"singularity_seed")));
    }
    public int kind() {
        String id=BuiltInRegistries.BLOCK.getKey(getBlockState().getBlock()).getPath();
        return id.equals("suspension_reservoir")?RESERVOIR:id.equals("pasta_accumulator")?ACCUMULATOR:SPINDLE;
    }
    public Direction back(){return getBlockState().getValue(AbstractMachineBlock.FACING).getOpposite();}
    public long stored(){return stored;}
    public long capacity(){return kind()==ACCUMULATOR?PASTA_CAPACITY:SPINDLE_CAPACITY;}
    public long rate(){return kind()==ACCUMULATOR?PASTA_RATE:SPINDLE_RATE;}
    public TransactionalFluidTank tank(){return tank;}
    public ItemStackHandler items(){return items;}
    public boolean menuActive(){return !retired&&!isRemoved();}
    /** Retire access before close callbacks run; never serialize this runtime-only state. */
    public void retireForRemoval(){
        if(retired)return;
        retired=true;
        if(level!=null&&!level.isClientSide())linkPorts(false);
        if(level instanceof ServerLevel server)for(var player:java.util.List.copyOf(server.players()))
            if(player.containerMenu instanceof CosmicMenu menu&&menu.ownedBy(this))player.closeContainer();
    }
    public int status(){return status;}

    /** 装置の様子（Jade・WTHIT・工場モニター）。画面のヘッダーと同じ分け方。蓄電器の出し入れは、作る・使う電力に入れない。 */
    @Override
    public io.github.genichimaruo.singulo.machine.MachineReport report() {
        boolean active = switch (kind()) {
            case RESERVOIR -> tank.getFluidAmount() > 0;
            case ACCUMULATOR -> stored >= 1_000_000;
            default -> core;
        };
        io.github.genichimaruo.singulo.machine.MachineReport.State s = switch (status) {
            case 0 -> active ? io.github.genichimaruo.singulo.machine.MachineReport.State.RUN : io.github.genichimaruo.singulo.machine.MachineReport.State.IDLE;
            case 2 -> io.github.genichimaruo.singulo.machine.MachineReport.State.IDLE;
            default -> io.github.genichimaruo.singulo.machine.MachineReport.State.BROKEN;
        };
        int using = kind() == ACCUMULATOR ? 0 : (int) Math.min(Integer.MAX_VALUE, lastIn * 1_000_000L);
        return new io.github.genichimaruo.singulo.machine.MachineReport(s, Component.translatable("gui.singulo.cosmic.state." + status), java.util.List.of(), progress, duration,
                stored, capacity(), using, 0, ItemStack.EMPTY, 0, java.util.List.of(), 0);
    }
    public boolean core(){return core;}
    public boolean working(){return working;}
    public int progress(){return progress;}
    public int duration(){return duration;}
    @Override public int remainingTicks() { return duration > 0 ? Math.max(1, duration - progress) : -1; }
    public int lastIn(){return lastIn;}
    public int lastOut(){return lastOut;}
    public ItemStack reserved(){return reserved;}
    public int tankCapacity(){return PackBalance.dedicatedTank(kind()==RESERVOIR?FLUID_CAPACITY:16_000);}
    public io.github.genichimaruo.singulo.energy.LongEnergyHandler energyFor(Direction side){return side==null?both:kind()==ACCUMULATOR&&side==back().getOpposite()?output:input;}
    public io.github.genichimaruo.singulo.compat.TankFluidAccess fluidFor(Direction side){return side==null?fluidBoth:kind()==RESERVOIR&&side==back().getOpposite()?fluidOutput:fluidInput;}
    public IItemHandler automation(){return automation;}

    @Override
    public void setBlockState(BlockState state) {
        BlockState previous = getBlockState();
        if (level != null && !level.isClientSide() && previous.hasProperty(AbstractMachineBlock.FACING)
                && (!state.hasProperty(AbstractMachineBlock.FACING) || previous.getValue(AbstractMachineBlock.FACING) != state.getValue(AbstractMachineBlock.FACING))) linkPorts(false);
        super.setBlockState(state);
        if (previous.getBlock() != state.getBlock()
                || previous.getValue(AbstractMachineBlock.FACING) != state.getValue(AbstractMachineBlock.FACING)) {
            structure = null;
            if (level != null && !level.isClientSide()) level.invalidateCapabilities(worldPosition);
        }
    }

    /** Every external mutation checks the live blocks. The coordinates and expected parts stay fixed until rotation. */
    public boolean ready() {
        if (!(level instanceof ServerLevel server) || !menuActive()) return false;
        if (structure == null) structure = CosmicLayouts.of(kind()).at(worldPosition, back(), getBlockState().getBlock());
        Boolean formed = structure.matches(server);
        int next = formed == null ? 2 : formed ? 0 : 1;
        if (status != next) {
            status = next;
            setChanged();
        }
        return Boolean.TRUE.equals(formed);
    }
    /** 前の判定で完成していたか（保存しない）と、読み込み後に1回でも判定したか（読み込み直しでは演出しない）。 */
    private boolean wasFormed, checked = true;

    /** 未完成から完成になったら、ほかのマルチブロックと同じく部品へ光を走らせて起動音を鳴らす。読み込み待ちは崩れたと見なさない。 */
    private void formationEffect(ServerLevel level,boolean formed){
        if(status==2)return;
        if(formed&&!wasFormed&&checked){
            var shape=CosmicLayouts.of(kind());
            java.util.List<BlockPos> parts=new ArrayList<>();
            for(int x=0;x<shape.width();x++)for(int y=0;y<shape.height();y++)for(int z=0;z<shape.depth();z++){
                var k=shape.slot(x,y,z).kind();
                if(k==io.github.genichimaruo.singulo.multiblock.ShapeSpec.Kind.PART||k==io.github.genichimaruo.singulo.multiblock.ShapeSpec.Kind.PANEL)
                    parts.add(shape.pos(worldPosition,back(),x,y,z));
            }
            parts.sort(java.util.Comparator.comparingDouble(p->p.distSqr(worldPosition)));
            io.github.genichimaruo.singulo.multiblock.FormationEffect.play(level,worldPosition,parts);
        }
        wasFormed=formed;checked=true;
    }
    /** 同期間隔は従来どおり。停止中に同じデータで保存と再描画を繰り返さない。 */
    private boolean syncPending = true;

    @Override
    public void setChanged() {
        syncPending = true;
        super.setChanged();
    }

    private void budgets() {
        long now = level == null ? 0 : level.getGameTime();
        if (now == budgetTick) return;
        budgetTick = now;
        int in = (int) (tickIn / 1_000_000), out = (int) (tickOut / 1_000_000);
        tickIn = tickOut = 0;
        if (in != lastIn || out != lastOut) {
            lastIn = in;
            lastOut = out;
            setChanged();
        }
    }
    public static void serverTick(Level level,BlockPos pos,BlockState state,CosmicChamberBlockEntity be) {
        if (!be.menuActive()) return;
        be.budgets();
        boolean formed=be.ready();
        be.formationEffect((ServerLevel)level,formed);
        be.linkPorts(formed);
        if(formed) {
            if(be.kind()==ACCUMULATOR){be.pushPower();be.chargeItems();}
            else if (be.kind() == RESERVOIR && !be.tank.isEmpty()) {
                Direction front = be.back().getOpposite();
                BlockPos target = be.neighbors.at(front);
                MultiblockPortBlockEntity.pushFluids(level, target, front.getOpposite(), be.tank);
            }
            else if(be.kind()==SPINDLE)be.process((ServerLevel)level);
        }
        be.updateWorking(formed);
        // 稼働灯: 構造が完成していて、中身があるあいだ点く（紡糸機の動作音は working で決まる）
        boolean lit=be.status==0&&switch(be.kind()){case RESERVOIR->!be.tank.isEmpty();case ACCUMULATOR->be.stored>0;default->be.core;};
        AbstractMachineBlock.updateLit(be, lit, Block.UPDATE_CLIENTS);
        if (be.syncPending && level.getGameTime() % 20 == 0) {
            be.syncPending = false;
            level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
        }
    }
    private void updateWorking(boolean formed) {
        workHold=formed?Math.max(0,workHold-1):0;
        boolean next=workHold>0;
        if(working==next)return;
        working=next;
        // 音の切り替えを定期の同期まで待たせない
        level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
    }
    private void pushPower() {
        if (stored <= 0) return;
        Direction front = back().getOpposite();
        var target = AdjacentEnergy.Receiver.at(LoadedChunks.target(level, neighbors.at(front)), front.getOpposite());
        if (target == null) return;
        sendPower(target.storage(), () -> menuActive() && front == back().getOpposite() && target.connected());
    }

    private void sendPower(net.neoforged.neoforge.transfer.energy.EnergyHandler target,
                           java.util.function.BooleanSupplier connected) {
        budgets();
        long offered=Math.min(stored,Math.max(0,rate()-tickOut));
        if (offered > 0) io.github.genichimaruo.singulo.energy.EnergyTransfers.moveLong(output, target, offered, connected);
    }
    private void process(ServerLevel server) {
        if(!core) {
            if(stored<CORE_COST || !items.getStackInSlot(2).is(BuiltInRegistries.ITEM.getValue(Singulo.id("singularity_seed"))))return;
            stored-=CORE_COST;items.extractItem(2,1,false);core=true;setChanged();
            // 開く演出をすぐ見せる
            level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
            io.github.genichimaruo.singulo.registry.SinguloSounds.playAt(level,worldPosition,"wormhole_generator_open",0.7F,1.5F);
        }
        if(!reserved.isEmpty()) {
            if(progress<duration && stored>=cost){stored-=cost;progress++;workHold=WORK_HOLD;setChanged();}
            if(progress>=duration && fits(reserved)){
                ItemStack out=items.getStackInSlot(3);
                if(out.isEmpty())items.setStackInSlot(3,reserved.copy());else {out.grow(reserved.getCount());items.setStackInSlot(3,out);}
                reserved=ItemStack.EMPTY;progress=0;duration=0;setChanged();
            }
            return;
        }
        if(server.getGameTime()%10!=0)return;
        for(var holder:io.github.genichimaruo.singulo.recipe.RecipeTweaks.adjustAll(server.recipeAccess().recipeMap().byType(SinguloRecipes.MACHINE.get()))){
            MachineRecipe r=holder.value();
            // This chamber has one ordinary output and no catalyst, mass or fluid-output slots.
            // Refuse incompatible data-pack recipes before reserving any resources.
            if(r.mass().isPresent() || r.restore().isPresent()
                    || !r.byproduct().isEmpty() || !r.fluidResults().isEmpty() || r.energy()<0
                    || r.ingredients().stream().anyMatch(in->in.count()<=0 || in.uses()>0 || in.tier()>0)
                    || r.fluidIngredients().stream().anyMatch(in->in.amount()<=0))continue;
            int[] left={items.getStackInSlot(0).getCount(),items.getStackInSlot(1).getCount()},take=new int[2];boolean valid=true;
            for(var in:r.ingredients()){
                int need=in.count();
                for(int i=0;i<2&&need>0;i++)if(in.ingredient().test(items.getStackInSlot(i))){int n=Math.min(left[i],need);left[i]-=n;take[i]+=n;need-=n;}
                if(need>0)valid=false;
            }
            long coolant=0;
            for(var in:r.fluidIngredients()){if(!in.matches(tank.getFluid()))valid=false;coolant+=in.amount();}
            if(!valid || coolant>tank.getFluidAmount() || coolant<0 || stored<io.github.genichimaruo.singulo.recipe.RecipeNumbers.energy(r.energy()) || !fits(r.result()))continue;
            for(int i=0;i<2;i++)items.extractItem(i,take[i],false);
            tank.drain((int)coolant,IFluidHandler.FluidAction.EXECUTE);
            reserved=r.result().copy();progress=0;duration=Math.max(1,r.time());cost=io.github.genichimaruo.singulo.recipe.RecipeNumbers.energy(r.energy());setChanged();return;
        }
    }
    private boolean fits(ItemStack product){ItemStack out=items.getStackInSlot(3);return !product.isEmpty() && product.getCount()<=product.getMaxStackSize() && (out.isEmpty() || ItemStack.isSameItemSameComponents(out,product) && out.getCount()+product.getCount()<=out.getMaxStackSize());}

    private final net.neoforged.neoforge.transfer.transaction.SnapshotJournal<long[]> energyJournal = new net.neoforged.neoforge.transfer.transaction.SnapshotJournal<>() {
        @Override protected long[] createSnapshot(){return new long[]{stored,budgetTick,tickIn,tickOut,lastIn,lastOut};}
        @Override protected void revertToSnapshot(long[] v){stored=v[0];budgetTick=v[1];tickIn=v[2];tickOut=v[3];lastIn=(int)v[4];lastOut=(int)v[5];}
        @Override protected void onRootCommit(long[] v){if(stored!=v[0])setChanged();}
    };
    private final class Energy implements MultiblockPortBlockEntity.EnergyOutput {
        @Override public boolean hasOutput() {
            return stored > 0 && level != null && (budgetTick != level.getGameTime() || tickOut < rate());
        }

        private final boolean receive,extract;
        Energy(boolean receive,boolean extract){this.receive=receive;this.extract=extract;}
        @Override public long insertLong(long amount,net.neoforged.neoforge.transfer.transaction.TransactionContext tx){
            if(amount<0)throw new IllegalArgumentException("Negative energy insertion");
            if(!receive||amount==0||kind()==RESERVOIR||!ready())return 0;
            energyJournal.updateSnapshots(tx);budgets();
            long n=Math.min(amount,Math.min(Math.max(0,capacity()-stored),Math.max(0,rate()-tickIn)));
            stored+=n;tickIn+=n;return n;
        }
        @Override public long extractLong(long amount,net.neoforged.neoforge.transfer.transaction.TransactionContext tx){
            if(amount<0)throw new IllegalArgumentException("Negative energy extraction");
            if(charging||!canExtract()||amount==0||!ready())return 0;
            energyJournal.updateSnapshots(tx);budgets();
            long n=Math.min(amount,Math.min(stored,Math.max(0,rate()-tickOut)));stored-=n;tickOut+=n;return n;
        }
        @Override public long getAmountAsLong(){return stored;}
        @Override public long getCapacityAsLong(){return capacity();}
        @Override public boolean canReceive(){return receive&&kind()!=RESERVOIR;}
        @Override public boolean canExtract(){return extract&&kind()==ACCUMULATOR;}
    }
    private final class Fluids implements io.github.genichimaruo.singulo.compat.TankFluidAccess, FluidOutlet {
        public TransactionalFluidTank tankAt(int index) { return tank; }
        public boolean allowsInsert(int index) { return fill && ready(); }
        public boolean allowsExtract(int index) { return drain && kind() == RESERVOIR && ready(); }
        private final boolean fill,drain;
        Fluids(boolean fill,boolean drain){this.fill=fill;this.drain=drain;}
        @Override public void pushTo(IFluidHandler dest) {
            if (drain && kind() == RESERVOIR && ready()) tank.pushTo(dest);
        }
        public int getTanks(){return kind()==ACCUMULATOR?0:1;}
        public FluidStack getFluidInTank(int n){return n==0?tank.getFluid().copy():FluidStack.EMPTY;}
        public int getTankCapacity(int n){return n==0?tankCapacity():0;}
        public boolean isFluidValid(int n,FluidStack f){return n==0&&kind()!=ACCUMULATOR&&(kind()==RESERVOIR||f.getFluid()==io.github.genichimaruo.singulo.registry.SinguloFluids.get("liquid_helium"));}
        public int fill(FluidStack f,FluidAction action){
            if(!fill||!isFluidValid(0,f)||!ready())return 0;
            int room=Math.max(0,tankCapacity()-tank.getFluidAmount());return tank.fill(f.copyWithAmount(Math.min(f.getAmount(),room)),action);
        }
        public FluidStack drain(FluidStack f,FluidAction a){return drain&&kind()==RESERVOIR&&ready()?tank.drain(f,a):FluidStack.EMPTY;}
        public FluidStack drain(int n,FluidAction a){return drain&&kind()==RESERVOIR&&ready()?tank.drain(n,a):FluidStack.EMPTY;}
    }
    public BlockPos portPos(int index){
        return neighbors.at(index==0?back().getCounterClockWise():back().getClockWise());
    }
    public int portMode(int index){return portModes[index];}
    public void cyclePort(int index){
        portModes[index]=(portModes[index]+1)%3;
        setChanged();
        if(level!=null&&!level.isClientSide()){
            level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
            // つないだパイプにつなぎ直させる（出し入れできる物が変わった）
            level.updateNeighborsAt(portPos(index),level.getBlockState(portPos(index)).getBlock());
        }
    }
    /** 回転や建て直しで左右どちらの口でもなくなった座標からは出し入れしない。 */
    private int modeOf(BlockPos port) {
        if (port.equals(portPos(0))) return portModes[0];
        return port.equals(portPos(1)) ? portModes[1] : -1;
    }

    private boolean outputPort(BlockPos port) {
        int mode = modeOf(port);
        return mode == PORT_OUTPUT || mode == PORT_BOTH;
    }

    /** 形が完成している間だけ、ポートをこの制御卓へつなぐ。 */
    private void linkPorts(boolean formed){
        for(int i=0;i<2;i++){
            BlockPos at=portPos(i);
            if(LoadedChunks.blockEntity(level, at) instanceof io.github.genichimaruo.singulo.multiblock.PortBlockEntity port
                    && (formed || worldPosition.equals(port.controllerPos())))
                port.link(formed?worldPosition:null);
        }
    }
    @SuppressWarnings("unchecked")
    @Override public <T> T portCapability(BlockPos port,net.neoforged.neoforge.capabilities.BlockCapability<T,Direction> capability){
        int mode = modeOf(port);
        if (mode < 0) return null;
        if(capability==Capabilities.Energy.BLOCK){
            if(kind()==RESERVOIR)return null;
            return (T)(mode==PORT_INPUT?input:mode==PORT_OUTPUT?output:both);
        }
        if(capability==Capabilities.Fluid.BLOCK){
            if(kind()==ACCUMULATOR)return null;
            return (T)(mode==PORT_INPUT?fluidInput:mode==PORT_OUTPUT?fluidOutput:fluidBoth);
        }
        if(capability==Capabilities.Item.BLOCK){
            if(kind()!=SPINDLE)return null;
            return (T) transferItems(mode != PORT_OUTPUT, mode != PORT_INPUT);
        }
        return null;
    }
    @Override public IItemHandler ejectItems(BlockPos port) {
        return kind() == SPINDLE && !items.getStackInSlot(3).isEmpty() && outputPort(port) ? itemOutput : null;
    }

    @Override public IFluidHandler ejectFluids(BlockPos port) {
        return kind() == RESERVOIR && !tank.isEmpty() && outputPort(port) ? fluidOutput : null;
    }

    /** 充電の枠の物を充電する（出す電力の上限 rate の残りまで。充電に使った分は出した電力に数える）。 */
    private void chargeItems(){
        if (items.getStackInSlot(0).isEmpty()) return;
        budgets();
        // 送電余力がなくても満充電の品は出力枠に移す。
        long available = Math.min(stored, Math.max(0, rate() - tickOut));
        long used;
        charging = true;
        try {
            used = Math.clamp(io.github.genichimaruo.singulo.energy.ItemCharging.tick(items, 0, 3, available), 0L, available);
        } finally {
            charging = false;
        }
        if (used > 0) {
            stored -= used;
            tickOut += used;
            setChanged();
        }
    }
    @Override public void openMenu(ServerPlayer player){player.openMenu(this,b->{b.writeBlockPos(worldPosition);b.writeVarInt(kind());});}
    @Override public Component getDisplayName(){return Component.translatable(getBlockState().getBlock().getDescriptionId());}
    @Override public AbstractContainerMenu createMenu(int id,Inventory inv,Player player){
        return new CosmicMenu(id,inv,worldPosition,items,kind(),SyncedInts.server(CosmicMenu.COUNT,i->switch(i){
            case 0->kind();case 1->status;case 2->(int)(stored/1_000_000);case 3->(int)(capacity()/1_000_000);
            case 4->lastIn;case 5->lastOut;case 6->tank.getFluidAmount();case 7->tankCapacity();case 8->progress;case 9->duration;case 10->core?1:0;
            case 11->tank.isEmpty()?0:BuiltInRegistries.FLUID.getId(tank.getFluid().getFluid())+1;case 12->portModes[0];case 13->portModes[1];default->0;
        }),this);
    }
    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider registries){
        super.saveAdditional(tag,registries);tag.put("items",io.github.genichimaruo.singulo.compat.NbtCompat.serialize(items, registries));write(tag,registries);
    }
    private void write(CompoundTag tag,HolderLookup.Provider registries){
        tag.putLong("stored",stored);tag.put("tank",io.github.genichimaruo.singulo.compat.NbtCompat.writeTank(tank, registries,new CompoundTag()));
        tag.putInt("progress",progress);tag.putInt("duration",duration);tag.putInt("cost",cost);tag.putBoolean("core",core);tag.putInt("status",status);
        tag.putInt("in",lastIn);tag.putInt("out",lastOut);tag.putIntArray("ports",portModes);if(!reserved.isEmpty())tag.put("reserved",io.github.genichimaruo.singulo.compat.NbtCompat.save(reserved, registries));
    }
    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider registries){
        super.loadAdditional(tag,registries);
        if(tag.contains("items")){checked=false;}                 // 保存データから読み込んだ: 最初の判定では演出しない
        if(tag.contains("items"))io.github.genichimaruo.singulo.storage.FixedInventory.load(items, registries, tag.getCompoundOrEmpty("items"));
        stored=Math.max(0,Math.min(capacity(),tag.getLongOr("stored", 0L)));io.github.genichimaruo.singulo.compat.NbtCompat.readTank(tank, registries,tag.getCompoundOrEmpty("tank"));
        duration=Math.max(0,tag.getIntOr("duration", 0));progress=Math.max(0,Math.min(duration,tag.getIntOr("progress", 0)));cost=Math.max(0,tag.getIntOr("cost", 0));core=tag.getBooleanOr("core", false);working=tag.getBooleanOr("working", false);
        status=tag.getIntOr("status", 0);lastIn=tag.getIntOr("in", 0);lastOut=tag.getIntOr("out", 0);
        int[] ports=tag.getIntArray("ports").orElseGet(() -> new int[0]);
        if(ports.length==2)for(int i=0;i<2;i++)portModes[i]=Math.floorMod(ports[i],3);
        reserved=tag.contains("reserved")?io.github.genichimaruo.singulo.compat.NbtCompat.parseOptional(registries,tag.getCompoundOrEmpty("reserved")):ItemStack.EMPTY;
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries){CompoundTag tag=new CompoundTag();write(tag,registries);tag.putBoolean("working",working);return tag;}
    @Override public Packet<ClientGamePacketListener> getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}

    public net.neoforged.neoforge.transfer.ResourceHandler<net.neoforged.neoforge.transfer.item.ItemResource> transferItems() { return transferItems(true,true); }
    private net.neoforged.neoforge.transfer.ResourceHandler<net.neoforged.neoforge.transfer.item.ItemResource> transferItems(boolean allowInsert, boolean allowExtract) {
        return new io.github.genichimaruo.singulo.compat.ItemTransferView(items,(slot,r) -> allowInsert && ready() && slot != 3,(slot,r) -> allowExtract && ready() && slot == 3);
    }
}
