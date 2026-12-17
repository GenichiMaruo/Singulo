package io.github.genichimaruo.singulo.fabric;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import team.reborn.energy.api.EnergyStorage;

public final class PenroseIgnitionGameTests implements FabricGameTest,ModInitializer {
    @Override public void onInitialize(){ PenroseIgnition.registerIsolated(); }
    @GameTest(template="singulo:cold_chain",timeoutTicks=6800)
    public void formedAndPaidPenroseProducesOriginalHawkingCondensate(GameTestHelper h){
        var level=h.getLevel();
        var home=h.absolutePos(new BlockPos(4,2,4));
        var layout=PenroseIgnition.reactorLayout(home);
        h.assertTrue(layout.size()==138 && layout.values().stream().filter(r->r==PenroseIgnition.Role.GYRO).count()==6
                && layout.values().stream().filter(r->r==PenroseIgnition.Role.STABILIZER).count()==12,"Original ring roles changed");
        for(int x=(home.getX()-7)>>4;x<=(home.getX()+7)>>4;x++)for(int z=(home.getZ()-7)>>4;z<=(home.getZ()+7)>>4;z++){
            level.setChunkForced(x,z,true);level.getChunk(x,z);
        }
        level.setBlockAndUpdate(home,PenroseIgnition.CONTROLLER.defaultBlockState());
        var ref=new AtomicReference<>((PenroseIgnition)level.getBlockEntity(home));
        layout.forEach((p,role)->level.setBlockAndUpdate(p,PenroseIgnition.PARTS.get(role).defaultBlockState()));
        var obstruction=home.above(5).east();
        level.setBlockAndUpdate(obstruction,Blocks.GLASS.defaultBlockState());
        h.assertTrue(ref.get().insert(0,new ItemStack(PenroseIgnition.SEED))
                && ref.get().insert(3,new ItemStack(HawkingAssembly.COLLECTOR)),"Authentic seed and collector slots unavailable");
        long[] paid={0};boolean[] funding={false};
        h.onEachTick(()->{
            if(!funding[0] || paid[0]==50_000_000_000L)return;
            var port=EnergyStorage.SIDED.find(level,home,Direction.DOWN);
            try(var tx=Transaction.openOuter()){
                long got=port.insert(500_000_000L,tx);
                h.assertTrue(got==500_000_000L,"Original long charge rejected");
                tx.commit();paid[0]+=got;
            }
        });
        h.startSequence().thenIdle(45).thenExecute(()->{
            h.assertTrue(ref.get().state()==PenroseIgnition.State.UNFORMED && !ref.get().ignite(),"Blocked vacuum cannot ignite");
            level.setBlockAndUpdate(obstruction,Blocks.AIR.defaultBlockState());
        }).thenWaitUntil(()->h.assertTrue(ref.get().state()==PenroseIgnition.State.DORMANT,"Original ring did not form"))
        .thenExecute(()->h.assertTrue(ref.get().ignite(),"Formed dormant reactor did not accept ignition"))
        .thenIdle(205).thenExecute(()->{
            h.assertTrue(ref.get().state()==PenroseIgnition.State.DORMANT && ref.get().slot(0).is(PenroseIgnition.SEED),"Unfunded start lost seed");
            h.assertTrue(ref.get().ignite(),"Timeout must allow a new attempt");
            funding[0]=true;
        }).thenIdle(150).thenExecute(()->{
            h.assertTrue(paid[0]==50_000_000_000L && ref.get().state()==PenroseIgnition.State.IGNITING
                    && ref.get().slot(0).is(PenroseIgnition.SEED),"Paid start did not wait its original sequence");
        }).thenWaitUntil(()->h.assertTrue(ref.get().state()==PenroseIgnition.State.RUNNING,"Original paid ignition never completed"))
        .thenExecute(()->h.assertTrue(ref.get().mass()>499 && ref.get().mass()<=500 && ref.get().slot(0).isEmpty()
                && ref.get().slot(5).isEmpty(),"Original mass or seed consumption changed"))
        .thenIdle(3000).thenExecute(()->{
            var before=ref.get();
            int ticks=before.hawking();
            double mass=before.mass();
            var tag=before.saveWithoutMetadata(level.registryAccess());
            level.removeBlockEntity(home);
            var after=(PenroseIgnition)PenroseIgnition.CONTROLLER.newBlockEntity(home,level.getBlockState(home));
            level.setBlockEntity(after);after.loadWithComponents(tag,level.registryAccess());ref.set(after);
            h.assertTrue(ticks>0 && ticks<6000 && after.hawking()==ticks && after.mass()==mass
                    && after.slot(3).is(HawkingAssembly.COLLECTOR) && after.slot(5).isEmpty(),"Original timer or collector failed persistence");
        }).thenWaitUntil(()->h.assertTrue(ref.get().slot(5).is(PenroseIgnition.CONDENSATE),"No authentic condensate after full in-band cycle"))
        .thenExecute(()->h.assertTrue(ref.get().slot(5).getCount()==1 && ref.get().mass()>=150 && ref.get().mass()<=500
                && ref.get().hawking()==0,"One eligible full cycle must make exactly one condensate")).thenSucceed();
    }
}
