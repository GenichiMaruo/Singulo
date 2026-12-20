package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.SinguloItem;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import team.reborn.energy.api.EnergyStorage;

public final class GravityStabilizerGameTests implements FabricGameTest, ModInitializer {
    @Override public void onInitialize(){
        Registry.register(BuiltInRegistries.ITEM,SinguloFabric.id("gravity_field_stabilizer"),new SinguloItem(new Item.Properties(),5,false));
    }
    private static ItemStack item(String id){return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id)));}

    @GameTest(template=EMPTY_STRUCTURE,timeoutTicks=1720)
    public void gravityStabilizerUsesDustFromActualEndCollectors(GameTestHelper h){
        var level=h.getLevel();
        var end=level.getServer().getLevel(Level.END);
        var source=new BlockPos(160136,80,160136);
        end.setChunkForced(source.getX()>>4,source.getZ()>>4,true);
        end.getChunk(source);
        for(int x=0;x<4;x++){
            var at=source.east(x);
            for(int y=end.getMinBuildHeight();y<at.getY();y++)end.setBlock(at.atY(y),Blocks.AIR.defaultBlockState(),3);
            end.setBlockAndUpdate(at,VoidCollector.BLOCK.defaultBlockState());
        }
        var boardPos=new BlockPos(3,2,3);
        h.setBlock(boardPos,SinguloFabric.PRECISION_ASSEMBLER);
        ProcessingMachine machine=h.getBlockEntity(boardPos);
        var board=machine.inventory();
        var original=level.getRecipeManager().getAllRecipesFor(SinguloFabric.MACHINE_RECIPE).stream()
                .filter(r->r.id().equals(SinguloFabric.id("precision_assembler/gravity_field_stabilizer"))).findFirst().orElseThrow().value();
        h.assertTrue(original.stage()==5 && original.time()==400 && original.energy()==100,
                "Original gravity-stabilizer stage, ticks or working FE changed");
        int[] paid={0};
        long[] startedAt={-1};
        boolean[] active={false};
        var power=EnergyStorage.SIDED.find(level,h.absolutePos(boardPos),Direction.DOWN);
        h.onEachTick(()->{
            if(active[0] && board.getItem(machine.outputSlot()).isEmpty() && machine.energy().getAmount()==0){
                try(var tx=Transaction.openOuter()){
                    h.assertTrue(power.insert(100,tx)==100,"Original energy receiver did not accept 100 FE");
                    tx.commit();paid[0]++;
                }
            }
        });
        h.startSequence().thenWaitUntil(()->{
            for (int x = 0; x < 4; x++) {
                var at = source.east(x);
                var collector = end.getBlockEntity(at);
                h.assertTrue(collector instanceof VoidCollector, "End collector is unavailable at " + at);
                var dustCollector = (VoidCollector) collector;
                h.assertTrue(dustCollector.getItem(0).is(VoidCollector.DUST),
                        "Waiting for authentic End Void Dust at " + at
                                + "; over void=" + VoidCollector.overVoid(end, at)
                                + ", progress=" + dustCollector.saveWithoutMetadata(end.registryAccess()).getDouble("progress"));
            }
        }).thenExecute(()->{
            int dust=0;
            for(int i=0;i<21;i++){
                int square=ProcessingStation.assemblySquare(i);
                char symbol=original.shape().get(square/5).charAt(square%5);
                if (symbol==' ')continue;
                board.setItem(i,switch(symbol){
                    case 'A'->item("exotic_matter");
                    case 'B'->item("optical_lattice_substrate");
                    case 'C'->((VoidCollector)end.getBlockEntity(source.east(dust++))).removeItem(0,1);
                    case 'D'->item("cold_atoms");
                    default->throw new IllegalStateException("Unexpected original ingredient "+symbol);
                });
            }
            h.assertTrue(java.util.stream.IntStream.range(0,21).filter(i -> board.getItem(i).is(VoidCollector.DUST)).count()==4,
                    "Collected dust was not installed in all four cells");
            h.assertTrue(dust==4,"Must use four actually collected Void Dust in the original cells");
            for(int x=0;x<4;x++)end.setBlockAndUpdate(source.east(x),Blocks.AIR.defaultBlockState());
            end.setChunkForced(source.getX()>>4,source.getZ()>>4,false);
            startedAt[0]=level.getGameTime();
            active[0]=true;
        }).thenWaitUntil(()->h.assertTrue(EntanglementSynthesizer.matches(board.getItem(machine.outputSlot()),"gravity_field_stabilizer",1),
                "Expected original stabilizer after full cost and processing; elapsed="
                        + (level.getGameTime()-startedAt[0]) + ", paid ticks=" + paid[0]
                        + ", progress=" + machine.progress() + ", state=" + machine.state()
                        + ", stored FE=" + machine.energy().getAmount()
                        + ", output=" + board.getItem(machine.outputSlot())
                        + ", same machine=" + (level.getBlockEntity(h.absolutePos(boardPos))==machine))).thenExecute(()->{
            h.assertTrue(paid[0]==400 && machine.energy().getAmount()==0 && java.util.stream.IntStream.range(0,21).allMatch(i->board.getItem(i).isEmpty()),
                    "Expected exact original component consumption and 40,000 FE");
        }).thenSucceed();
    }
}
