package dev.mysmp.core.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

public final class MenuHolder implements InventoryHolder {
    public enum Type { HOMES, WARPS, RTP, SETTINGS }

    private final Type type;
    private final int page;
    private Inventory inventory;

    public MenuHolder(Type type, int page) {
        this.type = type;
        this.page = page;
    }

    public Type type() { return type; }
    public int page() { return page; }
    public void inventory(Inventory inventory) { this.inventory = inventory; }
    @Override public Inventory getInventory() { return inventory; }
}
