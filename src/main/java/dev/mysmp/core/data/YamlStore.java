package dev.mysmp.core.data;

import dev.mysmp.core.MySMPCore;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class YamlStore {
    private final File file;
    private final YamlConfiguration data;

    public YamlStore(MySMPCore plugin) {
        file = new File(plugin.getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(file);
    }

    public synchronized Location spawn() { return readLocation("spawn"); }
    public synchronized void spawn(Location location) { writeLocation("spawn", location); save(); }

    public synchronized Map<String, Location> homes(UUID owner) {
        return readLocations("homes." + owner);
    }
    public synchronized int homeCount(UUID owner) {
        ConfigurationSection section = data.getConfigurationSection("homes." + owner);
        return section == null ? 0 : section.getKeys(false).size();
    }
    public synchronized Location home(UUID owner, String name) {
        return readLocation("homes." + owner + "." + name.toLowerCase(java.util.Locale.ROOT));
    }
    public synchronized void home(UUID owner, String name, Location location) {
        writeLocation("homes." + owner + "." + name.toLowerCase(java.util.Locale.ROOT), location);
        save();
    }
    public synchronized boolean deleteHome(UUID owner, String name) {
        String path = "homes." + owner + "." + name.toLowerCase(java.util.Locale.ROOT);
        if (!data.contains(path)) return false;
        data.set(path, null);
        save();
        return true;
    }

    public synchronized Map<String, Location> warps() { return readLocations("warps"); }
    public synchronized Location warp(String name) { return readLocation("warps." + name.toLowerCase(java.util.Locale.ROOT)); }
    public synchronized void warp(String name, Location location) {
        writeLocation("warps." + name.toLowerCase(java.util.Locale.ROOT), location);
        save();
    }
    public synchronized boolean deleteWarp(String name) {
        String path = "warps." + name.toLowerCase(java.util.Locale.ROOT);
        if (!data.contains(path)) return false;
        data.set(path, null);
        save();
        return true;
    }

    public synchronized boolean isIgnoring(UUID owner, UUID target) {
        return data.getBoolean("ignores." + owner + "." + target, false);
    }

    public synchronized boolean toggleIgnore(UUID owner, UUID target) {
        String path = "ignores." + owner + "." + target;
        boolean ignoring = !data.getBoolean(path, false);
        data.set(path, ignoring);
        save();
        return ignoring;
    }

    public synchronized void saveAll() { save(); }

    private Map<String, Location> readLocations(String path) {
        Map<String, Location> locations = new LinkedHashMap<>();
        ConfigurationSection section = data.getConfigurationSection(path);
        if (section == null) return locations;
        for (String key : section.getKeys(false)) {
            Location location = readLocation(path + "." + key);
            if (location != null) locations.put(key, location);
        }
        return locations;
    }

    private Location readLocation(String path) {
        String worldName = data.getString(path + ".world");
        if (worldName == null) return null;
        World world = org.bukkit.Bukkit.getWorld(worldName);
        if (world == null) return null;
        return new Location(world, data.getDouble(path + ".x"), data.getDouble(path + ".y"),
                data.getDouble(path + ".z"), (float) data.getDouble(path + ".yaw"),
                (float) data.getDouble(path + ".pitch"));
    }

    private void writeLocation(String path, Location location) {
        data.set(path + ".world", location.getWorld().getName());
        data.set(path + ".x", location.getX());
        data.set(path + ".y", location.getY());
        data.set(path + ".z", location.getZ());
        data.set(path + ".yaw", location.getYaw());
        data.set(path + ".pitch", location.getPitch());
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not save " + file.getName(), exception);
        }
    }
}
