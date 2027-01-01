package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.fabric.ShieldTower;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** RC2 field-work subset. One linked rack, one plain-stone procedure and one delivery lease. */
public final class FieldWorkshop extends BlockEntity {
    static final class Device extends Block implements EntityBlock {
        private BlockEntityType<FieldWorkshop> type;
        Device() {
            super(Properties.of().strength(3.5F).requiresCorrectToolForDrops());
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.LIT);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
            return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, c.getHorizontalDirection().getOpposite());
        }
        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity by, ItemStack stack) {
            if (by instanceof ServerPlayer p && level.getBlockEntity(pos) instanceof FieldWorkshop be) be.claim(p);
        }
        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (stack.is(LOCATION)) {
                if (player.isSecondaryUseActive()) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
                if (this != CONSOLE && player instanceof ServerPlayer p && level.getBlockEntity(pos) instanceof FieldWorkshop be)
                    be.toggle(p, stack);
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p && level.getBlockEntity(pos) instanceof FieldWorkshop be && be.local(p)) {
                if (this != CONSOLE && p.isShiftKeyDown()) {
                    var at = BlockPos.of(be.links.getLong("console"));
                    p.displayClientMessage(be.links.hasUUID("console_id") ? Component.translatable("message.singulo.work_link.info",
                            at.getX(), at.getY(), at.getZ()) : Component.translatable("message.singulo.work_link.none"), true);
                } else FieldMenu.open(p, be, null);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        @Override protected void onRemove(BlockState old, Level level, BlockPos pos, BlockState state, boolean moving) {
            if (!state.is(this) && level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof FieldWorkshop be) {
                be.cancel();
                if (this == CONSOLE) {
                    // Encoder pattern and output are ghost slots, never issue items for them.
                    for (int slot : new int[]{10, 11, 14, 15})
                        Block.popResource(server, pos, be.items.set(slot, ItemStack.EMPTY));
                } else Containers.dropContents(server, pos, be.items);
            }
            super.onRemove(old, level, pos, state, moving);
        }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new FieldWorkshop(type, pos, state);
        }
    }

    static final Device CONSOLE = device("android_work_console");
    static final Device RACK = device("android_recipe_rack");
    static final Device PORT = device("android_delivery_port");
    static final Item CARD = Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("procedure_card"),
            new Item(new Item.Properties()));
    public static final Item LOCATION = Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("work_location_card"),
            new FieldLocationCard());

    public static void register(java.util.List<Item> items) {
        for (var block : new Device[]{CONSOLE, RACK, PORT}) {
            var id = BuiltInRegistries.BLOCK.getKey(block);
            items.add(Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, new Item.Properties())));
        }
        items.add(CARD);
        items.add(LOCATION);
        FieldMenu.register();
    }

    private static Device device(String id) {
        Device block = Registry.register(BuiltInRegistries.BLOCK, SinguloFabric.id(id), new Device());
        block.type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, SinguloFabric.id(id),
                FabricBlockEntityTypeBuilder.<FieldWorkshop>create((p, s) -> new FieldWorkshop(block.type, p, s), block).build());
        return block;
    }

    private UUID identity = UUID.randomUUID(), owner;
    private CompoundTag links = new CompoundTag();
    final NonNullList<ItemStack> items;
    private int next = 1;
    private CompoundTag order = new CompoundTag();

    private FieldWorkshop(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        items = NonNullList.withSize(state.is(RACK) ? 54 : state.is(PORT) ? 27 : 18, ItemStack.EMPTY);
    }

    int orderId() { return order.getInt("id"); }
    boolean empty() { return order.isEmpty(); }
    int delivered() { return items.stream().filter(i -> i.is(Items.COBBLESTONE)).mapToInt(ItemStack::getCount).sum(); }
    boolean local(ServerPlayer player) {
        return level instanceof ServerLevel server && level == player.level() && player.isAlive() && !player.isSpectator()
                && player.getUUID().equals(owner) && server.getPlayerByUUID(owner) == player && player.distanceToSqr(worldPosition.getCenter()) < 64
                && server.isLoaded(worldPosition) && server.getBlockEntity(worldPosition) == this
                && server.mayInteract(player, worldPosition) && !ShieldTower.locked(server, worldPosition, player);
    }

    void claim(ServerPlayer p) {
        if (owner == null && level == p.level()) {
            owner = p.getUUID();
            setChanged();
        }
    }

    private boolean allowed(ServerPlayer player) {
        return level == player.level() && player.getUUID().equals(owner) && !isRemoved()
                && level.isLoaded(worldPosition) && level.getBlockEntity(worldPosition) == this
                && level.mayInteract(player, worldPosition) && !ShieldTower.locked(level, worldPosition, player);
    }

    boolean toggle(ServerPlayer p, ItemStack card) {
        var at = FieldLocationCard.position(card, level);
        if (!local(p) || getBlockState().is(CONSOLE) || at == null || FieldLocationCard.block(card) != CONSOLE || !at.closerThan(worldPosition, 64)
                || !level.isLoaded(at) || !(level.getBlockEntity(at) instanceof FieldWorkshop c)
                || !c.getBlockState().is(CONSOLE) || !c.allowed(p) || !c.empty()) return false;
        var key = getBlockState().is(RACK) ? "rack" : "port";
        boolean remove = identity.equals(c.links.hasUUID(key + "_id") ? c.links.getUUID(key + "_id") : null)
                && c.links.getLong(key) == worldPosition.asLong();
        if (remove) {
            c.links.remove(key);
            c.links.remove(key + "_id");
            links.remove("console");
            links.remove("console_id");
            p.displayClientMessage(Component.translatable("message.singulo.work_link.removed"), true);
        } else {
            // One endpoint per role. Require explicit unlink while a previous link is still live.
            if (links.hasUUID("console_id")) {
                var old = BlockPos.of(links.getLong("console"));
                if (!level.isLoaded(old) || level.getBlockEntity(old) instanceof FieldWorkshop oldNode
                        && oldNode.identity.equals(links.getUUID("console_id"))) return false;
            }
            if (c.links.hasUUID(key + "_id")) {
                var old = BlockPos.of(c.links.getLong(key));
                if (!level.isLoaded(old) || level.getBlockEntity(old) instanceof FieldWorkshop oldNode
                        && oldNode.identity.equals(c.links.getUUID(key + "_id"))) return false;
            }
            links.putLong("console", at.asLong());
            links.putUUID("console_id", c.identity);
            c.links.putLong(key, worldPosition.asLong());
            c.links.putUUID(key + "_id", identity);
            p.displayClientMessage(Component.translatable("message.singulo.work_link.added", at.getX(), at.getY(), at.getZ()), true);
        }
        c.setChanged();
        setChanged();
        return true;
    }

    boolean owns(UUID key, int id, RuinAndroid u) {
        return identity.equals(key) && orderId() == id && order.hasUUID("worker") && u.getUUID().equals(order.getUUID("worker"));
    }

    private void cancel() {
        if (!(level instanceof ServerLevel server) || !order.hasUUID("worker")) return;
        if (server.getEntity(order.getUUID("worker")) instanceof RuinAndroid unit) FieldMenu.recover(unit, identity, orderId());
        order = new CompoundTag();
        setChanged();
    }

    boolean stopOrder(ServerPlayer p) {
        if (!local(p) || empty()) return false;
        cancel();
        return true;
    }

    java.util.List<RuinAndroid> workers(ServerPlayer p) {
        if (!local(p) || !empty()) return java.util.List.of();
        var list = level.getEntitiesOfClass(RuinAndroid.class, new net.minecraft.world.phys.AABB(worldPosition).inflate(64),
                u -> u.canTakeFieldOrder(owner) && FieldMiningGoal.equipped(u));
        list.sort(java.util.Comparator.comparingDouble(u -> u.distanceToSqr(worldPosition.getCenter())));
        return list;
    }

    boolean order(ServerPlayer p, RuinAndroid unit, int count) {
        var port = linked("port", PORT);
        return port != null && unit != null && workers(p).contains(unit)
                && start(p, new ItemStack(Items.COBBLESTONE), count, unit, port.worldPosition);
    }

    boolean linkedTo(FieldWorkshop node) {
        return node.getBlockState().is(PORT) ? linked("port", PORT) == node : linked("rack", RACK) == node;
    }

    private FieldWorkshop linked(String key, Device expected) {
        if (!(level instanceof ServerLevel server) || !links.hasUUID(key + "_id")) return null;
        var at = BlockPos.of(links.getLong(key));
        if (!server.isLoaded(at) || !(server.getBlockEntity(at) instanceof FieldWorkshop node)
                || !node.getBlockState().is(expected) || !links.getUUID(key + "_id").equals(node.identity)
                || owner == null || !owner.equals(node.owner)) return null;
        return node;
    }

    private record Plan(UUID port, CompoundTag step, int cargoSlot) {}

    // Read-only preview for the selected worker, without searching all nearby entities each tick.
    // The button handler still checks membership in workers(player) and validates a fresh plan.
    boolean canOrder(ServerPlayer player, RuinAndroid worker, int count) {
        var port = linked("port", PORT);
        return port != null && plan(player, new ItemStack(Items.COBBLESTONE), count, worker, port.worldPosition) != null;
    }

    private Plan plan(ServerPlayer player, ItemStack target, int count, RuinAndroid worker, BlockPos destination) {
        if (worker == null || !getBlockState().is(CONSOLE) || !local(player) || !empty() || next <= 0 || next == Integer.MAX_VALUE
                || !ItemStack.isSameItemSameComponents(target, new ItemStack(Items.COBBLESTONE)) || count < 1 || count > 64
                || !new net.minecraft.world.phys.AABB(worldPosition).inflate(64).intersects(worker.getBoundingBox()) || level.getEntity(worker.getId()) != worker
                || worker.level() != level || !worker.canTakeFieldOrder(owner) || !FieldMiningGoal.equipped(worker)
                || worker.work.assignment().contains("work_state") || worker.work.assignment().contains("work_order")) return null;
        var rack = linked("rack", RACK);
        var port = linked("port", PORT);
        if (rack == null || port == null || !destination.equals(port.worldPosition) || !rack.allowed(player) || !port.allowed(player)) return null;
        ItemStack card = ItemStack.EMPTY;
        for (int i = 0; i < rack.items.size(); i++) {
            if (i % 9 == 0 || !rack.items.get(i).is(CARD)) continue;
            if (!card.isEmpty()) return null;
            card = rack.items.get(i);
        }
        var recipe = card.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound("android_recipe");
        var steps = recipe.getList("steps", Tag.TAG_COMPOUND);
        if (!card.is(CARD) || !"procedure".equals(recipe.getString("mode")) || steps.size() != 1
                || !recipe.contains("output", Tag.TAG_COMPOUND)) return null;
        var output = ItemStack.parse(level.registryAccess(), recipe.getCompound("output")).orElse(ItemStack.EMPTY);
        var step = steps.getCompound(0);
        if (output.getCount() != 1 || !ItemStack.isSameItemSameComponents(output, target)
                || step.getInt("kind") != 2 || step.contains("item") || !step.contains("pos", Tag.TAG_LONG)
                || !step.contains("corner", Tag.TAG_LONG) || !level.dimension().location().toString().equals(step.getString("dimension"))) return null;
        var from = BlockPos.of(step.getLong("pos"));
        var to = BlockPos.of(step.getLong("corner"));
        if (Math.abs(from.getX()-to.getX()) >= 16 || Math.abs(from.getY()-to.getY()) >= 16
                || Math.abs(from.getZ()-to.getZ()) >= 16 || !level.isLoaded(from) || !level.isLoaded(to)
                || !level.getWorldBorder().isWithinBounds(from) || !level.getWorldBorder().isWithinBounds(to)) return null;
        int free = worker.work.occupiedBaseMask();
        if (free == 31) return null;
        return new Plan(port.identity, step, 5 + Integer.numberOfTrailingZeros(~free));
    }

    boolean start(ServerPlayer player, ItemStack target, int count, RuinAndroid worker, BlockPos destination) {
        var plan = plan(player, target, count, worker, destination);
        if (plan == null) return false;
        var lease = new CompoundTag();
        lease.putUUID("work_console_identity", identity);
        lease.putString("dimension", level.dimension().location().toString());
        lease.putInt("cargo_slot", plan.cargoSlot());
        var data = worker.work.assignment();
        data.put("work_console", NbtUtils.writeBlockPos(worldPosition));
        data.putInt("work_order", next);
        data.put("work_state", lease);
        order.putInt("id", next++);
        order.putLong("count", count);
        order.putUUID("worker", worker.getUUID());
        order.putUUID("orderer", owner);
        order.putUUID("delivery_endpoint_id", plan.port());
        order.put("destination", NbtUtils.writeBlockPos(destination));
        order.put("mine", plan.step().copy());
        setChanged();
        return true;
    }

    CompoundTag job(RuinAndroid worker) {
        if (!(level instanceof ServerLevel server) || !getBlockState().is(CONSOLE) || isRemoved()
                || !server.isLoaded(worldPosition) || server.getBlockEntity(worldPosition) != this
                || worker.level() != server || !worker.isAlive() || !worker.isGuard() || !worker.active() || !worker.workEnabled()
                || worker.isPassenger() || worker.isVehicle() || worker.isNoAi() || worker.getTarget() != null
                || owner == null || !owner.equals(worker.owner()) || !order.hasUUID("worker")
                || !worker.getUUID().equals(order.getUUID("worker")) || !order.hasUUID("orderer")
                || !owner.equals(order.getUUID("orderer")) || orderId() <= 0 || !order.contains("mine")
                || order.getLong("count") < 1 || order.getLong("count") > 64) return null;
        var data = worker.work.assignment();
        var lease = data.getCompound("work_state");
        if (!lease.hasUUID("work_console_identity") || !identity.equals(lease.getUUID("work_console_identity"))
                || !server.dimension().location().toString().equals(lease.getString("dimension"))
                || !worldPosition.equals(NbtUtils.readBlockPos(data, "work_console").orElse(null))
                || data.getInt("work_order") != orderId() || !FieldMiningGoal.equipped(worker)) return null;
        return order;
    }

    boolean deliver(RuinAndroid unit, CompoundTag expected, ItemStack carried) {
        var port = linked("port", PORT);
        if (port == null || job(unit) != expected || !expected.hasUUID("delivery_endpoint_id")
                || !(level.getPlayerByUUID(owner) instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()
                || !level.mayInteract(player, port.worldPosition) || ShieldTower.locked(level, port.worldPosition, player)
                || !port.identity.equals(expected.getUUID("delivery_endpoint_id"))
                || !port.worldPosition.equals(NbtUtils.readBlockPos(expected, "destination").orElse(null))
                || unit.distanceToSqr(port.worldPosition.getCenter()) > 16 || !carried.is(Items.COBBLESTONE)
                || carried.getCount() != expected.getLong("count")) return false;
        for (int i = 0; i < port.items.size(); i++) {
            var existing = port.items.get(i);
            if (!existing.isEmpty() && !ItemStack.isSameItemSameComponents(existing, carried)) continue;
            int total = existing.getCount() + carried.getCount();
            if (total > carried.getMaxStackSize()) continue;
            if (!FieldMiningGoal.releaseCargo(unit, carried)) return false;
            port.items.set(i, carried.copyWithCount(total));
            port.setChanged();
            order = new CompoundTag();
            unit.workReturn().arrive();
            setChanged();
            return true;
        }
        return false;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider regs) {
        super.saveAdditional(tag, regs);
        tag.putUUID("escrow_console_identity", identity);
        if (owner != null) tag.putUUID("owner", owner);
        tag.put("links", links.copy());
        tag.putInt("next_order", next);
        var orders = new ListTag();
        if (!empty()) orders.add(order.copy());
        tag.put("orders", orders);
        tag.put(getBlockState().is(CONSOLE) ? "encoder" : "items", ContainerHelper.saveAllItems(new CompoundTag(), items, regs));
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider regs) {
        super.loadAdditional(tag, regs);
        identity = tag.hasUUID("escrow_console_identity") ? tag.getUUID("escrow_console_identity") : UUID.randomUUID();
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        links = tag.getCompound("links").copy();
        next = Math.max(1, tag.getInt("next_order"));
        var orders = tag.getList("orders", Tag.TAG_COMPOUND);
        order = orders.isEmpty() ? new CompoundTag() : orders.getCompound(0).copy();
        items.clear();
        ContainerHelper.loadAllItems(tag.getCompound(getBlockState().is(CONSOLE) ? "encoder" : "items"), items, regs);
    }
}
