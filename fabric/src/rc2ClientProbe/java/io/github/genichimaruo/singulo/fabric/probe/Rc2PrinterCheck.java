package io.github.genichimaruo.singulo.fabric.probe;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.PortableAndroidPrinterItem;
import io.github.genichimaruo.singulo.android.PortablePrinterMenu;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/** Exercise the initial menu contents and a later, independent server broadcast to the same screen. */
final class Rc2PrinterCheck {
    // A signed short would make the first charge negative and truncate the second and the capacity.
    static final int INITIAL = 54_321;
    private static final int UPDATED = 76_543;
    private static final int CAPACITY = 80_000;
    private static final int REPAIR = PortableAndroidPrinterItem.SLOT_REPAIR;
    private CompletableFuture<Integer> broadcast;
    private boolean received;

    static void prepare(ItemStack stack) {
        if (PortableAndroidPrinterItem.capacity(stack) != CAPACITY
                || PortableAndroidPrinterItem.energy(stack).receiveEnergy(INITIAL, false) != INITIAL) {
            throw new IllegalStateException("Unable to charge the base printer to " + INITIAL + " FE");
        }
    }

    private static int update(ServerPlayer player, int containerId) {
        if (!(player.containerMenu instanceof PortablePrinterMenu menu) || menu.containerId != containerId
                || menu.hand() != InteractionHand.OFF_HAND || menu.printer() != player.getOffhandItem()
                || menu.energy() != INITIAL || menu.capacity() != CAPACITY || !menu.item(0, REPAIR).isEmpty()) {
            throw new IllegalStateException("Server printer menu differs from the opened fixture");
        }
        var printer = menu.printer();
        int delta = UPDATED - INITIAL;
        if (PortableAndroidPrinterItem.energy(printer).receiveEnergy(delta, false) != delta) {
            throw new IllegalStateException("Unable to charge the open printer");
        }
        var items = PortableAndroidPrinterItem.contents(printer);
        items.set(PortableAndroidPrinterItem.slot(0, REPAIR),
                new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("android_repair_kit"))));
        PortableAndroidPrinterItem.setContents(printer, items);
        menu.broadcastChanges();
        if (menu.energy() != UPDATED || !hasKit(menu)) {
            throw new IllegalStateException("Server printer did not refresh its energy and repair slot");
        }
        return menu.capacity();
    }

    private static boolean hasKit(PortablePrinterMenu menu) {
        var slot = menu.item(0, REPAIR);
        return slot.getCount() == 1 && RuinAndroid.isRepairKit(slot);
    }

    boolean ready(MinecraftServer server, PortablePrinterMenu menu, int age) {
        if (age >= 200) {
            throw new IllegalStateException("Printer " + (broadcast == null ? "initial" : "update")
                    + " sync timed out, FE=" + menu.energy() + "/" + menu.capacity() + ", repair=" + menu.item(0, REPAIR));
        }
        if (broadcast == null) {
            if (menu.energy() != INITIAL || menu.capacity() != CAPACITY) return false;
            if (menu.hand() != InteractionHand.OFF_HAND || !menu.item(0, REPAIR).isEmpty()) {
                throw new IllegalStateException("Wrong initial printer hand or repair slot");
            }
            int id = menu.containerId;
            broadcast = server.submit(() -> update(server.overworld().players().getFirst(), id));
            return false;
        }
        if (!broadcast.isDone()) return false;
        int capacity = broadcast.join();
        return capacity == CAPACITY && menu.capacity() == capacity && menu.energy() == UPDATED && hasKit(menu);
    }

    boolean renderedUpdate() {
        if (received) return true;
        received = true;
        return false;
    }
}
