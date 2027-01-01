package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

public final class HawkingAssemblyGameTests implements ModInitializer,FabricGameTest {
    @Override public void onInitialize(){ HawkingAssembly.registerIsolated(); }
    @GameTest(template=EMPTY_STRUCTURE,timeoutTicks=850)
    public void realNihoniumPlateBecomesHawkingCollector(GameTestHelper h) {
        var blocks = new Block[]{SinguloFabric.KILN,SinguloFabric.COMPRESSOR,SinguloFabric.PRECISION_ASSEMBLER};
        var machines=new ProcessingMachine[3];
        for(int i=0;i<3;i++){
            var p=new BlockPos(i+1,2,1);
            h.setBlock(p,blocks[i]);machines[i]=h.getBlockEntity(p);
        }
        var outputs=new net.minecraft.world.item.Item[]{HawkingAssembly.INGOT,HawkingAssembly.PLATE,HawkingAssembly.COLLECTOR};
        int[] costs={200,40,100}, quantity={2,2,1}, working={400,160,220}, paid={0,0,0};
        int[] stage={0};
        machines[0].inventory().setItem(0,new ItemStack(HawkingAssembly.RAW,4));
        h.onEachTick(()->{
            int s=stage[0];if(s==3)return;
            var m=machines[s];
            if(m.inventory().getItem(m.outputSlot()).getCount()>=quantity[s] || m.energy().getAmount()>0)return;
            try(var tx=Transaction.openOuter()){
                h.assertTrue(m.energy().insert(costs[s],tx)==costs[s],"Original per-tick power failed");
                tx.commit();paid[s]++;
            }
        });
        var sequence=h.startSequence();
        for(int n=0;n<3;n++){
            final int s=n;
            var m=machines[s];
            sequence=sequence.thenWaitUntil(()->{
                var out=m.inventory().getItem(m.outputSlot());
                h.assertTrue(out.is(outputs[s]) && out.getCount()==quantity[s],"Original product did not finish in stage "+s);
            }).thenExecute(()->{
                int inputs=s==2?21:1;
                h.assertTrue(paid[s]==working[s] && java.util.stream.IntStream.range(0,inputs).allMatch(i->m.inventory().getItem(i).isEmpty()),"Incorrect actual input or FE receipt for stage "+s);
                if(s==0)machines[1].inventory().setItem(0,m.inventory().removeItem(m.outputSlot(),2));
                if(s==1){
                    var plates=m.inventory().removeItem(m.outputSlot(),2);
                    var recipe=h.getLevel().getRecipeManager().getAllRecipesFor(SinguloFabric.MACHINE_RECIPE).stream()
                            .filter(r->r.id().equals(SinguloFabric.id("precision_assembler/hawking_collector"))).findFirst().orElseThrow().value();
                    for(int cell=0;cell<21;cell++){
                        int square=ProcessingStation.assemblySquare(cell);
                        var stack=switch(recipe.shape().get(square/5).charAt(square%5)){
                            case 'A'->item("optical_lattice_substrate");
                            case 'B'->item("entangled_element");
                            case 'C'->item("exotic_matter");
                            case 'D'->plates.split(1);
                            default->ItemStack.EMPTY;
                        };
                        machines[2].inventory().setItem(cell,stack);
                    }
                    h.assertTrue(plates.isEmpty(),"Use both actual compressor plates as the collector input");
                }
                stage[0]++;
            });
        }
        sequence.thenSucceed();
    }
    private static ItemStack item(String name){return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(name)));}
}
