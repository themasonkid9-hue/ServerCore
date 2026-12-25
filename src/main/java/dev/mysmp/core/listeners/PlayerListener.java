package dev.mysmp.core.listeners;

import dev.mysmp.core.MySMPCore;
import dev.mysmp.core.gui.MenuHolder;
import dev.mysmp.core.managers.CombatManager;
import dev.mysmp.core.managers.TeleportManager;
import dev.mysmp.core.managers.UiManager;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Listener;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.plugin.EventExecutor;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;
import java.util.function.Consumer;

public final class PlayerListener implements Listener {
    private final MySMPCore plugin;
    private final CombatManager combat;
    private final TeleportManager teleports;
    private final UiManager ui;
    private BukkitTask displayTask;
    private final Map<UUID, Long> totemReadyAt = new ConcurrentHashMap<>();

    public PlayerListener(MySMPCore plugin, CombatManager combat, TeleportManager teleports, UiManager ui) {
        this.plugin = plugin;
        this.combat = combat;
        this.teleports = teleports;
        this.ui = ui;
    }

    public void register() {
        boolean teleportFeature = plugin.getConfig().getBoolean("features.spawn", true)
                || plugin.getConfig().getBoolean("features.homes", true)
                || plugin.getConfig().getBoolean("features.tpa", true)
                || plugin.getConfig().getBoolean("features.rtp", true)
                || plugin.getConfig().getBoolean("features.warps", true);
        if (teleportFeature) {
            subscribe(PlayerMoveEvent.class, this::onMove);
            if (plugin.getConfig().getBoolean("teleport.cancel-on-damage", true)) {
                subscribe(EntityDamageEvent.class, this::onDamage);
            }
        }

        boolean combatEnabled = plugin.getConfig().getBoolean("features.combat", true)
                && plugin.getConfig().getBoolean("combat.enabled", true);
        if (combatEnabled) {
            subscribe(EntityDamageByEntityEvent.class, this::onCombatDamage);
            subscribe(PlayerCommandPreprocessEvent.class, this::onCommand);
            if (plugin.getConfig().getInt("combat.ender-pearl-cooldown-seconds", 10) > 0) {
                subscribe(PlayerInteractEvent.class, this::onInteract);
            }
            if (plugin.getConfig().getInt("combat.totem-cooldown-seconds", 0) > 0) {
                subscribe(EntityResurrectEvent.class, this::onResurrect);
            }
        }

        boolean chatEnabled = plugin.getConfig().getBoolean("features.chat", true);
        boolean scoreboardEnabled = plugin.getConfig().getBoolean("features.scoreboard", true);
        if (chatEnabled) {
            subscribe(AsyncChatEvent.class, this::onChat);
            subscribe(PlayerDeathEvent.class, this::onDeath);
        }
        if (chatEnabled || scoreboardEnabled) {
            subscribe(PlayerJoinEvent.class, this::onJoin);
        }
        boolean combatLogEnabled = combatEnabled
                && plugin.getConfig().getBoolean("combat.combat-log-death", true);
        if (chatEnabled || combatLogEnabled || teleportFeature) {
            subscribe(PlayerQuitEvent.class, this::onQuit);
        }

        subscribe(InventoryClickEvent.class, this::onInventoryClick);
        subscribe(InventoryDragEvent.class, this::onInventoryDrag);
        if (scoreboardEnabled) {
            displayTask = Bukkit.getScheduler().runTaskTimer(plugin, this::updateDisplays, 20L, 40L);
        }
    }

    private <T extends Event> void subscribe(Class<T> eventType, Consumer<T> handler) {
        EventExecutor executor = (listener, event) -> handler.accept(eventType.cast(event));
        Bukkit.getPluginManager().registerEvent(eventType, this, EventPriority.NORMAL, executor, plugin, false);
    }

