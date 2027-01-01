package io.github.genichimaruo.singulo.fabric.probe;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Set up on the integrated server, then interact from the client once its copy has arrived. */
record Rc2MenuCase(Supplier<? extends MenuType<?>> type, Fixture fixture) {
    interface Fixture {
        Interaction prepare(ServerPlayer player, BlockPos pos);
    }

    interface Interaction {
        boolean open(Minecraft client);
    }

    private static final List<Rc2MenuCase> ALL = List.of(
            block(() -> SinguloBlocks.MACHINES.get(MachineType.COMPRESSOR).get(), SinguloMenus.MACHINE),
            block(SinguloBlocks.THERMOELECTRIC_GENERATOR, SinguloMenus.THERMOELECTRIC_GENERATOR),
            block(SinguloBlocks.SMES_CELL, SinguloMenus.SMES),
            block(SinguloBlocks.MUON_FUSION_REACTOR, SinguloMenus.GENERATOR_SLOTS),
            block(SinguloBlocks.QUANTUM_HEAT_ENGINE, SinguloMenus.CATALYST_DEVICE),
            block(SinguloBlocks.RGB_DYE_STATION, SinguloMenus.RGB_DYE_STATION),
            block(SinguloBlocks.FOOD_PRINTER, SinguloMenus.FOOD_PRINTER),
            block(SinguloBlocks.ANDROID_STATION, SinguloMenus.ANDROID_STATION),
            block(SinguloBlocks.ANDROID_SUPPLY_PORT, SinguloMenus.ANDROID_SUPPLY_PORT),
            block(SinguloBlocks.ANDROID_DELIVERY_PORT, SinguloMenus.ANDROID_DELIVERY_PORT),
            block(SinguloBlocks.ANDROID_RECIPE_RACK, SinguloMenus.ANDROID_RECIPE_RACK),
            block(SinguloBlocks.ANDROID_TAILORING_TABLE, SinguloMenus.ANDROID_TAILORING_TABLE),
            block(SinguloBlocks.ANDROID_UPGRADE_BENCH, SinguloMenus.ANDROID_UPGRADE_BENCH),
            block(SinguloBlocks.GRAVITY_LIFT, SinguloMenus.GRAVITY_LIFT),
            block(SinguloBlocks.CONSTRUCTION_STATION, SinguloMenus.CONSTRUCTION_STATION),
            block(SinguloBlocks.OPEN_PIT_STATION, SinguloMenus.OPEN_PIT_STATION),
            block(SinguloBlocks.CONSTRUCTION_SCANNER, SinguloMenus.CONSTRUCTION_SCANNER),
            block(SinguloBlocks.WORMHOLE_STABILIZER, SinguloMenus.WORMHOLE_STABILIZER),
            block(SinguloBlocks.COSMIC_MUON_COLLECTOR, SinguloMenus.DEVICE),
            block(SinguloBlocks.ANDROID_WORK_CONSOLE, SinguloMenus.ANDROID_WORK_CONSOLE),
            block(SinguloBlocks.FACTORY_CONTROLLER, SinguloMenus.FACTORY_CONTROLLER),
            block(SinguloBlocks.DRONE_STATION, SinguloMenus.DRONE_STATION),
            block(SinguloBlocks.DRONE_PORT, SinguloMenus.DRONE_PORT),
            block(SinguloBlocks.LURE_BEACON, SinguloMenus.LURE_BEACON),
            block(SinguloBlocks.BLACK_HOLE_CHARGE, SinguloMenus.BLACK_HOLE_CHARGE),
            held(SinguloItems.DISCARD_FILTER_MODULE, SinguloMenus.DISCARD_FILTER),
            held(SinguloItems.PORTABLE_ANDROID_PRINTER, SinguloMenus.PORTABLE_PRINTER),
            new Rc2MenuCase(SinguloMenus.ANDROID, Rc2MenuCase::guard),
            block(SinguloBlocks.GENESIS_CORE, SinguloMenus.GENESIS_CORE),
            block(SinguloBlocks.OBSERVATORY_CORE, SinguloMenus.OBSERVATORY),
            block(SinguloBlocks.SUSPENSION_RESERVOIR, SinguloMenus.COSMIC),
            block(SinguloBlocks.CORE_CONTROLLER, SinguloMenus.PENROSE_REACTOR));

