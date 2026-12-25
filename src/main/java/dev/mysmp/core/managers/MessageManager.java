package dev.mysmp.core.managers;

import dev.mysmp.core.MySMPCore;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.Map;

public final class MessageManager {
    private final MySMPCore plugin;
    private final MiniMessage mini = MiniMessage.miniMessage();
    private YamlConfiguration messages;

    public MessageManager(MySMPCore plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        File file = new File(plugin.getDataFolder(), "messages.yml");
        messages = YamlConfiguration.loadConfiguration(file);
    }

    public Component component(String key, Map<String, String> replacements) {
        String text = messages.getString(key, "<red>Missing message: " + key + "</red>");
        for (Map.Entry<String, String> entry : replacements.entrySet()) {
            text = text.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        String prefix = messages.getString("prefix", "");
        return mini.deserialize(prefix + text);
    }

    public void send(CommandSender sender, String key) {
        send(sender, key, Map.of());
    }

    public void send(CommandSender sender, String key, Map<String, String> replacements) {
        sender.sendMessage(component(key, replacements));
    }

    public Component format(String text) {
        if (text.indexOf('§') >= 0 || text.contains("&#")) {
            return LegacyComponentSerializer.legacyAmpersand().deserialize(text);
        }
        return mini.deserialize(text);
    }
}
