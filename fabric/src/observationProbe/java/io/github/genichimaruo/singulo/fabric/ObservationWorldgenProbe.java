package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.android.AndroidFabricatorBlockEntity;
import io.github.genichimaruo.singulo.android.RuinAndroidRegistration;
import io.github.genichimaruo.singulo.ruin.GradedStructure;
import io.github.genichimaruo.singulo.ruin.GuardDockBlockEntity;
import io.github.genichimaruo.singulo.ruin.RuinCacheBlockEntity;
import io.github.genichimaruo.singulo.ruin.RuinDiscovery;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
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
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.LevelResource;

/** Dedicated disposable world only. Uses the runtime registry without adding or replacing entries. */
public final class ObservationWorldgenProbe implements ModInitializer {
    private static final String PHASE = System.getProperty("singulo.fabric.observationPhase", "");

    @Override
    public void onInitialize() {
        check(PHASE.equals("seed") || PHASE.equals("reopen"), "Explicit observation phase required");
        if ("orbital-probe".equals(System.getProperty("singulo.fabric.siteProbe"))) {
            ServerLifecycleEvents.SERVER_STARTED.register(server -> OrbitalWorldgenProbe.inspect(server, PHASE));
        } else {
            ServerLifecycleEvents.SERVER_STARTED.register(ObservationWorldgenProbe::inspect);
        }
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
                        source = cache;
                        site.put("cache@" + pos.toShortString(), "pending");
                    } else if (be instanceof GuardDockBlockEntity dock) {
                        site.put("dock@" + pos.toShortString(), Integer.toString(dock.tier()));
                    } else if (be instanceof AndroidFabricatorBlockEntity) {
                        check(level.getBlockState(pos).is(RuinAndroidRegistration.registered().fabricator()),
                                "Natural site used a different block for the runtime fabricator");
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
        var cache = java.util.Objects.requireNonNull(source, "Natural cache not found");
        var unit = collectInSurvival(server, cache);
        int remaining = 0;
        for (int slot = 0; slot < cache.getContainerSize(); slot++) {
            var stack = cache.getItem(slot);
            if (stack.is(SinguloFabric.DEGRADED_CONTROL_UNIT)) remaining += stack.getCount();
        }
        check(remaining >= 5 && remaining <= 9, "Natural cache must retain all but the one looted unit");
        site.put("cache@" + cache.getBlockPos().toShortString(), Integer.toString(remaining));
        String evidence = found.getFirst().toShortString() + "\n" + site;
        // Fixture terminal on a disposable adjacent chunk; no original blocks replaced.
        var station = new BlockPos((center.x + 3) * 16 + 8, level.getMaxBuildHeight() - 20, center.z * 16 + 8);
        var chunk = new ChunkPos(station);
        var towerPos=station.below(10);
        var kilnPos=station.above(2);
        if (PHASE.equals("reopen")) {
            level.getChunk(chunk.x, chunk.z);
            check(level.getBlockEntity(station) instanceof ProcessingMachine machine
                    && machine.inventory().getItem(machine.outputSlot()).is(SinguloFabric.CAPACITY_UPGRADE_1),
                    "Same-world reopen lost the original crafted Mk1");
            check(level.getBlockEntity(towerPos) instanceof ProcessingMachine tower
                    && tower.inventory().getItem(tower.outputSlot()).isEmpty()
                    && !tower.inventory().getItem(4).isEmpty(), "Reopen lost the charged-use control unit in the formed tower");
            try { check(evidence.equals(Files.readString(marker)), "Same-world reopen disagreed with natural cache consumption: " + site); }
            catch (IOException e) { throw new IllegalStateException("Cannot read proof marker", e); }
            finish(server,evidence);
            return;
        }
        check(level.getBlockState(station).isAir(), "Probe terminal position is not empty");
        level.setChunkForced(chunk.x,chunk.z,true);
        level.setBlockAndUpdate(station,SinguloFabric.ARCHIVE_TERMINAL.defaultBlockState());
        var machine=(ProcessingMachine)level.getBlockEntity(station);
        var inv=machine.inventory();
        check(level.getBlockState(kilnPos).isAir(), "Probe kiln position is occupied");
        level.setBlockAndUpdate(kilnPos, SinguloFabric.KILN.defaultBlockState());
        var kiln=(ProcessingMachine)level.getBlockEntity(kilnPos);
        var kilnInv=kiln.inventory();
        kilnInv.setItem(0,item("unfired_ceramic",8));
        var circuits=ItemStack.EMPTY;
        var substrates=ItemStack.EMPTY;
        var plates=ItemStack.EMPTY;
        var materials=new ItemStack[]{circuits, substrates, plates};
        for(int i=0;i<4;i++){
            var plate=craft(level,"steel_plate_by_hand",2,1,item("steel_ingot",1),item("steel_ingot",1));
            check(plate.is(item("steel_plate",1).getItem()) && plate.getCount()==1,"Wrong hand-pressed plate");
            if(i==0) materials[2]=plate; else materials[2].grow(1);
        }
        inv.setItem(2,new ItemStack(Items.COPPER_INGOT,2));
        inv.setItem(3,unit);
        var facing=Direction.EAST;
        var controller=SinguloFabric.COOLING_TOWER_CONTROLLER;
        level.setBlockAndUpdate(towerPos,controller.defaultBlockState().setValue(ProcessingMachineBlock.FACING,facing.getOpposite()));
        for (int y=0;y<7;y++) for (int x=0;x<5;x++) for (int z=0;z<5;z++) {
            var part=CoolingTower.expected(x,y,z,7,controller);
            if(part!=null && part!=controller) {
                var partPos=CoolingTower.position(towerPos,facing,x,y,z);
                check(level.getBlockState(partPos).isAir(),"Isolated coil tower fixture touches existing blocks");
                level.setBlockAndUpdate(partPos,part.defaultBlockState());
            }
        }
        var tower=(ProcessingMachine)level.getBlockEntity(towerPos);
        var towerInv=tower.inventory();
        int[] paid={0}, elapsed={0}, coilPaid={0}, priorUse={-1};
        var nitrogenPort=net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.SIDED.find(level,towerPos,Direction.DOWN);
        boolean[] restoring={true};
        int[] kilnPhase={0}, kilnPaid={0};
        ServerTickEvents.END_SERVER_TICK.register(ticking->{
            if(ticking!=server) return;
            check(++elapsed[0] <= 3000,"Timed out waiting for natural-cache archive and cold-chain progression");
            if(kilnPhase[0]<2){
                var output=kilnInv.getItem(kiln.outputSlot());
                if(kilnPhase[0]==0 && output.is(item("white_ceramic_composite",1).getItem()) && output.getCount()==8){
                    check(kilnPaid[0]==400 && kiln.energy().getAmount()==0 && kilnInv.getItem(0).isEmpty(),"Firing did not consume eight original inputs and exact energy");
                    var ceramic=kilnInv.removeItem(kiln.outputSlot(),8);
                    for(int i=0;i<2;i++){
                        var circuit=craft(level,"basic_circuit",3,3,ItemStack.EMPTY,new ItemStack(Items.REDSTONE),ItemStack.EMPTY,
                                new ItemStack(Items.COPPER_INGOT),ceramic.split(1),new ItemStack(Items.COPPER_INGOT),
                                ItemStack.EMPTY,new ItemStack(Items.REDSTONE),ItemStack.EMPTY);
                        check(circuit.is(item("basic_circuit",1).getItem()) && circuit.getCount()==1,"Wrong ceramic circuit");
                        if(i==0) materials[0]=circuit; else materials[0].grow(1);
                    }
                    kilnInv.setItem(0,ceramic);
                    kilnInv.setItem(1,new ItemStack(Items.REDSTONE,3));
                    kilnPhase[0]=1;
                }else if(kilnPhase[0]==1 && output.is(item("ceramic_substrate",1).getItem()) && output.getCount()==3){
                    check(kilnPaid[0]==700 && kiln.energy().getAmount()==0 && kilnInv.getItem(0).isEmpty()
                            && kilnInv.getItem(1).isEmpty(),"Substrates did not consume the fired ceramic and exact energy");
                    materials[1]=kilnInv.removeItem(kiln.outputSlot(),3);
                    inv.setItem(0,materials[0].split(1));
                    inv.setItem(1,materials[1].split(1));
                    kilnPhase[0]=2;
                }else if(kiln.energy().getAmount()==0 && kilnPaid[0]<700){
                    try(var tx=Transaction.openOuter()){
                        check(kiln.energy().insert(40,tx)==40,"Kiln did not accept original energy");
                        tx.commit();
                    }
                    kilnPaid[0]++;
                }
                return;
            }
            if (!restoring[0]) {
                var coils=towerInv.getItem(tower.outputSlot());
                if(coils.getCount()==4 && coils.is(item("superconducting_coil",1).getItem())){
                    check(coilPaid[0]==429 && tower.energy().getAmount()==0
                            && java.util.stream.IntStream.range(0,4).allMatch(i->towerInv.getItem(i).isEmpty()),
                            "Tower did not consume exact coil inputs or energy");
                    var used=towerInv.getItem(4).get(SinguloFabric.USES);
                    check(used!=null && used.used()==priorUse[0]+1, "Actual restored archive unit did not supply its catalyst use");
                    var nitrogen=net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(SinguloFabric.NITROGEN);
                    long left=0;
                    for(var view:nitrogenPort) if(view.getResource().equals(nitrogen)) left+=view.getAmount();
                    check(left==60*net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants.BUCKET/1000,"Cold chain did not retain 60 mB of self-produced nitrogen");
                    var rawCoils=towerInv.removeItem(tower.outputSlot(),4);
                    var plate=materials[2].split(1);
                    var redstone=new ItemStack(Items.REDSTONE);
                    var grid=net.minecraft.world.item.crafting.CraftingInput.of(3,3,java.util.List.of(rawCoils.split(1),plate,
                            rawCoils.split(1),redstone,materials[0].split(1),redstone.copy(),rawCoils.split(1),materials[2].split(1),rawCoils.split(1)));
                    var recipe=level.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING,grid,level).orElseThrow();
                    check(recipe.id().equals(SinguloFabric.id("crafting/capacity_upgrade_1")) && rawCoils.isEmpty()
                            && java.util.Arrays.stream(materials).allMatch(ItemStack::isEmpty),"Genuine tower coils did not match original Mk1 grid");
                    var mk1=recipe.value().assemble(grid,level.registryAccess());
                    check(mk1.is(SinguloFabric.CAPACITY_UPGRADE_1),"Wrong Mk1 output");
                    inv.setItem(machine.outputSlot(),mk1);
                    try{Files.writeString(marker,evidence);}
                    catch(IOException e){throw new IllegalStateException("Cannot write proof marker",e);}
                    finish(server,evidence);
                }else if (tower.towerHeight()==7 && tower.energy().getAmount()==0){
                    if(coilPaid[0]==0){
                        towerInv.setItem(0,new ItemStack(Items.COPPER_INGOT,8));
                        towerInv.setItem(1,new ItemStack(Items.REDSTONE,4));
                        towerInv.setItem(2,materials[2].split(2));
                        towerInv.setItem(3,materials[1].split(2));
                        var repaired=inv.removeItem(machine.outputSlot(),1);
                        var uses=repaired.get(SinguloFabric.USES);
                        check(repaired.is(SinguloFabric.CONTROL_UNIT) && uses!=null,"Missing actual restored catalyst");
                        priorUse[0]=uses.used();
                        towerInv.setItem(4,repaired);
                    }
                    try(var tx=Transaction.openOuter()){
                        int fee=coilPaid[0]<0?1786:300;
                        check(tower.energy().insert(fee,tx)==fee,"Tower did not accept original energy");
                        tx.commit();
                    }
                    coilPaid[0]++;

                }
                return;
            }
            if(inv.getItem(machine.outputSlot()).is(SinguloFabric.CONTROL_UNIT)){
                check(paid[0]==400 && machine.energy().getAmount()==0 && java.util.stream.IntStream.range(0,4).allMatch(i->inv.getItem(i).isEmpty()),
                        "Original archive restoration did not consume exactly 400 × 40 FE and original inputs");
                restoring[0]=false;
                coilPaid[0]=-14;
            } else if(paid[0]<400 && machine.energy().getAmount()==0){
                try(var tx=Transaction.openOuter()){
                    check(machine.energy().insert(40,tx)==40,"Archive did not accept original energy");
                    tx.commit();
                }
                paid[0]++;
            }
        });
    }

    private static ItemStack craft(net.minecraft.server.level.ServerLevel level,String id,int width,int height,ItemStack... slots){
        var grid=net.minecraft.world.item.crafting.CraftingInput.of(width,height,java.util.List.of(slots));
        var recipe=level.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING,grid,level).orElseThrow();
        check(recipe.id().equals(SinguloFabric.id("crafting/"+id)),"Unexpected original recipe: "+recipe.id());
        return recipe.value().assemble(grid,level.registryAccess());
    }

    private static ItemStack item(String id,int count){
        return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id)),count);
    }

    private static ItemStack collectInSurvival(MinecraftServer server, RuinCacheBlockEntity cache) {
        var level = server.overworld();
        var pos = cache.getBlockPos();
        return visitCache(server, cache, "observationtest", PHASE.equals("reopen"), player -> {
            player.teleportTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 1.5);
            check(!player.isCreative() && player.getMainHandItem().isEmpty()
                    && player.getInventory().countItem(SinguloFabric.DEGRADED_CONTROL_UNIT) == 0,
                    "Survival probe must arrive without rewards or tools");
            player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false));
            var menu = player.containerMenu;
            check(menu != player.inventoryMenu && cache.stillValid(player),
                    "Natural cache did not open through the Survival block interaction");
            check(RuinDiscovery.discovered(player).equals(java.util.List.of(new RuinDiscovery.Discovered("observation_post", pos))),
                    "Real cache opening did not record its exact discovered site");
            int before = 0;
            int sourceSlot = -1;
            for (int slot = 0; slot < cache.getContainerSize(); slot++) {
                var stack = cache.getItem(slot);
                if (stack.is(SinguloFabric.DEGRADED_CONTROL_UNIT)) {
                    before += stack.getCount();
                    sourceSlot = slot;
                }
            }
            check(before >= 6 && before <= 10, "Opening did not roll the original natural-cache loot");
            int playerSlot = cache.getContainerSize(); // The chest menu appends player slots.
            check(menu.getSlot(playerSlot).container == player.getInventory() && !menu.getSlot(playerSlot).hasItem(),
                    "Unexpected natural-cache menu layout or player inventory");
            menu.clicked(sourceSlot, 0, ClickType.PICKUP, player);
            menu.clicked(playerSlot, 1, ClickType.PICKUP, player);
            if (!menu.getCarried().isEmpty()) menu.clicked(sourceSlot, 0, ClickType.PICKUP, player);
            check(menu.getCarried().isEmpty() && player.getInventory().countItem(SinguloFabric.DEGRADED_CONTROL_UNIT) == 1,
                    "Survival inventory did not receive exactly one unit");
            var slot = menu.getSlot(playerSlot).getContainerSlot();
            player.closeContainer();
            var unit = player.getInventory().removeItem(slot, 1);
            check(unit.is(SinguloFabric.DEGRADED_CONTROL_UNIT), "Original looted unit did not reach the paid workflow");
            return unit;
        });
    }

    // Join through the normal first-login event. On reopen the saved discovery distinguishes
    // the returning player from a fresh profile that would also receive one Handbook.
    static ItemStack visitCache(MinecraftServer server, RuinCacheBlockEntity cache, String name,
                                boolean reopen, Function<ServerPlayer, ItemStack> collect) {
        var profile = new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name);
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(server, server.overworld(), profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        try {
            if (!reopen) player.setGameMode(GameType.SURVIVAL);
            check(player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "Expected Survival player");
            var inventory = player.getInventory();
            checkOnlyHandbook(inventory);
            boolean heldBook = !player.getMainHandItem().isEmpty();
            if (heldBook) {
                int empty = inventory.getFreeSlot();
                check(Inventory.isHotbarSlot(empty), "No empty hotbar slot");
                inventory.selected = empty;
            }
            check(player.getMainHandItem().isEmpty(), "Cache interaction must be empty-handed");
            var discoveries = RuinDiscovery.discovered(player);
            if ("observation_post".equals(cache.ruin())) {
                checkObservationProgress(server, player, reopen);
            }
            if (reopen) {
                check(discoveries.equals(java.util.List.of(new RuinDiscovery.Discovered(cache.ruin(), cache.getBlockPos()))),
                        "Saved player did not retain the original discovery");
            } else {
                check(discoveries.isEmpty(), "Fresh probe already has discoveries");
            }
            System.out.println("SINGULO_PROBE_HANDBOOK_OK " + (reopen ? "reopen" : "seed")
                    + " books=1 heldOnJoin=" + heldBook + " discoveries=" + discoveries.size());
            if (reopen) return ItemStack.EMPTY;
            var reward = collect.apply(player);
            if ("observation_post".equals(cache.ruin())) {
                checkObservationProgress(server, player, true);
            }
            checkOnlyHandbook(inventory);
            return reward;
        } finally {
            player.closeContainer();
            server.getPlayerList().remove(player);
            channel.finishAndReleaseAll();
        }
    }

    private static void checkObservationProgress(MinecraftServer server, ServerPlayer player, boolean discovered) {
        var manager = server.getAdvancements();
        var goal = manager.get(SinguloFabric.id("ruin_observation"));
        var parent = manager.get(SinguloFabric.id("archive"));
        check(goal != null && parent != null && !player.getAdvancements().getOrStartProgress(parent).isDone()
                && player.getAdvancements().getOrStartProgress(goal).isDone() == discovered,
                "Natural discovery must depend on opening the site, not on owning the parent item");
        System.out.println("SINGULO_OBSERVATION_PROGRESS " + PHASE + " archive=false discovery=" + discovered);
    }

    private static void checkOnlyHandbook(Inventory inventory) {
        var book = BuiltInRegistries.ITEM.get(SinguloFabric.id("handbook"));
        check(book instanceof io.github.genichimaruo.singulo.item.HandbookItem && inventory.countItem(book) == 1,
                "Expected exactly one registered Handbook");
        // Include offhand and armor. A second item, even in an unselected slot, invalidates the probe.
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            check(stack.isEmpty() || ItemStack.matches(stack, book.getDefaultInstance()),
                    "Unexpected reward or tool in Survival slot " + slot);
        }
    }

    private static void finish(MinecraftServer server,String evidence) {
        System.out.println("SINGULO_OBSERVATION_WORLDGEN_OK " + PHASE + " " + evidence.replace('\n', ' '));
        System.out.println("SINGULO_OBSERVATION_ARCHIVE_OK "+PHASE);
        System.out.println("SINGULO_OBSERVATION_COILS_MK1_OK "+PHASE);
        server.halt(false);
    }

    private static void check(boolean condition, String detail) {
        if (!condition) throw new IllegalStateException(detail);
    }
}
