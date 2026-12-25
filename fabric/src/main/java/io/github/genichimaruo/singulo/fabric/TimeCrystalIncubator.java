package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.SinguloItem;
import io.github.genichimaruo.singulo.item.UsesData;
import com.mojang.serialization.JsonOps;
import net.minecraft.world.item.crafting.Ingredient;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import org.jetbrains.annotations.Nullable;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/** Authentic original single-block incubator, with no normal registry or recipe activation. */
public final class TimeCrystalIncubator extends BaseEntityBlock {
    static final int INPUTS = 5, OUTPUT = 5, CATALYST = 6, SLOTS = 9;
    static final int CAPACITY = 4_000_000, RECEIVE = 400_000;
    static final BooleanProperty BOOSTED = BooleanProperty.create("boosted");
    private static final String STATION = "time_crystal_incubator";
    private static ChargedSeed seed;
    private BlockEntityType<Controller> type;

    private TimeCrystalIncubator(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                .setValue(BlockStateProperties.LIT, false).setValue(BOOSTED, false));
    }

    @Override protected com.mojang.serialization.MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(TimeCrystalIncubator::new);
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.LIT, BOOSTED);
    }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, ctx.getHorizontalDirection().getOpposite());
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Controller(type, pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level instanceof ServerLevel ? createTickerHelper(type, this.type, (world, pos, st, e) -> e.tick((ServerLevel) world)) : null;
    }
    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!state.is(replacement.getBlock()) && level instanceof ServerLevel && level.getBlockEntity(pos) instanceof Controller incubator) {
            Containers.dropContents(level, pos, incubator.inventory);
            for (var item : incubator.returns) Block.popResource(level, pos, item);
            Block.popResource(level, pos, incubator.loaded);
            incubator.returns.clear();
            incubator.loaded = ItemStack.EMPTY;
        }
        super.onRemove(state, level, pos, replacement, moving);
    }

    static TimeCrystalIncubator registerIsolated() {
        var block = new TimeCrystalIncubator(Properties.of().mapColor(MapColor.SNOW).strength(3.5F, 6)
                .requiresCorrectToolForDrops().sound(SoundType.METAL).lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 7 : 0));
        var id = SinguloFabric.id(STATION);
        Registry.register(BuiltInRegistries.BLOCK, id, block);
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, new Item.Properties()));
        block.type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.create((pos, state) -> new Controller(block.type, pos, state), block).build());
        var degraded = originalMaterial("degraded_time_crystal_seed", 3);
        seed = Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("time_crystal_seed"), new ChargedSeed(degraded));
        PortCatalystItem.registerIsolated("bose_condensate_catalyst", 3, 36_000);
        PortCatalystItem.registerIsolated("time_crystal_catalyst", 4, 54_000);
        PortCatalystItem.registerIsolated("singularity_core", 5, 72_000);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.power(), block.type);
        ItemStorage.SIDED.registerForBlockEntity((be, side) -> side == null ? null : InventoryStorage.of(be.inventory, side), block.type);
        return block;
    }

    private static Item originalMaterial(String name, int stage) {
        return Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(name), new SinguloItem(new Item.Properties(), stage, false));
    }

    private static boolean exact(Ingredient ingredient, Item item) {
        var encoded = Ingredient.CODEC_NONEMPTY.encodeStart(JsonOps.INSTANCE, ingredient).result();
        return encoded.isPresent() && encoded.equals(Ingredient.CODEC_NONEMPTY.encodeStart(JsonOps.INSTANCE, Ingredient.of(item)).result());
    }

    // The isolated initializer is the only place the seed and its degraded form exist.
    static boolean restorationRecipe(ProcessingMachineRecipe r) {
        if (seed == null || r.stage() != 4 || r.time() != 2400 || r.energy() != 10_000 || r.priority() != 0
                || !r.shape().isEmpty() || r.mass().isPresent() || !r.fluidIngredients().isEmpty() || !r.fluidResults().isEmpty()
                || !r.byproduct().isEmpty() || !r.result().is(seed) || r.result().getCount() != 1
                || !r.result().getComponentsPatch().isEmpty() || !exact(r.restore().orElseThrow(), seed.degraded)
                || r.ingredients().size() != 3) return false;
        var a = r.ingredients().get(0);
        var b = r.ingredients().get(1);
        var c = r.ingredients().get(2);
        return a.count() == 4 && a.uses() == 0 && exact(a.ingredient(), net.minecraft.world.item.Items.AMETHYST_SHARD)
                && b.count() == 1 && b.uses() == 0 && exact(b.ingredient(), BuiltInRegistries.ITEM.get(SinguloFabric.id("entangled_element")))
                && c.uses() == 36_000 && c.tier() == 3
                && exact(c.ingredient(), BuiltInRegistries.ITEM.get(SinguloFabric.id("bose_condensate_catalyst")));
    }

    static boolean canRestore(ItemStack worn, ItemStack result) {
        int repairs = ControlUnitItem.repairs(worn);
        return seed != null && worn.is(seed.degraded) && result.is(seed) && repairs >= 0 && repairs <= 3;
    }

    static ItemStack restore(ItemStack worn, ItemStack result) {
        if (!canRestore(worn, result)) return ItemStack.EMPTY;
        int repairs = ControlUnitItem.repairs(worn);
        var restored = result.copyWithCount(1);
        int max = Math.max(1, (int) Math.floor(8 * Math.pow(0.75, repairs)));
        restored.set(SinguloFabric.USES, new UsesData(0, max, repairs));
        return restored;
    }

    static @Nullable ProcessingMachineRecipe.Plan plan(ProcessingMachineRecipe recipe, ProcessingMachineRecipe.Input input) {
        if (input.size() != INPUTS + 1 || seed == null) return null;
        var used = new int[input.size()];
        var count = new int[input.size()];
        int worn = recipe.restorationSlot(input);
        if (recipe.restore().isPresent()) {
            if (worn < 0 || worn >= INPUTS) return null;
            count[worn] = 1;
        }
        for (var ingredient : recipe.ingredients()) {
            if (ingredient.tier() > 0) {
                var stack = input.getItem(INPUTS);
                if (!(stack.getItem() instanceof PortCatalystItem catalyst) || stack.getCount() != 1) return null;
                int amount = catalyst.payment(ingredient.uses(), ingredient.tier());
                if (used[INPUTS] != 0 || amount <= 0 || catalyst.data(stack).remaining() < amount) return null;
                used[INPUTS] = amount;
            } else if (ingredient.uses() > 0) {
                int index = 0;
                for (; index < INPUTS; index++) {
                    var stack = input.getItem(index);
                    if (stack.is(seed) && stack.getCount() == 1 && ingredient.ingredient().test(stack)
                            && count[index] == 0 && used[index] == 0 && seed.data(stack).remaining() >= ingredient.uses()) break;
                }
                if (index == INPUTS) return null;
                used[index] = ingredient.uses();
            } else {
                int stillNeeded = ingredient.count();
                for (int index = 0; index < INPUTS && stillNeeded > 0; index++) {
                    var stack = input.getItem(index);
                    if (index == worn || used[index] != 0 || stack.isEmpty() || stack.getItem().hasCraftingRemainingItem() || !ingredient.ingredient().test(stack)) continue;
                    int take = Math.min(stillNeeded, stack.getCount() - count[index]);
                    count[index] += take;
                    stillNeeded -= take;
                }
                if (stillNeeded != 0) return null;
            }
        }
        return new ProcessingMachineRecipe.Plan(count, used);
    }

    static final class ChargedSeed extends SinguloItem {
        final Item degraded;
        ChargedSeed(Item degraded) { super(new Item.Properties(), 3, false); this.degraded = degraded; }

        UsesData data(ItemStack stack) {
            var used = stack.get(SinguloFabric.USES);
            if (used == null) return new UsesData(0, 8, 0);
            int max = Math.max(0, used.max());
            return new UsesData(Math.clamp(used.used(), 0, max), max, Math.max(0, used.repairs()));
        }

        ItemStack spend(ItemStack stack, int amount) {
            var data = data(stack);
            if (amount >= data.remaining()) {
                var worn = new ItemStack(degraded);
                worn.set(SinguloFabric.USES, new UsesData(0, 0, Math.min(data.repairs(), Integer.MAX_VALUE - 1) + 1));
                return worn;
            }
            var next = stack.copyWithCount(1);
            next.set(SinguloFabric.USES, new UsesData(data.used() + amount, data.max(), data.repairs()));
            next.set(DataComponents.MAX_STACK_SIZE, 1);
            return next;
        }
    }

    public static final class Controller extends BlockEntity {
        private final Inventory inventory = new Inventory();
        private final Input power = new Input();
        private final List<ItemStack> returns = new ArrayList<>();
        private ItemStack loaded = ItemStack.EMPTY;
        private @Nullable ResourceLocation recipeId;
        private int progress, paidDuration, underpowered;
        private double workFraction;
        private boolean mutating;
        private @Nullable RecipeHolder<ProcessingMachineRecipe> active;
        private @Nullable ProcessingMachineRecipe.Plan plan;
        private Object lastRecipeManager;
        private boolean dirty = true;

        Controller(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }
        SimpleContainer inventory() { return inventory; }
        EnergyStorage power() { return power; }
        ItemStack loaded() { return loaded.copy(); }
        int progress() { return progress; }
        int underpoweredTicks() { return underpowered; }
        int pendingReturns() { return returns.size(); }

        private ItemStack catalystPool() {
            if (!(loaded.getItem() instanceof PortCatalystItem catalyst)) return ItemStack.EMPTY;
            var supply = inventory.getItem(CATALYST);
            long remaining = catalyst.data(loaded).remaining();
            if (supply.is(catalyst)) remaining += (long) supply.getCount() * catalyst.data(supply).remaining();
            var pooled = loaded.copyWithCount(1);
            pooled.set(SinguloFabric.USES, new UsesData(0, (int) Math.min(Integer.MAX_VALUE, remaining), 0));
            return pooled;
        }

        private void loadReserve() {
            var reserve = inventory.getItem(CATALYST);
            if (!loaded.isEmpty() || !(reserve.getItem() instanceof PortCatalystItem type) || type.data(reserve).remaining() <= 0) return;
            loaded = reserve.copyWithCount(1);
            inventory.setItem(CATALYST, reserve.copyWithCount(reserve.getCount() - 1));
            dirty = true;
            setChanged();
        }

        private void returnCasing() {
            if (returns.isEmpty() || !fits(returns.getFirst())) return;
            addOutput(returns.removeFirst());
            setChanged();
        }

        private void select(ServerLevel server) {
            var manager = server.getRecipeManager();
            if (manager != lastRecipeManager && lastRecipeManager != null) reset();
            if (!dirty && manager == lastRecipeManager) return;
            lastRecipeManager = manager;
            dirty = false;
            active = null;
            plan = null;
            var stacks = new ArrayList<ItemStack>();
            for (int i = 0; i < INPUTS; i++) stacks.add(inventory.getItem(i));
            stacks.add(catalystPool());
            var input = new ProcessingMachineRecipe.Input(stacks);
            for (var recipe : manager.getAllRecipesFor(SinguloFabric.MACHINE_RECIPE)) {
                if (!STATION.equals(recipe.value().station())) continue;
                var candidate = recipe.value().plan(input);
                if (candidate != null) { active = recipe; plan = candidate; break; }
            }
            if (active == null || !active.id().equals(recipeId)) reset();
            recipeId = active == null ? null : active.id();
        }

        private void reset() {
            progress = paidDuration = underpowered = 0;
            workFraction = 0;
        }

        // Match RC1 MachineBlockEntity.advance: account in whole FE, including the last partial tick.
        private int paidFE(int rate) {
            return rate == 0 ? 0 : Math.min(rate - 1, (int) (workFraction * rate + 1.0e-6));
        }

        private boolean fits(ItemStack result) {
            var old = inventory.getItem(OUTPUT);
            return old.isEmpty() || ItemStack.isSameItemSameComponents(old, result) && old.getCount() + result.getCount() <= old.getMaxStackSize();
        }

        private void addOutput(ItemStack result) {
            var old = inventory.getItem(OUTPUT);
            inventory.setItem(OUTPUT, old.isEmpty() ? result : old.copyWithCount(old.getCount() + result.getCount()));
        }

        private void spendCatalyst(int amount) {
            while (amount > 0) {
                var type = (PortCatalystItem) loaded.getItem(); // Preflight paid against the exact same live pool.
                int used = Math.min(amount, type.data(loaded).remaining());
                amount -= used;
                var paid = type.spend(loaded, used);
                if (paid.is(type.spent)) {
                    returns.add(paid);
                    loaded = ItemStack.EMPTY;
                    loadReserve();
                } else loaded = paid;
            }
        }

        private void run(ServerLevel world) {
            loadReserve();
            returnCasing();
            select(world);
            boolean running = false;
            if (active != null && plan != null && returns.isEmpty() && power.getAmount() > 0) {
                var recipe = active.value();
                var type = (PortCatalystItem) loaded.getItem();
                int duration = paidDuration > 0 ? paidDuration : Math.max(1,
                        (int) Math.round(recipe.time() / (1.0 + 0.25 * Math.min(type.stage - 3, 2))));
                boolean restoring = recipe.restore().isPresent();
                int rate = recipe.energy();
                int credit = paidFE(rate);
                long due = (long) (duration - progress) * rate - credit;
                int draw = (int) Math.min(power.getAmount(), Math.min(rate, due));
                long paid = (long) credit + draw;
                boolean fullTick = paid >= rate;
                boolean finishing = fullTick && progress + 1 >= duration;
                ItemStack result = recipe.result().copy();
                if (restoring && finishing) {
                    var input = new ProcessingMachineRecipe.Input(java.util.stream.IntStream.range(0, INPUTS)
                            .mapToObj(inventory::getItem).toList());
                    result = recipe.assemble(input, world.registryAccess());
                    if (result.isEmpty()) { reset(); dirty = true; return; }
                }
                var existing = inventory.getItem(OUTPUT);
                if (finishing ? fits(result) : existing.isEmpty() || existing.is(result.getItem()) && existing.getCount() < existing.getMaxStackSize()) {
                    power.pay(draw);
                    paidDuration = duration;
                    if (fullTick) progress++;
                    workFraction = rate == 0 ? 0 : (double) (paid % rate) / rate;
                    // Diagnostic only. A small final balance does not count as a supply shortage.
                    if (!restoring && draw < Math.min(rate, due)) underpowered++;
                    running = true;
                    if (finishing) {
                        for (int i = 0; i < INPUTS; i++) {
                            var stack = inventory.getItem(i);
                            if (plan.uses()[i] > 0) inventory.setItem(i, seed.spend(stack, plan.uses()[i]));
                            else if (plan.consumed()[i] > 0) inventory.setItem(i, stack.copyWithCount(stack.getCount() - plan.consumed()[i]));
                        }
                        spendCatalyst(plan.uses()[INPUTS]);
                        addOutput(result);
                        reset();
                        dirty = true;
                    }
                    setChanged();
                }
            }
            var state = getBlockState();
            if (state.getValue(BlockStateProperties.LIT) != running)
                world.setBlock(worldPosition, state.setValue(BlockStateProperties.LIT, running), Block.UPDATE_CLIENTS);
        }

        private void tick(ServerLevel world) {
            mutating = true;
            try { run(world); }
            finally { mutating = false; }
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            var items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
            for (int i = 0; i < SLOTS; i++) items.set(i, inventory.getItem(i));
            tag.put("items", ContainerHelper.saveAllItems(new CompoundTag(), items, registries));
            tag.putIntArray("slot_layout", new int[]{INPUTS, 1});
            tag.putInt("energy", (int) power.getAmount());
            tag.putInt("progress", progress);
            tag.putInt("completed_duration", paidDuration);
            tag.putInt("fabric_paid_duration", paidDuration);
            tag.putInt("underpowered_ticks", underpowered);
            if (workFraction > 0) {
                if (isRestoration()) tag.putInt("restoration_credit", paidFE(10_000));
                else tag.putDouble("work_fraction", workFraction);
            }
            if (recipeId != null) tag.putString("recipe", recipeId.toString());
            var magazine = new CompoundTag();
            if (!loaded.isEmpty()) magazine.put("loaded", loaded.save(registries));
            var pending = new ListTag();
            for (var item : returns) pending.add(item.save(registries));
            magazine.put("returns", pending);
            tag.put("magazine", magazine);
        }

        private boolean isRestoration() {
            return SinguloFabric.id("time_crystal_incubator/restore_degraded_time_crystal_seed").equals(recipeId);
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            var items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
            ContainerHelper.loadAllItems(tag.getCompound("items"), items, registries);
            mutating = true;
            try { for (int i = 0; i < SLOTS; i++) inventory.setItem(i, items.get(i)); }
            finally { mutating = false; }
            power.restore(tag.getInt("energy"));
            paidDuration = Math.clamp(tag.getInt("fabric_paid_duration"), 0, 9_600);
            progress = Math.clamp(tag.getInt("progress"), 0, Math.max(0, paidDuration - 1));
            underpowered = Math.max(0, tag.getInt("underpowered_ticks"));
            recipeId = ResourceLocation.tryParse(tag.getString("recipe"));
            // Legacy growth saves recorded whole progress only. Keep that work and never infer FE from tick counts.
            double fraction = isRestoration() ? Math.clamp(tag.getInt("restoration_credit"), 0, 9_999) / 10_000.0
                    : tag.getDouble("work_fraction");
            workFraction = recipeId != null && paidDuration > 0 && fraction > 0 && fraction < 1 ? fraction : 0;
            var magazine = tag.getCompound("magazine");
            loaded = ItemStack.parse(registries, magazine.getCompound("loaded")).orElse(ItemStack.EMPTY);
            if (!(loaded.getItem() instanceof PortCatalystItem type) || type.data(loaded).remaining() <= 0) loaded = ItemStack.EMPTY;
            else loaded = loaded.copyWithCount(1);
            returns.clear();
            for (Tag raw : magazine.getList("returns", Tag.TAG_COMPOUND)) if (raw instanceof CompoundTag entry) {
                var item = ItemStack.parse(registries, entry).orElse(ItemStack.EMPTY);
                if (!item.isEmpty()) returns.add(item);
            }
            active = null;
            plan = null;
            dirty = true;
            lastRecipeManager = null;
        }

        private final class Input extends SimpleEnergyStorage {
            Input() { super(CAPACITY, RECEIVE, 0); }
            void pay(int draw) { amount -= draw; }
            void restore(int saved) { amount = Math.clamp(saved, 0, CAPACITY); }
            @Override protected void onFinalCommit() { Controller.this.setChanged(); }
        }

        private final class Inventory extends SimpleContainer implements WorldlyContainer {
            Inventory() { super(SLOTS); }
            @Override public int[] getSlotsForFace(Direction side) { return new int[]{0, 1, 2, 3, 4, OUTPUT, CATALYST}; }
            @Override public boolean canPlaceItem(int slot, ItemStack stack) {
                if (slot == CATALYST) return stack.getItem() instanceof PortCatalystItem type
                        && type.data(stack).remaining() > 0 && (loaded.isEmpty() || loaded.is(type));
                return slot >= 0 && slot < INPUTS && !(stack.getItem() instanceof PortCatalystItem)
                        && (!stack.is(seed) || seed.data(stack).remaining() > 0);
            }
            @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
                return canPlaceItem(slot, stack);
            }
            @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
                return slot == OUTPUT || slot >= 0 && slot < INPUTS && stack.getItem() == seed.degraded;
            }
            @Override public void setChanged() {
                super.setChanged();
                // Preserve paid progress when only output is extracted, but revalidate all inputs before spending again.
                dirty = true;
                Controller.this.setChanged();
            }
            @Override public void setItem(int index, ItemStack item) {
                var prior = getItem(index);
                if (!mutating && (index < INPUTS || index == CATALYST) && !ItemStack.matches(prior, item)) reset();
                super.setItem(index, item);
            }
        }
    }
}
