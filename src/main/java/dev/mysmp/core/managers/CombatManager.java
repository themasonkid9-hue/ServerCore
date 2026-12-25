package dev.mysmp.core.managers;

import dev.mysmp.core.MySMPCore;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CombatManager {
    private final MySMPCore plugin;
    private final Map<UUID, Long> taggedUntil = new ConcurrentHashMap<>();
    private BukkitTask task;

    public CombatManager(MySMPCore plugin) { this.plugin = plugin; }

    public void start() {
        stopTask();
        if (!plugin.getConfig().getBoolean("features.combat", true)
                || !plugin.getConfig().getBoolean("combat.enabled", true)) return;
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long now = System.currentTimeMillis();
            taggedUntil.entrySet().removeIf(entry -> entry.getValue() <= now);
            for (Player player : Bukkit.getOnlinePlayers()) {
                long remaining = remainingSeconds(player);
                if (remaining > 0) {
                    player.sendActionBar(plugin.messages().format("<red>Combat: " + remaining + "s</red>"));
                }
            }
        }, 20L, 20L);
    }

    public void stop() { stopTask(); taggedUntil.clear(); }
    public void reload() {
        if (plugin.getConfig().getBoolean("features.combat", true)
                && plugin.getConfig().getBoolean("combat.enabled", true)) start();
        else stop();
    }

    public void tag(Player player) {
        if (!plugin.getConfig().getBoolean("features.combat", true)
                || !plugin.getConfig().getBoolean("combat.enabled", true)) return;
        int seconds = plugin.getConfig().getInt("combat.tag-seconds", 15);
        if (seconds > 0) taggedUntil.put(player.getUniqueId(), System.currentTimeMillis() + seconds * 1000L);
    }

    public boolean isTagged(Player player) {
        return plugin.getConfig().getBoolean("features.combat", true)
                && plugin.getConfig().getBoolean("combat.enabled", true)
                && taggedUntil.getOrDefault(player.getUniqueId(), 0L) > System.currentTimeMillis();
    }

    public long remainingSeconds(Player player) {
        long remaining = taggedUntil.getOrDefault(player.getUniqueId(), 0L) - System.currentTimeMillis();
        return Math.max(0, (remaining + 999) / 1000);
    }

    public boolean blocks(Player player, String command) {
        if (!isTagged(player) || player.hasPermission("mycore.admin.bypass.combat")) return false;
        for (String blocked : plugin.getConfig().getStringList("combat.block-commands")) {
            if (command.equalsIgnoreCase(blocked)) return true;
        }
        return false;
    }

    private void stopTask() {
        if (task != null) task.cancel();
        task = null;
    }
}
