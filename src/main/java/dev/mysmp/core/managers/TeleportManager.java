package dev.mysmp.core.managers;

import dev.mysmp.core.MySMPCore;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.logging.Level;
import java.util.UUID;

public final class TeleportManager {
    private final MySMPCore plugin;
    private final CombatManager combat;
    private final Map<UUID, BukkitTask> warmups = new HashMap<>();
    private final Map<UUID, Long> rtpCooldowns = new HashMap<>();
    private final Random random = new Random();

    public TeleportManager(MySMPCore plugin, CombatManager combat) {
        this.plugin = plugin;
        this.combat = combat;
    }

    public void reload() {
        warmups.values().forEach(BukkitTask::cancel);
        warmups.clear();
        rtpCooldowns.clear();
    }

    public void teleport(Player player, Location destination) {
        if (destination == null || destination.getWorld() == null) return;
        if (combat.isTagged(player) && !player.hasPermission("mycore.admin.bypass.combat")) {
            plugin.messages().send(player, "combat-blocked");
            return;
        }
        int seconds = plugin.getConfig().getInt("teleport.warmup-seconds", 3);
        if (seconds <= 0) {
            performTeleport(player, destination);
            return;
        }
        cancel(player);
        Location origin = player.getLocation().clone();
        plugin.messages().send(player, "teleport-start", Map.of("seconds", Integer.toString(seconds)));
        final int[] remaining = {seconds};
        BukkitTask[] scheduled = new BukkitTask[1];
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!player.isOnline() || !warmups.containsKey(player.getUniqueId())) return;
            if (remaining[0]-- <= 1) {
                warmups.remove(player.getUniqueId());
                scheduled[0].cancel();
                player.removeMetadata("mysmp-warmup-origin", plugin);
                performTeleport(player, destination);
            }
        }, 20L, 20L);
        scheduled[0] = task;
        warmups.put(player.getUniqueId(), task);
        player.setMetadata("mysmp-warmup-origin", new org.bukkit.metadata.FixedMetadataValue(plugin, origin));
    }

    public void cancel(Player player) {
        BukkitTask task = warmups.remove(player.getUniqueId());
        if (task != null) {
            task.cancel();
            player.removeMetadata("mysmp-warmup-origin", plugin);
            plugin.messages().send(player, "teleport-cancelled");
        }
    }

    public boolean hasWarmup(Player player) { return warmups.containsKey(player.getUniqueId()); }

    public boolean shouldCancelForMove(Player player, Location to) {
        if (!hasWarmup(player) || !plugin.getConfig().getBoolean("teleport.cancel-on-move", true)) return false;
        if (!player.hasMetadata("mysmp-warmup-origin")) return false;
        Location from = (Location) player.getMetadata("mysmp-warmup-origin").getFirst().value();
        return from.getWorld() != to.getWorld() || from.distanceSquared(to) > 0.01;
    }

    public void cancelOnDamage(Player player) {
        if (plugin.getConfig().getBoolean("teleport.cancel-on-damage", true)) cancel(player);
    }

    public boolean rtp(Player player, World world) {
        long now = System.currentTimeMillis();
        long available = rtpCooldowns.getOrDefault(player.getUniqueId(), 0L);
        if (available > now) {
            plugin.messages().send(player, "rtp-cooldown", Map.of("seconds", Long.toString((available - now + 999) / 1000)));
            return false;
        }
        int radius = Math.min(29_999_000, Math.max(100, plugin.getConfig().getInt("teleport.rtp-radius", 5000)));
        for (int attempt = 0; attempt < 20; attempt++) {
            int x = random.nextInt(radius * 2 + 1) - radius;
            int z = random.nextInt(radius * 2 + 1) - radius;
            int y = world.getHighestBlockYAt(x, z);
            Block ground = world.getBlockAt(x, y - 1, z);
            Block feet = world.getBlockAt(x, y, z);
            Block head = world.getBlockAt(x, y + 1, z);
            Location destination = new Location(world, x + 0.5, y, z + 0.5);
            if (!world.getWorldBorder().isInside(destination)
                    || !ground.getType().isSolid() || ground.isLiquid()
                    || ground.getType() == Material.MAGMA_BLOCK
                    || ground.getType() == Material.CACTUS
                    || ground.getType() == Material.CAMPFIRE
                    || ground.getType() == Material.SOUL_CAMPFIRE
                    || feet.getType() == Material.FIRE
                    || feet.getType() == Material.SOUL_FIRE
                    || !feet.isPassable() || !head.isPassable()) continue;
            rtpCooldowns.put(player.getUniqueId(),
                    now + plugin.getConfig().getInt("teleport.rtp-cooldown-seconds", 300) * 1000L);
            teleport(player, destination);
            return true;
        }
        plugin.messages().send(player, "rtp-failed");
        return false;
    }

    public List<World> rtpWorlds() {
        return plugin.getConfig().getStringList("teleport.rtp-worlds").stream()
                .map(Bukkit::getWorld).filter(java.util.Objects::nonNull).toList();
    }

    private void performTeleport(Player player, Location destination) {
        player.teleportAsync(destination).whenComplete((success, error) -> {
            if (!plugin.isEnabled()) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    if (error != null) {
                        plugin.getLogger().log(Level.SEVERE, "Teleport failed for " + player.getName(), error);
                        plugin.messages().send(player, "teleport-failed");
                    } else if (Boolean.TRUE.equals(success)) {
                        plugin.messages().send(player, "teleported");
                    } else {
                        plugin.messages().send(player, "teleport-failed");
                    }
                });
        });
    }
}