    public void onMove(PlayerMoveEvent event) {
        if (event.getTo() != null && teleports.shouldCancelForMove(event.getPlayer(), event.getTo())) {
            teleports.cancel(event.getPlayer());
        }
    }

    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player) teleports.cancelOnDamage(player);
    }

    public void onCombatDamage(EntityDamageByEntityEvent event) {
        Player attacker = attackingPlayer(event.getDamager());
        if (attacker == null) return;
        combat.tag(attacker);
        if (event.getEntity() instanceof Player victim) combat.tag(victim);
    }

    public void onCommand(PlayerCommandPreprocessEvent event) {
        String command = event.getMessage().substring(1).split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
        int colon = command.lastIndexOf(':');
        if (colon >= 0) command = command.substring(colon + 1);
        if (combat.blocks(event.getPlayer(), command)) {
            event.setCancelled(true);
            plugin.messages().send(event.getPlayer(), "combat-blocked");
        }
    }

    public void onInteract(PlayerInteractEvent event) {
        if (!plugin.getConfig().getBoolean("features.combat", true)
                || !plugin.getConfig().getBoolean("combat.enabled", true)) return;
        if (event.getItem() == null || event.getItem().getType() != Material.ENDER_PEARL) return;
        int seconds = plugin.getConfig().getInt("combat.ender-pearl-cooldown-seconds", 10);
        if (seconds <= 0) return;
        Player player = event.getPlayer();
        if (player.hasCooldown(Material.ENDER_PEARL)) {
            event.setCancelled(true);
            return;
        }
        player.setCooldown(Material.ENDER_PEARL, seconds * 20);
    }

    public void onChat(AsyncChatEvent event) {
        if (!plugin.getConfig().getBoolean("features.chat", true)) return;
        String format = plugin.getConfig().getString("chat.format", "<white>{player}: {message}");
        event.renderer((source, sourceDisplayName, message, viewer) -> {
            String renderedMessage = MiniMessage.miniMessage().escapeTags(MiniMessage.miniMessage().serialize(message));
            String text = format.replace("{player}", source.getName()).replace("{message}", renderedMessage);
            return plugin.messages().format(text);
        });
    }

    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (plugin.getConfig().getBoolean("features.chat", true)) {
            String join = plugin.getConfig().getString("chat.join-message", "");
            event.joinMessage(join.isBlank() ? null : plugin.messages().format(join.replace("{player}", player.getName())));
        } else event.joinMessage(null);
        applyTab(player);
        updateScoreboard(player);
    }

    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        teleports.cancel(player);
        if (plugin.getConfig().getBoolean("features.chat", true)) {
            String quit = plugin.getConfig().getString("chat.quit-message", "");
            event.quitMessage(quit.isBlank() ? null : plugin.messages().format(quit.replace("{player}", player.getName())));
        } else event.quitMessage(null);
        if (combat.isTagged(player) && plugin.getConfig().getBoolean("combat.combat-log-death", true)) {
            player.setHealth(0);
        }
    }

    public void onDeath(PlayerDeathEvent event) {
        if (plugin.getConfig().getBoolean("features.chat", true)) {
            String template = plugin.getConfig().getString("chat.death-message", "<gray>{message}</gray>");
            if (event.deathMessage() != null) {
                String original = MiniMessage.miniMessage().serialize(event.deathMessage());
                event.deathMessage(plugin.messages().format(template.replace("{message}", original)));
            }
        }
    }

    public void onResurrect(EntityResurrectEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (!plugin.getConfig().getBoolean("features.combat", true)
                || !plugin.getConfig().getBoolean("combat.enabled", true)) return;
        int seconds = plugin.getConfig().getInt("combat.totem-cooldown-seconds", 0);
        if (seconds <= 0) return;
        long now = System.currentTimeMillis();
        long readyAt = totemReadyAt.getOrDefault(player.getUniqueId(), 0L);
        if (readyAt > now) {
            event.setCancelled(true);
            player.sendActionBar(plugin.messages().format("<red>Totem cooldown: "
                    + ((readyAt - now + 999) / 1000) + "s</red>"));
            return;
        }
        totemReadyAt.put(player.getUniqueId(), now + seconds * 1000L);
        player.setCooldown(Material.TOTEM_OF_UNDYING, seconds * 20);
    }

    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof MenuHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() != event.getView().getTopInventory()) return;
        if (event.getRawSlot() == 49) {
            player.closeInventory();
            return;
        }
        ui.handleClick(player, holder, event.getRawSlot());
    }

    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof MenuHolder) event.setCancelled(true);
    }

    public void stop() {
        if (displayTask != null) displayTask.cancel();
    }

    private Player attackingPlayer(Entity damager) {
        if (damager instanceof Player player) return player;
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player player) return player;
        return null;
    }

    private void updateDisplays() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            applyTab(player);
            updateScoreboard(player);
        }
    }

    private void applyTab(Player player) {
        if (!plugin.getConfig().getBoolean("features.scoreboard", true)
                || !plugin.getConfig().getBoolean("tab.enabled", true)) {
            player.playerListName(null);
            return;
        }
        String format = plugin.getConfig().getString("tab.format", "<gray>{player}</gray>");
        player.playerListName(plugin.messages().format(format.replace("{player}", player.getName())
                .replace("{ping}", Integer.toString(player.getPing()))
                .replace("{world}", player.getWorld().getName())));
    }

    private void updateScoreboard(Player player) {
        if (!plugin.getConfig().getBoolean("features.scoreboard", true)
                || !plugin.getConfig().getBoolean("scoreboard.enabled", true)) {
            player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
            return;
        }
        Scoreboard scoreboard = player.getScoreboard();
        Objective objective = scoreboard.getObjective("mysmp_sidebar");
        if (objective == null) {
            ScoreboardManager manager = Bukkit.getScoreboardManager();
            scoreboard = manager.getNewScoreboard();
            objective = scoreboard.registerNewObjective("mysmp_sidebar", "dummy",
                    plugin.messages().format(plugin.getConfig().getString("scoreboard.title", "<aqua>MySMP</aqua>")));
            objective.setDisplaySlot(DisplaySlot.SIDEBAR);
            player.setScoreboard(scoreboard);
        }
        objective.displayName(plugin.messages().format(plugin.getConfig().getString("scoreboard.title", "<aqua>MySMP</aqua>")));
        List<String> configured = plugin.getConfig().getStringList("scoreboard.lines");
        List<String> oldEntries = new ArrayList<>(scoreboard.getEntries());
        oldEntries.forEach(scoreboard::resetScores);
        int score = configured.size();
        for (String line : configured) {
            String expanded = line.replace("{player}", player.getName())
                    .replace("{ping}", Integer.toString(player.getPing()))
                    .replace("{world}", player.getWorld().getName())
                    .replace("{date}", LocalDate.now().toString())
                    .replace("{combat}", combat.isTagged(player) ? combat.remainingSeconds(player) + "s" : "Safe")
                    .replace("{team}", "-");
            Component component = plugin.messages().format(expanded);
            String entry = ChatColor.values()[score % ChatColor.values().length].toString() + ChatColor.RESET;
            var team = scoreboard.getTeam("line" + score);
            if (team == null) team = scoreboard.registerNewTeam("line" + score);
            team.addEntry(entry);
            objective.getScore(entry).setScore(score--);
            team.prefix(component);
        }
    }
}
