package dev.mysmp.core;

import dev.mysmp.core.commands.CoreCommand;
import dev.mysmp.core.data.YamlStore;
import dev.mysmp.core.listeners.PlayerListener;
import dev.mysmp.core.managers.CombatManager;
import dev.mysmp.core.managers.MessageManager;
import dev.mysmp.core.managers.TeleportManager;
import dev.mysmp.core.managers.UiManager;
import org.bukkit.command.PluginCommand;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class MySMPCore extends JavaPlugin {
    private MessageManager messages;
    private YamlStore store;
    private CombatManager combat;
    private TeleportManager teleports;
    private UiManager ui;
    private PlayerListener playerListener;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        saveResource("messages.yml", false);
        messages = new MessageManager(this);
        store = new YamlStore(this);
        combat = new CombatManager(this);
        teleports = new TeleportManager(this, combat);
        ui = new UiManager(this, store, teleports);

        registerListeners();
        registerCommands();
        combat.start();
        getLogger().info("MySMPCore enabled.");
    }

    @Override
    public void onDisable() {
        if (combat != null) combat.stop();
        if (playerListener != null) playerListener.stop();
        if (store != null) store.saveAll();
    }

    public void reloadCore() {
        reloadConfig();
        messages.reload();
        teleports.reload();
        combat.reload();
        ui.reload();
        registerCommands();
        registerListeners();
    }

    private void registerCommands() {
        CoreCommand handler = new CoreCommand(this, store, teleports, combat, ui);
        for (String name : List.of("spawn", "setspawn", "home", "sethome", "delhome", "homes",
                "tpa", "tpahere", "tpaccept", "tpdeny", "rtp", "warp", "setwarp", "delwarp",
                "warps", "msg", "r", "ignore", "settings", "mycore")) {
            PluginCommand command = getCommand(name);
            if (command == null) continue;
            boolean enabled = switch (name) {
                case "spawn", "setspawn" -> getConfig().getBoolean("features.spawn", true);
                case "home", "sethome", "delhome", "homes" -> getConfig().getBoolean("features.homes", true);
                case "tpa", "tpahere", "tpaccept", "tpdeny" -> getConfig().getBoolean("features.tpa", true);
                case "rtp" -> getConfig().getBoolean("features.rtp", true);
                case "warp", "setwarp", "delwarp", "warps" -> getConfig().getBoolean("features.warps", true);
                case "msg", "r", "ignore" -> getConfig().getBoolean("features.chat", true);
                default -> true;
            };
            if (enabled) {
                command.setExecutor(handler);
                command.setTabCompleter(handler);
            } else {
                command.setExecutor(null);
                command.setTabCompleter(null);
            }
        }
    }

    private void registerListeners() {
        if (playerListener != null) {
            HandlerList.unregisterAll(playerListener);
            playerListener.stop();
        }
        playerListener = new PlayerListener(this, combat, teleports, ui);
        playerListener.register();
    }

    public MessageManager messages() { return messages; }
    public YamlStore store() { return store; }
    public CombatManager combat() { return combat; }
    public TeleportManager teleports() { return teleports; }
    public UiManager ui() { return ui; }
}
