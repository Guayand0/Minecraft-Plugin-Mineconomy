package dev.guayand0.utils;

import dev.guayand0.Mineconomy;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.List;
import java.util.Map;

public class SendMessage {

    private final Mineconomy plugin;

    public SendMessage(Mineconomy plugin) {
        this.plugin = plugin;
    }

    public void sendMessage(CommandSender sender, String path, Map<String, String> placeholders) {
        if (plugin.messagesConfig == null) {
            plugin.getConfigurationManager().reloadMessages();
        }

        if (plugin.messagesConfig == null || !plugin.messagesConfig.contains(path)) {
            sendRaw(sender, Collections.singletonList(plugin.prefix + " Missing message path: " + path), placeholders);
            return;
        }

        if (plugin.messagesConfig.isList(path)) {
            sendRaw(sender, plugin.messagesConfig.getStringList(path), placeholders);
        } else {
            sendRaw(sender, Collections.singletonList(plugin.messagesConfig.getString(path)), placeholders);
        }
    }

    private void sendRaw(CommandSender sender, List<String> message, Map<String, String> placeholders) {
        for (String line : message) {
            if (sender instanceof Player) {
                Player player = (Player) sender;
                sender.sendMessage(plugin.getMessageUtils().getCheckAllPlaceholdersText(plugin.getPlaceholderAPI(), player, line, placeholders));
            } else {
                sender.sendMessage(plugin.getMessageUtils().getCheckAllPlaceholdersText(plugin.getPlaceholderAPI(), null, line, placeholders));
            }
        }
    }
}
