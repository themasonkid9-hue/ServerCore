package dev.mysmp.core.managers;

import dev.mysmp.core.MySMPCore;
import dev.mysmp.core.data.YamlStore;
import dev.mysmp.core.gui.MenuHolder;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public final class UiManager {
    private static final int PAGE_SIZE = 45;
    private final MySMPCore plugin;
    private final YamlStore store;
    private final TeleportManager teleports;

    public UiManager(MySMPCore plugin, YamlStore store, TeleportManager teleports) {
        this.plugin = plugin;
        this.store = store;
        this.teleports = teleports;
    }

    public void reload() { }

    public void openHomes(Player player, int page) {
        List<String> names = new ArrayList<>(store.homes(player.getUniqueId()).keySet());
        names.sort(String.CASE_INSENSITIVE_ORDER);
        Inventory inventory = create(MenuHolder.Type.HOMES, page, "Your Homes");
        addPageItems(inventory, names, page, Material.RED_BED);
        player.openInventory(inventory);
    }

    public void openWarps(Player player, int page) {
        List<String> names = new ArrayList<>(store.warps().keySet());
        names.sort(String.CASE_INSENSITIVE_ORDER);
        Inventory inventory = create(MenuHolder.Type.WARPS, page, "Warps");
        addPageItems(inventory, names, page, Material.ENDER_PEARL);
        player.openInventory(inventory);
    }

    public void openRtp(Player player) {
        Inventory inventory = create(MenuHolder.Type.RTP, 0, "Random Teleport");
        int slot = 0;
        for (World world : teleports.rtpWorlds()) {
            if (slot >= PAGE_SIZE) break;
            set(inventory, slot++, Material.GRASS_BLOCK, "<green>" + world.getName(),
                    List.of("<gray>Click to teleport randomly"));
        }
        player.openInventory(inventory);
    }

    public void openSettings(Player player, int page) {
        if (!player.hasPermission("mycore.admin.settings")) {
            plugin.messages().send(player, "no-permission");
            return;
        }
        Inventory inventory = create(MenuHolder.Type.SETTINGS, page, "Admin Settings");
        List<Setting> settings = List.of(
                new Setting("features.spawn", "Spawn commands"),
                new Setting("features.homes", "Homes"),
                new Setting("features.tpa", "Player teleports"),
                new Setting("features.rtp", "Random teleport"),
                new Setting("features.warps", "Warps"),
                new Setting("features.chat", "Chat format"),
                new Setting("features.scoreboard", "Scoreboard and tab"),
                new Setting("features.combat", "Combat system"),
                new Setting("teleport.cancel-on-move", "Cancel teleport on move"),
                new Setting("teleport.cancel-on-damage", "Cancel teleport on damage")
        );
        int offset = page * PAGE_SIZE;
        for (int i = offset; i < Math.min(offset + PAGE_SIZE, settings.size()); i++) {
            Setting setting = settings.get(i);
            boolean enabled = plugin.getConfig().getBoolean(setting.path(), false);
            set(inventory, i - offset, enabled ? Material.LIME_DYE : Material.GRAY_DYE,
                    (enabled ? "<green>" : "<red>") + setting.label(),
                    List.of("<gray>Currently " + (enabled ? "enabled" : "disabled"), "<yellow>Click to toggle"));
        }
        addNavigation(inventory, page, settings.size());
        player.openInventory(inventory);
    }

    public void handleClick(Player player, MenuHolder holder, int slot) {
        if (slot >= 45) {
            if (slot == 45 && holder.page() > 0) reopen(player, holder.type(), holder.page() - 1);
            if (slot == 53 && hasNext(player, holder)) reopen(player, holder.type(), holder.page() + 1);
            return;
        }
        switch (holder.type()) {
            case HOMES -> {
                List<String> names = new ArrayList<>(store.homes(player.getUniqueId()).keySet());
                names.sort(String.CASE_INSENSITIVE_ORDER);
                int index = holder.page() * PAGE_SIZE + slot;
                if (index < names.size()) teleports.teleport(player, store.home(player.getUniqueId(), names.get(index)));
            }
            case WARPS -> {
                List<String> names = new ArrayList<>(store.warps().keySet());
                names.sort(String.CASE_INSENSITIVE_ORDER);
                int index = holder.page() * PAGE_SIZE + slot;
                if (index < names.size()) teleports.teleport(player, store.warp(names.get(index)));
            }
            case RTP -> {
                List<World> worlds = teleports.rtpWorlds();
                if (slot < worlds.size()) {
                    if (teleports.rtp(player, worlds.get(slot))) player.closeInventory();
                }
            }
            case SETTINGS -> {
                if (!player.hasPermission("mycore.admin.settings")) {
                    plugin.messages().send(player, "no-permission");
                    player.closeInventory();
                    return;
                }
                List<String> paths = settingPaths();
                int index = holder.page() * PAGE_SIZE + slot;
                if (index < paths.size()) {
                    String path = paths.get(index);
                    plugin.getConfig().set(path, !plugin.getConfig().getBoolean(path));
                    plugin.saveConfig();
                    plugin.reloadCore();
                    openSettings(player, holder.page());
                }
            }
        }
    }

    private List<String> settingPaths() {
        return List.of("features.spawn", "features.homes", "features.tpa", "features.rtp", "features.warps",
                "features.chat", "features.scoreboard", "features.combat", "teleport.cancel-on-move",
                "teleport.cancel-on-damage");
    }

    private boolean hasNext(Player player, MenuHolder holder) {
        int size = switch (holder.type()) {
            case HOMES -> store.homeCount(player.getUniqueId());
            case WARPS -> store.warps().size();
            case RTP -> teleports.rtpWorlds().size();
            case SETTINGS -> settingPaths().size();
        };
        return (holder.page() + 1) * PAGE_SIZE < size;
    }

    private void reopen(Player player, MenuHolder.Type type, int page) {
        switch (type) {
            case HOMES -> openHomes(player, page);
            case WARPS -> openWarps(player, page);
            case RTP -> openRtp(player);
            case SETTINGS -> openSettings(player, page);
        }
    }

    private Inventory create(MenuHolder.Type type, int page, String title) {
        MenuHolder holder = new MenuHolder(type, page);
        String titleText = type == MenuHolder.Type.SETTINGS
                ? plugin.getConfig().getString("settings-gui.title", "<dark_aqua>MySMPCore Settings")
                : "<dark_aqua>" + title;
        Component component = plugin.messages().format(titleText + " <dark_gray>(" + (page + 1) + ")");
        Inventory inventory = Bukkit.createInventory(holder, 54, component);
        holder.inventory(inventory);
        ItemStack filler = item(Material.GRAY_STAINED_GLASS_PANE, "<dark_gray> ", List.of());
        for (int i = 45; i < 54; i++) inventory.setItem(i, filler);
        if (page > 0) set(inventory, 45, Material.ARROW, "<yellow>Previous page", List.of());
        inventory.setItem(49, item(Material.BARRIER, "<red>Close", List.of()));
        return inventory;
    }

    private void addNavigation(Inventory inventory, int page, int count) {
        if (page > 0) set(inventory, 45, Material.ARROW, "<yellow>Previous page", List.of());
        if ((page + 1) * PAGE_SIZE < count) set(inventory, 53, Material.ARROW, "<yellow>Next page", List.of());
    }

    private void addPageItems(Inventory inventory, List<String> names, int page, Material material) {
        int start = page * PAGE_SIZE;
        for (int i = start; i < Math.min(start + PAGE_SIZE, names.size()); i++) {
            set(inventory, i - start, material, "<aqua>" + names.get(i), List.of("<gray>Click to teleport"));
        }
    }

    private void set(Inventory inventory, int slot, Material material, String name, List<String> lore) {
        inventory.setItem(slot, item(material, name, lore));
    }

    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(plugin.messages().format(name));
        if (!lore.isEmpty()) meta.lore(lore.stream().map(plugin.messages()::format).toList());
        item.setItemMeta(meta);
        return item;
    }

    private record Setting(String path, String label) { }
}
