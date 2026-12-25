package dev.mysmp.core.commands;

import dev.mysmp.core.MySMPCore;
import dev.mysmp.core.data.YamlStore;
import dev.mysmp.core.managers.CombatManager;
import dev.mysmp.core.managers.TeleportManager;
import dev.mysmp.core.managers.UiManager;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CoreCommand implements CommandExecutor, TabCompleter {
    private final MySMPCore plugin;
    private final YamlStore store;
    private final TeleportManager teleports;
    private final CombatManager combat;
    private final UiManager ui;
    private final Map<UUID, Request> requests = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> lastMessaged = new ConcurrentHashMap<>();

    public CoreCommand(MySMPCore plugin, YamlStore store, TeleportManager teleports,
                       CombatManager combat, UiManager ui) {
        this.plugin = plugin;
        this.store = store;
        this.teleports = teleports;
        this.combat = combat;
        this.ui = ui;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        String permission = switch (name) {
            case "mycore" -> "mycore.admin";
            case "settings" -> "mycore.admin.settings";
            default -> "mycore." + name;
        };
        if (!sender.hasPermission(permission)) {
            plugin.messages().send(sender, "no-permission");
            return true;
        }
        if (name.equals("mycore")) return admin(sender, args);
        if (name.equals("settings")) {
            if (!(sender instanceof Player player)) {
                plugin.messages().send(sender, "player-only");
                return true;
            }
            if (!player.hasPermission("mycore.admin.settings")) {
                plugin.messages().send(player, "no-permission");
                return true;
            }
            ui.openSettings(player, 0);
            return true;
        }
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "player-only");
            return true;
        }
        switch (name) {
            case "spawn" -> {
                Location spawn = store.spawn();
                if (spawn == null) plugin.messages().send(player, "spawn-not-set");
                else teleports.teleport(player, spawn);
            }
            case "setspawn" -> {
                store.spawn(player.getLocation());
                plugin.messages().send(player, "spawn-set");
            }
            case "home" -> {
                if (!requireArgs(player, args, "/home <name>")) return true;
                Location home = store.home(player.getUniqueId(), args[0]);
                if (home == null) plugin.messages().send(player, "home-missing", Map.of("name", args[0]));
                else teleports.teleport(player, home);
            }
            case "sethome" -> {
                if (!requireArgs(player, args, "/sethome <name>")) return true;
                String homeName = validName(player, args[0]);
                if (homeName == null) return true;
                UUID uuid = player.getUniqueId();
                if (store.home(uuid, homeName) == null && store.homeCount(uuid) >= homeLimit(player)) {
                    plugin.messages().send(player, "home-limit", Map.of("limit", Integer.toString(homeLimit(player))));
                    return true;
                }
                store.home(uuid, homeName, player.getLocation());
                plugin.messages().send(player, "home-set", Map.of("name", homeName));
            }
            case "delhome" -> {
                if (!requireArgs(player, args, "/delhome <name>")) return true;
                if (store.deleteHome(player.getUniqueId(), args[0])) plugin.messages().send(player, "home-deleted", Map.of("name", args[0]));
                else plugin.messages().send(player, "home-missing", Map.of("name", args[0]));
            }
            case "homes" -> {
                if (store.homeCount(player.getUniqueId()) == 0) plugin.messages().send(player, "homes-empty");
                else ui.openHomes(player, 0);
            }
            case "tpa", "tpahere" -> sendRequest(player, args, name.equals("tpahere"));
            case "tpaccept" -> respond(player, true);
            case "tpdeny" -> respond(player, false);
            case "rtp" -> ui.openRtp(player);
            case "warp" -> {
                if (!requireArgs(player, args, "/warp <name>")) return true;
                Location warp = store.warp(args[0]);
                if (warp == null) plugin.messages().send(player, "warp-missing", Map.of("name", args[0]));
                else teleports.teleport(player, warp);
            }
            case "setwarp" -> {
                if (!requireArgs(player, args, "/setwarp <name>")) return true;
                String warpName = validName(player, args[0]);
                if (warpName == null) return true;
                store.warp(warpName, player.getLocation());
                plugin.messages().send(player, "warp-set", Map.of("name", warpName));
            }
            case "delwarp" -> {
                if (!requireArgs(player, args, "/delwarp <name>")) return true;
                if (store.deleteWarp(args[0])) plugin.messages().send(player, "warp-deleted", Map.of("name", args[0]));
                else plugin.messages().send(player, "warp-missing", Map.of("name", args[0]));
            }
            case "warps" -> {
                if (store.warps().isEmpty()) plugin.messages().send(player, "warps-empty");
                else ui.openWarps(player, 0);
            }
            case "msg" -> directMessage(player, args, null);
            case "r" -> {
                UUID replyTarget = lastMessaged.get(player.getUniqueId());
                if (replyTarget == null) plugin.messages().send(player, "reply-none");
                else directMessage(player, args, replyTarget);
            }
            case "ignore" -> toggleIgnore(player, args);
            default -> { return false; }
        }
        return true;
    }

    private boolean admin(CommandSender sender, String[] args) {
        if (args.length != 1) {
            plugin.messages().send(sender, "unknown-subcommand");
            return true;
        }
        if (args[0].equalsIgnoreCase("reload")) {
            plugin.reloadCore();
            plugin.messages().send(sender, "reloaded");
        } else if (args[0].equalsIgnoreCase("backup")) {
            File backupDir = new File(plugin.getDataFolder(), "backups");
            String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
            File snapshot = new File(backupDir, stamp);
            try {
                Files.createDirectories(snapshot.toPath());
                for (String file : List.of("config.yml", "messages.yml", "data.yml")) {
                    File source = new File(plugin.getDataFolder(), file);
                    if (source.isFile()) Files.copy(source.toPath(), new File(snapshot, file).toPath());
                }
            } catch (IOException exception) {
                throw new IllegalStateException("Could not create plugin backup", exception);
            }
            plugin.messages().send(sender, "backup-created", Map.of("file", "backups/" + stamp));
        } else {
            plugin.messages().send(sender, "unknown-subcommand");
        }
        return true;
    }

    private void sendRequest(Player requester, String[] args, boolean here) {
        if (!requireArgs(requester, args, here ? "/tpahere <player>" : "/tpa <player>")) return;
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            plugin.messages().send(requester, "player-not-found");
            return;
        }
        if (target.equals(requester)) {
            plugin.messages().send(requester, "invalid-usage", Map.of("usage", "Choose another player."));
            return;
        }
        int expiry = plugin.getConfig().getInt("tpa.expiry-seconds", 60);
        long expirySeconds = Math.max(1, expiry);
        Request request = new Request(requester.getUniqueId(), here,
                System.currentTimeMillis() + expirySeconds * 1000L);
        requests.put(target.getUniqueId(), request);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!requests.remove(target.getUniqueId(), request)) return;
            Player onlineTarget = Bukkit.getPlayer(target.getUniqueId());
            if (onlineTarget != null) plugin.messages().send(onlineTarget, "tpa-expired");
            Player onlineRequester = Bukkit.getPlayer(requester.getUniqueId());
            if (onlineRequester != null) plugin.messages().send(onlineRequester, "tpa-expired");
        }, expirySeconds * 20L);
        plugin.messages().send(requester, "tpa-sent", Map.of("player", target.getName()));
        plugin.messages().send(target, here ? "tpahere-received" : "tpa-received", Map.of("player", requester.getName()));
    }

    private void respond(Player target, boolean accept) {
        Request request = requests.remove(target.getUniqueId());
        if (request == null) {
            plugin.messages().send(target, "tpa-none");
            return;
        }
        Player requester = Bukkit.getPlayer(request.requester());
        if (request.expiresAt() < System.currentTimeMillis() || requester == null) {
            plugin.messages().send(target, "tpa-expired");
            if (requester != null) plugin.messages().send(requester, "tpa-expired");
            return;
        }
        if (!accept) {
            plugin.messages().send(target, "tpa-denied");
            return;
        }
        Player traveler = request.here() ? target : requester;
        Player destination = request.here() ? requester : target;
        teleports.teleport(traveler, destination.getLocation());
    }

    private int homeLimit(Player player) {
        int limit = plugin.getConfig().getInt("homes.default-limit", 3);
        for (Map<?, ?> entry : plugin.getConfig().getMapList("homes.permission-limits")) {
            Object permission = entry.get("permission");
            Object configuredLimit = entry.get("limit");
            if (permission instanceof String node && configuredLimit instanceof Number number
                    && player.hasPermission(node)) {
                limit = Math.max(limit, number.intValue());
            }
        }
        return limit;
    }

    private void directMessage(Player sender, String[] args, UUID replyTarget) {
        if (args.length < (replyTarget == null ? 2 : 1)) {
            plugin.messages().send(sender, "invalid-usage", Map.of("usage",
                    replyTarget == null ? "/msg <player> <message>" : "/r <message>"));
            return;
        }
        Player target;
        String text;
        if (replyTarget == null) {
            target = Bukkit.getPlayerExact(args[0]);
            text = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
        } else {
            target = Bukkit.getPlayer(replyTarget);
            text = String.join(" ", args);
        }
        if (target == null) {
            plugin.messages().send(sender, replyTarget == null ? "player-not-found" : "reply-none");
            return;
        }
        if (store.isIgnoring(target.getUniqueId(), sender.getUniqueId())) {
            plugin.messages().send(sender, "ignored-by-target");
            return;
        }
        lastMessaged.put(sender.getUniqueId(), target.getUniqueId());
        lastMessaged.put(target.getUniqueId(), sender.getUniqueId());
        String escapedMessage = MiniMessage.miniMessage().escapeTags(text);
        plugin.messages().send(sender, "message-sent", Map.of("player", target.getName(),
                "message", escapedMessage));
        plugin.messages().send(target, "message-received", Map.of("player", sender.getName(),
                "message", escapedMessage));
    }

    private void toggleIgnore(Player player, String[] args) {
        if (!requireArgs(player, args, "/ignore <player>")) return;
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            plugin.messages().send(player, "player-not-found");
            return;
        }
        if (target.equals(player)) {
            plugin.messages().send(player, "invalid-usage", Map.of("usage", "You cannot ignore yourself."));
            return;
        }
        boolean ignoring = store.toggleIgnore(player.getUniqueId(), target.getUniqueId());
        plugin.messages().send(player, ignoring ? "ignore-added" : "ignore-removed",
                Map.of("player", target.getName()));
    }

    private String validName(Player player, String value) {
        if (!value.matches("[A-Za-z0-9_-]{1,24}")) {
            plugin.messages().send(player, "invalid-usage", Map.of("usage", "Names must be 1-24 letters, numbers, _ or -."));
            return null;
        }
        return value;
    }

    private boolean requireArgs(Player player, String[] args, String usage) {
        if (args.length == 0) {
            plugin.messages().send(player, "invalid-usage", Map.of("usage", usage));
            return false;
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (name.equals("mycore")) return args.length == 1 ? prefix(List.of("reload", "backup"), args[0]) : List.of();
        if (args.length == 1) {
            if (!(sender instanceof Player player)) return List.of();
            if (name.equals("home") || name.equals("delhome")) return prefix(new ArrayList<>(store.homes(player.getUniqueId()).keySet()), args[0]);
            if (name.equals("warp") || name.equals("delwarp")) return prefix(new ArrayList<>(store.warps().keySet()), args[0]);
            if (name.equals("tpa") || name.equals("tpahere")) return prefix(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[0]);
            if (name.equals("msg") || name.equals("ignore")) return prefix(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[0]);
        }
        return List.of();
    }

    private List<String> prefix(List<String> choices, String input) {
        return choices.stream().filter(value -> value.regionMatches(true, 0, input, 0, input.length())).toList();
    }

    private record Request(UUID requester, boolean here, long expiresAt) { }
}
