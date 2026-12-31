package io.github.genichimaruo.singulo.tailor;

import io.github.genichimaruo.singulo.compat.CraftingInput;
import io.github.genichimaruo.singulo.machine.BlockEntityMenu;
import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.recipe.AttireRecipe;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import io.github.genichimaruo.singulo.registry.SinguloRecipes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * アンドロイド仕立て台の画面。左に試着したアンドロイド、真ん中に作れる物の一覧（着ける所で絞り込める）、右に 3×3 の枠と完成品。
 * 枠は台の中身そのもので、同じ台を開いている人どうしで共有する。完成品は画面ごとに計算し、クリックを扱う直前にも計算し直すので、
 * ほかの人が先に材料を取っていても、レシピが読み直されていても、材料のない物は取れない。
 */
public class TailoringTableMenu extends BlockEntityMenu {
    public static final int WIDTH = 248, HEIGHT = 212;
    public static final int PORTRAIT_X = 8, PORTRAIT_Y = 23, PORTRAIT_W = 58, PORTRAIT_H = 88;
    public static final int TAB_X = 73, TAB_Y = 22, TAB_W = 15, TAB_H = 14;
    public static final int LIST_X = 74, LIST_Y = 40, COLUMNS = 5, ROWS = 4;
    public static final int SCROLL_X = 166, SCROLL_W = 5;
    public static final int GRID_X = 183, GRID_Y = 23, RESULT_X = GRID_X + 18, RESULT_Y = 94;
    public static final int INV_X = GuiFrame.inventoryX(WIDTH), INV_Y = GuiFrame.inventoryY(HEIGHT), HOTBAR_Y = GuiFrame.hotbarY(HEIGHT);
    /** 枠の番号: 材料9つ、完成品、持ち物。 */
    public static final int RESULT = TailoringTableBlockEntity.SLOTS, OWN = RESULT + 1;
    /** 一覧で選んだ番号に足すと、作れるだけ並べる。 */
    public static final int ALL = 0x10000;

    private final BlockPos pos;
    private final Container items;
    private final ResultContainer result = new ResultContainer();
    private int seen = -1;

    public TailoringTableMenu(int id, Inventory inventory, BlockPos pos, Container items) {
        super(SinguloMenus.ANDROID_TAILORING_TABLE.get(), id, inventory, pos);
        this.pos = pos;
        this.items = items;
        for (int i = 0; i < TailoringTableBlockEntity.SLOTS; i++) {
            addSlot(new Slot(items, i, GRID_X + i % AttireRecipe.GRID * 18, GRID_Y + i / AttireRecipe.GRID * 18));
        }
        addSlot(new ResultSlot());
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, INV_X + col * 18, INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, INV_X + col * 18, HOTBAR_Y));
        }
        refresh();
    }

    // Named constructors avoid duplicate mapped Slot parameter names in Java 17 javac.
    private final class ResultSlot extends Slot {
        ResultSlot() {
            super(result, 0, RESULT_X, RESULT_Y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public void onTake(Player player, ItemStack stack) {
            take(player, stack);
            super.onTake(player, stack);
        }
    }

    public static TailoringTableMenu client(int id, Inventory inventory, FriendlyByteBuf buf) {
        return new TailoringTableMenu(id, inventory, buf.readBlockPos(), new SimpleContainer(TailoringTableBlockEntity.SLOTS));
    }

    public BlockPos pos() {
        return pos;
    }

    public Container items() {
        return items;
    }

    private CraftingInput input() {
        List<ItemStack> list = new ArrayList<>();
        for (int i = 0; i < TailoringTableBlockEntity.SLOTS; i++) list.add(items.getItem(i));
        return CraftingInput.of(AttireRecipe.GRID, AttireRecipe.GRID, list);
    }

    /** 完成品を、今の枠から計算し直す（サーバーだけ。クライアントには枠の同期で届く）。 */
    private void refresh() {
        if (!(ownerEntity() instanceof TailoringTableBlockEntity table) || table.getLevel() == null || table.getLevel().isClientSide) return;
        seen = table.version();
        var level = table.getLevel();
        var input = input();
        result.setItem(0, level.getRecipeManager().getRecipeFor(SinguloRecipes.ATTIRE.get(), input, level)
                .map(r -> r.assemble(input, level.registryAccess())).orElse(ItemStack.EMPTY));
    }

    @Override
    public void broadcastChanges() {
        if (ownerEntity() instanceof TailoringTableBlockEntity table && table.version() != seen) refresh();
        super.broadcastChanges();
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player player) {
        refresh();
        super.clicked(slot, button, type, player);
    }

    /** 完成品を取った: 材料を1つずつ減らす。 */
    private void take(Player player, ItemStack stack) {
        stack.onCraftedBy(player.level(), player, stack.getCount());
        for (int i = 0; i < TailoringTableBlockEntity.SLOTS; i++) {
            ItemStack used = items.getItem(i);
            if (used.isEmpty()) continue;
            ItemStack left = used.getCraftingRemainingItem();
            items.removeItem(i, 1);
            if (left.isEmpty()) continue;
            if (items.getItem(i).isEmpty()) items.setItem(i, left);
            else player.getInventory().placeItemBackInInventory(left);
        }
        if (ownerEntity() instanceof TailoringTableBlockEntity table && !player.level().isClientSide) table.playCrafted();
        refresh();
    }

    /** 一覧で選んだ物の材料を並べる（番号は {@link AttireRecipe#all} の順）。 */
    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!stillValid(player) || player.isSpectator()) return false;
        var recipes = AttireRecipe.all(player.level());
        int index = id & ~ALL;
        if (index < 0 || index >= recipes.size()) return false;
        var recipe = recipes.get(index);
        TailoringPlan plan = TailoringPlan.of(items, player.getInventory(), recipe, (id & ALL) != 0);
        // 足りないときは、別の物の材料だけ片付ける（枠に出る見本と混ざらないように）
        if (plan == null && !recipe.matches(input(), player.level())) plan = TailoringPlan.clear(items, player.getInventory());
        if (plan == null) return false;
        plan.apply(items, player.getInventory());
        return true;
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.container != result && super.canTakeItemForPickAll(stack, slot);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (index == RESULT) {
            // 全部入るときだけ取る（入りきらない分を落とさない）
            if (!fits(stack) || !moveItemStackTo(stack, OWN, slots.size(), true)) return ItemStack.EMPTY;
            slot.setByPlayer(ItemStack.EMPTY);
            slot.onTake(player, original.copy());
            return original;
        }
        int hotbar = slots.size() - 9;
        boolean moved = index < RESULT ? moveItemStackTo(stack, OWN, slots.size(), true)
                : index < hotbar ? moveItemStackTo(stack, hotbar, slots.size(), false) : moveItemStackTo(stack, OWN, hotbar, false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return original;
    }

    private boolean fits(ItemStack stack) {
        int room = 0;
        for (int i = OWN; i < slots.size() && room < stack.getCount(); i++) {
            ItemStack there = slots.get(i).getItem();
            if (there.isEmpty()) room += stack.getMaxStackSize();
            else if (ItemStack.isSameItemSameTags(there, stack)) room += Math.max(0, there.getMaxStackSize() - there.getCount());
        }
        return room >= stack.getCount();
    }

    @Override
    public boolean stillValid(Player player) {
        if (!super.stillValid(player)) return false;
        return player.level().getBlockEntity(pos) instanceof TailoringTableBlockEntity table && table.stillValid(player);
    }
}
