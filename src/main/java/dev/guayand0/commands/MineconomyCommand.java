package dev.guayand0.commands;

import dev.guayand0.Mineconomy;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

public class MineconomyCommand implements CommandExecutor {

    private final Mineconomy plugin;

    public MineconomyCommand(Mineconomy plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {

        try {
            if (!sender.hasPermission(plugin.pluginName + ".admin")) {
                plugin.getSendMessage().sendMessage(sender, "messages.help", plugin.getPlaceholders());
                return true;
            }

            if (args.length == 0) {
                plugin.getSendMessage().sendMessage(sender, "messages.admin-help", plugin.getPlaceholders());
                return true;
            }

            switch (args[0].toLowerCase()) {

                case "reload":
                    plugin.saveDefaultConfig();
                    plugin.getConfigurationManager().syncConfigDefaults();
                    plugin.reloadConfig();
                    plugin.getConfigurationManager().reloadMessages();
                    plugin.getPluginVariables().refresh(plugin);
                    plugin.getSendMessage().sendMessage(sender, "messages.reload", plugin.getPlaceholders());
                    return true;

                case "info":
                    plugin.getPluginVariables().refresh(plugin);
                    plugin.getSendMessage().sendMessage(sender, "messages.info", plugin.getPlaceholders());
                    return true;

                default:
                    plugin.getSendMessage().sendMessage(sender, "messages.admin-help", plugin.getPlaceholders());
                    return true;
            }

        } catch (Exception e) {
            e.printStackTrace();
            plugin.getSendMessage().sendMessage(sender, "messages.command-error", plugin.getPlaceholders());
        }
        
        return true;
    }
}