    String name() {
        return BuiltInRegistries.MENU.getKey(type.get()).getPath();
    }

    static List<Rc2MenuCase> select() {
        var names = ALL.stream().map(Rc2MenuCase::name).toList();
        var registered = BuiltInRegistries.MENU.keySet().stream().filter(id -> id.getNamespace().equals(Singulo.MODID))
                .map(id -> id.getPath()).sorted().toList();
        if (!registered.equals(names.stream().sorted().toList())) {
            throw new IllegalStateException("Menu fixtures do not match the registry: " + names + " vs " + registered);
        }
        String from = System.getProperty("singulo.rc2.probeMenuFrom");
        String only = System.getProperty("singulo.rc2.probeMenuOnly");
        if (from == null && only == null) return ALL;
        if (from != null && only != null) throw new IllegalArgumentException("Choose either probeMenuFrom or probeMenuOnly");
        String target = only == null ? from : only;
        int index = names.indexOf(target.startsWith("singulo:") ? target.substring("singulo:".length()) : target);
        if (index < 0) throw new IllegalArgumentException("Unknown menu " + target + ", expected one of " + names);
        return ALL.subList(index, only == null ? ALL.size() : index + 1);
    }

    private static void emptyHand(Minecraft client) {
        var inventory = client.player.getInventory();
        int hand = inventory.getFreeSlot();
        if (hand < 0 || hand >= 9) throw new IllegalStateException("No free hotbar slot");
        inventory.selected = hand;
    }

    private static Rc2MenuCase block(Supplier<? extends Block> block, Supplier<? extends MenuType<?>> type) {
        return new Rc2MenuCase(type, (player, origin) -> {
            var world = player.serverLevel();
            var target = block.get();
            var kind = Blueprints.kindOf(target);
            // Keep the player out of the front ring of the large reactor.
            var pos = kind == null ? origin : origin.east(2);
            if (kind != null) {
                Blueprints.layout(kind, pos, Direction.SOUTH, kind.defaultSize()).forEach(world::setBlockAndUpdate);
                if (Blueprints.formedSize(world, pos, kind) <= 0) throw new IllegalStateException("Unformed " + kind);
            } else if (!world.getBlockState(pos).is(target)) {
                var state = target.defaultBlockState();
                world.setBlockAndUpdate(pos, state);
                target.setPlacedBy(world, pos, state, player, new ItemStack(target));
            }
            return client -> {
                if (!client.level.getBlockState(pos).is(target) || client.level.getBlockEntity(pos) == null) return false;
                if (kind != null && Blueprints.formedSize(client.level, pos, kind) <= 0) return false;
                emptyHand(client);
                client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0, -0.49), Direction.NORTH, pos, false));
                return true;
            };
        });
    }

    private static Rc2MenuCase held(Supplier<? extends Item> item, Supplier<? extends MenuType<?>> type) {
        return new Rc2MenuCase(type, (player, pos) -> {
            var target = item.get();
            var stack = new ItemStack(target);
            if (target == SinguloItems.PORTABLE_ANDROID_PRINTER.get()) Rc2PrinterCheck.prepare(stack);
            player.setItemInHand(InteractionHand.OFF_HAND, stack);
            player.inventoryMenu.broadcastChanges();
            return client -> {
                if (!client.player.getOffhandItem().is(target)) return false;
                client.gameMode.useItem(client.player, InteractionHand.OFF_HAND);
                return true;
            };
        });
    }

    private static Interaction guard(ServerPlayer player, BlockPos pos) {
        var world = player.serverLevel();
        var guard = SinguloEntities.BLADE_ANDROID.get().create(world);
        guard.makeGuard(player.getUUID(), null, RuinAndroid.MODE_FOLLOW, 25);
        guard.moveTo(Vec3.atBottomCenterOf(player.blockPosition().north()), 0, 0);
        if (!world.addFreshEntity(guard)) throw new IllegalStateException("Could not spawn guard");
        int id = guard.getId();
        return client -> {
            if (!(client.level.getEntity(id) instanceof RuinAndroid android)) return false;
            emptyHand(client);
            client.gameMode.interact(client.player, android, InteractionHand.MAIN_HAND);
            return true;
        };
    }
}
