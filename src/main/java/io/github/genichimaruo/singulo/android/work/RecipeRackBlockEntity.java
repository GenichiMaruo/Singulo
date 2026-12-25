package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.List;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * アンドロイドレシピ棚。6行あり、各行の左に作業位置カード1枚、右にレシピカード8枚を置く。
 * 左のカードの場所（作業台など）で、その行のレシピを作る。作業指令台につなぐと、並べたレシピを注文できる。
 */
public class RecipeRackBlockEntity extends WorkLinkedBlockEntity {
    public static final int ROWS = 6, COLS = 9, SLOTS = ROWS * COLS;
    private final ItemStack[] decodedCards = new ItemStack[SLOTS];
    private final RecipeData[] decodedRecipes = new RecipeData[SLOTS];
    private final Location[] locations = new Location[ROWS];
    private record Location(GlobalPos target, Block block) {}

    /** 各行の先頭もカードの写しと照合する。別次元かどうかは呼び出しごとに確かめる。 */
    @Nullable
    private Location location(int row, Level level) {
        int slot = row * COLS;
        ItemStack card = items.getStackInSlot(slot);
        if (decodedCards[slot] == null || !ItemStack.isSameItemSameComponents(decodedCards[slot], card)) {
            var target = WorkLocationCardItem.recordedLocation(card).orElse(null);
            locations[row] = target == null ? null : new Location(target, WorkLocationCardItem.block(card));
            decodedCards[slot] = card.copy();
        }
        Location loc = locations[row];
        return loc != null && loc.target.dimension().equals(level.dimension()) ? loc : null;
    }

    /**
     * 変わっていないカードは1回だけ読む。部品（コンポーネント）も比べるので、カードを書き換えればちゃんと読み直す。
     * 版を上げて作る場所や材料が変わったレシピのカードは、読むときに今のレシピへ書き直す（{@link AssemblyCards#refresh}）。
     */
    private RecipeData recipe(int slot, HolderLookup.Provider registries) {
        ItemStack card = items.getStackInSlot(slot);
        if (decodedCards[slot] == null || !ItemStack.isSameItemSameComponents(decodedCards[slot], card)) {
            RecipeData data = RecipeData.read(card, registries);
            if (data != null && level instanceof net.minecraft.server.level.ServerLevel server) {
                RecipeData now = AssemblyCards.refresh(server, data);
                if (now != data) {
                    data = now;
                    card = card.copy();
                    now.write(card, registries);
                    items.setStackInSlot(slot, card);
                }
            }
            decodedCards[slot] = card.copy();
            decodedRecipes[slot] = data;
        }
        return decodedRecipes[slot];
    }

    private final ItemStackHandler items = new ItemStackHandler(SLOTS) {
        @Override
        protected void onContentsChanged(int slot) {
            decodedCards[slot] = null;
            decodedRecipes[slot] = null;
            if (slot % COLS == 0) locations[slot / COLS] = null;
            setChanged();
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return slot % COLS == 0 ? WorkLocationCardItem.isCard(stack) : RecipeCardItem.isCard(stack);
        }

        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }
    };

    public RecipeRackBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.ANDROID_RECIPE_RACK.get(), pos, state);
    }

    @Override
    public WorkConsoleBlockEntity.LinkKind linkKind() {
        return WorkConsoleBlockEntity.LinkKind.RACK;
    }

    public ItemStackHandler items() {
        return items;
    }

    /** 1つのレシピと、それを作る場所。 */
    public record Entry(RecipeData recipe, BlockPos location, net.minecraft.world.level.block.@Nullable Block block) {}

    /**
     * 並べたレシピ（上の行から順に）。場所のカードがない行、別の次元の場所の行のレシピカードは飛ばす。
     * 手順カードは場所を自分の中に持つので、行の左のカードによらず並ぶ（場所は最初の手順の所）。
     */
    public void entries(Level level, List<Entry> out) {
        HolderLookup.Provider registries = level.registryAccess();
        for (int row = 0; row < ROWS; row++) {
            Location loc = location(row, level);
            for (int col = 1; col < COLS; col++) {
                RecipeData data = recipe(row * COLS + col, registries);
                if (data == null) {
                    continue;
                }
                if (data.procedure()) {
                    if (!data.steps().isEmpty() && data.steps().stream().allMatch(s -> s.isIn(level))) {
                        BlockPos first = data.steps().get(0).pos();
                        // 一覧を読むだけで、遠くの手順の場所のチャンクを読み込まない
                        out.add(new Entry(data, first, LoadedChunks.at(level, first) ? level.getBlockState(first).getBlock()
                                : net.minecraft.world.level.block.Blocks.AIR));
                    }
                } else if (loc != null) {
                    BlockPos pos = loc.target.pos();
                    out.add(new Entry(WormholeOrders.recipe(level, pos, data), pos, loc.block));
                }
            }
        }
    }

    /** 精密組立台を記録した行の場所（上の行から探す。この次元になければ null）。 */
    @Nullable
    BlockPos assembler(Level level) {
        for (int row = 0; row < ROWS; row++) {
            Location loc = location(row, level);
            if (loc != null && AndroidAssembly.isTable(loc.block)) return loc.target.pos();
        }
        return null;
    }

    @Override
    protected boolean openScreen(ServerPlayer player) {
        if (!mayOperate(player)) {
            player.sendOverlayMessage(Component.translatable("gui.singulo.work_console.locked"));
            return true;
        }
        for (int slot = 0; slot < SLOTS; slot++) {
            if (slot % COLS != 0) recipe(slot, player.registryAccess());      // 指令台につないでいない棚の古いカードも、開いたときに直す
        }
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> new RecipeRackMenu(id, inv, worldPosition, items),
                Component.translatable(getBlockState().getBlock().getDescriptionId())), buf -> buf.writeBlockPos(worldPosition));
        return true;
    }

    @Override
    public void onBroken(Level level) {
        super.onBroken(level);
        for (int i = 0; i < SLOTS; i++) {
            Block.popResource(level, worldPosition, items.getStackInSlot(i));
            items.setStackInSlot(i, ItemStack.EMPTY);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("items", io.github.genichimaruo.singulo.compat.NbtCompat.serialize(items, registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        CompoundTag inv = tag.getCompoundOrEmpty("items");
        inv.putInt("Size", SLOTS);
        io.github.genichimaruo.singulo.compat.NbtCompat.deserialize(items, registries, inv);
        java.util.Arrays.fill(decodedCards, null);
        java.util.Arrays.fill(decodedRecipes, null);
        java.util.Arrays.fill(locations, null);
    }
}
