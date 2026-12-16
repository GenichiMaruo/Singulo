package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.ShieldPermitItem;
import io.github.genichimaruo.singulo.item.SinguloItem;
import io.github.genichimaruo.singulo.item.UsesData;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/** Original Event Horizon tower's formation, catalyst and permit path, installed only in the isolated profile. */
public final class ShieldTower extends BaseEntityBlock {
    static final int DEFAULT_RADIUS = 32, FE_PER_RADIUS_SQ = 16, CAPACITY = 2_000_000, RECEIVE = 200_000;
    static final BooleanProperty BOOSTED = BooleanProperty.create("boosted");
    private static final Map<ServerLevel, java.util.Set<Controller>> ACTIVE = new WeakHashMap<>();
    enum Part { PLINTH, COIL, BODY, WAVEGUIDE, CROWN, CORE }
    private final Map<Part, Block> parts = new EnumMap<>(Part.class);
    private BlockEntityType<Controller> type;
    private ShieldPermitItem permitItem;

    private ShieldTower(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                .setValue(BlockStateProperties.LIT, false).setValue(BOOSTED, false));
    }

    // This constructor needs no registry call; only the isolated profile registers its codec/type and parts.
    @Override protected com.mojang.serialization.MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(ShieldTower::new); }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.LIT, BOOSTED);
    }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx) {
        return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, ctx.getHorizontalDirection().getOpposite());
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Controller(this, pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level instanceof ServerLevel ? createTickerHelper(type, this.type, (world, pos, s, be) -> be.tick((ServerLevel) world)) : null;
    }
    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!state.is(replacement.getBlock()) && level instanceof ServerLevel && level.getBlockEntity(pos) instanceof Controller tower)
            tower.dropInventory(level);
        super.onRemove(state, level, pos, replacement, moving);
    }

    @Override protected net.minecraft.world.ItemInteractionResult useItemOn(ItemStack item, BlockState state, Level level, BlockPos pos,
            Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        if (!(item.getItem() instanceof TowerCatalyst || item.getItem() instanceof ShieldPermitItem))
            return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level.isClientSide) return net.minecraft.world.ItemInteractionResult.SUCCESS;
        return level.getBlockEntity(pos) instanceof Controller tower && tower.install(player, item)
                ? net.minecraft.world.ItemInteractionResult.CONSUME : net.minecraft.world.ItemInteractionResult.FAIL;
    }

    public static ShieldTower registerIsolated() {
        var core = new ShieldTower(Properties.of().mapColor(MapColor.SNOW).strength(3.5F, 6).requiresCorrectToolForDrops()
                .sound(SoundType.METAL).lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 7 : 0));
        core.register(Part.CORE, core);
        for (var part : Part.values()) {
            if (part == Part.CORE) continue;
            var props = Properties.of().mapColor(MapColor.SNOW).strength(3, 6).requiresCorrectToolForDrops().sound(SoundType.METAL);
            var component = part == Part.WAVEGUIDE ? new Waveguide(Properties.of().mapColor(MapColor.NONE)
                    .strength(3, 6).sound(SoundType.GLASS).noOcclusion().isViewBlocking((s, l, p) -> false)
                    .isSuffocating((s, l, p) -> false).isRedstoneConductor((s, l, p) -> false)) : new Block(props);
            core.register(part, component);
        }
        core.type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, SinguloFabric.id("shield_tower_core"),
                FabricBlockEntityTypeBuilder.create((pos, state) -> new Controller(core, pos, state), core).build());
        core.permitItem = ShieldPermitItem.registerIsolated();
        TowerCatalyst.register("time_crystal_catalyst", 4, 54_000);
        TowerCatalyst.register("singularity_core", 5, 72_000);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.power(), core.type);

        // Genuine Fabric player callbacks; they do not replace vanilla permission or other listeners.
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, entity) -> !locked(world, pos, player, true));
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, entity) -> crownRemoved(world, pos));
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> !world.isClientSide
                && (world.getBlockEntity(hit.getBlockPos()) != null || core.parts.containsValue(world.getBlockState(hit.getBlockPos()).getBlock()))
                && locked(world, hit.getBlockPos(), player) ? InteractionResult.FAIL : InteractionResult.PASS);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents.UNLOAD.register((server, level) -> ACTIVE.remove(level));
        return core;
    }

    private static final class Waveguide extends TransparentBlock {
        Waveguide(Properties props) { super(props); }
    }

    private void register(Part part, Block block) {
        var id = SinguloFabric.id("shield_tower_" + part.name().toLowerCase(java.util.Locale.ROOT));
        Registry.register(BuiltInRegistries.BLOCK, id, block);
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, new Item.Properties()));
        parts.put(part, block);
    }

    public static BlockPos position(BlockPos core, Direction back, int x, int y, int z) {
        return core.relative(back.getClockWise(), x - 2).above(y - 1).relative(back, z);
    }

    /** Original 5×5×9 shape; null is outside the shape and AIR is the required empty shaft. */
    public @Nullable Block expected(int x, int y, int z) {
        int dx = Math.abs(x - 2), dz = Math.abs(z - 2), ring = Math.max(dx, dz);
        if (y == 0) return parts.get(Part.PLINTH);
        if (y == 1) {
            if (ring < 2) return parts.get(Part.COIL);
            return parts.get(x == 2 && z == 0 ? Part.CORE : Part.PLINTH);
        }
        if (y <= 5) {
            if (ring == 2) return null;
            if (ring == 0) return Blocks.AIR;
            return parts.get(dx == 1 && dz == 1 ? Part.BODY : Part.WAVEGUIDE);
        }
        if (ring != 0) return null;
        return parts.get(y == 6 ? Part.BODY : y == 7 ? Part.WAVEGUIDE : Part.CROWN);
    }

    private @Nullable Direction find(ServerLevel level, BlockPos core) {
        directions: for (var back : Direction.Plane.HORIZONTAL) {
            for (int y = 0; y < 9; y++) for (int z = 0; z < 5; z++) for (int x = 0; x < 5; x++) {
                Block expected = expected(x, y, z);
                if (expected == null) continue;
                var pos = position(core, back, x, y, z);
                if (!level.isLoaded(pos) || (expected == Blocks.AIR ? !level.getBlockState(pos).isAir()
                        : !level.getBlockState(pos).is(expected))) continue directions;
            }
            return back;
        }
        return null;
    }

    public static boolean locked(Level level, BlockPos pos, Player player) {
        return locked(level, pos, player, false);
    }

    private static boolean locked(Level level, BlockPos pos, Player player, boolean allowOwnCrownBreak) {
        if (!(level instanceof ServerLevel world) || player.level() != world || player.isSpectator()) return false;
        var towers = ACTIVE.get(world);
        if (towers == null) return false;
        for (Controller tower : List.copyOf(towers)) {
            if (allowOwnCrownBreak && pos.equals(tower.crown) && tower.live(world)) continue;
            if (tower.covers(world, pos) && !tower.permit.isEmpty() && !ShieldPermitItem.members(tower.permit).isEmpty()
                    && !ShieldPermitItem.allows(tower.permit, player)) return true;
        }
        return false;
    }

    private static void crownRemoved(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel world)) return;
        var towers = ACTIVE.get(world);
        if (towers == null) return;
        for (Controller tower : List.copyOf(towers)) if (pos.equals(tower.crown)) tower.stop(world);
    }

    public static final class Controller extends BlockEntity {
        private final ShieldTower block;
        private final Input input = new Input();
        private ItemStack catalyst = ItemStack.EMPTY, permit = ItemStack.EMPTY, spent = ItemStack.EMPTY;
        private double wear;
        private boolean enabled = true;
        private int protection, lastUsage;
        private long nextCheck, lastPaid = Long.MIN_VALUE;
        private @Nullable BlockPos axis, crown;

        Controller(ShieldTower block, BlockPos pos, BlockState state) {
            super(block.type, pos, state);
            this.block = block;
        }
        public boolean formed() { return axis != null; }
        public EnergyStorage power() { return input; }
        public int protectionLevel() { return level instanceof ServerLevel world && live(world) ? protection : 0; }
        public int lastUsage() { return lastUsage; }
        public ItemStack catalyst() { return catalyst.copy(); }
        public ItemStack spent() { return spent.copy(); }
        public ItemStack permit() { return permit.copy(); }

        private boolean allowed(Player player) {
            return level instanceof ServerLevel world && !isRemoved() && player.level() == world
                    && world.isLoaded(worldPosition) && world.getBlockEntity(worldPosition) == this
                    && world.getPlayerByUUID(player.getUUID()) == player && player.isAlive() && !player.isSpectator()
                    && player.getAbilities().mayBuild && player.distanceToSqr(worldPosition.getCenter()) <= 64
                    && world.mayInteract(player, worldPosition) && !locked(world, worldPosition, player);
        }

        public boolean install(Player player, ItemStack from) {
            if (!allowed(player) || from.isEmpty()) return false;
            if (permit.isEmpty() && from.getItem() == block.permitItem) permit = from.split(1);
            else if (catalyst.isEmpty() && from.getItem() instanceof TowerCatalyst c && c.data(from).remaining() > 0)
                catalyst = from.split(1);
            else return false;
            setChanged();
            return true;
        }

        public ItemStack removePermit(Player player) {
            if (!allowed(player)) return ItemStack.EMPTY;
            var result = permit;
            permit = ItemStack.EMPTY;
            setChanged();
            return result;
        }

        private void tick(ServerLevel world) {
            long now = world.getGameTime();
            if (now >= nextCheck || crown != null && (!world.isLoaded(crown) || !world.getBlockState(crown).is(block.parts.get(Part.CROWN)))) {
                var back = block.find(world, worldPosition);
                axis = back == null ? null : position(worldPosition, back, 2, 1, 2);
                crown = back == null ? null : position(worldPosition, back, 2, 8, 2);
                nextCheck = now + 40;
            }
            lastUsage = 0;
            int nextProtection = 0;
            if (enabled && axis != null && catalyst.getItem() instanceof TowerCatalyst c) {
                var data = c.data(catalyst);
                int remaining = data.remaining();
                if (remaining > 0 && input.getAmount() > 0) {
                    double fraction = remaining / (double) data.max();
                    double ratio = fraction > 0.5 ? 1 + 0.25 * (1 - fraction) / 0.5
                            : fraction > 0.1 ? 1.25 + 0.35 * (0.5 - fraction) / 0.4 : 1.6;
                    int required = (int) Math.ceil(FE_PER_RADIUS_SQ * DEFAULT_RADIUS * DEFAULT_RADIUS * ratio);
                    int drawn = (int) Math.min(input.getAmount(), required);
                    double total = wear + (c.stage == 4 ? 2.0 : 1.0) * (drawn / (double) required < 0.8 ? 1.5 : 1.0);
                    int whole = (int) total;
                    if (whole < remaining || spent.isEmpty()) {
                        input.pay(drawn);
                        lastUsage = drawn;
                        wear = total - whole;
                        if (whole >= remaining) {
                            spent = new ItemStack(c.spent);
                            catalyst = ItemStack.EMPTY;
                        } else if (whole > 0) {
                            catalyst.set(SinguloFabric.USES, new UsesData(data.used() + whole, data.max(), data.repairs()));
                            catalyst.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, 1);
                        }
                        if (!catalyst.isEmpty()) nextProtection = c.stage;
                        setChanged();
                    }
                }
            }
            protection = nextProtection;
            if (protection > 0) {
                lastPaid = now;
                ACTIVE.computeIfAbsent(world, key -> Collections.newSetFromMap(new WeakHashMap<>())).add(this);
            } else {
                var towers = ACTIVE.get(world);
                if (towers != null) towers.remove(this);
            }
            var state = getBlockState();
            if (state.getValue(BlockStateProperties.LIT) != (protection > 0))
                world.setBlock(worldPosition, state.setValue(BlockStateProperties.LIT, protection > 0), Block.UPDATE_CLIENTS);
        }

        private boolean live(ServerLevel world) {
            return world == level && !isRemoved() && protection > 0 && lastPaid >= world.getGameTime() - 1
                    && world.isLoaded(worldPosition) && world.getBlockEntity(worldPosition) == this
                    && crown != null && world.isLoaded(crown) && world.getBlockState(crown).is(block.parts.get(Part.CROWN));
        }
        private boolean covers(ServerLevel world, BlockPos pos) {
            return live(world) && Vec3.atCenterOf(axis).distanceToSqr(Vec3.atCenterOf(pos)) <= DEFAULT_RADIUS * DEFAULT_RADIUS;
        }
        private void stop(ServerLevel world) {
            protection = 0;
            lastPaid = Long.MIN_VALUE;
            nextCheck = 0;
            var towers = ACTIVE.get(world);
            if (towers != null) towers.remove(this);
        }
        @Override public void setRemoved() {
            if (level instanceof ServerLevel world) stop(world);
            super.setRemoved();
        }
        private void dropInventory(Level level) {
            for (var item : List.of(catalyst, permit, spent)) Block.popResource(level, worldPosition, item);
            catalyst = permit = spent = ItemStack.EMPTY;
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.put("catalyst", saveSlot(catalyst, registries));
            tag.put("permit", saveSlot(permit, registries));
            tag.put("spent", saveSlot(spent, registries));
            tag.putInt("energy", (int) input.getAmount());
            tag.putDouble("wear", wear);
            tag.putBoolean("enabled", enabled);
        }
        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            if (level instanceof ServerLevel world) stop(world);
            axis = crown = null;
            catalyst = readSlot(tag.getCompound("catalyst"), registries);
            if (!(catalyst.getItem() instanceof TowerCatalyst)) catalyst = ItemStack.EMPTY;
            permit = readSlot(tag.getCompound("permit"), registries);
            if (permit.getItem() != block.permitItem) permit = ItemStack.EMPTY;
            spent = readSlot(tag.getCompound("spent"), registries);
            input.restore(tag.getInt("energy"));
            var saved = tag.getDouble("wear");
            wear = saved >= 0 && saved < 1 ? saved : 0;
            enabled = !tag.contains("enabled") || tag.getBoolean("enabled");
        }
        private static CompoundTag saveSlot(ItemStack stack, HolderLookup.Provider registries) {
            var result = new CompoundTag();
            var list = new ListTag();
            if (!stack.isEmpty()) {
                var entry = (CompoundTag) stack.save(registries);
                entry.putInt("Slot", 0);
                list.add(entry);
            }
            result.putInt("Size", 1);
            result.put("Items", list);
            return result;
        }
        private static ItemStack readSlot(CompoundTag tag, HolderLookup.Provider registries) {
            for (Tag raw : tag.getList("Items", Tag.TAG_COMPOUND)) if (raw instanceof CompoundTag entry && entry.getInt("Slot") == 0)
                return ItemStack.parse(registries, entry).orElse(ItemStack.EMPTY).copyWithCount(1);
            return ItemStack.EMPTY;
        }

        private final class Input extends SimpleEnergyStorage {
            Input() { super(CAPACITY, RECEIVE, 0); }
            void pay(int amount) { this.amount -= amount; }
            void restore(int saved) { amount = Math.clamp(saved, 0, CAPACITY); }
            @Override protected void onFinalCommit() { setChanged(); }
        }
    }

    private static final class TowerCatalyst extends SinguloItem {
        private final Item spent;
        private final int stage, lifetime;
        private TowerCatalyst(int stage, int lifetime, Item spent) {
            super(new Item.Properties().stacksTo(16), stage, false);
            this.stage = stage;
            this.lifetime = lifetime;
            this.spent = spent;
        }
        static void register(String id, int stage, int lifetime) {
            var spent = Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("spent_" + id),
                    new SinguloItem(new Item.Properties(), stage, false));
            Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(id), new TowerCatalyst(stage, lifetime, spent));
        }
        UsesData data(ItemStack item) {
            var raw = item.get(SinguloFabric.USES);
            return raw == null ? new UsesData(0, lifetime, 0) : new UsesData(Math.clamp(raw.used(), 0, Math.max(0, raw.max())),
                    Math.max(0, raw.max()), Math.max(0, raw.repairs()));
        }
    }
}
