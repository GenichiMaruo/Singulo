package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.android.AndroidFabricatorBlockEntity;
import io.github.genichimaruo.singulo.android.RuinAndroidRegistration;
import io.github.genichimaruo.singulo.ruin.GradedStructure;
import io.github.genichimaruo.singulo.ruin.GuardDockBlockEntity;
import io.github.genichimaruo.singulo.ruin.RuinCacheBlockEntity;
import java.io.IOException;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.nio.file.Files;
import java.util.TreeMap;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.LevelResource;

/** Dedicated disposable world only. No writes to the normal artifact or a production registry. */
public final class ObservationWorldgenProbe implements ModInitializer {
    private static final String PHASE = System.getProperty("singulo.fabric.observationPhase", "");

    @Override
    public void onInitialize() {
        check(PHASE.equals("seed") || PHASE.equals("reopen"), "Explicit observation phase required");
        RuinAndroidRegistration.register(); // Original IDs, entity types and live fabricator, not a dummy block.
        ServerLifecycleEvents.SERVER_STARTED.register(ObservationWorldgenProbe::inspect);
    }

    private static void inspect(MinecraftServer server) {
        var root = server.getWorldPath(LevelResource.ROOT).normalize();
        check(root.getFileName().toString().equals("observation-probe"), "Use the disposable observation-probe world only");
        var marker = root.resolve("singulo-observation-probe.txt");
        check(Files.exists(marker) == PHASE.equals("reopen"), "Seed requires a blank marker; reopen requires the exact seed world");

        var level = server.overworld();
        var key = ResourceKey.create(Registries.STRUCTURE, SinguloFabric.id("observation_post"));
        var holder = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(key);
        check(holder.value() instanceof GradedStructure, "Expected the real graded jigsaw wrapper");
        var found = level.getChunkSource().getGenerator().findNearestMapStructure(
                level, HolderSet.direct(holder), new BlockPos(0, 80, 0), 64, false);
        check(found != null && found.getSecond().is(key), "Original random-spread placement did not locate the Observation Post");
        var center = new ChunkPos(found.getFirst());
        var site = new TreeMap<String, String>();
        RuinCacheBlockEntity source = null;
        for (int x = center.x - 2; x <= center.x + 2; x++) {
            for (int z = center.z - 2; z <= center.z + 2; z++) {
                var chunk = level.getChunk(x, z);
                // Packed worldgen BlockEntity data is materialized by vanilla here.
                for (BlockPos pos : chunk.getBlockEntitiesPos()) {
                    var be = level.getBlockEntity(pos);
                    if (be instanceof RuinCacheBlockEntity cache && cache.ruin().equals("observation_post")) {
                        check(!cache.placedByPlayer() && !cache.isSealed(), "Site cache lost its original natural/open state");
                        if (PHASE.equals("seed")) cache.refillIfDue(level, level.getGameTime());
                        int controlUnits = 0;
                        for (int i = 0; i < cache.getContainerSize(); i++) {
                            var stack = cache.getItem(i);
                            if (stack.is(SinguloFabric.DEGRADED_CONTROL_UNIT)) controlUnits += stack.getCount();
                        }
                        check(controlUnits >= (PHASE.equals("seed") ? 6 : 5) && controlUnits <= (PHASE.equals("seed") ? 10 : 9), "Original generated cache did not roll the configured control-unit range");
                        source = cache;
                        site.put("cache@" + pos.toShortString(), Integer.toString(controlUnits - (PHASE.equals("seed") ? 1 : 0)));
                    } else if (be instanceof GuardDockBlockEntity dock) {
                        site.put("dock@" + pos.toShortString(), Integer.toString(dock.tier()));
                    } else if (be instanceof AndroidFabricatorBlockEntity) {
                        site.put("fabricator@" + pos.toShortString(), "present");
                    } else if (be instanceof io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity seal) {
                        check(seal.phase() == io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity.Phase.SEALED,
                                "Natural container was not sealed");
                        site.put("container@" + pos.toShortString(), Integer.toString(seal.tier()));
                    }
                }
            }
        }
        for (String part : new String[]{"cache", "dock", "fabricator", "container"}) {
            check(site.keySet().stream().filter(label -> label.startsWith(part + "@")).count() == 1,
                    "Expected exactly one generated " + part + ": " + site);
        }
        check(site.entrySet().stream().filter(e -> e.getKey().startsWith("dock@") || e.getKey().startsWith("container@"))
                .allMatch(e -> e.getValue().equals("1")), "Original dock and sealed-container tiers changed: " + site);
        String evidence = found.getFirst().toShortString() + "\n" + site;
        check(source != null, "Natural cache not found");
        var cache = java.util.Objects.requireNonNull(source);
        // Fixture terminal on a disposable adjacent chunk; no original blocks replaced.
        var station = new BlockPos((center.x + 3) * 16 + 8, level.getMaxBuildHeight() - 20, center.z * 16 + 8);
        var chunk = new ChunkPos(station);
        if (PHASE.equals("reopen")) {
            level.getChunk(chunk.x, chunk.z);
            check(level.getBlockEntity(station) instanceof ProcessingMachine machine
                    && machine.inventory().getItem(machine.outputSlot()).is(SinguloFabric.CONTROL_UNIT),
                    "Same-world reopen lost the restored control unit");
            try { check(evidence.equals(Files.readString(marker)), "Same-world reopen disagreed with natural cache consumption: " + site); }
            catch (IOException e) { throw new IllegalStateException("Cannot read proof marker", e); }
            finish(server,evidence);
            return;
        }
        ItemStack unit = ItemStack.EMPTY;
        for (int i=0; i<cache.getContainerSize(); i++) {
            if (cache.getItem(i).is(SinguloFabric.DEGRADED_CONTROL_UNIT)) {
                unit = cache.removeItem(i,1);
                break;
            }
        }
        check(unit.is(SinguloFabric.DEGRADED_CONTROL_UNIT), "Generated cache could not supply the real degraded unit");
        check(level.getBlockState(station).isAir(), "Probe terminal position is not empty");
        level.setChunkForced(chunk.x,chunk.z,true);
        level.setBlockAndUpdate(station,SinguloFabric.ARCHIVE_TERMINAL.defaultBlockState());
        var machine=(ProcessingMachine)level.getBlockEntity(station);
        var inv=machine.inventory();
        inv.setItem(0,new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("basic_circuit"))));
        inv.setItem(1,new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("ceramic_substrate"))));
        inv.setItem(2,new ItemStack(Items.COPPER_INGOT,2));
        inv.setItem(3,unit);
        int[] paid={0}, elapsed={0};
        ServerTickEvents.END_SERVER_TICK.register(ticking->{
            if(ticking!=server) return;
            check(++elapsed[0] <= 1200,"Timed out waiting for natural-cache archive restoration");
            if(inv.getItem(machine.outputSlot()).is(SinguloFabric.CONTROL_UNIT)){
                check(paid[0]==400 && machine.energy().getAmount()==0 && java.util.stream.IntStream.range(0,4).allMatch(i->inv.getItem(i).isEmpty()),
                        "Original archive restoration did not consume exactly 400 × 40 FE and original inputs");
                try { Files.writeString(marker,evidence); }
                catch(IOException e){ throw new IllegalStateException("Cannot write proof marker",e); }
                finish(server,evidence);
            } else if(paid[0]<400 && machine.energy().getAmount()==0){
                try(var tx=Transaction.openOuter()){
                    check(machine.energy().insert(40,tx)==40,"Archive did not accept original energy");
                    tx.commit();
                }
                paid[0]++;
            }
        });
    }

    private static void finish(MinecraftServer server,String evidence) {
        System.out.println("SINGULO_OBSERVATION_WORLDGEN_OK " + PHASE + " " + evidence.replace('\n', ' '));
        System.out.println("SINGULO_OBSERVATION_ARCHIVE_OK "+PHASE);
        server.halt(false);
    }

    private static void check(boolean condition, String detail) {
        if (!condition) throw new IllegalStateException(detail);
    }
}
