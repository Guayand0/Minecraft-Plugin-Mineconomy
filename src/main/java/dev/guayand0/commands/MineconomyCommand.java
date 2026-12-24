package dev.guayand0.commands;

import dev.guayand0.Mineconomy;
import dev.guayand0.commands.subcommands.ExportCommand;
import dev.guayand0.commands.subcommands.ImportCommand;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class MineconomyCommand implements CommandExecutor {

    private final Mineconomy plugin;
    private final ExportCommand exportCommand;
    private final ImportCommand importCommand;

    public MineconomyCommand(Mineconomy plugin, ImportCommand importCommand) {
        this.plugin = plugin;
        this.exportCommand = new ExportCommand(plugin);
        this.importCommand = importCommand;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {

        try {
            boolean consoleDataCommand = !(sender instanceof Player)
                    && args.length > 0
                    && ("export".equalsIgnoreCase(args[0]) || "import".equalsIgnoreCase(args[0]));
            if (!sender.hasPermission(plugin.pluginName + ".admin") && !consoleDataCommand) {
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

                case "export":
                    return exportCommand.exportAccounts(sender);

                case "import":
                    return importCommand.execute(sender, args);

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
